# Guia 07 — Sobrescrita e Enriquecimento de Endpoints Herdados no Controller

> **Relação com os demais guias:** o [Guia 01](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) e o [Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md) ensinam a subir rapidamente um recurso usando as rotas herdadas de `AbstractResourceController` e `AbstractReadOnlyResourceController`. O [Guia 06](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md) ensina **como redigir** textos semânticos de negócio. Este **Guia 07** ensina **quais endpoints herdados você precisa sobrescrever em recursos de produção, como fazer isso sem quebrar validações ou contratos do Spring MVC/Springdoc, e quando criar um endpoint novo em vez de sobrescrever**.

## Como ler este guia

| Se você precisa... | Vá direto para |
|---|---|
| Entender o que degrada em OpenAPI, RAG e `/schemas/*` quando o controller fica minimalista | [Por que sobrescrever endpoints herdados](#por-que-sobrescrever-endpoints-herdados) |
| Decidir rapidamente quais métodos sobrescrever e quais deixar com o starter | [Matriz de decisão em 3 níveis](#matriz-de-decisão-em-3-níveis) |
| Copiar um controller completo compilável com sobrescritas seguras | [Controller completo de referência](#controller-completo-de-referência) |
| Evitar os 6 erros reais de Spring MVC, Springdoc, Bulk e Surfaces ao sobrescrever | [As 6 armadilhas reais ao sobrescrever](#as-6-armadilhas-reais-ao-sobrescrever) |
| Saber quando criar um endpoint novo em vez de sobrescrever um herdado | [Quando criar um endpoint novo em vez de sobrescrever](#quando-criar-um-endpoint-novo-em-vez-de-sobrescrever) |
| Usar um prompt pronto para IA e o checklist de revisão | [Prompt recomendado e checklist](#prompt-recomendado-e-checklist) |

---

## Por que sobrescrever endpoints herdados

No **Dia 1** (bootstrap de uma aplicação nova ou protótipo), estender `AbstractResourceController` ou `AbstractReadOnlyResourceController` aplica o clássico **Template Method Pattern** (GoF): com um controller quase vazio, você herda mais de 20 endpoints REST sobre a interface uniforme HTTP ([RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)), validação, paginação, opções, analytics, exportação e discovery sem escrever boilerplate.

Porém, em **recursos corporativos reais operados por humanos, UIs generativas e agentes de IA**, manter todos os métodos herdados sem sobrescrita gera quatro degradações concretas nos metadados publicados em **[OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3)**, **[JSON Schema](https://json-schema.org/)** e busca vetorial (**RAG** — *Retrieval-Augmented Generation*) — mesmo quando o recurso compila e funciona perfeitamente em HTTP (veja também [Self-describing APIs](../concepts/self-describing-apis.md)):

```mermaid
flowchart LR
    BASE["AbstractResourceController (@RequestMapping, @ApiResponses, @BulkResourceOperation)"] --> MERGE["Spring MVC + Springdoc OpenAPI 3.0 (AnnotatedElementUtils)"]
    SUB["Controller do Recurso (@Override + @Operation + @UiSurface)"] --> MERGE
    MERGE --> DOC["/v3/api-docs/{grupo}"]
    DOC --> CAT["/schemas/filtered, /schemas/catalog e /schemas/domain"]
    MERGE --> SURF["/schemas/surfaces e /capabilities"]
    DOC --> SURF
```

| Superfície da plataforma | O que acontece sem sobrescrita | O que muda com sobrescrita de domínio |
|---|---|---|
| **OpenAPI (`/v3/api-docs/{grupo}`)** | Todos os recursos publicam textos genéricos idênticos da classe-base: `"Listar itens"`, `"Filtrar registros"`, `"Abrir item"`, `"Criar item"`, `"Editar item"`, `"Excluir item"`, sem `description` de negócio. | Cada operação descreve o domínio real (`"Filtrar colaboradores por busca ampla, vínculo ativo, faixa salarial e admissão"`), diferenciando recursos parecidos. |
| **`/schemas/catalog` e RAG (`api_metadata`)** | Quando `@Operation.description` está vazio, o `DomainCatalogController` sintetiza fallbacks genéricos (`"Endpoint para listar itens"`, `"Endpoint para criar item"`). Em um host com dezenas de recursos, a busca vetorial/RAG recebe textos repetidos e perde precisão. | O catálogo indexa substantivos, filtros, efeitos e regras reais de cada recurso, elevando drasticamente a precisão de agentes de IA e consultores de API. |
| **`/schemas/surfaces` e `/schemas/domain`** | O `AnnotationDrivenSurfaceDefinitionRegistry` cria surfaces automáticas (`list`, `detail`, `create`, `edit`) que, sem sobrescrita, herdam `description = ""` das classes-base, sem `tags`, sem `requiredAuthorities`/`allowedStates` e com `legalPurpose = null`. O `/schemas/domain` herda rótulos genéricos (`"Possui surface Abrir item"`). | `getById` (e outras surfaces explícitas) publicam título, descrição, ícone, finalidade legal LGPD (`legalPurpose` + `legalBasisRef`), estados e permissões coerentes com o negócio. |
| **Integrações estruturais (`@ReactiveDetermination`, `@BulkResourceOperations`, `@UiAnalytics`)** | `operationId` gerado automaticamente pelo Springdoc pode variar ou colidir (`create_1`, `update_2`) entre controllers com o mesmo nome de método. | `create` e `update` publicam `operationId` estável e único (ex.: `createEmployee`, `updateEmployee`), e `@UiAnalytics` (na classe ou em `groupByStats`) ancora projeções analíticas com segurança. |

> **Atenção ao ponto cego do validador estático:** o `SemanticMetadataReviewer` já bloqueia a ausência de uma surface de detalhe de item (`item-detail-surface-missing`) e cobra `operationId` explícito quando há `@ReactiveDetermination` (enquanto o `BulkResourceOperationBindings` valida a coerência de `operationId` em `@BulkResourceOperations` e `@BulkOperation`). Ele **não** acusa erro quando `@Operation.summary()` permanece genérico como `"Listar itens"` ou `"Criar item"`. Por isso, revisar a qualidade de negócio das sobrescritas faz parte da revisão de contrato do recurso (junto com o [Guia 06](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)).

---

## Matriz de decisão em 3 níveis

Um controller canônico herda mais de 20 endpoints, mas **você não precisa (nem deve) sobrescrever todos eles**. Separe os métodos em três níveis claros:

### Nível 1 — Sobrescrita essencial em todo recurso corporativo

Estes são os métodos que impactam diretamente o `SemanticMetadataReviewer`, o Quick View 360°, o catálogo de surfaces, o bulking governado e as determinações reativas:

| Método herdado | Rota | Por que sobrescrever | O que declarar |
|---|---|---|---|
| `getById` | `GET /{id}` | Obrigatório para satisfazer `item-detail-surface-missing`, ancorar Quick View 360° e enriquecer a surface `detail` sem duplicá-la | `@Override`, `@GetMapping("/{id}")`, `@UiSurface(id = "detail", kind = SurfaceKind.VIEW, scope = SurfaceScope.ITEM, ...)`, `legalPurpose` + `legalBasisRef` (se houver PII/LGPD), `@Operation(...)` |
| `filter` | `POST /filter` | É a porta principal de consulta usada por tabelas, agentes de IA e RAG; o texto genérico `"Filtrar registros"` não revela o domínio | `@Override`, `@PostMapping("/filter")`, `@Operation(operationId = ..., summary = ..., description = ...)` *(não coloque `@UiSurface(id = "list")` aqui — veja Armadilha #5)* |
| `create` *(recursos mutáveis)* | `POST` | Publica `operationId` estável (exigido por `@ReactiveDetermination`), substitui `"Criar item"` e documenta regras de admissão/cadastro | `@Override`, `@PostMapping`, `@Operation(operationId = ..., summary = ..., description = ...)`, mantendo **`@Valid @RequestBody`** |
| `update` *(recursos mutáveis)* | `PUT /{id}` | Publica `operationId` estável (para `@ReactiveDetermination` e alinhado a `@BulkResourceOperations.updateSourceOperationId`), documenta `If-Match`/ETag e campos imutáveis | `@Override`, `@PutMapping("/{id}")`, `@BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)`, `@Operation(operationId = ..., summary = ..., description = ...)`, mantendo **`@PathVariable` e `@Valid @RequestBody`** |

> **E `@UiAnalytics` em `/stats/group-by`?** Você **não precisa** sobrescrever `groupByStats` apenas para publicar projeções analíticas: declarar `@UiAnalytics` diretamente **em nível de classe no controller** já anexa `x-ui.analytics` à operação `POST /stats/group-by` preservando os exemplos e respostas padrão do starter. Sobrescreva `groupByStats` (como mostrado abaixo) somente se quiser também customizar `operationId`, `summary` e `description` de `/stats/group-by` — lembrando de redeclarar `@ApiResponses` (`200`, `400`, `501`), conforme a Armadilha #3.

### Nível 2 — Sobrescrita recomendada para máxima qualidade em RAG e catálogo OpenAPI

Sobrescreva estes métodos quando o recurso é consumido ativamente por consultores de API, pipelines RAG (`api_metadata`) ou integradores externos que dependem de documentação OpenAPI em linguagem de domínio para **todas** as operações de consulta e manutenção:

| Método herdado | Rota | Quando vale a pena sobrescrever |
|---|---|---|
| `getAll` | `GET /all` | Para substituir `"Listar itens"` e o fallback `"Endpoint para listar itens"` em `/schemas/catalog` e na surface automática `list` — e também quando precisar governar `id = "list"` com `@UiSurface(id = "list", ...)` (LGPD/authorities/tags) sem duplicar surfaces. |
| `groupByStats` | `POST /stats/group-by` | Quando precisar customizar `operationId`, `summary` e `description` analíticos além de `@UiAnalytics` em nível de classe (redeclarando `@ApiResponses` `200`/`400`/`501`). |
| `filterOptions` e `getOptionsByIds` | `POST /options/filter` e `GET /options/by-ids` | Para explicar no catálogo que o recurso serve como fonte de seleção/autocomplete para outros módulos. |
| `delete` e `deleteBatch` *(recursos com exclusão)* | `DELETE /{id:^(?!batch$).+}` e `DELETE /batch` | Para documentar efeitos colaterais, bloqueios de integridade (`409`) e restrições de exclusão — **sempre preservando a regex `/{id:^(?!batch$).+}` no `delete`**. |
| `filterByCursor`, `locate` e `getByIds` | `POST /filter/cursor`, `POST /locate`, `GET /by-ids` | Quando o catálogo OpenAPI do serviço precisa de cobertura 100% em PT-BR sem nenhum texto genérico remanescente. |

### Nível 3 — Quase nunca sobrescrever (deixe 100% com o starter)

Estes endpoints são infraestrutura protocolar da plataforma Praxis. Sobrescrevê-los gera ruído sem ganho semântico e aumenta o risco de regressão:

- `POST /option-sources/{sourceKey}/options/filter` e `GET|POST /option-sources/{sourceKey}/options/by-ids`
- `GET /schemas` (`getSchema`)
- `GET /capabilities` e `GET /{id}/capabilities`
- `GET /{id}/surfaces` e `GET /{id}/surfaces/{surfaceId}/summary`
- `GET /actions` e `GET /{id}/actions`
- `GET /stats/capabilities`, `GET /stats/recipes` e `POST /stats/recipes/{recipeId}`
- Eixos avançados de inteligência estatística (`/stats/inference`, `/stats/anomalies`, `/stats/simulation`, `/stats/counterfactual`), salvo quando houver customização analítica explícita

> **E recursos somente leitura (`AbstractReadOnlyResourceController`)?** Aplicam exatamente a mesma matriz: sobrescreva `getById` (`@UiSurface(id = "detail")`), `filter` e `groupByStats` no Nível 1, e opcionalmente `getAll`/`filterOptions`/`getOptionsByIds` no Nível 2 — obviamente sem `create`, `update`, `delete` ou `deleteBatch`.

---

## Controller completo de referência

O exemplo abaixo evolui o `EmployeeController` do [Guia 01](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) para o padrão de produção: **todas as sobrescritas delegam em uma única linha para `super.*(...)`**, preservam integralmente anotações de parâmetro, `@Valid`, regex de `DELETE`, `@BulkResourceOperation`, `RestApiErrorResponse` e finalidade legal LGPD (`LegalTreatmentPurpose`).

```java
package com.example.hr.employee.controller;

import com.example.hr.constants.ApiPaths;
import com.example.hr.employee.dto.CreateEmployeeDTO;
import com.example.hr.employee.dto.EmployeeResponseDTO;
import com.example.hr.employee.dto.UpdateEmployeeDTO;
import com.example.hr.employee.dto.filter.EmployeeFilterDTO;
import com.example.hr.employee.service.EmployeeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import org.praxisplatform.uischema.annotation.AnalyticsDimensionBinding;
import org.praxisplatform.uischema.annotation.AnalyticsIntent;
import org.praxisplatform.uischema.annotation.AnalyticsMetricBinding;
import org.praxisplatform.uischema.annotation.AnalyticsOperation;
import org.praxisplatform.uischema.annotation.AnalyticsProjection;
import org.praxisplatform.uischema.annotation.ApiGroup;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.FilterCriterion;
import org.praxisplatform.uischema.annotation.LegalTreatmentPurpose;
import org.praxisplatform.uischema.annotation.QuickFilter;
import org.praxisplatform.uischema.annotation.QuickFilterTone;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.annotation.UiAnalytics;
import org.praxisplatform.uischema.annotation.UiSurface;
import org.praxisplatform.uischema.bulk.BulkResourceOperation;
import org.praxisplatform.uischema.controller.base.AbstractResourceController;
import org.praxisplatform.uischema.dto.OptionDTO;
import org.praxisplatform.uischema.rest.response.RestApiErrorResponse;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import org.praxisplatform.uischema.rest.response.RestApiResponseGroupByStatsResponse;
import org.praxisplatform.uischema.stats.dto.GroupByStatsRequest;
import org.praxisplatform.uischema.stats.dto.GroupByStatsResponse;
import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceScope;
import org.springframework.data.domain.Page;
import org.springframework.hateoas.EntityModel;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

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
        metadataFields = {"hireDate", "active"},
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

    // -------------------------------------------------------------------------
    // Nível 1 — Sobrescritas essenciais (Surface detail, Filter, Create, Update, Stats)
    // -------------------------------------------------------------------------

    @Override
    @GetMapping("/{id}")
    @Operation(
        operationId = "getEmployeeById",
        summary = "Consultar detalhes de um colaborador",
        description = "Retorna dados cadastrais, e-mail corporativo, salário base, data de admissão e situação do vínculo do colaborador selecionado."
    )
    @UiSurface(
        id = "detail",
        kind = SurfaceKind.VIEW,
        scope = SurfaceScope.ITEM,
        title = "Detalhes do Colaborador",
        description = "Visualização completa dos dados cadastrais, remuneração e situação operacional do colaborador.",
        intent = "detail",
        icon = "badge",
        order = 10,
        legalPurpose = LegalTreatmentPurpose.HUMAN_RESOURCES_ADMINISTRATION,
        legalBasisRef = "LGPD Art. 7, V"
    )
    public ResponseEntity<RestApiResponse<EmployeeResponseDTO>> getById(@PathVariable Long id) {
        return super.getById(id);
    }

    @Override
    @PostMapping("/filter")
    @Operation(
        operationId = "filterEmployees",
        summary = "Filtrar colaboradores com paginação",
        description = "Consulta paginada de colaboradores por busca ampla (nome ou e-mail), situação ativa, faixa salarial e período ou janela recente de admissão."
    )
    public ResponseEntity<RestApiResponse<Page<EntityModel<EmployeeResponseDTO>>>> filter(
            @RequestBody EmployeeFilterDTO filterDTO,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "includeIds", required = false) List<Long> includeIds,
            @RequestParam MultiValueMap<String, String> queryParams
    ) {
        return super.filter(filterDTO, page, size, includeIds, queryParams);
    }

    @Override
    @PostMapping
    @Operation(
        operationId = "createEmployee",
        summary = "Cadastrar novo colaborador",
        description = "Admite e registra um novo colaborador no cadastro de RH com nome civil, e-mail corporativo, salário base, data de admissão e situação inicial."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Colaborador cadastrado com sucesso.", useReturnTypeSchema = true),
        @ApiResponse(responseCode = "400", description = "Payload inválido ou violação de validação.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))),
        @ApiResponse(responseCode = "403", description = "Operação de criação indisponível para o contexto atual.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))),
        @ApiResponse(responseCode = "409", description = "Conflito com colaborador já existente.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))),
        @ApiResponse(responseCode = "422", description = "Violação de regra funcional de admissão.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))),
        @ApiResponse(responseCode = "500", description = "Falha interna sanitizada.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class)))
    })
    public ResponseEntity<RestApiResponse<EmployeeResponseDTO>> create(@Valid @RequestBody CreateEmployeeDTO dto) {
        return super.create(dto);
    }

    @Override
    @BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)
    @PutMapping("/{id}")
    @Operation(
        operationId = "updateEmployee",
        summary = "Atualizar dados de um colaborador",
        description = "Atualiza dados cadastrais, salário base, data de admissão e situação do colaborador preservando o identificador da rota. Respeita If-Match quando o recurso for versionado."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Colaborador atualizado com sucesso.", useReturnTypeSchema = true),
        @ApiResponse(responseCode = "400", description = "Payload inválido ou violação de validação.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))),
        @ApiResponse(responseCode = "403", description = "Operação de edição indisponível para o contexto atual.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Colaborador não encontrado.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))),
        @ApiResponse(responseCode = "409", description = "Conflito com dados existentes ou dependentes.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))),
        @ApiResponse(responseCode = "412", description = "ETag informado em If-Match não corresponde à versão atual.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))),
        @ApiResponse(responseCode = "422", description = "Violação de regra funcional de atualização.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))),
        @ApiResponse(responseCode = "428", description = "Cabeçalho If-Match obrigatório em recurso versionado.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))),
        @ApiResponse(responseCode = "500", description = "Falha interna sanitizada.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class)))
    })
    public ResponseEntity<RestApiResponse<EmployeeResponseDTO>> update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateEmployeeDTO dto
    ) {
        return super.update(id, dto);
    }

    // -------------------------------------------------------------------------
    // Nível 2 — Sobrescritas recomendadas para máxima clareza em OpenAPI e RAG
    // -------------------------------------------------------------------------

    @Override
    @PostMapping("/stats/group-by")
    @Operation(
        operationId = "groupEmployeesByStats",
        summary = "Agrupar indicadores de colaboradores",
        description = "Calcula agrupamentos e métricas agregadas (contagem e soma/média salarial) sobre o recorte filtrado de colaboradores por situação ativa."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Buckets agregados retornados com sucesso.", content = @Content(schema = @Schema(implementation = RestApiResponseGroupByStatsResponse.class))),
        @ApiResponse(responseCode = "400", description = "Requisição de estatísticas inválida.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))),
        @ApiResponse(responseCode = "501", description = "Operação de estatísticas não suportada pelo recurso.", content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class)))
    })
    @UiAnalytics(
        projections = {
            @AnalyticsProjection(
                id = "employees-by-active-status",
                intent = AnalyticsIntent.COMPOSITION,
                sourceOperation = AnalyticsOperation.GROUP_BY,
                primaryDimension = @AnalyticsDimensionBinding(
                    field = "active",
                    label = "Situação",
                    keyFilterField = "active"
                ),
                primaryMetrics = {
                    @AnalyticsMetricBinding(field = "id", aggregation = "count", alias = "totalEmployees", label = "Colaboradores")
                },
                crossFilter = true
            )
        }
    )
    public ResponseEntity<RestApiResponse<GroupByStatsResponse>> groupByStats(
            @RequestBody GroupByStatsRequest<EmployeeFilterDTO> request
    ) {
        return super.groupByStats(request);
    }

    @Override
    @GetMapping("/all")
    @Operation(
        operationId = "listAllEmployees",
        summary = "Listar todos os colaboradores",
        description = "Retorna a relação completa de colaboradores cadastrados para conferência operacional, tabelas leves ou sincronização."
    )
    public ResponseEntity<RestApiResponse<List<EntityModel<EmployeeResponseDTO>>>> getAll() {
        return super.getAll();
    }

    @Override
    @PostMapping("/options/filter")
    @Operation(
        operationId = "filterEmployeeOptions",
        summary = "Pesquisar colaboradores para seleção",
        description = "Retorna opções compactas (id e nome) de colaboradores para campos de seleção, autocomplete e filtros dependentes."
    )
    public ResponseEntity<Page<OptionDTO<Long>>> filterOptions(
            @RequestBody EmployeeFilterDTO filterDTO,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam MultiValueMap<String, String> queryParams
    ) {
        return super.filterOptions(filterDTO, page, size, queryParams);
    }

    @Override
    @GetMapping("/options/by-ids")
    @Operation(
        operationId = "getEmployeeOptionsByIds",
        summary = "Reidratar colaboradores selecionados",
        description = "Recupera identificador e rótulo de colaboradores já selecionados em formulários ou filtros salvos."
    )
    public ResponseEntity<List<OptionDTO<Long>>> getOptionsByIds(
            @RequestParam(name = "ids", required = false) List<Long> ids
    ) {
        return super.getOptionsByIds(ids);
    }

    @Override
    @DeleteMapping("/{id:^(?!batch$).+}")
    @Operation(
        operationId = "deleteEmployee",
        summary = "Excluir colaborador",
        description = "Remove o registro do colaborador informado quando não houver vínculos ou históricos dependentes que impeçam a exclusão."
    )
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        return super.delete(id);
    }

    @Override
    @DeleteMapping("/batch")
    @Operation(
        operationId = "deleteEmployeesBatch",
        summary = "Excluir colaboradores em lote",
        description = "Remove em lote os colaboradores correspondentes aos identificadores enviados, validando disponibilidade de exclusão para cada registro."
    )
    public ResponseEntity<Void> deleteBatch(@RequestBody List<Long> ids) {
        return super.deleteBatch(ids);
    }
}
```

---

## As 6 armadilhas reais ao sobrescrever

Estas seis armadilhas foram observadas diretamente na prática ao evoluir hosts corporativos sobre o starter — evite todas elas:

### 1. Esquecer anotações de parâmetro (`@Valid`, `@RequestBody`, `@PathVariable`, `@RequestParam`)
Na especificação da linguagem Java, anotações em **parâmetros de método** **não são herdadas** quando uma subclasse sobrescreve o método:
- Esquecer **`@Valid`** em `create` ou `update` desliga o **[Jakarta Bean Validation](https://jakarta.ee/specifications/bean-validation/)** silenciosamente (payloads inválidos deixam de retornar `400`).
- Esquecer **`@RequestBody`** faz o Spring MVC tratar o DTO como `@ModelAttribute` (binding de query/form, recebendo todos os campos nulos!).
- Esquecer **`@PathVariable`** em `id` ou **`@RequestParam`** em `page`, `size`, `ids`, `includeIds` e `queryParams` quebra o binding da requisição (além da flag `-parameters` / [JEP 118](https://openjdk.org/jeps/118) no `maven-compiler-plugin` para preservar nomes de parâmetros no bytecode).
- **Regra:** copie sempre a assinatura completa de parâmetros com todas as anotações da classe-base e marque o método com `@Override`.

### 2. Trocar `@DeleteMapping("/{id:^(?!batch$).+}")` por `@DeleteMapping("/{id}")`
Na classe-base `AbstractUnitDeleteResourceController`, o `delete` usa a expressão regular com *negative lookahead* `/{id:^(?!batch$).+}` sobre o segmento de caminho da URI ([RFC 3986](https://datatracker.ietf.org/doc/html/rfc3986)) para impedir qualquer ambiguidade com `DELETE /batch` (`AbstractResourceController`) — especialmente quando o `ID` é `String` ou chave composta. Ao sobrescrever `delete`, **mantenha exatamente `@DeleteMapping("/{id:^(?!batch$).+}")`**.

### 3. Degradar `@ApiResponses` ou perder respostas embutidas em `@Operation`
No Springdoc 2.8.x sobre **[OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3)** (`Responses Object`), existem dois comportamentos distintos que pegam muitos desenvolvedores de surpresa:
- **`@ApiResponses` é mesclado por `responseCode`:** quando você sobrescreve `delete` ou `deleteBatch` declarando **apenas `@Operation(...)`** (sem `@ApiResponses`), o Springdoc herda automaticamente todas as `@ApiResponses` da classe-base (incluindo `RestApiErrorResponse`). Porém, se você redeclarar um código específico (ex.: `400` ou `409`) **sem** `content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))`, esse código perde o schema de erro estruturado.
- **`@Operation` substitui integralmente o `@Operation` da classe-base:** nos endpoints `/stats/group-by`, `/stats/timeseries` e `/stats/distribution`, a classe-base declara `requestBody` (exemplos) e `responses` (`200`, `400`, `501`) **dentro de `@Operation(...)`**. Se você sobrescrever `groupByStats` com um `@Operation` simples, perde essas respostas se não redeclarar `@ApiResponses` (como feito no exemplo acima). Quando só precisar publicar `@UiAnalytics`, prefira anotá-lo **em nível de classe no controller**.

### 4. Conflito de `operationId` em `@BulkResourceOperations` (e clareza de `@BulkResourceOperation`)
O starter usa busca mesclada (`AnnotatedElementUtils.findMergedAnnotation`), então `@BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)` continua sendo herdado de `AbstractCreateUpdateResourceController.update` (redeclará-lo na subclasse é uma boa prática de clareza para inspeção direta). A **armadilha real de runtime** acontece quando o controller declara `@BulkResourceOperations(updateSourceOperationId = "...")` e sobrescreve `update` com um `@Operation(operationId = "...")` **diferente**: `BulkResourceOperationBindings.validate()` falha na inicialização por conflito de identidade do papel `UPDATE_SOURCE`. Mantenha ambos idênticos (ou deixe `operationId` vazio para preenchimento automático pelo customizer de bulk).

### 5. Duplicar surfaces automáticas (`list`, `detail`, `create`, `edit`) em outro método
O `AnnotationDrivenSurfaceDefinitionRegistry` gera automaticamente quatro surfaces sobre métodos específicos da classe-base: `list` em `getAll`, `detail` em `getById`, `create` em `create` e `edit` em `update`. Como o registro **não deduplica por `id` entre métodos diferentes**:
- Colocar `@UiSurface(id = "detail", ...)` em um segundo método `@GetMapping("/{id}/detail")` sem anotar `getById` publica **duas** surfaces com `id = "detail"`.
- Colocar `@UiSurface(id = "list", ...)` em `filter` (`POST /filter`) sem anotar `getAll` publica **duas** surfaces com `id = "list"`.
- **Solução correta:** para customizar uma surface padrão (título, descrição, `legalPurpose`/`legalBasisRef`, `requiredAuthorities`), anote o **próprio método herdado correspondente** (`getById` para `detail`, `getAll` para `list`, `create` para `create`, `update` para `edit`). Para visões adicionais (como um dossiê 360° ou filtro especializado), use um **`id` distinto** (ex.: `id = "hero-profile"`, `id = "ficha-resumo"` ou `id = "filter"`).

### 6. Misturar `@UiSurface` e `@WorkflowAction` no mesmo método
Um endpoint pertence a **exatamente um** catálogo semântico: experiência/projeção (`@UiSurface`) ou comando explícito de negócio (`@WorkflowAction`). Declarar ambos no mesmo método gera conflito nos registries semânticos (`AnnotationDrivenSurfaceDefinitionRegistry` ou `AnnotationDrivenActionDefinitionRegistry`, conforme `AnnotationConflictMode`).

---

## Quando criar um endpoint novo em vez de sobrescrever

Sobrescrever um método herdado serve para **enriquecer o contrato semântico de uma operação canônica que já existe** (sempre delegando para `super.*`). Crie um **método novo** no controller somente quando o domínio exigir uma nova capacidade tipada:

| Necessidade do domínio | Padrão correto (endpoint novo) | Anotações canônicas |
|---|---|---|
| **Visão especializada / Dossiê 360°** (DTO de projeção próprio, mais rico ou enxuto que `ResponseDTO`) | `@GetMapping("/{id}/profile")` | `@UiSurface(id = "hero-profile", kind = SurfaceKind.READ_PROJECTION, scope = SurfaceScope.ITEM, ...)` + `@Operation(...)` |
| **Formulário de edição parcial focado** (ex.: atualizar apenas dados bancários ou contato, com DTO próprio) | `@PatchMapping("/{id}/contact")` | `@ResourceIntent(id = "contact", ...)` + `@UiSurface(id = "edit-contact", kind = SurfaceKind.PARTIAL_FORM, scope = SurfaceScope.ITEM, ...)` + `@Operation(...)` |
| **Sub-recurso relacionado** (ex.: dependentes ou histórico de carreira do colaborador) | `@GetMapping("/{id}/dependents")` | `@UiSurface(id = "dependents", kind = SurfaceKind.READ_PROJECTION, scope = SurfaceScope.ITEM, relatedChildResourceKey = ..., relatedChildResourcePath = ..., relatedChildParentField = ..., ...)` *(os 3 atributos `relatedChild*` são obrigatórios juntos)* + `@Operation(...)` |
| **Comando de negócio com transição de estado** (ex.: aprovar, desligar, reativar, homologar) | `@PostMapping("/{id}/actions/deactivate")` | `@WorkflowAction(id = "deactivate", scope = ActionScope.ITEM, ...)` + `@Operation(...)` (nunca `@UiSurface`) |

Para aprofundar os critérios de modelagem entre esses quatro casos, consulte o [Guia 04](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) e o [Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md).

---

## Prompt recomendado e checklist

### Prompt recomendado para IA enriquecer um controller existente

```text
Evolua o controller canônico abaixo (que estende AbstractResourceController ou AbstractReadOnlyResourceController)
para o padrão de produção do praxis-metadata-starter, seguindo os Guias 06 e 07.

Regras obrigatórias:
1. Sobrescreva no Nível 1:
   - getById (GET /{id}) com @UiSurface(id="detail", kind=SurfaceKind.VIEW, scope=SurfaceScope.ITEM, ...) + legalPurpose/legalBasisRef quando houver dados pessoais/LGPD + @Operation com operationId único
   - filter (POST /filter) com @Operation(operationId, summary, description) descrevendo filtros e casos de uso reais (NÃO coloque @UiSurface(id="list") em filter; para governar "list", anote getAll)
   - create (POST) e update (PUT /{id}) em recursos mutáveis, com operationId estável (idêntico a updateSourceOperationId se houver @BulkResourceOperations), preservando @Valid, @RequestBody e @PathVariable (e preferencialmente @BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE) explícito no update)
   - Prefira declarar @UiAnalytics em nível de classe no controller; só sobrescreva groupByStats se precisar customizar operationId/descrição (redeclarando @ApiResponses 200/400/501)
2. Se o recurso exigir cobertura completa de catálogo/RAG (Nível 2), sobrescreva também getAll, filterOptions, getOptionsByIds, delete (preservando @DeleteMapping("/{id:^(?!batch$).+}")) e deleteBatch.
3. NÃO sobrescreva endpoints protocolares de Nível 3 (/capabilities, /surfaces, /actions, /schemas, /option-sources/*, /stats/capabilities, /stats/recipes).
4. Toda sobrescrita deve usar @Override, preservar integralmente TODAS as anotações de parâmetro da classe-base e delegar em uma linha para super.*(...).
5. Se redeclarar @ApiResponses, preserve o schema RestApiErrorResponse nos códigos de erro (para manter os códigos padrão da classe-base em delete/deleteBatch, basta declarar apenas @Operation).
6. Não duplique IDs de surfaces automáticas (list/detail/create/edit) em endpoints separados; use IDs distintos (ex.: hero-profile, ficha-resumo) para projeções adicionais.
```

### Checklist de verificação após sobrescrever endpoints

- [ ] Todas as sobrescritas usam `@Override` e delegam diretamente para `super.*(...)` sem duplicar lógica de infraestrutura
- [ ] `create` e `update` preservam `@Valid`, `@RequestBody`, `@PathVariable` e alinhamento de `operationId` com `@BulkResourceOperations(updateSourceOperationId = ...)` (quando presente)
- [ ] `filter`, `filterOptions`, `getOptionsByIds` preservam todas as anotações `@RequestBody` / `@RequestParam` / `MultiValueMap`
- [ ] `delete` preserva `@DeleteMapping("/{id:^(?!batch$).+}")`
- [ ] `groupByStats` (se sobrescrito) redeclara `@ApiResponses` (`200` com `RestApiResponseGroupByStatsResponse`, `400`, `501`), ou `@UiAnalytics` foi mantido em nível de classe
- [ ] `getById` declara `@UiSurface(id = "detail", ...)` (sem criar outro endpoint com `id = "detail"`, nem `@UiSurface(id = "list")` fora de `getAll`) e declara `legalPurpose` + `legalBasisRef` quando projeta dados pessoais/LGPD
- [ ] Nenhum `@Operation` de Nível 1/2 mantém textos genéricos do starter (`"Listar itens"`, `"Filtrar registros"`, `"Abrir item"`, `"Criar item"`, `"Editar item"`, `"Excluir item"`)
- [ ] `operationId` é único e estável em todos os métodos sobrescritos
- [ ] `SemanticMetadataReviewer.reviewResourceController(...)` e `PraxisExpressionStaticValidator.validateControllerSurfaces(...)` retornam zero erros
- [ ] `GET /schemas/catalog`, `GET /schemas/surfaces?resource={resourceKey}` e `GET /schemas/domain?resource={resourceKey}` refletem os títulos e descrições de negócio (sem duplicação de `detail` ou `list`)

---

## Referências

### Documentação Interna da Praxis Platform

- [Guia 01 — IA Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
- [Guia 02 — IA Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Guia 04 — Quando Usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
- [Quick View 360° e Curadoria Executiva Inteligente](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md)
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Erros e Respostas](ERROS-E-RESPOSTAS.md)
- [Hub de Conceitos Fundamentais](../concepts/index.md) · [Self-describing APIs](../concepts/self-describing-apis.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos e Schemas:** [OpenAPI Specification 3.0 (`Operation` & `Responses`)](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/)
- **HTTP, URI e Java:** [RFC 9110 — HTTP Semantics](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 3986 — URI Path Segments](https://datatracker.ietf.org/doc/html/rfc3986) · [Jakarta Bean Validation (`@Valid`)](https://jakarta.ee/specifications/bean-validation/) · [JEP 118 — Parameter Names at Runtime](https://openjdk.org/jeps/118)
