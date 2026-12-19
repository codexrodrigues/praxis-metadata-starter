# Filtros e Paginação

Como implementar filtros e paginação usando `@Filterable`, `GenericFilterDTO` e `GenericSpecificationsBuilder`.

- Javadoc: [`@Filterable`](../apidocs/org/praxisplatform/uischema/filter/annotation/Filterable.html)
- Javadoc: [`GenericSpecificationsBuilder`](../apidocs/org/praxisplatform/uischema/filter/specification/GenericSpecificationsBuilder.html)
- Javadoc: [`GenericSpecification`](../apidocs/org/praxisplatform/uischema/filter/specification/GenericSpecification.html)
- Javadoc: [`ResourceFilterAccessScope`](../apidocs/org/praxisplatform/uischema/service/base/ResourceFilterAccessScope.html)
- Javadoc: [`PageableBuilder`](../apidocs/org/praxisplatform/uischema/util/PageableBuilder.html)

<a id="estrutura-basica"></a>
<details>
<summary><strong>Estrutura básica</strong></summary>

1) Defina um DTO de filtro que implemente `GenericFilterDTO`

```java
public class FuncionarioFilterDTO implements GenericFilterDTO {
  @Filterable(operation = Filterable.FilterOperation.LIKE)
  private String nome;

  @Filterable(operation = Filterable.FilterOperation.EQUAL)
  private String departamento;

  // getters/setters
}
```

2) O service base resolve as Specifications automaticamente

```java
public class FuncionarioService extends AbstractBaseResourceService<
    Funcionario, FuncionarioResponseDTO, Long, FuncionarioFilterDTO, CreateFuncionarioDTO, UpdateFuncionarioDTO> {
  public FuncionarioService(BaseResourceRepository<Funcionario, Long> repo, Class<Funcionario> entityClass) {
    super(repo, entityClass);
  }
}
```

3) Utilize os endpoints de filtragem do controller base

```http
POST /api/human-resources/funcionarios/filter?page=0&size=20
Content-Type: application/json

{ "nome": "ana", "departamento": "RH" }
```

</details>

### Campos herdados

Um `GenericFilterDTO` pode herdar critérios de uma ou mais superclasses. Declare
`@Filterable` no campo que contém o valor da requisição: a execução dos predicados,
os aliases de ordenação e a normalização de ranges e períodos relativos percorrem
a hierarquia. Não é necessário repetir os campos no DTO concreto.

Se uma subclasse declarar outro campo com o mesmo nome, essa declaração prevalece,
inclusive quando não tiver `@Filterable`. Campos estáticos e sintéticos são
ignorados. Evite ocultar critérios herdados sem intenção explícita, pois isso muda
a pergunta representada pelo filtro. A herança não transforma filtros enviados
pelo cliente em autorização; mantenha `ResourceFilterAccessScope` no serviço.

### Herança de metadados de UI (`FilterDTO` -> `ResponseDTO`) e busca ampla (`primarySearch`)

- **Herança de metadados em `/schemas/filtered`:** campos de um `GenericFilterDTO` associados ao
  respectivo `ResponseDTO` (via `CustomOpenApiResolver.registerFilterResponsePair` ou
  `filterSchemaInheritanceOpenApiCustomizer`) herdam automaticamente metadados omitidos — como
  `icon`, `endpoint`, `valueField`, `displayField` e `options` — além da herança tipada via
  `FilterFieldMetadataInheritanceSupport` para chaves de `@UiFormat` (`currency`, `locale`,
  `decimalPlaces`, `currencyPosition`, `showCurrencySymbol`, `allowNegative`, `displayFormat`) em
  filtros compatíveis (sem propagar moeda para `LIKE`, booleanos, `SIZE_*` ou `IN_LAST_DAYS`/`IN_NEXT_DAYS`),
  preservando qualquer declaração explícita no `FilterDTO`.
