# Praxis Metadata Starter — Visão Arquitetural

A **Praxis Platform** é uma **plataforma semanticamente orientada para aplicações corporativas *AI-native***, na qual recursos, regras, ações, dados e políticas são descritos uma única vez e operados por **interfaces tradicionais, interfaces generativas, agentes de IA e integrações** — construindo aplicações que, por definição, já nascem legíveis e operáveis por IA dentro de limites determinísticos e *fail-closed*.

Dentro dessa arquitetura, o **`praxis-metadata-starter`** é o módulo Spring Boot canônico (Java 21, Spring Boot 3.5 e Springdoc OpenAPI 3.0) responsável pela semântica de recursos, contratos estruturais, descoberta contextual e governança de domínio no backend. Ele transforma recursos REST em **contratos autodescritivos (*self-describing APIs*)** organizados sobre cinco pilares (**`resource` + `surface` + `action` + `capability` + `HATEOAS`**), publicando:

- OpenAPI 3.0 enriquecido com extensões `x-ui` e `x-domain-governance`
- `/schemas/filtered` como fonte estrutural única da verdade (`request` e `response`)
- `/schemas/catalog` e `/schemas/domain` como superfícies documental, ontológica e de governança
- `/schemas/surfaces` e `/schemas/actions` como descoberta semântica de experiências e comandos de negócio
- `/{resource}/capabilities` e `/{resource}/{id}/capabilities` como snapshot agregado contextual
- `POST /{resource}/filter`, `/filter/cursor`, `/locate`, `/options/filter`, `/option-sources/{sourceKey}/options/*`, `/export` e `/stats/*`
- `RestApiResponse` com Spring HATEOAS efetivo (`_links`) e `/praxis/cockpit` embarcado para inspeção visual do serviço

---

## 1. Superfícies Canônicas Publicadas

```mermaid
flowchart LR
    host["Host Spring Boot (@ApiResource, DTOs, Services, Registries)"] --> enrich["Auto-configuração e Enriquecimento OpenAPI (x-ui / x-domain-governance)"]
    enrich --> openapi["OpenAPI 3.0 por Grupo"]
    openapi --> filtered["/schemas/filtered"]
    openapi --> catalog["/schemas/catalog e /schemas/domain"]
    openapi --> surfaces["/schemas/surfaces"]
    openapi --> actions["/schemas/actions"]
    surfaces --> caps["/{resource}/capabilities e /{resource}/{id}/capabilities"]
    actions --> caps
    openapi --> caps
    filtered --> uiTrad["Interfaces Tradicionais (@praxisui/*)"]
    filtered --> uiGen["Interfaces Generativas / Compostas"]
    catalog --> agents["Agentes de IA Governados e RAG"]
    caps --> uiTrad
    caps --> uiGen
    caps --> agents
    caps --> http["Integrações HTTP / Clientes de API"]
    caps --> cockpit["Praxis Cockpit (/praxis/cockpit)"]
```

| Superfície / Endpoint | Controller Responsável | Papel Arquitetural | Consumidores Principais |
| --- | --- | --- | --- |
| `GET /v3/api-docs/{group}` | Springdoc + customizers do starter | Documento OpenAPI 3.0 enriquecido com `x-ui` e `x-domain-governance`, isolado por grupo | Springdoc, Swagger UI e resolvedores internos |
| `GET /schemas/filtered` | `ApiDocsController` | **Contrato estrutural canônico** (`request`/`response`), `properties.*.x-ui`, `x-ui.resource`, `ETag` e `X-Schema-Hash` | Runtime Angular (`@praxisui/*`) e renderizadores dinâmicos |
| `GET /schemas/catalog` | `DomainCatalogController` | Catálogo documental resumido com operações, parâmetros, exemplos, `resourceVisual`, `resourceCapabilities` e `schemaLinks` | Portais documentais, descoberta de recursos e ingestão RAG |
| `GET /schemas/domain` | `SemanticDomainCatalogController` | Catálogo semântico *AI-operable* (`praxis.domain-catalog/v0.2`) com ontologia de conceitos, governança, linhagem, fatos, determinações, regras e `optionSources` (`?strict=true` *fail-closed*) | Agentes de IA, `praxis-config-starter` e auditoria semântica |
| `GET /schemas/surfaces` e `GET /{resource}/{id}/surfaces` | `SurfaceCatalogController` / `AbstractResourceQueryController` | Descoberta semântica de experiências (`@UiSurface`: projeções 360°, formulários parciais, visões analíticas e sub-coleções `relatedResource`) | Interfaces compostas, Cockpit e assistentes semânticos |
| `GET /schemas/actions` e `GET /{resource}/{id}/actions` | `ActionCatalogController` / `AbstractResourceQueryController` | Descoberta de comandos explícitos de negócio (`@WorkflowAction`) com protocolo `execution`, risco, pré-condições (`If-Match`, `Idempotency-Key`) e projeção bulk | Runtime de UI, Cockpit e orquestradores |
| `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities` | `AbstractResourceQueryController` (`CapabilityService`) | Snapshot agregado contextual combinando suporte estrutural (`canonicalOperations`) e disponibilidade efetiva (`operations`, `surfaces`, `actions`, `stats`) | Frontend oficial, Cockpit, agentes e clientes HTTP |
| `GET /praxis/cockpit` | `PraxisCockpitController` | Cockpit visual automático empacotado em `META-INF/resources/praxis/cockpit` para inspeção de recursos, fluxos e contratos | Desenvolvedores, arquitetos, QA e produto |

### `resourcePath` vs. `resourceKey`

