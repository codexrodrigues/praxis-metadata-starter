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

No **Dia 1** (bootstrap de uma aplicação nova ou protótipo), estender `AbstractResourceController` ou `AbstractReadOnlyResourceController` com um controller quase vazio é uma enorme vantagem: você ganha mais de 20 endpoints REST prontos, validação, paginação, opções, analytics, exportação e discovery sem escrever boilerplate.

Porém, em **recursos corporativos reais operados por humanos, UIs generativas e agentes de IA**, manter todos os métodos herdados sem sobrescrita gera quatro degradações concretas — mesmo quando o recurso compila e funciona perfeitamente em HTTP:

| Superfície da plataforma | O que acontece sem sobrescrita | O que muda com sobrescrita de domínio |
|---|---|---|
| **OpenAPI (`/v3/api-docs/{grupo}`)** | Todos os recursos publicam textos genéricos idênticos da classe-base: `"Listar itens"`, `"Filtrar registros"`, `"Abrir item"`, `"Criar item"`, `"Editar item"`, `"Excluir item"`, sem `description` de negócio. | Cada operação descreve o domínio real (`"Filtrar colaboradores por busca ampla, vínculo ativo, faixa salarial e admissão"`), diferenciando recursos parecidos. |
| **`/schemas/catalog` e RAG (`api_metadata`)** | Quando `@Operation.description` está vazio, o `DomainCatalogController` sintetiza fallbacks genéricos (`"Endpoint para listar itens"`, `"Endpoint para criar item"`). Em um host com dezenas de recursos, a busca vetorial/RAG recebe textos repetidos e perde precisão. | O catálogo indexa substantivos, filtros, efeitos e regras reais de cada recurso, elevando drasticamente a precisão de agentes de IA e consultores de API. |
| **`/schemas/surfaces` e `/schemas/domain`** | O `AnnotationDrivenSurfaceDefinitionRegistry` cria surfaces automáticas (`list`, `detail`, `create`, `edit`) com `description = ""`, sem `tags`, sem `requiredAuthorities`/`allowedStates` e com `legalPurpose = null`. O `/schemas/domain` herda rótulos genéricos (`"Possui surface Abrir item"`). | `getById` (e outras surfaces explícitas) publicam título, descrição, ícone, finalidade legal LGPD (`legalPurpose` + `legalBasisRef`), estados e permissões coerentes com o negócio. |
| **Integrações estruturais (`@ReactiveDetermination`, `@BulkResourceOperations`, `@UiAnalytics`)** | `operationId` gerado automaticamente pelo Springdoc pode variar ou colidir (`create_1`, `update_2`) entre controllers com o mesmo nome de método. | `create` e `update` publicam `operationId` estável e único (ex.: `createEmployee`, `updateEmployee`), e `groupByStats` ou o controller ancoram projeções `@UiAnalytics` com segurança. |

> **Atenção ao ponto cego do validador estático:** o `SemanticMetadataReviewer` já bloqueia a ausência de uma surface de detalhe de item (`item-detail-surface-missing`) e cobra `operationId` explícito quando há `@ReactiveDetermination` ou `@BulkResourceOperations`. Ele **não** acusa erro quando `@Operation.summary()` permanece genérico como `"Listar itens"` ou `"Criar item"`. Por isso, revisar a qualidade de negócio das sobrescritas faz parte da revisão de contrato do recurso (junto com o [Guia 06](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)).

---

## Matriz de decisão em 3 níveis

Um controller canônico herda mais de 20 endpoints, mas **você não precisa (nem deve) sobrescrever todos eles**. Separe os métodos em três níveis claros:

### Nível 1 — Sobrescrita essencial em todo recurso corporativo

Estes são os métodos que impactam diretamente o `SemanticMetadataReviewer`, o Quick View 360°, o catálogo de surfaces, o bulking governado, as determinações reativas e o analytics:

| Método herdado | Rota | Por que sobrescrever | O que declarar |
|---|---|---|---|
| `getById` | `GET /{id}` | Obrigatório para satisfazer `item-detail-surface-missing`, ancorar Quick View 360° e enriquecer a surface `detail` sem duplicá-la | `@Override`, `@GetMapping("/{id}")`, `@UiSurface(id = "detail", kind = SurfaceKind.VIEW, scope = SurfaceScope.ITEM, ...)`, `legalPurpose` + `legalBasisRef` (se houver PII/LGPD), `@Operation(...)` |
| `filter` | `POST /filter` | É a porta principal de consulta usada por tabelas, agentes de IA e RAG; o texto genérico `"Filtrar registros"` não revela o domínio | `@Override`, `@PostMapping("/filter")`, `@Operation(operationId = ..., summary = ..., description = ...)` (e opcionalmente `@UiSurface(id = "list", ...)` se quiser governar a lista com LGPD/authorities) |
| `create` *(recursos mutáveis)* | `POST` | Publica `operationId` estável (exigido por `@ReactiveDetermination`), substitui `"Criar item"` e documenta regras de admissão/cadastro | `@Override`, `@PostMapping`, `@Operation(operationId = ..., summary = ..., description = ...)`, mantendo **`@Valid @RequestBody`** |
| `update` *(recursos mutáveis)* | `PUT /{id}` | Publica `operationId` estável (exigido por `@BulkResourceOperations` e `@ReactiveDetermination`), documenta `If-Match`/ETag e campos imutáveis | `@Override`, `@PutMapping("/{id}")`, **`@BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)`**, `@Operation(operationId = ..., summary = ..., description = ...)`, mantendo **`@PathVariable` e `@Valid @RequestBody`** |
| `groupByStats` *(quando houver `@UiAnalytics` por método)* | `POST /stats/group-by` | Âncora canônica de projeções `@UiAnalytics` (também suportada em nível de classe no controller) e documentação analítica de domínio | `@Override`, `@PostMapping("/stats/group-by")`, `@Operation(...)`, `@UiAnalytics(projections = {...})`, mantendo **`@RequestBody`** |

### Nível 2 — Sobrescrita recomendada para máxima qualidade em RAG e catálogo OpenAPI

Sobrescreva estes métodos quando o recurso é consumido ativamente por consultores de API, pipelines RAG (`api_metadata`) ou integradores externos que dependem de documentação OpenAPI em linguagem de domínio para **todas** as operações CRUD/consulta:

| Método herdado | Rota | Quando vale a pena sobrescrever |
|---|---|---|
| `getAll` | `GET /all` | Para substituir `"Listar itens"` e o fallback `"Endpoint para listar itens"` em `/schemas/catalog` e na surface automática `list`. |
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

    @Override
    @PostMapping("/stats/group-by")
    @Operation(
        operationId = "groupEmployeesByStats",
        summary = "Agrupar indicadores de colaboradores",
        description = "Calcula agrupamentos e métricas agregadas (contagem e soma/média salarial) sobre o recorte filtrado de colaboradores por situação ativa."
    )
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
                    @AnalyticsMetricBinding(field = "id", aggregation = "count", label = "Colaboradores")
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

    // -------------------------------------------------------------------------
    // Nível 2 — Sobrescritas recomendadas para máxima clareza em OpenAPI e RAG
    // -------------------------------------------------------------------------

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
Em Java, anotações em **parâmetros de método** **não são herdadas** quando uma subclasse sobrescreve o método:
- Esquecer **`@Valid`** em `create` ou `update` desliga o Bean Validation silenciosamente (payloads inválidos deixam de retornar `400`).
- Esquecer **`@RequestBody`** faz o Spring tratar o DTO como `@ModelAttribute` (binding de query/form, recebendo todos os campos nulos!).
- Esquecer **`@PathVariable`** em `id` ou **`@RequestParam`** em `page`, `size`, `ids`, `includeIds` e `queryParams` quebra o binding da requisição.
- **Regra:** copie sempre a assinatura completa de parâmetros com todas as anotações da classe-base e marque o método com `@Override`.