- **Filtros inline ricos:** use `@Filterable(inline = true)` combinado com `@UiInlineOverlay`,
  `@UiRange` (`PRICE_RANGE`/`INLINE_CURRENCY_RANGE`) e `@UiDateRange` (`DATE_RANGE`/`INLINE_DATE_RANGE`) —
  veja o [Guia de Annotations Tipadas `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md).
- **Busca ampla primária (`@Filterable(primarySearch = true)`):** sinaliza o campo de busca textual
  unificada (`relations = {...}`) com `x-ui.primarySearch = true` para hidratação imediata da caixa
  de busca principal (*omnibox*) em `@praxisui/table`. Evite incluir campos PII ou sujeitos a
  restrição `FIELD_USE` em `relations = {...}` quando o recurso for governado por `praxis-authz-starter`,
  pois a consulta textual em campo restrito é bloqueada *fail-closed* por `FieldUseQueryGuard` (`403`).
- **Dimensão semântica para páginas compostas (`@SemanticDimension`):** anote campos de `FilterDTO`
  (ou de `ResponseDTO`, ou estereótipos de domínio) com `@SemanticDimension("workforce.unit_code")`
  para publicar `x-ui.semanticDimensionKey` em `/schemas/filtered`. O token canônico
  (`^[a-z][a-z0-9._:-]*$`) é ortogonal a `@ContextScopeBinding` (restrito ao enum fechado
  `ScopeDimension` de sessão) e permite que um filtro global em páginas/dashboards declarativos
  (`@praxisui/page-builder`) propague valores automaticamente para widgets de recursos distintos
  que compartilham a mesma dimensão semântica — sem aliases manuais no frontend.

<a id="escopo-de-acesso"></a>
<details>
<summary><strong>Escopo de acesso server-side</strong></summary>

Quando o recurso tiver row-level authorization, declare a decisao no service owner. O escopo e
obrigatoriamente resolvido pelo contexto autenticado do servidor e composto com o filtro funcional:

```java
@Override
protected ResourceFilterAccessScope<Funcionario> resolveResourceFilterAccessScope() {
  if (!authorization.canReadAnyFuncionario()) {
    return ResourceFilterAccessScope.denied();
  }
  if (authorization.canReadEveryFuncionario()) {
    return ResourceFilterAccessScope.unrestricted();
  }
  Long tenantId = authorization.requiredTenantId();
  return ResourceFilterAccessScope.restricted((root, query, cb) ->
      cb.equal(root.get("tenantId"), tenantId));
}
```

- `unrestricted()` e uma decisao explicita para recursos globais; nao use `null` como fallback.
- `denied()` falha fechado e retorna pagina vazia.
- `restricted(specification)` aplica a `Specification` a pagina e a reidratacao por `includeIds`.
- Um ID autorizado fora do filtro funcional pode ser priorizado na primeira pagina; um ID fora do
  escopo de acesso nunca e retornado.
- O mesmo hook atende services mutaveis e read-only e tambem protege `/options/filter`.
- `/by-ids`, `/all`, `/filter/cursor`, `/locate` e stats sao superficies independentes e exigem
  enforcement proprio quando publicadas.
- Nunca resolva acesso a partir de `FilterDTO`, `includeIds`, aliases ou texto enviado pelo cliente.

</details>

<a id="ordenacao-com-filtros"></a>
<details>
<summary><strong>Ordenação com filtros (<code>@DefaultSortColumn</code> e <code>ResourceSortRegistry</code>)</strong></summary>

- Se o parâmetro `sort` não for informado, aplica-se a ordenação padrão definida pela entidade (`@DefaultSortColumn`).
- Para ordenar explicitamente, envie o nome público da propriedade do `ResponseDTO`: `?sort=nome,asc&sort=departamentoNome,desc`.
- O **`ResourceSortRegistry`** valida e traduz ordenações em modo ***fail-closed*** (priorizando `@UISchema(sortable = false)`, identidade canônica, aliases do service, `@UISchema(sortPath = ...)`, `DtoEntityPathResolver` e `relation` do `FilterDTO`, com suporte a **`LEFT JOIN` sort** para associações opcionais).
- Direção de sort diferente de `asc` ou `desc`, ou propriedade não registrada como ordenável, é rejeitada como erro de cliente; ela não é convertida silenciosamente para `asc`. Consulte [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md).

</details>

<a id="boas-praticas"></a>
<details>
<summary><strong>Boas práticas</strong></summary>

- Mantenha os tipos do DTO de filtro coerentes com os campos da entidade/DTO
- Prefira operações específicas (EQUAL, LIKE, BETWEEN) para resultados previsíveis
- Limite o `size` conforme sua política de performance

</details>

<a id="payload-canonico-range"></a>
<details>
<summary><strong>Payload canonico para range</strong></summary>

- Payload escalar de range é inválido e retorna `400`.
- Use lista canonica (`[min]`, `[null, max]`, `[min, max]`) ou objeto canonico com limites reconhecidos.
- Não há flag para aceitar escalar em runtime.
- Erros de payload de filtro retornam `400` com `errors[].code = FILTER_PAYLOAD_INVALID`.

</details>

---

<a id="porque-diferente"></a>
<details>
<summary><strong>Por que este filtro é diferente (zero boilerplate, pronto pra produção)</strong></summary>

- Expressivo e seguro: você declara no DTO e o Starter gera a Specification JPA correta.
- Cobertura completa (27 operações): de LIKE/IN/BETWEEN a datas relativas (últimos/próximos N dias), `EFFECTIVE_ON_DATE` e tamanho de coleções.
- Relações sem dor: use `relation="a.b.campo"` para navegar por joins de forma legível.
- Ordem previsível: integrado à ordenação padrão e ao `PageableBuilder` para requests consistentes.

### Dicas de UI para filtros com enums grandes

- `array` de `enum` com muitas opções: o resolver publica `multiSelect` como contrato principal.
- Enums pequenos (≤5) tendem a usar `radio`/`chipInput`; médios `select`; grandes `autoComplete`/`multiSelect`.

#### Enums em SELECTs (sem endpoint)
- Campos `enum` não precisam de `endpoint`: as opções são derivadas diretamente do schema OpenAPI (o array `enum`).
- Quando o campo `enum` declarar `@UISchema(optionItems = {@UiOption(...)})` ou `optionEnum = MeuEnum.class` (mutuamente exclusivos; `@UISchema(options = "...")` stringificado está `@Deprecated(since = "2.1.0")`), os valores aceitos continuam vindo do `enum`; a anotação tipada enriquece rótulos, ícones (`snake_case` minúsculo) e tons (`QuickFilterTone`) das opções correspondentes ao valor canônico.
- Para `array` de `enum`, o schema é “array de enum” e a UI renderiza multi‑select automaticamente.
- Use `endpoint` (`/options/filter`) apenas para compatibilidade com catálogos dinâmicos legados (`OptionDTO`); para novos recursos corporativos, registre a fonte no `OptionSourceRegistry` (`OptionSourceDescriptor` + `EntityLookupDescriptor`) para publicar o contrato governado `x-ui.optionSource` (`/option-sources/{sourceKey}/options/filter` e `/by-ids`), nunca para `enum` estático.
- No Angular, contratos legados com `endpoint`/`displayField`/`valueField` continuam normalizados para `resourcePath`, `optionLabelKey` e `optionValueKey`, enquanto `x-ui.optionSource` entrega o contrato completo de pesquisa, reload por IDs, diálogo e cascata.

</details>

<a id="operacoes-suportadas"></a>
<details>
<summary><strong>Operações de Filtro Suportadas</strong></summary>

| Operação           | Descrição                                | Exemplo DTO                               |
|--------------------|-------------------------------------------|-------------------------------------------|
| EQUAL              | Igualdade                                 | `@Filterable(EQUAL)`                      |
| NOT_EQUAL          | Diferente                                 | `@Filterable(NOT_EQUAL)`                  |
| LIKE               | Contém (ci)                               | `@Filterable(LIKE)`                       |
| NOT_LIKE           | Não contém (ci)                           | `@Filterable(NOT_LIKE)`                   |
| STARTS_WITH        | Começa com (ci)                           | `@Filterable(STARTS_WITH)`                |
| ENDS_WITH          | Termina com (ci)                          | `@Filterable(ENDS_WITH)`                  |
| GREATER_THAN       | Maior que                                 | `@Filterable(GREATER_THAN)`               |
| GREATER_OR_EQUAL   | Maior ou igual                            | `@Filterable(GREATER_OR_EQUAL)`           |
| LESS_THAN          | Menor que                                 | `@Filterable(LESS_THAN)`                  |
| LESS_OR_EQUAL      | Menor ou igual                            | `@Filterable(LESS_OR_EQUAL)`              |
| IN                 | Pertence a uma lista                      | `@Filterable(IN)`                         |
| NOT_IN             | Não pertence a uma lista                  | `@Filterable(NOT_IN)`                     |
| BETWEEN            | Entre (parcial ou completo)               | `@Filterable(BETWEEN)`                    |
| IS_NULL            | É nulo (usar Boolean TRUE no DTO)         | `@Filterable(IS_NULL)` + `Boolean campo`  |
| IS_NOT_NULL        | Não é nulo (usar Boolean TRUE no DTO)     | `@Filterable(IS_NOT_NULL)` + `Boolean`    |

### Lote 2 — Intervalos/Data/Lista/Coleção/Booleanos

### Lote 1 (Core) — Operações Adicionadas

| Operação            | Descrição                                        | Exemplo DTO                                 |
|---------------------|---------------------------------------------------|---------------------------------------------|
| BETWEEN_EXCLUSIVE   | Entre exclusivo: `> a AND < b`                    | `@Filterable(BETWEEN_EXCLUSIVE)`            |
| NOT_BETWEEN         | Negação do between (inclusive)                    | `@Filterable(NOT_BETWEEN)`                  |
| OUTSIDE_RANGE       | Fora do intervalo: `< min OR > max`               | `@Filterable(OUTSIDE_RANGE)`                |
| ON_DATE             | Igual à data (parte de data)                      | `@Filterable(ON_DATE)` + `LocalDate`        |
| IN_LAST_DAYS        | Nos últimos N dias                                | `@Filterable(IN_LAST_DAYS)` + `Integer dias`|
| IN_NEXT_DAYS        | Nos próximos N dias                               | `@Filterable(IN_NEXT_DAYS)` + `Integer dias`|
| SIZE_EQ             | Tamanho de coleção igual a N                      | `@Filterable(SIZE_EQ)` + `Integer`          |
| SIZE_GT             | Tamanho de coleção maior que N                    | `@Filterable(SIZE_GT)` + `Integer`          |
| SIZE_LT             | Tamanho de coleção menor que N                    | `@Filterable(SIZE_LT)` + `Integer`          |
| IS_TRUE             | Campo booleano verdadeiro                         | `@Filterable(IS_TRUE)`                      |
| IS_FALSE            | Campo booleano falso                              | `@Filterable(IS_FALSE)`                     |
| EFFECTIVE_ON_DATE   | Vigência ativa na data (`relation <= d <= endRelation`) | `@Filterable(EFFECTIVE_ON_DATE)` + `relation`/`endRelation` obrigatórios |

Notas:
- Para `ON_DATE`, use `LocalDate` no DTO. A comparação considera o intervalo [início do dia, início do dia seguinte).
- Para `EFFECTIVE_ON_DATE`, declare explicitamente `relation` e `endRelation` não-vazios (ex.: `"validFrom"` e `"validTo"`); o builder e o `SemanticMetadataReviewer` falham fechado quando algum deles estiver em branco.
- Para `IN_LAST_DAYS/IN_NEXT_DAYS`, o valor é relativo ao horário na zona configurada (`praxis.filter.time-zone`, padrão `UTC`) e converte para `Instant`.
- Para `SIZE_*`, aplique apenas em atributos de coleção (OneToMany/ManyToMany); o builder usa `CriteriaBuilder.size`.
- Requisito de coleção em `SIZE_*`: defina `relation` para apontar explicitamente para o atributo de coleção na entidade. Se o caminho não for coleção, o builder lança erro informativo.
- Para novos componentes compactos de superfície, prefira `controlType` canônico com a família `INLINE_*`.

### Notas de Timezone

- `ON_DATE`, `IN_LAST_DAYS` e `IN_NEXT_DAYS` utilizam normalização com `Instant`, `Clock` e zona configurável via `praxis.filter.time-zone` (com fallback para `praxis.filter.relative-period.zone-id` e padrão `UTC`). Em ambientes multi‑região, alinhe essa propriedade à política temporal do host.

Notas:
- Operações com `ci` (case-insensitive) normalizam usando `lower()`.
- Para IS_NULL/IS_NOT_NULL, sugere-se modelar no DTO como `Boolean campoIsNull`; quando `true`, o predicado é aplicado.
- Para IS_TRUE/IS_FALSE, o predicado é aplicado quando o campo do DTO está presente (não nulo). Recomenda‑se enviar `true` para indicar que o predicado deve ser considerado.

</details>

<a id="exemplos-praticos"></a>
<details>
<summary><strong>Exemplos práticos (DTO + chamadas)</strong></summary>

### DTO de filtro (vendas)

```java
import org.praxisplatform.uischema.filter.annotation.Filterable;
import java.time.LocalDate;
import java.util.List;

public class VendaFilterDTO implements org.praxisplatform.uischema.filter.dto.GenericFilterDTO {
  @Filterable(operation = Filterable.FilterOperation.LIKE)
  private String cliente;

  @Filterable(operation = Filterable.FilterOperation.GREATER_OR_EQUAL)
  private java.math.BigDecimal valorMin;

  @Filterable(operation = Filterable.FilterOperation.LESS_OR_EQUAL)
  private java.math.BigDecimal valorMax;

  @Filterable(operation = Filterable.FilterOperation.BETWEEN)
  private List<LocalDate> emissaoEntre; // [de, ate]

  @Filterable(operation = Filterable.FilterOperation.IN)
  private List<String> canais; // ["ONLINE","LOJA"]

  @Filterable(operation = Filterable.FilterOperation.LIKE, relation = "vendedor.nome")
  private String vendedorNome;

  @Filterable(operation = Filterable.FilterOperation.IS_TRUE)
  private Boolean pago;
}
```

```http
POST /api/vendas/filter?page=0&size=20
Content-Type: application/json

{
  "cliente": "maria",
  "valorMin": 100.00,
  "valorMax": 1000.00,
  "emissaoEntre": ["2024-01-01", "2024-12-31"],
  "canais": ["ONLINE", "LOJA"],
  "vendedorNome": "silva",
  "pago": true
}
```

---

</details>

<a id="performance-sql-escalabilidade"></a>
<details open>
<summary><strong>Arquitetura de Performance SQL, Índices e Escalabilidade (SARGability &amp; Subqueries EXISTS)</strong></summary>

O motor `GenericSpecificationsBuilder` foi projetado para suportar `FilterDTO`s corporativos densos (25 a 40 campos de filtro e busca ampla omnibox) sem degradar o plano de execução do banco de dados:

1. **Compilação *Lazy* Estrita (`value != null`):** Ter 30 campos anotados com `@Filterable` no DTO tem custo zero quando não preenchidos. Apenas os filtros efetivamente enviados na requisição geram predicados na cláusula `WHERE`.
2. **Reuso Automático de `LEFT JOIN` (`reuseLeftJoins = true`):** Quando múltiplos filtros navegam pela mesma associação (`relation = "lotacao.nome"`, `relation = "lotacao.sigla"`), `JpaCriteriaPathSupport` reutiliza a mesma instância de `Join` na árvore Criteria, evitando `LEFT JOIN`s duplicados na mesma tabela.
3. **Subqueries Correlacionadas `EXISTS (SELECT 1 ...)` para Coleções `@OneToMany` / `@ManyToMany`:**
   - Em buscas amplas (`@Filterable(operation = LIKE, relations = {"nomeCompleto", "cpf", "dependentes.nome", "cargo.nome"})`) ou filtros sobre coleções filhas, caminhos que atravessam atributos plurais (`@OneToMany`/`@ManyToMany`) são compilados automaticamente em **subqueries correlacionadas `EXISTS (SELECT 1 FROM ... WHERE parent_id = root.id AND ...)`**.
   - Isso evita que um `LEFT JOIN` de coleção multiplique as linhas da entidade raiz e **elimina a necessidade de forçar `SELECT DISTINCT`** na query principal (que exigiria ordenação/hash pesado de todas as colunas da projeção no banco relacional).
   - Além disso, quando o termo de uma busca ampla (`relations = {...}`) não contém dígitos e a operação é textual (`LIKE`/`STARTS_WITH`/`ENDS_WITH`), caminhos numéricos (`Long`, `Integer`, `BigDecimal`) são ignorados automaticamente sem gerar `CAST` inútil no SQL.
4. **Comparações Temporais 100% SARGable (Preservação de Índices B-Tree):**
   - Os builders `BETWEEN`, `BETWEEN_EXCLUSIVE`, `NOT_BETWEEN`, `OUTSIDE_RANGE`, `ON_DATE`, `IN_LAST_DAYS` e `IN_NEXT_DAYS` inspecionam `path.getJavaType()` e convertem o parâmetro de entrada para o tipo nativo da coluna (`LocalDate`, `LocalDateTime`, `OffsetDateTime` ou `Instant`).
   - A coluna da tabela **nunca** sofre `CAST(coluna AS timestamp)` no SQL gerado, permitindo *Index Range Scan* direto nos índices B-Tree.
5. **Prefixo Multi-Tenant (`ResourceFilterAccessScope`) e Paginação por Cursor (`/{resource}/filter/cursor`):**
   - `resolveResourceFilterAccessScope()` injeta o predicado de isolamento organizacional (`tenantId` / `empresaId`) na raiz de todas as consultas, garantindo que índices compostos `(empresa_id, ...)` sejam sempre aproveitados.
   - Para listagens profundas ou *infinite scroll* sobre milhões de registros, utilize `POST /{resource}/filter/cursor` (*Keyset Pagination*), que navega por chave de ordenação estável sem `OFFSET` linear e sem `COUNT(*)` global.
6. **Auditoria Estática e Derivação Automática de Índices B-Tree e PostgreSQL GIN (`FilterableIndexAdvisor`):**
   - A classe `org.praxisplatform.uischema.authoring.FilterableIndexAdvisor` inspeciona estaticamente a entidade JPA, o `FilterDTO` (`@Filterable`) e o `StatsFieldRegistry` (`analyze(Entity.class, FilterDTO.class, statsFieldRegistry)`), verificando se as colunas de igualdade, intervalos SARGable, chaves estrangeiras `@ManyToOne` e FKs inversas de correlação `EXISTS` (`@OneToMany` / `@OneToOne(mappedBy)`) já possuem cobertura em `@Table(indexes = ...)` (`missingRecommendations()`).
   - Além disso, `report.toPostgresDdl()` gera automaticamente o DDL idempotente para Flyway/Liquibase contendo `CREATE EXTENSION IF NOT EXISTS pg_trgm;`, índices `USING gin (LOWER(<col>) gin_trgm_ops)` para colunas textuais de `LIKE` / `ENDS_WITH` / `buscaAmpla` (`relations = {...}`), `varchar_pattern_ops` para `STARTS_WITH` e índices B-Tree para chaves e intervalos.

</details>

<a id="vantagem-competitiva"></a>
<details>
<summary><strong>Vantagem competitiva (por números)</strong></summary>

- 27 operações prontas de filtro — sem escrever Specifications na mão
- Até 18 operações públicas por recurso — manutenção, filtros, paginação por cursor, options id/label, option-sources, stats e schemas
- Redução de ~97% no payload da documentação por grupo OpenAPI — com cache inteligente

> Resultado: menos boilerplate, tempo de entrega menor e APIs/UX mais consistentes — alinhadas com as melhores práticas do ecossistema Spring + OpenAPI.

</details>

<a id="exemplos-autocontidos"></a>
<details>
<summary><strong>Exemplos autocontidos de modelagem</strong></summary>

Sugestoes de combinacao para `FilterDTO` sem depender de app externo:

- use `IN` e `NOT_IN` para listas de enums ou status
- use `ON_DATE` e `IN_LAST_DAYS` para datas operacionais
- use `relation = "relacao.id"` para filtros sobre relacionamento
- use `BETWEEN` para ranges numericos e datas

Exemplos tipicos:

- `statusIn` com `IN`
- `statusNotIn` com `NOT_IN`
- `dataEventoOnDate` com `ON_DATE`
- `dataEventoInLastDays` com `IN_LAST_DAYS`
- `categoriaId` com `EQUAL` e `relation = "categoria.id"`

</details>

<a id="exemplos-rapidos"></a>
<details>
<summary><strong>Exemplos rápidos (payloads reais)</strong></summary>

- IN (lista de enums):

```http
POST /api/human-resources/missoes/filter
Content-Type: application/json

{ "statusIn": ["ABERTA", "EM_ANDAMENTO"] }
```

- NOT_IN (excluir enums):

```http
POST /api/human-resources/veiculos/filter
Content-Type: application/json

{ "statusNotIn": ["INATIVO"] }
```

- ON_DATE (comparação por data, campo OffsetDateTime no backend):

```http
POST /api/human-resources/incidentes/filter
Content-Type: application/json

{ "ocorridoEmOn": "2025-03-01" }
```

- IN_LAST_DAYS (datas relativas):

```http
POST /api/human-resources/sinais-socorro/filter
Content-Type: application/json

{ "abertoEmLastDays": 7 }
```

</details>

<a id="referencias"></a>
<details>
<summary><strong>Referências</strong></summary>

- [`@Filterable`](../apidocs/org/praxisplatform/uischema/filter/annotation/Filterable.html)
- [`GenericSpecificationsBuilder`](../apidocs/org/praxisplatform/uischema/filter/specification/GenericSpecificationsBuilder.html)
- [`PageableBuilder`](../apidocs/org/praxisplatform/uischema/util/PageableBuilder.html)
- [Ordenação Padrão](ORDEM-PADRAO.md)

</details>
