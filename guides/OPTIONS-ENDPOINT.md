# Options (id/label) e option-sources

> **Autoria de caminhos:** centralize os caminhos reutilizados em constantes de compilação do `ApiPaths` do host (controllers, DTOs/FilterDTOs, comandos e registro de fontes); não espalhe URLs de lookup pelo projeto. Consulte [Caminhos de API e fontes de opções](API-PATHS-E-OPTION-SOURCES.md).

Guia canônico para publicar seletores, combos dependentes e *entity lookups* metadata-driven no `praxis-metadata-starter`.

O padrão de **options** e **option-sources** resolve um problema recorrente em aplicações corporativas: alimentar componentes de seleção (`select`, `multiselect`, `autocomplete`, filtros inline e `entityLookup`) com projeções leves (`OptionDTO`), busca governada, reidratação segura de valores salvos e controle de acesso no servidor — sem expor o DTO completo da entidade nem criar endpoints ad hoc por tela.

## Como ler este guia

| Se você precisa... | Vá direto para |
| --- | --- |
| Decidir entre opções estáticas, `/{resource}/options/*` e `option-sources` | [1. Quando usar cada superfície](#1-quando-usar-cada-superfície) |
| Consultar rotas, payloads JSON, reidratação `by-ids` e códigos HTTP | [2. Contrato público HTTP](#2-contrato-público-http) |
| Aplicar escopo de linha (`row scope`) e segurança no servidor | [3. Segurança, escopo de linha e fronteira de provider](#3-segurança-escopo-de-linha-e-fronteira-de-provider) |
| Definir `@OptionLabel` e registrar fontes no `OptionSourceRegistry` | [4. Definindo o rótulo e registrando option-sources](#4-definindo-o-rótulo-e-registrando-option-sources) |
| Entender o que sai em `/schemas/filtered`, `/schemas/domain` e `capabilities` | [5. Publicação em `/schemas/filtered`, `/schemas/domain` e capabilities](#5-publicação-em-schemasfiltered-schemasdomain-e-capabilities) |
| Ver quais tipos de `OptionSourceType` o executor JPA suporta hoje | [6. Matriz de suporte dos tipos de option-source](#6-matriz-de-suporte-dos-tipos-de-option-source) |
| Montar um *entity lookup* rico (`RESOURCE_ENTITY`), display e modal tabular | [7. Entity Lookup rico (`RESOURCE_ENTITY`), display e modal tabular](#7-entity-lookup-rico-resource_entity-display-e-modal-tabular) |
| Configurar `searchStrategies`, `inputFormat=digits`, documentos e Omnibox | [8. Estratégias de busca e tokenização Omnibox](#8-estratégias-de-busca-e-tokenização-omnibox) |
| Entender exatamente o que o `praxis-ui-angular` consome hoje | [9. Consumo no runtime Angular (`praxis-ui-angular`)](#9-consumo-no-runtime-angular-praxis-ui-angular) |
| Depurar erros comuns ou testar com `curl` | [10. Boas práticas, troubleshooting e testes manuais](#10-boas-práticas-troubleshooting-e-testes-manuais) |
| Integrar com `StatsFieldRegistry` ou enriquecer `OptionDTO.extra` | [11. Exemplos avançados](#11-exemplos-avançados) |
| Revisar um PR ou consultar definições rápidas | [12. Checklist de revisão e glossário](#12-checklist-de-revisão-e-glossário) |

---

## 1. Quando usar cada superfície

Seguindo o padrão **[DTO / Projection (Martin Fowler, PoEAA)](https://martinfowler.com/eaaCatalog/dataTransferObject.html)**, **[OpenAPI 3.0 (`x-ui.optionSource`)](https://spec.openapis.org/oas/v3.0.3)**, **[JSON Schema](https://json-schema.org/)** e defesa contra *Broken Object Level Authorization* (**[OWASP API1:2023](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/)**), escolha antes de criar uma fonte remota a superfície adequada à natureza do dado:

```mermaid
flowchart TD
    Q1{"O domínio é fechado e estático?"}
    Q1 -->|"Sim"| A1["@UISchema(optionItems / optionEnum) — zero endpoint remoto"]
    Q1 -->|"Não"| Q2{"É recurso próprio simples id/label sem cascata/display rico?"}
    Q2 -->|"Sim"| A2["/{resource}/options/filter e /{resource}/options/by-ids"]
    Q2 -->|"Não"| A3["/{resource}/option-sources/{sourceKey}/options/* (OptionSourceRegistry)"]
    A3 --> P1["JPA padrão (DISTINCT_DIMENSION, RESOURCE_ENTITY...)"]
    A3 --> P2["PROVIDER_REQUIRED (OptionSourceProvider externo)"]
```

| Cenário | Superfície canônica | Exemplos típicos |
| --- | --- | --- |
| Domínio fechado e pequeno (sem consulta remota) | `@UISchema(optionItems = { @UiOption(...) })` ou `@UISchema(optionEnum = ...)` | Modalidade de contrato, status fixos de enum |
| Catálogo com recurso próprio e ciclo de vida estável | `/{resource}/options/filter` e `/{resource}/options/by-ids` | Funcionários, cargos, departamentos |
| Dimensão derivada do recurso atual ou lookup governado (com cascata, política de seleção, display rico ou provider externo) | `/{resource}/option-sources/{sourceKey}/options/*` | *Distinct values* governados, buckets categóricos, lookups de entidade ricos (`RESOURCE_ENTITY`), catálogos externos |

**Regra prática:**

- Não crie endpoint remoto apenas porque o campo usa um componente `SELECT` — se o domínio for fechado e estático, use `optionItems` ou `optionEnum`.
- Se já existe um catálogo com recurso próprio e projeção simples `id/label`, prefira `/{resource}/options/*`.
- Se a opção nasce de uma dimensão derivada do recurso atual, exige cascata governada (`dependsOn` / `dependencyFilterMap`), política de seleção, apresentação rica ou provider externo, publique uma `option-source`.

---

## 2. Contrato público HTTP

### Endpoints canônicos

Controllers base (`AbstractResourceController`, `AbstractReadOnlyResourceController` e `AbstractResourceQueryController`) expõem automaticamente cinco operações:

- `POST /{resource}/options/filter`
- `GET /{resource}/options/by-ids?ids=1&ids=2`
- `POST /{resource}/option-sources/{sourceKey}/options/filter`
- `GET /{resource}/option-sources/{sourceKey}/options/by-ids?ids=a&ids=b`
- `POST /{resource}/option-sources/{sourceKey}/options/by-ids`

### Forma pública de retorno

Todas as rotas retornam a mesma projeção leve `OptionDTO<ID>(id, label, extra)` (um `record` Java imutável), sem envelope extra:

- Endpoints `.../options/filter` retornam `Page<OptionDTO<...>>`.
- Endpoints `.../options/by-ids` retornam `List<OptionDTO<...>>` (array JSON *top-level*).
- Quando o serviço expõe versão de dataset (`getDatasetVersion()` ou `getOptionSourceDatasetVersion(sourceKey)`), a resposta inclui o header `X-Data-Version`.
- Limites globais de proteção configuráveis no host: `praxis.pagination.max-size` (padrão `200`) e `praxis.query.by-ids.max` (padrão `200`).

### Envelope canônico de filtro (`OptionSourceFilterRequest`)

Para `POST /{resource}/option-sources/{sourceKey}/options/filter`, o corpo canônico é modelado por `OptionSourceFilterRequest<FD>`:

- `filter`: objeto do `FilterDTO` do recurso hospedeiro (incluindo dependências de cascata).
- `filters`: lista de filtros estruturados do lookup (`LookupFilterRequest`: `field`, `operator`, `value`).
- `search`: termo de busca rápida textual.
- `searchStrategy`: chave da intenção de busca escolhida entre `filtering.searchStrategies`.
- `sort`: chave metadata-driven de ordenação declarada em `filtering.sortOptions` (ou `id`/`label` em fontes simples sem `sortOptions`).
- `includeIds`: lista de IDs extras para manter valores selecionados visíveis fora da página atual (quando permitido por `policy.allowIncludeIds`).

A paginação (`page` e `size`) vai na query string (`?page=0&size=20`).

```json
{
  "filter": {
    "companyId": 10
  },
  "filters": [
    { "field": "status", "operator": "in", "value": ["ACTIVE", "APPROVED"] },
    { "field": "validUntil", "operator": "after", "value": "2026-05-01" }
  ],
  "search": "acme",
  "searchStrategy": "descriptive",
  "sort": "validUntilDesc",
  "includeIds": ["sup_123"]
}
```

> **Atenção ao campo `value`:** em `filters[]`, o contrato `LookupFilterRequest(field, operator, value)` usa sempre a propriedade **`value`** — inclusive para operadores multivalorados como `in`, que recebem um array JSON em `value` (nunca `values`).

**Compatibilidade transitória:**

- Um payload legado contendo apenas os campos planos do `FilterDTO` do recurso ainda é aceito e normalizado internamente para `{ "filter": ... }`.
- Os parâmetros `search`, `searchStrategy`, `sort` e `includeIds` ainda podem ser enviados via query string, mas o formato canônico preferencial é o envelope JSON acima.

### Reidratação de valores selecionados (`GET` vs `POST .../by-ids`)

Quando um formulário ou filtro abre em modo de edição com IDs já salvos, o cliente precisa reidratar os rótulos (e metadados visuais) sem baixar toda a coleção:

- **IDs autossuficientes:** use `GET /{resource}/options/by-ids?ids=1&ids=2` ou `GET /{resource}/option-sources/{sourceKey}/options/by-ids?ids=a&ids=b`.
- **Reidratação com contexto público, dependências ou filtros estruturados:** use `POST /{resource}/option-sources/{sourceKey}/options/by-ids` com `OptionSourceByIdsRequest<FD>`:

```json
{
  "filter": {
    "companyId": 10
  },
  "filters": [
    { "field": "status", "operator": "equals", "value": "ACTIVE" }
  ],
  "ids": ["1", "2"]
}
```

O serviço base propaga `filter` e `filters` tanto para o executor JPA quanto para providers externos no mesmo padrão de `OptionSourceFilterRequest`:

- preserva a ordem dos IDs solicitados;
- omite IDs inexistentes ou que não pertencem ao contexto solicitado (respostas `200` nunca contêm itens `null`).

### Códigos HTTP e regras de validação

As validações públicas são executadas pela camada de orquestração do Praxis antes de resolver ou invocar o provider:

| Status | Quando ocorre |
| --- | --- |
| `200` | Opções retornadas sem envelope (`Page<OptionDTO>` ou `List<OptionDTO>`). |
| `404` | `sourceKey` não registrada para o recurso (`UnknownOptionSourceException`). |
| `422` | `size > maxPageSize` ou `size > paginationMaxSize`; `ids.size() > byIdsMax`; `field` fora de `filtering.availableFilters`; `operator` não suportado pelo campo; `sort` fora de `filtering.sortOptions` (ou direção inválida em `?sort=...`, que nunca sofre fallback silencioso para `ASC`); `search` com busca desabilitada ou menor que `minSearchChars`; `searchStrategy` obrigatória ausente ou inválida; `includeIds` desabilitado pela política. |
| `501` | Tipo de fonte (`OptionSourceType`), operação ou provider não implementado (`UnsupportedOperationException`). |

---

## 3. Segurança, escopo de linha e fronteira de provider

O starter separa claramente o critério de consulta enviado pelo cliente da decisão de autorização tomada no servidor.

### Escopo de linha no recurso próprio (`POST /{resource}/filter` e `/options/filter`)

Para restringir quais registros o usuário autenticado pode consultar nas superfícies filtradas e de listagem (`/filter`, `/filter/cursor`, `/locate`, `/all`, `/export`, `/stats/*`, `/options/filter` e *option-sources* JPA do recurso), sobrescreva `resolveResourceFilterAccessScope()` no serviço retornando um `ResourceFilterAccessScope<E>` explícito:

- `ResourceFilterAccessScope.unrestricted()` — apenas quando o recurso for intencionalmente global;
- `ResourceFilterAccessScope.denied()` — falha fechada (*fail-closed*), retornando zero registros;
- `ResourceFilterAccessScope.restricted(specification)` — aplica uma `Specification<E>` obrigatória resolvida no servidor (combinada automaticamente via `resolveEffectiveFilterAccessScope()`).

> **Importante:** leituras unitárias ou diretas por ID (`GET /{id}`, `GET /by-ids` e `GET /options/by-ids`) devem manter enforcement complementar por item via `assertEntityAccessAllowed(E)` ou `ResourceGovernanceInterceptor` (veja [Filtros e Paginação](FILTROS-E-PAGINACAO.md#escopo-de-acesso-server-side-resourcefilteraccessscope)). Nunca derive o escopo a partir de campos do `FilterDTO`, `includeIds`, aliases ou headers controlados pelo cliente.

### Escopo de linha em option-sources JPA (`normalizeOptionSourceFilter`)

Recursos JPA com escopo de linha devem sobrescrever `normalizeOptionSourceFilter(OptionSourceDescriptor, OptionSourceOperation, FilterDTO)` no serviço:

- o starter invoca esse hook antes de construir a `Specification` em `filter`, `GET by-ids` e `POST by-ids`;
- `includeIds` também é resolvido sob essa mesma consulta governada;
- a normalização é executada **mesmo quando a lista de IDs está vazia**, garantindo que autorização e escopo falhem fechado antes de qualquer retorno antecipado;
- o filtro recebido do cliente deve sempre ser **intersectado** com o escopo resolvido no servidor, nunca ampliado.

### Fronteira de autorização em fontes `PROVIDER_REQUIRED`

Em option-sources com `OptionSourceExecutionMode.PROVIDER_REQUIRED`:

- o payload público continua sendo exclusivamente critério de consulta;
- o provider deve aplicar tenant, principal e escopo de linha a partir do `OptionSourceExecutionContext` privado produzido por `OptionSourceContextResolver`;
- nunca trate `filterPayload`, `includeIds` ou `ids` como evidência de autorização.

Para o guia completo de providers externos, consulte [Implementando OptionSourceProvider externo](OPTION-SOURCE-PROVIDER-SPI.md).

---

## 4. Definindo o rótulo e registrando option-sources

### Definindo o rótulo de options do próprio recurso (`@OptionLabel`)

Nos endpoints `/{resource}/options/*`, marque o getter ou o atributo de rótulo na entidade com `@OptionLabel`:

```java
public class Funcionario {
    @Id
    private Long id;

    @OptionLabel
    private String nomeCompleto;
}
```

Na ausência de `@OptionLabel` (verificado primeiro em getters e depois em campos), `AbstractBaseQueryResourceService.computeOptionLabel(...)` aplica heurísticas de fallback como `getLabel()`, `getNomeCompleto()`, `getNome()`, `getDescricao()` e `getTitle()`.

### Registrando option-sources no serviço (`OptionSourceRegistry`)

As `option-sources` nascem no `OptionSourceRegistry` exposto pelo serviço (ou via beans `OptionSourceRegistryContributor`).

Na auto-configuração padrão do starter (`OpenApiUiSchemaAutoConfiguration`), o bean global `OptionSourceRegistry` agrega automaticamente os registries declarados nos serviços (`getOptionSourceRegistry()`) e os contributors registrados. Controllers base, enriquecimento de `/schemas/filtered`, `/schemas/domain` e execução em `/{resource}/option-sources/{sourceKey}/options/*` funcionam automaticamente — não é necessário registrar `OptionSourceQueryExecutor` ou `OptionSourceEligibility` manualmente no host comum.

```java
private static final OptionSourceRegistry OPTION_SOURCES = OptionSourceRegistry.builder()
    .add(VwAnalyticsFolhaPagamento.class, new OptionSourceDescriptor(
        "payrollProfile",
        OptionSourceType.DISTINCT_DIMENSION,
        ApiPaths.HumanResources.VW_ANALYTICS_FOLHA_PAGAMENTO,
        "payrollProfile",
        "payrollProfile",
        "payrollProfile",
        "payrollProfile",
        List.of("competenciaBetween", "universo"),
        Map.of("universo", "universoContexto"),
        new OptionSourcePolicy(true, true, "contains", 0, 25, 100, true, false, "label")
    ))
    .build();

@Override
public OptionSourceRegistry getOptionSourceRegistry() {
    return OPTION_SOURCES;
}
```

> **Dica de `OptionSourcePolicy`:** o construtor recebe `(excludeSelfField, allowSearch, searchMode, minSearchChars, defaultPageSize, maxPageSize, allowIncludeIds, cacheable, defaultSort)`. Para padrões seguros (`excludeSelfField=false`, `allowSearch=true`, `searchMode="contains"`, `minSearchChars=0`, `defaultPageSize=25`, `maxPageSize=100`, `allowIncludeIds=true`, `cacheable=false`, `defaultSort="label"`), use `OptionSourcePolicy.defaults()`.

### Diagnóstico de publicação para fontes externas

Para lookups *provider-backed* configurados fora do registry público, use `OptionSourcePublicationInventory` em testes ou diagnósticos de inicialização para declarar quais `sourceKey` devem estar publicadas por qual recurso dono (*resource owner*). O `OptionSourcePublicationDiagnostics` auto-configurado compara esse inventário com o `OptionSourceRegistry` e sinaliza inconsistências como `UNPUBLISHED` ou `RESOURCE_MISMATCH`.

Esse diagnóstico serve para garantir integridade contratual e não substitui o registry: se uma fonte não aparecer em `/{resource}/option-sources/{sourceKey}/options/*`, corrija a publicação no `OptionSourceRegistry` do recurso canônico em vez de criar um endpoint paralelo.

---

## 5. Publicação em `/schemas/filtered`, `/schemas/domain` e capabilities

O starter mantém papéis distintos para projeção estrutural, catálogo semântico e capacidades operacionais.

### O que sai em `/schemas/filtered` (`x-ui.optionSource`)

Quando o serviço de projeção de schema encontra um campo cujo nome coincide com o `effectiveFilterField()` de uma fonte registrada para o `resourcePath` (ou que referencia uma fonte de outro recurso), ele enriquece a propriedade com `x-ui.optionSource`.

Principais chaves publicadas em `x-ui.optionSource`:

- `key`, `type` e `resourcePath` (caminho base do recurso dono da fonte).
- `filterEndpoint` e `byIdsEndpoint` — publicados por `OptionSourceRuntimeContract` (`/{resource}/option-sources/{key}/options/filter` e `.../by-ids` no contrato canônico).
- `selectedReloadPolicy` — política de reidratação de valores selecionados: `required`, `supported`, `unsupported-with-waiver` ou `not-applicable`.
- `invalidSortPolicy` — tratamento de chaves de ordenação inválidas: `reject`, `ignore` ou `unsupported`.
- `dependsOn` e `dependencyFilterMap` — dependências de cascata (em DTOs, `@UISchema(dependsOn = "empresaId, filialId")` também materializa `x-ui.optionSource.dependsOn`).
- Políticas operacionais: `excludeSelfField`, `searchMode`, `pageSize`, `includeIds`, `cachePolicy` (`request-scope` ou `none`).
- Metadados ricos (quando presentes): `entityKey`, `filtering`, `selectionPolicy`, `capabilities`, `detail`, `display` e `dialog`.

**Preferência sobre o formato legado de endpoint direto:**

Forma legada (baseada em endpoint direto):

```json
{
  "campo": {
    "x-ui": {
      "endpoint": "/api/campo/options/filter",
      "valueField": "id",
      "displayField": "label"
    }
  }
}
```

Forma canônica com `x-ui.optionSource`:

```json
{
  "campo": {
    "x-ui": {
      "optionSource": {
        "key": "campo",
        "type": "RESOURCE_ENTITY",
        "resourcePath": "/api/campo",
        "filterEndpoint": "/api/campo/option-sources/campo/options/filter",
        "byIdsEndpoint": "/api/campo/option-sources/campo/options/by-ids",
        "selectedReloadPolicy": "required",
        "invalidSortPolicy": "reject"
      }
    }
  }
}
```

Quando `x-ui.optionSource` existe, ele é a referência canônica preferencial sobre `endpoint`/`valueField`/`displayField`.

A cascata via `dependsOn` e `dependencyFilterMap` é estritamente declarativa: o runtime observa os campos dependentes e recarrega as opções usando o contrato publicado. Não modele esse fluxo como callback `onChange`, script local ou roteamento por nome de campo. Se a mudança de um campo disparar uma transição real de negócio, publique uma operação HTTP real e catalogue-a com `@WorkflowAction`.

### Descoberta de catálogos amplos via `/schemas/domain`

`/schemas/filtered` é estritamente estrutural: ele publica `properties.*.x-ui.optionSource` apenas quando uma propriedade real do schema referencia a fonte. Se um `OptionSourceRegistry` hospeda fontes operacionais adicionais que não correspondem diretamente a campos do DTO ou do `FilterDTO`, o Praxis não cria propriedades sintéticas em `/schemas/filtered`.

Para descobrir todas as option-sources de um recurso dono, consulte a projeção semântica:

```http
GET /schemas/domain?resource={resourceKey}
```

No grafo semântico retornado por `SemanticDomainCatalogService`:

- cada descritor registrado é materializado como um nó `policy_hint` (tags `option-source`, `lookup`, `selection-policy`) cujo campo `metadata` contém o resultado completo de `descriptor.toMetadataMap()` (`key`, `type`, `resourcePath`, `dependsOn`, `dependencyFilterMap`, `filtering`, endpoints e políticas de reload/sort);
- o nó `concept` do recurso dono conecta-se a esse `policy_hint` por arestas `selectable_when`, `blocked_when` ou `governed_by`, e expõe `metadata.readOnly` e `metadata.capabilities` (incluindo o booleano `capabilities.optionSources`);
- cada fonte gera ainda um `binding` (`type = "option_source"`) e um item em `evidence` (`type = "option_source"`).

O dono é resolvido pelo `resourceKey` canônico já publicado por `@ApiResource` / superfícies / ações para o mesmo `resourcePath`, usando a derivação pelo path apenas como fallback para recursos legados.

Regras de fronteira da projeção pública:

- filtros obrigatórios são expressos por `filtering.availableFilters[].required = true` (não publique um segundo array `requiredFilters`);
- `executionMode`, nome do provider, SQL, datasource e contexto privado do host **nunca** fazem parte da projeção pública.

### Capabilities (`capabilities.optionSources`)

O `OpenApiCanonicalCapabilityResolver` publica `capabilities.optionSources = true` (em `/capabilities`, `/schemas/catalog`, `/schemas/domain` e `x-ui.resource.capabilities` no `/schemas/filtered`) **somente** quando o recurso hospeda ao menos uma fonte aplicável e possui executor e elegibilidade configurados — a simples herança dos mapeamentos HTTP do controller base não anuncia suporte automaticamente. Capabilities indicam que as operações existem, sem duplicar o descritor estrutural ou semântico.

---

## 6. Matriz de suporte dos tipos de option-source

O enum `OptionSourceType` define cinco tipos de fonte:

| `OptionSourceType` | Executor JPA padrão | Quando usar |
| --- | --- | --- |
| `DISTINCT_DIMENSION` | Suportado | Valores distintos governados de uma dimensão do próprio recurso (ex.: perfis, regiões, universos em views analíticas). |
| `CATEGORICAL_BUCKET` | Suportado | Buckets categóricos derivados de agrupamento/classificação do recurso. |
| `LIGHT_LOOKUP` | Suportado | Catálogos auxiliares leves com projeção `OptionDTO{id, label}`, busca e reidratação por IDs, sem `selectionPolicy`, `detail` ou `display` rico. Informe `propertyPath` (quando valor e rótulo são o mesmo campo) ou `valuePropertyPath` + `labelPropertyPath`. |
| `RESOURCE_ENTITY` | Suportado (com `entityLookup`) | Entidades corporativas com busca rica, política de seleção, badges, `richFields[]`, link/superfície de detalhe 360° e modal tabular. Também amplamente usado com `PROVIDER_REQUIRED`. |
| `STATIC_CANONICAL` | Ainda não implementado no executor JPA (`501`) | Reservado para fontes estáticas canônicas; para domínios fechados em DTOs, prefira `@UISchema(optionItems = ...)` ou `optionEnum = ...` (ou implemente um `OptionSourceProvider` dedicado). |

---

## 7. Entity Lookup rico (`RESOURCE_ENTITY`), display e modal tabular

### Projeção governada de `OptionDTO.extra`

Quando `OptionSourceType.RESOURCE_ENTITY` é executado pelo executor JPA padrão com `EntityLookupDescriptor`, ele usa `valuePropertyPath` como `id`, `labelPropertyPath` como `label`, aplica busca nos `searchPropertyPaths`, suporta reidratação por IDs e projeta em `OptionDTO.extra` chaves governadas como:

- `code`, `description`, `status`, `selectable`, `disabledReason`;
- `detailHref`, `detailRoute`, `resourcePath`, `entityKey`;
- `badges` (quando `display.badgePropertyPaths` estiver configurado);
- `richFields[]` (quando `display.fields[]` existir), contendo `key`, `label`, `icon`, `presentation`, `tone`, `format`, `value` e, para campos booleanos quando configurados, `labelTrue`, `labelFalse`, `toneTrue` e `toneFalse`.

O `EntityLookupOptionMapper` aplica automaticamente regras de governança de campo (`@DomainGovernance`), omitindo ou mascarando atributos sensíveis antes de montar `label`, `code`, `description`, `status`, `badges` e `richFields[]`.

### Bloco `display` (`LookupDisplayDescriptor`)

O bloco `display` declara a intenção visual do lookup sem amarrar o contrato a um componente específico:

- **`preset`**: `directory` (pessoas/colaboradores), `reference` (código + descrição), `status` (estado operacional em destaque), `rich` (leitura completa genérica), `compact` (filtros inline ou células densas) e `hierarchical` (definido no contrato para estruturas hierárquicas).
- **`statusLabelMap` e `statusToneMap`**: mapeiam códigos canônicos de status para rótulos legíveis e tons semânticos (`success`, `warning`, `danger`, `neutral`) sem alterar o código canônico usado em `selectionPolicy`.
- **`fields[]` (`LookupDisplayFieldDescriptor`)**: use `LookupDisplayDescriptor.fieldsFromDto(dtoClass, paths)` ou `LookupDisplayFieldDescriptor.fromDtoField(dtoClass, dtoField[, entityPropertyPath])` para derivar rótulo, ícone, tom, `labelTrue`/`labelFalse`, `toneTrue`/`toneFalse` e inferir automaticamente apresentação/formato (`currency`/`BRL`, `date`/`dd/MM/yyyy`, `datetime`/`dd/MM/yyyy HH:mm` para `LocalDateTime`, `OffsetDateTime`, `Instant` e `ZonedDateTime`, ou `badge`/`boolean` para `Boolean`).

### Contrato JSON recomendado para Entity Lookup

```json
{
  "controlType": "entityLookup",
  "optionSource": {
    "key": "company",
    "type": "RESOURCE_ENTITY",
    "resourcePath": "/api/companies",
    "entityKey": "company",
    "valuePropertyPath": "id",
    "labelPropertyPath": "legalName",
    "codePropertyPath": "code",
    "descriptionPropertyPaths": ["documentNumber", "city", "state"],
    "statusPropertyPath": "status",
    "searchPropertyPaths": ["code", "legalName", "documentNumber"],
    "filtering": {
      "availableFilters": [
        {
          "field": "status",
          "label": "Status",
          "type": "enum",
          "operators": ["equals", "in"],
          "defaultOperator": "in"
        },
        {
          "field": "city",
          "label": "Cidade",
          "type": "text",
          "operators": ["contains", "startsWith", "equals"],
          "defaultOperator": "contains"
        }
      ],
      "defaultFilters": {
        "status": ["ACTIVE"]
      },
      "sortOptions": [
        {
          "key": "legalNameAsc",
          "field": "legalName",
          "direction": "asc",
          "label": "Nome A-Z"
        }
      ],
      "defaultSort": "legalNameAsc",
      "quickFilterFields": ["code", "legalName", "documentNumber"],
      "searchPlaceholder": "Buscar fornecedor por código, nome ou documento"
    },
    "selectionPolicy": {
      "selectablePropertyPath": "selectable",
      "statusPropertyPath": "status",
      "allowedStatuses": ["ACTIVE"],
      "allowRetainInvalidExistingValue": true
    },
    "capabilities": {
      "filter": true,
      "byIds": true,
      "detail": true,
      "create": false
    },
    "detail": {
      "kind": "surface",
      "surfaceId": "view",
      "presentation": "drawer",
      "preferredWidget": "praxis-dynamic-form",
      "mode": "view"
    },
    "display": {
      "preset": "directory",
      "usage": "form",
      "density": "comfortable",
      "selectedLayout": "compact",
      "resultLayout": "list",
      "primaryPropertyPath": "legalName",
      "fields": [
        { "key": "document", "propertyPath": "documentNumber", "label": "Documento", "icon": "badge", "presentation": "chip", "tone": "neutral" },
        { "key": "city", "propertyPath": "city", "label": "Cidade", "icon": "location_on", "presentation": "text", "tone": "info" }
      ],
      "secondaryPropertyPaths": ["documentNumber", "city", "state"],
      "badgePropertyPaths": ["status"],
      "showAvatar": true,
      "showCode": true,
      "showDescription": true,
      "showStatus": true,
      "showBadges": true,
      "showResultCount": true,
      "statusLabelMap": {
        "ACTIVE": "Ativa",
        "BLOCKED": "Bloqueada"
      },
      "statusToneMap": {
        "ACTIVE": "success",
        "BLOCKED": "danger"
      }
    }
  }
}
```

### Derivação por DTO, linhagem JPA e modal tabular (`x-ui.optionSource.dialog`)

Para evitar duplicação entre `ResponseDTO`, entidade JPA e `FilterDTO`, o starter oferece builders derivativos:

- **`EntityLookupDescriptor.directoryBuilderFromDto(entityKey, EmployeeResponseDTO.class, Employee.class)`**: resolve campos achatados do DTO para caminhos JPA reais via `DtoEntityPathResolver` (promove `@DomainLineage.sourcePaths[0]` na entidade raiz quando há caminho único não derivado `transformation != DERIVED`, e resolve FKs relacionadas via `@ResourceReference.valueField` → `@JoinColumn`, falhando fechado em caso de ambiguidade).
- **`LookupFilteringDescriptor.builderFromFilterDto(EmployeeFilterDTO.class, referenceRegistry)`**: deriva `availableFilters` exclusivamente de campos anotados com `@Filterable` (preenchendo opções estáticas de `enum` e referências com `optionSource`, `dependsOn` e `dependencyFilterMap`). O `SemanticMetadataReviewer` valida contra exposição de campos restritos em option-sources e analytics (`restricted-field-in-analytics-or-option-source`).
- **`LookupDialogDescriptor` + `LookupResultColumnDescriptor`**: publica o contrato tabular do modal avançado sob `x-ui.optionSource.dialog` (tamanhos aceitos: `sm`, `md`, `lg`, `xl`, `full`; tipos de coluna: `code`, `label`, `description`, `status`, `disabledReason`, `custom`).

```java
var filtering = LookupFilteringDescriptor
    .builderFromFilterDto(EmployeeFilterDTO.class, referenceRegistry)
    .includedFields("companyId", "departmentId", "status", "hireDateBetween")
    .quickFilterFields(List.of("status"))
    .sortOptions(List.of(
        new LookupSortOption("code", "employeeCode", "asc", "Matrícula"),
        new LookupSortOption("name", "fullName", "asc", "Nome A-Z")))
    .defaultSort("name")
    .searchStrategies(List.of(
        new LookupSearchStrategyDefinition("text", "descriptive-text", 2),
        new LookupSearchStrategyDefinition("code", "business-code", 1, "digits")))
    .defaultSearchStrategy("text")
    .build();

var dialog = LookupDialogDescriptor.builder()
    .enabled(true)
    .title("Diretório de colaboradores")
    .size("lg")
    .previewPanel(true)
    .resultColumns(List.of(
        new LookupResultColumnDescriptor("employeeCode", "Código", "code", "112px"),
        new LookupResultColumnDescriptor("fullName", "Colaborador", "label"),
        new LookupResultColumnDescriptor("description", "Cargo e Departamento", "description"),
        new LookupResultColumnDescriptor("status", "Situação", "status", "124px")))
    .build();

var lookup = EntityLookupDescriptor
    .directoryBuilderFromDto("workforce.employees", EmployeeResponseDTO.class, Employee.class)
    .filtering(filtering)
    .dialog(dialog)
    .build();
```

---

## 8. Estratégias de busca e tokenização Omnibox

Lookups que aceitam mais de uma intenção de busca podem publicar `filtering.searchStrategies` e, opcionalmente, `filtering.defaultSearchStrategy`.

Cada `LookupSearchStrategyDefinition(key, kind, minSearchChars, inputFormat)` define:

- `key`: identificador único da estratégia enviado pelo cliente em `searchStrategy`;
- `kind`: `business-code`, `descriptive-text` ou `normalized-document`;
- `minSearchChars`: mínimo de caracteres (pelo menos `1`);
- `inputFormat`: `text` (padrão) ou `digits`.

### Seleção de estratégia

- **1 estratégia declarada:** o runtime seleciona automaticamente.
- **2 ou mais estratégias com `filtering.defaultSearchStrategy`:** servidor e runtime assumem a estratégia declarada como padrão.
- **2 ou mais estratégias sem `defaultSearchStrategy`:** a escolha explícita em `searchStrategy` é obrigatória — nem o servidor nem o runtime inferem código, nome ou documento a partir do texto digitado.

### Normalização de dígitos e documentos

- **`inputFormat = "digits"`** (em estratégias não `normalized-document`): aceita apenas dígitos ASCII (`0–9`). O runtime e o servidor rejeitam outros caracteres antes de resolver o provider, sem revelar coluna, parâmetro ou SQL interno.
- **`kind = "normalized-document"`**: aceita dígitos com separadores visuais comuns (espaço, `.`, `-`, `/`), remove os separadores e encaminha apenas os dígitos ao provider; `minSearchChars` é avaliado **após** a normalização. A validação de dígito verificador ou regras do documento continua sob responsabilidade do domínio/provider. Nenhum documento, argumento interno, SQL ou contexto de execução deve ser publicado em metadata ou `OptionDTO.extra`.

### Tokenização Omnibox no executor JPA

Na busca textual descritiva (`searchMode` diferente de `exact`/`none`, fora das estratégias `normalized-document`, `inputFormat=digits` e `business-code`), o `JpaOptionSourceQueryExecutor` aplica tokenização Omnibox multi-token por espaço:

- aceita **até 8 tokens** (`MAX_SEARCH_TOKENS = 8`) com escape automático de `%`, `_` e `\`;
- exige que **todos** os tokens combinem em pelo menos um dos `searchPropertyPaths` configurados.

Estratégias `normalized-document`, `inputFormat=digits` e `business-code` preservam o termo íntegro sem divisão por espaços.

---

## 9. Consumo no runtime Angular (`praxis-ui-angular`)

O `praxis-ui-angular` consome o contrato `x-ui.optionSource` de ponta a ponta:

1. **Normalização de schema (`SchemaNormalizationKernel` e `field-definition-mapper`):**
   - preserva `x-ui.optionSource`, incluindo `resourcePath`, `dependsOn`, `dependencyFilterMap`, `filterEndpoint`, `byIdsEndpoint`, `selectedReloadPolicy`, `invalidSortPolicy`, `selectionPolicy`, `display`, `dialog`, `filtering.searchStrategies` e `filtering.defaultSearchStrategy`;
   - deriva automaticamente `dependencyFields` (e `dependencyFilterMap`) no metadado do campo quando não definidos explicitamente no nível do formulário;
   - promove `optionSource.dialog` para `metadata.dialog` na normalização do schema.
2. **Requisições remotas (`GenericCrudService`):**
   - `filterOptionSourceOptions(sourceKey, criteria, pageable, opts)` envia `POST /{resourcePath}/option-sources/{sourceKey}/options/filter?page=...&size=...` usando o envelope canônico `{ filter, filters?, search?, searchStrategy?, sort?, includeIds? }` e normaliza intervalos `{ start, end }` para array quando aplicável;
   - `getOptionSourceOptionsByIds(sourceKey, ids, options?)` usa `GET .../options/by-ids?ids=...` para IDs autossuficientes e alterna automaticamente para `POST .../options/by-ids` enviando `{ filter, ids }` sempre que o seletor possui critérios de filtro/dependência ativos (note que o backend também aceita `filters` no `OptionSourceByIdsRequest` para clientes que precisem de filtros estruturados na reidratação).
3. **Exemplo real (`praxis-api-quickstart` — `VwAnalyticsFolhaPagamentoService`):**
   - campo de UI observado: `universo`;
   - chave de filtro backend mapeada via `dependencyFilterMap`: `universoContexto`;
   - endpoint: `POST /api/human-resources/vw-analytics-folha-pagamento/option-sources/payrollProfile/options/filter?page=0&size=25`;
   - payload efetivo enviado pelo `GenericCrudService`:

```json
{
  "filter": {
    "competenciaBetween": ["2026-01-01", "2026-12-31"],
    "universoContexto": "Marvel"
  },
  "search": "exec"
}
```

### Nuances e limites do runtime Angular atual

Para evitar surpresas em integrações reais, considere o comportamento efetivo do runtime Angular atual:

- **Resolução de endpoints:** embora `filterEndpoint` e `byIdsEndpoint` sejam preservados na normalização (e lidos por consumidores de contrato como fluxos de IA), `GenericCrudService` ainda compõe a rota de transporte a partir de `resourcePath` + `sourceKey`. Mantenha o padrão canônico `OptionSourceRuntimeContract.canonical(resourcePath, sourceKey)` para compatibilidade imediata.
- **Políticas de reload e sort:** o runtime verifica `selectedReloadPolicy === "unsupported-with-waiver"` para pular o pré-carregamento `by-ids`; `invalidSortPolicy` é preservado no metadado normalizado e validado no backend (`422`), sem lógica específica no cliente.
- **Escopo de busca avançada e display rico:** `searchStrategies`, `inputFormat=digits`, `normalized-document`, `extra.richFields[]`, `display.statusLabelMap`/`statusToneMap` e `optionSource.dialog` são aplicados em `MaterialAsyncSelectComponent` e `InlineEntityLookupComponent` (selects simples não aplicam estratégias de busca). O preset `hierarchical` é aceito no contrato tipado, mas hoje renderiza com o mesmo comportamento visual do preset compacto no `InlineEntityLookupComponent`.

---

## 10. Boas práticas, troubleshooting e testes manuais

### Boas práticas

- Use `option-sources` para dimensões derivadas e *entity lookups* governados; use opções estáticas (`optionItems`/`optionEnum`) para domínios fechados.
- Centralize caminhos e chaves de fonte no `ApiPaths` do host.
- Mantenha `filterField` explícito quando o nome do campo de filtro diferir da `key` da fonte.
- Use `dependsOn` + `dependencyFilterMap` para cascatas declarativas; nunca escreva callbacks manuais de recarga no frontend.
- Use `excludeSelfField = true` quando a fonte não deve se autofiltrar (ex.: filtros facetados em dashboards).
- Para `OptionDTO`, mantenha o mapeamento canônico `id` / `label` (no Angular, `optionValueKey = "id"` e `optionLabelKey = "label"` quando aplicável).
- Publique `display.statusLabelMap` e `display.statusToneMap` quando o status precisar de rótulo localizado e destaque visual — nunca traduza nem substitua o código canônico avaliado por `selectionPolicy`.
- Em providers externos, sobrescreva `getOptionSourceDatasetVersion(sourceKey)` para não acoplar o header `X-Data-Version` a consultas na tabela JPA do recurso hospedeiro.

### Problemas comuns e soluções

| Sintoma | Causa provável e correção |
| --- | --- |
| Endpoint retorna `404` | Confirme que o controller herda de `AbstractResourceController`, `AbstractReadOnlyResourceController` ou `AbstractResourceQueryController`, que o `OptionSourceRegistry` está exposto no serviço e que a `sourceKey` coincide exatamente. |
| Opções não aparecem no frontend | Verifique se o nome do campo no DTO/FilterDTO coincide com `effectiveFilterField()` (ou `key`) e inspecione `/schemas/filtered?path=...` para confirmar a presença de `x-ui.optionSource`. |
| Busca não funciona ou retorna `422` | Verifique `allowSearch = true`, `minSearchChars` e `searchMode` na `OptionSourcePolicy`; se houver 2+ `searchStrategies` sem `defaultSearchStrategy`, envie `searchStrategy` explicitamente. |
| Paginação rejeitada (`422`) | Envie `page` e `size` na query string respeitando `policy.maxPageSize` e `praxis.pagination.max-size`. |
| Cascata não filtra | Confirme que toda chave de `dependencyFilterMap` está declarada em `dependsOn` e teste `POST .../options/filter` com os campos mapeados dentro de `filter`. |
| Performance lenta | Avalie índices no banco para colunas usadas em *distinct* e `searchPropertyPaths`; use `cacheable = true` quando apropriado ao escopo da requisição. |
| Falha na inicialização | Descriptors inválidos (ex.: `key` vazia, `sourceKey` com caracteres inválidos fora de `[A-Za-z0-9._-]`, ou `dependencyFilterMap` fora de `dependsOn`) lançam `IllegalArgumentException` na criação. |

### Como testar manualmente (`curl`)

- **Filtro de opções (envelope canônico + paginação na query string):**

```bash
curl -X POST "http://localhost:8080/api/human-resources/vw-analytics-folha-pagamento/option-sources/universo/options/filter?page=0&size=10" \
  -H "Content-Type: application/json" \
  -d '{"filter": {}, "search": "Marvel"}'
```

Esperado: `Page<OptionDTO>` com `content[].id` e `content[].label`.

- **Reidratação simples por IDs:**

```bash
curl "http://localhost:8080/api/human-resources/vw-analytics-folha-pagamento/option-sources/universo/options/by-ids?ids=Marvel&ids=DC"
```

Esperado: array JSON *top-level* `List<OptionDTO>` preservando a ordem solicitada; IDs inexistentes são omitidos e nunca aparecem itens `null`.

- **Reidratação contextual por IDs:**

```bash
curl -X POST "http://localhost:8080/api/companies/option-sources/company/options/by-ids" \
  -H "Content-Type: application/json" \
  -d '{"filter": {"groupId": 10}, "filters": [{"field": "status", "operator": "equals", "value": "ACTIVE"}], "ids": ["1", "2"]}'
```

Esperado: `List<OptionDTO>` preservando a ordem dos IDs encontrados dentro do contexto informado em `filter` e validado contra `filters`.

- **Inspecionar `x-ui.optionSource` no schema filtrado (`path` ou `resourcePath` obrigatório):**

```bash
curl "http://localhost:8080/schemas/filtered?path=/api/human-resources/vw-analytics-folha-pagamento/filter&operation=post&schemaType=request"
```

- **Inspecionar o catálogo completo de option-sources do recurso dono no domínio semântico:**

```bash
curl "http://localhost:8080/schemas/domain?resource=human-resources.vw-analytics-folha-pagamento"
```

### Logs úteis

- Ative logs em `org.praxisplatform.uischema` para inspecionar resolução de descriptors, validação de requests e publicação em schemas.
- No frontend Angular, verifique o painel de rede e o console para confirmar o payload normalizado e o envelope enviado.

---

## 11. Exemplos avançados

### Integrando `DISTINCT_DIMENSION` com `StatsFieldRegistry`

Para fontes `DISTINCT_DIMENSION`, o `StatsFieldRegistry` imutável do recurso fornece os caminhos estatísticos elegíveis que alimentam o executor de option-sources:

```java
@Override
public StatsFieldRegistry getStatsFieldRegistry() {
    return StatsFieldRegistry.builder()
            .categoricalGroupByBucket("universo", "universo")
            .build();
}
```

Em seguida, registre a fonte correspondente no `OptionSourceRegistry` com `OptionSourceType.DISTINCT_DIMENSION`. Isso reaproveita a governança e os mapeamentos de caminho definidos para analytics nas opções filtradas.

### Enriquecendo `OptionDTO.extra` em um provider customizado

Como `OptionDTO<ID>(ID id, String label, Map<String, Object> extra)` é um `record` Java imutável, para acrescentar atributos adicionais públicos (como `count` de ocorrências), construa um novo `OptionDTO` dentro do seu `OptionSourceProvider` customizado (consulte [Implementando OptionSourceProvider externo](OPTION-SOURCE-PROVIDER-SPI.md)):

```java
Page<OptionDTO<Object>> enriched = options.map(option ->
        new OptionDTO<>(option.id(), option.label(), Map.of("count", 42)));
```

---

## 12. Checklist de revisão e glossário

### Checklist antes de abrir PR

- [ ] Caminhos e `sourceKey` centralizados no `ApiPaths` do host (sem URLs soltas em DTOs).
- [ ] `OptionSourceType` coerente com a necessidade (domínios fechados usam `optionItems`/`optionEnum`, não endpoint remoto).
- [ ] Toda chave de `dependencyFilterMap` está declarada em `dependsOn`.
- [ ] Escopo de linha garantido no servidor (`resolveResourceFilterAccessScope()` para `/options/filter`, `normalizeOptionSourceFilter(...)` para option-sources JPA, ou `OptionSourceExecutionContext` em `PROVIDER_REQUIRED`).
- [ ] Reidratação `by-ids` (`GET` ou `POST` contextual) testada preservando ordem e respeitando escopo.
- [ ] Em `RESOURCE_ENTITY`, `selectionPolicy` usa códigos canônicos e rótulos/tons visuais ficam em `display.statusLabelMap` / `statusToneMap`.
- [ ] `/schemas/filtered?path=...` publica `x-ui.optionSource` esperado e `/schemas/domain?resource=...` publica o catálogo sem vazar detalhes internos do provider.

### Glossário rápido

- **`OptionDTO<ID>`:** projeção leve imutável `(id, label, extra)` usada em todos os endpoints de options e option-sources.
- **`OptionSourceDescriptor`:** declaração canônica de uma fonte de opções no `OptionSourceRegistry` (tipo, caminho, políticas, dependências, lookup e contrato runtime).
- **`OptionSourceRuntimeContract`:** contrato público de transporte publicado em `x-ui.optionSource` (`filterEndpoint`, `byIdsEndpoint`, `selectedReloadPolicy`, `invalidSortPolicy`).
- **`EntityLookupDescriptor`:** metadado rico para `RESOURCE_ENTITY` (caminhos de código/descrição/status, `selectionPolicy`, `display`, `detail`, `filtering` e `dialog`).
- **`ResourceFilterAccessScope<E>`:** escopo de acesso por linha resolvido no servidor (`unrestricted`, `restricted`, `denied`) aplicado via `resolveEffectiveFilterAccessScope()` em `/filter`, `/filter/cursor`, `/locate`, `/all`, `/export`, `/stats/*`, `/options/filter` e *option-sources* JPA do recurso.
- **`PROVIDER_REQUIRED`:** modo de execução que impede fallback JPA e exige um `OptionSourceProvider` dedicado.
- **Omnibox:** tokenização multi-token por espaço (até 8 tokens no executor JPA) aplicada na busca textual descritiva sobre `searchPropertyPaths`.

### Leituras relacionadas

- [Caminhos de API e fontes de opções](API-PATHS-E-OPTION-SOURCES.md)
- [Implementando OptionSourceProvider externo](OPTION-SOURCE-PROVIDER-SPI.md)
- [Autoria de metadados semânticos](SEMANTIC-METADATA-AUTHORING.md)
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md) · [Hub de Conceitos Fundamentais](../concepts/index.md)
- [RFC `x-ui.optionSource`](../spec/x-ui-option-source-rfc.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos e Schemas:** [OpenAPI Specification 3.0 (`Specification Extensions`)](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/) · [RFC 3986 — URI](https://datatracker.ietf.org/doc/html/rfc3986)
- **HTTP, Projeções e Segurança:** [RFC 9110 — HTTP Semantics](https://datatracker.ietf.org/doc/html/rfc9110) · [DTO — PoEAA](https://martinfowler.com/eaaCatalog/dataTransferObject.html) · [OWASP API Security Top 10 — API1:2023 (BOLA)](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/) · [OWASP API3:2023 (BOPLA)](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/)
