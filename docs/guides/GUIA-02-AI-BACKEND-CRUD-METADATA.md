# Guia 02 — IA Backend: Recurso Semântico Metadata-Driven no Core Atual

> **Autoria de caminhos:** centralize caminhos reutilizados em constantes de compilação do `ApiPaths` do host (controllers, DTOs/FilterDTOs, comandos e registro de fontes); não espalhe URLs de lookup pelo código. Consulte [Caminhos de API e fontes de opções](API-PATHS-E-OPTION-SOURCES.md).

Este guia orienta a implementação de um recurso backend completo alinhado ao core *resource-oriented* atual do `praxis-metadata-starter`. O princípio central é descrever recursos, regras, ações, dados e políticas **uma única vez**, tornando o novo recurso imediatamente legível e operável por **interfaces tradicionais** (`@praxisui/*`), **interfaces generativas**, **agentes de IA** e **integrações**.

Ele foca no cenário mais frequente do dia a dia: a aplicação Spring Boot já existe (ver [Guia 01](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)) e você — ou uma LLM — precisa adicionar um novo recurso completo no baseline atual sem gerar código esquelético ou fora do padrão.

## Como ler este guia

| Se você precisa... | Vá direto para |
| --- | --- |
| Preparar a entrada mínima e a ordem de geração para uma LLM | [1. Entrada mínima e protocolo de geração](#1-entrada-mínima-e-protocolo-de-geração) |
| Entender a diferença entre `resourcePath` e `resourceKey` | [2. Semântica obrigatória de `resourceKey`](#2-semântica-obrigatória-de-resourcekey) |
| Modelar a árvore de arquivos e os 4 DTOs canônicos (Blueprint de 20 Pilares) | [3. Estrutura de arquivos e DTOs canônicos](#3-estrutura-de-arquivos-e-dtos-canônicos) |
| Criar o repository e escolher entre ID simples e `@EmbeddedId` (`CompositeResourceId`) | [4. Repository e chaves primárias (simples vs. composta)](#4-repository-e-chaves-primárias-simples-vs-composta) |
| Implementar `ResourceMapper`, `Service` (mutável ou read-only) e `Controller` | [5. Mapper, Service e Controller canônicos](#5-mapper-service-e-controller-canônicos) |
| Saber quando adicionar `@ResourceIntent`, `@UiSurface` e `@WorkflowAction` | [6. Evoluindo com `@ResourceIntent`, `@UiSurface` e `@WorkflowAction`](#6-evoluindo-com-resourceintent-uisurface-e-workflowaction) |
| Conferir todos os endpoints herdados automaticamente | [7. Endpoints expostos pelo recurso](#7-endpoints-expostos-pelo-recurso) |
| Ativar concorrência otimista (`@Version` + `ETag`/`If-Match`) sem erros | [8. Concorrência otimista (`@Version` e `VersionedCreateUpdateResourceService`)](#8-concorrência-otimista-version-e-versionedcreateupdateresourceservice) |
| Configurar `@CustomFields`, `@ResourceFact` e `@ReactiveDetermination` | [9. Extensibilidade multi-tenant, fatos e determinações reativas](#9-extensibilidade-multi-tenant-fatos-e-determinações-reativas) |
| Evitar antipadrões, copiar o prompt pronto e revisar o checklist final | [10. Antipadrões, prompt recomendado e checklist](#10-antipadrões-prompt-recomendado-e-checklist) |

---

## 1. Entrada mínima e protocolo de geração

### Entrada mínima para a LLM

Forneça, no mínimo, sete informações antes de solicitar a geração do recurso:

1. Entidade JPA (ou estrutura equivalente).
2. Tipo do ID (`Long`, `UUID`, `String` ou `@EmbeddedId` implementando `CompositeResourceId`).
3. `resourcePath` (centralizado no `ApiPaths` do host).
4. `resourceKey` semântico.
5. Grupo OpenAPI (`@ApiGroup`).
6. Pacote base do módulo.
7. Se o recurso é mutável (CRUD completo ou criação/edição sem exclusão) ou somente leitura (*read-only*).

Exemplo de entrada:

```text
Gere um recurso metadata-driven canônico.

Entrada:
- Entidade: src/main/java/com/example/hr/entity/Employee.java
- ID: Long
- Resource path: /api/human-resources/employees (ApiPaths.HumanResources.EMPLOYEES)
- Resource key: human-resources.employees
- Api group: human-resources
- Pacote base: com.example.hr.employee
- Recurso mutável: sim
```

### Protocolo ordenado de geração

Peça explicitamente para a LLM gerar os artefatos nesta ordem:

1. **DTOs** (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`).
2. **Repository** (`extends BaseResourceRepository<E, ID>`).
3. **Mapper** (`implements ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>`).
4. **Service** (`extends AbstractBaseResourceService<E, ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO>` ou `AbstractReadOnlyResourceService<E, ResponseDTO, ID, FilterDTO>`).
5. **Controller** (`extends AbstractResourceController<ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO>`, `AbstractCreateUpdateResourceController` ou `AbstractReadOnlyResourceController<ResponseDTO, ID, FilterDTO>`).
6. Somente depois, **`@ResourceIntent`**, **`@UiSurface`**, **`@WorkflowAction`** e determinações reativas.

Seguir essa ordem evita os dois erros de compilação mais comuns: controllers referenciando tipos ainda inexistentes e services com ordem trocada de parâmetros genéricos ou sem `ResourceMapper` compatível.

---

## 2. Semântica obrigatória de `resourceKey`

Não trate `resourceKey` como espelho cosmético da URL:

- **`resourcePath`** identifica a rota operacional HTTP (ex.: `/api/human-resources/employees`);
- **`resourceKey`** identifica a identidade semântica estável do recurso (ex.: `human-resources.employees`).

O starter usa `resourceKey` para:

- indexar superfícies do recurso em `/schemas/surfaces`;
- indexar comandos de negócio em `/schemas/actions`;
- compor snapshots de `capabilities` (`/{resource}/capabilities` e `/{resource}/{id}/capabilities`);
- ancorar conceitos no catálogo semântico `/schemas/domain` e herdar automaticamente o dono em `@ResourceFact`.

Mesmo quando o host publica `/schemas/catalog` e `/schemas/domain`, o contrato estrutural de campos continua ancorado em `/schemas/filtered`. Se o recurso continua semanticamente o mesmo, preserve o `resourceKey` mesmo que a URL operacional mude.

---

## 3. Estrutura de arquivos e DTOs canônicos

### Arquivos mínimos do recurso

```text
src/main/java/{base-package}/
|-- dto/
|   |-- {Resource}ResponseDTO.java
|   |-- Create{Resource}DTO.java
|   |-- Update{Resource}DTO.java
|   `-- filter/
|       `-- {Resource}FilterDTO.java
|-- mapper/
|   `-- {Resource}Mapper.java
|-- repository/
|   `-- {Resource}Repository.java
|-- service/
|   `-- {Resource}Service.java
`-- controller/
    `-- {Resource}Controller.java
```

Para recursos *read-only*, remova `Create{Resource}DTO` e `Update{Resource}DTO`.

### Separação dos quatro DTOs canônicos

Nunca reutilize um único DTO para leitura e escrita:

- **`{Resource}ResponseDTO`**: contrato de leitura, com `@Schema` de negócio em PT-BR, `@UISchema` (grupos, ícones em `snake_case` minúsculo, presets, `optionItems`/`optionEnum`), `@DomainGovernance` e exposição explícita do ID retornado pelo controller.
- **`Create{Resource}DTO`**: contrato de `POST`, com `@JsonIgnoreProperties({"id"})` e constraints reais de Bean Validation (`@NotBlank`, `@NotNull`, `@Size`, `@Positive` e `@Valid` em objetos/coleções aninhados; o `@RequestBody` herdado no controller base já aplica `@Valid`).
- **`Update{Resource}DTO`**: contrato de `PUT`, com `@JsonIgnoreProperties({"id"})`, contendo apenas os atributos editáveis via atualização geral (atributos controlados por transições de estado ficam fora do `UpdateDTO` genérico e mudam por `@ResourceIntent` ou `@WorkflowAction`).
- **`{Resource}FilterDTO`**: implementa `GenericFilterDTO` e declara predicados reais com `@Filterable` (`LIKE`, `EQUAL`, `IN`, `BETWEEN`, `IN_LAST_DAYS`, etc.), `@UISchema` e `@Schema`.

A entidade JPA orienta nomes, tipos e relacionamentos, mas não deve ser copiada mecanicamente para o contrato público: resolva primeiro o que pertence a leitura, criação, atualização, filtros e discovery, e materialize a fronteira via `ResourceMapper` (manual ou MapStruct).

> **Regra de Profundidade Funcional e Blueprint de 20 Pilares (Proibido Mutilar o Domínio):**
> Consulte o [Guia 00 — Blueprint Completo (20 Pilares)](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md) (também embarcado no `.jar` em `META-INF/praxis/AI-RESOURCE-BLUEPRINT.md`).
> Não derivar mecanicamente da entidade significa **organizar semanticamente os campos por grupos de UX (`@UISchema(group = ...)`), ocultar colunas secundárias na grade principal (`tableHidden = true`, preservando 5 a 10 colunas visíveis na tabela sem remover os campos do formulário/ficha), proteger atributos controlados por estado (`readOnly = true` no `ResponseDTO` e fora do `UpdateDTO` genérico) e aplicar `@DomainGovernance`**.
> **Nunca ampute 70%–80% das colunas de negócio de uma entidade corporativa nem gere `FilterDTO`s tímidos com apenas 2 ou 3 campos.** Execute a entrega em **3 fases verticais de profundidade 100%** cobrindo os **20 Pilares**:
>
> - **Fase 1:** 100% das colunas de negócio nos DTOs; `@UISchema` com `label` curto (≤ 36 caracteres, sem ponto final); annotations tipadas (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`); `@TableView` e `@FormLayout`; `@MicroVisualization` + `@Threshold`; `@DomainGovernance` + `_fieldAccess` / `ResourceGovernanceInterceptor`; `@ResourceIdentity` completo (`subtitleField`, `metadataFields`); Quick View 360° (`quickViewVisible`/`quickViewOrder` em 4 a 8 campos + `@ResourceReference` com `previewSurfaceId` no título e nas FKs); `EntityLookupDescriptor` rico (`LookupSelectionPolicy`, `LookupDetailDescriptor`, `LookupDisplayDescriptor`, `LookupFilteringDescriptor`, `dependsOn`/`dependencyFilterMap`); `FilterDTO` exaustivo + `@QuickFilter` (mínimo 2 por `@ApiResource` com `@FilterCriterion` tipado) + `ResourceFilterAccessScope`.
> - **Fase 2:** `@UiSurface` (`READ_PROJECTION` para Quick View 360° e coleções filhas com `relatedChildResourceKey`, `PARTIAL_FORM` e `VIEW`); `@ResourceIntent` (`PATCH`); `@WorkflowAction` com `If-Match`/`Idempotency-Key`; operações em lote governadas (`@BulkEditable`, `@BulkResourceOperations`, `@BulkOperation` para `UNIFORM_UPDATE`, `PER_ITEM_UPDATE` e `DOMAIN_COMMAND`, com guarda *fail-closed* via `BulkAuthorizationGuard`); `@ResourceFact`; analytics (`StatsFieldRegistry` + `@UiAnalytics`/`@AnalyticsProjection`) e `CollectionExport` (`CSV`/`JSON`/`EXCEL` com `CollectionExportFieldPresentation`).
> - **Fase 3:** invariantes de negócio transacionais (`409`/`422`); determinações reativas (`@ReactiveDetermination` / `ReactiveDeterminationDefinitionProvider` com `ReactiveDeterminationTriggerMode` e `ReactiveDeterminationFormMode`); integração com `praxis-rules-engine`; `ResourceSortRegistry` (*fail-closed* para `?sort=`); `/praxis/cockpit`; orçamento N+1; e Gate JUnit Nativo (`SemanticMetadataReviewer` incluindo `reviewSortContract`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `FilterableIndexAdvisor` e `OptionSourcePublicationInventory`).

---

## 4. Repository e chaves primárias (simples vs. composta)

### Repository mínimo

```java
public interface EmployeeRepository extends BaseResourceRepository<Employee, Long> {
}
```

Estender `BaseResourceRepository<E, ID>` é obrigatório para encaixar no `AbstractBaseResourceService` / `AbstractReadOnlyResourceService`.

### Chave primária simples (`Long`/`UUID`/`String`) vs. composta (`@EmbeddedId` / `CompositeResourceId`)

O `praxis-metadata-starter` suporta nativamente chaves simples e chaves compostas JPA (`@EmbeddedId` com `@Embeddable` `record` ou classe implementando `CompositeResourceId`):

- **Quando usar `@EmbeddedId` (`CompositeResourceId`):** quando a chave composta de domínio for **imutável** após a criação (ex.: `EmployeeAssignmentId(Long employeeId, Integer assignmentNumber)` ou `OrderItemId(Long orderId, Integer itemSequence)`). No transporte HTTP/JSON/OpenAPI, o starter converte automaticamente o `@Embeddable` para string canônica separada por `:` (`"1001:1"`) em `@PathVariable`, `includeIds`, `options/by-ids`, `OptionDTO<ID>`, option-sources `RESOURCE_ENTITY`, `@Filterable(relation = "id.employeeId")`, ordenação (`sort=id,desc` expandido para os componentes), exportação tabular, HATEOAS e `/schemas/filtered` (`type: "string"`, `format: "composite-id"`, `x-ui.compositeIdComponents`, `x-ui.compositeIdSeparator: ":"`).
- **Distinção entre `@EmbeddedId` e Value Objects `@Embedded`:** classes de chave composta (`CompositeResourceId`, `@EmbeddedId` ou `@IdClass`) são serializadas como `format: "composite-id"`. Classes `@Embeddable` comuns usadas como Value Objects `@Embedded` (ex.: `AddressEmbeddable`, `CostAllocationEmbeddable`) permanecem objetos JSON estruturados nos DTOs e OpenAPI, com navegação segura via `.get(part)` no Criteria JPA (sem `LEFT JOIN` indevido) — **evite** nomear Value Objects `@Embeddable` com sufixos reservados de chave (`Id`, `ID`, `Pk`, `PK`, `Key`, `Chave`), pois `CompositeIdSupport` também classifica classes `@Embeddable` com esses sufixos como identificadores compostos.
- **Contrato UX nos DTOs:**
  - `ResponseDTO`: exponha `EmployeeAssignmentId id` (identidade canônica para seleção, roteamento, edição, exclusão e HATEOAS) **e** mantenha as colunas de negócio individuais (`Long employeeId`, `Integer assignmentNumber`) visíveis e formatadas para leitura/ordenação humana.
  - `CreateDTO`: exponha os campos de negócio separados e editáveis (`@NotNull Long employeeId`, `@NotNull Integer assignmentNumber`) para suportar controles ricos (como lookup `RESOURCE_ENTITY` para `employeeId`) e instancie `new EmployeeAssignmentId(...)` em `ResourceMapper.newEntity(dto)`.
  - `UpdateDTO`: omita os campos da chave primária composta (ou marque-os como `readOnly = true` apenas para contexto) e **nunca** altere `entity.setId(...)` em `applyUpdate`.
- **Quando preferir chave substituta (`Long id`) + constraint `UNIQUE`:** quando as colunas que identificam o registro no negócio forem **editáveis pelo usuário** em `PUT /{id}` (ex.: apontamentos em que a data ou o código podem ser corrigidos na tela), pois JPA/Hibernate proíbe mutar atributos de um `@EmbeddedId` gerenciado.

---

## 5. Mapper, Service e Controller canônicos

### Mapper canônico (`ResourceMapper`)

```java
@Component
public class EmployeeMapper implements ResourceMapper<
        Employee,
        EmployeeResponseDTO,
        CreateEmployeeDTO,
        UpdateEmployeeDTO,
        Long> {

    @Override
    public EmployeeResponseDTO toResponse(Employee entity) {
        // Mapeie todos os campos públicos do ResponseDTO
        ...
    }

    @Override
    public Employee newEntity(CreateEmployeeDTO dto) {
        ...
    }

    @Override
    public void applyUpdate(Employee entity, UpdateEmployeeDTO dto) {
        // Atenção: entity é o 1º parâmetro! Nunca sobrescreva entity.setId(...) nem chaves da rota.
        ...
    }

    @Override
    public Long extractId(Employee entity) {
        return entity.getId();
    }
}
```

Métodos obrigatórios de `ResourceMapper<E, R, C, U, ID>`: `toResponse(E)`, `newEntity(C)`, `applyUpdate(E entity, U dto)` (note que **`entity` é o primeiro parâmetro**) e `extractId(E)`.

### Service canônico mutável (com Analytics e `getDatasetVersion()`)

```java
@Service
public class EmployeeService extends AbstractBaseResourceService<
        Employee,
        EmployeeResponseDTO,
        Long,
        EmployeeFilterDTO,
        CreateEmployeeDTO,
        UpdateEmployeeDTO> {

    private static final StatsFieldRegistry STATS_FIELDS = StatsFieldRegistry.builder()
            .categoricalGroupByBucket("active", "active")
            .temporalTimeSeriesField("hireDate", "hireDate")
            .numericHistogramMeasureField("salary", "salary")
            .build();

    private final EmployeeMapper mapper;

    public EmployeeService(EmployeeRepository repository, EmployeeMapper mapper) {
        super(repository, Employee.class);
        this.mapper = mapper;
    }

    @Override
    protected ResourceMapper<Employee, EmployeeResponseDTO, CreateEmployeeDTO, UpdateEmployeeDTO, Long> getResourceMapper() {
        return mapper;
    }

    @Override
    public Optional<String> getDatasetVersion() {
        return Optional.of("Employee:" + getRepository().count());
    }

    @Override
    public StatsFieldRegistry getStatsFieldRegistry() {
        return STATS_FIELDS;
    }

    @Override
    public StatsSupportConfig getStatsSupportConfig() {
        return StatsSupportConfig.builder()
                .groupBy(StatsSupportMode.AUTO)
                .timeSeries(StatsSupportMode.AUTO)
                .distribution(StatsSupportMode.AUTO)
                .comparison(StatsSupportMode.AUTO)
                .build();
    }
}
```

### Service canônico *read-only*

```java
@Service
public class PayrollViewService extends AbstractReadOnlyResourceService<
        PayrollView,
        PayrollViewResponseDTO,
        Long,
        PayrollViewFilterDTO> {

    private final PayrollViewMapper mapper;

    public PayrollViewService(PayrollViewRepository repository, PayrollViewMapper mapper) {
        super(repository, PayrollView.class);
        this.mapper = mapper;
    }

    @Override
    protected ResourceMapper<PayrollView, PayrollViewResponseDTO, ?, ?, Long> getResourceMapper() {
        return mapper;
    }
}
```

### Controller canônico mutável (com `@ResourceIdentity` e `@QuickFilter`)

```java
@ApiResource(
    value = ApiPaths.HumanResources.EMPLOYEES,
    resourceKey = "human-resources.employees",
    title = "Colaboradores",
    description = "Gestão cadastral, remuneração base e situação operacional de colaboradores.",
    icon = "groups",
    visualTone = "human-resources",
    identity = @ResourceIdentity(
        keyField = "id",
        titleField = "name",
        subtitleField = "email",
        metadataFields = {"departmentName", "hireDate"},
        displayLabelField = "name"
    ),
    quickFilters = {
        @QuickFilter(
            id = "active",
            label = "Ativos",
            icon = "check_circle",
            tone = QuickFilterTone.SUCCESS,
            description = "Colaboradores com vínculo ativo.",
            criteria = @FilterCriterion(field = "active", bool = true)
        ),
        @QuickFilter(
            id = "inactive",
            label = "Inativos",
            icon = "remove_circle_outline",
            tone = QuickFilterTone.NEUTRAL,
            description = "Colaboradores desligados ou com vínculo encerrado.",
            criteria = @FilterCriterion(field = "active", bool = false)
        )
    }
)
@ApiGroup("human-resources")
public class EmployeeController extends AbstractResourceController<
        EmployeeResponseDTO,
        Long,
        EmployeeFilterDTO,
        CreateEmployeeDTO,
        UpdateEmployeeDTO> {

    private final EmployeeService service;

    public EmployeeController(EmployeeService service) {
        this.service = service;
    }

    @Override
    protected EmployeeService getService() {
        return service;
    }

    @Override
    protected Long getResponseId(EmployeeResponseDTO dto) {
        return dto.getId();
    }
}
```

**Regras obrigatórias no controller:**

- Declare `@ApiResource(value = ..., resourceKey = ...)` — **nunca** combine `@RestController` com `@ApiResource` (ela já é meta-anotada com `@RestController` e `@RequestMapping`).
- Declare `@ResourceIdentity` no `ResponseDTO` (fonte única verificada por `SemanticMetadataReviewer`, com 2 a 3 campos em `metadataFields` quando disponíveis); quando também presente em `@ApiResource(identity = ...)`, mantenha os atributos idênticos.
- Use `@ApiGroup(...)` para agrupamento OpenAPI explícito.
- Sobrescreva `getService()` e `getResponseId(ResponseDTO)`.
- **Escolha a base exata para o ciclo de vida do recurso:**
  - `AbstractResourceController` — CRUD completo (consultas + `POST`, `PUT /{id}`, `DELETE /{id}` e `DELETE /batch`);
  - `AbstractDuplicateDraftResourceController` — estende `AbstractResourceController` adicionando duplicação assistida não persistente (`POST /{id}/duplicate-draft`, compatível com `@DraftCleared`);
  - `AbstractBulkGovernedResourceController` e `AbstractBulkGovernedDuplicateDraftResourceController` — estendem as bases acima com o ciclo de vida completo de operações em lote governadas (`@BulkResourceOperations`);
  - `AbstractUnitDeleteResourceController` — estende `AbstractCreateUpdateResourceController` adicionando apenas `DELETE /{id}` (consultas + `POST` + `PUT /{id}` + `DELETE /{id}`, sem exclusão em lote `DELETE /batch`);
  - `AbstractCreateUpdateResourceController` — consultas + `POST` e `PUT /{id}`, sem publicar endpoints ou links de `DELETE`;
  - `AbstractCreateResourceController` — consultas + `POST` de criação (sem `PUT` nem `DELETE`);
  - `AbstractReadOnlyResourceController` — estritamente consulta, filtros, options, stats, exportação e discovery;
  - `AbstractCollectionCommandResourceController` — recursos comandáveis exclusivamente de coleção (`@WorkflowAction` sem CRUD nem consultas por ID).

### Controller canônico *read-only*

```java
@ApiResource(
    value = ApiPaths.HumanResources.PAYROLL_VIEW,
    resourceKey = "human-resources.payroll-view"
)
@ApiGroup("human-resources")
public class PayrollViewController extends AbstractReadOnlyResourceController<
        PayrollViewResponseDTO,
        Long,
        PayrollViewFilterDTO> {

    private final PayrollViewService service;

    public PayrollViewController(PayrollViewService service) {
        this.service = service;
    }

    @Override
    protected PayrollViewService getService() {
        return service;
    }

    @Override
    protected Long getResponseId(PayrollViewResponseDTO dto) {
        return dto.getId();
    }
}
```

---

## 6. Evoluindo com `@ResourceIntent`, `@UiSurface` e `@WorkflowAction`

Adicione camadas semânticas somente quando houver necessidade real de negócio ou UX (para a matriz completa de decisão, consulte o [Guia 04](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)).

### `@ResourceIntent` e `@UiSurface` (escrita parcial e descoberta semântica)

Use `@ResourceIntent` quando a operação continua sendo manutenção do mesmo recurso, mas com DTO parcial e intenção própria (ex.: edição de perfil ou dados bancários via `PATCH`), e combine-o com `@UiSurface` (mantendo o mesmo `intent` / `id`) quando a UX ou assistentes precisarem descobrir essa experiência:

```java
@PatchMapping("/{id}/profile")
@ResourceIntent(id = "profile", title = "Editar perfil")
@UiSurface(
    id = "profile",
    kind = SurfaceKind.PARTIAL_FORM,
    scope = SurfaceScope.ITEM,
    title = "Editar perfil",
    intent = "profile"
)
public ResponseEntity<RestApiResponse<EmployeeResponseDTO>> updateProfile(
        @PathVariable Long id,
        @Valid @RequestBody UpdateEmployeeProfileDTO dto) {
    ...
}
```

Use `@UiSurface` isoladamente em endpoints `GET` para expor experiências de leitura (`VIEW`, `READ_PROJECTION` para Quick View 360° ou coleções filhas com `relatedChildResourceKey`, `CHART` e `HIERARCHY_TREE`).

### `@WorkflowAction` (comando explícito de negócio)

Use exclusivamente para transições de estado ou comandos explícitos de negócio (`approve`, `cancel`, `submit`, `reopen`), com suporte a `allowedStates`, `idempotencyKey` e `resourceVersion`. Sempre que `resourceVersion` for diferente de `ActionRequirement.NONE`, declare também `resourceVersionTransport = ActionResourceVersionTransport.IF_MATCH` (caso contrário, `ActionPreconditionPolicy` rejeita a configuração na inicialização):

```java
@PostMapping("/{id}/actions/approve")
@WorkflowAction(
    id = "approve",
    title = "Aprovar",
    scope = ActionScope.ITEM,
    resourceVersion = ActionRequirement.REQUIRED,
    resourceVersionTransport = ActionResourceVersionTransport.IF_MATCH
)
```

---

## 7. Endpoints expostos pelo recurso

Para um recurso mutável estendendo `AbstractResourceController` (com `StatsFieldRegistry` e `OptionSourceRegistry` configurados quando aplicável), o baseline herda automaticamente:

| Grupo | Operações HTTP |
| --- | --- |
| **Leitura e pesquisa** | `GET /{resource}/all`, `GET /{resource}/{id}`, `GET /{resource}/by-ids`, `POST /{resource}/filter`, `POST /{resource}/filter/cursor`, `POST /{resource}/locate` |
| **Escrita** *(somente mutáveis)* | `POST /{resource}`, `PUT /{resource}/{id}`, `DELETE /{resource}/{id}`, `DELETE /{resource}/batch` |
| **Options e Option-Sources** | `POST /{resource}/options/filter`, `GET /{resource}/options/by-ids`, `POST /{resource}/option-sources/{sourceKey}/options/filter`, `GET /{resource}/option-sources/{sourceKey}/options/by-ids`, `POST /{resource}/option-sources/{sourceKey}/options/by-ids` |
| **Exportação** | `POST /{resource}/export` |
| **Analytics e receitas** *(quando habilitados)* | `POST /{resource}/stats/group-by`, `POST /{resource}/stats/timeseries`, `POST /{resource}/stats/distribution`, `POST /{resource}/stats/comparison`, `GET /{resource}/stats/capabilities`, `GET /{resource}/stats/recipes`, `POST /{resource}/stats/recipes/{recipeId}` *(e, quando configurados, `/stats/inference`, `/stats/anomalies`, `/stats/simulation`, `/stats/simulation/jobs`, `/stats/counterfactual`, `/stats/counterfactual/jobs`)* |
| **Discovery e Capabilities** | `GET /{resource}/capabilities`, `GET /{resource}/{id}/capabilities`, `GET /{resource}/actions`, `GET /{resource}/{id}/actions`, `GET /{resource}/{id}/surfaces`, `GET /{resource}/{id}/surfaces/{surfaceId}/summary`, `GET /{resource}/schemas` *(redireciona `302 Found` para `/schemas/filtered`)* |

Recursos *read-only* (`AbstractReadOnlyResourceController`) **não** expõem `POST /{resource}`, `PUT /{resource}/{id}`, `DELETE /{resource}/{id}` nem `DELETE /{resource}/batch`.

---

## 8. Concorrência otimista (`@Version` e `VersionedCreateUpdateResourceService`)

Quando a entidade possuir controle de versão otimista (`@Version private Long version = 0L;`) e `praxis.resource-version.etag.secret` estiver configurado no `application.yml`, ative `ETag` assinado no `GET /{id}` e precondição obrigatória `If-Match` no `PUT /{id}` implementando `VersionedCreateUpdateResourceService` no service:

```java
@Service
public class EmployeeService
        extends AbstractBaseResourceService<
                Employee, EmployeeResponseDTO, Long,
                EmployeeFilterDTO, CreateEmployeeDTO, UpdateEmployeeDTO>
        implements VersionedCreateUpdateResourceService<
                EmployeeResponseDTO, Long,
                EmployeeFilterDTO, CreateEmployeeDTO, UpdateEmployeeDTO> {

    // Construtor, getResourceMapper() ...

    @Override
    protected OptionalLong getEntityResourceVersion(Employee entity) {
        return entity != null && entity.getVersion() != null
                ? OptionalLong.of(entity.getVersion())
                : OptionalLong.empty();
    }
}
```

### Por que você não deve reescrever `update(id, dto, precondition)` manualmente?

`AbstractBaseResourceService` **já implementa** `@Transactional public ResourceRepresentationResult<ResponseDTO> update(ID id, UpdateDTO dto, ResourceVersionUpdatePrecondition<ID> precondition)` com todo o protocolo corporativo garantido:

- verifica a precondição obrigatória (`428 Precondition Required` / `412 Precondition Failed`);
- lê e trava a entidade na mesma transação (`LockModeType.PESSIMISTIC_WRITE` ativo por padrão via `usePessimisticLockOnVersionedWrite()`);
- valida `enforcePutMutableState` (via `@ResourceState`), `beforeUpdate`, `validateUpdate` e os hooks de `ResourceGovernanceInterceptor`;
- preserva campos customizados `readOnly` (`CustomFieldSupport.snapshotReadOnlyValues` / `restoreReadOnlyValues`);
- persiste, executa `afterUpdate` com *refresh* de estado sujo e certifica a nova revisão persistida com `result.requirePersistedVersion()` antes de encerrar a transação.

### Mutações customizadas versionadas (`@WorkflowAction` / `@ResourceIntent`)

Quando precisar de uma mutação de domínio própria protegida por `If-Match`, delegue para o helper nativo **`executeVersionedMutation(id, precondition, entity -> { ... })`** herdado de `AbstractBaseResourceService`:

```java
@Transactional
public ResourceRepresentationResult<EmployeeResponseDTO> approve(
        Long id,
        ResourceVersionUpdatePrecondition<Long> precondition) {
    return executeVersionedMutation(id, precondition, entity -> {
        entity.setStatus(EmployeeStatus.APPROVED);
    });
}
```

No controller, utilize os helpers nativos (`executeVersionedItemCommand` / `executeVersionedItemPatch`) ou passe `resourceVersionUpdatePrecondition(id, ifMatch)` ao serviço e devolva a resposta via `withResourceVersion(ResponseEntity.ok(), id, ...)` preservando `result.persistedVersion()` para emitir o novo `ETag` forte (incluindo `Cache-Control: no-transform` para que proxies de compressão não degradem o token para `W/`).

> **Observações operacionais:**
> - **Em hosts com múltiplos datasources:** o `@Transactional` herdado de `AbstractBaseResourceService` usa o `PlatformTransactionManager` padrão (`@Primary`); se o recurso pertencer a outro transaction manager, especifique-o explicitamente.
> - **Se precisar de um override customizado de `update(id, dto, precondition)`:** nunca acesse `entityManager` diretamente (o campo é `private` em `AbstractBaseQueryResourceService` — use `getEntityManager()`), e sempre chame `result.requirePersistedVersion()` antes de sair do método `@Transactional` para que uma revisão ausente dispare *rollback*.

---

## 9. Extensibilidade multi-tenant, fatos e determinações reativas

### 1. Campos customizados multi-tenant (`@CustomFields` + `CustomFieldDefinitionProvider`)

- **Na entidade JPA (PostgreSQL):** mapeie a coluna JSONB com `@JdbcTypeCode(SqlTypes.JSON)`, `@Column(name = "custom_fields", columnDefinition = "jsonb")` **e** `@CustomFields(resourceKey = "human-resources.employees") private Map<String, Object> customFields = new LinkedHashMap<>();` (a anotação na entidade é necessária para que `GenericSpecificationsBuilder` construa predicados JSONB em `/filter`).
- **Nos DTOs (`ResponseDTO`, `CreateDTO`, `UpdateDTO` e `FilterDTO`):** declare `@CustomFields(resourceKey = "human-resources.employees") private Map<String, Object> customFields = new LinkedHashMap<>();`, mantendo `customFields` como objeto aninhado no JSON (sem `@JsonAnyGetter`/`@JsonAnySetter`).
- **No host:** registre um bean `@Component` implementando `CustomFieldDefinitionProvider` para que `/schemas/filtered`, validação server-side, filtros JSONB em `/filter`, exportação e `/schemas/domain` projetem automaticamente os campos ativos do tenant. Em hosts multi-tenant em produção, substitua também o bean `ResourceTenantContextResolver` para derivar o tenant do principal autenticado — o fallback padrão (`RequestHeaderResourceTenantContextResolver`) lê os headers crus `X-Tenant`/`X-Tenant-ID` e delega a autorização de tenant ao host.

### 2. Catálogo de fatos de domínio (`@ResourceFact` + `ResourceFactCatalogProvider`)

- Declare `@ResourceFact` no controller `@ApiResource` (ou no seu `ResponseDTO`) para publicar indicadores derivados determinísticos em `/schemas/domain`:

```java
@ResourceFact(
    key = "tenureDays",
    label = "Tempo de serviço",
    description = "Quantidade de dias corridos desde a data de admissão do colaborador.",
    dataType = "integer",
    unit = "days",
    sourceKind = "computed",
    icon = "schedule",
    tone = "info",
    authority = "server_computed",
    evaluationPhase = "post_read",
    missingValuePolicy = "fail_closed",
    scope = "item"
)
```

- Quando `@ResourceFact` está em um controller `@ApiResource` ou no seu `<R>` `ResponseDTO`, o `resourceKey` é herdado automaticamente e deve ser omitido. Em beans *standalone* ou classes de serviço sem `@ApiResource`, informe `resourceKey = "..."` explicitamente (ou implemente um bean `ResourceFactCatalogProvider`).

### 3. Determinações reativas em tempo de formulário (`@ReactiveDetermination`)

Quando o preenchimento de campos em `CreateDTO` / `UpdateDTO` permitir projetar dados relacionados, calcular prévias ou simular elegibilidade antes do submit:

1. Declare os campos de saída (inclusive prévias calculadas com `@UISchema(readOnly = true)`) em `CreateDTO` e `UpdateDTO`.
2. No controller do recurso, sobrescreva `create` (`@PostMapping`) com `@Operation(operationId = "createEmployee", ...)` e `update` (`@PutMapping("/{id}")`) com `@Operation(operationId = "updateEmployee", ...)` — sem esse override explícito, o SpringDoc gera identificadores instáveis (`create_1`, `create_2`) entre múltiplos controllers. Exponha um endpoint não persistente `@PostMapping("/determinations/compensation-preview")` (sem variáveis de caminho `{id}`) com `@Operation(operationId = "determineEmployeeCompensationPreview", ...)` que receba `@RequestBody` JSON, execute sob `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)` validando existência de FKs (`404`) e escopo do tenant (`403`), e retorne `200 OK` JSON.
3. Prefira declarar `@ReactiveDetermination` diretamente sobre esse endpoint `POST` (descoberto automaticamente por `AnnotationDrivenReactiveDeterminationDefinitionProvider`). Quando os nomes das propriedades de request/response coincidem 1:1 com o DTO do formulário e o controller expõe `@PostMapping` (raiz) e `@PutMapping("/{id}")`, basta `@ReactiveDetermination(id = "...")` — `inputs`, `outputs`, `createOperationId`, `updateOperationId` e `scopes` são auto-inferidos. Quando houver nomes divergentes ou modo de disparo específico, declare os bindings explicitamente:

```java
@PostMapping("/determinations/compensation-preview")
@Operation(operationId = "determineEmployeeCompensationPreview", summary = "Simular remuneração base")
@ReactiveDetermination(
    id = "human-resources.employees.compensation-preview",
    createOperationId = "createEmployee",
    updateOperationId = "updateEmployee",
    triggerMode = ReactiveDeterminationTriggerMode.ON_CHANGE,
    inputs = { @DeterminationInput("/positionId") },
    outputs = {
        @DeterminationOutput("/baseSalaryFloor"),
        @DeterminationOutput(response = "/defaultWeeklyHours", field = "/weeklyHours")
    }
)
public ResponseEntity<CompensationPreviewResponseDTO> previewCompensation(
        @Valid @RequestBody CompensationPreviewRequestDTO request) {
    ...
}
```

Use `@DeterminationOutput("campo")` (ou `"/campo"`) sempre que o caminho do response coincidir com o campo do formulário. `@ReactiveDetermination` já suporta escopos exclusivos de `EDIT`/`PATCH` (`scopes = { @DeterminationScope(schemaOperationId = ..., formMode = EDIT) }`), entradas contextuais que não disparam recálculo (`triggerSource = false`) e encadeamento DAG entre múltiplas determinações. Recorra a um `@Bean ReactiveDeterminationDefinitionProvider` programático quando precisar montar definições dinamicamente no bootstrap ou compartilhar um único endpoint avaliador entre `CREATE` (sem `/id`) e `EDIT` (com `/id`), já que `@ReactiveDetermination` não é `@Repeatable`; a proveniência declarada no contrato é estrutural (`PLATFORM` ou `HOST`), enquanto a resolução de snapshots governados em runtime acontece dentro do endpoint avaliador.

Para exemplos completos e compiláveis de consulta de CEP, fórmulas encadeadas, campos informativos com `@JsonProperty(access = JsonProperty.Access.READ_ONLY)` e comportamento automático no Angular, consulte o [Guia 08 — Determinações Reativas, Fórmulas e Preenchimento Automático no Formulário](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md).

---

## 10. Antipadrões, prompt recomendado e checklist

### O que não deve ser gerado

- Schema inline em catálogos (`/schemas/catalog`, `/schemas/surfaces`, `/schemas/actions`).
- Roteador genérico de ações ou payload genérico por string.
- Duplicação preventiva de rotas `v1`/`v2`.
- DTO único para leitura e escrita.
- DTO público derivado mecanicamente da entidade JPA sem curadoria semântica.
- Classes fora do baseline *resource-oriented* atual (não reintroduzir `AbstractCrudController` / `BaseCrudService`).
- Combinação de `@RestController` com `@ApiResource`.

### Prompt recomendado para adicionar um recurso novo

```text
Adicione um novo recurso metadata-driven completo e rico em metadados de negócio ao projeto Spring Boot existente.

Use obrigatoriamente:
- Constantes de caminho no ApiPaths do host
- @ApiResource(value = ..., resourceKey = ..., title = ..., description = ..., icon = ..., identity = @ResourceIdentity(...), quickFilters = {@QuickFilter(id = ..., label = ..., criteria = @FilterCriterion(...), icon = ..., tone = ...)})
- @ApiGroup
- Entidade com @OptionLabel e @DefaultSortColumn
- BaseResourceRepository<E, ID>
- ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>
- AbstractBaseResourceService<E, ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO> ou AbstractReadOnlyResourceService<E, ResponseDTO, ID, FilterDTO>
- AbstractResourceController<ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO>, AbstractCreateUpdateResourceController ou AbstractReadOnlyResourceController<ResponseDTO, ID, FilterDTO>

Gere, nesta ordem:
1. DTOs (ResponseDTO com @ResourceIdentity de 2 a 3 metadataFields, CreateDTO, UpdateDTO, FilterDTO com @Schema de negócio em PT-BR, @UISchema com grupos/ícones em snake_case minúsculo/presets/optionItems = {@UiOption(...)} ou optionEnum sem options JSON legado, @DomainGovernance e @Filterable rico)
2. repository (extends BaseResourceRepository<E, ID>)
3. mapper (implements ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>)
4. service (com getResourceMapper(), getDatasetVersion(), getStatsFieldRegistry(), getStatsSupportConfig() e, se a entidade tiver @Version, implements VersionedCreateUpdateResourceService + getEntityResourceVersion())
5. controller (com getService() e getResponseId())

Regras:
- não use @RestController junto com @ApiResource
- não derive DTO público mecanicamente da entidade JPA; use a entidade como grounding e organize grupos/visibilidade/governança sem amputar colunas de negócio
- FilterDTO deve implementar GenericFilterDTO e usar @Filterable (LIKE, EQUAL, IN, BETWEEN, IN_LAST_DAYS) + @UISchema
- mapper deve implementar toResponse, newEntity, applyUpdate(E entity, UpdateDTO dto) (sem sobrescrever id) e extractId
- service deve sobrescrever getResourceMapper(), getDatasetVersion(), getStatsFieldRegistry() e getStatsSupportConfig() com StatsSupportMode.AUTO
- em serviços versionados, herde update(id, dto, precondition) de AbstractBaseResourceService em vez de reescrever o fluxo manualmente
- controller deve sobrescrever getService() e getResponseId()
- não gere classes fora do baseline resource-oriented atual
- entregue código compilável na primeira tentativa, sem stubs
```

### Checklist final do recurso

- [ ] Controller declara `@ApiResource(value = ..., resourceKey = ...)` + `@ApiGroup` (sem `@RestController` duplicado).
- [ ] `resourceKey` representa a identidade semântica estável do recurso (e caminhos estão no `ApiPaths`).
- [ ] DTOs separados (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`), sem amputar atributos de negócio da entidade.
- [ ] `FilterDTO implements GenericFilterDTO` com `@Filterable` e `@UISchema`.
- [ ] Entidade declara `@OptionLabel` para alimentar `/options/filter` e `/options/by-ids`.
- [ ] Repository estende `BaseResourceRepository<E, ID>` e Mapper implementa `ResourceMapper<E, R, C, U, ID>` com `applyUpdate(entity, dto)`.
- [ ] Service sobrescreve `getResourceMapper()`, `getDatasetVersion()` e `getStatsFieldRegistry()` / `getStatsSupportConfig()` (quando houver dimensões/métricas analíticas), além de `VersionedCreateUpdateResourceService` + `getEntityResourceVersion()` quando a entidade possuir `@Version`.
- [ ] Controller sobrescreve `getService()` e `getResponseId()`.
- [ ] `/schemas/filtered` resolve request e response; `/schemas/catalog` e `/schemas/domain` mantêm discovery sem duplicar schema inline; `/schemas/surfaces`, `/schemas/actions` e `GET /{resource}/capabilities` expõem apenas referências canônicas.

### Referências

- [Guia 00 — Blueprint Completo (20 Pilares)](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia 07 — Sobrescrita e Enriquecimento de Endpoints Herdados no Controller](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md)
- [Guia 08 — Determinações Reativas, Fórmulas e Preenchimento Automático no Formulário](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md)
- [Options e Option-Sources](OPTIONS-ENDPOINT.md)
- [Enterprise Availability Adoption](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Guia de Annotations Tipadas `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [Hub de Conceitos Fundamentais](../concepts/index.md)
- [Visão Arquitetural](../architecture-overview.md)
