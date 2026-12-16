# Guia 02 - IA Backend - Recurso Metadata-Driven no Core Atual

> **Autoria de caminhos:** use constantes de compilação do `ApiPaths` do host em
> controllers, DTOs/FilterDTOs, comandos e registro de fontes; não espalhe caminhos
> de lookup. Consulte [Caminhos de API e fontes de opções](API-PATHS-E-OPTION-SOURCES.md).


## Objetivo

Este guia orienta a implementacao de um recurso backend alinhado ao core atual
do `praxis-metadata-starter`, descrevendo recursos, regras, acoes, dados e
politicas uma unica vez para que o novo recurso seja imediatamente legivel e
operavel por **interfaces tradicionais** (`@praxisui/*`), **interfaces
generativas**, **agentes de IA** e **integracoes**.

Ele foca no caso mais comum: a aplicacao ja existe, e a LLM precisa adicionar um
novo recurso no baseline atual sem gerar codigo incompleto.

## Entrada minima para a LLM

No minimo:

1. entidade JPA ou estrutura equivalente
2. tipo do ID
3. `resourcePath`
4. `resourceKey`
5. grupo OpenAPI
6. pacote base
7. se o recurso e mutavel ou read-only

Exemplo:

```text
Gere um recurso metadata-driven canonico.

Entrada:
- Entidade: src/main/java/com/example/hr/entity/Employee.java
- ID: Long
- Resource path: /api/human-resources/employees
- Resource key: human-resources.employees
- Api group: human-resources
- Pacote base: com.example.hr.employee
- Recurso mutavel: sim
```

## Protocolo de geracao

Peca explicitamente para a LLM gerar nesta ordem:

