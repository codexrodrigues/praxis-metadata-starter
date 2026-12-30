# Filtros e Paginação

Este guia ensina a modelar **filtros declarativos** com `GenericFilterDTO` e `@Filterable`, normalizar intervalos e períodos relativos, aplicar **isolamento de acesso por linha no servidor** (`ResourceFilterAccessScope`), escolher entre **paginação por *offset* e por cursor (*keyset*)** e auditar a **performance SQL** com `FilterableIndexAdvisor` no `praxis-metadata-starter`.

O foco aqui é **como filtrar, proteger e paginar consultas com segurança e desempenho previsível**. Para assuntos complementares, use os guias irmãos:

- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md) — detalhamento completo de `@DefaultSortColumn`, `sortPath` e ordenação *fail-closed*;
- [Guia Prático — Anotações Tipadas de Metadados `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md) — anotações visuais de filtros inline (`@UiRange`, `@UiDateRange`, `@UiInlineOverlay` e `DateRangeShortcutProvider`);
- [API Paths e Option Sources](API-PATHS-E-OPTION-SOURCES.md) e [Endpoint de Options](OPTIONS-ENDPOINT.md) — lookups remotos e *option sources* para campos de seleção no filtro;
- [Exportação de Coleções (*Collection Export*)](COLLECTION-EXPORT.md) — como o mesmo `FilterDTO` e o mesmo escopo de acesso governam `POST /{resource}/export`.

### Como ler este guia

| Se você quer... | Vá direto para |
|---|---|
| Entender o problema que o motor de filtros declarativos resolve | [1. O problema: queries manuais, joins duplicados e vazamento entre tenants](#1-o-problema-queries-manuais-joins-duplicados-e-vazamento-entre-tenants) |
| Guardar os princípios antes de escrever código | [2. As quatro regras essenciais](#2-as-quatro-regras-essenciais) |
| Ver o contraste entre `Specification` manual e `@Filterable` | [3. Antes e depois: consulta artesanal vs. filtro declarativo](#3-antes-e-depois-consulta-artesanal-vs-filtro-declarativo) |
| Criar um `FilterDTO` completo com intervalos, períodos relativos e herança | [4. Guia prático: `FilterDTO`, intervalos, períodos relativos e herança](#4-guia-prático-filterdto-intervalos-períodos-relativos-e-herança) |
| Proteger consultas por tenant/unidade e configurar paginação *offset* e cursor | [5. Segurança por linha, ordenação e paginação](#5-segurança-por-linha-ordenação-e-paginação) |
| Otimizar consultas densas, *SARGability* e gerar DDL de índices | [6. Performance SQL, *SARGability* e `FilterableIndexAdvisor`](#6-performance-sql-sargability-e-filterableindexadvisor) |
| Consultar todas as 27 operações de `Filterable.FilterOperation` | [7. Referência: catálogo das 27 operações suportadas](#7-referência-catálogo-das-27-operações-suportadas) |
| Escolher entre `EQUAL` vs. `IS_TRUE`, *offset* vs. cursor e enum vs. lookup | [8. Quando usar vs. quando não usar](#8-quando-usar-vs-quando-não-usar) |
| Revisar um PR e saber o que já é auditado automaticamente | [9. Lista de verificação para revisão](#9-lista-de-verificação-para-revisão) |

Os termos em inglês usados neste guia estão explicados no [Glossário](#10-glossário).

---

## 1. O problema: queries manuais, joins duplicados e vazamento entre tenants

Imagine uma equipe de Vendas construindo a consulta de **Pedidos**. A área de negócio pede uma busca ampla (*omnibox*) por código do pedido, nome do cliente ou SKU de item, filtro por múltiplos status, faixa de valor, período de emissão (incluindo atalhos como *"Últimos 7 dias"*), vigência em uma data, pedidos com mais de *N* itens e isolamento estrito por `tenantId` — tudo funcionando igualmente na tabela paginada, na exportação Excel e nos gráficos do painel.

Quando esse cenário é resolvido com `Specification` ou JPQL manuais em cada endpoint, quatro problemas aparecem rapidamente:

1. **Explosão de `if (dto.getX() != null)` duplicada entre superfícies:** a lógica de filtro acaba repetida entre a listagem, a exportação e as agregações — basta atualizar um critério em um lugar e esquecer no outro para a tabela mostrar um total diferente do Excel ou do gráfico.
2. **`LEFT JOIN` em coleção `@OneToMany` multiplicando linhas:** ao filtrar por `items.sku` com join ingênuo, um pedido com 5 itens aparece 5 vezes e corrompe o `COUNT(*)` da paginação.
3. **Segurança frágil por esquecimento:** se o filtro de `tenantId` depender de lembrar de colocar `AND tenantId = :tenant` em cada query — ou pior, vier como campo do `FilterDTO` aceito do navegador —, um único endpoint esquecido vaza dados entre clientes.
4. **Planos SQL lentos em produção:** `OFFSET 100000` em tabelas grandes, `CAST` desnecessário em campos numéricos na busca textual e `LIKE` sem índice trigram degradam o banco sob carga.

### O que muda com `GenericFilterDTO` + `@Filterable` + `ResourceFilterAccessScope`

No `praxis-metadata-starter`, você declara os critérios **uma única vez** no `GenericFilterDTO` com `@Filterable` — aplicando o clássico **[Specification Pattern (DDD / Martin Fowler)](https://martinfowler.com/apsupp/spec.pdf)** sobre a **[Jakarta Persistence Criteria API](https://jakarta.ee/specifications/persistence/)** e publicando o contrato em **[OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3)** / **[JSON Schema](https://json-schema.org/)** —, e o motor central cuida do resto:

- O **`RangePayloadNormalizer`** e o **`RelativePeriodPayloadNormalizer`** normalizam intervalos e presets relativos antes da desserialização, rejeitando formatos inválidos com `400` (`FILTER_PAYLOAD_INVALID`, conforme [RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)).
- O **`GenericSpecificationsBuilder`** gera `Specification` JPA *lazy*, reutiliza `LEFT JOIN`s, compila coleções em subqueries `EXISTS` (sem multiplicar linhas) e preserva *SARGability* temporal.
- O **`resolveResourceFilterAccessScope()`** aplica o escopo de dados no servidor (defesa contra *Broken Object Level Authorization* — [OWASP API Security Top 10 API1:2023](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/)) injetando o isolamento por tenant/unidade diretamente no SQL em **todas** as superfícies (`/filter`, `/filter/cursor`, `/locate`, `/all`, `/export`, `/options/filter` e `/stats/*`).
- O **`FilterableIndexAdvisor`** audita seus filtros contra a entidade JPA e gera o DDL de índices B-Tree e GIN (**[PostgreSQL `pg_trgm`](https://www.postgresql.org/docs/current/pgtrgm.html)**) pronto para migração.

### De onde o filtro sai e para onde vai

```mermaid
flowchart LR
    REQ["Requisição HTTP (/filter, /filter/cursor, /locate, /export, /options/filter, /stats/*)"] --> NORM["RangePayloadNormalizer + RelativePeriodPayloadNormalizer"]
    NORM -->|"Inválido"| ERR["400 FILTER_PAYLOAD_INVALID"]
    NORM -->|"Canônico"| DTO["GenericFilterDTO (@Filterable + FilterFieldIntrospector)"]
    DTO --> SPEC["GenericSpecificationsBuilder + ResourceFilterAccessScope (escopo de dados) + ResourceSortRegistry"]
    SPEC --> SQL["SQL SARGable + EXISTS (@OneToMany) + Offset (teto 200) ou Cursor"]
    SQL --> OUT["Page / CursorPage / Export / Stats + /schemas/filtered"]
```

Por isso a regra central deste guia é:

> **Declare os critérios de busca uma única vez no `FilterDTO` — e imponha sempre o escopo de acesso no servidor.**

---

## 2. As quatro regras essenciais

Antes de consultar a sintaxe de cada operação, guarde estes quatro princípios:

### Regra 1: crie sempre um `FilterDTO` dedicado implementando `GenericFilterDTO`

Nunca misture critérios de busca no DTO de resposta nem no DTO de criação. Um `FilterDTO` dedicado permite usar tipos próprios de filtro (como `List<LocalDate>` para intervalos ou `Integer` para `IN_LAST_DAYS`), herdar metadados visuais do `ResponseDTO` sem poluir a projeção de saída e servir simultaneamente a `/filter`, `/export` e `/stats/*`.

### Regra 2: declare `relation` para aliases/associações e `relations = {...}` para a busca ampla

Se o atributo na entidade se chama `status` e o campo no `FilterDTO` se chama `statusIn`, declare `relation = "status"` — caso contrário o builder procurará `root.get("statusIn")` na entidade. Para navegar em associações, use caminhos separados por ponto (`relation = "customer.name"`). Para busca ampla (*omnibox*), combine vários caminhos em `OR` com `primarySearch = true` e `relations = {"code", "customer.name", "items.sku"}` — evitando incluir campos PII ou sujeitos a restrição `FIELD_USE` em recursos governados por `praxis-authz-starter`, pois o `FieldUseQueryGuard` bloqueia a busca livre com `403`.

### Regra 3: autorização por linha nasce no servidor (`resolveResourceFilterAccessScope()`), nunca no `FilterDTO`

O `FilterDTO` expressa **intenção funcional do usuário**; o isolamento por tenant, unidade ou alçada pertence exclusivamente a `resolveResourceFilterAccessScope()` no Service. Mesmo que o cliente envie `includeIds` ou `scope = all` no `/export`, o predicado de acesso continua sendo aplicado no SQL.

### Regra 4: projete filtros já pensando no plano SQL

Para grandes volumes e *infinite scroll*, use paginação por cursor (`POST /filter/cursor`) em vez de `OFFSET` profundo. Antes de ir para produção, rode o `FilterableIndexAdvisor` nos testes para descobrir índices B-Tree ou GIN (`pg_trgm`) faltantes.

---

## 3. Antes e depois: consulta artesanal vs. filtro declarativo

Compare uma consulta manual de busca ampla em pedidos com a declaração canônica do starter.

### Antes (anti-padrão — verboso, multiplica linhas e descolado de `/export` e `/stats/*`)

```java
// Anti-padrão ilustrativo — não escreva Specifications manuais repetidas por tela
Specification<Order> spec = (root, query, cb) -> {
    List<Predicate> predicates = new ArrayList<>();
    if (dto.getSearchTerm() != null) {
        Join<Object, Object> items = root.join("items", JoinType.LEFT); // multiplica linhas em @OneToMany!
        String pattern = "%" + dto.getSearchTerm().toLowerCase() + "%";
        predicates.add(cb.or(
            cb.like(cb.lower(root.get("code")), pattern),
            cb.like(cb.lower(items.get("sku")), pattern)
        ));
    }
    // Se esquecer de reaplicar tenantId aqui ou no /export, vaza dados entre tenants
    return cb.and(predicates.toArray(new Predicate[0]));
};
```

### Depois (declarativo, sem multiplicação de linhas e consistente em todas as superfícies)

```java
// Forma canônica no OrderFilterDTO (zero código de filtro no Service)
@Schema(description = "Busca textual ampla por código do pedido, nome do cliente ou SKU do item.")
@UISchema(label = "Buscar pedidos", order = 10)
@Filterable(
    operation = FilterOperation.LIKE,
    primarySearch = true,
    relations = {"code", "customer.name", "items.sku"}
)
private String searchTerm;
```

### O que muda na prática

| Aspecto | Antes (`Specification` manual) | Depois (`@Filterable` + `ResourceFilterAccessScope`) |
|---|---|---|
| **Coleção `@OneToMany` (`items.sku`)** | `LEFT JOIN` multiplica linhas e exige `DISTINCT` manual | Compilado automaticamente em `EXISTS (SELECT 1 ...)` sem multiplicar linhas |
| **Consistência entre telas** | Precisa duplicar a lógica em `/filter`, `/export` e `/stats/*` | O mesmo `FilterDTO` governa todas as superfícies automaticamente |
| **Isolamento de tenant** | Depende de cada desenvolvedor lembrar do `AND tenant_id = ?` | `resolveResourceFilterAccessScope()` impõe no SQL em todas as consultas |
| **UI e IA (`/schemas/filtered`)** | O frontend não sabe qual campo é a busca primária | Publica `x-ui.primarySearch = true` para hidratar a *omnibox* de `@praxisui/table` |

---

## 4. Guia prático: `FilterDTO`, intervalos, períodos relativos e herança

### 4.1 Exemplo completo compilável (`OrderFilterDTO`)

Qualquer Service que estenda `AbstractBaseResourceService` ou `AbstractReadOnlyResourceService` já resolve `GenericSpecificationsBuilder` automaticamente — não é necessário escrever nenhuma linha de código de filtro no Service. O exemplo abaixo compila em Java 21 e passa com **zero apontamentos** no `SemanticMetadataReviewer`:

```java
package com.example.sales.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "Critérios de filtragem para consulta, exportação e analytics de pedidos.")
public class OrderFilterDTO implements GenericFilterDTO {

    @Schema(description = "Busca textual ampla por código do pedido, nome do cliente ou SKU de item.")
    @UISchema(label = "Buscar", order = 10)
    @Filterable(
        operation = FilterOperation.LIKE,
        primarySearch = true,
        relations = {"code", "customer.name", "items.sku"}
    )
    private String searchTerm;

    @Schema(description = "Lista de situações operacionais aceitas (ex.: APPROVED, SHIPPED).")
    @UISchema(label = "Situação", order = 20)
    @Filterable(operation = FilterOperation.IN, relation = "status", inline = true)
    private List<String> statusIn;

    @Schema(description = "Valor total mínimo do pedido em moeda corrente.")
    @UISchema(label = "Valor mínimo", order = 30)
    @Filterable(operation = FilterOperation.GREATER_OR_EQUAL, relation = "totalAmount")
    private BigDecimal minTotal;

    @Schema(description = "Valor total máximo do pedido em moeda corrente.")
    @UISchema(label = "Valor máximo", order = 40)
    @Filterable(operation = FilterOperation.LESS_OR_EQUAL, relation = "totalAmount")
    private BigDecimal maxTotal;

    @Schema(description = "Intervalo inclusivo de datas de emissão no formato [início, fim].")
    @UISchema(label = "Emissão", order = 50)
    @Filterable(operation = FilterOperation.BETWEEN, relation = "issuedAt", inline = true)
    private List<LocalDate> issuedBetween;

    @Schema(description = "Filtra pedidos emitidos nos últimos N dias corridos no fuso configurado.")
    @UISchema(label = "Últimos dias", order = 60)
    @Filterable(operation = FilterOperation.IN_LAST_DAYS, relation = "issuedAt")
    private Integer issuedInLastDays;

    @Schema(description = "Data de referência para verificar vigência entre validFrom e validTo.")
    @UISchema(label = "Vigente em", order = 70)
    @Filterable(operation = FilterOperation.EFFECTIVE_ON_DATE, relation = "validFrom", endRelation = "validTo")
    private LocalDate effectiveOn;

    @Schema(description = "Quantidade mínima exclusiva de itens vinculados ao pedido.")
    @UISchema(label = "Mais de N itens", order = 80)
    @Filterable(operation = FilterOperation.SIZE_GT, relation = "items")
    private Integer minItemsCount;

    @Schema(description = "Quando informado, restringe a consulta apenas a pedidos já pagos.")
    @UISchema(label = "Apenas pagos", order = 90)
    // Atenção: IS_TRUE ativa para qualquer valor não nulo (mesmo false); para tri-estado (Sim/Não/Todos), use EQUAL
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

### 4.2 Payload canônico de intervalos (*ranges*)

Para operações de intervalo (`BETWEEN`, `BETWEEN_EXCLUSIVE`, `NOT_BETWEEN`, `OUTSIDE_RANGE`), o `RangePayloadNormalizer` canonicaliza a entrada antes da desserialização do `FilterDTO`:

- **Payload escalar é rejeitado:** enviar um valor único fora de lista/objeto retorna **`400 Bad Request`** com `errors[].code = "FILTER_PAYLOAD_INVALID"` (não existe flag para aceitar escalar em runtime).
- **Lista canônica:** `BETWEEN`, `NOT_BETWEEN` e `OUTSIDE_RANGE` aceitam `[min]`, `[null, max]` ou `[min, max]` (com no máximo 2 elementos). **`BETWEEN_EXCLUSIVE` exige ambos os limites `[min, max]`** e falha com `400` (`FILTER_PAYLOAD_INVALID`) se apenas um limite for informado.
- **Inversão automática e abreviações de período:** limites invertidos (`[max, min]`) são reordenados automaticamente para `[min, max]`. Em intervalos de data/data-hora, o normalizador também expande strings de período como `"2025"`, `"FY2025"`, `"2025-03"` e `"2025-Q1"` para o primeiro/último dia do período.
- **Objeto canônico (`RangeBoundAliasRegistry`) e *split aliases* monetários:**
  - Datas: limites inferiores `startDate`, `fromDate`, `start`, `from` e superiores `endDate`, `toDate`, `end`, `to`;
  - Monetários e numéricos genéricos: inferiores `min`, `minPrice`, `valorMin`, `from`, `start`, `lower`, `fieldMin`, `gte` e superiores `max`, `maxPrice`, `valorMax`, `to`, `end`, `upper`, `fieldMax`, `lte`;
  - Campos monetários de intervalo também aceitam pares separados `<campo>Min` / `<campo>Max` (rejeitando conflitos com `400` / `FILTER_PAYLOAD_INVALID`).

Por exemplo, enviar uma abreviação trimestral ou um objeto com aliases é normalizado automaticamente para `["2025-01-01", "2025-03-31"]`:

```json
{
  "issuedBetween": ["2025-Q1", "2025-Q1"]
}
```

---

### 4.3 Presets de período relativo (`INLINE_RELATIVE_PERIOD`)

Para barras de filtro com atalhos de período sem lógica de calendário no frontend, declare um campo `*Preset` anotado com `@UISchema(controlType = FieldControlType.INLINE_RELATIVE_PERIOD)` junto aos campos companheiros (`ON_DATE`, `IN_LAST_DAYS` e/ou `BETWEEN` de `LocalDate`/`OffsetDateTime`). O `RelativePeriodPayloadNormalizer` expande automaticamente os **8 presets oficiais (`RelativePeriodContract`)** — `today`, `yesterday`, `last7`, `last30`, `thisMonth`, `lastMonth`, `thisQuarter` e `thisYear` — usando o fuso de `praxis.filter.time-zone`, e retorna **`400 Bad Request`** (`FILTER_PAYLOAD_INVALID`) se o cliente misturar o preset com filtros absolutos conflitantes no mesmo payload:

```java
// Trecho ilustrativo de campo preset + campos companheiros no FilterDTO
@UISchema(label = "Período rápido", controlType = FieldControlType.INLINE_RELATIVE_PERIOD, order = 45)
private String issuedAtPreset; // ex.: "last7" → normalizado automaticamente para issuedAtLastDays = 7

@Filterable(operation = FilterOperation.ON_DATE, relation = "issuedAt")
private LocalDate issuedAtOn;

@Filterable(operation = FilterOperation.IN_LAST_DAYS, relation = "issuedAt")
private Integer issuedAtLastDays;

@Filterable(operation = FilterOperation.BETWEEN, relation = "issuedAt")
private List<LocalDate> issuedAtBetween;
```

---

### 4.4 Herança de campos, metadados de UI e enums vs. lookups

- **Herança de critérios entre DTOs:** um `GenericFilterDTO` pode herdar campos `@Filterable` de superclasses (`FilterFieldIntrospector` percorre toda a hierarquia na execução dos predicados, na normalização de intervalos/períodos relativos e na resolução de aliases de ordenação). Se a subclasse redeclarar um campo com o mesmo nome, a subclasse prevalece; campos `static` e sintéticos são ignorados. Herança de DTO é apenas conveniência estrutural — jamais substitui `ResourceFilterAccessScope`.
- **Herança automática de metadados de UI (`FilterDTO` ← `ResponseDTO`):** quando o `GenericFilterDTO` está associado ao seu `ResponseDTO` (via `CustomOpenApiResolver.registerFilterResponsePair(...)` ou autoconfiguração), `/schemas/filtered` herda metadados omitidos do `ResponseDTO` — como `icon`, `endpoint`, `valueField`, `displayField` e `options` — além das chaves compatíveis de `@UiFormat` via `FilterFieldMetadataInheritanceSupport` (`currency`, `locale`, `decimalPlaces`, `currencyPosition`, `showCurrencySymbol`, `allowNegative`, `displayFormat`, sem propagar moeda para `LIKE`, booleanos, `SIZE_*` ou `IN_LAST_DAYS`/`IN_NEXT_DAYS`), preservando sempre qualquer declaração explícita no `FilterDTO`.
- **Filtros inline ricos:** combine `@Filterable(inline = true)` com `@UiInlineOverlay`, `@UiRange` (`INLINE_CURRENCY_RANGE` / `PRICE_RANGE`) e `@UiDateRange` (`INLINE_DATE_RANGE` / `DATE_RANGE`).
- **Enums estáticos vs. lookups dinâmicos:**
  - *Enums estáticos* nunca precisam de `endpoint` — o OpenAPI já publica os valores do `enum`, e `@UISchema(optionItems = {@UiOption(...)})` ou `optionEnum = MeuEnum.class` (mutuamente exclusivos; `@UISchema(options = "...")` está `@Deprecated`) enriquece rótulos, ícones (`snake_case`) e tons (`QuickFilterTone`). Listas de `enum` publicam `multiSelect` automaticamente.
  - *Lookups dinâmicos* devem ser registrados no `OptionSourceRegistry` (`OptionSourceDescriptor` + `EntityLookupDescriptor`) para publicar `x-ui.optionSource` (`/option-sources/{sourceKey}/options/filter` e `/by-ids`). Veja [API Paths e Option Sources](API-PATHS-E-OPTION-SOURCES.md) e [Endpoint de Options](OPTIONS-ENDPOINT.md).

---

## 5. Segurança por linha, ordenação e paginação

### Escopo de acesso *server-side* (`ResourceFilterAccessScope`)

Quando o recurso possui isolamento por tenant, unidade ou autorização por linha, sobrescreva `resolveResourceFilterAccessScope()` no Service proprietário do recurso. O escopo deve ser derivado **exclusivamente do contexto autenticado do servidor** — nunca de campos do `FilterDTO`, `includeIds`, aliases ou texto enviado pelo cliente.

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

#### Conectando no Service (SQL de coleções + proteção de leituras por ID)

No Service que estende `AbstractBaseResourceService` ou `AbstractReadOnlyResourceService`, **sempre pareie** `resolveResourceFilterAccessScope()` (que protege todas as consultas filtradas no SQL) com `assertEntityAccessAllowed(E entity)` (ou um `ResourceGovernanceInterceptor` global), para fechar também as leituras diretas por chave primária (`GET /{id}`, `GET /by-ids` e `GET /options/by-ids`):

```java
// Trecho ilustrativo de conexão no OrderService
@Override
protected ResourceFilterAccessScope<Order> resolveResourceFilterAccessScope() {
    return accessScopeResolver.resolve(securityContext.currentAccess());
}

@Override
protected void assertEntityAccessAllowed(Order entity) {
    AccessContext access = securityContext.currentAccess();
    if (!access.canReadOrders() || (!access.isGlobalAdmin() && !access.requiredTenantId().equals(entity.getTenantId()))) {
        throw new ResourceOperationFailureException(
                ResourceOperationFailure.of(ResourceOperationFailureKind.PERMISSION_DENIED, "ORDER_TENANT_ACCESS_DENIED", "Acesso negado ao pedido solicitado.")
        );
    }
}
```

#### Semântica dos 3 modos e cobertura por superfície

- **`unrestricted()`:** decisão explícita para recursos globais (nunca retorne `null` — o starter rejeita `null` em runtime).
- **`denied()`:** falha fechado (`cb.disjunction()`) e não expõe nenhum registro.
- **`restricted(specification)`:** compõe o predicado obrigatório com o filtro funcional.
- **Superfícies protegidas diretamente no SQL por `resolveResourceFilterAccessScope()` em `AbstractBaseQueryResourceService`:**
  - `POST /{resource}/filter` (inclusive a reidratação de `includeIds`, que filtra por `accessSpecification` — um ID fora do filtro funcional pode ser priorizado na página 0, mas um ID fora do escopo de acesso **nunca** é retornado);
  - `POST /{resource}/filter/cursor` e `POST /{resource}/locate`;
  - `GET /{resource}/all`;
  - `POST /{resource}/export` (mesmo quando `scope = all`, o acesso continua restrito por `accessSpecification`);
  - `POST /{resource}/options/filter`;
  - `POST /{resource}/stats/*` (group-by, timeseries, distribution, comparison, inference, anomalies, simulation, counterfactual).
- **Leituras diretas por chave primária (`GET /{resource}/{id}`, `GET /{resource}/by-ids` e `GET /{resource}/options/by-ids`) e defesa em profundidade:** não executam a `Specification` de filtro; são protegidas via `assertEntityAccessAllowed(E entity)` / `assertEntitiesAccessAllowed(Collection<E>)` e `ResourceGovernanceInterceptor.verifyEntityAccess(...)` / `verifyEntitiesAccess(...)`.

---

### 5.1 Paginação por *offset* (`POST /{resource}/filter`) e ordenação *fail-closed*

- **Parâmetros de query:** `page` (padrão `0`), `size` (padrão `20`), `sort=campo,asc|desc` (múltiplos `sort` aceitos) e `includeIds` (reidratação priorizada de registros selecionados na página inicial, sempre respeitando `ResourceFilterAccessScope`).
- **Tetos de volume (`422 Unprocessable Entity`):**
  - **`praxis.pagination.max-size` (padrão `200`):** exceder `size` em `/filter`, `/filter/cursor`, `/locate` ou `/options/filter` retorna `422` (`Maximum page size exceeded: ...`);
  - **`praxis.query.by-ids.max` (padrão `200`):** enviar mais IDs do que o teto em `GET /{resource}/by-ids` retorna `422` (`Maximum number of IDs exceeded: ...`).
- **Ordenação padrão e segurança:** quando `sort` é omitido, aplica-se `@DefaultSortColumn` da entidade. O **`ResourceSortRegistry`** valida cada propriedade e direção em modo ***fail-closed***: propriedades não registradas como ordenáveis ou direções diferentes de `asc`/`desc` são rejeitadas com `400` (`INVALID_SORT_FIELD`), nunca convertidas silenciosamente para `asc`. Associações opcionais contam com suporte nativo a **`LEFT JOIN` sort**. Consulte [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md).

### 5.2 Paginação por cursor (*Keyset Pagination*) e `locate`

- **`POST /{resource}/filter/cursor`:** recebe `@RequestBody` com o mesmo `FilterDTO` mais query params `after`, `before`, `size` (padrão `20`, teto `praxis.pagination.max-size`) e `sort`, retornando `CursorPage<ResponseDTO>` com desempate determinístico pela chave primária (ou **`501 Not Implemented`** quando o Service não implementa paginação por cursor). Ideal para listagens profundas e *infinite scroll* sobre grandes volumes sem `OFFSET` linear nem `COUNT(*)` global.
- **`POST /{resource}/locate`:** recebe `@RequestBody` com o `FilterDTO` e query params `id`, `size` e `sort`, retornando `LocateResponse(index, page)` (ou **`501 Not Implemented`** quando paginação por cursor não está habilitada ou o registro não é encontrado dentro do conjunto filtrado e autorizado por `ResourceFilterAccessScope`).

---

## 6. Performance SQL, *SARGability* e `FilterableIndexAdvisor`

O motor `GenericSpecificationsBuilder` foi projetado para suportar `FilterDTO`s corporativos densos (25 a 40 campos e busca ampla *omnibox*) sem degradar o plano de execução do banco de dados:

1. **Compilação *lazy* estrita (`value != null`):** campos não preenchidos na requisição têm custo zero e não geram predicados no `WHERE`.
2. **Reuso automático de `LEFT JOIN`:** múltiplos filtros que atravessam a mesma associação (`department.name`, `department.code`) compartilham a mesma instância de `Join` via `JpaCriteriaPathSupport`, evitando `LEFT JOIN`s duplicados.
3. **Subqueries correlacionadas `EXISTS (SELECT 1 ...)` para coleções (`@OneToMany` / `@ManyToMany`):**
   - Nas **17 operações positivas de elemento** (`EQUAL`, `LIKE`, `STARTS_WITH`, `ENDS_WITH`, `IN`, `GREATER_THAN`, `GREATER_OR_EQUAL`, `LESS_THAN`, `LESS_OR_EQUAL`, `BETWEEN`, `BETWEEN_EXCLUSIVE`, `ON_DATE`, `IN_LAST_DAYS`, `IN_NEXT_DAYS`, `IS_TRUE`, `IS_FALSE`, `IS_NOT_NULL`), caminhos plurais em filtros ou buscas amplas (`relations = {...}`) são compilados em `EXISTS (SELECT 1 FROM ... WHERE parent_id = root.id AND ...)`, evitando multiplicação de linhas e dispensando `SELECT DISTINCT` na consulta principal. Operações negativas, de tamanho ou vigência (`NOT_EQUAL`, `NOT_LIKE`, `NOT_IN`, `NOT_BETWEEN`, `OUTSIDE_RANGE`, `IS_NULL`, `SIZE_*`, `EFFECTIVE_ON_DATE`) mantêm join/`size()` direto (ativando `query.distinct(true)` quando atravessam associações plurais).
   - Em buscas amplas textuais (`LIKE`, `STARTS_WITH`, `ENDS_WITH`), quando o termo não contém dígitos, caminhos numéricos (`Long`, `Integer`, `BigDecimal`) são ignorados automaticamente sem gerar `CAST` desnecessário no SQL.
4. **Comparações temporais 100% *SARGable*:** `BETWEEN`, `BETWEEN_EXCLUSIVE`, `NOT_BETWEEN`, `OUTSIDE_RANGE`, `ON_DATE`, `IN_LAST_DAYS` e `IN_NEXT_DAYS` inspecionam `path.getJavaType()` e convertem o parâmetro para o tipo nativo da coluna (`LocalDate`, `LocalDateTime`, `OffsetDateTime`, `Instant`), preservando *Index Range Scan* em índices B-Tree.
5. **Prefixo multi-tenant em índices compostos:** `resolveResourceFilterAccessScope()` injeta o predicado de isolamento organizacional na raiz de todas as consultas, favorecendo índices compostos `(tenant_id, ...)`.
6. **Auditoria estática e geração automática de DDL (`FilterableIndexAdvisor`):**
   - `new FilterableIndexAdvisor().analyze(Entity.class, FilterDTO.class, statsFieldRegistry)` confronta `@Filterable` e `StatsFieldRegistry` com os metadados JPA (`@Table(indexes = ...)`, `@UniqueConstraint`, `@Id`, `@Column(unique = true)`), expondo lacunas em `report.unindexedBtreeRecommendations()`, recomendações trigram em `report.ginTrigramRecommendations()`, caminhos inválidos em `report.unresolvedPropertyPaths()` e anotações prontas em `report.renderMissingJpaIndexesSnippet()`.
   - `report.renderPostgresMigrationSql()` gera DDL idempotente pronto para Flyway/Liquibase com `CREATE EXTENSION IF NOT EXISTS pg_trgm;`, índices `USING gin (LOWER(<col>) gin_trgm_ops)` para `LIKE` / `ENDS_WITH` / `relations = {...}`, `varchar_pattern_ops` para `STARTS_WITH` e índices B-Tree para igualdades, chaves estrangeiras e intervalos.

---

## 7. Referência: catálogo das 27 operações suportadas

O enum `Filterable.FilterOperation` oferece **27 operações** nativas. Em `@Filterable`, o atributo é sempre explícito (`operation = FilterOperation.<OP>`, com padrão `EQUAL`).

### 7.1 Comparação e texto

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

### 7.2 Listas e intervalos (*ranges*)

| Operação | Semântica SQL / JPA | Exemplo de anotação |
|---|---|---|
| `IN` | `campo IN (valores)` | `@Filterable(operation = FilterOperation.IN, relation = "status")` |
| `NOT_IN` | `campo NOT IN (valores)` | `@Filterable(operation = FilterOperation.NOT_IN, relation = "status")` |
| `BETWEEN` | Entre inclusivo (`>= a AND <= b`; aceita limite parcial) | `@Filterable(operation = FilterOperation.BETWEEN, relation = "amount")` |
| `BETWEEN_EXCLUSIVE` | Entre exclusivo (`> a AND < b`; **exige ambos os limites `[min, max]`**) | `@Filterable(operation = FilterOperation.BETWEEN_EXCLUSIVE, relation = "amount")` |
| `NOT_BETWEEN` | Negação do intervalo inclusivo (`NOT (campo BETWEEN a AND b)`; aceita limite parcial) | `@Filterable(operation = FilterOperation.NOT_BETWEEN, relation = "amount")` |
| `OUTSIDE_RANGE` | Estritamente fora do intervalo (`< min OR > max`; aceita limite parcial) | `@Filterable(operation = FilterOperation.OUTSIDE_RANGE, relation = "amount")` |

### 7.3 Datas, períodos relativos e vigência

| Operação | Semântica SQL / JPA | Exemplo de anotação |
|---|---|---|
| `ON_DATE` | Igual à data (`LocalDate`: igualdade direta; `LocalDateTime`: `[00:00, dia+1)`; `OffsetDateTime`/`Instant`: janela em **UTC**) | `@Filterable(operation = FilterOperation.ON_DATE, relation = "occurredAt")` (`LocalDate`) |
| `IN_LAST_DAYS` | Nos últimos *N* dias relativos ao relógio/fuso configurado | `@Filterable(operation = FilterOperation.IN_LAST_DAYS, relation = "createdAt")` (`Integer`) |
| `IN_NEXT_DAYS` | Nos próximos *N* dias relativos ao relógio/fuso configurado | `@Filterable(operation = FilterOperation.IN_NEXT_DAYS, relation = "dueAt")` (`Integer`) |
| `EFFECTIVE_ON_DATE` | Vigência inclusiva na data (`relation <= d AND (endRelation IS NULL OR endRelation >= d)`) | `@Filterable(operation = FilterOperation.EFFECTIVE_ON_DATE, relation = "validFrom", endRelation = "validTo")` |

### 7.4 Coleções, nulidade e booleanos

| Operação | Semântica SQL / JPA | Exemplo de anotação |
|---|---|---|
| `SIZE_EQ` | `CriteriaBuilder.size(colecao) = N` | `@Filterable(operation = FilterOperation.SIZE_EQ, relation = "items")` (`Integer`) |
| `SIZE_GT` | `CriteriaBuilder.size(colecao) > N` | `@Filterable(operation = FilterOperation.SIZE_GT, relation = "items")` (`Integer`) |
| `SIZE_LT` | `CriteriaBuilder.size(colecao) < N` | `@Filterable(operation = FilterOperation.SIZE_LT, relation = "items")` (`Integer`) |
| `IS_NULL` | `campo IS NULL` (ativado apenas quando DTO envia `Boolean.TRUE`; `false`/`null` é ignorado) | `@Filterable(operation = FilterOperation.IS_NULL, relation = "deletedAt")` (`Boolean`) |
| `IS_NOT_NULL` | `campo IS NOT NULL` (ativado apenas quando DTO envia `Boolean.TRUE`; `false`/`null` é ignorado) | `@Filterable(operation = FilterOperation.IS_NOT_NULL, relation = "approvedAt")` (`Boolean`) |
| `IS_TRUE` | `campo = TRUE` (ativado para **qualquer valor não nulo**; omita ou envie `null` para desativar) | `@Filterable(operation = FilterOperation.IS_TRUE, relation = "active")` (`Boolean`) |
| `IS_FALSE` | `campo = FALSE` (ativado para **qualquer valor não nulo**; omita ou envie `null` para desativar) | `@Filterable(operation = FilterOperation.IS_FALSE, relation = "active")` (`Boolean`) |

### Notas operacionais e pegadinhas das operações

- **Fuso horário de períodos relativos vs. `ON_DATE`:** `IN_LAST_DAYS`, `IN_NEXT_DAYS` e `RelativePeriodPayloadNormalizer` (`INLINE_RELATIVE_PERIOD`) usam o relógio/fuso configurado em `praxis.filter.time-zone` (com fallback para `praxis.filter.relative-period.zone-id` e padrão `UTC`). Já `ON_DATE` não lê essa propriedade: aplica igualdade direta em `LocalDate`, janela local `[00:00, dia+1)` em `LocalDateTime` e janela em `ZoneOffset.UTC` em `OffsetDateTime` (`>= start AND < end`) e `Instant` (`BETWEEN`).
- **Armadilha comum em `IS_TRUE` / `IS_FALSE`:** diferente de `IS_NULL` e `IS_NOT_NULL` (que exigem `Boolean.TRUE.equals(value)`), `IS_TRUE` e `IS_FALSE` aplicam o predicado sempre que o campo do DTO é não nulo — enviar `false` continua exigindo `campo = TRUE` (em `IS_TRUE`) ou `campo = FALSE` (em `IS_FALSE`). Para desativar, envie `null` ou omita o campo; quando precisar de filtro tri-estado (`true` / `false` / todos), prefira `operation = FilterOperation.EQUAL` em um campo `Boolean`.
- **`EFFECTIVE_ON_DATE` é *fail-closed*:** exige `relation` e `endRelation` preenchidos, rejeita `relations = {...}` e exige que o valor `Comparable` do `FilterDTO` tenha o mesmo tipo Java dos dois atributos na entidade (`LocalDate` com `LocalDate`, `OffsetDateTime` com `OffsetDateTime`); violações falham no builder e no `SemanticMetadataReviewer`.
- **`SIZE_*` exige atributo de coleção JPA (`@OneToMany` / `@ManyToMany`):** declare `relation` apontando para a coleção; caminhos escalares geram erro informativo.

---

## 8. Quando usar vs. quando não usar

| Necessidade | Mecanismo canônico | Por quê |
|---|---|---|
| Filtro booleano tri-estado (`Sim` / `Não` / `Todos`) | **`FilterOperation.EQUAL`** em `Boolean` | `IS_TRUE`/`IS_FALSE` ativam para qualquer valor não nulo (mesmo `false`). |
| Filtro de ausência/omissão (ex.: *"sem homologação"*, *"ainda não pago"*) | **`IS_NULL` / `IS_NOT_NULL`** (ativados só com `Boolean.TRUE`) | Permite alternar com um checkbox simples sem ativar filtro quando `false`. |
| Tabela tradicional com páginas numeradas e `totalElements` | **`POST /{resource}/filter`** (*offset*) | Compatível com `Page<T>`, `includeIds` e navegação direta por número de página. |
| Grandes volumes, *infinite scroll* ou feed em tempo real | **`POST /{resource}/filter/cursor`** (*keyset*) | Evita custo linear de `OFFSET` e `COUNT(*)` global, com desempate determinístico por ID. |
| Isolamento obrigatório por tenant, unidade ou perfil | **`resolveResourceFilterAccessScope()`** no Service | Imposto no SQL em todas as consultas, exportações e analytics — jamais no `FilterDTO`. |
| Lista fechada de valores (status, tipo de pessoa) | **`enum` + `@UISchema(optionEnum / optionItems)`** | Zero endpoint remoto desnecessário; listas de `enum` viram `multiSelect` automaticamente. |
| Catálogo dinâmico de entidades (clientes, departamentos) | **`OptionSourceRegistry`** + `EntityLookupDescriptor` | Publica `x-ui.optionSource` governado com busca paginada e recarga por IDs. |
| Acoplamento de filtro global entre widgets de recursos distintos | **`@SemanticDimension("workforce.unit_code")`** | Publica `x-ui.semanticDimensionKey` (`^[a-z][a-z0-9._:-]*$`), ortogonal a `@ContextScopeBinding`, permitindo que `@praxisui/page-builder` propague filtros globais sem aliases manuais. |

---

## 9. Lista de verificação para revisão

Use esta lista ao revisar um PR que crie ou evolua um `GenericFilterDTO`:

1. O `FilterDTO` é uma classe dedicada que implementa `GenericFilterDTO` (sem reutilizar DTO de criação/resposta)?
2. Todo campo cujo nome difere do atributo da entidade (ou atravessa relacionamento) declara `relation` (ou `relations = {...}` na *omnibox*)?
3. Filtros booleanos tri-estado usam `FilterOperation.EQUAL` em vez de `IS_TRUE`/`IS_FALSE`?
4. Todo `EFFECTIVE_ON_DATE` declara `relation` + `endRelation` com o mesmo tipo temporal da entidade (e sem `relations = {...}`)?
5. O recurso com dados multi-tenant ou restritos por unidade sobrescreve `resolveResourceFilterAccessScope()` **e** `assertEntityAccessAllowed(E entity)` (ou registra um `ResourceGovernanceInterceptor` global), protegendo tanto consultas quanto leituras diretas por ID (`/{id}`, `/by-ids`, `/options/by-ids`), sem depender de nenhum campo enviado pelo cliente?
6. O recurso não depende de `OFFSET` profundo em tabelas gigantes (usando `/filter/cursor` quando aplicável) e respeita `praxis.pagination.max-size`?
7. O `FilterableIndexAdvisor` foi executado na suíte de testes para confirmar cobertura de índices B-Tree e `pg_trgm` (ou registrar a migração DDL)?
8. Todos os campos do `FilterDTO` possuem `@Schema(description = ...)` descrevendo o critério real de negócio (e passam no `SemanticMetadataReviewer` sem `ERROR`)?

### O que já é conferido automaticamente vs. o que depende de revisão humana

| Conferido automaticamente | Depende de revisão humana |
|---|---|
| Rejeição de intervalos escalares, conflitos de preset e `BETWEEN_EXCLUSIVE` incompleto (`RangePayloadNormalizer` / `RelativePeriodPayloadNormalizer` → `400 FILTER_PAYLOAD_INVALID`), propriedades de ordenação não registradas (`ResourceSortRegistry` → `400 INVALID_SORT_FIELD`), teto `praxis.pagination.max-size` (`422`), `EFFECTIVE_ON_DATE` inválido, caminhos inválidos e lacunas de índice (`FilterableIndexAdvisor`) e descrições/regras de `SemanticMetadataReviewer`. | Decidir se um recurso precisa de `resolveResourceFilterAccessScope()` (escopo de dados), escolher entre *offset* e cursor conforme o volume real de produção, revisar se o filtro booleano deve ser tri-estado (`EQUAL`) e aplicar o DDL gerado pelo `FilterableIndexAdvisor` no Flyway/Liquibase. |

---

## 10. Glossário

| Termo | Significado neste guia |
|---|---|
| **`GenericFilterDTO`** | Interface marcadora de DTOs de filtro consumidos por `GenericSpecificationsBuilder`, `/export`, `/options/filter` e `/stats/*` |
| **Omnibox (`primarySearch`)** | Campo único de busca textual ampla que combina múltiplos atributos/relacionamentos em `OR` via `relations = {...}` |
| ***SARGable*** | Predicado SQL (*Search Argument Able*) escrito sem funções/casts sobre a coluna, permitindo uso eficiente de índices B-Tree (*Index Range Scan*) |
| **Trigram (`pg_trgm`)** | Extensão do PostgreSQL que permite acelerar buscas `LIKE` / `ENDS_WITH` com índices `GIN (LOWER(col) gin_trgm_ops)` |
| ***Keyset* / cursor** | Paginação baseada nos valores da última linha lida (`after`/`before`) com desempate pela chave primária, evitando `OFFSET` linear |
| **`includeIds`** | Parâmetro de `POST /filter` que prioriza IDs selecionados na página inicial, sempre filtrados por `ResourceFilterAccessScope` |
| **Escopo de dados** | Restrição obrigatória de linhas imposta no SQL pelo servidor (`resolveResourceFilterAccessScope()`), independente do filtro enviado pelo cliente. Distinto da *Row-Level Security* (RLS) do PostgreSQL, que é aplicada pelo próprio banco e pode ser usada como camada adicional |
| **`ResourceSortRegistry`** | Registro *fail-closed* de propriedades ordenáveis e caminhos de `LEFT JOIN` sort de um recurso |

---

## Relação com os demais guias

### Documentação Interna da Praxis Platform

- [Guia 02 — Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [Guia Prático — Anotações Tipadas de Metadados `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [API Paths e Option Sources](API-PATHS-E-OPTION-SOURCES.md)
- [Endpoint de Options (`/options/filter` e `/options/by-ids`)](OPTIONS-ENDPOINT.md)
- [Views Somente Leitura](READ-ONLY-VIEWS.md)
- [Exportação de Coleções (*Collection Export*)](COLLECTION-EXPORT.md)
- [Adoção Corporativa de Disponibilidade (*Enterprise Availability*)](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Core Resource Service](CORE-RESOURCE-SERVICE.md) · [Hub de Conceitos Fundamentais](../concepts/index.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Consulta, Persistência e Índices:** [Specification Pattern (Martin Fowler / DDD)](https://martinfowler.com/apsupp/spec.pdf) · [Jakarta Persistence Criteria API](https://jakarta.ee/specifications/persistence/) · [PostgreSQL Trigram Indexes (`pg_trgm`)](https://www.postgresql.org/docs/current/pgtrgm.html)
- **Contratos, HTTP e Segurança:** [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/) · [RFC 9110 — HTTP Semantics](https://datatracker.ietf.org/doc/html/rfc9110) · [OWASP API Security Top 10 — API1:2023 (BOLA)](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/)