O starter separa explicitamente o endereço HTTP da identidade lógica do recurso:

- **`path` / `resourcePath`** define onde o recurso responde no transporte HTTP (por exemplo, `/api/workforce/employees`).
- **`resourceKey`** define a identidade semântica estável do recurso na plataforma (por exemplo, `workforce.employees`).

Reorganizações de rota, versionamento de API ou proxies podem alterar o `path`, mas o `resourceKey` permanece estável para conectar `/schemas/domain`, `/schemas/surfaces`, `/schemas/actions`, `/capabilities` e referências cruzadas (`@ResourceReference`).

---

## 2. Modelo de Recursos e Hierarquia de Classes Base

No modelo *resource-oriented* do starter, um recurso não combina leitura, escrita e filtro em uma única estrutura genérica. O contrato público separa DTOs especializados por intenção operacional:

- **`ResponseDTO`** — projeção de leitura, apresentação tabular (`@TableView`), micro-visualizações (`@MicroVisualization`), memória de cálculo (`@CalculationMemory`), governança (`@DomainGovernance`) e identidade (`@ResourceIdentity`)
- **`CreateDTO`** — payload de criação com regras de obrigatoriedade, validações Jakarta e agrupamento visual (`@UISchema`, `@FormLayout`)
- **`UpdateDTO`** — payload de atualização total ou parcial controlada, podendo utilizar `PartialUpdateInput` em `PATCH` tipados para distinguir omissão de `null` explícito
- **`FilterDTO`** — critérios declarativos implementando `GenericFilterDTO` e anotados com `@Filterable`
- **DTOs especializados** — `DraftDTO` para duplicação assistida (`duplicate-draft`) e DTOs próprios para comandos de `@WorkflowAction` ou manutenções parciais de `@ResourceIntent`

### DTOs como Contrato Público

A entidade JPA fundamenta persistência, integridade relacional e consultas de infraestrutura, enquanto os DTOs expressam decisões explícitas de contrato: o que é lido, escrito, filtrado, mascarado, validado, explicado via `@UISchema` e exposto em `surfaces` e `capabilities`. `ResourceMapper` (tipicamente implementado com MapStruct) materializa a fronteira entre entidade e DTO sem expor o modelo de persistência diretamente na API HTTP.

### Hierarquia Canônica de Controllers e Services

| Perfil do Recurso | Controller Base (`controller.base`) | Service Base / Contrato (`service.base`) | Semântica e Comportamento |
| --- | --- | --- | --- |
| **Base comum de consulta e discovery** | `AbstractResourceQueryController` | `AbstractBaseQueryResourceService` / `BaseResourceQueryService` | Consulta por ID, listagem, `/filter`, `/filter/cursor`, `/locate`, `/options/filter`, `/option-sources/{sourceKey}/options/{filter,by-ids}`, `/export`, `/stats/*`, `/surfaces`, `/actions`, `/capabilities` e helpers (`filterRelatedChildResource`, `executeVersionedItemPatch`, `executeVersionedItemCommand`) |
| **Somente leitura (Views / Radares)** | `AbstractReadOnlyResourceController` | `AbstractReadOnlyResourceService` | Marca `x-ui.resource.readOnly = true` mantendo filtros, analytics, exportação, HATEOAS e discovery coerentes |
| **Somente criação** | `AbstractCreateResourceController` | `BaseCreateResourceService` | Expõe criação (`POST`) sobre a base de consulta, sem endpoints de atualização ou exclusão |
| **Criação e atualização** | `AbstractCreateUpdateResourceController` | `BaseCreateUpdateResourceService` | Expõe criação (`POST`) e atualização (`PUT`) com controle de versão, sem exclusão |
| **Delete unitário (sem lote)** | `AbstractUnitDeleteResourceController` | `BaseUnitDeleteResourceService` | Publica `DELETE /{id}` sem expor `DELETE /batch` |
| **Ciclo de vida mutável completo** | `AbstractResourceController` | `AbstractBaseResourceService` (ou `BaseResourceService`) | Consulta, criação, atualização e exclusão com hooks transacionais (`create`, `update`, `delete`, lote) e suporte opcional a serviços não-JPA |
| **Rascunho duplicável (opt-in)** | `AbstractDuplicateDraftResourceController` | `DuplicateDraftResourceService` / `DuplicateDraftResourceCommandService` | Expõe `POST /{resource}/{id}/duplicate-draft` não persistente devolvendo `RestApiResponse<DraftDTO>` (com `@DraftCleared`) |
| **Operações em lote governadas** | `AbstractBulkGovernedResourceController` / `AbstractBulkGovernedDuplicateDraftResourceController` | `BulkDomainResourceAdapter` + `JpaResourceBulkEngine` | Expõe as nove rotas canônicas do protocolo declarativo de lote (`evaluation`, `proposal`, `confirm`, `execution`, `results`, `cancel`) |
| **Comandos de coleção** | `AbstractCollectionCommandResourceController` | Contrato específico do host | Recursos voltados a comandos explícitos em nível de coleção sem ciclo próprio de consulta e manutenção de registros |

### Infraestrutura de Domínio e Persistência

Além dos controllers e services base, o núcleo de recurso fornece blocos reutilizáveis para integridade transacional e isolamento:

- **`BaseResourceRepository<E, ID>`**: repositório Spring Data JPA base com suporte a `JpaSpecificationExecutor`.
- **`ResourceRepresentationMaterializer` (`AnnotationDrivenResourceRepresentationMaterializer`)**: preserva `_links`, actions e capabilities ao materializar representações filhas em `RestApiResource<ChildDto>` dentro de surfaces de outro recurso.
- **`CompositeResourceId` (`CompositeIdConverter`, `CompositeIdJacksonModule`)**: serialização e conversão HTTP/JPA determinísticas para chaves primárias compostas.
- **`ResourceFilterAccessScope`, `assertEntityAccessAllowed` e `assertEntitiesAccessAllowed`**: isolamento multi-tenant e *row-scope* no servidor aplicado antes de paginação, `locate`, `includeIds`, `stats` e `export`.
- **`EffectiveDatedResourceSupport`**: suporte determinístico a intervalos de vigência inclusivos (`effectiveFrom`, `effectiveTo`) com detecção de sobreposição, encerramento automático de vigência aberta e especificações `effectiveOn` / `asOfDate`.
- **`ResourceMutationContext` e `VersionedCreateUpdateResourceService`**: propagação da origem de admissão da mutação (direta, avaliação ou confirmação em lote) e controle de versão otimista com `ETag` / `If-Match`.

---

## 3. Camadas Internas e Auto-Configuração

### Auto-Configuração Spring Boot

As classes abaixo são registradas em `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`:

1. **`PraxisMetadataAutoConfiguration`** (`before = SpringDocConfiguration.class`): registra o component scan base, `DynamicSwaggerConfig` (grupos automáticos por `@ApiResource` e `@ApiGroup`), o grupo fallback `application` (configurável por `praxis.openapi.application-group.enabled`), `ResourceVersionEtagService` (quando `praxis.resource-version.etag.secret` está definido) e `ResourceVersionScopeProvider`.
2. **`OpenApiUiSchemaAutoConfiguration`**: instancia o pipeline OpenAPI/`x-ui`, `ApiDocsController`, `DomainCatalogController`, `SemanticDomainCatalogController`, `SurfaceCatalogController`, `ActionCatalogController`, `CapabilityService`, `OptionSourceRegistry` e executores, `CollectionExportExecutor`, `ReactiveDeterminationDefinitionRegistry`, `CustomFieldSchemaEnricher`, `ResourceFactCatalogProvider`, `UiAnalyticsOpenApiCustomizer` e validadores estáticos.
3. **`OpenApiResponseGenerationAutoConfiguration`**: instala `GenerationScopedGenericResponseService` antes da configuração MVC padrão do Springdoc, isolando a geração de respostas por grupo sem vazar componentes entre grupos OpenAPI.
4. **`OpenApiWriterAutoConfiguration`**: ativa `OrderedOpenApiJsonResponse` quando `springdoc.writer-with-order-by-keys=true` para serialização ordenada de documentos OpenAPI.
5. **`PraxisBulkWebAutoConfiguration`**: registra `PraxisBulkProtocolHttpMessageConverter`, `BulkOperationIdentityDiscovery`, `BulkOperationStatusLookup` e a síntese dos schemas de avaliação bulk no OpenAPI, mantendo apenas a composição de protocolo HTTP sem executar migrações de banco nem iniciar workers automaticamente.
6. **`BulkOperationLifecycleAutoConfiguration`**: ativação condicional opt-in (controlada por `praxis.bulk.lifecycle.enabled`) quando `BulkControlPlaneInfrastructure` e `BulkExecutionInfrastructure` estão presentes no contexto, habilitando `GovernedOpenApiPublicationFilter` (com `BulkOpenApiGuardMode` `GLOBAL_STRICT` ou `BULK_SCOPED` via `praxis.bulk.lifecycle.openapi-guard-mode`), fotografia imutável de OpenAPI, `BulkPublicationAdminController` e `BulkPublicationJobService` (incluindo convergência via `praxis.bulk.lifecycle.startup-convergence`).

### Enriquecimento e Resolução de Contrato OpenAPI e Schema