### 2. Trocar `@DeleteMapping("/{id:^(?!batch$).+}")` por `@DeleteMapping("/{id}")`
Na classe-base `AbstractUnitDeleteResourceController`, o `delete` usa a regex `/{id:^(?!batch$).+}` para impedir qualquer ambiguidade com `DELETE /batch` (`AbstractResourceController`) — especialmente quando o `ID` é `String` ou chave composta. Ao sobrescrever `delete`, **mantenha exatamente `@DeleteMapping("/{id:^(?!batch$).+}")`**.

### 3. Redeclarar `@ApiResponses` perdendo `RestApiErrorResponse` e status canônicos
Quando você redeclara `@ApiResponses` em `create`, `update` ou `delete`, o Springdoc **substitui** o bloco `@ApiResponses` da classe-base. Se você omitir `content = @Content(schema = @Schema(implementation = RestApiErrorResponse.class))` ou suprimir `403`, `412`, `422`, `428` e `500`, o OpenAPI publicado fica mais pobre do que o padrão do starter.
- **Regra:** se quiser apenas melhorar o texto de negócio e o conjunto de códigos do starter já atender, declare só `@Operation(...)` (como em `filter`, `delete` e `deleteBatch` acima). Quando redeclarar `@ApiResponses`, preserve todos os códigos relevantes e o schema `RestApiErrorResponse`.

### 4. Omitir `@BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)` ao sobrescrever `update`
Em `AbstractCreateUpdateResourceController`, o método `update` carrega `@BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)`. Ao sobrescrever `update` — especialmente em recursos com bulking governado (`@BulkResourceOperations`) — redeclare explicitamente `@BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)` para manter a descoberta e a inspeção declarada 100% explícitas.

### 5. Duplicar a surface `id = "detail"` ao criar um endpoint separado `GET /{id}/detail`
Se você **não** anotar `getById` com `@UiSurface(id = "detail", ...)` e criar um segundo método `@GetMapping("/{id}/detail")` anotado com `@UiSurface(id = "detail", ...)`, o `AnnotationDrivenSurfaceDefinitionRegistry` emitirá **duas** surfaces com `id = "detail"` para o mesmo recurso (a automática de `getById` + a explícita de `/{id}/detail`).
- **Solução correta:**
  - Para a visão principal de detalhe do item, sobrescreva `getById` com `@UiSurface(id = "detail", ...)` (substituindo a surface automática sem duplicação).
  - Para visões complementares ou projeções executivas adicionais (como um dossiê 360°), crie um endpoint separado com **outro `id`** (por exemplo `id = "hero-profile"` ou `id = "ficha-resumo"`, `kind = SurfaceKind.READ_PROJECTION`) e referencie-o em `@ResourceReference(surfaceId = "detail", previewSurfaceId = "hero-profile")`.

### 6. Misturar `@UiSurface` e `@WorkflowAction` no mesmo método
Um endpoint pertence a **exatamente um** catálogo semântico: experiência/projeção (`@UiSurface`) ou comando explícito de negócio (`@WorkflowAction`). Declarar ambos no mesmo método causa falha/conflito no `AnnotationDrivenSurfaceDefinitionRegistry`.

---

## Quando criar um endpoint novo em vez de sobrescrever

Sobrescrever um método herdado serve para **enriquecer o contrato semântico de uma operação canônica que já existe** (sempre delegando para `super.*`). Crie um **método novo** no controller somente quando o domínio exigir uma nova capacidade tipada:

| Necessidade do domínio | Padrão correto (endpoint novo) | Anotações canônicas |
|---|---|---|
| **Visão especializada / Dossiê 360°** (DTO de projeção próprio, mais rico ou enxuto que `ResponseDTO`) | `@GetMapping("/{id}/profile")` | `@UiSurface(id = "hero-profile", kind = SurfaceKind.READ_PROJECTION, scope = SurfaceScope.ITEM, ...)` + `@Operation(...)` |
| **Formulário de edição parcial focado** (ex.: atualizar apenas dados bancários ou contato, com DTO próprio) | `@PatchMapping("/{id}/contact")` | `@ResourceIntent(id = "contact", ...)` + `@UiSurface(id = "edit-contact", kind = SurfaceKind.PARTIAL_FORM, scope = SurfaceScope.ITEM, ...)` + `@Operation(...)` |
| **Sub-recurso relacionado** (ex.: dependentes ou histórico de carreira do colaborador) | `@GetMapping("/{id}/dependents")` | `@UiSurface(id = "dependents", kind = SurfaceKind.READ_PROJECTION, scope = SurfaceScope.ITEM, relatedChildResourceKey = ..., ...)` + `@Operation(...)` |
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
   - filter (POST /filter) com @Operation(operationId, summary, description) descrevendo filtros e casos de uso reais
   - create (POST) e update (PUT /{id}) em recursos mutáveis, com operationId estável, preservando @Valid, @RequestBody, @PathVariable e @BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE) no update
   - groupByStats (POST /stats/group-by) com @Operation e @UiAnalytics quando houver projeções analíticas
2. Se o recurso exigir cobertura completa de catálogo/RAG (Nível 2), sobrescreva também getAll, filterOptions, getOptionsByIds, delete (preservando @DeleteMapping("/{id:^(?!batch$).+}")) e deleteBatch.
3. NÃO sobrescreva endpoints protocolares de Nível 3 (/capabilities, /surfaces, /actions, /schemas, /option-sources/*, /stats/capabilities, /stats/recipes).
4. Toda sobrescrita deve usar @Override, preservar integralmente TODAS as anotações de parâmetro da classe-base e delegar em uma linha para super.*(...).
5. Se redeclarar @ApiResponses, preserve os códigos HTTP canônicos e o schema RestApiErrorResponse.
6. Não crie @GetMapping("/{id}/detail") com id="detail" em paralelo ao getById; use o próprio getById para id="detail" e IDs distintos para projeções adicionais.
```

### Checklist de verificação após sobrescrever endpoints

- [ ] Todas as sobrescritas usam `@Override` e delegam diretamente para `super.*(...)` sem duplicar lógica de infraestrutura
- [ ] `create` e `update` preservam `@Valid`, `@RequestBody` (e `@PathVariable` + `@BulkResourceOperation(UPDATE_SOURCE)` no `update`)
- [ ] `filter`, `filterOptions`, `getOptionsByIds` preservam todas as anotações `@RequestBody` / `@RequestParam` / `MultiValueMap`
- [ ] `delete` preserva `@DeleteMapping("/{id:^(?!batch$).+}")`
- [ ] `getById` declara `@UiSurface(id = "detail", ...)` (sem criar um segundo endpoint com `id = "detail"`) e declara `legalPurpose` + `legalBasisRef` quando projeta dados pessoais/LGPD
- [ ] Nenhum `@Operation` de Nível 1/2 mantém textos genéricos do starter (`"Listar itens"`, `"Filtrar registros"`, `"Abrir item"`, `"Criar item"`, `"Editar item"`, `"Excluir item"`)
- [ ] `operationId` é único e estável em todos os métodos sobrescritos
- [ ] `SemanticMetadataReviewer.reviewResourceController(...)` e `PraxisExpressionStaticValidator.validateControllerSurfaces(...)` retornam zero erros
- [ ] `GET /schemas/catalog`, `GET /schemas/surfaces?resource={resourceKey}` e `GET /schemas/domain?resource={resourceKey}` refletem os títulos e descrições de negócio (sem duplicação de `detail`)

---

## Referências

- [Guia 01 — IA Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
- [Guia 02 — IA Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Guia 04 — Quando Usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
- [Quick View 360° e Curadoria Executiva Inteligente](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md)
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Erros e Respostas](ERROS-E-RESPOSTAS.md)
