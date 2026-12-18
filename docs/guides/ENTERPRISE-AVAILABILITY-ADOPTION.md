# Adoção Corporativa de Disponibilidade (*Enterprise Availability*)

> **Relação com os demais guias:** este guia aprofunda o eixo de **disponibilidade contextual** introduzido no [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) e exemplificado ponta a ponta no [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md).

## Como ler este guia

| Se você precisa... | Vá direto para |
|---|---|
| Escolher qual SPI ou hook usar em cada tipo de regra | [Regra canônica](#regra-canônica) |
| Publicar disponibilidade por estado e base legal direto no Service (sem boilerplate) | [Atalho declarativo sem boilerplate: `toResourceStateSnapshot(E entity)`](#atalho-declarativo-sem-boilerplate-toresourcestatesnapshote-entity) |
| Controlar acesso a operações canônicas (`create`, `edit`, `delete`, `filter`, `stats*`, `export`) | [Operações canônicas de recurso (`ResourceOperationAvailabilityProvider`)](#operações-canônicas-de-recurso-resourceoperationavailabilityprovider) |
| Criar regras transversais de actions ou surfaces e entender a ordem de avaliação | [Regras de `@WorkflowAction` e `@UiSurface`](#regras-de-workflowaction-e-uisurface) |
| Entender coleção vs item e como Cockpit/IA interpretam os estados | [Coleção vs item e leitura por Cockpit e IA](#coleção-vs-item-e-leitura-por-cockpit-e-ia) |
| Definir metadados públicos seguros sem vazar políticas privadas | [Metadados públicos recomendados](#metadados-públicos-recomendados) |
| Evitar consultas N+1 durante a avaliação contextual | [Evitando consultas N+1 com `ResourceStateSnapshotScope`](#evitando-consultas-n1-com-resourcestatesnapshotscope) |
| Introspeccionar pontos de decisão governados (`DecisionPointKind`) | [Descoberta estrutural de pontos de decisão](#descoberta-estrutural-de-pontos-de-decisão) |
| Configurar `SecurityFilterChain` (CSRF e autorização) para POSTs somente leitura vs jobs assíncronos | [Matchers de segurança para `SecurityFilterChain`](#matchers-de-segurança-para-securityfilterchain) |

---

## Objetivo

Este guia organiza o trilho canônico para conectar regras de disponibilidade corporativas às SPIs neutras do `praxis-metadata-starter`:

- `toResourceStateSnapshot(E entity)` + `DefaultResourceAvailabilityService` (atalho declarativo no Service do recurso);
- `ResourceOperationAvailabilityProvider` (operações canônicas de recurso, consulta, estatísticas e exportação);
- `ActionAvailabilityRule` e `SurfaceAvailabilityRule` (regras transversais sobre comandos `@WorkflowAction` e superfícies `@UiSurface`);
- `ResourceStateSnapshotProvider` (compartilhamento do estado do registro por requisição, sem consultas N+1).

O starter já publica disponibilidade de forma consistente em operações, surfaces, actions, `/capabilities` e `_links`. O objetivo deste guia é disciplinar **onde cada regra entra**, **como explicar bloqueios de forma segura** e **como manter o enforcement executável no host** sem espalhar lógica condicional por controllers, DTOs ou clientes frontend.

---

## Regra canônica

Use cada mecanismo para o tipo de decisão que ele governa:

| Necessidade | Mecanismo canônico | Exemplo |
|---|---|---|
| Estado e disponibilidade contextual de um registro, derivados do próprio Service do recurso | `toResourceStateSnapshot(E entity)` + `ResourceStateSnapshot.builder(...)` | Bloquear `deactivate` ou `edit` quando o vínculo estiver `TERMINATED`, informando motivo e base legal |
| Disponibilidade de operação canônica de coleção ou item | `ResourceOperationAvailabilityProvider` | `create`, `view`, `byId`, `edit`, `update`, `delete`, `duplicate-draft`, `all`, `filter`, `cursor`, `options`, `optionSources`, `stats*`, `export` |
| Regra transversal ou externa para comando de negócio | `ActionAvailabilityRule` | `approve`, `reject`, `bulk-approve` |
| Regra transversal ou externa para experiência visual | `SurfaceAvailabilityRule` | `profile`, `detail`, `hero-profile`, `dependents` |
| Carregamento compartilhado do estado do item (quando externo ao Service) | `ResourceStateSnapshotProvider` | `ACTIVE`, `INACTIVE`, `LEAVE`, `CLOSED` |
| Snapshot agregado para runtime Angular, Cockpit e IA | `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities` | Operações, actions, surfaces e stats atuais |

> **Fronteira de responsabilidade:** nunca transforme serviços locais em segunda fonte de permissão paralela nem exponha detalhes internos no contrato HTTP. Regras privadas, motores legados, IAM ou verificações regulatórias ficam **atrás da SPI correta** e devolvem apenas um `AvailabilityDecision` público e seguro.

---

## Atalho declarativo sem boilerplate: `toResourceStateSnapshot(E entity)`

Antes de criar classes `@Configuration` ou beans dedicados de `ActionAvailabilityRule` / `SurfaceAvailabilityRule` por recurso, use o caminho nativo em `AbstractBaseQueryResourceService` (herdado por `AbstractBaseResourceService` e `AbstractReadOnlyResourceService`):

1. **Estado mínimo automático:** se a entidade anotar um campo com `@ResourceState`, o starter já extrai o estado automaticamente via `ResourceStateSnapshot.of(autoState)` mesmo sem sobrescrever nenhum método.
2. **Enriquecimento declarativo no Service:** sobrescreva `protected Optional<ResourceStateSnapshot> toResourceStateSnapshot(E entity)` e use `ResourceStateSnapshot.builder(state)` para preencher as chaves convencionais lidas por `DefaultResourceAvailabilityService`:
   - **Actions (`@WorkflowAction`):** `action.<id>.allowed` (`Boolean`), `action.<id>.reason`, `action.<id>.legalBasis`, `action.<id>.legalPurpose`, `action.<id>.customTitle`, `action.<id>.blockedByRule`;
   - **Surfaces (`@UiSurface`):** `surface.<id>.allowed`, `surface.<id>.reason`, `surface.<id>.legalBasis`, `surface.<id>.legalPurpose`, `surface.<id>.customTitle`, `surface.<id>.blockedByRule`;
   - **Operações canônicas de item (`edit`, `delete`, `duplicate-draft`, etc.):** `operation.<id>.allowed`, `operation.<id>.reason`, `operation.<id>.legalBasis`, `operation.<id>.legalPurpose`, `operation.<id>.customTitle`, `operation.<id>.blockedByRule` (com fallback automático para `action.<id>.*` em `evaluateOperationSnapshot`);
   - **Defaults legais do recurso:** `resource.legalBasis` e `resource.legalPurpose`, resolvidos com precedência determinística:
     `action.<id>.legalBasis` (maior prioridade) → `@WorkflowAction.legalBasisRef` → `resource.legalBasis` (fallback).

`DefaultResourceAvailabilityService` avalia essas chaves automaticamente em `GET /{resource}/{id}/capabilities`, nos catálogos contextuais (`/actions`, `/surfaces`) e na composição de `_links`. Quando `allowedStates` é declarado na anotação e nenhum estado pôde ser resolvido para o item, as regras `AllowedStatesActionAvailabilityRule` e `AllowedStatesSurfaceAvailabilityRule` mantêm comportamento ***fail-closed*** retornando `"resource-state-unavailable"` (e `"resource-state-blocked"` — ou `disallowedStateReason`, quando definido em `@WorkflowAction` — caso o estado atual não esteja na lista permitida).

### Exemplo 1 — Compondo `ResourceStateSnapshot` no Service do recurso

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

> **Quando subir para uma SPI dedicada:** reserve `ActionAvailabilityRule`, `SurfaceAvailabilityRule` ou um `ResourceStateSnapshotProvider` customizado para políticas transversais a vários recursos ou que dependam de sistemas externos ao Service do recurso (IAM corporativo, calendário operacional ou motor externo de regras).

---

## Operações canônicas de recurso (`ResourceOperationAvailabilityProvider`)

Use `ResourceOperationAvailabilityProvider` quando a decisão governar operações estruturais do recurso, respondendo a perguntas como:

- O usuário atual pode criar novos registros neste recurso?
- Este item específico pode ser editado, excluído ou duplicado como rascunho agora?
- A coleção pode exportar dados ou executar consultas analíticas neste contexto?
- O principal pode consultar registros nominais via `filter`/`cursor` sem receber implicitamente permissão para análises agregadas (ou vice-versa)?

### Contexto recebido pelo provider

O provider recebe `ResourceOperationAvailabilityContext` contendo apenas metadados públicos e agnósticos ao host:

- `resourceKey`: chave semântica canônica do recurso;
- `resourcePath`: rota HTTP base do recurso;
- `operationId`: identificador estável da operação avaliada;
- `scope`: `"COLLECTION"` ou `"ITEM"`;
- `resourceId`: preenchido somente quando o escopo da operação for `"ITEM"`;
- `resourceState`: `ResourceStateSnapshot` resolvido para o item (quando disponível);
- `metadata`: metadados estruturais da operação, incluindo `preferredMethod`, `preferredRel` e `supported` quando originados do snapshot canônico.

Essas chaves estruturais permitem aplicar políticas por classe de operação (por exemplo, exigir autenticação em métodos de escrita `POST`, `PUT`, `PATCH`, `DELETE`) sem inferir comportamento por substrings da URL nem duplicar catálogos locais.

### Identificadores estáveis de operação e regra de escopo

Os identificadores estáveis recebidos pelo provider abrangem:

- **Ciclo de vida e leitura básica:** `create`, `view`, `byId`, `edit`, `update`, `delete`, `duplicate-draft`;
- **Consultas e lookups:** `all`, `filter`, `cursor`, `options`, `optionSources`;
- **Exportação e estatísticas:** `export`, `statsGroupBy`, `statsTimeSeries`, `statsDistribution`, `statsComparison`, `statsInference`, `statsAnomalies`, `statsSimulation`, `statsCounterfactual`.

O `scope` pertence à **operação**, e não ao endpoint consultado: mesmo dentro de `GET /{resource}/{id}/capabilities`, uma operação de coleção (`filter`, `export`, `stats*`) mantém `scope = "COLLECTION"` e **não** recebe `resourceId` nem `resourceState`.

> **`canonicalOperations` vs `operations.{id}.availability`:** o mapa `canonicalOperations` informa apenas se a operação existe estruturalmente no contrato do recurso. A decisão contextual vigente está sempre em `operations.{operationId}.availability` — e nenhum dos dois blocos substitui o enforcement HTTP no `SecurityFilterChain` e na camada de serviço.

### Exemplo 2 — `ResourceOperationAvailabilityProvider` separando acesso nominal, agregado e estado do item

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

## Regras de `@WorkflowAction` e `@UiSurface`

- Use **`ActionAvailabilityRule`** quando precisar aplicar uma regra transversal ou externa sobre comandos `@WorkflowAction` (`POST /{resource}/{id}/actions/approve`, `POST /{resource}/actions/bulk-approve`, `POST /{resource}/{id}/actions/cancel`). Não converta um comando de negócio em operação genérica de persistência apenas por causa do verbo HTTP: o eixo canônico é a intenção de negócio.
- Use **`SurfaceAvailabilityRule`** quando precisar aplicar uma regra transversal ou externa sobre experiências `@UiSurface` (`profile`, `detail`, `hero-profile`, coleções filhas ou gráficos). `@UiSurface` nunca define payload paralelo: o schema continua em `/schemas/filtered` e a disponibilidade contextual vem de `/surfaces` e `/capabilities`.

### Ordem padrão de avaliação no starter

Os evaluators padrão acumulam metadados de cada regra e interrompem na primeira negação com `reason` preenchido:

- **`DefaultSurfaceAvailabilityEvaluator` (surfaces):**
  1. `RequiredAuthoritiesSurfaceAvailabilityRule` → avalia `requiredAuthorities` independentemente do item (um principal sem permissão recebe `"missing-authority"` antes mesmo de exigir `resourceId`);
  2. `ContextualSurfaceAvailabilityRule` → exige `resourceId` para surfaces `ITEM` (`"resource-context-required"`) e aplica `DefaultResourceAvailabilityService.evaluateSurfaceSnapshot(...)`;
  3. `AllowedStatesSurfaceAvailabilityRule` → valida `allowedStates` contra `resourceState` (`"resource-state-unavailable"` ou `"resource-state-blocked"`).
- **`DefaultActionAvailabilityEvaluator` (actions):**
  1. `ContextualActionAvailabilityRule` → para actions `ITEM` sem `resourceId`, retorna imediatamente `"resource-context-required"`; quando há contexto (ou escopo `COLLECTION`), aplica `DefaultResourceAvailabilityService.evaluateActionSnapshot(...)`;
  2. `RequiredAuthoritiesActionAvailabilityRule` → valida `requiredAuthorities` (`"missing-authority"`);
  3. `AllowedStatesActionAvailabilityRule` → valida `allowedStates` (`"resource-state-unavailable"`, `disallowedStateReason` ou `"resource-state-blocked"`).

---

## Coleção vs item e leitura por Cockpit e IA

- **Capacidades de coleção (`GET /{resource}/capabilities`)** respondem *"o que existe e está permitido para a coleção agora"*.
- **Capacidades de item (`GET /{resource}/{id}/capabilities`)** respondem *"o que este registro específico pode executar agora"*.

### Regras de escopo

- `GET /{resource}/capabilities` **nunca** substitui `GET /{resource}/{id}/capabilities` quando a decisão depender do estado do registro ou do `resourceId`.
- Os catálogos globais `/schemas/actions` e `/schemas/surfaces` têm papel de **descoberta**; para decisões reais de item, consulte os endpoints contextualizados (`/{id}/capabilities`, `/{id}/actions`, `/{id}/surfaces`).
- Quando uma action ou surface `ITEM` aparece com `reason = "resource-context-required"`, ela existe estruturalmente, mas precisa de um `resourceId` concreto para avaliação.

### Interpretação semântica para Cockpit e assistentes de IA

| Estado observado | Como interpretar |
|---|---|
| `unsupported` | A operação, action ou surface não existe estruturalmente no recurso |
| `supported-but-denied` | Existe no contrato, mas `availability.allowed = false` no contexto atual |
| `collection-scope` | Decisão avaliada sem `resourceId` |
| `item-scope` | Decisão avaliada para um registro concreto |
| `requires-resource-context` | Existe no catálogo global, mas requer `resourceId` para decisão final |

O Cockpit e assistentes de IA devem apresentar primeiro a explicação pública (`availability.reason` e `availability.metadata.publicReason`) e depois apontar a superfície canônica correspondente:

- Operação de recurso → `/capabilities` (`operations`)
- Comando de workflow → `/actions` ou `/capabilities` (`actions`)
- Experiência visual → `/surfaces` ou `/capabilities` (`surfaces`)
- Schema estrutural → `/schemas/filtered`

---

## Metadados públicos recomendados

Use `AvailabilityDecision.metadata` para tornar bloqueios explicáveis para UI, Cockpit e auditoria sem expor mecanismos internos do host.

### Chaves públicas recomendadas

- `policy`: identificador público e estável da política (ex.: `employee-operation-policy`);
- `publicReason`: mensagem segura para interface, Cockpit ou log de auditoria;
- `blockedOperation`: operação canônica bloqueada;
- `contextual`: `true` quando a decisão depende do item ou do contexto da requisição;
- `resourceState`: estado público atual do recurso, quando seguro expor;
- `requiredAuthorities` e `missingAuthorities`: authorities públicas quando já fizerem parte do contrato;
- `allowedStates`: estados públicos aceitos pela anotação;
- `legalPurpose`, `legalBasis` e `blockedByRule`: governança legal e código público da regra bloqueadora.

### O que nunca publicar em `AvailabilityDecision.metadata`

- SQL, nomes de packages, procedures, stack traces ou mensagens brutas de exceção;
- nomes internos de motores legados, bancos proprietários, `ROWID`, locators internos ou nomes de guards privados;
- identificadores internos de tenant, usuário técnico, sessão ou empresa que não pertençam ao contrato público.

---

## Evitando consultas N+1 com `ResourceStateSnapshotScope`

Quando a disponibilidade de operações, surfaces e actions depende do mesmo registro, o starter abre automaticamente um `ResourceStateSnapshotScope` durante a montagem de `/capabilities`, `/{id}/surfaces` e `/{id}/actions`:

- Se o host usar `toResourceStateSnapshot(E entity)` no Service canônico, `findResourceStateSnapshot(ID id)` carrega a entidade uma única vez em transação `readOnly = true` e grava o snapshot no escopo ativo da requisição;
- Se o host registrar um `ResourceStateSnapshotProvider` customizado, o escopo também reutiliza o snapshot resolvido entre todas as avaliações da mesma requisição.

### Boas práticas

- Carregue no snapshot apenas estado público e metadados mínimos necessários à decisão.
- Faça as regras lerem `context.resourceState()` em vez de consultar repositórios diretamente.
- Quando um provider privado consultar serviços externos, agrupe ou faça cache por requisição no host.
- Cubra listagens e snapshots com múltiplos itens em testes automatizados para detectar regressões de N+1.

---

## Descoberta estrutural de pontos de decisão

Para inventário determinístico de governança, auditoria LGPD e integração com o plano de controle de políticas (PAP / Praxis Policy Studio), o starter oferece `ResourceDecisionPointCatalogService` (`deriveForController(...)` e `deriveForResource(...)`, apoiado por `DtoMetadataFactCatalogEnricher`).

Ele introspecciona automaticamente `@ApiResource`, handlers MVC, `@WorkflowAction`, `@UiSurface`, `@BulkOperation` / `@BulkResourceOperations`, `@DomainGovernance` e `@DomainLineage`, publicando `ResourceDecisionPointDescriptor` em **15 categorias (`DecisionPointKind`)** sem exigir registro manual por recurso:

- **Ciclo de vida e consulta do recurso:** `RESOURCE_QUERY`, `RESOURCE_CREATE`, `RESOURCE_UPDATE`, `RESOURCE_DELETE`, `COLLECTION_EXPORT`, `AI_TOOL_EXECUTION`;
- **Semântica, fluxo e lote:** `WORKFLOW_ACTION`, `SURFACE_AVAILABILITY`, `BULK_OPERATION`;
- **Governança por campo:** `FIELD_PROJECTION`, `FIELD_WRITE`;
- **Inteligência estatística e simulação:** `STATISTICAL_INFERENCE`, `ANOMALY_SCAN`, `STOCHASTIC_SIMULATION`, `COUNTERFACTUAL_SEARCH`.

---

## Matchers de segurança para `SecurityFilterChain`

No Spring Security 6.5, o `PathPatternParser` rejeita curingas intermediários como `/**/filter`. Para configurar CSRF e autorização sem capturar rotas de escrita (`POST /{resource}`, `/actions/...`, `/bulk/...`) por acidente, use `PraxisMetadataRequestMatchers`:

- `PraxisMetadataRequestMatchers.readOnlyPostPatterns(...)`: gera padrões seguros de profundidade fixa para `POST` somente leitura (`/filter`, `/filter/cursor`, `/locate`, `/export`, `/stats/group-by`, `/stats/timeseries`, `/stats/distribution`, `/stats/comparison`, `/stats/inference`, `/stats/anomalies`, `/stats/simulation`, `/stats/counterfactual`, `/stats/recipes/*`, `/options/filter`, `/option-sources/*/options/filter`, `/option-sources/*/options/by-ids`);
- `PraxisMetadataRequestMatchers.intelligenceJobPostPatterns(...)`: isola exclusivamente as rotas `POST` **stateful** de submissão assíncrona (`/stats/simulation/jobs` e `/stats/counterfactual/jobs`), preservando proteção CSRF e autorização explícita de criação;
- `PraxisMetadataRequestMatchers.intelligenceJobPollAndCancelPatterns(...)`: cobre polling e cancelamento em `/api/praxis/intelligence/jobs/*` e `/api/praxis/intelligence/jobs/*/cancel`.

### Exemplo 3 — Aplicando `PraxisMetadataRequestMatchers` no `SecurityFilterChain`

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

## Exemplo neutro de referência na suíte E2E do starter

A suíte de testes E2E do próprio `praxis-metadata-starter` demonstra esse trilho completo sem depender de nenhum sistema externo:

- `EmployeeSurfaceStateSnapshotProvider` publica o estado público do colaborador;
- `EmployeeResourceOperationAvailabilityProvider` separa acesso nominal (`filter`/`cursor`) de acesso agregado (`statsComparison`) e bloqueia `delete` quando o colaborador está em `LEAVE`;
- `@WorkflowAction(id = "approve")` restringe a execução ao estado `INACTIVE`;
- `@UiSurface(id = "profile")` restringe a superfície ao estado `ACTIVE`;
- `CapabilityConsistencyE2ETest` comprova que `/capabilities` e `_links` concordam para operações negadas;
- `ActionCatalogE2ETest`, `SurfaceCatalogE2ETest` e `HypermediaDiscoveryE2ETest` comprovam a consistência entre catálogos dedicados, hipermedia e snapshot agregado.

Em um host corporativo, motores legados, IAM externo ou regras regulatórias ficam encapsulados atrás dessas mesmas SPIs — nenhum detalhe privado vira semântica pública da plataforma.

---

## Checklist de aceite para hosts

Antes de declarar um recurso pronto para consumo por UI, Cockpit ou agentes de IA:

- [ ] `_links` e `/capabilities.operations` concordam para `create`, `edit`, `delete`, `duplicate-draft`, `all`, `filter`, `cursor` e `export`;
- [ ] Consultas e estatísticas protegidas possuem ao menos um teste de permissão (`allow`) e um de bloqueio (`deny`) por principal;
- [ ] `canonicalOperations = true` nunca é tratado como autorização;
- [ ] `/actions` e `capabilities.actions` concordam no mesmo contexto;
- [ ] `/surfaces` e `capabilities.surfaces` concordam no mesmo contexto;
- [ ] A disponibilidade em nível de item foi validada com pelo menos um cenário permitido e um negado;
- [ ] Toda negação publica apenas metadados públicos seguros;
- [ ] Falhas no provider de disponibilidade resultam em comportamento *fail-closed* para operações protegidas;
- [ ] `GET /{resource}/capabilities` não é usado como substituto de `GET /{resource}/{id}/capabilities`;
- [ ] Rotas `POST` somente leitura usam `PraxisMetadataRequestMatchers.readOnlyPostPatterns(...)`, mantendo rotas mutantes e jobs assíncronos sob controle explícito.

---

## Referências

- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Guia 07 — Sobrescrita e Enriquecimento de Endpoints Herdados no Controller](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md)
- [Exportação de Coleções](COLLECTION-EXPORT.md)
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Duplicação Assistida (`duplicate-draft`)](DUPLICATE-DRAFT-ADOPTION.md)
- [Conceito: Modelo Semântico de Recursos](../concepts/semantic-resource-model.md)