- **Enriquecimento OpenAPI (`extension`, `analytics`, `openapi`, `validation`)**:
  - `CustomOpenApiResolver` traduz `@UISchema`, `UISchemaPreset`, `@UiOption`, annotations tipadas (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`), `@MicroVisualization`, `@DomainGovernance`, `@DomainLineage`, `@Filterable`, `@CustomFields`, `@BulkEditable` e Bean Validation em `x-ui` e `x-domain-governance`.
  - `FilterFieldMetadataInheritanceSupport` propaga automaticamente formatação numérica, monetária e temporal para filtros compatíveis em `FilterDTO`.
  - `DateRangeShortcutSchemaEnricher` (via `DateRangeShortcutProvider` SPI) e `FilteredSchemaAuthorizationEnricher` SPI aplicam enriquecimentos dinâmicos por requisição sobre `/schemas/filtered`.
  - `UiAnalyticsOpenApiCustomizer`, `RelatedResourceResponseSchemaCustomizer`, `BulkResourceOperationIdCustomizer` e `PraxisExpressionValidationOpenApiCustomizer` completam o documento com projeções analíticas, sub-coleções, IDs de lote e validação estática de expressões.
- **Leitura, Cache e Prewarm (`openapi`, `util`)**:
  - `OpenApiDocumentService` (`CachedOpenApiDocumentService`) e `OpenApiDocumentReaders` realizam leituras *zero-copy* com tokens leves por grupo e época de publicação, preservando isolamento sob concorrência.
  - `OpenApiGroupResolver` aplica estratégia de *best match* para mapear um `path` HTTP ao grupo OpenAPI mais específico.
  - `OpenApiDocumentWarmup` permite prewarm assíncrono após `ApplicationReadyEvent` (`praxis.openapi.prewarm.enabled=true` em conjunto com `app.openapi.internal-base-url`).
  - Em hosts multi-grupo de grande porte, `praxis.openapi.application-group.enabled=false` desabilita o grupo catch-all `application`; nesse modo, `GET /schemas/catalog` passa a exigir `group` ou `path` explícito caso não exista um bean customizado `praxisMetadataApplicationOpenApi`.
- **Resolução de Operações e Projeções Estruturais (`openapi`, `schema`)**:
  - `CanonicalOperationResolver` (`OpenApiCanonicalOperationResolver`) e `BatchCanonicalOperationResolver` (compatível com proxies Spring AOP) resolvem `operationId`, `path` e método HTTP sem heurísticas de prefixo.
  - `SchemaReferenceResolver` (`FilteredSchemaReferenceResolver`) e `FilteredSchemaProjection` produzem referências estáveis para `/schemas/filtered`.
  - `ApiResourceIdentityResolver`, `ApiResourceQuickFilterResolver`, `FormLayoutMetadataResolver`, `CalculationMemoryMetadataResolver`, `DomainLineageResolver` e `DomainSchemaGovernance` extraem identidade, filtros rápidos, layout, memória de cálculo, linhagem e governança diretamente do contrato tipado.

### Publicação de Docs, Discovery e Cockpit

- **`ApiDocsController`** (`/schemas/filtered`): orquestra a resolução da operação, extração do schema de `request` ou `response`, injeção de `x-ui.resource` e cálculo de `ETag` e `X-Schema-Hash`.
- **`DomainCatalogController`** (`/schemas/catalog`): sintetiza um resumo documental do grupo OpenAPI com parâmetros, exemplos e `schemaLinks`.
- **`SemanticDomainCatalogController`** (`/schemas/domain`): publica o grafo semântico `praxis.domain-catalog/v0.2` compilado por `SemanticDomainCatalogService`.
- **`SurfaceCatalogController`** (`/schemas/surfaces`) e **`ActionCatalogController`** (`/schemas/actions`): publicam os catálogos semânticos de superfícies UX e comandos de negócio.
- **`PraxisCockpitController`** (`/praxis/cockpit`): serve a entrada do Cockpit embarcado no JAR do starter.

---

## 4. Fluxo Estrutural (`/schemas/filtered`)

```mermaid
sequenceDiagram
    participant DTO as "DTOs e Anotações"
    participant Resolver as "CustomOpenApiResolver"
    participant DocsSvc as "OpenApiDocumentService"
    participant Docs as "ApiDocsController"
    participant Runtime as "Consumidor (UI / Cliente)"

    DTO->>Resolver: "@UISchema, @DomainGovernance, Bean Validation e Registries"
    Resolver->>DocsSvc: "Enriquece documento OpenAPI com x-ui e x-domain-governance"
    Runtime->>Docs: "GET /schemas/filtered (path, operation, schemaType, If-None-Match)"
    Docs->>DocsSvc: "Resolve grupo e lê documento OpenAPI do grupo"
    Docs->>Docs: "Projeta request/response, x-ui.resource, formLayout e optionSource"
    Docs-->>Runtime: "200 OK / 304 Not Modified (ETag, X-Schema-Hash e JSON Schema)"
```

`/schemas/filtered` é a única fonte estrutural da verdade consumida por renderizadores dinâmicos e clientes tipados. Cada payload entrega:

- **Metadados de campo (`properties.*.x-ui`)**: tipo, `FieldControlType`, `UISchemaPreset`, `DateGranularity`, `NumericFormat` (`YEAR` sem separador, `FRACTION` promovendo `percentage`, `INTEGER`, `CURRENCY`), opções estáticas (`@UiOption` ou `optionEnum` com promoção automática de escalares para `select`), `CompositeResourceId` (`compositeIdComponents`/`compositeIdSeparator`), restrições Jakarta convertidas em `x-ui.validation`, `x-ui.optionSource`, `x-ui.fieldAccess`, `@MicroVisualization` (`emptyText` separado de `fallbackText`) + `@Threshold`, annotations tipadas (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`) e `presentationRules`.
- **Metadados do recurso (`x-ui.resource`)**: `idField`, `idFieldValid`, `readOnly`, `capabilities`, identidade `@ResourceIdentity`, ligações `@ResourceReference` (para Quick View 360° e drawers) e `@QuickFilter`.
- **Projeções estruturais especializadas**:
  - `x-ui.formLayout` (`@FormLayout`, `@FormLayoutSection`, `@FormLayoutStep`) em schemas de comando ou leitura unitária.
  - `x-ui.calculationMemory` (`@CalculationMemory`, `@CalculationTrail`, `@CalculationStep`) exclusivamente em `schemaType=response` para explicabilidade de cálculos.
  - `x-ui.reactiveDeterminations` exclusivamente no schema de request exato, mantendo tenant, fatos e regras fora do schema público.
  - `x-ui.customFieldsContainer` (`@CustomFields`) para campos dinâmicos por tenant.
- **Revalidação condicional**: `ETag` forte, `X-Schema-Hash` determinístico, suporte a `If-None-Match` e cabeçalho `Vary` consistente entre `200` e `304` (com `Cache-Control: private` quando há atalhos dinâmicos via `DateRangeShortcutProvider` ou enriquecimento por autorização).

---

## 5. Fluxo Semântico, Discovery e Disponibilidade Contextual

