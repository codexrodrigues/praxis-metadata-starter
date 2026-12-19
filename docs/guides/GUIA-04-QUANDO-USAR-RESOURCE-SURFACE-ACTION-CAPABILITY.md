# Guia 04 — Quando usar Resource, Surface, Action e Capability

> **Relação com os demais guias:** este guia é a **matriz de decisão arquitetural** para evitar o erro mais comum na adoção do `praxis-metadata-starter`: misturar os papéis de `resource`, `@ResourceIntent`, `@UiSurface`, `@WorkflowAction` e `capability`. Para ver o código completo de cada camada funcionando em conjunto, avance em seguida para o [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md).

## Como ler este guia

| Se você precisa... | Vá direto para |
|---|---|
| Decidir em 30 segundos qual mecanismo da plataforma escolher | [Matriz rápida de decisão](#matriz-rápida-de-decisão) |
| Saber quando manter a operação no contrato principal do recurso (e como publicar identidade visual) | [Resource (contrato canônico do recurso)](#resource-contrato-canônico-do-recurso) |
| Modelar um `PATCH` parcial sem transformá-lo artificialmente em workflow | [`@ResourceIntent` (escrita parcial orientada a recurso)](#resourceintent-escrita-parcial-orientada-a-recurso) |
| Publicar experiências de leitura, 360°, coleções filhas ou formulários parciais | [`@UiSurface` (descoberta semântica de experiências)](#uisurface-descoberta-semântica-de-experiências) |
| Modelar comandos de negócio com `If-Match`, `Idempotency-Key` e alvo *cross-resource* | [`@WorkflowAction` (comandos explícitos de negócio)](#workflowaction-comandos-explícitos-de-negócio) |
| Entender o que entra em `/capabilities` vs catálogos dedicados | [Capability (`CapabilitySnapshot`)](#capability-capabilitysnapshot) |
| Configurar disponibilidade contextual e materialização de coleções filhas mutáveis | [Disponibilidade contextual e materialização de coleções filhas](#disponibilidade-contextual-e-materialização-de-coleções-filhas) |

---

## Objetivo

Na **Praxis Platform**, recursos, regras, ações, dados e políticas são descritos uma única vez sobre operações HTTP reais e operados por quatro canais sem contratos paralelos: **interfaces tradicionais (`@praxisui/*`)**, **interfaces generativas**, **agentes de IA** e **integrações HTTP**.

Para que essa arquitetura funcione sem duplicação de schemas nem *dispatchers* genéricos, cada camada semântica tem uma responsabilidade bem definida.

---

## Matriz rápida de decisão

Antes de criar um novo endpoint ou adicionar uma anotação ao controller, consulte a tabela abaixo:

| Cenário de negócio | Mecanismo canônico | Onde aprofundar |
|---|---|---|
| Leitura, listagem, filtro, criação, edição completa ou exclusão do recurso | Operação canônica de **`resource`** (`AbstractResourceController` / `AbstractReadOnlyResourceController`) | [Guia 01](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md), [Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md) e [Guia 07](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md) |
| Edição parcial focada do mesmo recurso (`PATCH /{id}/profile`, dados bancários, endereço) | **`resource`** + **`@ResourceIntent`** + **`@UiSurface(kind = PARTIAL_FORM, scope = ITEM)`** | [Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md) |
| Visão executiva 360°, projeção de leitura, gráfico, árvore hierárquica ou coleção filha relacionada | **`@UiSurface`** (`VIEW`, `READ_PROJECTION`, `CHART`, `HIERARCHY_TREE`) | [Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md) e [Quick View 360°](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md) |
| Transição de estado ou comando explícito de negócio (`approve`, `reject`, `deactivate`, `reopen`) | **`@WorkflowAction`** (`POST` ou `PATCH` em `/actions/...` ou `:action`) | [Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md) |
| Saber em uma única chamada o que está suportado e permitido agora para a coleção ou para um item | **`CapabilitySnapshot`** (`GET /{resource}/capabilities` ou `GET /{resource}/{id}/capabilities`) | [Enterprise Availability Adoption](ENTERPRISE-AVAILABILITY-ADOPTION.md) |
| Preencher campos automaticamente durante a digitação no formulário (CEP, fórmulas, prévias) | **`@ReactiveDetermination`** (`POST` não persistente em `/determinations/...`) | [Guia 08](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md) |
| Alteração em massa governada em 2 fases (avaliação → proposta → confirmação idempotente) | **`AbstractBulkGovernedResourceController`** (`@BulkEditable`, `@BulkResourceOperations`, `@BulkOperation`) | [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md) |

---

## Resource (contrato canônico do recurso)

Use o **modelo orientado a recursos (*resource-oriented*)** sempre que a operação fizer parte do contrato principal de leitura ou manutenção do recurso.

Entram nesta camada:

- `GET /{resource}/all` e `GET /{resource}/{id}`
- `POST /{resource}/filter`, `POST /{resource}/filter/cursor` e `POST /{resource}/locate`
- `POST /{resource}`, `PUT /{resource}/{id}`, `DELETE /{resource}/{id}` e `DELETE /{resource}/batch`
- `POST /{resource}/export`, `POST /{resource}/options/filter` e `GET /{resource}/options/by-ids`
- `PATCH /{resource}/{id}/profile` (quando a operação continua sendo manutenção cadastral do mesmo recurso)

### Regras da camada `resource`

- O recurso HTTP é a **fonte única da verdade** de rotas, payloads e validações.
- `/schemas/filtered` é a superfície estrutural canônica desse contrato (`schemaType=request` ou `schemaType=response`).
- Nenhuma camada semântica superior (`@UiSurface`, `@WorkflowAction` ou `capabilities`) redefine payloads nem duplica schemas inline.

### Identidade visual de domínio e de recurso

Use `@ApiGroup` para publicar a identidade visual do **domínio ou *bounded context*** (título, descrição, ícone e tom visual) e `@ApiResource` para publicar a identidade visual do **recurso específico**. Esses valores são tokens canônicos de descoberta — não são classes CSS nem instruções de layout de frontend.

- **Para o grupo (`groupVisual` em `/schemas/catalog`):** prevalece a declaração de `@ApiGroup` (e, na ausência dela, o fallback por nome do grupo).
- **Para o recurso (`resourceVisual` em cada endpoint de `/schemas/catalog`):** prevalece `@ApiResource` → herança/contexto de `@ApiGroup` → inferência governada por `resourceKey` → fallback local do runtime.

Assim, o Cockpit e os runtimes Angular não precisam manter tabelas manuais de cores e ícones para cada microsserviço.

---

## `@ResourceIntent` (escrita parcial orientada a recurso)

Use `@ResourceIntent` quando um `PATCH` continua sendo manutenção cadastral do mesmo recurso, mas com escopo parcial e semântica própria (por exemplo, `PATCH /api/human-resources/employees/{id}/profile` ou `PATCH .../bank-details`).

### Regras de `@ResourceIntent`

- A operação **continua no eixo `resource`**: ter nome próprio ou DTO parcial não transforma uma manutenção cadastral em workflow.
- `@ResourceIntent` atua hoje como **anotação marcadora declarativa** (não existe endpoint `/schemas/intents` separado).
- Para que o `PATCH` parcial apareça em `/schemas/surfaces`, `GET /{resource}/{id}/surfaces` e `GET /{resource}/{id}/capabilities` — e seja aberto automaticamente como formulário parcial no `@praxisui/crud`, no Quick View 360° e no Dossiê — **combine `@ResourceIntent` com `@UiSurface(kind = SurfaceKind.PARTIAL_FORM, scope = SurfaceScope.ITEM, intent = "...")`** (veja exemplo completo e compilável no [Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)).

---

## `@UiSurface` (descoberta semântica de experiências)

Use `@UiSurface` quando a interface, um assistente ou um integrador precisar descobrir semanticamente uma experiência visual sobre uma operação HTTP real.

O starter suporta **seis tipos semânticos (`SurfaceKind`)**:

- `FORM` — formulário completo de criação (`COLLECTION`) ou edição (`ITEM`), resolvendo `schemaType=request`;
- `PARTIAL_FORM` — formulário parcial focado (`PATCH` com `@ResourceIntent`, escopo `ITEM`), resolvendo `schemaType=request`;
- `VIEW` — listagem (`list`, `COLLECTION`) ou detalhe canônico (`detail` em `getById`, `ITEM`), resolvendo `schemaType=response`;
- `READ_PROJECTION` — projeção executiva de leitura / Visão 360° (`GET /{id}/hero-profile`) ou coleção filha relacionada (`GET /{id}/dependents`), resolvendo `schemaType=response`;
- `CHART` — visualização analítica primária ancorada em `@UiAnalytics` (`POST /stats/*`), resolvendo `schemaType=response`;
- `HIERARCHY_TREE` — projeção hierárquica em árvore, resolvendo `schemaType=response`.

### Regras de `@UiSurface`

- **Sem schema paralelo:** uma surface nunca define payload; ela aponta para uma operação HTTP real e para o schema canônico em `/schemas/filtered` (`schemaId` e `schemaUrl`).
- **Exclusividade com `@WorkflowAction`:** nunca declare `@UiSurface` e `@WorkflowAction` no mesmo método do controller (com `conflictMode = FAIL`, o starter falha no bootstrap).
- **Governança legal (`LGPD` / `LAI`):** declare `legalPurpose` (`LegalTreatmentPurpose`) e `legalBasisRef` sempre que a surface projetar ou editar dados pessoais ou sensíveis.
- **Cardinalidade de resposta (`SurfaceResponseCardinality`):** o starter deriva automaticamente `OBJECT`, `COLLECTION`, `PAGE`, `VOID` ou `UNKNOWN` a partir do retorno HTTP do método, permitindo que o runtime saiba se deve renderizar ficha, lista ou tabela sem adivinhar apenas por `kind` e `scope`.
- **Descoberta vs disponibilidade:** em `GET /schemas/surfaces?resource={resourceKey}`, surfaces de escopo `ITEM` são apenas de descoberta (*discovery-only*, sem `resourceId`); a disponibilidade real de um registro específico vem de `GET /{resource}/{id}/surfaces` (ou `GET /{resource}/{id}/capabilities`).
- **Coleções filhas relacionadas (`relatedResource`):** declare o trio obrigatório validado por `RelatedResourceSurface` (`relatedChildResourceKey`, `relatedChildResourcePath` e `relatedChildParentField`). Liste em `relatedChildOperations` somente operações publicadas por HTTP; ao montar `/schemas/surfaces`, o starter filtra `relatedChildOperations` contra as capacidades reais do `relatedChildResourcePath`, removendo automaticamente operações sem endpoint correspondente.

### Exemplos típicos de `@UiSurface`

- `GET /api/human-resources/employees/{id}/hero-profile` → `kind = READ_PROJECTION`, `scope = ITEM`, `responseCardinality = OBJECT` (projeção 360°).
- `GET /api/human-resources/employees/{id}/dependents` → `kind = READ_PROJECTION`, `scope = ITEM`, `responseCardinality = PAGE` (ou `COLLECTION`), com `relatedChildResourceKey = "human-resources.dependents"`, `relatedChildResourcePath = ApiPaths.HumanResources.DEPENDENTS`, `relatedChildParentField = "employeeId"`, `relatedSelectable = true` e `relatedChildOperations = {LIST, CREATE, DELETE}`.
- `POST /api/human-resources/indicators/stats/timeseries` → `kind = CHART`, `scope = COLLECTION`, acompanhado de `@UiAnalytics` para declarar projeção, dimensões, métricas e famílias de gráficos.

### Conectando tabelas e lookups ao Quick View 360°

Para ligar células de tabela, títulos e lookups a uma `@UiSurface` de leitura (`READ_PROJECTION` ou `VIEW`), alinhe quatro declarações:

1. `@ResourceIdentity(keyField, titleField, subtitleField, metadataFields, displayLabelField)` no `ResponseDTO`;
2. de 4 a 8 campos executivos inéditos com `@UISchema(quickViewVisible = true, quickViewOrder = ...)` (sem repetir campos de `@ResourceIdentity`);
3. `@ResourceReference(resourceKey, valueField, surfaceId, previewSurfaceId)` no `titleField` e nos campos textuais de exibição de chaves estrangeiras;
4. `LookupDetailDescriptor.forSurface(resourceKey, surfaceId, previewSurfaceId)` nos option-sources relacionados.

---

## `@WorkflowAction` (comandos explícitos de negócio)

Use `@WorkflowAction` quando a operação representar um **comando explícito de negócio** ou **transição de estado** (`approve`, `reject`, `deactivate`, `resubmit`, `bulk-approve`), e não manutenção cadastral comum.

### Regras de `@WorkflowAction`

- **Shape HTTP canônico obrigatório:** `AnnotationDrivenActionDefinitionRegistry` exige `@PostMapping` ou `@PatchMapping` em rotas `/actions/...`, alias `:action` ou no comando `/{id}/duplicate-draft`.
- **Execução por endpoint real:** `/schemas/actions` publica apenas metadados semânticos e referências canônicas (`requestSchemaUrl` / `responseSchemaUrl`); não cria *dispatcher* genérico nem payload inline.
- **Restrições estáticas e UX:** `allowedStates` e `requiredAuthorities` são avaliados em tempo de execução; quando bloqueada por estado em `AllowedStatesActionAvailabilityRule`, `availability.reason` recebe o texto de `disallowedStateReason` (ou `"resource-state-blocked"` quando omitido), e metadados de UX (`icon`, `tone`, `modifiedFields`, `legalPurpose`, `legalBasisRef`) orientam botões e auditoria.
- **Descoberta vs disponibilidade:** em `GET /schemas/actions?resource={resourceKey}`, ações de escopo `ITEM` são apenas de descoberta (sem `resourceId`); a disponibilidade real vem de `GET /{resource}/{id}/actions` ou `GET /{resource}/{id}/capabilities`.
- **Contrato de execução (`ActionExecutionContract`):** toda ação publica cinco blocos separados do schema de payload:
  - `interaction`: modo (`DIRECT`, `CONFIRM` ou `FORM`), nível de risco (`riskLevel`), exigência de confirmação (`confirmationRequired` — proibido com `DIRECT`) e reversibilidade (`reversible`);
  - `preconditions`: exigências de `Idempotency-Key`, `X-Correlation-ID` e versão persistida (`IF_MATCH` ou `SELECTION_MAP`);
  - `selection`: campos do request que recebem IDs e versões de seleção múltipla (exclusivo de `ActionScope.COLLECTION`);
  - `outcome`: resultado único (`SINGLE`) ou por item (`PER_ITEM`, exclusivo de coleção) e atomicidade (`NOT_APPLICABLE`, `ATOMIC`, `PER_ITEM`);
  - `refresh`: projeções que ficam obsoletas após o sucesso (`item`, `collection`, `actions`, `capabilities`, `resourceKeys`).

### Controle de concorrência otimista (`If-Match`) e replay idempotente

Quando uma ação `ITEM` exige versão persistida (`resourceVersion = ActionRequirement.REQUIRED`, `resourceVersionTransport = ActionResourceVersionTransport.IF_MATCH`):

- O host deve validar o `ETag` antes da reserva idempotente e novamente **dentro da transação** que carrega e altera o agregado (ou delegar para os helpers nativos `executeVersionedItemCommand(...)` / `executeVersionedMutation(...)`). O `@Version` fecha a condição de corrida entre duas escritas simultâneas, materializando a colisão como `STALE_RESOURCE_VERSION` / HTTP `412`.
- **Não engula `ResourceVersionPreconditionException`:** deixe-a propagar ao handler global para que o transporte HTTP preserve os três contratos distintos:
  - `RESOURCE_VERSION_REQUIRED` (`428 Precondition Required`) — header `If-Match` ausente;
  - `INVALID_RESOURCE_VERSION` (`400 Bad Request`) — header fraco (`W/`), curinga (`*`) ou com múltiplos valores;
  - `STALE_RESOURCE_VERSION` (`412 Precondition Failed`) — versão desatualizada.
- **Caminho de replay idempotente:** antes de devolver um replay concluído, chame `ResourceVersionPreconditions.requireStrongEtag(ifMatch)` para exigir um único `If-Match` forte **sem** compará-lo à versão corrente (pois o `ETag` original tornou-se naturalmente obsoleto após o primeiro sucesso).

### Exemplo 1 — Comando de item protegido por versão e idempotência

```java
package com.example.hr.employee.controller;

import io.swagger.v3.oas.annotations.Operation;
import org.praxisplatform.uischema.action.ActionInteractionMode;
import org.praxisplatform.uischema.action.ActionRequirement;
import org.praxisplatform.uischema.action.ActionResourceVersionTransport;
import org.praxisplatform.uischema.action.ActionRiskLevel;
import org.praxisplatform.uischema.action.ActionScope;
import org.praxisplatform.uischema.annotation.LegalTreatmentPurpose;
import org.praxisplatform.uischema.annotation.QuickFilterTone;
import org.praxisplatform.uischema.annotation.WorkflowAction;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;

public interface EmployeeWorkflowActionContract {

    @PostMapping("/{id}/actions/deactivate")
    @Operation(
        operationId = "deactivateEmployee",
        summary = "Inativar vínculo do colaborador",
        description = "Encerra operacionalmente o vínculo ativo mediante justificativa, ETag forte (If-Match) e Idempotency-Key."
    )
    @WorkflowAction(
        id = "deactivate",
        title = "Inativar colaborador",
        description = "Encerra o vínculo ativo do colaborador no cadastro funcional.",
        scope = ActionScope.ITEM,
        icon = "person_off",
        tone = QuickFilterTone.DANGER,
        allowedStates = {"ACTIVE"},
        modifiedFields = {"status", "deactivatedAt"},
        disallowedStateReason = "Somente colaboradores com vínculo ativo podem ser inativados.",
        interactionMode = ActionInteractionMode.FORM,
        riskLevel = ActionRiskLevel.HIGH,
        confirmationRequired = true,
        idempotencyKey = ActionRequirement.REQUIRED,
        correlationId = ActionRequirement.OPTIONAL,
        resourceVersion = ActionRequirement.REQUIRED,
        resourceVersionTransport = ActionResourceVersionTransport.IF_MATCH,
        refreshItem = true,
        legalPurpose = LegalTreatmentPurpose.HUMAN_RESOURCES_ADMINISTRATION,
        legalBasisRef = "LGPD Art. 7, V"
    )
    ResponseEntity<?> deactivate(
            @PathVariable Long id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey);
}
```

> **Metadado não substitui enforcement:** declarar os requisitos em `@WorkflowAction` informa ao runtime o protocolo esperado, mas o endpoint continua responsável por rejeitar header ausente, versão obsoleta, replay conflitante e autoridade/estado inválidos.

### Exemplo 2 — Comando de coleção com precondição `IF_MATCH` *cross-resource*

Quando uma ação de coleção (`ActionScope.COLLECTION`) protege a versão de **outro recurso** (por exemplo, um workspace de mudança governada), declare juntos `resourceVersionTargetResourceKey` e `resourceVersionTargetIdField`:

```java
package com.example.policy.proof.controller;

import io.swagger.v3.oas.annotations.Operation;
import org.praxisplatform.uischema.action.ActionRequirement;
import org.praxisplatform.uischema.action.ActionResourceVersionTransport;
import org.praxisplatform.uischema.action.ActionScope;
import org.praxisplatform.uischema.annotation.WorkflowAction;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;

public interface OperationalProofWorkflowContract {

    @PostMapping("/actions/run-operational-proof")
    @Operation(
        operationId = "runOperationalProof",
        summary = "Executar prova operacional do workspace",
        description = "Dispara a prova operacional exigindo If-Match correspondente à versão atual do workspace informado no corpo."
    )
    @WorkflowAction(
        id = "run-operational-proof",
        title = "Executar prova operacional",
        description = "Valida em execução controlada o conjunto de mudanças associado ao workspace.",
        scope = ActionScope.COLLECTION,
        resourceVersion = ActionRequirement.REQUIRED,
        resourceVersionTransport = ActionResourceVersionTransport.IF_MATCH,
        resourceVersionTargetResourceKey = "policy.change-workspaces",
        resourceVersionTargetIdField = "workspaceId"
    )
    ResponseEntity<?> runOperationalProof(
            @RequestHeader(value = "If-Match", required = false) String ifMatch);
}
```

Os dois atributos são atômicos (`ActionPreconditionPolicy` e `ActionExecutionContract.validateFor(COLLECTION)` rejeitam no bootstrap uma ação de coleção com `IF_MATCH` sem alvo *cross-resource* completo). Para proteger múltiplos registros do **próprio** recurso em lote, use `ActionResourceVersionTransport.SELECTION_MAP` + `selectionIdsField` + `selectionVersionsField` (ou o [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md)).

---

## Capability (`CapabilitySnapshot`)

Use `GET /{resource}/capabilities` (coleção) ou `GET /{resource}/{id}/capabilities` (item) quando o cliente precisar de um **snapshot agregado** do que está suportado e disponível agora.

O snapshot (`CapabilitySnapshot`) unifica:

- `canonicalOperations` — mapa booleano de suporte estrutural (`all`, `byId`, `filter`, `create`, `update`, `delete`, `duplicate-draft`, `export`, `stats*`, etc.);
- `operations` — mapa de `CapabilityOperation` com escopo, método preferencial, `rel`, decisão atual de `availability` e — no snapshot de **coleção** (`GET /{resource}/capabilities`) — os detalhes governados de `export` (`formats`, `scopes`, `maxRows`, `async`) e contratos de `bulk` (`operations.<bulkOp>.bulk`);
- `surfaces` — superfícies aplicáveis ao escopo consultado;
- `actions` — comandos `@WorkflowAction` aplicáveis ao escopo consultado;
- `stats` — inventário estatístico (`StatsCapability`) do recurso.

### Regras de `CapabilitySnapshot`

- Não substitui os catálogos dedicados (`/schemas/filtered`, `/schemas/surfaces`, `/schemas/actions`) nem embute schemas inline.
- Agrega ausência de surfaces ou actions como listas vazias `[]`, enquanto os catálogos dedicados preservam sua semântica própria (`/schemas/surfaces` publica surfaces automáticas; `/schemas/actions`, `GET /{resource}/actions` e `GET /{resource}/{id}/actions` retornam `404` quando não há ação declarada para o recurso/escopo consultado).
- Anunciar exportação em `operations.export` não substitui a segurança: filtros, autorização e *allowlist* de colunas continuam sendo aplicados pelo serviço do recurso (veja [Exportação de Coleções](COLLECTION-EXPORT.md)).

---

## Regra prática de decisão (em 4 perguntas)

1. **A operação lê ou altera o recurso como parte do contrato principal?**
   - Sim → **`resource`** (`AbstractResourceController` / `AbstractReadOnlyResourceController`).
2. **A operação continua sendo manutenção do mesmo recurso, mas parcial ou com experiência visual dedicada?**
   - Sim → **`resource`** + **`@ResourceIntent`** (para `PATCH` parcial) + **`@UiSurface`**.
3. **A operação é um comando explícito de negócio ou transição de estado?**
   - Sim → **`@WorkflowAction`** (em `/actions/...` ou `:action`).
4. **A interface precisa descobrir o que existe ou o que está permitido agora?**
   - Catálogo dedicado → `/schemas/surfaces` ou `/schemas/actions`.
   - Visão agregada pronta para renderizar a tela → `GET /{resource}/capabilities` ou `GET /{resource}/{id}/capabilities`.

### Exemplos rápidos de mapeamento

| Endpoint HTTP | Camada canônica |
|---|---|
| `PATCH /api/human-resources/employees/{id}/profile` | `resource` + `@ResourceIntent` + `@UiSurface(kind = PARTIAL_FORM)` |
| `POST /api/human-resources/employees/{id}/actions/approve` | `@WorkflowAction` (`scope = ITEM`) |
| `GET /api/human-resources/employees/{id}/surfaces` | Descoberta semântica contextual de surfaces do item |
| `GET /api/human-resources/employees/{id}/actions` | Descoberta contextual de comandos de workflow do item |
| `GET /api/human-resources/employees/{id}/capabilities` | `CapabilitySnapshot` agregado contextual do item |
| `POST /api/human-resources/employees/export` | Operação canônica de coleção ([Exportação de Coleções](COLLECTION-EXPORT.md)) |

---

## Disponibilidade contextual e materialização de coleções filhas

O baseline distingue **descoberta** (o que existe estruturalmente no recurso) de **disponibilidade** (o que está permitido agora para o usuário e o estado atuais):

- **`allowedStates` e `requiredAuthorities`** em `@UiSurface` e `@WorkflowAction` declaram restrições estáticas avaliadas pelo starter.
- **`ResourceOperationAvailabilityProvider`:** plugue quando a disponibilidade depender de regras contextuais sobre operações canônicas (`create`, `view`, `byId`, `edit`, `update`, `delete`, `duplicate-draft`, `all`, `filter`, `cursor`, `options`, `optionSources`, `stats*` ou `export`). `canonicalOperations` informa apenas suporte estrutural; a decisão atual fica em `operations.{operationId}.availability` e o enforcement executável continua no host.
- **`ActionAvailabilityRule`:** plugue para regras contextuais sobre comandos `@WorkflowAction`.
- **`SurfaceAvailabilityRule`:** plugue para regras contextuais sobre experiências `@UiSurface`.
- **`ResourceStateSnapshotProvider`:** plugue quando operações, surfaces e actions dependem do mesmo estado do item, compartilhando o snapshot por requisição sem consultas N+1.

A interface obtém a disponibilidade real via `GET /{resource}/capabilities`, `GET /{resource}/{id}/capabilities`, `GET /{resource}/{id}/actions` e `GET /{resource}/{id}/surfaces`. Capacidades de coleção nunca substituem capacidades de item quando a decisão depende de `resourceId` ou do estado do registro.

### Coleção de recurso filho mutável projetada por uma surface pai

Quando uma surface pai retornar uma coleção de um recurso filho mutável, use **`ResourceRepresentationMaterializer.materializeAll(relatedChildResourceKey, dtos)`**:

- mantém `_links.self`, actions e descoberta contextual sob responsabilidade do recurso filho;
- evita que o endpoint pai sintetize links, copie regras de disponibilidade ou injete o controller filho;
- usa o `resourceKey` explícito como única chave de resolução (nomes, rótulos ou caminhos aproximados nunca são fallbacks válidos).

---

## Referências

- [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Enterprise Availability Adoption](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Guia 07 — Sobrescrita e Enriquecimento de Endpoints Herdados no Controller](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md)
- [Guia 08 — Determinações Reativas, Fórmulas e Preenchimento Automático](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md)
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Exportação de Coleções](COLLECTION-EXPORT.md)
- [Quick View 360° e Curadoria Executiva Inteligente](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md)
- [Conceito: Modelo Semântico de Recursos](../concepts/semantic-resource-model.md)
