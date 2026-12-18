# Filtros e Paginação

> **Relação com os demais guias:** este guia documenta a modelagem de filtros declarativos (`GenericFilterDTO` + `@Filterable`), o isolamento de acesso *server-side* (`ResourceFilterAccessScope`), a paginação por *offset* e por cursor (*keyset*) e a arquitetura de performance SQL do `praxis-metadata-starter`. Para detalhes de ordenação, consulte [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md); para anotações visuais de filtros inline, consulte o [Guia de Annotations Tipadas `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md).

## Como ler este guia

| Se você precisa... | Vá direto para |
|---|---|
| Criar um `FilterDTO` completo com relacionamentos, intervalos e busca ampla (*omnibox*) | [Estrutura básica e exemplo completo](#estrutura-básica-e-exemplo-completo) |
| Consultar todas as 27 operações de `Filterable.FilterOperation` com sintaxe compilável | [Catálogo das 27 operações suportadas](#catálogo-das-27-operações-suportadas) |
| Entender os formatos aceitos para intervalos (*ranges*) e erros `FILTER_PAYLOAD_INVALID` | [Payload canônico de intervalos (*ranges*)](#payload-canônico-de-intervalos-ranges) |
| Usar herança entre `FilterDTO`s, herança de metadados de UI e enums/lookups | [Herança de campos, metadados de UI e enums](#herança-de-campos-metadados-de-ui-e-enums) |
| Aplicar autorização por linha (*row-level security*) no servidor | [Escopo de acesso *server-side* (`ResourceFilterAccessScope`)](#escopo-de-acesso-server-side-resourcefilteraccessscope) |
| Configurar ordenação, `includeIds`, paginação *offset* e paginação por cursor | [Ordenação e paginação (*offset* e cursor)](#ordenação-e-paginação-offset-e-cursor) |
| Otimizar consultas densas, *SARGability* e gerar DDL de índices com `FilterableIndexAdvisor` | [Performance SQL, *SARGability* e `FilterableIndexAdvisor`](#performance-sql-sargability-e-filterableindexadvisor) |

---

## Objetivo

No `praxis-metadata-starter`, você declara os critérios de filtragem uma única vez no `GenericFilterDTO` com `@Filterable`, e o motor `GenericSpecificationsBuilder` gera dinamicamente a `Specification` JPA segura, alinhada ao schema `/schemas/filtered`, à paginação (*offset* e cursor), à exportação (`/export`) e às estatísticas (`/stats/*`).

---

## Estrutura básica e exemplo completo

### Regras essenciais de declaração

1. **DTO de filtro dedicado:** crie uma classe separada que implemente `GenericFilterDTO` (nunca misture critérios de filtro no DTO de criação ou resposta).
2. **Use `relation` sempre que o nome do campo for um alias ou relação:** se o atributo na entidade se chama `status` e o campo no `FilterDTO` se chama `statusIn`, declare `relation = "status"`; sem isso, o builder procurará `root.get("statusIn")` na entidade. Para navegar em associações, use caminhos separados por ponto (ex.: `relation = "customer.name"`).
3. **Use `relations = {...}` para busca ampla (*omnibox*):** combina múltiplos atributos e relações em `OR` em um único campo de texto (marcado com `primarySearch = true`).
4. **Zero código de filtro no Service:** qualquer Service que estenda `AbstractBaseResourceService` ou `AbstractReadOnlyResourceService` já resolve `GenericSpecificationsBuilder` automaticamente.

### Exemplo 1 — `OrderFilterDTO` compilável com múltiplos operadores

```java
package com.example.sales.order.dto;

import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class OrderFilterDTO implements GenericFilterDTO {

    @Filterable(
        operation = FilterOperation.LIKE,
        primarySearch = true,
        relations = {"code", "customer.name", "items.sku"}
    )
    private String searchTerm;

    @Filterable(operation = FilterOperation.IN, relation = "status", inline = true)
    private List<String> statusIn;

    @Filterable(operation = FilterOperation.GREATER_OR_EQUAL, relation = "totalAmount")
    private BigDecimal minTotal;

    @Filterable(operation = FilterOperation.LESS_OR_EQUAL, relation = "totalAmount")
    private BigDecimal maxTotal;

    @Filterable(operation = FilterOperation.BETWEEN, relation = "issuedAt", inline = true)
    private List<LocalDate> issuedBetween;

    @Filterable(operation = FilterOperation.IN_LAST_DAYS, relation = "issuedAt")
    private Integer issuedInLastDays;

    @Filterable(operation = FilterOperation.EFFECTIVE_ON_DATE, relation = "validFrom", endRelation = "validTo")
    private LocalDate effectiveOn;

    @Filterable(operation = FilterOperation.SIZE_GT, relation = "items")
    private Integer minItemsCount;

    @Filterable(operation = FilterOperation.IS_TRUE, relation = "paid")
    private Boolean onlyPaid;

    public String getSearchTerm() { return searchTerm; }
    public void setSearchTerm(String searchTerm) { this.searchTerm = searchTerm; }
    public List<String> getStatusIn() { return statusIn; }
    public void setStatusIn(List<String> statusIn) { this.statusIn = statusIn; }
    public BigDecimal getMinTotal() { return minTotal; }
    public void setMinTotal(BigDecimal minTotal) { this.minTotal = minTotal; }
    public BigDecimal getMaxTotal() { return maxTotal; }
    public void setMaxTotal(BigDecimal maxTotal) { this.maxTotal = maxTotal; }
    public List<LocalDate> getIssuedBetween() { return issuedBetween; }
    public void setIssuedBetween(List<LocalDate> issuedBetween) { this.issuedBetween = issuedBetween; }
    public Integer getIssuedInLastDays() { return issuedInLastDays; }
    public void setIssuedInLastDays(Integer issuedInLastDays) { this.issuedInLastDays = issuedInLastDays; }
    public LocalDate getEffectiveOn() { return effectiveOn; }
    public void setEffectiveOn(LocalDate effectiveOn) { this.effectiveOn = effectiveOn; }
    public Integer getMinItemsCount() { return minItemsCount; }
    public void setMinItemsCount(Integer minItemsCount) { this.minItemsCount = minItemsCount; }
    public Boolean getOnlyPaid() { return onlyPaid; }
    public void setOnlyPaid(Boolean onlyPaid) { this.onlyPaid = onlyPaid; }
}
```

Chamada HTTP correspondente no endpoint herdado de `AbstractResourceQueryController`:

```http
POST /api/sales/orders/filter?page=0&size=20&sort=issuedAt,desc
Content-Type: application/json

{
  "searchTerm": "silva",
  "statusIn": ["APPROVED", "SHIPPED"],
  "minTotal": 100.00,
  "maxTotal": 2500.00,
  "issuedBetween": ["2025-01-01", "2025-12-31"],
  "onlyPaid": true
}
```

---

## Catálogo das 27 operações suportadas

O enum `Filterable.FilterOperation` oferece **27 operações** nativas. Em `@Filterable`, o atributo é sempre explícito (`operation = FilterOperation.<OP>`, com padrão `EQUAL`).

### Comparação e texto

| Operação | Semântica SQL / JPA | Exemplo de anotação |
|---|---|---|
| `EQUAL` | `campo = valor` | `@Filterable(operation = FilterOperation.EQUAL)` |
| `NOT_EQUAL` | `campo <> valor` | `@Filterable(operation = FilterOperation.NOT_EQUAL)` |
| `LIKE` | Contém (*case-insensitive*, `lower()`) | `@Filterable(operation = FilterOperation.LIKE)` |
| `NOT_LIKE` | Não contém (*case-insensitive*) | `@Filterable(operation = FilterOperation.NOT_LIKE)` |
| `STARTS_WITH` | Prefixo (*case-insensitive*, `valor%`) | `@Filterable(operation = FilterOperation.STARTS_WITH)` |
| `ENDS_WITH` | Sufixo (*case-insensitive*, `%valor`) | `@Filterable(operation = FilterOperation.ENDS_WITH)` |
| `GREATER_THAN` | `campo > valor` | `@Filterable(operation = FilterOperation.GREATER_THAN)` |
| `GREATER_OR_EQUAL` | `campo >= valor` | `@Filterable(operation = FilterOperation.GREATER_OR_EQUAL)` |
| `LESS_THAN` | `campo < valor` | `@Filterable(operation = FilterOperation.LESS_THAN)` |
| `LESS_OR_EQUAL` | `campo <= valor` | `@Filterable(operation = FilterOperation.LESS_OR_EQUAL)` |

### Listas e intervalos (*ranges*)

| Operação | Semântica SQL / JPA | Exemplo de anotação |
|---|---|---|
| `IN` | `campo IN (valores)` | `@Filterable(operation = FilterOperation.IN, relation = "status")` |
| `NOT_IN` | `campo NOT IN (valores)` | `@Filterable(operation = FilterOperation.NOT_IN, relation = "status")` |
| `BETWEEN` | Entre inclusivo (`>= a AND <= b`; aceita limite parcial) | `@Filterable(operation = FilterOperation.BETWEEN, relation = "amount")` |
| `BETWEEN_EXCLUSIVE` | Entre exclusivo (`> a AND < b`; **exige ambos os limites `[min, max]`**) | `@Filterable(operation = FilterOperation.BETWEEN_EXCLUSIVE, relation = "amount")` |
| `NOT_BETWEEN` | Negação do intervalo inclusivo (`NOT (campo BETWEEN a AND b)`; aceita limite parcial) | `@Filterable(operation = FilterOperation.NOT_BETWEEN, relation = "amount")` |
| `OUTSIDE_RANGE` | Estritamente fora do intervalo (`< min OR > max`; aceita limite parcial) | `@Filterable(operation = FilterOperation.OUTSIDE_RANGE, relation = "amount")` |

### Datas, períodos relativos e vigência

| Operação | Semântica SQL / JPA | Exemplo de anotação |
|---|---|---|
| `ON_DATE` | Igual à data (`LocalDate`: igualdade direta; `LocalDateTime`: `[00:00, dia+1)`; `OffsetDateTime`/`Instant`: janela em **UTC**) | `@Filterable(operation = FilterOperation.ON_DATE, relation = "occurredAt")` (`LocalDate`) |
| `IN_LAST_DAYS` | Nos últimos *N* dias relativos ao relógio/fuso configurado | `@Filterable(operation = FilterOperation.IN_LAST_DAYS, relation = "createdAt")` (`Integer`) |
| `IN_NEXT_DAYS` | Nos próximos *N* dias relativos ao relógio/fuso configurado | `@Filterable(operation = FilterOperation.IN_NEXT_DAYS, relation = "dueAt")` (`Integer`) |
| `EFFECTIVE_ON_DATE` | Vigência inclusiva na data (`relation <= d AND (endRelation IS NULL OR endRelation >= d)`) | `@Filterable(operation = FilterOperation.EFFECTIVE_ON_DATE, relation = "validFrom", endRelation = "validTo")` |

### Coleções, nulidade e booleanos

| Operação | Semântica SQL / JPA | Exemplo de anotação |
|---|---|---|
| `SIZE_EQ` | `CriteriaBuilder.size(colecao) = N` | `@Filterable(operation = FilterOperation.SIZE_EQ, relation = "items")` (`Integer`) |
| `SIZE_GT` | `CriteriaBuilder.size(colecao) > N` | `@Filterable(operation = FilterOperation.SIZE_GT, relation = "items")` (`Integer`) |
| `SIZE_LT` | `CriteriaBuilder.size(colecao) < N` | `@Filterable(operation = FilterOperation.SIZE_LT, relation = "items")` (`Integer`) |
| `IS_NULL` | `campo IS NULL` (ativado apenas quando DTO envia `Boolean.TRUE`; `false`/`null` é ignorado) | `@Filterable(operation = FilterOperation.IS_NULL, relation = "deletedAt")` (`Boolean`) |
| `IS_NOT_NULL` | `campo IS NOT NULL` (ativado apenas quando DTO envia `Boolean.TRUE`; `false`/`null` é ignorado) | `@Filterable(operation = FilterOperation.IS_NOT_NULL, relation = "approvedAt")` (`Boolean`) |
| `IS_TRUE` | `campo = TRUE` (ativado para **qualquer valor não nulo**; omita ou envie `null` para desativar) | `@Filterable(operation = FilterOperation.IS_TRUE, relation = "active")` (`Boolean`) |
| `IS_FALSE` | `campo = FALSE` (ativado para **qualquer valor não nulo**; omita ou envie `null` para desativar) | `@Filterable(operation = FilterOperation.IS_FALSE, relation = "active")` (`Boolean`) |

### Notas operacionais importantes

- **Fuso horário de períodos relativos vs `ON_DATE`:** `IN_LAST_DAYS`, `IN_NEXT_DAYS` e `RelativePeriodPayloadNormalizer` (`INLINE_RELATIVE_PERIOD`) usam o relógio/fuso configurado em `praxis.filter.time-zone` (com fallback para `praxis.filter.relative-period.zone-id` e padrão `UTC`). Já `ON_DATE` não lê essa propriedade: aplica igualdade direta em `LocalDate`, janela local `[00:00, dia+1)` em `LocalDateTime` e janela em `ZoneOffset.UTC` em `OffsetDateTime` (`>= start AND < end`) e `Instant` (`BETWEEN`).
- **Armadilha comum em `IS_TRUE` / `IS_FALSE`:** diferente de `IS_NULL` e `IS_NOT_NULL` (que exigem `Boolean.TRUE.equals(value)`), `IS_TRUE` e `IS_FALSE` aplicam o predicado sempre que o campo do DTO é não nulo — enviar `false` continua exigindo `campo = TRUE` (em `IS_TRUE`) ou `campo = FALSE` (em `IS_FALSE`). Para desativar, envie `null` ou omita o campo; quando precisar de filtro tri-estado (`true` / `false` / todos), prefira `operation = FilterOperation.EQUAL` em um campo `Boolean`.
- **`EFFECTIVE_ON_DATE` é *fail-closed*:** exige `relation` e `endRelation` preenchidos, rejeita `relations = {...}` e exige que o valor `Comparable` do `FilterDTO` tenha o mesmo tipo Java dos dois atributos na entidade (`LocalDate` com `LocalDate`, `OffsetDateTime` com `OffsetDateTime`); violações falham no builder e no `SemanticMetadataReviewer`.
- **`SIZE_*` exige atributo de coleção JPA (`@OneToMany` / `@ManyToMany`):** declare `relation` apontando para a coleção; caminhos escalares geram erro informativo.

---

## Payload canônico de intervalos (*ranges*)

Para operações de intervalo (`BETWEEN`, `BETWEEN_EXCLUSIVE`, `NOT_BETWEEN`, `OUTSIDE_RANGE`), o `RangePayloadNormalizer` canonicaliza a entrada antes da deserialização do `FilterDTO`:

- **Payload escalar é rejeitado:** enviar um valor único fora de lista/objeto retorna **`400 Bad Request`** com `errors[].code = "FILTER_PAYLOAD_INVALID"` (não existe flag para aceitar escalar em runtime).
- **Lista canônica:** `BETWEEN`, `NOT_BETWEEN` e `OUTSIDE_RANGE` aceitam `[min]`, `[null, max]` ou `[min, max]` (com no máximo 2 elementos). **`BETWEEN_EXCLUSIVE` exige ambos os limites `[min, max]`** e falha com `400` (`FILTER_PAYLOAD_INVALID`) se apenas um limite for informado.
- **Inversão automática e abreviações de período:** limites invertidos (`[max, min]`) são reordenados automaticamente para `[min, max]`. Em intervalos de data/data-hora, o normalizador também expande strings de período como `"2025"`, `"FY2025"`, `"2025-03"` e `"2025-Q1"` para o primeiro/último dia do período.
- **Objeto canônico (`RangeBoundAliasRegistry`) e *split aliases* monetários:**
  - Datas: limites inferiores `startDate`, `fromDate`, `start`, `from` e superiores `endDate`, `toDate`, `end`, `to`;
  - Monetários e numéricos genéricos: inferiores `min`, `minPrice`, `valorMin`, `from`, `start`, `lower`, `fieldMin`, `gte` e superiores `max`, `maxPrice`, `valorMax`, `to`, `end`, `upper`, `fieldMax`, `lte`;
  - Campos monetários de intervalo também aceitam pares separados `<campo>Min` / `<campo>Max` (rejeitando conflitos com `400` / `FILTER_PAYLOAD_INVALID`).

### Presets de período relativo (`INLINE_RELATIVE_PERIOD`)

Para barras de filtro com atalhos de período sem lógica de data no frontend, declare um campo `*Preset` anotado com `@UISchema(controlType = FieldControlType.INLINE_RELATIVE_PERIOD)` junto aos campos companheiros (`ON_DATE`, `IN_LAST_DAYS` e/ou `BETWEEN` de `LocalDate`/`OffsetDateTime`). O `RelativePeriodPayloadNormalizer` expande automaticamente os **8 presets oficiais (`RelativePeriodContract`)** — `today`, `yesterday`, `last7`, `last30`, `thisMonth`, `lastMonth`, `thisQuarter` e `thisYear` — usando o fuso de `praxis.filter.time-zone`, e retorna **`400 Bad Request`** (`FILTER_PAYLOAD_INVALID`) se o cliente misturar o preset com filtros absolutos conflitantes no mesmo payload.

---

## Herança de campos, metadados de UI e enums

### Herança de critérios entre DTOs

Um `GenericFilterDTO` pode herdar campos `@Filterable` de uma ou mais superclasses (`FilterFieldIntrospector` percorre toda a hierarquia na execução dos predicados, na normalização de intervalos/períodos relativos e na resolução de aliases de ordenação):

- Se uma subclasse declarar outro campo com o mesmo nome, a declaração da subclasse prevalece (mesmo que omita `@Filterable`).
- Campos `static` e sintéticos são ignorados.
- Herança de DTO é apenas conveniência estrutural — jamais substitui `ResourceFilterAccessScope`.

### Herança de metadados de UI (`FilterDTO` ← `ResponseDTO`)

Quando um `GenericFilterDTO` está associado ao seu `ResponseDTO` (via `CustomOpenApiResolver.registerFilterResponsePair(...)` ou autoconfiguração do starter), os campos em `/schemas/filtered` herdam automaticamente metadados omitidos do `ResponseDTO` — como `icon`, `endpoint`, `valueField`, `displayField` e `options` — além das chaves compatíveis de `@UiFormat` via `FilterFieldMetadataInheritanceSupport` (`currency`, `locale`, `decimalPlaces`, `currencyPosition`, `showCurrencySymbol`, `allowNegative`, `displayFormat`, sem propagar moeda para `LIKE`, booleanos, `SIZE_*` ou `IN_LAST_DAYS`/`IN_NEXT_DAYS`), preservando sempre qualquer declaração explícita no `FilterDTO`.

### Filtros inline, omnibox e enums vs lookups

- **Filtros inline ricos:** combine `@Filterable(inline = true)` com `@UiInlineOverlay`, `@UiRange` (`INLINE_CURRENCY_RANGE` / `PRICE_RANGE`) e `@UiDateRange` (`INLINE_DATE_RANGE` / `DATE_RANGE`).
- **Busca ampla primária:** `@Filterable(primarySearch = true, relations = {...})` publica `x-ui.primarySearch = true` para hidratar diretamente a caixa de busca (*omnibox*) de `@praxisui/table`.
- **Enums estáticos:** nunca precisam de `endpoint` — o OpenAPI já publica os valores do `enum`, e `@UISchema(optionItems = {@UiOption(...)})` ou `optionEnum = MeuEnum.class` (mutuamente exclusivos; `@UISchema(options = "...")` está `@Deprecated`) enriquece rótulos, ícones (`snake_case`) e tons (`QuickFilterTone`). Listas de `enum` publicam `multiSelect` automaticamente.
- **Lookups dinâmicos:** para entidades ou catálogos dinâmicos em novos recursos, registre a fonte no `OptionSourceRegistry` (`OptionSourceDescriptor` + `EntityLookupDescriptor`) para publicar o contrato governado `x-ui.optionSource` (`/option-sources/{sourceKey}/options/filter` e `/by-ids`). Veja [API Paths e Option Sources](API-PATHS-E-OPTION-SOURCES.md) e [Endpoint de Options](OPTIONS-ENDPOINT.md).

---

## Escopo de acesso *server-side* (`ResourceFilterAccessScope`)

Quando o recurso possui isolamento por tenant, unidade ou autorização por linha (*row-level security*), sobrescreva `resolveResourceFilterAccessScope()` no Service proprietário do recurso. O escopo deve ser derivado **exclusivamente do contexto autenticado do servidor** — nunca de campos do `FilterDTO`, `includeIds`, aliases ou texto enviado pelo cliente.

### Exemplo 2 — Isolamento por tenant com `ResourceFilterAccessScope`

```java
package com.example.sales.order.service;

import org.praxisplatform.uischema.service.base.ResourceFilterAccessScope;

public final class OrderAccessScopeResolver {

    public interface AccessContext {
        boolean canReadOrders();
        boolean isGlobalAdmin();
        Long requiredTenantId();
    }

    public <E> ResourceFilterAccessScope<E> resolve(AccessContext access) {
        if (!access.canReadOrders()) {
            return ResourceFilterAccessScope.denied();
        }
        if (access.isGlobalAdmin()) {
            return ResourceFilterAccessScope.unrestricted();
        }
        Long tenantId = access.requiredTenantId();
        return ResourceFilterAccessScope.restricted(
                (root, query, cb) -> cb.equal(root.get("tenantId"), tenantId)
        );
    }
}
```

### Semântica e cobertura por superfície

- `unrestricted()` é uma decisão explícita para recursos globais (nunca retorne `null` — o starter rejeita `null` em runtime).
- `denied()` falha fechado (`cb.disjunction()`) e não expõe nenhum registro.
- `restricted(specification)` compõe o predicado obrigatório com o filtro funcional.
- **Superfícies protegidas diretamente no SQL por `resolveResourceFilterAccessScope()` em `AbstractBaseQueryResourceService`:**
  - `POST /{resource}/filter` (inclusive a reidratação de `includeIds`, que filtra por `accessSpecification` — um ID fora do filtro funcional pode ser priorizado na página 0, mas um ID fora do escopo de acesso **nunca** é retornado);
  - `POST /{resource}/filter/cursor` e `POST /{resource}/locate`;
  - `GET /{resource}/all`;
  - `POST /{resource}/export` (mesmo quando `scope = all`, o acesso continua restrito por `accessSpecification`);
  - `POST /{resource}/options/filter`;
  - `POST /{resource}/stats/*` (group-by, timeseries, distribution, comparison, inference, anomalies, simulation, counterfactual).
- **Leituras por chave primária (`GET /{resource}/{id}` e `GET /{resource}/options/by-ids`) e defesa em profundidade:** complementam o escopo SQL via `assertEntityAccessAllowed(E entity)` / `assertEntitiesAccessAllowed(Collection<E>)` e `ResourceGovernanceInterceptor.verifyEntityAccess(...)`.

---

## Ordenação e paginação (*offset* e cursor)

### Paginação por *offset* (`POST /{resource}/filter`)

- Parâmetros de query suportados: `page` (padrão `0`), `size` (padrão `20`), `sort=campo,asc|desc` (múltiplos `sort` aceitos) e `includeIds` (reidratação priorizada de registros selecionados na página inicial, sempre respeitando `ResourceFilterAccessScope`).
- **Teto de tamanho de página (`praxis.pagination.max-size`, padrão `200`):** exceder esse limite em `/filter`, `/filter/cursor`, `/locate` ou `/options/filter` retorna **`422 Unprocessable Entity`** (`Maximum page size exceeded: ...`).
- Quando `sort` é omitido, aplica-se `@DefaultSortColumn` da entidade (via `PageableBuilder` / serviço base).
- O **`ResourceSortRegistry`** valida cada propriedade e direção em modo ***fail-closed***: propriedades não registradas como ordenáveis ou direções diferentes de `asc`/`desc` são rejeitadas com erro de cliente (`400`), nunca convertidas silenciosamente para `asc`. Associações opcionais contam com suporte nativo a **`LEFT JOIN` sort**. Consulte [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md).

### Paginação por cursor (*Keyset Pagination*) e `locate`

- **`POST /{resource}/filter/cursor`:** recebe `@RequestBody` com o mesmo `FilterDTO` mais query params `after`, `before`, `size` (padrão `20`, teto `praxis.pagination.max-size`) e `sort`, retornando `CursorPage<ResponseDTO>` com desempate determinístico pela chave primária. Ideal para listagens profundas e *infinite scroll* sobre grandes volumes sem `OFFSET` linear nem `COUNT(*)` global.
- **`POST /{resource}/locate`:** recebe `@RequestBody` com o `FilterDTO` e query params `id`, `size` e `sort`, retornando `LocateResponse(index, page)` (ou **`501 Not Implemented`** quando paginação por cursor não está habilitada ou o registro não é encontrado dentro do conjunto filtrado e autorizado por `ResourceFilterAccessScope`).

---

## Performance SQL, *SARGability* e `FilterableIndexAdvisor`

O motor `GenericSpecificationsBuilder` foi projetado para suportar `FilterDTO`s corporativos densos (25 a 40 campos e busca ampla *omnibox*) sem degradar o plano de execução do banco de dados:

1. **Compilação *lazy* estrita (`value != null`):** campos não preenchidos na requisição têm custo zero e não geram predicados no `WHERE`.
2. **Reuso automático de `LEFT JOIN`:** múltiplos filtros que atravessam a mesma associação (`department.name`, `department.code`) compartilham a mesma instância de `Join` via `JpaCriteriaPathSupport`, evitando `LEFT JOIN`s duplicados.
3. **Subqueries correlacionadas `EXISTS (SELECT 1 ...)` para coleções (`@OneToMany` / `@ManyToMany`):**
   - Nas **17 operações positivas de elemento** (`EQUAL`, `LIKE`, `STARTS_WITH`, `ENDS_WITH`, `IN`, `GREATER_*`, `LESS_*`, `BETWEEN`, `BETWEEN_EXCLUSIVE`, `ON_DATE`, `IN_LAST_DAYS`, `IN_NEXT_DAYS`, `IS_TRUE`, `IS_FALSE`, `IS_NOT_NULL`), caminhos plurais em filtros ou buscas amplas (`relations = {...}`) são compilados em `EXISTS (SELECT 1 FROM ... WHERE parent_id = root.id AND ...)`, evitando multiplicação de linhas e dispensando `SELECT DISTINCT` na consulta principal. Operações negativas, de tamanho ou vigência (`NOT_EQUAL`, `NOT_LIKE`, `NOT_IN`, `NOT_BETWEEN`, `OUTSIDE_RANGE`, `IS_NULL`, `SIZE_*`, `EFFECTIVE_ON_DATE`) mantêm join/`size()` direto (ativando `query.distinct(true)` quando atravessam associações plurais).
   - Em buscas amplas textuais (`LIKE`, `STARTS_WITH`, `ENDS_WITH`), quando o termo não contém dígitos, caminhos numéricos (`Long`, `Integer`, `BigDecimal`) são ignorados automaticamente sem gerar `CAST` desnecessário no SQL.
4. **Comparações temporais 100% *SARGable*:** `BETWEEN`, `BETWEEN_EXCLUSIVE`, `NOT_BETWEEN`, `OUTSIDE_RANGE`, `ON_DATE`, `IN_LAST_DAYS` e `IN_NEXT_DAYS` inspecionam `path.getJavaType()` e convertem o parâmetro para o tipo nativo da coluna (`LocalDate`, `LocalDateTime`, `OffsetDateTime`, `Instant`), preservando *Index Range Scan* em índices B-Tree.
5. **Prefixo multi-tenant em índices compostos:** `resolveResourceFilterAccessScope()` injeta o predicado de isolamento organizacional na raiz de todas as consultas, favorecendo índices compostos `(tenant_id, ...)`.
6. **Auditoria estática e geração automática de DDL (`FilterableIndexAdvisor`):**
   - `new FilterableIndexAdvisor().analyze(Entity.class, FilterDTO.class, statsFieldRegistry)` confronta `@Filterable` e `StatsFieldRegistry` com os metadados JPA (`@Table(indexes = ...)`, `@UniqueConstraint`, `@Id`, `@Column(unique = true)`), expondo lacunas em `report.unindexedBtreeRecommendations()`, recomendações trigram em `report.ginTrigramRecommendations()`, caminhos inválidos em `report.unresolvedPropertyPaths()` e anotações prontas em `report.renderMissingJpaIndexesSnippet()`.
   - `report.renderPostgresMigrationSql()` gera DDL idempotente pronto para Flyway/Liquibase com `CREATE EXTENSION IF NOT EXISTS pg_trgm;`, índices `USING gin (LOWER(<col>) gin_trgm_ops)` para `LIKE` / `ENDS_WITH` / `relations = {...}`, `varchar_pattern_ops` para `STARTS_WITH` e índices B-Tree para igualdades, chaves estrangeiras e intervalos.

---

## Referências

- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [Guia de Annotations Tipadas `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [API Paths e Option Sources](API-PATHS-E-OPTION-SOURCES.md)
- [Endpoint de Options (`/options/filter` e `/options/by-ids`)](OPTIONS-ENDPOINT.md)
- [Exportação de Coleções (*Collection Export*)](COLLECTION-EXPORT.md)
- [Adoção Corporativa de Disponibilidade (*Enterprise Availability*)](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Core Resource Service](CORE-RESOURCE-SERVICE.md)
