# Adoção Corporativa de Disponibilidade (*Enterprise Availability*)

Este guia ensina a conectar **regras corporativas de disponibilidade contextual** às SPIs neutras do `praxis-metadata-starter` — `toResourceStateSnapshot(E entity)`, `ResourceOperationAvailabilityProvider`, `ActionAvailabilityRule`, `SurfaceAvailabilityRule`, `ResourceStateSnapshotProvider`, `ResourceDecisionPointCatalogService` e `PraxisMetadataRequestMatchers` — para que UI, Cockpit e agentes de IA saibam **o que pode ser executado agora** e **por que algo está bloqueado**, sem espalhar lógica condicional pelo frontend nem vazar políticas internas.

O foco aqui é **como modelar, compor e proteger disponibilidade contextual de operações, surfaces e actions no backend**. Para assuntos complementares, use os guias irmãos:

- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) — conceitos e fronteiras entre recurso, surface, action e capability;
- [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md) — adoção ponta a ponta de um recurso semântico completo;
- [Exportação de Coleções (*Collection Export*)](COLLECTION-EXPORT.md) — disponibilidade e contrato de `operations.export`;
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md) e [Duplicação Assistida (`duplicate-draft`)](DUPLICATE-DRAFT-ADOPTION.md) — operações governadas de lote e rascunho.

### Como ler este guia