```mermaid
sequenceDiagram
    participant Decl as "@ApiResource / @UiSurface / @WorkflowAction"
    participant Snapshot as "ResourceStateSnapshotProvider"
    participant Catalogs as "Surface / Action / Domain Services"
    participant Caps as "CapabilityService"
    participant Client as "Cliente Semântico"

    Decl->>Catalogs: "Registra recursos, superfícies e comandos"
    Client->>Caps: "GET /{resource}/capabilities ou /{resource}/{id}/capabilities"
    Caps->>Snapshot: "Carrega ResourceStateSnapshot único por chamada"
    Caps->>Catalogs: "Avalia surfaces, actions, operations e stats no contexto atual"
    Caps-->>Client: "Retorna CapabilitySnapshot agregado (suporte + availability)"
```

### Separação entre Suporte Estrutural e Disponibilidade Contextual

- **`canonicalOperations` (`ResourceStructuralCapabilities`)**: descreve o que o recurso suporta estruturalmente segundo o contrato HTTP e as anotações declaradas (nunca representa permissão de execução).
- **`capabilities.operations` (`DefaultCapabilityService` + `DefaultResourceAvailabilityService`)**: combina suporte estrutural com disponibilidade contextual por principal, estado da entidade e regras do host (`ResourceOperationAvailabilityProvider`, `SurfaceAvailabilityRule`, `ActionAvailabilityRule`), compartilhando um único `ResourceStateSnapshot` por requisição para evitar consultas N+1.
- **Distinção entre `@ApiResource`, `@ResourceIntent`, `@UiSurface` e `@WorkflowAction`**:
  - `@ApiResource` define o ciclo de vida canônico do recurso.
  - `@ResourceIntent` qualifica um `PATCH` de manutenção parcial de subdomínio com DTO próprio, vinculado a uma `@UiSurface` de `SurfaceKind.PARTIAL_FORM`.
  - `@UiSurface` publica experiências semânticas de navegação e leitura (`READ_PROJECTION`, `VIEW`, `CHART`, `PARTIAL_FORM` e sub-coleções `relatedResource` master-detail).
  - `@WorkflowAction` define comandos explícitos de negócio executados via `GovernedResourceCommandExecutor`, com suporte a controle de concorrência (`If-Match` / `ResourceVersionEtagService`), idempotência (`Idempotency-Key`) e store transacional opt-in (`JdbcResourceCommandReceiptStore`).
- **Invariantes de catálogo**:
  - `surfaces` automáticas coexistem com superfícies explícitas do recurso.
  - `actions` dependem de declaração explícita; recursos sem ações respondem `404` em `/{resource}/{id}/actions` quando aplicável, enquanto `capabilities` agrega listas vazias para `surfaces` e `actions` ausentes.
  - Entradas `ITEM` em catálogos globais (`/schemas/surfaces`, `/schemas/actions`) são apenas de descoberta até que exista um `resourceId` concreto.

### Catálogo Semântico de Domínio (`/schemas/domain`)

Produzido por `SemanticDomainCatalogService` e verificado por `DomainCatalogSemanticValidator` no formato **`praxis.domain-catalog/v0.2`**, `/schemas/domain` consolida o vocabulário AI-operable do host sem duplicar schemas estruturais:

- **Identidade e ontologia**: nós `concept` com `ConceptRootBinding`, referências cruzadas (`projectionRole = DEFINITION | REFERENCE`), `metadata.readOnly`, `metadata.capabilities` e `metadata.optionSources`.
- **Governança, linhagem e finalidade legal**: projeção de `@DomainGovernance` (`@AiUsagePolicy`, `DomainGovernancePreset`, `exportable`), `@DomainLineage` (arestas `same_as`, `materializes`, `depends_on`) e `LegalTreatmentPurpose` (`legalPurpose` e `legalBasisRef`).
- **Regras, fatos e determinações**: descritores declarativos de `DomainRuleSetDescriptor` + `RuleDocumentationDescriptor` (incluindo parâmetros de regra, invariantes, valores ativos de tenant e `requiredControlDependencies`), `@ResourceFact` e bindings por operação de `ReactiveDeterminationCatalogSource`.
- **Operação e proteção**: cache LRU limitado em memória (`praxis.domain-catalog.cache.max-entries`, padrão `512`) e parâmetro `?strict=true` para validação *fail-closed* de integridade semântica.

---

## 6. Subsistemas Operacionais do Motor de Recursos

### Filtros Dinâmicos, Paginação Keyset e Lookups Governados

- **Motor de filtros JPA e ordenação *fail-closed* (`filter`, `service.base`)**: `GenericSpecificationsBuilder` compila `GenericFilterDTO` e `@Filterable` de forma *lazy* (apenas campos preenchidos entram no `WHERE`), reutiliza `LEFT JOIN` em caminhos aninhados (`JpaCriteriaPathSupport` com `reuseLeftJoins = true`), compila subqueries correlacionadas `EXISTS` para coleções `@OneToMany` / `@ManyToMany` sem produto cartesiano, gera predicados temporais *SARGable* preservando índices B-Tree e suporta busca ampla multi-atributo (`relations`) e `@QuickFilter` tipado (`@FilterCriterion` / `QuickFilterDescriptor`). Para ordenação segura, `ResourceSortRegistry` aplica resolução *fail-closed* com tradução de `sortPath` e suporte a `LEFT JOIN` sort.
- **Paginação por cursor e escopo (`ResourceKeysetSupport`, `ResourceFilterAccessScope`)**: `POST /{resource}/filter/cursor` e `POST /{resource}/locate` entregam navegação *keyset* determinística vinculada ao `Sort` efetivo e protegida por `ResourceFilterAccessScope`, além de limites configuráveis (`praxis.pagination.max-size`, `praxis.query.by-ids.max`).
- **Lookups governados (`options`)**: `OptionSourceRegistry`, SPI `OptionSourceProvider` (`CompositeOptionSourceQueryExecutor`) e `EntityLookupDescriptor` publicam `x-ui.optionSource` e servem `POST /{resource}/option-sources/{sourceKey}/options/filter` e `GET/POST .../options/by-ids`. Suportam `LookupSelectionPolicy`, `LookupDetailDescriptor`, `LookupDisplayDescriptor`, `LookupFilteringDescriptor`, `LookupDialogDescriptor` (`x-ui.optionSource.dialog`), cascata (`dependsOn` / `dependencyFilterMap`) e normalização server-side sem expor SQL ou detalhes internos do provider.