1. DTOs (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`)
2. repository (`extends BaseResourceRepository<E, ID>`)
3. mapper (`implements ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>`)
4. service (`extends AbstractBaseResourceService<E, ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO>`)
5. controller (`extends AbstractResourceController<ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO>`)
6. apenas depois intents, surfaces e workflow actions

Isso evita dois erros frequentes:

- controller dependente de tipos ainda inexistentes
- service sem mapper correto ou com ordem trocada de parametros genericos

## Semantica obrigatoria de `resourceKey`

Nao trate `resourceKey` como espelho cosmetico do path.

Use esta regra:

- `resourcePath` identifica a URL do recurso
- `resourceKey` identifica a semantica canonica do recurso

Exemplo:

- `resourcePath = /api/human-resources/employees`
- `resourceKey = human-resources.employees`

O starter usa `resourceKey` para:

- encontrar surfaces do recurso em `/schemas/surfaces`
- encontrar workflow actions do recurso em `/schemas/actions`
- compor snapshots de `capabilities`

Mesmo quando o host publica `/schemas/catalog`, o contrato estrutural continua
ancorado em `/schemas/filtered`.

Se o recurso continua semanticamente o mesmo, prefira manter o mesmo
`resourceKey` mesmo quando a URL operacional mudar.

## Arquivos minimos do recurso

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

Para recurso read-only, remova:

- `Create{Resource}DTO`
- `Update{Resource}DTO`

## DTOs canonicos

Use sempre:

- `{Resource}ResponseDTO` para leitura (com `@Schema`, `@ResourceIdentity`, `@UISchema` com grupos/icones/presets e `@DomainGovernance`)
- `Create{Resource}DTO` para `POST` (`@JsonIgnoreProperties({"id"})`)
- `Update{Resource}DTO` para `PUT` (`@JsonIgnoreProperties({"id"})`)
- `{Resource}FilterDTO` para query/filter (`implements GenericFilterDTO` com `@Filterable` + `@UISchema` + `@Schema`)

Regras que a LLM deve obedecer:

- `FilterDTO` deve implementar `GenericFilterDTO` e declarar predicados reais com `@Filterable` (`LIKE`, `EQUAL`, `IN`, `BETWEEN`, `IN_LAST_DAYS`)
- DTOs de escrita devem carregar `@Valid` e constraints reais quando houver
- `ResponseDTO` deve expor o ID retornado pelo controller

A entidade JPA pode orientar nomes, tipos e relacionamentos, mas nao deve ser
tratada como gerador mecanico do contrato publico. Antes de preencher os DTOs,
resolva a semantica do recurso: quais campos pertencem a leitura, criacao,
atualizacao, filtros e discovery. Depois disso, use mapper ou MapStruct para
materializar a fronteira entre persistencia e contrato.

> **Regra de Profundidade Funcional e Blueprint de 20 Pilares (Proibido Mutilar o Dominio):**
> Consulte [`GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md`](./GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md) (e `META-INF/praxis/AI-RESOURCE-BLUEPRINT.md` no classpath do `.jar`).
> "Nao derivar mecanicamente da entidade" significa **organizar semanticamente os campos por grupos de UX (`@UISchema(group = ...)`), ocultar colunas secundarias na grade principal (`tableHidden = true` mantendo-as no formulario/ficha e preservando 5 a 10 colunas visiveis na tabela), proteger atributos controlados por transicoes de estado (`readOnly = true` no `ResponseDTO` e fora do `UpdateDTO` generico) e aplicar `@DomainGovernance`**.
> **Jamais ampute 70%–80% das colunas de negocio de uma entidade corporativa nem gere `FilterDTO`s timidos com apenas 2 ou 3 campos!** O recurso Praxis deve ser executado em **3 Fases de Profundidade 100%** entregando os **20 Pilares**:
> - **Fase 1:** 100% das colunas nos DTOs, `@UISchema` com `label` curto (≤ 35 chars, sem ponto final), annotations tipadas `@UiFormat`/`@UiRange`/`@UiPresentation`/`@UiDateRange`/`@UiInlineOverlay`, `@TableView`/`@FormLayout`, `@MicroVisualization` + `@Threshold`, `@DomainGovernance` + `_fieldAccess` / `ResourceGovernanceInterceptor`, `@ResourceIdentity` completo (`subtitleField`, `metadataFields`), Quick View 360° (`quickViewVisible`/`quickViewOrder` em 4..8 campos + `@ResourceReference` com `previewSurfaceId` no titulo e em todas as FKs), `EntityLookupDescriptor` rico (`LookupSelectionPolicy`, `LookupDetailDescriptor`, `LookupDisplayDescriptor`, `LookupFilteringDescriptor`, `dependsOn`/`dependencyFilterMap`), `FilterDTO` exaustivo + `@QuickFilter` + `ResourceFilterAccessScope`;
> - **Fase 2:** `@UiSurface` (`READ_PROJECTION` para Quick View 360° e colecoes filhas `relatedChildResourceKey`, `PARTIAL_FORM` e `VIEW`), `@ResourceIntent` (`PATCH`), `@WorkflowAction` com `If-Match`/`Idempotency-Key`, **Operacoes em Lote Governadas (Bulking)** (`@BulkEditable`, `@BulkResourceOperations`, `@BulkOperation` para `UNIFORM_UPDATE`, `PER_ITEM_UPDATE` e `DOMAIN_COMMAND` e guarda fail-closed via `BulkAuthorizationGuard`), `@ResourceFact`, Analytics (`StatsFieldRegistry` + `@UiAnalytics`/`@AnalyticsProjection`) e `CollectionExport` (`CSV`/`JSON`/`EXCEL` com `CollectionExportFieldPresentation`);
> - **Fase 3:** Invariantes de negocio transacionais (`409`/`422`), `ReactiveDeterminationDefinitionProvider` (`ReactiveDeterminationTriggerMode.ON_CHANGE`, `ReactiveDeterminationFormMode.CREATE | EDIT`), `praxis-rules-engine`, `ResourceSortRegistry` (*fail-closed* para `?sort=`), `/praxis/cockpit`, orcamento N+1 e Gate JUnit Nativo (`SemanticMetadataReviewer` incl. `reviewSortContract`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `FilterableIndexAdvisor` e `OptionSourcePublicationInventory`).

## Repository minimo

```java
public interface EmployeeRepository extends BaseResourceRepository<Employee, Long> {
}
```

Sem isso, o service nao encaixa no core atual.

### Chave primaria simples (`Long`/`UUID`/`String`) vs. Chave composta (`@EmbeddedId` / `CompositeResourceId`)

O `praxis-metadata-starter` suporta nativamente tanto chaves simples (`Long`, `UUID`, `String`) quanto chaves compostas JPA (`@EmbeddedId` com `@Embeddable` `record` ou classe implementando `CompositeResourceId`):

- **Quando usar `@EmbeddedId` (`CompositeResourceId`):** quando a chave composta de dominio for **imutavel** apos a criacao do registro (ex.: `EmployeeAssignmentId(Long employeeId, Integer assignmentNumber)`, `OrderItemId(Long orderId, Integer itemSequence)`). No wire HTTP/JSON/OpenAPI, o starter converte automaticamente o `@Embeddable` para string canonica separada por `:` (`"1001:1"`) em `@PathVariable`, `includeIds`, `options/by-ids`, `OptionDTO<ID>`, `RESOURCE_ENTITY` option sources, `@Filterable(relation = "id.employeeId")` / `@Filterable(relation = "assignment.id")`, ordenacao (`sort=id,desc` expandido para os componentes), exportacao tabular (CSV/Excel/JSON), HATEOAS e `/schemas/filtered` (`type: "string"`, `format: "composite-id"`, `x-ui.compositeIdComponents: ["employeeId", "assignmentNumber"]`, `x-ui.compositeIdSeparator: ":"`).
- **Distincao entre `@EmbeddedId` e Value Objects `@Embedded`:** apenas classes que implementam `CompositeResourceId` (ou sao referenciadas por `@EmbeddedId` / seguem a convencao de chave composta) sao serializadas como `format: "composite-id"`. Classes `@Embeddable` comuns usadas como `@Embedded` Value Objects (ex.: `AddressEmbeddable`, `CostAllocationEmbeddable`) permanecem objetos JSON estruturados nos DTOs e OpenAPI, mas tambem contam com navegacao segura via `.get(part)` no Criteria JPA (sem `LEFT JOIN` indevido).
- **Contrato UX em Tabelas e Formularios (`ResponseDTO`, `CreateDTO`, `UpdateDTO`):**
  - `ResponseDTO`: exponha `EmployeeAssignmentId id` (identidade canonica para selecao de linha, roteamento, edicao, exclusao e HATEOAS) **e** mantenha as colunas de negocio individuais (`Long employeeId`, `Integer assignmentNumber`) visiveis e formatadas para leitura/ordenacao humana na tabela.
  - `CreateDTO`: exponha os campos de negocio separados e editaveis (`@NotNull Long employeeId`, `@NotNull Integer assignmentNumber`), permitindo que o formulario de criacao use controles ricos (ex.: lookup `RESOURCE_ENTITY` para `employeeId` e input numerico para `assignmentNumber`), e instancie `new EmployeeAssignmentId(dto.employeeId(), dto.assignmentNumber())` no `ResourceMapper.newEntity(dto)`.
  - `UpdateDTO`: omita os campos da chave primaria composta (ou marque-os como `readOnly = true` apenas para exibicao contextual) e **nunca** altere `entity.setId(...)` em `applyUpdate`, pois chaves primarias sao imutaveis apos a criacao.
- **Quando usar chave substituta (`Long id`) + `UNIQUE`:** quando as colunas que identificam o evento no negocio forem **editaveis pelo usuario** em operacoes de `PUT /{id}` (ex.: lancamentos de apontamento/ocorrencia `TimesheetEntry` em que `entryDate` ou `activityCode` podem ser corrigidos na tela), pois o JPA/Hibernate proibe alterar atributos de um `@EmbeddedId` em uma entidade gerenciada.

## Mapper canonico

```java
@Component
public class EmployeeMapper implements ResourceMapper<
        Employee,
        EmployeeResponseDTO,
        CreateEmployeeDTO,
        UpdateEmployeeDTO,
        Long> {

    @Override
    public EmployeeResponseDTO toResponse(Employee entity) { ... }

    @Override
    public Employee newEntity(CreateEmployeeDTO dto) { ... }

    @Override
    public void applyUpdate(Employee entity, UpdateEmployeeDTO dto) {
        // Nunca sobrescreva entity.setId(...) nem chaves técnicas pertencentes à rota!
        ...
    }

    @Override
    public Long extractId(Employee entity) {
        return entity.getId();
    }
}
```

Metodos obrigatorios:

- `toResponse`
- `newEntity`
- `applyUpdate(E entity, UpdateDTO dto)` (`entity` e o 1º parametro!)
- `extractId`

## Service canonico (com Analytics / `StatsFieldRegistry` e `getDatasetVersion()`)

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

Para read-only:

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

## Controller canonico (com `@ResourceIdentity` e `@QuickFilter`)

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
        metadataFields = {"hireDate"},
        displayLabelField = "name"
    ),
    quickFilters = {
        @QuickFilter(id = "active", label = "Ativos", icon = "check_circle", tone = QuickFilterTone.SUCCESS,
            description = "Funcionários com vínculo ativo.",
            criteria = @FilterCriterion(field = "active", bool = true)),
        @QuickFilter(id = "inactive", label = "Inativos", icon = "remove_circle_outline", tone = QuickFilterTone.NEUTRAL,
            description = "Funcionários desligados ou com vínculo encerrado.",
            criteria = @FilterCriterion(field = "active", bool = false))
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

Regras obrigatorias:

- use `@ApiResource(value = ..., resourceKey = ...)`
- nao use `@RestController` junto com `@ApiResource`
- sobrescreva `getService()`
- sobrescreva `getResponseId()`

## Read-only canonico

```java
@ApiResource(value = ApiPaths.HumanResources.PAYROLL_VIEW, resourceKey = "human-resources.payroll-view")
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

## Quando adicionar `@ResourceIntent`, `@UiSurface` e `@WorkflowAction`

### `@ResourceIntent`

Use quando a operacao ainda e manutencao do recurso, mas com DTO parcial e
semantica propria.

Exemplo:

```java
@PatchMapping("/{id}/profile")
@ResourceIntent(id = "employee-profile", title = "Editar perfil")
public ResponseEntity<RestApiResponse<EmployeeResponseDTO>> updateProfile(
        @PathVariable Long id,
        @Valid @RequestBody UpdateEmployeeProfileDTO dto) {
    ...
}
```

### `@UiSurface`

Use quando a UX precisar descobrir semanticamente uma operacao real.

```java
@UiSurface(
        id = "profile",
        kind = SurfaceKind.PARTIAL_FORM,
        scope = SurfaceScope.ITEM,
        title = "Editar perfil",
        intent = "profile"
)
```

### `@WorkflowAction`

Use apenas para comando de negocio explicito.

```java
@PostMapping("/{id}/actions/approve")
@WorkflowAction(id = "approve", title = "Aprovar", scope = ActionScope.ITEM)
```

## O que o recurso deve expor

Para um recurso mutavel no core atual (com `StatsFieldRegistry` configurado), espere:

- `GET /{resource}/all`
- `GET /{resource}/{id}`
- `POST /{resource}`
- `PUT /{resource}/{id}`
- `DELETE /{resource}/{id}`
- `DELETE /{resource}/batch`
- `POST /{resource}/filter`
- `POST /{resource}/filter/cursor`
- `POST /{resource}/locate`
- `POST /{resource}/options/filter`
- `GET /{resource}/options/by-ids`
- `POST /{resource}/stats/group-by`
- `POST /{resource}/stats/timeseries`
- `POST /{resource}/stats/distribution`
- `POST /{resource}/stats/comparison`
- `GET /{resource}/capabilities`
- `GET /{resource}/{id}/capabilities`

Para recurso read-only, nao espere:

- `POST /{resource}`
- `PUT /{resource}/{id}`
- `DELETE /{resource}/{id}`
- `DELETE /{resource}/batch`

## Concorrência Otimista (`@Version` + `VersionedCreateUpdateResourceService`)

Quando a entidade possuir controle de versão otimista (`@Version private Long version = 0L;`) e `praxis.resource-version.etag.secret` estiver configurado no `application.yml`, implemente `VersionedCreateUpdateResourceService<ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO>` no service para emitir `ETag` assinado no `GET /{id}` e exigir precondição `If-Match` no `PUT /{id}`:

```java
@Override
protected OptionalLong getEntityResourceVersion(Employee entity) {
    return entity != null && entity.getVersion() != null
            ? OptionalLong.of(entity.getVersion())
            : OptionalLong.empty();
}

@Override
@Transactional
public ResourceRepresentationResult<EmployeeResponseDTO> update(
        Long id,
        UpdateEmployeeDTO dto,
        ResourceVersionUpdatePrecondition<Long> precondition) {
    if (precondition == null) {
        throw ResourceVersionPreconditionException.required();
    }
    Set<String> readOnlyKeys = validateCustomFields(dto, "request");
    Employee entity = findEntityById(id);
    OptionalLong currentVersion = getEntityResourceVersion(entity);
    if (currentVersion.isEmpty()) {
        throw ResourceVersionPreconditionException.missingState();
    }
    precondition.requireMatch(currentVersion.getAsLong());
    beforeUpdate(id, entity, dto);
    var readOnlyValues = org.praxisplatform.uischema.customfields.CustomFieldSupport.snapshotReadOnlyValues(entity, readOnlyKeys);
    mapper.applyUpdate(entity, dto);
    org.praxisplatform.uischema.customfields.CustomFieldSupport.restoreReadOnlyValues(entity, readOnlyKeys, readOnlyValues);
    Employee saved = getRepository().save(entity);
    afterUpdate(id, saved, dto);
    entityManager.flush();
    return toResourceRepresentation(saved);
}
```

## Extensibilidade Dinâmica Multi-Tenant (`@CustomFields`), Fatos de Domínio (`@ResourceFact`) e Determinações Reativas (`ReactiveDeterminationDefinitionProvider`)

1. **Campos Customizados (`@CustomFields` + `CustomFieldDefinitionProvider`):**
   - Na entidade JPA PostgreSQL, mapeie a coluna JSONB com `@JdbcTypeCode(SqlTypes.JSON)`, `@Column(name = "custom_fields", columnDefinition = "jsonb")` **e** `@CustomFields(resourceKey = "human-resources.employees") private Map<String, Object> customFields = new LinkedHashMap<>();` (a anotacao na entidade e obrigatoria para que `GenericSpecificationsBuilder` resolva predicados JSONB em `/filter`).
   - Em `ResponseDTO`, `CreateDTO`, `UpdateDTO` e `FilterDTO`, declare `@CustomFields(resourceKey = "human-resources.employees") private Map<String, Object> customFields = new LinkedHashMap<>();` (mantendo `customFields` aninhado no JSON, sem `@JsonAnyGetter`/`@JsonAnySetter`).
   - Registre um bean `@Component` implementando `CustomFieldDefinitionProvider` (consultando `custom_field_definitions`) para que `/schemas/filtered`, validação server-side, filtros JSONB em `/filter`, exportação e `/schemas/domain` projetem automaticamente os campos ativos da organização/tenant.
2. **Catálogo de Fatos de Domínio (`@ResourceFact` + `ResourceFactCatalogProvider`):**
   - Anote o controller/service com `@ResourceFact(key = "tempoServicoDias", label = "Tempo de Serviço", description = "...", dataType = "integer", unit = "days")` ou exponha um bean `ResourceFactCatalogProvider` para publicar indicadores derivados em `/schemas/domain`. Em controllers `@ApiResource` e no seu `<R>` `ResponseDTO`, o `resourceKey` é herdado automaticamente e deve ser omitido (declare `resourceKey = "..."` explicitamente apenas em providers ou classes standalone sem `@ApiResource`).
3. **Determinações Reativas em Tempo de Formulário (`@ReactiveDetermination` / `ReactiveDeterminationDefinitionProvider`):**
   - Quando o preenchimento de um ou mais campos de `CreateDTO` / `UpdateDTO` permitir projetar dados relacionados, calcular valores/datas ou simular elegibilidade antes do submit:
     1. Declare os campos de saída (inclusive prévias calculadas com `@UISchema(readOnly = true)`) em `CreateDTO` e `UpdateDTO`;
     2. No Controller do recurso, sobrescreva `create` (`@PostMapping`) com `@Operation(operationId = "createEmployee", ...)` e `update` (`@PutMapping("/{id}")`) com `@Operation(operationId = "updateEmployee", ...)`, e exponha um endpoint `@PostMapping("/determinations/compensation-preview")` (sem variáveis de caminho `{id}`) com `@Operation(operationId = "determineEmployeeCompensationPreview", ...)` que receba `@RequestBody` JSON e retorne `200 OK` JSON sem persistir estado;
     3. Prefira declarar `@ReactiveDetermination(id = "...", createOperationId = "createEmployee", updateOperationId = "updateEmployee", triggerMode = ReactiveDeterminationTriggerMode.ON_CHANGE, inputs = {@DeterminationInput("/positionId")}, outputs = {@DeterminationOutput("/baseSalaryFloor"), @DeterminationOutput(response = "/defaultWeeklyHours", field = "/weeklyHours")})` diretamente sobre o endpoint `POST` do Controller (`AnnotationDrivenReactiveDeterminationDefinitionProvider`, usando `@DeterminationOutput("campo")` sempre que `response` e `field` coincidirem). Use um `@Bean ReactiveDeterminationDefinitionProvider` programático apenas quando `provenance` depender dinamicamente de `GovernedRuleFamilyRegistry` ou exigir escopos especiais.


## O que nao deve ser gerado

- schema inline em catalogos
- action router generico
- payload generico por string
- duplicacao `v1/v2`
- DTO unico para leitura e escrita
- DTO publico derivado mecanicamente da entidade JPA sem decisao semantica
- classes fora do baseline resource-oriented atual

## Prompt recomendado para adicionar um recurso novo

```text
Adicione um novo recurso metadata-driven completo e rico em metadados de negocio ao projeto Spring Boot existente.

Use obrigatoriamente:
- @ApiResource(value = ..., resourceKey = ..., title = ..., description = ..., icon = ..., identity = @ResourceIdentity(...), quickFilters = {@QuickFilter(id = ..., label = ..., criteria = @FilterCriterion(...), icon = ..., tone = ...)})
- @ApiGroup
- Entidade com @OptionLabel e @DefaultSortColumn
- BaseResourceRepository<E, ID>
- ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>
- AbstractBaseResourceService<E, ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO> ou AbstractReadOnlyResourceService<E, ResponseDTO, ID, FilterDTO>
- AbstractResourceController<ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO> ou AbstractReadOnlyResourceController<ResponseDTO, ID, FilterDTO>

Gere, nesta ordem:
1. DTOs (ResponseDTO, CreateDTO, UpdateDTO, FilterDTO com @Schema de negocio em PT-BR, @UISchema com grupos/icones em snake_case minusculo/presets/@UiOption ou optionEnum sem options JSON legado, @DomainGovernance e @Filterable rico)
2. repository (extends BaseResourceRepository<E, ID>)
3. mapper (implements ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>)
4. service (com getResourceMapper(), getDatasetVersion(), getStatsFieldRegistry() e getStatsSupportConfig())
5. controller (com getService() e getResponseId())

Regras:
- nao use @RestController junto com @ApiResource
- nao derive DTO publico mecanicamente da entidade JPA; use a entidade apenas como grounding
- FilterDTO deve implementar GenericFilterDTO e usar @Filterable (LIKE, EQUAL, IN, BETWEEN, IN_LAST_DAYS) + @UISchema
- mapper deve implementar toResponse, newEntity, applyUpdate(E entity, UpdateDTO dto) (sem sobrescrever id) e extractId
- service deve sobrescrever getResourceMapper(), getDatasetVersion(), getStatsFieldRegistry() e getStatsSupportConfig() com StatsSupportMode.AUTO
- controller deve sobrescrever getService() e getResponseId()
- nao gere classes fora do baseline resource-oriented atual
- entregue codigo compilavel na primeira tentativa, sem stubs
```

## Checklist do recurso

Antes de concluir:

- o controller usa `@ApiResource(value = ..., resourceKey = ...)`
- `resourceKey` representa a semantica do recurso
- o recurso nao usa DTO unico
- `FilterDTO implements GenericFilterDTO` com `@Filterable` e `@UISchema`
- entidade declara `@OptionLabel` para alimentar `/options/filter` e `/options/by-ids`
- repository estende `BaseResourceRepository`
- service sobrescreve `getResourceMapper()`, `getDatasetVersion()` e `getStatsFieldRegistry()` (quando houver dimensoes/metricas analiticas)
- controller sobrescreve `getService()` e `getResponseId()`
- `/schemas/filtered` resolve request e response
- `/schemas/catalog` continua sendo discovery documental, nao fonte estrutural
- `/schemas/surfaces` e `/schemas/actions` so expoem referencias canonicas
- `GET /{resource}/capabilities` agrega sem redefinir contrato

## Referencias

- [Guia 00 — Blueprint Completo (20 Pilares)](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia de Annotations Tipadas `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [Hub de Conceitos Fundamentais](../concepts/index.md)
- [Visão Arquitetural](../architecture-overview.md)