| Se você quer... | Vá direto para |
|---|---|
| Entender por que duplicar `if (status === ...)` no frontend quebra a plataforma | [1. O problema: disponibilidade duplicada na tela, N+1 e bloqueios opacos](#1-o-problema-disponibilidade-duplicada-na-tela-n1-e-bloqueios-opacos) |
| Guardar os princípios antes de escrever código | [2. As quatro regras essenciais](#2-as-quatro-regras-essenciais) |
| Ver o contraste entre condicionais na UI e disponibilidade governada no servidor | [3. Antes e depois: botão travado no frontend vs. `ResourceStateSnapshot`](#3-antes-e-depois-botão-travado-no-frontend-vs-resourcestatesnapshot) |
| Implementar snapshot no Service, operações canônicas, regras transversais, cache N+1 e `SecurityFilterChain` | [4. Guia prático: das regras no Service ao `SecurityFilterChain`](#4-guia-prático-das-regras-no-service-ao-securityfilterchain) |
| Entender coleção vs. item, leitura por Cockpit/IA e os 15 `DecisionPointKind` | [5. Coleção vs. item, Cockpit/IA e pontos de decisão](#5-coleção-vs-item-cockpitia-e-pontos-de-decisão) |
| Consultar rapidamente qual SPI usar em cada tipo de regra | [6. Referência rápida: qual mecanismo usar](#6-referência-rápida-qual-mecanismo-usar) |
| Revisar um PR e conferir o checklist de aceite para hosts | [7. Lista de verificação para revisão](#7-lista-de-verificação-para-revisão) |

Os termos em inglês usados neste guia estão explicados no [Glossário](#8-glossário).

---

## 1. O problema: disponibilidade duplicada na tela, N+1 e bloqueios opacos

Imagine uma analista de RH abrindo a ficha de um colaborador cuja folha de pagamento está em processamento (`payrollLocked = true`) ou que está afastado (`LEAVE`). Nesse momento, o sistema precisa impedir a desativação (`deactivate`), a edição cadastral (`profile`) e a exclusão (`delete`) — explicando claramente o motivo e a base legal antes mesmo de a analista clicar.

Sem um trilho canônico de disponibilidade no servidor, quatro problemas aparecem rapidamente:

1. **Regras duplicadas no frontend:** cada tela escreve `if (item.status !== 'LEAVE' && !item.payrollLocked)` nos botões. Assim que a regra de negócio muda no backend, uma tela esquece de atualizar, e o Cockpit ou um agente de IA continua tentando acionar uma operação bloqueada.
2. **Bloqueios opacos ou vazando detalhes internos:** quando a ação falha, ou o cliente recebe um `403` sem explicação, ou o servidor acaba expondo nomes internos de pacotes legados, triggers, SQL ou IDs privados de política.
3. **Consultas N+1 ao montar `/capabilities`:** se cada regra (`delete`, `deactivate`, `profile`, `edit`) consultar o repositório separadamente para checar o estado do colaborador, uma única abertura de ficha dispara dezenas de queries ao banco.
4. **Configuração frágil no `SecurityFilterChain`:** no Spring Security 6.5, curingas intermediários como `/**/filter` são rejeitados pelo `PathPatternParser`; por outro lado, relaxar CSRF de forma ampla acaba expondo `POST /{resource}`, `/actions/*`, `/bulk/*` ou jobs assíncronos de simulação.

### O que muda com o trilho de disponibilidade do `praxis-metadata-starter`

O starter concentra a decisão contextual no servidor — materializando **HATEOAS** (Nível 3 do [Richardson Maturity Model](https://martinfowler.com/articles/richardsonMaturityModel.html)) sobre **[OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3)** e **[RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)** — e a projeta de maneira uniforme em **`/capabilities`**, **`/actions`**, **`/surfaces`** e **`_links`** (quando `praxis.hateoas.enabled=true`, padrão; `rel`+`href` complementados por OpenAPI e `/capabilities`), sempre apoiada pelo *enforcement* real contra *BOLA* ([OWASP API1:2023](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/)) e *BFLA* ([OWASP API5:2023](https://owasp.org/API-Security/editions/2023/en/0xa5-broken-function-level-authorization/)):

- **Sem boilerplate no caso comum:** basta anotar `@ResourceState` ou sobrescrever `toResourceStateSnapshot(E entity)` no Service do recurso.
- **Zero N+1:** `ResourceStateSnapshotScope` garante uma única carga `readOnly = true` da entidade por requisição de avaliação contextual.
- **Explicabilidade segura:** `AvailabilityDecision.metadata` carrega `publicReason`, `policy`, `legalBasis` e `blockedByRule` sem expor mecanismos privados.
- **Segurança HTTP compatível com Spring Security 6.5:** `PraxisMetadataRequestMatchers` separa exatamente `POST` somente leitura de rotas mutantes e jobs assíncronos, preservando proteção **CSRF** ([OWASP CSRF](https://owasp.org/www-community/attacks/csrf)) nas mutações.

### De onde a decisão sai e para onde vai

```mermaid
flowchart TB
    IN["Entidade + Contexto autenticado\n(principal, tenant, ambiente, authorities)\n+ IAM + Regras externas"] --> SCOPE["ResourceStateSnapshotScope\n(1 leitura readOnly por requisição — evita N+1)"]
    SCOPE --> EVAL["Avaliação Contextual no Servidor\n• toResourceStateSnapshot →\n  DefaultResourceAvailabilityService\n• ResourceOperationAvailabilityProvider\n  (create, filter, delete, stats*, export)\n• ActionAvailabilityRule / SurfaceAvailabilityRule\n  (@WorkflowAction / @UiSurface)"]
    EVAL --> PUB["Contratos Publicados\n/capabilities · /{id}/capabilities\n/{id}/actions · /{id}/surfaces\n_links (quando HATEOAS ativo)"]
    PUB --> CONS["@praxisui/crud, Cockpit e Assistentes de IA\n(sempre apoiados por enforcement executável\nno SecurityFilterChain e na camada de serviço)"]
```

Por isso a regra central deste guia é:

> **Disponibilidade é publicada pelo servidor em um único contrato seguro — nunca duplicada em condicionais de tela nem vazada com detalhes privados.**

---

## 2. As quatro regras essenciais

Antes de implementar qualquer provider ou regra, guarde estes quatro princípios:

### Regra 1: comece por `toResourceStateSnapshot(E entity)` no Service — só suba para SPI dedicada quando a regra for transversal ou externa

Se a decisão depende do estado ou dos atributos da própria entidade (como `status` ou `payrollLocked`), sobrescreva `toResourceStateSnapshot(E entity)` no Service do recurso. Reserve `ActionAvailabilityRule`, `SurfaceAvailabilityRule`, `ResourceOperationAvailabilityProvider` e `ResourceStateSnapshotProvider` customizados para regras transversais a vários recursos ou que consultam sistemas externos (IAM corporativo, calendário operacional ou motor externo).

### Regra 2: nunca confunda descoberta estrutural com autorização executável

`canonicalOperations = true` apenas informa que a operação **existe** no contrato; `/schemas/actions` e `/schemas/surfaces` servem para **descoberta global**. A decisão contextual vigente está sempre em `operations.{id}.availability`, `GET /{resource}/{id}/capabilities`, `/{id}/actions` e `/{id}/surfaces` — e nenhuma superfície de descoberta substitui o *enforcement* HTTP real no `SecurityFilterChain` e na camada de serviço.

### Regra 3: publique apenas metadados públicos seguros em `AvailabilityDecision.metadata`

Use `policy`, `publicReason`, `blockedOperation`, `legalBasis`, `legalPurpose` e `blockedByRule` para explicar o bloqueio com clareza. Jamais vaze SQL, nomes de packages/procedures, stack traces, `ROWID`, locators internos ou nomes de motores/guards privados.

### Regra 4: isole `POST` somente leitura de rotas mutantes e jobs assíncronos no `SecurityFilterChain`

Use `PraxisMetadataRequestMatchers.readOnlyPostPatterns(...)` para `POST` de consulta (`/filter`, `/export`, `/stats/group-by`, `/options/filter`, etc.) e `intelligenceJobPostPatterns(...)` para `POST` *stateful* de submissão de jobs (`/stats/simulation/jobs`, `/stats/counterfactual/jobs`), preservando CSRF e autorização explícita nas rotas de escrita.

---

## 3. Antes e depois: botão travado no frontend vs. `ResourceStateSnapshot`

Compare a lógica condicional espalhada na tela com a disponibilidade governada publicada pelo servidor.

### Antes (anti-padrão — regra duplicada na tela, opaca para IA e sem base legal)

```ts
// Anti-padrão ilustrativo no frontend — diverge do backend e cega o Cockpit/IA
const canDeactivate = employee.status === 'ACTIVE' && !employee.payrollLocked;
const canEditProfile = employee.status !== 'TERMINATED' && !employee.payrollLocked;
```

### Depois (decisão única no servidor, consumida por UI, Cockpit e IA)

No backend, o Service publica o `ResourceStateSnapshot` (Exemplo 1 na seção 4.1), e o `DefaultActionAvailabilityEvaluator` (via `ContextualActionAvailabilityRule` + `DefaultResourceAvailabilityService`) expõe em `GET /api/hr/employees/10/capabilities` (e `GET /api/hr/employees/10/actions`) o `AvailabilityDecision` estruturado abaixo para a UI desabilitar o botão com *tooltip* explicativo e base legal — sem uma linha de regra de negócio duplicada no Angular:

```json
{
  "allowed": false,
  "reason": "Colaborador com folha de pagamento em processamento.",
  "metadata": {
    "contextual": true,
    "tenantPresent": true,
    "principalPresent": true,
    "authorityCount": 1,
    "scope": "ITEM",
    "legalPurpose": "human_resources_administration",
    "legalBasis": "CLT Art. 477",
    "allowed": false,
    "reason": "Colaborador com folha de pagamento em processamento.",
    "blockedByRule": "payroll-lock",
    "resourceState": "ACTIVE"
  }
}
```

Repare como `legalBasis` assumiu `"CLT Art. 477"` (da chave específica `action.deactivate.legalBasis`, sobrepondo o fallback `resource.legalBasis = "LGPD Art. 7, V"`), enquanto `legalPurpose` herdou `"human_resources_administration"` do fallback de recurso e `resourceState` foi anexado automaticamente.

| Aspecto | Antes (condicional no frontend) | Depois (`ResourceStateSnapshot` + `/capabilities`) |
|---|---|---|
| **Fonte da regra** | Duplicada entre telas Angular e controllers Java | Única no servidor (`toResourceStateSnapshot` / SPI) |
| **Explicação ao usuário e IA** | Botão some ou falha com `403` genérico | `reason`, `publicReason`, `legalBasis` e `blockedByRule` consistentes |
| **Consistência com `_links`** | Links HATEOAS continuam apontando para ação bloqueada | `/capabilities`, `/actions`, `/surfaces` e `_links` concordam entre si |
| **Custo no banco** | Cada tela/endpoint faz consultas extras | `ResourceStateSnapshotScope` carrega a entidade 1 única vez por requisição |

---

## 4. Guia prático: das regras no Service ao `SecurityFilterChain`

### 4.1 Atalho declarativo sem boilerplate: `toResourceStateSnapshot(E entity)`

Antes de criar classes `@Configuration` ou beans dedicados de `ActionAvailabilityRule` / `SurfaceAvailabilityRule` por recurso, use o caminho nativo em `AbstractBaseQueryResourceService` (herdado por `AbstractBaseResourceService` e `AbstractReadOnlyResourceService`):

1. **Estado mínimo automático:** se a entidade anotar um campo com `@ResourceState`, o starter já extrai o estado automaticamente via `ResourceStateSnapshot.of(autoState)` mesmo sem sobrescrever nenhum método.
2. **Enriquecimento declarativo no Service:** sobrescreva `protected Optional<ResourceStateSnapshot> toResourceStateSnapshot(E entity)` e use `ResourceStateSnapshot.builder(state)` para preencher as chaves convencionais lidas por `DefaultResourceAvailabilityService`:
   - **Actions (`@WorkflowAction`):** `action.<id>.allowed` (`Boolean`), `action.<id>.reason`, `action.<id>.legalBasis`, `action.<id>.legalPurpose`, `action.<id>.customTitle`, `action.<id>.blockedByRule`;
   - **Surfaces (`@UiSurface`):** `surface.<id>.allowed`, `surface.<id>.reason`, `surface.<id>.legalBasis`, `surface.<id>.legalPurpose`, `surface.<id>.customTitle`, `surface.<id>.blockedByRule`;
   - **Operações canônicas de item (`edit`, `delete`, `duplicate-draft`, etc.):** `operation.<id>.allowed`, `operation.<id>.reason`, `operation.<id>.legalBasis`, `operation.<id>.legalPurpose`, `operation.<id>.customTitle`, `operation.<id>.blockedByRule` (com fallback automático para `action.<id>.*` em `evaluateOperationSnapshot`);
   - **Defaults legais do recurso (para actions e surfaces):** `resource.legalBasis` e `resource.legalPurpose` atuam como fallback automático em `evaluateActionSnapshot` e `evaluateSurfaceSnapshot`, com precedência determinística:
     `action.<id>.legalBasis` (maior prioridade) → `@WorkflowAction.legalBasisRef` → `resource.legalBasis` (fallback). Em `evaluateOperationSnapshot` (operações canônicas como `delete`), esse fallback de recurso não é aplicado automaticamente — informe `operation.<id>.legalBasis` (ou `action.<id>.legalBasis`) quando quiser base legal específica na operação.

`DefaultResourceAvailabilityService` avalia essas chaves automaticamente em `GET /{resource}/{id}/capabilities`, nos catálogos contextuais (`/actions`, `/surfaces`) e na composição de `_links`. Quando `allowedStates` é declarado na anotação e nenhum estado pôde ser resolvido para o item, as regras `AllowedStatesActionAvailabilityRule` e `AllowedStatesSurfaceAvailabilityRule` mantêm comportamento ***fail-closed*** retornando `"resource-state-unavailable"` (e `"resource-state-blocked"` — ou `disallowedStateReason`, quando definido em `@WorkflowAction` — caso o estado atual não esteja na lista permitida).

#### Exemplo 1 — Compondo `ResourceStateSnapshot` no Service do recurso (compilável)

```java
package com.example.hr.employee.availability;

import org.praxisplatform.uischema.capability.ResourceStateSnapshot;

import java.util.Optional;

public final class EmployeeStateSnapshotMapper {

    public record EmployeeRecord(Long id, String status, boolean payrollLocked) {}

    public Optional<ResourceStateSnapshot> toResourceStateSnapshot(EmployeeRecord entity) {
        if (entity == null) {
            return Optional.empty();
        }

        ResourceStateSnapshot.Builder builder = ResourceStateSnapshot.builder(entity.status())
                .metadata("resource.legalPurpose", "human_resources_administration")
                .metadata("resource.legalBasis", "LGPD Art. 7, V");

        if (entity.payrollLocked()) {
            builder.action("deactivate", false, "Colaborador com folha de pagamento em processamento.")
                    .actionLegalBasis("deactivate", "CLT Art. 477")
                    .metadata("action.deactivate.blockedByRule", "payroll-lock")
                    .surfaceAllowed("profile", false)
                    .surfaceReason("profile", "Edição cadastral bloqueada durante o fechamento da folha.")
                    .operationAllowed("delete", false)
                    .metadata("operation.delete.reason", "payroll-lock-active");
        } else {
            builder.actionAllowed("deactivate", "ACTIVE".equals(entity.status()))
                    .surfaceAllowed("profile", !"TERMINATED".equals(entity.status()))
                    .operationAllowed("delete", !"LEAVE".equals(entity.status()));
        }

        return Optional.of(builder.build());
    }
}
```

#### Conectando o mapper ao Service do recurso

No `AbstractBaseResourceService` (ou `AbstractReadOnlyResourceService`), basta sobrescrever `toResourceStateSnapshot(E entity)` — o starter abre `ResourceStateSnapshotScope` e reutiliza o snapshot em `/capabilities`, `/actions`, `/surfaces` e `_links`:

```java
// Dentro do seu EmployeeService (que estende AbstractBaseResourceService / AbstractReadOnlyResourceService)
@Override
protected Optional<ResourceStateSnapshot> toResourceStateSnapshot(Employee entity) {
    return snapshotMapper.toResourceStateSnapshot(
            new EmployeeStateSnapshotMapper.EmployeeRecord(entity.getId(), entity.getStatus(), entity.isPayrollLocked())
    );
}
```

---

### 4.2 Operações canônicas de recurso (`ResourceOperationAvailabilityProvider`)

Use `ResourceOperationAvailabilityProvider` quando a decisão governar operações estruturais do recurso — por exemplo, separar permissão de consulta nominal (`filter`/`cursor`) de análise agregada (`statsComparison`) ou impedir `delete` conforme o estado do registro.

O provider recebe `ResourceOperationAvailabilityContext` contendo apenas metadados públicos e agnósticos ao host:
- `resourceKey`, `resourcePath`, `operationId`, `scope` (`"COLLECTION"` ou `"ITEM"`), `resourceId` (preenchido apenas quando `scope = "ITEM"`), `resourceState` (`ResourceStateSnapshot` do item, quando disponível) e `metadata` (`preferredMethod`, `preferredRel`, `supported`).

Os identificadores estáveis de operação abrangem:
- **Ciclo de vida e leitura básica:** `create`, `view`, `byId`, `edit`, `update`, `delete`, `duplicate-draft`;
- **Consultas e lookups:** `all`, `filter`, `cursor`, `options`, `optionSources`;
- **Exportação e estatísticas:** `export`, `statsGroupBy`, `statsTimeSeries`, `statsDistribution`, `statsComparison`, `statsInference`, `statsAnomalies`, `statsSimulation`, `statsCounterfactual`.

O `scope` pertence à **operação**, e não ao endpoint consultado: mesmo dentro de `GET /{resource}/{id}/capabilities`, uma operação de coleção (`filter`, `export`, `stats*`) mantém `scope = "COLLECTION"` e **não** recebe `resourceId` nem `resourceState`. Se um `ResourceOperationAvailabilityProvider` lançar `RuntimeException`, o `ResourceOperationAvailabilityEvaluator` aplica comportamento ***fail-closed*** e devolve `AvailabilityDecision.deny("availability-provider-error", Map.of("operationId", id))`.

#### Exemplo 2 — `ResourceOperationAvailabilityProvider` separando acesso nominal, agregado e estado do item (compilável)

```java
package com.example.hr.employee.availability;

import org.praxisplatform.uischema.capability.AvailabilityDecision;
import org.praxisplatform.uischema.capability.ResourceOperationAvailabilityContext;
import org.praxisplatform.uischema.capability.ResourceOperationAvailabilityProvider;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

public class EmployeeOperationAvailabilityProvider implements ResourceOperationAvailabilityProvider {

    private static final String RESOURCE_KEY = "human-resources.employees";
    private static final String NOMINAL_AUTHORITY = "employee:analytics:nominal";
    private static final String AGGREGATE_AUTHORITY = "employee:analytics:aggregate";

    private final Supplier<Set<String>> currentAuthorities;

    public EmployeeOperationAvailabilityProvider(Supplier<Set<String>> currentAuthorities) {
        this.currentAuthorities = currentAuthorities;
    }

    @Override
    public AvailabilityDecision evaluate(ResourceOperationAvailabilityContext context) {
        if (!RESOURCE_KEY.equals(context.resourceKey())) {
            return AvailabilityDecision.allowAll();
        }

        String op = context.operationId();
        if ("filter".equals(op) || "cursor".equals(op)) {
            return requireAuthority(op, NOMINAL_AUTHORITY);
        }
        if ("statsComparison".equals(op)) {
            return requireAuthority(op, AGGREGATE_AUTHORITY);
        }
        if ("delete".equals(op)
                && context.resourceState() != null
                && "LEAVE".equals(context.resourceState().state())) {
            return AvailabilityDecision.deny("resource-state-blocked", Map.of(
                    "contextual", true,
                    "policy", "employee-operation-policy",
                    "publicReason", "Colaboradores afastados não podem ser excluídos.",
                    "blockedOperation", "delete",
                    "resourceState", context.resourceState().state()
            ));
        }

        return AvailabilityDecision.allow(Map.of(
                "contextual", context.resourceId() != null,
                "policy", "employee-operation-policy"
        ));
    }

    private AvailabilityDecision requireAuthority(String operationId, String authority) {
        Set<String> authorities = currentAuthorities.get();
        if (authorities != null && authorities.contains(authority)) {
            return AvailabilityDecision.allow(Map.of("policy", "employee-analytics-access"));
        }
        return AvailabilityDecision.deny("missing-authority", Map.of(
                "policy", "employee-analytics-access",
                "blockedOperation", operationId,
                "requiredAuthorities", List.of(authority),
                "missingAuthorities", List.of(authority)
        ));
    }
}
```

---

### 4.3 Regras transversais de `@WorkflowAction` e `@UiSurface` e ordem dos evaluators

- Use **`ActionAvailabilityRule`** para regras transversais ou externas sobre comandos `@WorkflowAction` (`approve`, `reject`, `bulk-approve`, `cancel`).
- Use **`SurfaceAvailabilityRule`** para regras transversais ou externas sobre experiências `@UiSurface` (`profile`, `detail`, `hero-profile`, coleções filhas). `@UiSurface` nunca define payload paralelo: o schema continua em `/schemas/filtered` e a disponibilidade vem de `/surfaces` e `/capabilities`.

Os evaluators padrão acumulam metadados de cada regra e interrompem na primeira negação com `reason` preenchido:

- **`DefaultSurfaceAvailabilityEvaluator` (surfaces):**
  1. `RequiredAuthoritiesSurfaceAvailabilityRule` → avalia `requiredAuthorities` independentemente do item (um principal sem permissão recebe `"missing-authority"` antes mesmo de exigir `resourceId`);
  2. `ContextualSurfaceAvailabilityRule` → exige `resourceId` para surfaces `ITEM` (`"resource-context-required"`); quando o principal não possui `requiredAuthorities`, faz curto-circuito sem avaliar o snapshot (evitando vazar o estado do registro); caso contrário, aplica `DefaultResourceAvailabilityService.evaluateSurfaceSnapshot(...)`;
  3. `AllowedStatesSurfaceAvailabilityRule` → valida `allowedStates` contra `resourceState` (`"resource-state-unavailable"` ou `"resource-state-blocked"`).
- **`DefaultActionAvailabilityEvaluator` (actions):**
  1. `ContextualActionAvailabilityRule` → para actions `ITEM` sem `resourceId`, retorna imediatamente `"resource-context-required"`; quando o principal não possui `requiredAuthorities`, faz curto-circuito com `allow(metadata)` sem ler o snapshot para que a regra seguinte responda `"missing-authority"` sem vazar estado do item; caso contrário, aplica `DefaultResourceAvailabilityService.evaluateActionSnapshot(...)`;
  2. `RequiredAuthoritiesActionAvailabilityRule` → valida `requiredAuthorities` (`"missing-authority"`);
  3. `AllowedStatesActionAvailabilityRule` → valida `allowedStates` (`"resource-state-unavailable"`, `disallowedStateReason` ou `"resource-state-blocked"`).

---

### 4.4 Evitando consultas N+1 (`ResourceStateSnapshotScope`) e metadados públicos seguros

Durante a montagem de `/capabilities`, `/{id}/surfaces` e `/{id}/actions`, o starter abre automaticamente um **`ResourceStateSnapshotScope`**:
- Com `toResourceStateSnapshot(E entity)`, `findResourceStateSnapshot(ID id)` carrega a entidade **uma única vez** em transação `readOnly = true` e reutiliza o snapshot em todas as avaliações da requisição;
- Com um `ResourceStateSnapshotProvider` customizado, o escopo também compartilha o snapshot resolvido durante a mesma requisição.

**Boas práticas de performance e higiene de metadados:**
- Faça as regras lerem `context.resourceState()` em vez de consultar repositórios diretamente; cubra listagens e snapshots com múltiplos itens em testes para detectar regressões de N+1.
- **Chaves públicas recomendadas em `AvailabilityDecision.metadata`:** `policy`, `publicReason`, `blockedOperation`, `contextual`, `resourceState`, `requiredAuthorities`, `missingAuthorities`, `allowedStates`, `legalPurpose`, `legalBasis` e `blockedByRule`.
- **Nunca publique em `AvailabilityDecision.metadata`:** SQL, nomes de packages, procedures, stack traces, mensagens brutas de exceção, nomes internos de motores legados, `ROWID`, locators internos, guards privados ou identificadores internos de sessão/usuário técnico fora do contrato público.

---

### 4.5 Matchers de segurança para `SecurityFilterChain`

No Spring Security 6.5, o `PathPatternParser` rejeita curingas intermediários como `/**/filter`. Para configurar CSRF e autorização sem capturar rotas de escrita (`POST /{resource}`, `/actions/...`, `/bulk/...`) por acidente, use `PraxisMetadataRequestMatchers`:

- `PraxisMetadataRequestMatchers.readOnlyPostPatterns(...)`: gera padrões seguros de profundidade fixa para `POST` somente leitura (`/filter`, `/filter/cursor`, `/locate`, `/export`, `/stats/group-by`, `/stats/timeseries`, `/stats/distribution`, `/stats/comparison`, `/stats/inference`, `/stats/anomalies`, `/stats/simulation`, `/stats/counterfactual`, `/stats/recipes/*`, `/options/filter`, `/option-sources/*/options/filter`, `/option-sources/*/options/by-ids`). Por padrão cobre **1 a 3 segmentos** de path abaixo do prefixo (`DEFAULT_MAX_RESOURCE_DEPTH = 3`, como `/api/employees/...`, `/api/hr/employees/...` e `/api/v1/hr/employees/...`); para paths mais profundos, use a sobrecarga `readOnlyPostPatterns(rootPrefix, maxResourceDepth)` (aceita de `1` a `6`);
- `PraxisMetadataRequestMatchers.intelligenceJobPostPatterns(...)`: isola exclusivamente as rotas `POST` **stateful** de submissão assíncrona (`/stats/simulation/jobs` e `/stats/counterfactual/jobs`), também com suporte à sobrecarga `intelligenceJobPostPatterns(rootPrefix, maxResourceDepth)` (`1` a `6`), preservando proteção CSRF e autorização explícita de criação;
- `PraxisMetadataRequestMatchers.intelligenceJobPollAndCancelPatterns(...)`: cobre polling e cancelamento em `/api/praxis/intelligence/jobs/*` e `/api/praxis/intelligence/jobs/*/cancel`.

#### Exemplo 3 — Aplicando `PraxisMetadataRequestMatchers` no `SecurityFilterChain` (compilável)

```java
package com.example.hr.security;

import org.praxisplatform.uischema.security.PraxisMetadataRequestMatchers;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class PraxisSecurityPatternsConfig {

    @Bean
    SecurityFilterChain apiSecurityFilterChain(HttpSecurity http) throws Exception {
        String[] readOnlyPosts = PraxisMetadataRequestMatchers.readOnlyPostPatterns("/api");
        String[] intelligenceJobPosts = PraxisMetadataRequestMatchers.intelligenceJobPostPatterns("/api");
        String[] intelligenceJobControls = PraxisMetadataRequestMatchers.intelligenceJobPollAndCancelPatterns();

        return http
                .csrf(csrf -> csrf.ignoringRequestMatchers(readOnlyPosts))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, readOnlyPosts).authenticated()
                        .requestMatchers(HttpMethod.POST, intelligenceJobPosts).hasAuthority("analytics:jobs:create")
                        .requestMatchers(intelligenceJobControls).authenticated()
                        .anyRequest().authenticated()
                )
                .httpBasic(Customizer.withDefaults())
                .build();
    }
}
```

---

## 5. Coleção vs. item, Cockpit/IA e pontos de decisão

### Coleção vs. item

- **Capacidades de coleção (`GET /{resource}/capabilities`)** respondem *"o que existe e está permitido para a coleção agora"*.
- **Capacidades de item (`GET /{resource}/{id}/capabilities`)** respondem *"o que este registro específico pode executar agora"*.
- `GET /{resource}/capabilities` **nunca** substitui `GET /{resource}/{id}/capabilities` quando a decisão depender do estado do registro ou do `resourceId`. Quando uma action ou surface `ITEM` aparece com `reason = "resource-context-required"`, ela existe estruturalmente, mas precisa de um `resourceId` concreto para decisão final.

### Interpretação semântica para Cockpit e assistentes de IA

| Estado observado | Como interpretar |
|---|---|
| `unsupported` | A operação, action ou surface não existe estruturalmente no recurso |
| `supported-but-denied` | Existe no contrato, mas `availability.allowed = false` no contexto atual |
| `collection-scope` | Decisão avaliada sem `resourceId` |
| `item-scope` | Decisão avaliada para um registro concreto |
| `requires-resource-context` | Existe no catálogo global, mas requer `resourceId` para decisão final |

O Cockpit e os assistentes de IA devem apresentar primeiro a explicação pública (`availability.reason` e `availability.metadata.publicReason`) e apontar a superfície canônica correspondente: operações → `/capabilities` (`operations`), comandos → `/actions` ou `/capabilities` (`actions`), experiências → `/surfaces` ou `/capabilities` (`surfaces`) e schema estrutural → `/schemas/filtered`.

### Descoberta estrutural de pontos de decisão (`15 DecisionPointKind`)

Para inventário determinístico de governança, auditoria LGPD e integração com o plano de controle de políticas (PAP / Praxis Policy Studio), o starter oferece `ResourceDecisionPointCatalogService` (`deriveForController(...)` e `deriveForResource(...)`, apoiado por `DtoMetadataFactCatalogEnricher`).

Ele introspecciona automaticamente `@ApiResource`, handlers MVC, `@WorkflowAction`, `@UiSurface`, `@BulkOperation` / `@BulkResourceOperations`, `@DomainGovernance` e `@DomainLineage`, publicando `ResourceDecisionPointDescriptor` em **15 categorias (`DecisionPointKind`)** sem registro manual por recurso:

- **Ciclo de vida e consulta do recurso:** `RESOURCE_QUERY`, `RESOURCE_CREATE`, `RESOURCE_UPDATE`, `RESOURCE_DELETE`, `COLLECTION_EXPORT`, `AI_TOOL_EXECUTION`;
- **Semântica, fluxo e lote:** `WORKFLOW_ACTION`, `SURFACE_AVAILABILITY`, `BULK_OPERATION`;
- **Governança por campo:** `FIELD_PROJECTION`, `FIELD_WRITE`;
- **Inteligência estatística e simulação:** `STATISTICAL_INFERENCE`, `ANOMALY_SCAN`, `STOCHASTIC_SIMULATION`, `COUNTERFACTUAL_SEARCH`.

### Exemplo neutro de referência na suíte E2E do starter

A própria suíte E2E do `praxis-metadata-starter` comprova esse trilho completo sem depender de sistemas externos: `EmployeeSurfaceStateSnapshotProvider`, `EmployeeResourceOperationAvailabilityProvider`, `@WorkflowAction(id = "approve")` (`INACTIVE`), `@UiSurface(id = "profile")` (`ACTIVE`), `CapabilityConsistencyE2ETest`, `ActionCatalogE2ETest`, `SurfaceCatalogE2ETest` e `HypermediaDiscoveryE2ETest`.

---

## 6. Referência rápida: qual mecanismo usar

| Necessidade | Mecanismo canônico | Exemplo |
|---|---|---|
| Estado e disponibilidade contextual de um registro, derivados do próprio Service do recurso | `toResourceStateSnapshot(E entity)` + `ResourceStateSnapshot.builder(...)` | Bloquear `deactivate` ou `edit` quando o vínculo estiver `TERMINATED`, informando motivo e base legal |
| Disponibilidade de operação canônica de coleção ou item | `ResourceOperationAvailabilityProvider` | `create`, `view`, `byId`, `edit`, `update`, `delete`, `duplicate-draft`, `all`, `filter`, `cursor`, `options`, `optionSources`, `stats*`, `export` |
| Regra transversal ou externa para comando de negócio | `ActionAvailabilityRule` | `approve`, `reject`, `bulk-approve` |
| Regra transversal ou externa para experiência visual | `SurfaceAvailabilityRule` | `profile`, `detail`, `hero-profile`, `dependents` |
| Carregamento compartilhado do estado do item (quando externo ao Service) | `ResourceStateSnapshotProvider` | `ACTIVE`, `INACTIVE`, `LEAVE`, `CLOSED` |
| Snapshot agregado para runtime Angular, Cockpit e IA | `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities` | Operações, actions, surfaces e stats atuais |

---

## 7. Lista de verificação para revisão

Antes de declarar um recurso pronto para consumo por UI, Cockpit ou agentes de IA:

1. `_links` e `/capabilities.operations` concordam para `create`, `edit`, `delete`, `duplicate-draft`, `all`, `filter`, `cursor` e `export`?
2. Consultas e estatísticas protegidas possuem ao menos um teste de permissão (`allow`) e um de bloqueio (`deny`) por principal?
3. `canonicalOperations = true` nunca é tratado como autorização (e o enforcement real continua ativo no `SecurityFilterChain` e no Service)?
4. `/actions` e `capabilities.actions` concordam no mesmo contexto, assim como `/surfaces` e `capabilities.surfaces`?
5. A disponibilidade em nível de item foi validada com pelo menos um cenário permitido e um negado?
6. Toda negação publica apenas metadados públicos seguros (zero SQL, stack trace, package/procedure ou locator privado)?
7. Falhas no provider de disponibilidade resultam em comportamento *fail-closed* para operações protegidas?
8. `GET /{resource}/capabilities` não é usado como substituto de `GET /{resource}/{id}/capabilities`?
9. Rotas `POST` somente leitura usam `PraxisMetadataRequestMatchers.readOnlyPostPatterns(...)`, mantendo rotas mutantes e jobs assíncronos sob controle explícito?

### O que o starter já garante automaticamente vs. o que depende de revisão humana

| Garantido automaticamente pelo starter | Depende de revisão humana |
|---|---|
| Abertura de `ResourceStateSnapshotScope` (evitando N+1), extração automática de `@ResourceState`, avaliação determinística de `allowedStates` (*fail-closed* com `"resource-state-unavailable"`/`"resource-state-blocked"`), precedência de `legalBasis`, consistência entre `/capabilities` e `_links`, matchers compatíveis com Spring Security 6.5 (`PathPatternParser`) e introspecção das 15 categorias de `DecisionPointKind`. | Garantir enforcement real no `SecurityFilterChain`/Service (além da descoberta), evitar vazamento de detalhes privados em `AvailabilityDecision.metadata`, escolher entre `toResourceStateSnapshot` e SPI transversal, e escrever testes positivos/negativos de permissão e N+1. |

---

## 8. Glossário

| Termo | Significado neste guia |
|---|---|
| **`AvailabilityDecision`** | Resultado público e seguro (`allow` ou `deny(reason, metadata)`) devolvido pelos providers e regras de disponibilidade |
| **`ResourceStateSnapshot`** | Fotografia pública do estado atual de um registro (mais metadados convencionais de actions, surfaces, operações e base legal) |
| **`ResourceStateSnapshotScope`** | Escopo por requisição aberto automaticamente pelo starter para reutilizar o snapshot do registro e evitar consultas N+1 |
| **Descoberta vs. *enforcement*** | Descoberta (`/capabilities`, `_links`) informa ao cliente o que está disponível; *enforcement* (`SecurityFilterChain` + Service) impede de fato chamadas não autorizadas |
| **`DecisionPointKind`** | Classificação canônica das 15 categorias de pontos de decisão governados descobertos por `ResourceDecisionPointCatalogService` |
| **`PraxisMetadataRequestMatchers`** | Fábrica de padrões de URL compatíveis com `PathPatternParser` (Spring Security 6.5) que separa `POST` somente leitura de rotas mutantes e jobs assíncronos |
| ***Fail-closed*** | Comportamento de negar a operação (ex.: `"resource-state-unavailable"`) quando o estado ou contexto obrigatório não puder ser resolvido |

---

## Relação com os demais guias

### Documentação Interna da Praxis Platform

- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Guia 07 — Sobrescrita e Enriquecimento de Endpoints Herdados no Controller](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md)
- [Exportação de Coleções (*Collection Export*)](COLLECTION-EXPORT.md)
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Duplicação Assistida (`duplicate-draft`)](DUPLICATE-DRAFT-ADOPTION.md)
- [Conceito: Modelo Semântico de Recursos](../concepts/semantic-resource-model.md) · [Hub de Conceitos Fundamentais](../concepts/index.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Hipermídia, Contratos e HTTP:** [Richardson Maturity Model / HATEOAS](https://martinfowler.com/articles/richardsonMaturityModel.html) · [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [RFC 9110 — HTTP Semantics (`401`, `403`)](https://datatracker.ietf.org/doc/html/rfc9110)
- **Segurança de APIs:** [OWASP API1:2023 — Broken Object Level Authorization (BOLA)](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/) · [OWASP API5:2023 — Broken Function Level Authorization (BFLA)](https://owasp.org/API-Security/editions/2023/en/0xa5-broken-function-level-authorization/) · [OWASP — Cross-Site Request Forgery (CSRF)](https://owasp.org/www-community/attacks/csrf)
