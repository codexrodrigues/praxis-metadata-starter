# Motor Declarativo de Operações em Lote (`AbstractBulkGovernedResourceController`)

> **Relação com os demais guias:** o [Guia 01](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) e o [Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md) cobrem recursos unitários e a hierarquia canônica de controllers. O [Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md) cobre `PATCH` parcial, `@UiSurface` e `@WorkflowAction`. O [Guia 07](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md) cobre a sobrescrita segura de `update` com `@BulkResourceOperation(UPDATE_SOURCE)`. Este guia ensina, com código Java compilável, payloads JSON reais e todos os invariantes de segurança, como adotar o **motor declarativo de operações em lote em 2 fases** (`AbstractBulkGovernedResourceController`, `JpaResourceBulkEngine` e `AbstractBaseResourceService.bulkDomainAdapter`).

## Como ler este guia

| Se você precisa... | Vá direto para |
|---|---|
| Entender o protocolo em 2 fases e comparar os 3 modos (`UNIFORM_UPDATE`, `PER_ITEM_UPDATE`, `DOMAIN_COMMAND`) | [Protocolo em 2 fases e os 3 modos](#protocolo-em-2-fases-e-os-3-modos) |
| Ver os payloads JSON reais de avaliação (`SET`/`CLEAR`, `EXPLICIT`/`QUERY`) e confirmação | [Payloads JSON reais do protocolo](#payloads-json-reais-do-protocolo) |
| Copiar exemplos compiláveis de `UpdateDTO` (`@BulkEditable`) e `AbstractBulkGovernedResourceController` | [Adoção no DTO, Controller e Schemas](#adoção-no-dto-controller-e-schemas) |
| Entender o conversor HTTP, codecs de ID e `BigDecimal` com `@JsonFormat(shape = STRING)` | [Contrato HTTP, codecs de identidade e tipos estritos](#contrato-http-codecs-de-identidade-e-tipos-estritos) |
| Montar `JpaResourceBulkEngine`, `BulkResourcePolicy` e `BulkOperationIdentityDiscovery` | [Composição explícita do engine](#composição-explícita-do-engine) |
| Entender prazos (30s / 5s), transação `REPEATABLE_READ`, hooks do service e `DOMAIN_COMMAND` | [Avaliação, confirmação e extensões de domínio](#avaliação-confirmação-e-extensões-de-domínio) |
| Configurar `BulkAuthorizationGuard`, multi-réplica e preview mascarado | [Governança de autorização, multi-réplica e preview mascarado](#governança-de-autorização-multi-réplica-e-preview-mascarado) |
| Revisar limites operacionais, `BulkOperationStatusLookup` e consumo no Angular | [Invariantes operacionais, limites e consumo no Angular](#invariantes-operacionais-limites-e-consumo-no-angular) |
| Evitar armadilhas fail-closed, copiar o prompt para IA e revisar o checklist | [Armadilhas fail-closed, prompt para IA e checklist](#armadilhas-fail-closed-prompt-para-ia-e-checklist) |

---

## Protocolo em 2 fases e os 3 modos

O motor declarativo de operações em lote compõe o protocolo canônico com `AbstractBulkGovernedResourceController`, `JpaResourceBulkEngine` e `AbstractBaseResourceService.bulkDomainAdapter`. O host declara recursos, DTOs, políticas e infraestrutura — sem precisar repetir o parser HTTP nem as nove rotas de ciclo de vida.

Esta composição atende `SYNC`/`PER_ITEM`, nos três modos de negócio (`BulkMode`), apoiada em padrões abertos (**[OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3)**, **[JSON Schema](https://json-schema.org/)**, **[RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)** `ETag` forte por item em `expectedVersion`/`observedVersion` — alinhado ao `If-Match`/`412` do `PUT` unitário e mapeado para `TARGET_VERSION_CONFLICT` / `BULK_VERSION_CONFLICT` no envelope do lote —, **[IETF Draft `Idempotency-Key`](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/)**, **HATEOAS** e isolamento SQL `REPEATABLE_READ` na captura de avaliação e leituras consistentes) e, nos modos de atualização de campos (`UNIFORM_UPDATE` e `PER_ITEM_UPDATE`), na admissão contextual de mutações (`ResourceMutationContext` / `validateUpdate` — veja [Admissão Contextual de Mutações de Recurso](RESOURCE-MUTATION-ADMISSION.md)), mantendo o kernel durável como autoridade única de propostas, quotas, `READY`, *fencing*, recibos, replay e cancelamento:

```mermaid
sequenceDiagram
    participant Client as "Cliente / @praxisui/*"
    participant Ctrl as "AbstractBulkGovernedResourceController"
    participant Engine as "JpaResourceBulkEngine"
    participant Store as "Kernel Durável (Propostas e Execuções)"

    Client->>Ctrl: 1. POST /bulk/.../evaluation (seleção + mudanças ou parâmetros)
    Ctrl->>Engine: Avaliação isolada (sem gravar entidades)
    Engine->>Store: Retém proposta imutável (BulkProposal + preview)
    Ctrl-->>Client: 200 OK — RestApiResponse de BulkProposal (proposalId + _links)

    Client->>Ctrl: 2. POST /bulk/... (proposalId + Idempotency-Key)
    Ctrl->>Engine: Revalida política, ETag e plano retido
    Engine->>Store: Reserva execução, muta item a item e grava recibos
    Ctrl-->>Client: 200 OK — RestApiResponse de BulkExecution (executionId + _links)

    Client->>Ctrl: 3. GET /bulk/executions/{executionId}/results?size=50&after=...
    Ctrl-->>Client: Página por cursor com recibo por item
```

| Modo (`BulkMode`) | Quando usar | Rotas no controller | O que declara no DTO / Controller |
|---|---|---|---|
| **`UNIFORM_UPDATE`** | Aplicar o **mesmo conjunto de alterações (`SET`/`CLEAR`)** a vários registros selecionados por lista explícita (`EXPLICIT`) ou filtro (`QUERY`) | Herdadas: `POST /bulk/update/evaluation` e `POST /bulk/update` | `@BulkEditable` nos campos permitidos do `UpdateDTO` + `@BulkResourceOperations` + `update` com `@BulkResourceOperation(UPDATE_SOURCE)` |
| **`PER_ITEM_UPDATE`** | Aplicar **alterações distintas por registro** (ex.: edição em grade/planilha com valores diferentes por linha) | Herdadas: `POST /bulk/update-items/evaluation` e `POST /bulk/update-items` | `@BulkEditable(modes = BulkMode.PER_ITEM_UPDATE)` (ou ambos os modos, que é o padrão) |
| **`DOMAIN_COMMAND`** | Executar um **comando explícito de negócio em lote** com parâmetros próprios (ex.: aprovação ou reajuste em lote com justificativa) | Explícitas no controller: `POST /actions/<cmd>/evaluation` e `POST /actions/<cmd>` | `@WorkflowAction(scope = COLLECTION)` + `@BulkOperation(mode = DOMAIN_COMMAND, ...)` + `BulkDomainCommandAdapter` |

---

## Payloads JSON reais do protocolo

Antes de escrever o controller, vale enxergar exatamente o que trafega no HTTP nos três modos e na confirmação (repare que `Long` usa string decimal canônica *int64*, `Integer` usa inteiro JSON *int32*, `field` é sempre a chave literal de nível raiz — nunca JSON Pointer `/campo` — e `CLEAR` **deve omitir `value`**):

### 1. Avaliação `UNIFORM_UPDATE` (`POST /bulk/update/evaluation`)

```json
{
  "executionMode": "SYNC",
  "selection": {
    "mode": "EXPLICIT",
    "targets": [
      { "id": "101", "expectedVersion": "\"v1-etag-101\"" },
      { "id": "102", "expectedVersion": "\"v2-etag-102\"" }
    ]
  },
  "changes": [
    { "field": "costCenterCode", "operator": "SET", "value": "CC-2040" },
    { "field": "notes", "operator": "CLEAR" }
  ]
}
```

> **Seleção por filtro (`QUERY`):** substitua `targets` por `"mode": "QUERY"`, `"filter": { ... }` (o `FilterDTO` concreto do recurso) e, opcionalmente, `"excludedIds": ["105"]`. Nunca combine `targets` com `filter`/`excludedIds` (`BulkSelection` rejeita combinações mistas).

### 2. Avaliação `PER_ITEM_UPDATE` (`POST /bulk/update-items/evaluation`)

```json
{
  "executionMode": "SYNC",
  "items": [
    {
      "id": "101",
      "expectedVersion": "\"v1-etag-101\"",
      "changes": [
        { "field": "salary", "operator": "SET", "value": "13500.00" }
      ]
    },
    {
      "id": "102",
      "expectedVersion": "\"v2-etag-102\"",
      "changes": [
        { "field": "salary", "operator": "SET", "value": "14200.00" },
        { "field": "notes", "operator": "CLEAR" }
      ]
    }
  ]
}
```

### 3. Avaliação `DOMAIN_COMMAND` (`POST /actions/bulk-approve/evaluation`)

```json
{
  "executionMode": "SYNC",
  "selection": {
    "mode": "QUERY",
    "filter": { "status": "PENDING_REVIEW" },
    "excludedIds": ["109"]
  },
  "parameters": {
    "justification": "Aprovação consolidada da competência abril/2026."
  }
}
```

### 4. Confirmação de qualquer modo (`POST /bulk/update`, `/bulk/update-items` ou `/actions/bulk-approve`)

Envie o header obrigatório **`Idempotency-Key`** e apenas o `proposalId` retido na avaliação — nenhum parâmetro, alvo ou política nova é aceito na confirmação:

```json
{
  "proposalId": "7f3c9b2e-6d81-4e6f-a9c1-8c2d5e3a4b10"
}
```

---

## Adoção no DTO, Controller e Schemas

> **Atenção aos pacotes das 4 annotations (erro frequente de import):**
> - `@BulkEditable` e `@BulkOperation` ficam em **`org.praxisplatform.uischema.annotation.*`**.
> - `@BulkResourceOperations` e `@BulkResourceOperation` ficam em **`org.praxisplatform.uischema.bulk.*`**.

### 1. Opt-in estrutural no `UpdateDTO` (`@BulkEditable`)

Somente campos explicitamente marcados com `@BulkEditable` no `UpdateDTO` podem ser alterados via `UNIFORM_UPDATE` ou `PER_ITEM_UPDATE`. Regras verificadas estaticamente pelo `SemanticMetadataReviewer`:

- `@BulkEditable(modes = ...)` aceita **apenas `UNIFORM_UPDATE` e/ou `PER_ITEM_UPDATE`** (o padrão são os dois; nunca `DOMAIN_COMMAND`).
- `@BulkEditable(allowClear = true)` **exige `@Schema(nullable = true)` explícito** na propriedade (`SemanticMetadataReviewer` falha se omitido).
- Nunca anote uma identidade imutável, versão ou campo listado em `protectedUpdateFields` com `@BulkEditable` (violação bloqueada por `bulk-protected-field-conflicts-with-bulk-editable`).

```java
package com.example.hr.employee.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.BulkEditable;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainGovernancePreset;
import org.praxisplatform.uischema.bulk.BulkMode;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;

import java.math.BigDecimal;

@Schema(
    name = "UpdateEmployeeDTO",
    description = "Contrato de atualização cadastral e edição em lote governada de colaboradores."
)
public class UpdateEmployeeDTO {

    @NotBlank
    @Size(max = 40)
    @BulkEditable
    @Schema(description = "Código do centro de custo ao qual o colaborador está alocado.", example = "CC-2040")
    @UISchema(label = "Centro de Custo", controlType = FieldControlType.INPUT, required = true, maxLength = 40, group = "Alocação", order = 10, icon = "account_tree")
    private String costCenterCode;

    @NotNull
    @DecimalMin("0.00")
    @BulkEditable(modes = BulkMode.PER_ITEM_UPDATE)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    @DomainGovernance(preset = DomainGovernancePreset.CONFIDENTIAL_FINANCIAL, reason = "Salário mensal base ajustável item a item em revisões salariais.")
    @Schema(description = "Salário mensal base em BRL transportado como string decimal exata.", example = "13500.00")
    @UISchema(label = "Salário Base", preset = UISchemaPreset.MONETARY_AMOUNT, required = true, group = "Remuneração", order = 20, icon = "payments")
    private BigDecimal salary;

    @Size(max = 500)
    @BulkEditable(allowClear = true)
    @Schema(description = "Observações administrativas opcionais que podem ser limpas em lote via CLEAR.", nullable = true, example = "Transferido em abril/2026")
    @UISchema(label = "Observações", controlType = FieldControlType.TEXTAREA, maxLength = 500, group = "Alocação", order = 30, icon = "notes")
    private String notes;

    @Schema(description = "Situação funcional gerenciada exclusivamente por comandos de workflow (protegida contra edição em lote).", example = "ACTIVE")
    @UISchema(label = "Situação", controlType = FieldControlType.INPUT, readOnly = true, group = "Situação", order = 40, icon = "verified")
    private String status;

    public String getCostCenterCode() { return costCenterCode; }
    public void setCostCenterCode(String costCenterCode) { this.costCenterCode = costCenterCode; }
    public BigDecimal getSalary() { return salary; }
    public void setSalary(BigDecimal salary) { this.salary = salary; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
```

### 2. Controller governado (`AbstractBulkGovernedResourceController`)

Herde `AbstractBulkGovernedResourceController<R, ID, F, C, U>` (ou `AbstractBulkGovernedDuplicateDraftResourceController` quando quiser combinar lote com `duplicate-draft` não persistente), declare `@ApiResource(resourceKey = ...)` e `@BulkResourceOperations`, sobrescreva `update` apenas com `@BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)` + `@Operation(operationId = ...)` delegando para `super.update(...)`, e implemente `getBulkEngine()`.

> **Atenção sobre `bulkProposalOperationId` e `bulkExecutionOperationId`:** você **não precisa** sobrescrever esses dois hooks quando `BulkOperationStatusLookup` estiver auto-configurado com a infraestrutura bulk explícita — a classe-base já os implementa por padrão. Só sobrescreva quando precisar de roteamento customizado de propostas/execuções (respeitando namespace/recurso sem expor registros fora do escopo).

```java
package com.example.hr.employee.controller;

import com.example.hr.constants.ApiPaths;
import com.example.hr.employee.dto.BulkApproveParametersDTO;
import com.example.hr.employee.dto.CreateEmployeeDTO;
import com.example.hr.employee.dto.EmployeeResponseDTO;
import com.example.hr.employee.dto.UpdateEmployeeDTO;
import com.example.hr.employee.dto.filter.EmployeeFilterDTO;
import com.example.hr.employee.service.EmployeeService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.praxisplatform.uischema.action.ActionCollectionAtomicity;
import org.praxisplatform.uischema.action.ActionInteractionMode;
import org.praxisplatform.uischema.action.ActionOutcomeMode;
import org.praxisplatform.uischema.action.ActionRequirement;
import org.praxisplatform.uischema.action.ActionResourceVersionTransport;
import org.praxisplatform.uischema.action.ActionRiskLevel;
import org.praxisplatform.uischema.action.ActionScope;
import org.praxisplatform.uischema.annotation.ApiGroup;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.BulkOperation;
import org.praxisplatform.uischema.annotation.FilterCriterion;
import org.praxisplatform.uischema.annotation.LegalTreatmentPurpose;
import org.praxisplatform.uischema.annotation.QuickFilter;
import org.praxisplatform.uischema.annotation.QuickFilterTone;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.annotation.UiSurface;
import org.praxisplatform.uischema.annotation.WorkflowAction;
import org.praxisplatform.uischema.bulk.BulkCommandEvaluationRequest;
import org.praxisplatform.uischema.bulk.BulkConfirmationRequest;
import org.praxisplatform.uischema.bulk.BulkExecution;
import org.praxisplatform.uischema.bulk.BulkMode;
import org.praxisplatform.uischema.bulk.BulkProposal;
import org.praxisplatform.uischema.bulk.BulkResourceOperation;
import org.praxisplatform.uischema.bulk.BulkResourceOperations;
import org.praxisplatform.uischema.bulk.JpaResourceBulkEngine;
import org.praxisplatform.uischema.controller.base.AbstractBulkGovernedResourceController;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceScope;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

@ApiResource(
    value = ApiPaths.HumanResources.EMPLOYEES,
    resourceKey = "human-resources.employees",
    title = "Colaboradores",
    description = "Gestão cadastral e operações em lote governadas de colaboradores.",
    icon = "groups",
    identity = @ResourceIdentity(
        keyField = "id",
        titleField = "name",
        subtitleField = "email",
        metadataFields = {"costCenterCode", "status"},
        displayLabelField = "name"
    ),
    quickFilters = {
        @QuickFilter(id = "active", label = "Ativos", icon = "check_circle", tone = QuickFilterTone.SUCCESS, description = "Colaboradores ativos.", criteria = @FilterCriterion(field = "status", values = "ACTIVE")),
        @QuickFilter(id = "pending", label = "Em revisão", icon = "schedule", tone = QuickFilterTone.WARNING, description = "Cadastros pendentes de aprovação.", criteria = @FilterCriterion(field = "status", values = "PENDING_REVIEW"))
    }
)
@ApiGroup("human-resources")
@BulkResourceOperations(
    updateSourceOperationId = "updateEmployee",
    protectedUpdateFields = {"status"}
)
public class EmployeeController extends AbstractBulkGovernedResourceController<
        EmployeeResponseDTO, Long, EmployeeFilterDTO, CreateEmployeeDTO, UpdateEmployeeDTO> {

    private final EmployeeService service;
    private final JpaResourceBulkEngine<Long, EmployeeFilterDTO> bulkEngine;

    public EmployeeController(
            EmployeeService service,
            JpaResourceBulkEngine<Long, EmployeeFilterDTO> bulkEngine) {
        this.service = service;
        this.bulkEngine = bulkEngine;
    }

    @Override
    protected EmployeeService getService() {
        return service;
    }

    @Override
    protected Long getResponseId(EmployeeResponseDTO dto) {
        return dto.getId();
    }

    @Override
    protected JpaResourceBulkEngine<Long, EmployeeFilterDTO> getBulkEngine() {
        return bulkEngine;
    }

    @Override
    @GetMapping("/{id}")
    @Operation(operationId = "getEmployeeById", summary = "Consultar colaborador por ID")
    @UiSurface(id = "detail", kind = SurfaceKind.VIEW, scope = SurfaceScope.ITEM, title = "Detalhes do Colaborador", description = "Visualização completa do colaborador.", intent = "detail", icon = "badge", order = 10)
    public ResponseEntity<RestApiResponse<EmployeeResponseDTO>> getById(@PathVariable Long id) {
        return super.getById(id);
    }

    @Override
    @PutMapping("/{id}")
    @BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)
    @Operation(
        operationId = "updateEmployee",
        summary = "Atualizar colaborador",
        description = "Fonte estrutural unitária usada tanto para edição individual quanto para compilar o contrato de edição em lote."
    )
    public ResponseEntity<RestApiResponse<EmployeeResponseDTO>> update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateEmployeeDTO dto) {
        return super.update(id, dto);
    }

    @PostMapping("/actions/bulk-approve/evaluation")
    @Operation(
        operationId = "human-resources.employees.bulk-approve.evaluate",
        summary = "Avaliar aprovação em lote de colaboradores",
        description = "Avalia sem persistência os colaboradores elegíveis e retém uma proposta imutável para confirmação."
    )
    public ResponseEntity<RestApiResponse<BulkProposal>> evaluateBulkApprove(
            @RequestBody BulkCommandEvaluationRequest<BulkApproveParametersDTO, ?, EmployeeFilterDTO> request) {
        return evaluateBulkDomainCommand("bulk-approve", request);
    }

    @PostMapping("/actions/bulk-approve")
    @Operation(
        operationId = "human-resources.employees.bulk-approve",
        summary = "Confirmar aprovação em lote de colaboradores",
        description = "Confirma uma proposta retida de aprovação em lote usando apenas proposalId e Idempotency-Key."
    )
    @BulkOperation(
        mode = BulkMode.DOMAIN_COMMAND,
        evaluationOperationId = "human-resources.employees.bulk-approve.evaluate",
        atomicity = ActionCollectionAtomicity.PER_ITEM
    )
    @WorkflowAction(
        id = "bulk-approve",
        title = "Aprovar colaboradores em lote",
        description = "Homologa em lote os cadastros admissionais previamente avaliados na proposta retida.",
        scope = ActionScope.COLLECTION,
        order = 20,
        icon = "done_all",
        tone = QuickFilterTone.SUCCESS,
        allowedStates = {"PENDING_REVIEW"},
        requiredAuthorities = {"HR_ADMISSION_APPROVE"},
        interactionMode = ActionInteractionMode.FORM,
        riskLevel = ActionRiskLevel.HIGH,
        confirmationRequired = true,
        idempotencyKey = ActionRequirement.REQUIRED,
        correlationId = ActionRequirement.OPTIONAL,
        resourceVersion = ActionRequirement.NONE,
        resourceVersionTransport = ActionResourceVersionTransport.NONE,
        outcomeMode = ActionOutcomeMode.PER_ITEM,
        atomicity = ActionCollectionAtomicity.PER_ITEM,
        successMessage = "Aprovação em lote processada.",
        tags = {"employee", "workflow", "bulk"},
        legalPurpose = LegalTreatmentPurpose.HUMAN_RESOURCES_ADMINISTRATION,
        legalBasisRef = "LGPD Art. 7, V"
    )
    public ResponseEntity<RestApiResponse<BulkExecution>> confirmBulkApprove(
            @RequestBody BulkConfirmationRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return confirmBulkDomainCommand("bulk-approve", request, idempotencyKey);
    }
}
```

### 3. As 9 rotas herdadas, `operationId`s e síntese de schemas OpenAPI

| Método | Rota relativa | Resultado público |
|---|---|---|
| `POST` | `/bulk/update/evaluation` | `BulkProposal` |
| `POST` | `/bulk/update` | `BulkExecution` |
| `POST` | `/bulk/update-items/evaluation` | `BulkProposal` |
| `POST` | `/bulk/update-items` | `BulkExecution` |
| `GET` | `/bulk/proposals/{proposalId}` | `BulkProposal` autorizado |
| `GET` | `/bulk/proposals/{proposalId}/results` | Página por cursor (`size` 1–200, `after`) |
| `GET` | `/bulk/executions/{executionId}` | `BulkExecution` autorizado |
| `GET` | `/bulk/executions/{executionId}/results` | Página por cursor (`size` 1–200, `after`) |
| `POST` | `/bulk/executions/{executionId}/cancel` | `BulkExecution` autorizado |

- **Envelopes e HATEOAS:** todas as respostas usam `RestApiResponse`: a projeção fica em `data` e os links em `_links`. Links de leitura (`self`, `results`, `proposal`, `next`/`prev`) resolvem as operações reais pelo `CanonicalOperationResolver`; affordances de confirmação/cancelamento continuam sob o contrato de `capabilities`. Os helpers `evaluateBulkDomainCommand`/`confirmBulkDomainCommand` também devolvem esse envelope canônico.
- **`operationId`s herdados vs customizados:** os quatro IDs de update herdados são `<resourceKey>.bulk.update`, `<resourceKey>.bulk.update.evaluate`, `<resourceKey>.bulk.update-items` e `<resourceKey>.bulk.update-items.evaluate`. Os cinco IDs de leitura/cancelamento têm padrão `<resourceKey>.bulk.proposal`, `.proposal-results`, `.execution`, `.execution-results` e `.cancel` (ou os valores declarados em `@BulkResourceOperations`). Um host com IDs públicos já estabelecidos pode sobrescrever os quatro métodos apenas com `@BulkResourceOperation` da função correspondente, `@Operation(operationId = ...)` e delegação a `super`. Não há reconhecimento por nome Java ou label.
- **Composição com `duplicate-draft`:** para combinar lote e preparo não persistente de cópia, use `AbstractBulkGovernedDuplicateDraftResourceController`. A composição preserva o opt-in de `duplicate-draft`, o DTO explícito e os gates `create`/`view`/`duplicate-draft`; herdar somente a base de lote não publica duplicação.
- **Síntese automática de schemas OpenAPI:** `CustomOpenApiResolver.synthesizeBulkEvaluationSchemas` materializa os schemas no documento usado por `OpenApiDocumentService`, antes da fotografia governada. Para `EmployeeController`, publica `EmployeeBulkUniformEvaluationRequest`, `EmployeeBulkItemEvaluationRequest` e `EmployeeBulkCommandEvaluationRequest` (removendo o sufixo `Controller` do nome simples da classe). Identidades vêm do codec; filtros e parâmetros referenciam os DTOs concretos; classes manuais de envelope OpenAPI deixam de ser necessárias e a referência canônica continua sendo `/schemas/filtered` da operação real.

---

## Contrato HTTP, codecs de identidade e tipos estritos

- **Auto-configuração segura:** `PraxisBulkWebAutoConfiguration` registra `PraxisBulkProtocolHttpMessageConverter` antes do Jackson, um customizer do documento OpenAPI e `BulkOperationIdentityDiscovery`. Nenhum deles conecta ao banco, migra tabelas, publica `READY` ou inicia workers ao adicionar o JAR. Um bean próprio de `PraxisBulkProtocolHttpMessageConverter` substitui o padrão.
- **Codec de identidade tipado:** o codec vem do `ID` real da hierarquia do controller: `Integer` usa inteiro JSON *int32*; `Long` usa string decimal canônica *int64*; `String` usa string; `UUID` e IDs compostos usam seus codecs existentes. Nunca declare `String` no lugar do `ID` de domínio para contornar o parser. Os parâmetros Java de wire ID da base são opacos (`?`); o binding canônico resolve `String`/`Integer` antes da composição estrutural.
- **Leitura estrita de protocolo e filtros:** o conversor mantém limites, rejeição de chaves duplicadas, operadores e bindings reservados de `BulkProtocolReader`. Filtros `selection.filter` passam pelos `FilterPayloadNormalizer` ordenados antes da conversão ao `FilterDTO` concreto. O `ObjectMapper` global não é modificado e a saída continua usando Jackson ordinário.
- **Precisão decimal (`BigDecimal` com `@JsonFormat(shape = JsonFormat.Shape.STRING)`):** a leitura do `UpdateDTO` mantém tipos estritos na avaliação e na confirmação. Antes de aplicar mudanças, o adaptador reconstrói o DTO pelo hook `toBulkUpdate`. A projeção da resposta persistida preserva as conversões configuradas pelo host e lê o decimal textual mesmo com coerção escalar desativada; uma resposta que publica decimal nativo também pode projetá-lo para um `UpdateDTO` textual. Um `BigDecimal` com `@JsonFormat(shape = JsonFormat.Shape.STRING)` usa sua representação decimal textual também no plano confirmado, preservando precisão e escala:
  - `SET` exige uma string decimal válida dentro do limite de comprimento numérico do mapper (um token JSON numérico nesse campo é rejeitado);
  - omitir a mudança conserva o valor anterior; `CLEAR` autorizado produz `null` e a string `"0"` representa zero;
  - essa declaração não admite strings em números comuns, IDs ou booleans; deserializers customizados do host continuam responsáveis por seus próprios contratos.

---

## Composição explícita do engine

Forneça ao `JpaResourceBulkEngine` a mesma `BulkExecutionInfrastructure` usada pelo `BulkOperationLifecycle` e pelos providers, o `bulkDomainAdapter` do service, o codec, as allowlists compiladas por `BulkEditableFields.compile(...)`, o `ObjectMapper`, a `BulkResourcePolicy`, a `BulkReadCursorConfiguration` e o mapa de `BulkDomainCommandAdapter<ID>` por `operationId` de confirmação.

- **Paridade de allowlist:** a allowlist local compilada precisa coincidir com a compilada do `PUT` publicado e dos `protectedUpdateFields`; divergências fecham a avaliação em modo *fail-closed*. Configure o `BulkOperationDescriptorProvider` de cada operação, seus limites e revisões conforme o protocolo.
- **Autoridade explícita (`BulkResourcePolicy`):** `BulkResourcePolicy` é a autoridade explícita do host para contexto autenticado (`context`), grant atual (`authorize`), proveniência/governança da avaliação (`evaluateGovernance`), admissão atual por unidade (`admit`), autorização de leitura (`readAuthorization`), projeção pública (`proposalProjection`) e catálogo de diagnósticos públicos (`publicDiagnostics`). Nenhum grant é inferido de `READY`, do payload ou do nome da operação. A política de admissão deve reconsultar as autoridades necessárias, respeitar o orçamento remanescente da unidade e rejeitar indisponibilidade da autoridade. O `SecurityFilterChain` do host continua governando as rotas executáveis.
- **Descoberta automática de identidades (`BulkOperationIdentityDiscovery`):** use `BulkOperationIdentityDiscovery.discover(namespace)` depois da inicialização dos mappings MVC para alimentar a instalação explícita. A descoberta usa os bindings validados e `CanonicalOperationResolver`, sem buscar OpenAPI nem exigir publicação prévia. Declarações incompletas ou ambíguas falham no startup; nenhuma lista manual de confirmações precisa acompanhar novos controllers.

---

## Avaliação, confirmação e extensões de domínio

- **Orçamentos de tempo distintos (30s vs 5s):** a avaliação captura o lote sob o teto de **30s** do protocolo de propostas, conservando o menor saldo do chamador e a expiração. Esse orçamento é diferente de `BulkOperationalProfile.unitDeadline`, limitado a **5s** para cada unidade `PER_ITEM` ou para o conjunto inteiro em `ATOMIC`. O adapter usa uma única constante do store para a transação e o deadline monotônico; não renova o prazo por alvo e não faz retry automático da captura. Consulte [Persistência Protegida de Propostas](../spec/BULK-PROPOSAL-STORAGE.md) para clamps, locks e limites de cancelamento.
- **Seleção e escopo em `REPEATABLE_READ`:** a seleção aplica o `FilterDTO` e `resolveResourceFilterAccessScope` nas consultas `QUERY` e `EXPLICIT`, com limite e exclusões. O hook `resolveBulkResourceFilterAccessScope` pode acrescentar um escopo obrigatório da operação, combinado ao escopo ordinário antes de seleção e limite. O callback de captura e o armazenamento da proposta executam em transação operacional `REPEATABLE_READ`.
- **Avaliação destacada (`bulkDomainAdapter`):** resolve o `UpdateDTO` do service, projeta o response para esse contrato e aplica `SET`/`CLEAR` sobre a cópia JSON completa (omissão preserva valores anteriores). Bean Validation, custom fields e `beforeUpdate` rodam em **cópia destacada** da entidade. `applyResourceUpdate(id, entity, dto)` centraliza hidratação/mapeamento de domínio (usado tanto no `PUT` quanto na avaliação; o default chama o mapper). A conversão do plano rejeita coerção escalar sem alterar o `ObjectMapper` global. Hooks de avaliação devem ser livres de escrita — *dirty checking* rejeita alterações incidentais em entidades gerenciadas. Sobrescreva `toBulkUpdate` quando os shapes de response e update diferirem e `snapshotBeforeMutation` quando o domínio exigir cópias de associações mutáveis (o default recusa associações que não consegue copiar com segurança).
- **Admissão contextual e diagnósticos públicos:** para decisões dependentes da operação, use [Admissão de Mutações de Recurso](RESOURCE-MUTATION-ADMISSION.md): avaliação e confirmação encaminham o modo real, a etapa e o instante do servidor, e a evidência retornada por `validateUpdate` integra a fotografia protegida comparada antes da escrita. Violações de regras preservam códigos, mensagens e campos de correção na evidência protegida; somente mensagens explicitamente permitidas por `publicDiagnostics` entram na prévia pública (teto de 64 diagnósticos, sem vazar textos técnicos ou causas de exceções).
- **Confirmação durável (`JdbcBulkDurableExecution`):** reserva a proposta, reconhece replay idempotente e executa cada unidade em sua transação operacional. A política é reavaliada — mudanças em governança, versão, fatos ou plano impedem a escrita. O update do service adquire `PESSIMISTIC_WRITE`, confere o ETag do item e executa mapper, `beforeUpdate`/`afterUpdate`, flush e refresh. Alteração e recibo confirmam ou revertem juntos: revisão inalterada registra `UNCHANGED`; revisão nova registra `CONFIRMED`. A resposta vem do reader público autorizado.
- **Comandos de domínio (`DOMAIN_COMMAND`):** declare endpoints reais com `@WorkflowAction` de coleção, `@BulkOperation(mode = BulkMode.DOMAIN_COMMAND, ...)` e DTO concreto de parâmetros, delegando para `evaluateBulkDomainCommand`/`confirmBulkDomainCommand`. O `BulkDomainCommandAdapter<ID>` deve avaliar sem escrita e, ao confirmar, adquirir locks e validar o `expectedVersion` antes dos efeitos (podendo reutilizar `executeVersionedMutation` do service). Nenhum dispatcher genérico de comandos é inferido de palavras ou caminhos.

---

## Governança de autorização, multi-réplica e preview mascarado

Para hosts corporativos com controle de acesso granular sobre operações em lote:

- **`BulkAuthorizationGuard` SPI:** beans `BulkAuthorizationGuard` registrados no contexto são anexados automaticamente pelo `AbstractBulkGovernedResourceController` via `attachDefaultAuthorizationGuards(...)` e executados em modo *fail-closed* nas quatro etapas: `authorizeProposalAdmission`, `authorizeCohortSelection`, `authorizeConfirmation` e `authorizeItemExecution` (qualquer decisão `DENIED`, `UNAVAILABLE`, `null` ou exceção aborta a fase antes de persistir propostas ou mutar entidades).
- **Guarda de coorte `QUERY` pré-carga:** na seleção por filtro, a autorização e o escopo da coorte são aplicados antes do carregamento em lote de `currentVersion`.
- **Integridade multi-réplica:** a confirmação em duas fases valida `proposalGuardAttributes` entre a avaliação retida e a execução confirmada, além de invocar `authorizeItemExecution` imediatamente antes de cada mutação de item.
- **Preview não persistente mascarado (`dryRun`):** na avaliação, a árvore bruta (`rawTree`) é capturada antes do mascaramento de saída para avaliação interna sem persistência, aplicando governança e mascaramento na projeção de resposta do preview com mapeamento canônico de `attributeId`.

---

## Invariantes operacionais, limites e consumo no Angular

### Limpeza de estado, falhas por alvo e correlação segura

- **Isolamento do contexto JPA:** durante a avaliação, `bulkDomainAdapter.discardEvaluationState` limpa o contexto JPA se uma avaliação deixar alterações não persistidas, impedindo contaminação do próximo item (sem nunca fazer `flush`). A projeção de `UPDATE` aceita custom fields *read-only* idênticos ao persistido, preservando o snapshot de `PUT`/bulk.
- **Rollback local por item na confirmação:** falhas funcionais reconhecidas durante a própria gravação (`412`, conflito de estado `409`, regra/validação `422`, acesso/existência) fazem rollback de todos os efeitos do item. Após o rollback, o kernel registra o resultado local sob os mesmos *fences* de execução e permite o próximo item. Falhas técnicas interrompem a execução e commits incertos exigem reconciliação — nunca se publica recibo de sucesso para um item rejeitado.
- **Classificação canônica de falhas:** avaliação/admissão e mutação compartilham a classificação por alvo (`TARGET_NOT_FOUND` para ausência concorrente, `TARGET_STATE_CONFLICT` para conflito de estado). Decisões técnicas/inconclusivas e indisponibilidade não viram erro de validação. Erros do payload de campos usam `BulkFieldChangeValidationException`; uma `IllegalArgumentException` genérica de callback ou configuração não é presumida como erro de dados.
- **Roteamento autenticado (`BulkOperationStatusLookup`):** o controller possui resolução default dos IDs de propostas e execuções por `BulkOperationStatusLookup` (auto-configurado apenas com infraestrutura bulk explícita), filtrando namespace/recurso e aceitando somente operações reais de `BulkOperationIdentityDiscovery`. O engine passa sua `BulkResourcePolicy` ao lookup; a resolução de bindings MVC e contexto autenticado ocorre antes do JDBC e os grants globais são consultados dentro do snapshot de leitura antes de qualquer consulta por ID. Sem grant, IDs conhecidos e ausentes retornam o mesmo `403`; autoridade ausente/indisponível falha com `503`. Permissão parcial não permite correlacionar operações negadas, e o reader ainda revalida grant e visibilidade do conjunto completo.

### Consumo automático no Angular (`@praxisui/core` e `@praxisui/crud`)

No frontend Angular, os hosts não precisam montar manualmente URLs, cursores nem chaves de idempotência:

- **`@praxisui/core` (`PraxisBulkClientService`):** oferece `evaluateUniformUpdate`, `evaluatePerItemUpdate`, `evaluateCommand`, `confirm` (injetando `Idempotency-Key` automaticamente via `generateBulkIdempotencyKey()` quando não fornecido) e `cancel`, consumindo diretamente as referências de operação publicadas em `capabilities.operations.<bulkOp>.bulk` e `capabilities.actions[].execution.bulk`.
- **`@praxisui/crud` (`PraxisCrudComponent`, `PraxisBulkEditDialogComponent` e `PraxisBulkOperationDialogComponent`):** descobrem os modos habilitados via `/capabilities`, conduzem a prévia em 2 fases e a paginação de resultados por cursor, tratam cancelamento e estados terminais, e recarregam a coleção conforme `execution.refresh`.

---

## Armadilhas fail-closed, prompt para IA e checklist

### Armadilhas reais

| Armadilha / Violação | O que falha | Como corrigir |
|---|---|---|
| **Importar `@BulkEditable` / `@BulkOperation` do pacote `.bulk`** *(ou `@BulkResourceOperations` do `.annotation`)* | Erro de compilação imediato. | Use `org.praxisplatform.uischema.annotation.{BulkEditable, BulkOperation}` e `org.praxisplatform.uischema.bulk.{BulkResourceOperations, BulkResourceOperation}`. |
| **Colocar o mesmo campo em `@BulkEditable` e `protectedUpdateFields`** | `SemanticMetadataReviewer` bloqueia com `bulk-protected-field-conflicts-with-bulk-editable`. | Remova campos de workflow/identidade de `@BulkEditable` e mantenha-os exclusivamente em `protectedUpdateFields`. |
| **Declarar `@BulkEditable(allowClear = true)` sem `@Schema(nullable = true)`** | `SemanticMetadataReviewer` falha estaticamente. | Declare `@Schema(nullable = true, ...)` explicitamente na propriedade que aceita `CLEAR`. |
| **Enviar `"value": null` com `"operator": "CLEAR"`** | `BulkFieldChange` lança `IllegalArgumentException` (*CLEAR must omit value*). | Envie `{ "field": "notes", "operator": "CLEAR" }` omitindo a chave `value`. |
| **Usar JSON Pointer (`/notes`) em `BulkFieldChange.field`** | Rejeitado na allowlist — `field` é chave literal de nível raiz. | Use o nome literal da propriedade no `UpdateDTO` (ex.: `"notes"`). |
| **Usar `@BulkEditable(modes = BulkMode.DOMAIN_COMMAND)`** | `SemanticMetadataReviewer` rejeita: `@BulkEditable` só aceita `UNIFORM_UPDATE` e/ou `PER_ITEM_UPDATE`. | Comandos de domínio usam DTO próprio de parâmetros (`BulkCommandEvaluationRequest<P, WI, F>`). |
| **Declarar `@BulkEditable` em campo `readOnly`, oculto ou `editable = false`** | `BulkEditableFields.compile(...)` rejeita qualquer campo `@BulkEditable` anotado com `@UISchema(readOnly = true \| editable = false \| disabled = true \| hidden = true \| formHidden = true)`, `@Schema(hidden = true \| readOnly = true \| accessMode = READ_ONLY)` ou `@JsonProperty(access = READ_ONLY)`. | Mantenha `@BulkEditable` apenas em campos efetivamente editáveis no `UpdateDTO`. |
| **Usar nomes reservados no DTO de `parameters` de `DOMAIN_COMMAND`** | `BulkProtocolReader` rejeita `parameters` contendo chaves reservadas do protocolo (`proposalId`, `selection`, `targets`, `items`, `executionMode`, `atomicity`, `changes`, `filter`, `excludedIds`, `expectedVersion`, `id`, `mode`). | Use nomes de domínio específicos no DTO de parâmetros (ex.: `justification`, `effectiveDate`, `reasonCode`). |
| **Divergir `atomicity` ou declarar `@WorkflowAction` em update bulk** | `BulkResourceOperationBindings` rejeita `DOMAIN_COMMAND` cujo `@WorkflowAction.atomicity()` difere de `@BulkOperation.atomicity()` (ou usa `NOT_APPLICABLE`), e proíbe `@WorkflowAction` em confirmações `UNIFORM_UPDATE`/`PER_ITEM_UPDATE`. | Alinhe `atomicity` (`ATOMIC` ou `PER_ITEM`) entre `@BulkOperation` e `@WorkflowAction` em `DOMAIN_COMMAND`, e nunca adicione `@WorkflowAction` nos handlers de bulk update. |
| **Declarar `resourceVersion = REQUIRED` no `@WorkflowAction` da confirmação `DOMAIN_COMMAND`** | A confirmação recebe apenas `BulkConfirmationRequest(proposalId)` — as versões por item já foram capturadas na proposta durante a avaliação. | Use `resourceVersion = ActionRequirement.NONE` e `resourceVersionTransport = ActionResourceVersionTransport.NONE` no `@WorkflowAction` de confirmação do `DOMAIN_COMMAND` (com `idempotencyKey = ActionRequirement.REQUIRED`). |
| **Alterar entidades gerenciadas dentro de hooks de avaliação (`beforeUpdate` / `evaluate`)** | *Dirty checking* falha a avaliação e `discardEvaluationState` limpa o contexto JPA. | Mantenha hooks de avaliação estritamente livres de escrita em banco. |

### Prompt recomendado para IA

```text
Habilite o motor declarativo de operações em lote (praxis-metadata-starter) no recurso existente.

Regras obrigatórias:
1. No UpdateDTO, anote apenas os campos editáveis em lote com org.praxisplatform.uischema.annotation.BulkEditable (modes = UNIFORM_UPDATE e/ou PER_ITEM_UPDATE). Todo campo com allowClear = true DEVE declarar @Schema(nullable = true). Para BigDecimal exato, use @JsonFormat(shape = JsonFormat.Shape.STRING).
2. No controller, estenda AbstractBulkGovernedResourceController<R, ID, F, C, U> (ou AbstractBulkGovernedDuplicateDraftResourceController), declare org.praxisplatform.uischema.bulk.BulkResourceOperations(updateSourceOperationId = "...", protectedUpdateFields = {...}) sem jamais sobrepor campos @BulkEditable, e sobrescreva update(...) com @BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE) + @Operation(operationId = "...") delegando para super.update(...).
3. Implemente getBulkEngine() retornando JpaResourceBulkEngine<ID, F> composto com BulkExecutionInfrastructure, bulkDomainAdapter, codec do ID real, BulkEditableFields.compile(...), ObjectMapper, BulkResourcePolicy, BulkReadCursorConfiguration e mapa de BulkDomainCommandAdapter (não sobrescreva bulkProposalOperationId/bulkExecutionOperationId se usar o BulkOperationStatusLookup padrão).
4. Se houver DOMAIN_COMMAND, declare o par POST /actions/<cmd>/evaluation (evaluateBulkDomainCommand) e POST /actions/<cmd> com @BulkOperation(mode = BulkMode.DOMAIN_COMMAND, evaluationOperationId = "...", atomicity = ActionCollectionAtomicity.PER_ITEM) + @WorkflowAction(scope = ActionScope.COLLECTION, idempotencyKey = ActionRequirement.REQUIRED, resourceVersion = ActionRequirement.NONE, resourceVersionTransport = ActionResourceVersionTransport.NONE, outcomeMode = ActionOutcomeMode.PER_ITEM, atomicity = ActionCollectionAtomicity.PER_ITEM) delegando para confirmBulkDomainCommand.
5. Registre BulkAuthorizationGuard quando o host exigir governança fail-closed por etapa/coorte/item e valide tudo com SemanticMetadataReviewer.
```

### Checklist de validação

- [ ] Todos os campos editáveis em lote no `UpdateDTO` usam `@BulkEditable` (apenas `UNIFORM_UPDATE`/`PER_ITEM_UPDATE`), e todos com `allowClear = true` declaram `@Schema(nullable = true)`.
- [ ] `@BulkResourceOperations(updateSourceOperationId = ..., protectedUpdateFields = ...)` não conflita com nenhum campo `@BulkEditable` e corresponde exatamente ao `@Operation(operationId = ...)` do `update` anotado com `@BulkResourceOperation(UPDATE_SOURCE)`.
- [ ] `JpaResourceBulkEngine` foi composto com a mesma `BulkExecutionInfrastructure`, `BulkEditableFields.compile(...)` alinhada ao `PUT`, `BulkResourcePolicy` explícita e `BulkOperationIdentityDiscovery.discover(namespace)` após o registro dos mappings MVC.
- [ ] Eventos de `DOMAIN_COMMAND` usam o par `/evaluation` + confirmação com `Idempotency-Key`, `@BulkOperation(mode = DOMAIN_COMMAND)` e `@WorkflowAction(scope = COLLECTION)`.
- [ ] `SemanticMetadataReviewer.review(UpdateDTO.class)` e `reviewResourceController(...)` retornam 0 erros.
- [ ] `GET /{resource}/capabilities` publica `operations.<bulkOp>.bulk` (e `actions[].execution.bulk` para `DOMAIN_COMMAND`) consumíveis pelo `PraxisBulkClientService` e `@praxisui/crud`.

---

## Referências

### Documentação Interna da Praxis Platform

- [Persistência Protegida de Propostas (`BULK-PROPOSAL-STORAGE.md`)](../spec/BULK-PROPOSAL-STORAGE.md)
- [Admissão Contextual de Mutações de Recurso (`RESOURCE-MUTATION-ADMISSION.md`)](RESOURCE-MUTATION-ADMISSION.md)
- [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Guia 07 — Sobrescrita e Enriquecimento de Endpoints Herdados no Controller](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md)
- [Adoção de Duplicate-Draft](DUPLICATE-DRAFT-ADOPTION.md)
- [Conceito: Operações em Lote Governadas](../concepts/governed-bulk-operations.md) · [Hub de Conceitos Fundamentais](../concepts/index.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos e Schemas:** [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/) · [RFC 8259 — JSON](https://datatracker.ietf.org/doc/html/rfc8259)
- **HTTP, Concorrência, Idempotência e Hipermídia:** [RFC 9110 — HTTP Semantics (`ETag` por item em `expectedVersion`/`observedVersion`; `If-Match`/`412` no `PUT` unitário `UPDATE_SOURCE`; `409` em conflitos)](https://datatracker.ietf.org/doc/html/rfc9110) · [IETF Draft — `Idempotency-Key` HTTP Header](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/) · [Richardson Maturity Model / HATEOAS](https://martinfowler.com/articles/richardsonMaturityModel.html) · [Jakarta Persistence (`PESSIMISTIC_WRITE`)](https://jakarta.ee/specifications/persistence/)

> **Escopo:** este guia descreve os contratos publicados do motor declarativo de operações em lote. Provisionamento de infraestrutura remota, publicação de pacotes Maven, execução assíncrona via worker dedicado e composição transacional avançada seguem os documentos específicos do SDK.