### Analytics, Receitas Verificadas, Inteligência Estatística e Exportação

- **Agregações analíticas (`stats`)**: `StatsFieldRegistry`, `StatsSupportConfig`, `StatsSupportMode` e `JpaStatsQueryExecutor` executam `POST /{resource}/stats/{group-by,timeseries,distribution,comparison}` com *pushdown* SQL, distinção entre `key` e `label` de bucket, limites de proteção em `StatsProperties` (como `maxComparisonCandidates`, `maxComparisonPeriodDays`, `maxTimeSeriesWindowDays`) e supressão por *k-anonimato* (`minBucketCount`).
- **Projeções declarativas (`analytics`)**: `@UiAnalytics` e `@AnalyticsProjection` publicam `x-ui.analytics` com `crossFilter`, `recordOpen` e `governance.policyRefs`.
- **Receitas analíticas verificadas (`@VerifiedAnalyticalRecipe`)**: publicam indicadores certificados em `GET /{resource}/stats/recipes` e os executam em `POST /{resource}/stats/recipes/{recipeId}` com `lockedCriteria` impostos no servidor, `adjustableParams` restritos por allowlist e carimbo `VerifiedRecipeProvenance`.
- **Inteligência estatística *fail-closed***: `AbstractResourceQueryController` oferece endpoints opt-in (desabilitados por padrão via `StatsSupportMode.DISABLED`) integrados a `praxis-intelligence-contracts` para inferência por coortes (`/stats/inference`), varredura de anomalias (`/stats/anomalies`), simulação estocástica em duas camadas (`/stats/simulation` e `/stats/simulation/jobs`) e busca contrafactual (`/stats/counterfactual` e `/stats/counterfactual/jobs`), exigindo transações de leitura, *k-anonimato* e revalidação de âncoras no servidor.
- **Exportação governada (`exporting`)**: `POST /{resource}/export` utiliza `CollectionExportExecutor` com engines seguros contra *formula injection* (`CsvCollectionExportEngine`, `JsonCollectionExportEngine`, `ExcelCollectionExportEngine` em `.xlsx`), suportando entrega síncrona (com headers `X-Export-*`) ou diferida (`202 Accepted`), allowlist derivada de `@DomainGovernance.exportable` e formatação via `CollectionExportFieldPresentation`.

### Operações em Lote Governadas (Bulk SDK)

O pacote `bulk` e seus auto-configuradores estruturam operações em lote em duas fases (`evaluation -> proposal -> confirm -> execution/results/cancel`) sobre três modos (`BulkMode`):

- **`UNIFORM_UPDATE`**: atualização padronizada de um conjunto de registros selecionados explicitamente (`EXPLICIT`) ou por filtro (`QUERY`).
- **`PER_ITEM_UPDATE`**: edição individualizada em lote de múltiplos itens na mesma confirmação.
- **`DOMAIN_COMMAND`**: execução coletiva de comandos explícitos de negócio (`@WorkflowAction(scope = COLLECTION)` + `@BulkOperation`).

Sobre a fundação JPA (`JpaResourceBulkEngine`, `@BulkEditable`, `@BulkResourceOperations`, marcador `BulkResourceController`), o starter suporta `BulkCapabilityContractProvider` para projetar contratos descritivos de execução bulk em `/capabilities` e `/schemas/actions`, além de `BulkAuthorizationGuard` SPI, guarda de coorte `QUERY` antes da carga de versões correntes, verificação multi-réplica (`proposalGuardAttributes` + `authorizeItemExecution`) e preview não persistente (`dryRun`) com mascaramento e mapeamento canônico de `attributeId`. Hosts que optam pela infraestrutura PostgreSQL durável ativam armazenamento de propostas sob locks, recibos e *fencing* por unidade, *read model* protegido com cursores autenticados AEAD, *worker* durável e ciclo de vida governado de publicação OpenAPI (`BulkOperationLifecycle` com fotografia imutável e `BulkPublicationAdminController`).

### Reatividade, Campos Customizados, Fatos e Ponte de Regras

- **Determinações reativas (`determination`)**: `@ReactiveDetermination` (`@DeterminationInput`, `@DeterminationOutput`, `@DeterminationScope`), `AnnotationDrivenReactiveDeterminationDefinitionProvider` e `ReactiveDeterminationMetadataCompiler` publicam prévias não persistentes com validação de JSON Pointers, escritores sem sobreposição e detecção de ciclos.
- **Campos customizados por tenant (`customfields`)**: `@CustomFields`, `CustomFieldDefinitionProvider`, `CustomFieldSchemaEnricher`, `CustomFieldValidator` e `CustomFieldJpaCriteriaSupport` projetam propriedades JSONB dinâmicas em `/schemas/filtered`, validam expressões JSON Logic via `praxis-rules-engine`, habilitam filtros e participam da exportação governada.
- **Fatos determinísticos (`fact`)**: `@ResourceFact` e `ResourceFactCatalogProvider` descrevem fatos computados, fase de avaliação, política de valor ausente e escopo no catálogo `/schemas/domain`.
- **Ponte de regras governadas**: violações de regras declarativas (`PraxisRuleViolationException`) são traduzidas pelo tratamento global de erros para respostas HTTP estruturadas `409 Conflict` ou `422 Unprocessable Entity` com `fieldErrors`, códigos e proveniência segura.

