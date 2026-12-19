# Guia 05 — Do Cadastro Básico ao Contrato Semântico

> **Relação com os demais guias:** o [Guia 01](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) e o [Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md) ensinam a construir um recurso canônico com CRUD completo. O [Guia 04](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) traz a **matriz de decisão** entre `resource`, `surface`, `action` e `capability`. Este **Guia 05** mostra, **na prática e com código compilável**, como evoluir um cadastro básico para o contrato semântico completo — cobrindo escrita parcial (`PATCH` com `@ResourceIntent` + `@UiSurface`), projeções 360° e coleções filhas (`filterRelatedChildResource`), comandos de negócio (`@WorkflowAction` com `If-Match` e `Idempotency-Key`) e o snapshot real de `/capabilities`.

## Como ler este guia

| Se você precisa... | Vá direto para |
|---|---|
| Entender visualmente como as 5 camadas semânticas se conectam | [Visão geral das 5 camadas](#visão-geral-das-5-camadas) |
| Revisar o papel do eixo `resource` como fonte estrutural da verdade | [Camada 1 — `resource` é a fonte estrutural da verdade](#camada-1--resource-é-a-fonte-estrutural-da-verdade) |
| Implementar um `PATCH` de edição parcial com `If-Match` sem transformá-lo em workflow | [Camada 2 — Escrita parcial (`PATCH`) com `@ResourceIntent` e `@UiSurface`](#camada-2--escrita-parcial-patch-com-resourceintent-e-uisurface) |
| Expor projeção 360° (`READ_PROJECTION`), coleção filha (`relatedResource`) e outros `SurfaceKind` | [Camada 3 — `@UiSurface`: experiências, 360° e coleções filhas](#camada-3--uisurface-experiências-360-e-coleções-filhas) |
| Implementar comandos de item e de coleção com `@WorkflowAction`, `If-Match` e `Idempotency-Key` | [Camada 4 — `@WorkflowAction`: comandos explícitos de negócio](#camada-4--workflowaction-comandos-explícitos-de-negócio) |
| Ver o JSON real do `CapabilitySnapshot` e como o Angular consome tudo automaticamente | [Camada 5 — `CapabilitySnapshot` (`/capabilities`) e consumo no Angular](#camada-5--capabilitysnapshot-capabilities-e-consumo-no-angular) |
| Evitar conflitos fail-closed, copiar o prompt para IA e revisar o checklist | [Invariantes fail-closed, prompt para IA e checklist](#invariantes-fail-closed-prompt-para-ia-e-checklist) |

---

## Visão geral das 5 camadas

Na **Praxis Platform**, recursos, regras, ações, dados e políticas são descritos uma única vez sobre operações HTTP reais e operados por quatro canais sem contratos paralelos: **interfaces tradicionais (`@praxisui/*`)**, **interfaces generativas**, **agentes de IA** e **integrações HTTP**.

Em uma abordagem simplificada de cadastro:

```mermaid
flowchart LR
    dto["DTO anotado"] --> basic["Cadastro genérico"]
    basic --> ui["UI renderizada"]
```

No contrato semântico completo do `praxis-metadata-starter`, cinco camadas complementares evoluem o recurso sem duplicar payloads nem criar esquemas inline:

```mermaid
flowchart LR
    resource["Resource HTTP real"] --> filtered["/schemas/filtered"]
    resource --> catalog["/schemas/catalog e /schemas/domain"]
    resource --> surfaces["/schemas/surfaces"]
    resource --> actions["/schemas/actions"]
    surfaces --> capabilities["/{resource}/capabilities"]
    actions --> capabilities
    filtered --> uiTrad["Interfaces Tradicionais (@praxisui/*)"]
    filtered --> uiGen["Interfaces Generativas / Compostas"]
    catalog --> agents["Agentes de IA e Grounding RAG"]
    capabilities --> uiTrad
    capabilities --> uiGen
    capabilities --> agents
    capabilities --> integrations["Integrações HTTP"]
```

| Camada | Papel no contrato | Onde é publicada |
|---|---|---|
| **1. `resource`** | Fonte única de verdade de rotas, DTOs (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`), `x-ui` e governança de campo | `/schemas/filtered`, `/schemas/catalog`, `/schemas/domain` |
| **2. `@ResourceIntent`** | Qualifica semanticamente uma manutenção parcial (`PATCH`) sobre o mesmo recurso sem transformá-la em workflow | Anotação declarativa de método; combinada com `@UiSurface(PARTIAL_FORM)` para discovery em `/schemas/surfaces` e `/capabilities` |
| **3. `@UiSurface`** | Publica discovery semântico de experiências visuais (leitura, 360°, formulário parcial, gráfico, árvore, coleção filha) apontando para operação e schema reais | `/schemas/surfaces`, `GET /{resource}/{id}/surfaces`, `GET /{resource}/{id}/surfaces/{surfaceId}/summary`, `/capabilities` |
| **4. `@WorkflowAction`** | Publica comandos explícitos de negócio (item ou coleção) com `ActionExecutionContract` (interação, pré-condições, seleção, resultado e refresh) | `/schemas/actions`, `GET /{resource}/actions`, `GET /{resource}/{id}/actions`, `/capabilities` |
| **5. `capabilities`** | Agrega em uma chamada o suporte estrutural (`canonicalOperations`), detalhes operacionais (`operations`, incluindo `export` e `bulk`), `surfaces`, `actions` e `stats` com disponibilidade contextual atual | `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities` |

---

## Camada 1 — `resource` é a fonte estrutural da verdade

Todo recurso nasce sobre `AbstractResourceController` (ou `AbstractReadOnlyResourceController` e variantes) com `@ApiResource(value = ..., resourceKey = ...)` e `@ApiGroup(...)`, apoiado na interface uniforme HTTP ([RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)), **[OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3)**, **[JSON Schema](https://json-schema.org/)** e no padrão **[DTO (Martin Fowler, PoEAA)](https://martinfowler.com/eaaCatalog/dataTransferObject.html)**. Essa camada define:

- rotas HTTP reais (`GET /{resource}/all`, `GET /{resource}/{id}`, `POST /{resource}/filter`, `POST /{resource}`, `PUT /{resource}/{id}`, `DELETE /{resource}/{id}`, `/options/*`, `/stats/*`, `/export`);
- DTOs separados por propósito (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`) com `@Schema`, `@UISchema`, `@ResourceIdentity` e `@DomainGovernance` (protegendo a API contra *Mass Assignment* / BOPLA — [OWASP API Security Top 10 API3:2023](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/));
- schemas estruturais resolvidos exclusivamente via `GET /schemas/filtered?path={path}&operation={method}&schemaType={request|response}`;
- identidade estável (`resourceKey`, separação entre identidade lógica e URL da [RFC 3986](https://datatracker.ietf.org/doc/html/rfc3986)) indexada em `/schemas/catalog` e `/schemas/domain`, além dos links **HATEOAS** (Nível 3 do [Richardson Maturity Model](https://martinfowler.com/articles/richardsonMaturityModel.html)) e snapshots de `/capabilities`.

Nenhuma camada posterior (`@ResourceIntent`, `@UiSurface`, `@WorkflowAction` ou `capabilities`) cria um segundo schema de payload: todas apenas **referenciam** operações HTTP reais e seus schemas canônicos.

---

## Camada 2 — Escrita parcial (`PATCH`) com `@ResourceIntent` e `@UiSurface`

Nem todo `PATCH` ([RFC 5789](https://datatracker.ietf.org/doc/html/rfc5789), distinto da substituição completa via `PUT` na [RFC 9110 §9.3.4](https://datatracker.ietf.org/doc/html/rfc9110#section-9.3.4)) representa um comando de workflow. Quando o usuário precisa editar apenas um subconjunto coerente de campos do mesmo recurso (como dados de contato/perfil de um colaborador ou dados bancários, sem reenviar nem expor salário/status), a operação **permanece no eixo `resource`**:

```mermaid
flowchart TD
    patch["PATCH tipado real"] --> q1{"Ainda é manutenção do mesmo recurso?"}
    q1 -- "sim" --> intent["Resource + @ResourceIntent + @UiSurface(PARTIAL_FORM)"]
    q1 -- "não" --> action["@WorkflowAction"]
```

### Papel exato de `@ResourceIntent` vs `@UiSurface(PARTIAL_FORM)`

- **`@ResourceIntent(id, title, description, order)`** marca explicitamente no código que o endpoint `PATCH` é uma manutenção parcial orientada a recurso (e não uma transição de estado de workflow). Hoje ela atua como anotação marcadora declarativa — não existe um endpoint `/schemas/intents` separado.
- **`@UiSurface(kind = SurfaceKind.PARTIAL_FORM, scope = SurfaceScope.ITEM, intent = "...")`** publica essa operação em `/schemas/surfaces`, `GET /{resource}/{id}/surfaces` e `GET /{resource}/{id}/capabilities`, permitindo que `@praxisui/crud`, o Quick View 360° e o Dossiê abram automaticamente o formulário parcial em *drawer* ou modal com `schemaType=request` resolvido pelo starter.
- **Controle de versão otimista (`If-Match`) sem boilerplate:** em recursos versionados (`@Version` + `VersionedCreateUpdateResourceService`), use o helper nativo **`executeVersionedItemPatch(...)`** herdado de `AbstractResourceQueryController` no controller junto com **`executeVersionedMutation(...)`** herdado de `AbstractBaseResourceService` no service. Seguindo os padrões **[RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)** (`ETag`/`If-Match`/`412`), **[RFC 9111 §5.2.2.6](https://datatracker.ietf.org/doc/html/rfc9111#section-5.2.2.6)** (`Cache-Control: no-transform`), **[RFC 6585 §3](https://datatracker.ietf.org/doc/html/rfc6585#section-3)** (`428 Precondition Required`) e **[Optimistic Offline Lock (PoEAA)](https://martinfowler.com/eaaCatalog/optimisticOfflineLock.html)**, ele valida o `If-Match` (concorrência otimista entre tela e servidor), adquire um lock curto `PESSIMISTIC_WRITE` durante os milissegundos da transação SQL de gravação, avalia availability e devolve o novo `ETag` forte automaticamente (veja o fluxo completo no [Guia 02 — Item 8](GUIA-02-AI-BACKEND-CRUD-METADATA.md#8-concorrência-otimista-version-e-versionedcreateupdateresourceservice)).

### Exemplo compilável: DTO parcial + endpoint `PATCH /{id}/profile`

```java
package com.example.hr.employee.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainGovernancePreset;
import org.praxisplatform.uischema.extension.annotation.UISchema;

@Schema(
    name = "UpdateEmployeeProfileDTO",
    description = "Atualização parcial dos dados de contato e perfil corporativo do colaborador."
)
public class UpdateEmployeeProfileDTO {

    @NotBlank
    @Email
    @Size(max = 200)
    @DomainGovernance(preset = DomainGovernancePreset.LGPD_PERSONAL_CONTACT, reason = "E-mail corporativo utilizado para comunicação institucional.")
    @Schema(description = "Endereço de e-mail corporativo atualizado do colaborador.", example = "ana.costa@empresa.com.br")
    @UISchema(label = "E-mail Corporativo", type = FieldDataType.EMAIL, controlType = FieldControlType.EMAIL_INPUT, required = true, maxLength = 200, group = "Contato", order = 10, icon = "email")
    private String email;

    @Size(max = 30)
    @DomainGovernance(preset = DomainGovernancePreset.LGPD_PERSONAL_CONTACT, reason = "Telefone corporativo ou ramal para contato funcional.")
    @Schema(description = "Telefone ou ramal corporativo para contato interno.", example = "+55 11 3000-4200")
    @UISchema(label = "Telefone Corporativo", controlType = FieldControlType.INPUT, maxLength = 30, group = "Contato", order = 20, icon = "call")
    private String workPhone;

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getWorkPhone() { return workPhone; }
    public void setWorkPhone(String workPhone) { this.workPhone = workPhone; }
}
```

```java
    @PatchMapping("/{id}/profile")
    @Operation(
        operationId = "patchEmployeeProfile",
        summary = "Atualizar dados de contato e perfil do colaborador",
        description = "Atualiza apenas e-mail corporativo e telefone funcional do colaborador, preservando contrato, salário e vínculo."
    )
    @ApiResponses({
        @ApiResponse(
            responseCode = "200",
            description = "Perfil corporativo atualizado com sucesso.",
            content = @Content(schema = @Schema(implementation = EmployeeResponseDTO.class))
        ),
        @ApiResponse(responseCode = "400", description = "Dados de contato inválidos."),
        @ApiResponse(responseCode = "412", description = "ETag (If-Match) desatualizado."),
        @ApiResponse(responseCode = "428", description = "Header If-Match obrigatório ausente.")
    })
    @ResourceIntent(
        id = "profile",
        title = "Editar perfil e contato",
        description = "Manutenção parcial dos canais de contato corporativo do colaborador.",
        order = 20
    )
    @UiSurface(
        id = "profile",
        kind = SurfaceKind.PARTIAL_FORM,
        scope = SurfaceScope.ITEM,
        title = "Editar Perfil e Contato",
        description = "Formulário focado para atualizar e-mail corporativo e telefone sem alterar dados salariais ou contratuais.",
        intent = "profile",
        icon = "contact_mail",
        order = 20,
        allowedStates = {"ACTIVE", "ON_LEAVE"},
        tags = {"employee", "profile", "partial-update"},
        legalPurpose = LegalTreatmentPurpose.HUMAN_RESOURCES_ADMINISTRATION,
        legalBasisRef = "LGPD Art. 7, V"
    )
    public ResponseEntity<?> updateProfile(
            @PathVariable Long id,
            @Valid @RequestBody UpdateEmployeeProfileDTO dto,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return executeVersionedItemPatch(
                "profile",
                id,
                ifMatch,
                precondition -> service.updateProfile(id, dto, precondition));
    }
```

> **Atenção ao retorno `ResponseEntity<?>` no OpenAPI vs `*Direct`:** `executeVersionedItemPatch(...)` devolve `ResponseEntity<?>` (envelope `RestApiResponse<ResponseDTO>` + `ETag` forte em `200 OK`, ou erro estruturado via `ResourceCommandHttpResponseAdapter` em rejeições). Como o tipo genérico é wildcard `?`, **sempre declare `@ApiResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = EmployeeResponseDTO.class)))`** para que o Springdoc publique o schema de resposta em vez de `{}`. Se preferir retornar o DTO plano sem envelope e com assinatura já tipada (`ResponseEntity<EmployeeResponseDTO>`), use `executeVersionedItemPatchDirect(...)`.

---

## Camada 3 — `@UiSurface`: experiências, 360° e coleções filhas

**Por que existe esta camada?** Em aplicações sem `@UiSurface`, o backend publica rotas como `GET /{id}/hero-profile` ou `GET /{id}/dependents`, mas cada tela Angular ou agente de IA precisa descobrir no código qual rota serve para ficha 360°, tabela filha (*Master-Detail*), formulário parcial ou gráfico. `@UiSurface` não define payload; ela publica metadados semânticos em `/schemas/surfaces` apontando para uma operação HTTP real e para o `schemaId`/`schemaUrl` resolvido por `/schemas/filtered`:

```mermaid
sequenceDiagram
    participant UX as "UX / Host"
    participant Catalog as "/schemas/surfaces"
    participant Op as "Operação real"
    participant Schema as "/schemas/filtered"

    UX->>Catalog: "Descobrir surfaces do recurso"
    Catalog-->>UX: "Metadados semânticos da surface"
    UX->>Schema: "Resolver schema estrutural canônico"
    UX->>Op: "Executar a operação HTTP associada"
```

### Os 6 valores canônicos de `SurfaceKind` (e `SurfaceScope`)

O starter deriva automaticamente as surfaces baseline (`list`, `detail` — e `create`/`edit` em controllers mutáveis) via `AnnotationDrivenSurfaceDefinitionRegistry` e mescla com qualquer `@UiSurface` explícita declarada nos métodos do controller:

| `SurfaceKind` | `schemaType` resolvido | Uso canônico |
|---|---|---|
| `FORM` | `request` | Formulário completo de criação (`COLLECTION`) ou edição (`ITEM`) |
| `PARTIAL_FORM` | `request` | Formulário parcial focado (`PATCH` com `@ResourceIntent`, escopo `ITEM`) |
| `VIEW` | `response` | Listagem (`list`, `COLLECTION`) ou detalhe padrão (`detail` em `getById`, `ITEM`) |
| `READ_PROJECTION` | `response` | Projeção executiva de leitura / Quick View 360° (`GET /{id}/hero-profile`) ou coleção filha relacionada (`GET /{id}/dependents`) |
| `CHART` | `response` | Experiência primariamente analítica ancorada em `@UiAnalytics` (`POST /stats/*`) |
| `HIERARCHY_TREE` | `response` | Projeção hierárquica em árvore (ex.: organograma ou estrutura de centros de custo) |

### Exemplo compilável: projeção 360° (`READ_PROJECTION`) + coleção filha relacionada (`filterRelatedChildResource`)

Para conectar células de tabela, títulos e lookups ao **Quick View 360°**, alinhe quatro peças que se encaixam sem código manual no frontend:

1. `@ResourceIdentity(keyField, titleField, subtitleField, metadataFields, displayLabelField)` no `ResponseDTO`;
2. de 4 a 8 campos executivos inéditos com `@UISchema(quickViewVisible = true, quickViewOrder = ...)` (sem repetir campos de `@ResourceIdentity`);
3. `@ResourceReference(resourceKey, valueField, surfaceId = "detail", previewSurfaceId = "hero-profile")` no `titleField` (e nas colunas textuais de FKs) + `LookupDetailDescriptor.forSurface(resourceKey, "detail", "hero-profile")` nos option-sources;
4. uma `@UiSurface` de leitura (`READ_PROJECTION` ou `VIEW`) publicada no controller.

Já para **coleções filhas relacionadas** (mestre-detalhe), declare o **trio obrigatório** validado em runtime por `RelatedResourceSurface` (`relatedChildResourceKey`, `relatedChildResourcePath`, `relatedChildParentField`) e delegue a consulta paginada para o helper nativo **`filterRelatedChildResource(...)`** herdado de `AbstractResourceQueryController` (que autoriza o item pai, valida `page`/`size`, aplica a ordenação padrão do serviço filho e devolve `X-Data-Version` + link HATEOAS `collection`):

```java
    @GetMapping("/{id}/hero-profile")
    @Operation(
        operationId = "getEmployeeHeroProfile",
        summary = "Consultar visão executiva 360° do colaborador",
        description = "Retorna a projeção consolidada de identificação, cargo, lotação e indicadores funcionais para inspeção rápida."
    )
    @UiSurface(
        id = "hero-profile",
        kind = SurfaceKind.READ_PROJECTION,
        scope = SurfaceScope.ITEM,
        title = "Visão 360° do Colaborador",
        description = "Resumo executivo com identidade funcional, lotação atual e indicadores-chave do vínculo.",
        intent = "hero-profile",
        icon = "badge",
        order = 15,
        tags = {"employee", "quick-view", "360"},
        legalPurpose = LegalTreatmentPurpose.HUMAN_RESOURCES_ADMINISTRATION,
        legalBasisRef = "LGPD Art. 7, V"
    )
    public ResponseEntity<RestApiResponse<EmployeeHeroProfileDTO>> getHeroProfile(@PathVariable Long id) {
        return ResponseEntity.ok(RestApiResponse.success(service.getHeroProfile(id), null));
    }

    @GetMapping("/{id}/dependents")
    @Operation(
        operationId = "listEmployeeDependents",
        summary = "Listar dependentes vinculados ao colaborador",
        description = "Retorna a página de dependentes do colaborador respeitando o escopo operacional do serviço filho."
    )
    @UiSurface(
        id = "dependents",
        kind = SurfaceKind.READ_PROJECTION,
        scope = SurfaceScope.ITEM,
        title = "Dependentes",
        description = "Coleção relacionada de dependentes cadastrados para o colaborador selecionado.",
        intent = "dependents",
        icon = "family_restroom",
        order = 40,
        relatedChildResourceKey = "human-resources.dependents",
        relatedChildResourcePath = ApiPaths.HumanResources.DEPENDENTS,
        relatedParentIdPathVariable = "id",
        relatedChildParentField = "employeeId",
        relatedSelectable = true,
        relatedSelectionKeyField = "id",
        relatedChildOperations = {
            RelatedResourceChildOperation.LIST,
            RelatedResourceChildOperation.CREATE,
            RelatedResourceChildOperation.DELETE
        },
        tags = {"employee", "dependents", "master-detail"},
        legalPurpose = LegalTreatmentPurpose.SOCIAL_SECURITY_AND_BENEFITS,
        legalBasisRef = "LGPD Art. 7, II"
    )
    public ResponseEntity<RestApiResponse<Page<DependentResponseDTO>>> listDependents(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return filterRelatedChildResource(
                id,
                dependentService,
                ApiPaths.HumanResources.DEPENDENTS,
                DependentFilterDTO::new,
                DependentFilterDTO::setEmployeeId,
                page,
                size);
    }
```

> **Filtragem automática de `relatedChildOperations`:** ao publicar `/schemas/surfaces`, o starter confronta `relatedChildOperations` com as capabilities reais do `relatedChildResourcePath`. Operações declaradas sem endpoint HTTP correspondente (ex.: `DELETE` em um filho *read-only*) são removidas automaticamente para que o frontend não renderize affordances quebradas.

---

## Camada 4 — `@WorkflowAction`: comandos explícitos de negócio

Seguindo o padrão de **Task-Based UI / [CQRS](https://martinfowler.com/bliki/CQRS.html)**, `@WorkflowAction` modela transições de estado, aprovações, homologações e atos coletivos que vão além da persistência cadastral comum (`approve`, `reject`, `resubmit`, `bulk-approve`) — exigindo estado elegível, confirmação explícita, proteção contra clique duplo (**[IETF Draft `Idempotency-Key`](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/)**) e rastreabilidade (`X-Correlation-ID`, alinhado ao [W3C Trace Context](https://www.w3.org/TR/trace-context/)).

```mermaid
flowchart TD
    op["POST ou PATCH em /actions/..."] --> q1{"É manutenção cadastral do recurso?"}
    q1 -- "não" --> action["@WorkflowAction"]
    action --> catalog["/schemas/actions"]
    catalog --> schema["request/response schema canônico + ActionExecutionContract"]
```

Cada `@WorkflowAction` descoberta por `AnnotationDrivenActionDefinitionRegistry` publica em `/schemas/actions`, `GET /{resource}/actions`, `GET /{resource}/{id}/actions` e `/capabilities` tanto os links de schema quanto o **`ActionExecutionContract`** (`interaction`, `preconditions`, `selection`, `outcome`, `refresh`), além de metadados de UX (`icon`, `tone`, `modifiedFields`, `disallowedStateReason`, `legalPurpose`, `legalBasisRef`).

### Exemplo compilável: comando de item (`If-Match` + `Idempotency-Key`) e comando de coleção (`SELECTION_MAP`)

> **Como funcionam `If-Match` e `SELECTION_MAP` na prática?** Em comandos sobre **um único item** (`scope = ActionScope.ITEM`), o cliente envia a versão esperada no header `If-Match` (conforme RFC 9110). Já em comandos sobre **múltiplos itens selecionados** (`scope = ActionScope.COLLECTION`), não há um único header por registro — por isso `ActionResourceVersionTransport.SELECTION_MAP` transporta um mapa `{ id -> ETag }` no corpo JSON para validar simultaneamente a versão otimista de cada registro selecionado.

```java
    @PostMapping("/{id}/actions/approve")
    @Operation(
        operationId = "approveEmployeeAdmission",
        summary = "Aprovar admissão do colaborador",
        description = "Transiciona a admissão de PENDING_REVIEW para ACTIVE, exigindo ETag forte (If-Match) e Idempotency-Key para proteção contra corrida e duplicidade."
    )
    @ApiResponses({
        @ApiResponse(
            responseCode = "200",
            description = "Admissão aprovada e vínculo ativado com sucesso.",
            content = @Content(schema = @Schema(implementation = EmployeeResponseDTO.class))
        ),
        @ApiResponse(responseCode = "409", description = "Estado atual não permite aprovação ou replay conflitante de Idempotency-Key."),
        @ApiResponse(responseCode = "412", description = "ETag (If-Match) desatualizado."),
        @ApiResponse(responseCode = "428", description = "Header If-Match obrigatório ausente.")
    })
    @WorkflowAction(
        id = "approve",
        title = "Aprovar admissão",
        description = "Homologa o cadastro admissional e ativa o vínculo do colaborador.",
        scope = ActionScope.ITEM,
        order = 10,
        icon = "check_circle",
        tone = QuickFilterTone.SUCCESS,
        allowedStates = {"PENDING_REVIEW"},
        modifiedFields = {"status", "approvedAt"},
        disallowedStateReason = "Somente cadastros em revisão pendente podem ser aprovados.",
        requiredAuthorities = {"HR_ADMISSION_APPROVE"},
        interactionMode = ActionInteractionMode.FORM,
        riskLevel = ActionRiskLevel.HIGH,
        confirmationRequired = true,
        reversible = false,
        idempotencyKey = ActionRequirement.REQUIRED,
        correlationId = ActionRequirement.OPTIONAL,
        resourceVersion = ActionRequirement.REQUIRED,
        resourceVersionTransport = ActionResourceVersionTransport.IF_MATCH,
        resourceVersionField = "resourceVersion",
        refreshItem = true,
        refreshCollection = true,
        refreshActions = true,
        refreshCapabilities = true,
        successMessage = "Admissão aprovada e vínculo ativado com sucesso.",
        tags = {"employee", "workflow", "approval"},
        legalPurpose = LegalTreatmentPurpose.HUMAN_RESOURCES_ADMINISTRATION,
        legalBasisRef = "LGPD Art. 7, V"
    )
    public ResponseEntity<?> approve(
            @PathVariable Long id,
            @Valid @RequestBody ApproveEmployeeRequestDTO dto,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return executeVersionedItemCommand(
                "approve",
                id,
                ifMatch,
                idempotencyKey,
                dto,
                precondition -> service.approve(id, dto, precondition));
    }

    @PostMapping("/actions/bulk-approve")
    @Operation(
        operationId = "bulkApproveEmployeeAdmissions",
        summary = "Aprovar admissões selecionadas em lote",
        description = "Processa a aprovação de até 50 colaboradores selecionados, conferindo a versão esperada de cada item e retornando resultado por item."
    )
    @WorkflowAction(
        id = "bulk-approve",
        title = "Aprovar selecionados",
        description = "Homologa em lote os cadastros admissionais selecionados na tabela.",
        scope = ActionScope.COLLECTION,
        order = 20,
        icon = "done_all",
        tone = QuickFilterTone.SUCCESS,
        requiredAuthorities = {"HR_ADMISSION_APPROVE"},
        interactionMode = ActionInteractionMode.CONFIRM,
        riskLevel = ActionRiskLevel.HIGH,
        confirmationRequired = true,
        idempotencyKey = ActionRequirement.REQUIRED,
        resourceVersion = ActionRequirement.REQUIRED,
        resourceVersionTransport = ActionResourceVersionTransport.SELECTION_MAP,
        selectionIdsField = "employeeIds",
        selectionVersionsField = "expectedVersions",
        maxSelection = 50,
        outcomeMode = ActionOutcomeMode.PER_ITEM,
        atomicity = ActionCollectionAtomicity.PER_ITEM,
        refreshCollection = true,
        refreshActions = true,
        refreshCapabilities = true,
        tags = {"employee", "workflow", "bulk"},
        legalPurpose = LegalTreatmentPurpose.HUMAN_RESOURCES_ADMINISTRATION,
        legalBasisRef = "LGPD Art. 7, V"
    )
    public ResponseEntity<RestApiResponse<BulkApproveResultDTO>> bulkApprove(
            @Valid @RequestBody BulkApproveEmployeesRequestDTO dto,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return ResponseEntity.ok(RestApiResponse.success(service.bulkApprove(dto, idempotencyKey), null));
    }
```

> **Requisito importante de `executeVersionedItemCommand(...)` com `Idempotency-Key`:** quando `idempotencyKey` é informado (não nulo/em branco), `AbstractResourceQueryController` delega a gravação e o **replay idempotente** (devolver o resultado já consolidado quando o cliente reenvia a mesma chave após queda de rede, sem reexecutar a transição de estado) para um bean **`ResourceCommandIdempotencyStore`** configurado no host (retornando `503 Service Unavailable` se o bean não existir). Em ações sem idempotência obrigatória, passe `null` ou implemente/registre o store durável do host. Assim como em `executeVersionedItemPatch`, declare `@ApiResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = ...)))` quando o método retornar `ResponseEntity<?>` (ou use `executeVersionedItemCommandDirect(...)` retornando `ResponseEntity<EmployeeResponseDTO>` tipado).

---

## Camada 5 — `CapabilitySnapshot` (`/capabilities`) e consumo no Angular

Materializando **HATEOAS** (Nível 3 do [Richardson Maturity Model](https://martinfowler.com/articles/richardsonMaturityModel.html)), `GET /{resource}/capabilities` (coleção) e `GET /{resource}/{id}/capabilities` (item) agregam em uma única resposta o que está estruturalmente suportado e contextualmente permitido para o estado e principal atuais — evitando que o frontend ou agentes de IA precisem duplicar regras `if (status === ... && hasRole(...))` —, montados por `DefaultCapabilityService`:

```mermaid
sequenceDiagram
    participant Client as "Cliente"
    participant Capability as "DefaultCapabilityService"
    participant Ops as "Operações OpenAPI"
    participant Surfaces as "SurfaceCatalogService"
    participant Actions as "ActionCatalogService"

    Client->>Capability: "GET /{resource}/{id}/capabilities"
    Capability->>Ops: "Resolver operações canônicas e availability"
    Capability->>Surfaces: "Resolver surfaces contextuais"
    Capability->>Actions: "Resolver actions contextuais"
    Capability-->>Client: "CapabilitySnapshot agregado"
```

### Exemplo real do JSON publicado por `GET /{resource}/{id}/capabilities`

Repare em quatro detalhes reais do record `CapabilitySnapshot`:

1. **Não existe campo `export` na raiz:** a chave indicadora fica em `canonicalOperations.export` e os detalhes (`formats`, `scopes`, `maxRows`, `async`) ficam dentro de `operations.export` **no snapshot de coleção (`GET /{resource}/capabilities`)** — no snapshot de item (`GET /{resource}/{id}/capabilities`), `operations.export` expõe apenas o resumo operacional (`id`, `supported`, `scope`, `preferredMethod`, `preferredRel`, `availability`), enquanto `stats` é sempre o campo raiz dedicado ao inventário estatístico (`StatsCapability`).
2. **Em `canonicalOperations`, a chave canônica de edição é `"update"`** (nunca `"edit"`, que aparece em `operations` mapeada para `canonicalOperations.update`).
3. **Na negação por `allowedStates` (`AllowedStatesActionAvailabilityRule`):** a chave de metadata é `"resourceState"` (não `"currentState"`), e `availability.reason` recebe o próprio texto de `disallowedStateReason` quando declarado (ou `"resource-state-blocked"` quando omitido, e `"resource-state-unavailable"` se o estado não puder ser resolvido).
4. **As URLs de schema geradas pelos registries incluem `&idField=id&readOnly=false`** em recursos mutáveis (ou `&readOnly=true` em recursos *read-only*).

```json
{
  "resourceKey": "human-resources.employees",
  "resourcePath": "/api/human-resources/employees",
  "group": "human-resources",
  "resourceId": 42,
  "canonicalOperations": {
    "all": true,
    "byId": true,
    "filter": true,
    "create": true,
    "update": true,
    "delete": true,
    "export": true
  },
  "operations": {
    "edit": {
      "id": "edit",
      "supported": true,
      "scope": "ITEM",
      "preferredMethod": "PUT",
      "preferredRel": "update",
      "availability": {
        "allowed": true,
        "reason": null,
        "metadata": {}
      }
    },
    "export": {
      "id": "export",
      "supported": true,
      "scope": "COLLECTION",
      "preferredMethod": "POST",
      "preferredRel": "export",
      "availability": {
        "allowed": true,
        "reason": null,
        "metadata": {}
      }
    }
  },
  "surfaces": [
    {
      "id": "profile",
      "resourceKey": "human-resources.employees",
      "kind": "PARTIAL_FORM",
      "scope": "ITEM",
      "title": "Editar Perfil e Contato",
      "description": "Formulário focado para atualizar e-mail corporativo e telefone sem alterar dados salariais ou contratuais.",
      "intent": "profile",
      "icon": "contact_mail",
      "operationId": "patchEmployeeProfile",
      "path": "/api/human-resources/employees/{id}/profile",
      "method": "PATCH",
      "schemaId": "...",
      "schemaUrl": "/schemas/filtered?path=%2Fapi%2Fhuman-resources%2Femployees%2F%7Bid%7D%2Fprofile&operation=patch&schemaType=request&idField=id&readOnly=false",
      "responseCardinality": "OBJECT",
      "availability": { "allowed": true, "reason": null, "metadata": {} },
      "order": 20,
      "tags": ["employee", "profile", "partial-update"],
      "relatedResource": null,
      "legalPurpose": "human_resources_administration",
      "legalBasisRef": "LGPD Art. 7, V"
    }
  ],
  "actions": [
    {
      "id": "approve",
      "resourceKey": "human-resources.employees",
      "scope": "ITEM",
      "title": "Aprovar admissão",
      "description": "Homologa o cadastro admissional e ativa o vínculo do colaborador.",
      "operationId": "approveEmployeeAdmission",
      "path": "/api/human-resources/employees/{id}/actions/approve",
      "method": "POST",
      "requestSchemaId": "...",
      "requestSchemaUrl": "/schemas/filtered?path=%2Fapi%2Fhuman-resources%2Femployees%2F%7Bid%7D%2Factions%2Fapprove&operation=post&schemaType=request&idField=id&readOnly=false",
      "responseSchemaId": "...",
      "responseSchemaUrl": "/schemas/filtered?path=%2Fapi%2Fhuman-resources%2Femployees%2F%7Bid%7D%2Factions%2Fapprove&operation=post&schemaType=response&idField=id&readOnly=false",
      "allowedStates": ["PENDING_REVIEW"],
      "availability": {
        "allowed": false,
        "reason": "Somente cadastros em revisão pendente podem ser aprovados.",
        "metadata": { "allowedStates": ["PENDING_REVIEW"], "resourceState": "ACTIVE" }
      },
      "order": 10,
      "successMessage": "Admissão aprovada e vínculo ativado com sucesso.",
      "tags": ["employee", "workflow", "approval"],
      "execution": {
        "interaction": {
          "mode": "FORM",
          "riskLevel": "HIGH",
          "confirmationRequired": true,
          "reversible": false
        },
        "preconditions": {
          "idempotencyKey": "REQUIRED",
          "correlationId": "OPTIONAL",
          "resourceVersion": "REQUIRED",
          "resourceVersionTransport": "IF_MATCH",
          "resourceVersionField": "resourceVersion",
          "resourceVersionTargetResourceKey": null,
          "resourceVersionTargetIdField": null
        },
        "selection": {
          "idsField": null,
          "versionsField": null,
          "maxItems": null
        },
        "outcome": { "mode": "SINGLE", "atomicity": "NOT_APPLICABLE" },
        "refresh": {
          "item": true,
          "collection": true,
          "actions": true,
          "capabilities": true,
          "resourceKeys": []
        }
      },
      "legalPurpose": "human_resources_administration",
      "legalBasisRef": "LGPD Art. 7, V",
      "icon": "check_circle",
      "tone": "success",
      "modifiedFields": ["status", "approvedAt"],
      "disallowedStateReason": "Somente cadastros em revisão pendente podem ser aprovados."
    }
  ],
  "stats": {
    "fields": [],
    "maxDimensions": 2,
    "maxCells": 500,
    "maxTimeSeriesWindowDays": 366,
    "defaultMinBucketCount": 0,
    "maxInMemorySampleRows": 100000,
    "inference": false,
    "anomalies": false,
    "simulation": false,
    "counterfactual": false
  }
}
```

> **No snapshot de coleção (`GET /{resource}/capabilities`):** `operations.export` inclui adicionalmente `"formats": ["CSV", "JSON"]`, `"scopes": ["FILTERED", "SELECTED"]`, `"maxRows": { ... }` e `"async": false`, e operações em lote governadas publicam seu `BulkExecutionContract` em `operations.<operacaoBulk>.bulk`.

### Semântica dos endpoints globais vs contextuais

| Endpoint | O que retorna | Atenção ao comportamento HTTP |
|---|---|---|
| `GET /schemas/surfaces?resource={resourceKey}` *(ou `?group={grupo}`)* | Discovery de surfaces do recurso ou grupo (`ITEM` sem `resourceId` é discovery-only) | Exige **exatamente um** entre `resource` ou `group` (`400 Bad Request` se omitir ou passar ambos). |
| `GET /schemas/actions?resource={resourceKey}` *(ou `?group={grupo}`)* | Discovery de `@WorkflowAction` do recurso ou grupo | Exige exatamente um entre `resource` ou `group` (`400`), e retorna **`404 Not Found`** quando o recurso não declara nenhuma `@WorkflowAction`. |
| `GET /{resource}/{id}/surfaces` e `GET /{resource}/{id}/surfaces/{surfaceId}/summary` | Surfaces avaliadas no contexto real do item `id` (e resumo executivo para Quick View) | Avalia `allowedStates`, `requiredAuthorities` e regras plugáveis via `ResourceStateSnapshotProvider`. |
| `GET /{resource}/actions` e `GET /{resource}/{id}/actions` | Actions de coleção ou de item avaliadas no contexto atual | Retorna **`404`** quando não há nenhuma `@WorkflowAction` no escopo consultado (`COLLECTION` ou `ITEM`, mesmo que existam actions no outro escopo); em caso de restrição de estado/autoridade, devolve o item com `availability.allowed = false`. |
| `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities` | `CapabilitySnapshot` unificado | Nunca retorna `404` por falta de surfaces/actions: agrega ausência como listas vazias `[]`. |

### Como o runtime Angular (`@praxisui/*`) consome automaticamente

- **`@praxisui/crud` (`PraxisCrudComponent` + `PraxisDossierPageComponent`) e `@praxisui/table` (`PraxisTable`):** descobrem `PARTIAL_FORM` (`PATCH`) e `@WorkflowAction` a partir de `/capabilities`, habilitam ou bloqueiam botões de toolbar e ações de linha conforme `availability.allowed`, exibem `disallowedStateReason` quando bloqueado por estado e respeitam `execution.interaction` (`DIRECT` / `CONFIRM` / `FORM`), `If-Match`, `Idempotency-Key` e `execution.refresh`.
- **`@praxisui/core` (`ResourceQuickViewService` + `ResourceSurfaceOpenAdapterService`):** projeta `READ_PROJECTION` no Quick View 360° e abre surfaces `PARTIAL_FORM` em *drawer* com layout focado de entrada (*input-first*) apontando para `schemaUrl` e `path`/`method` publicados.
- **Nenhuma tabela de rotas ou mapeamento de permissão precisa ser duplicado no frontend:** toda a descoberta vem dos metadados publicados pelo backend.

---

## Mapa completo de evolução de um recurso

Considere o recurso `human-resources.employees` em `/api/human-resources/employees` evoluindo do CRUD básico ao contrato semântico completo:

| Operação HTTP | Camada semântica | Papel no produto |
|---|---|---|
| `GET /api/human-resources/employees/{id}` | `resource` + `@UiSurface(id = "detail", kind = VIEW)` | Detalhe canônico do registro (obrigatório para o `SemanticMetadataReviewer`) |
| `PATCH /api/human-resources/employees/{id}/profile` | `resource` + `@ResourceIntent("profile")` + `@UiSurface(kind = PARTIAL_FORM)` | Edição parcial de contato/perfil com `If-Match`, sem virar workflow |
| `GET /api/human-resources/employees/{id}/hero-profile` | `@UiSurface(kind = READ_PROJECTION, scope = ITEM)` | Projeção executiva 360° para Quick View e lookups |
| `GET /api/human-resources/employees/{id}/dependents` | `@UiSurface(kind = READ_PROJECTION, relatedChildResourceKey = ...)` | Coleção filha mestre-detalhe paginada via `filterRelatedChildResource(...)` |
| `POST /api/human-resources/employees/{id}/actions/approve` | `@WorkflowAction(scope = ITEM, resourceVersion = REQUIRED, IF_MATCH, idempotencyKey = REQUIRED)` | Comando explícito de transição de estado protegido contra corrida e duplicidade |
| `POST /api/human-resources/employees/actions/bulk-approve` | `@WorkflowAction(scope = COLLECTION, SELECTION_MAP, PER_ITEM)` | Aprovação coletiva com versão esperada por item e resultado por item |
| `GET /api/human-resources/employees/capabilities` e `/{id}/capabilities` | `CapabilitySnapshot` (`DefaultCapabilityService`) | Snapshot unificado de operações, exportação, surfaces, actions e stats |

---

## Invariantes fail-closed, prompt para IA e checklist

### Regras fail-closed e armadilhas reais

| Armadilha / Violação | O que o starter faz | Como corrigir |
|---|---|---|
| **Declarar `@UiSurface` e `@WorkflowAction` no mesmo método** | `AnnotationDrivenSurfaceDefinitionRegistry` e `AnnotationDrivenActionDefinitionRegistry` detectam o conflito (com `conflictMode = FAIL`, lançam `IllegalStateException` no bootstrap). | Escolha exatamente um catálogo por endpoint: manutenção/leitura usa `@UiSurface`; comando de negócio usa `@WorkflowAction`. |
| **Colocar `@WorkflowAction` em rota fora do shape canônico** | `AnnotationDrivenActionDefinitionRegistry` exige `POST` ou `PATCH` em `/actions/...`, alias `:action` ou `/{id}/duplicate-draft`. | Exponha ações em `@PostMapping("/{id}/actions/{acao}")` ou `@PostMapping("/actions/{acao}")`. |
| **Declarar `resourceVersion = REQUIRED` sem `resourceVersionTransport`** *(ou vice-versa)* | `ActionPreconditionPolicy` lança `IllegalArgumentException` no bootstrap. | Sempre combine `resourceVersion = ActionRequirement.REQUIRED` com `IF_MATCH` (item ou cross-resource) ou `SELECTION_MAP` (coleção). |
| **Usar `SELECTION_MAP`, `selectionIdsField`, `PER_ITEM` ou `atomicity` em ação `ITEM`** | `ActionExecutionContract.validateFor(ActionScope.ITEM)` rejeita no bootstrap. | Restrinja seleção múltipla, `SELECTION_MAP`, `PER_ITEM` e `atomicity` a `ActionScope.COLLECTION`. |
| **Usar `IF_MATCH` em ação `COLLECTION` sem alvo cross-resource** | `ActionExecutionContract.validateFor(ActionScope.COLLECTION)` exige `resourceVersionTargetResourceKey` + `resourceVersionTargetIdField` juntos. | Para múltiplos itens do mesmo recurso, use `SELECTION_MAP` + `selectionVersionsField`; use `IF_MATCH` em coleção apenas para alvo único cross-resource. |
| **Combinar `interactionMode = DIRECT` com `confirmationRequired = true`** | `ActionExecutionContract.validateFor(...)` lança `IllegalArgumentException`. | Use `ActionInteractionMode.CONFIRM` (sem formulário) ou `ActionInteractionMode.FORM` (com formulário). |
| **Declarar `@UiSurface` relacionada sem o trio obrigatório** | `RelatedResourceSurface` lança `IllegalArgumentException` se faltar qualquer um entre `relatedChildResourceKey`, `relatedChildResourcePath` ou `relatedChildParentField`. | Informe os três atributos juntos e delegue o handler para `filterRelatedChildResource(...)`. |
| **Usar `@ResourceIntent` sozinho esperando aparecer no `/schemas/surfaces` ou no Angular** | `@ResourceIntent` é marcador declarativo; sem `@UiSurface(kind = PARTIAL_FORM)`, o endpoint não entra no catálogo de surfaces. | Combine `@ResourceIntent` com `@UiSurface(kind = SurfaceKind.PARTIAL_FORM, scope = SurfaceScope.ITEM, intent = ...)`. |
| **Assumir `export` na raiz do `CapabilitySnapshot`** | O campo raiz não existe no JSON; clientes que leem `snapshot.export` recebem `undefined`. | Leia `snapshot.operations.export` (`formats`, `scopes`, `maxRows`, `async` no snapshot de coleção `GET /{resource}/capabilities`) e `snapshot.canonicalOperations.export`. |
| **Retornar `ResponseEntity<?>` sem `@ApiResponse` tipado em `executeVersionedItem*`** | O Springdoc publica schema de resposta genérico `{}` para `responseSchemaUrl`. | Declare `@ApiResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = ...)))` ou use `executeVersionedItemPatchDirect` / `executeVersionedItemCommandDirect` com retorno `ResponseEntity<ResponseDTO>`. |

### Prompt recomendado para IA

```text
Evolua o recurso Praxis existente do CRUD básico para o contrato semântico completo do praxis-metadata-starter:

1. Para edições parciais do mesmo recurso (ex.: perfil, contato, dados bancários):
   - crie um DTO parcial focado (com @Schema, @UISchema e @DomainGovernance);
   - exponha @PatchMapping("/{id}/<intent>") anotado com @ResourceIntent + @UiSurface(kind = SurfaceKind.PARTIAL_FORM, scope = SurfaceScope.ITEM, intent = "<intent>", legalPurpose = ..., legalBasisRef = ...);
   - em recursos versionados, delegue para executeVersionedItemPatch(...) no controller e executeVersionedMutation(...) no service.

2. Para projeções 360° e coleções filhas relacionadas:
   - exponha projeções executivas em @GetMapping("/{id}/...") com @UiSurface(kind = SurfaceKind.READ_PROJECTION, scope = SurfaceScope.ITEM, ...);
   - para coleções filhas, informe o trio obrigatório relatedChildResourceKey, relatedChildResourcePath e relatedChildParentField e delegue o handler para filterRelatedChildResource(...).

3. Para comandos explícitos de negócio (transições de estado ou operações coletivas):
   - exponha @PostMapping("/{id}/actions/<acao>") ou @PostMapping("/actions/<acao>") com @WorkflowAction (NUNCA combine @UiSurface e @WorkflowAction no mesmo método);
   - preencha interactionMode, riskLevel, confirmationRequired, allowedStates, icon, tone, modifiedFields, disallowedStateReason, legalPurpose/legalBasisRef e, quando versionado, resourceVersion + resourceVersionTransport (IF_MATCH em ITEM; SELECTION_MAP + selectionVersionsField em COLLECTION);
   - use executeVersionedItemCommand(...) em comandos de item versionados (lembrando que Idempotency-Key exige um bean ResourceCommandIdempotencyStore).

4. Valide com SemanticMetadataReviewer, verifique /schemas/surfaces?resource=..., /schemas/actions?resource=... e GET /{resource}/{id}/capabilities.
```

### Checklist de validação

- [ ] Nenhum método do controller combina `@UiSurface` e `@WorkflowAction`.
- [ ] Todo `PATCH` parcial orientado a recurso combina `@ResourceIntent` com `@UiSurface(kind = SurfaceKind.PARTIAL_FORM, scope = SurfaceScope.ITEM)` e DTO parcial próprio.
- [ ] Toda `@UiSurface` de coleção relacionada declara `relatedChildResourceKey`, `relatedChildResourcePath` e `relatedChildParentField`, e delega para `filterRelatedChildResource(...)`.
- [ ] Toda `@WorkflowAction` usa rota canônica (`/actions/...` ou `:action`), respeita `ActionPreconditionPolicy` e `ActionExecutionContract.validateFor(...)`, e não usa `DIRECT` com `confirmationRequired = true`.
- [ ] Comandos versionados de item aplicam `If-Match` dentro da transação (`executeVersionedItemPatch` / `executeVersionedItemCommand` + `executeVersionedMutation`), e qualquer ação com `Idempotency-Key` possui `ResourceCommandIdempotencyStore` registrado.
- [ ] `GET /schemas/surfaces?resource={resourceKey}`, `GET /schemas/actions?resource={resourceKey}` e `GET /{resource}/{id}/capabilities` publicam apenas referências canônicas (`schemaUrl` em `/schemas/filtered`, sem schema inline).
- [ ] `SemanticMetadataReviewer.reviewResourceController(...)` retorna 0 erros.

---

## Onde isso aparece no starter e referências

### Documentação Interna da Praxis Platform

- **Decisão semântica (`resource` vs `surface` vs `action` vs `capability`):** [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- **Recurso CRUD completo e concorrência otimista (`@Version` / `ETag`):** [Guia 02 — IA Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- **Sobrescrita segura de endpoints herdados:** [Guia 07 — Sobrescrita e Enriquecimento de Endpoints Herdados no Controller](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md)
- **Determinações reativas e fórmulas em formulários (`CREATE`/`EDIT`/`PATCH`):** [Guia 08 — Determinações Reativas, Fórmulas e Preenchimento Automático](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md)
- **Disponibilidade contextual corporativa:** [Enterprise Availability Adoption](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- **Quick View 360° e Curadoria Executiva:** [Quick View 360° e Curadoria Executiva Inteligente](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md)
- **Operações em lote governadas:** [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- **Exportação de coleções:** [Exportação de Coleções](COLLECTION-EXPORT.md)
- **Conceitos e arquitetura:** [Modelo Semântico de Recursos](../concepts/semantic-resource-model.md), [Self-describing APIs](../concepts/self-describing-apis.md), [Hub de Conceitos Fundamentais](../concepts/index.md) e [Visão Arquitetural](../architecture-overview.md)
- **Classes canônicas no starter:** `AnnotationDrivenSurfaceDefinitionRegistry`, `AnnotationDrivenActionDefinitionRegistry`, `DefaultCapabilityService`, `CapabilitySnapshot`, `AbstractResourceQueryController` (`executeVersionedItemPatch`, `executeVersionedItemCommand`, `filterRelatedChildResource`) e `AbstractBaseResourceService` (`executeVersionedMutation`)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos e Schemas:** [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/) · [RFC 3986 — URI](https://datatracker.ietf.org/doc/html/rfc3986)
- **HTTP, PATCH, Concorrência e Idempotência:** [RFC 9110 — HTTP Semantics (`ETag`, `If-Match`, `PUT`, `412`)](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 9111 — HTTP Caching (`Cache-Control: no-transform`)](https://datatracker.ietf.org/doc/html/rfc9111#section-5.2.2.6) · [RFC 6585 — `428 Precondition Required`](https://datatracker.ietf.org/doc/html/rfc6585#section-3) · [RFC 5789 — HTTP `PATCH`](https://datatracker.ietf.org/doc/html/rfc5789) · [IETF Draft — `Idempotency-Key` HTTP Header](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/) · [W3C Trace Context](https://www.w3.org/TR/trace-context/)
- **Arquitetura e Segurança:** [Richardson Maturity Model / HATEOAS](https://martinfowler.com/articles/richardsonMaturityModel.html) · [DTO — PoEAA](https://martinfowler.com/eaaCatalog/dataTransferObject.html) · [Optimistic Offline Lock — PoEAA](https://martinfowler.com/eaaCatalog/optimisticOfflineLock.html) · [CQRS](https://martinfowler.com/bliki/CQRS.html) · [OWASP API Security Top 10 — API3:2023](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/)