### Segurança, Multitenancy e Qualidade Estática em Build

- **`security` (`PraxisMetadataRequestMatchers`)**: gera padrões compatíveis com `PathPatternParser` do Spring Security 6.5 para distinguir `POST`s de consulta somente leitura (`readOnlyPostPatterns`) de rotas *stateful* de submissão e consulta de jobs (`intelligenceJobPostPatterns`, `intelligenceJobPollAndCancelPatterns`).
- **`multitenancy`**: oferece `TenantRealmContext`, `TenantRealmRoutingDataSource`, `MultiOrganizationAccessScopeResolver` e `TenantRequestValidationInterceptor` para isolamento de escopo e roteamento por realm/organização.
- **Governança de acesso e projeção `_fieldAccess` (`governance`, `rest`, `surface`)**: `ResourceGovernanceInterceptor` centraliza hooks de admissão e leitura para filtros (`executeFilter`), options, analytics (`wrapStatsQueryExecutor`) e inteligência (`wrapResourceIntelligenceExecutor`), enquanto `RestApiResponse` e `ContextualSurfaceRead` expõem a projeção top-level `_fieldAccess`.
- **Inventário de pontos de decisão (`ResourceDecisionPointCatalogService`)**: deriva automaticamente descritores de operação, ação, surface, lote e projeção/escrita de campos a partir das anotações do starter para consumo por camadas de autorização.
- **Validadores estáticos para JUnit e CI (`authoring`, `validation`, `domain`)**: `SemanticMetadataReviewer`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `OptionSourcePublicationDiagnostics`, `FilterableIndexAdvisor` e `DomainCatalogSemanticValidator` permitem detectar regressões de contrato, expressões inválidas, índices ausentes e lacunas de governança durante o build local.

---

## 7. Spring HATEOAS e Navegação Hipermídia

`RestApiResponse` (`@JsonProperty("_links")`) e `RestApiResource` integram Spring HATEOAS como parte efetiva da semântica pública da API:

- Os links gerados pelos controllers base permanecem sincronizados com a disponibilidade efetiva reportada em `capabilities.operations`, ações, surfaces e `stats-recipes`.
- O starter habilita suporte padrão a headers `Forwarded` e `X-Forwarded-*` para preservar origem, esquema e porta atrás de proxies e *API gateways*.
- Quando o host define `praxis.hateoas.enabled=false`, as respostas omitem `_links` sem comprometer o contrato estrutural de `/schemas/filtered` nem o discovery semântico.

---

## 8. Fronteiras no Ecossistema Praxis e Princípios Arquiteturais

O `praxis-metadata-starter` opera em composição modular e *opt-in* com os sete planos arquiteturais da **Praxis Platform** (descritos de forma completa em [Ecossistema Praxis Platform — Arquitetura Completa e Extensão de Inteligência Estatística](overview/PRAXIS-PLATFORM-ECOSYSTEM.md)):

| Responsabilidade / Domínio | Dono Canônico |
| --- | --- |
| Semântica de recursos backend, vocabulário `x-ui`, `/schemas/filtered`, `/schemas/catalog`, `/schemas/domain`, discovery (`surfaces`/`actions`), `capabilities`, filtros, stats, exportação, bulk e `/praxis/cockpit` | **`praxis-metadata-starter`** *(este repositório público)* |
| Persistência de configuração de UI (`ui_user_config`), `ai_registry`, `api_metadata`, `/api/praxis/config/**`, `/api/praxis/runtime/**`, plano de controle de decisões (`decisionKind = BUSINESS` e `decisionKind = AUTHORIZATION`), agente operacional com `TurnScopedPiiVault`, `AgentSecurityGuard`, projeção `A2UI v1.0` e fachada **MCP** | `praxis-config-starter` / `praxis-config-contracts` |
| Motor determinístico de regras de negócio (JSON Logic de 5 estados, DAG, `RuleSet`, `DecisionBinding`, execução sobre estado não mascarado) | `praxis-rules-engine` |
| Autorização, escopo relacional Kleene 3VL (`DATA_SCOPE`), bloqueio pré-hidratação (`FIELD_WRITE`/`FIELD_USE`), mascaramento LGPD em 7 estratégias (`MASK`), compilação OPA Rego v1 e introspecção Zero-Blueprint de recursos anotados | `praxis-authz-contracts` · `praxis-authz-enforcement-core` · `praxis-authz-opa` · `praxis-authz-starter` |
| Inteligência estatística poliglota *fail-closed* (`praxis.intelligence/v1`): streaming `ndjson+gzip` com chaves de entidade pseudonimizadas (`HMAC-SHA256`), inferência calibrada (7 testes + BH FDR), anomalias robustas (5 detectores + Kleinman Empirical Bayes), simulação QMC Sobol + Iman-Conover revalidada em `BigDecimal`, busca contrafactual validada por regras, taxonomia de 5 classes `EpistemicKind`, *Model Cards* e supressão *k*-anônima | `praxis-intelligence-contracts` · `praxis-intelligence-starter` · `praxis-intelligence-python` |
| Estação dedicada para autoria, simulação pré-publicação, revisão (*maker-checker* 4-olhos) e publicação de regras de negócio e proteção de dados | `praxis-policy-studio` |
| Runtime Angular em 4 níveis progressivos (recursos, tabelas, formulários e gráficos padrão, jornadas compostas, pontes de formulário manual e componentes customizados, além de memória de cálculo e badges epistêmicos) | `praxis-ui-angular` (`@praxisui/*`) |
| Host operacional de referência com PostgreSQL, segurança e provas HTTP ponta a ponta | `praxis-api-quickstart` |

### Integração Poliglota Java ↔ Python da Extensão de Inteligência (`praxis.intelligence/v1`)

1. **Fronteira de Minimização de Dados na JVM:** em inferência e anomalias, `praxis-intelligence-starter` recebe dados do `TabularFrameSource` já filtrados por `ResourceFilterAccessScope`, serializa apenas a allowlist de colunas em streaming `ndjson+gzip` (sem Netty, WebFlux ou Apache Arrow), pseudonimiza as chaves de entidade com `HMAC-SHA256` (chave efêmera zerada ao final) e compara o digest `dataSnapshotSha256` devolvido pelo sidecar Python. Simulação e busca contrafactual enviam agregados, premissas e alavancas, sem linhas individuais. As demais colunas permitidas não são pseudonimizadas, e sua seleção cabe ao host.
2. **Estatística Científica Stateless em Python 3.12:** `praxis-intelligence-python` (`Polars` + `NumPy` + `SciPy` + `Statsmodels` sob `mypy --strict`) executa os 4 motores analíticos sob tetos anti-*compression-bomb* (`413`), bloqueio anti-`NaN`/`Infinity` (`422`) e conformidade com os 11 JSON Schemas Draft 2020-12 de `praxis-intelligence-contracts`.
3. **Verificação Determinística Camada 2 & Regras:** `TwoLayerStochasticSimulationService` revalida cenários-âncora em `BigDecimal` exato (marcando âncoras como `REVALIDATED_DRIFT_EXCEEDED` acima da tolerância de `2%` e abrindo o disjuntor `409 DRIFT_CIRCUIT_OPEN` quando `fail-on-anchor-drift-exceeded=true`), e `RuleValidatedCounterfactualService` filtra candidatos `CANDIDATE_UNVERIFIED` pelo `praxis-rules-engine` antes de qualquer proposta humana.

### Princípios Arquiteturais do Contrato

1. **Fonte estrutural única vs. descoberta semântica**: `/schemas/filtered` define o formato estrutural e os metadados `x-ui` de `request` e `response`; catálogos (`catalog`, `domain`), `surfaces`, `actions` e `capabilities` agregam contexto e links sem duplicar nem redefinir schemas inline.
2. **Semântica declarada, enforcement delegado**: anotações de governança, acesso por autoridade e pontos de decisão publicam metadados auditáveis, enquanto o enforcement real de autorização e de regras de negócio permanece nos serviços do host, no `praxis-authz-starter` e no `praxis-rules-engine`.
3. **Padrões abertos no fio**: todo o contrato HTTP e documental apoia-se em OpenAPI 3.0, JSON Schema Draft 2020-12, JSON Logic, semântica HTTP (`ETag` e `If-Match`, da RFC 9110; `Idempotency-Key`, de Internet-Draft do IETF; Problem Details, da RFC 9457) e HATEOAS (`_links`), permitindo consumo por qualquer stack cliente ou agente.
4. **Fail-closed por padrão**: capacidades sensíveis ou opt-in (inteligência estatística, modo `?strict=true`, edição em lote governada e verificações de disponibilidade) recusam execução quando desabilitadas, incompletas ou sem autorização válida.

---

## 9. Referências

- [README do Repositório](../README.md)
- [Hub de Conceitos Fundamentais (17 Artigos)](concepts/index.md)
- [Ecossistema Completo da Praxis Platform e Inteligência Estatística](overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
- [Guia de Annotations Tipadas `x-ui`](guides/TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [Índice da Documentação](README.md)
- [Índice Estruturado para Crawlers e LLMs (`llms.txt`)](llms.txt)
- [Visão Geral Funcional](overview/VISAO-GERAL.md)
- [Mapa de Pacotes Java](packages-overview.md)
- [Trilha de Guias de Implementação](guides/index.md)
- [Blueprint Completo de um Recurso Praxis (20 Pilares)](guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- [Guia 01 — Backend: Aplicação Nova](guides/GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](guides/GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Ontologia e Catálogo Semântico de Domínio](guides/DOMAIN-CATALOG-ONTOLOGY.md)
- [Core Resource Service, Exportação e Comandos Versionados](guides/CORE-RESOURCE-SERVICE.md)
- [Options e Option-Sources Governadas](guides/OPTIONS-ENDPOINT.md)
- [Exportação Canônica de Coleções](guides/COLLECTION-EXPORT.md)
- [Disponibilidade Contextual Corporativa (Enterprise Availability)](guides/ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Motor Declarativo de Operações em Lote (Bulk)](guides/BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Ponte de Regras Governadas (`decisionKind = BUSINESS`)](guides/GOVERNED-RULE-BRIDGE.md)
- [Receitas Analíticas Verificadas e Inteligência Estatística](guides/VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md)
- [Guia de Conformidade (`CONFORMANCE.md`)](spec/CONFORMANCE.md)
- [Especificação de Determinações Reativas](spec/reactive-determinations.md)
- [Campos Customizados por Tenant e Fatos de Domínio](spec/custom-fields-and-resource-facts.md)
- [Lifecycle Governado de Operações em Lote](spec/BULK-OPERATION-LIFECYCLE.md)
