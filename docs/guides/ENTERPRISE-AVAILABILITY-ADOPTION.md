# Disponibilidade Contextual Corporativa (Enterprise Availability)

Este guia mostra como adotar a SPI de disponibilidade (*availability*) do
`praxis-metadata-starter` em aplicações corporativas sem espalhar regras de
permissão, estado ou calendário operacional por controllers, services ou
frontends.

O starter já publica disponibilidade em operações canônicas, surfaces, actions,
`/capabilities` e `_links`. O objetivo aqui é organizar **onde plugar cada
regra**, **como evitar N+1**, **o que pode (e não pode) aparecer na metadata
pública** e **como manter coerência com o `SecurityFilterChain`**.

Guias complementares da trilha:

- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
- [Conceito: Modelo Semântico de Recursos](../concepts/semantic-resource-model.md)

Como ler este guia:

| Se você quer | Vá para |
| --- | --- |
| Escolher rapidamente a SPI certa para uma regra | [1. Regra canônica por eixo](#1-regra-canônica-por-eixo) |
| Controlar operações canônicas (`create`, `edit`, `filter`, `stats*`, `export`) | [2. Operações canônicas de recurso](#2-operações-canônicas-de-recurso) |
| Resolver disponibilidade sem boilerplate no próprio `Service` | [3. Atalho declarativo via `toResourceStateSnapshot`](#3-atalho-declarativo-via-toresourcestatesnapshot) |
| Controlar `@WorkflowAction` e `@UiSurface` com regras transversais | [4. Regras dedicadas para actions e surfaces](#4-regras-dedicadas-para-actions-e-surfaces) |
| Entender escopo de coleção vs. item e ordem de avaliação | [5. Coleção vs. item](#5-coleção-vs-item) |
| Publicar motivos seguros sem vazar infraestrutura interna | [6. Códigos de motivo, metadata pública e consumo real](#6-códigos-de-motivo-metadata-pública-e-consumo-real-por-ui-cockpit-e-ia) |
| Evitar consultas N+1 e integrar com `SecurityFilterChain` | [7. Performance (evitando N+1)](#7-evitando-n1) e [9. Matchers de segurança](#9-matchers-de-segurança-para-consultas-post-vs-jobs-assíncronos) |
| Conferir critérios objetivos antes de liberar um recurso | [10. Checklist de aceite](#10-checklist-de-aceite-para-hosts) |

Os termos em inglês usados aqui estão no [Glossário](#glossário).

## 1. Regra canônica por eixo

Em aplicações corporativas, uma operação pode estar indisponível por quatro
motivos bem diferentes: o usuário não tem autoridade, a janela operacional está
fechada, o estado atual do registro bloqueia a ação ou uma política externa
(IAM, regra regulatória ou sistema legado) negou o acesso.

Plugar cada regra na fronteira certa evita que o frontend precise duplicar
lógica de negócio e garante que `/capabilities`, `/actions`, `/surfaces` e
`_links` digam sempre a mesma coisa:

| Necessidade | Fonte canônica | Exemplos |
| --- | --- | --- |
| Disponibilidade de operação canônica | `ResourceOperationAvailabilityRule` (recomendada, composta via `CompositeResourceOperationAvailabilityEvaluator`) ou `ResourceOperationAvailabilityProvider` | `create`, `edit`, `delete`, `duplicate-draft`, `all`, `filter`, `cursor`, `options`, `optionSources`, `stats*`, `export` |
| Disponibilidade de comando de negócio | `ActionAvailabilityRule` (ou snapshot via `toResourceStateSnapshot`) | `approve`, `reject`, `bulk-approve` |
| Disponibilidade de experiência UI | `SurfaceAvailabilityRule` (ou snapshot via `toResourceStateSnapshot`) | `profile`, `detail`, `wizard`, `related-list` |
| Estado e overrides compartilhados do item | `toResourceStateSnapshot(E entity)` / `ResourceStateSnapshotProvider` | `ACTIVE`, `INACTIVE`, `LOCKED`, `CLOSED` |
| Extração customizada de tenant/principal/authorities | `ActionAvailabilityContextResolver` e `SurfaceAvailabilityContextResolver` *(opcional)* | integração com headers ou principal próprio |
| Retrato agregado para runtime e IA | `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities` | operações, actions, surfaces, export, bulk e stats atuais |

Não crie services locais como segunda fonte de permissão pública. Se o host
precisa consultar um guard privado, encapsule-o atrás da SPI correta e publique
apenas uma `AvailabilityDecision` segura (`allowed`, `reason`, `metadata`).

## 2. Operações canônicas de recurso

Prefira registrar uma ou mais **`ResourceOperationAvailabilityRule`** (que o
starter compõe automaticamente em ordem `@Order` via
`CompositeResourceOperationAvailabilityEvaluator`, com semântica *AND* /
*deny-wins*) quando a pergunta for:

- o recurso pode criar novos registros agora?
- este item específico pode ser editado, excluído ou gerar um rascunho
  (`duplicate-draft`) agora?
- a coleção pode exportar ou calcular estatísticas agora?
- o usuário pode consultar dados nominais (`filter`/`cursor`) sem receber
  implicitamente acesso analítico agregado (`stats*`)?

> **Atenção — `ResourceOperationAvailabilityRule` vs. `ResourceOperationAvailabilityProvider` (especialmente com `praxis-authz-starter`):**
> - No `praxis-metadata-starter`, registrar um bean próprio de
>   `ResourceOperationAvailabilityProvider` desativa a auto-configuração de
>   `CompositeResourceOperationAvailabilityEvaluator`
>   (`@ConditionalOnMissingBean`), ignorando quaisquer beans de
>   `ResourceOperationAvailabilityRule`.
> - Em hosts com **`praxis-authz-starter`**, `PraxisAuthzHostBridgeAutoConfiguration`
>   já registra `AuthzResourceOperationAvailabilityProvider`,
>   `AuthzResourceOperationAvailabilityRule` (`@Order(HIGHEST_PRECEDENCE + 300)`)
>   e um `@Primary CompositeResourceOperationAvailabilityEvaluator`. Declarar um
>   `ResourceOperationAvailabilityProvider` customizado nesse cenário gera
>   `NoUniqueBeanDefinitionException` no startup — ou, se marcado com `@Primary`,
>   **ignora silenciosamente a avaliação OPA** em `/capabilities.operations`,
>   `duplicate-draft` e `_links`, mantendo OPA ativo apenas em surfaces/actions
>   (*split-brain*). **Com `praxis-authz-starter`, implemente sempre
>   `ResourceOperationAvailabilityRule`.**

O provider/regra recebe um `ResourceOperationAvailabilityContext` com:

- `resourceKey` e `resourcePath`;
- `operationId` e `scope` (`COLLECTION` ou `ITEM`);
- `resourceId`, quando a avaliação for de item;
- `resourceState` (`ResourceStateSnapshot`), quando houver snapshot resolvido;
- `metadata` pública do contexto — incluindo `preferredMethod`, `preferredRel`
  e `supported` quando a operação vier do snapshot canônico.

Essas chaves estruturais permitem alinhar disponibilidade a classes de operação
(por exemplo, exigir autenticação para `POST`, `PUT`, `PATCH` e `DELETE`) sem
inferir comportamento por nome de rota nem manter um catálogo paralelo no host.

### IDs estáveis avaliados pelo provider

- **Ciclo de vida e mutações básicas:** `create`, `view`, `edit`, `delete`,
  `duplicate-draft`
- **Leitura, filtros e seleção:** `all`, `byId`, `filter`, `cursor`, `options`,
  `optionSources`
- **Exportação e estatísticas:** `export`, `statsGroupBy`, `statsTimeSeries`,
  `statsDistribution`, `statsComparison`, `statsInference`, `statsAnomalies`,
  `statsSimulation`, `statsCounterfactual`

O `scope` pertence à operação: mesmo dentro de um snapshot de item
(`GET /{resource}/{id}/capabilities`), uma operação de consulta ou estatística
de coleção continua com `scope = COLLECTION` e não recebe `resourceId` nem
`resourceState`.

Dois comportamentos automáticos importantes do
`ResourceOperationAvailabilityEvaluator`:

- **Fail-closed em exceções:** se o provider ou o `ResourceStateSnapshotProvider`
  lançar uma `RuntimeException`, o avaliador captura a falha e retorna
  `AvailabilityDecision.deny("availability-provider-error", Map.of("operationId", id))`
  (nunca libera a operação por erro).
- **Cadeia de pré-requisitos de `duplicate-draft`:** antes de consultar o
  estado do item, o avaliador exige `create` em coleção; depois exige
  `resourceId` (`resource-context-required`), `view` no item e `duplicate-draft`
  no item, negando com `duplicate-draft-unavailable` se qualquer etapa falhar.

> **Fronteira com segurança:** `canonicalOperations` responde apenas se a
> operação faz parte do contrato estrutural do recurso. A decisão atual fica em
> `operations.{operationId}.availability`, e **nenhum dos dois substitui o
> enforcement executável** no `SecurityFilterChain` e na camada de serviço.

O provider pode encapsular política privada, motor legado, IAM, agenda, tenant,
sessão ou regra regulatória — mas nunca deve expor nomes internos de package,
SQL, `ROWID`, usuário técnico, locators ou detalhes de banco na decisão
pública.

## 3. Atalho declarativo via `toResourceStateSnapshot`

Antes de criar classes `@Configuration` ou beans dedicados de
`ActionAvailabilityRule` / `SurfaceAvailabilityRule` para cada recurso,
prefira sobrescrever `toResourceStateSnapshot(E entity)` diretamente no
`Service` do recurso (herdado de `AbstractBaseQueryResourceService`) e usar o
builder fluente `ResourceStateSnapshot.builder(state)`:

```java
@Override
protected Optional<ResourceStateSnapshot> toResourceStateSnapshot(FolhaPagamento entity) {
    boolean emRevisao = "EM_REVISAO".equals(entity.getSituacao());
    boolean fechada = "FECHADA".equals(entity.getSituacao());

    return Optional.of(ResourceStateSnapshot.builder(entity.getSituacao())
            .action("aprovar", emRevisao, "Somente folhas em revisão podem ser aprovadas.")
            .actionLegalBasis("aprovar", "LGPD:ART_7_II")
            .surfaceAllowed("agenda-pagamento", !fechada)
            .surfaceReason("agenda-pagamento", "Folha fechada não permite reagendamento.")
            .operationAllowed("delete", !fechada)
            .metadata("operation.delete.reason", "Folha fechada não pode ser excluída.")
            .metadata("resource.legalPurpose", "payroll_and_tax_compliance")
            .build());
}
```

O `DefaultResourceAvailabilityService` reconhece nativamente essas chaves em
`ResourceStateSnapshot.metadata()`:

- **Actions (`@WorkflowAction`):** `action.<id>.allowed` (`Boolean`),
  `action.<id>.reason`, `action.<id>.legalBasis`, `action.<id>.legalPurpose`,
  `action.<id>.customTitle`, `action.<id>.blockedByRule`;
- **Surfaces (`@UiSurface`):** `surface.<id>.allowed`, `surface.<id>.reason`,
  `surface.<id>.legalBasis`, `surface.<id>.legalPurpose`,
  `surface.<id>.customTitle`, `surface.<id>.blockedByRule`;
- **Operações de ciclo de vida do item (`edit`, `delete`, `duplicate-draft`):**
  `operation.<id>.allowed`, `operation.<id>.reason`,
  `operation.<id>.blockedByRule`;
- **Defaults do recurso:** `resource.legalBasis` e `resource.legalPurpose`,
  aplicados com precedência determinística:
  `action.<id>.legalBasis` → `@WorkflowAction.legalBasisRef` → `resource.legalBasis`
  (e equivalente para `surface` e `legalPurpose`).

Essas decisões são aplicadas automaticamente em
`GET /{resource}/{id}/capabilities`, nos catálogos contextuais (`/actions`,
`/surfaces`) e nos `_links` HATEOAS.

> **Cuidado com `ResourceStateSnapshotProvider` customizado:** a auto-configuração
> do starter registra `ResourceServiceDelegatingStateSnapshotProvider` (que
> chama `toResourceStateSnapshot(E entity)` nos services) sob
> `@ConditionalOnMissingBean(ResourceStateSnapshotProvider.class)`. Se o host
> registrar um bean próprio de `ResourceStateSnapshotProvider`, ele substitui
> esse delegador padrão — e os overrides de `toResourceStateSnapshot` só serão
> chamados se o provider do host delegar explicitamente para eles.

### Comportamento fail-closed com `allowedStates`

Quando `@WorkflowAction` ou `@UiSurface` declara `allowedStates`:

- Se o `resourceState` não puder ser resolvido (snapshot ausente ou `state`
  vazio), `AllowedStatesActionAvailabilityRule` e
  `AllowedStatesSurfaceAvailabilityRule` negam em modo **fail-closed** com o
  motivo `resource-state-unavailable`.
- Se o estado atual não estiver na lista permitida, negam com
  `disallowedStateReason` (quando declarado em `@WorkflowAction`) ou com o
  código padrão `resource-state-blocked`.

Reserve beans separados de `ActionAvailabilityRule`, `SurfaceAvailabilityRule`,
`ResourceOperationAvailabilityProvider` ou `ResourceOperationAvailabilityRule`
para políticas **transversais** ou que dependam de sistemas externos ao service
do recurso.

## 4. Regras dedicadas para actions e surfaces

### Workflow actions (`ActionAvailabilityRule`)

Use `ActionAvailabilityRule` para regras transversais aplicadas a comandos
declarados com `@WorkflowAction` (como `approve`, `reject`, `bulk-approve` ou
`cancel`) quando `allowedStates`, `requiredAuthorities` e
`toResourceStateSnapshot` não forem suficientes.

Não transforme uma operação básica de persistência (`POST /`, `PUT /{id}`,
`DELETE /{id}`) em `@WorkflowAction` por causa do verbo HTTP; o critério é a
intenção de negócio (consulte o
[Guia 04](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)).

### Surfaces (`SurfaceAvailabilityRule`)

Use `SurfaceAvailabilityRule` para regras transversais aplicadas a experiências
de UI declaradas com `@UiSurface` (formulário parcial `profile`, detalhe
`detail`, wizard de item, coleção relacionada ou visão analítica). A surface
continua apontando para `/schemas/filtered` e nunca cria payload nem esquema de
autorização paralelo.

### Descoberta estrutural de pontos de decisão

Para hosts e ferramentas que derivam pontos de decisão diretamente dos
metadados do starter, `ResourceDecisionPointCatalogService`
(`deriveForController` e `deriveForResource`, apoiado por
`DtoMetadataFactCatalogEnricher`) introspeciona automaticamente `@ApiResource`,
handlers MVC, `@WorkflowAction`, `@UiSurface`, `@BulkOperation`,
`@DomainGovernance` e `@DomainLineage`, publicando
`ResourceDecisionPointDescriptor` sem exigir registro manual por recurso.
*(Observação: quando `praxis-authz-starter` está instalado, ele usa seu próprio
`SemanticDecisionPointCatalogService` para catalogar pontos de decisão no PAP /
Policy Studio.)*

Os 15 valores atuais de `DecisionPointKind` no starter são: `RESOURCE_QUERY`,
`RESOURCE_CREATE`, `RESOURCE_UPDATE`, `RESOURCE_DELETE`, `WORKFLOW_ACTION`,
`SURFACE_AVAILABILITY`, `BULK_OPERATION`, `FIELD_PROJECTION`, `FIELD_WRITE`,
`COLLECTION_EXPORT`, `AI_TOOL_EXECUTION`, `STATISTICAL_INFERENCE`,
`ANOMALY_SCAN`, `STOCHASTIC_SIMULATION` e `COUNTERFACTUAL_SEARCH`.

## 5. Coleção vs. item

- **Collection capabilities** (`GET /{resource}/capabilities`,
  `GET /{resource}/actions`) respondem *"o que existe ou está disponível para a
  coleção agora"*.
- **Item capabilities** (`GET /{resource}/{id}/capabilities`,
  `GET /{resource}/{id}/actions`, `GET /{resource}/{id}/surfaces`) respondem
  *"o que este registro específico pode fazer agora"*.

Regras importantes:

- `GET /{resource}/capabilities` **não** substitui
  `GET /{resource}/{id}/capabilities` quando a decisão depende do estado do
  item.
- `/schemas/actions` e `/schemas/surfaces` são catálogos de **descoberta** (sem
  `resourceId`). Para decisão real de um registro, use os endpoints item-level.
- Quando uma action ou surface de `scope = ITEM` é consultada sem `resourceId`
  e aparece com `reason = "resource-context-required"`, significa que ela existe
  no contrato, mas precisa de um `resourceId` para ser avaliada.
- **Ordem real das regras no `OpenApiUiSchemaAutoConfiguration`:**
  - **Surfaces:** `RequiredAuthoritiesSurfaceAvailabilityRule` (`@Order(0)`)
    roda **antes** de `ContextualSurfaceAvailabilityRule` (`@Order(100)`) e
    `AllowedStatesSurfaceAvailabilityRule` (`@Order(200)`). Por isso, uma
    surface `ITEM` sem `resourceId` retorna `missing-authority` para um
    principal inelegível e `resource-context-required` somente depois que as
    authorities exigidas passam.
  - **Actions:** `ContextualActionAvailabilityRule` (`@Order(0)`) roda
    **antes** de `RequiredAuthoritiesActionAvailabilityRule` (`@Order(100)`) e
    `AllowedStatesActionAvailabilityRule` (`@Order(200)`). Por isso, uma action
    `ITEM` consultada sem `resourceId` retorna `resource-context-required`
    primeiro (curto-circuitando no `DefaultActionAvailabilityEvaluator`).

## 6. Códigos de motivo, metadata pública e consumo real por UI, Cockpit e IA

É importante distinguir o que os runtimes leem **hoje** de forma ativa do que
serve para auditoria e diagnóstico:

### `allowed` e `reason` (consumidos ativamente pelos runtimes)

- **`praxis-ui-angular`** lê `availability.allowed` e `availability.reason`.
  O catálogo i18n (`resource-discovery.i18n.ts`) traduz nativamente os códigos
  canônicos `authentication-required`, `resource-state-blocked`,
  `resource-state-unavailable`, `resource-state-not-found`,
  `resource-state-not-applicable`, `resource-state-not-evaluated`,
  `missing-authority`, `resource-context-required`, `resource-not-found`,
  `operation-not-supported`, `operation-unavailable`,
  `operation-availability-unconfigured`, `duplicate-draft-unavailable` e
  `forbidden`. Códigos desconhecidos em `kebab-case`/`UPPER_SNAKE` caem em uma
  mensagem genérica — portanto, use um código canônico acima ou um texto humano
  curto e seguro (como `disallowedStateReason` em `@WorkflowAction`).
- **`praxis-config-starter`** lê `availability.allowed` e `availability.reason`
  nos agentes e verificadores, além de duas chaves específicas de
  `availability.metadata`: `denialCategory` (ex.: `"RESOURCE_STATE_UNAVAILABLE"`,
  emitida pelo `praxis-authz-starter`) e `accessClass` (no verificador de
  preview de stats).
- **Cockpit estático do starter (`cockpit.js`)** lê apenas
  `surface.availability?.allowed === false` e
  `action.availability?.allowed === false` para destacar itens restritos.

### `AvailabilityDecision.metadata` (auditoria e observabilidade)

Use `AvailabilityDecision.metadata` para enriquecer logs, inspeção HTTP,
verificadores e consumidores próprios sem vazar a política privada. Hoje,
`praxis-ui-angular` e `cockpit.js` **não renderizam** essas chaves
automaticamente na interface — não coloque ali a única explicação destinada ao
usuário final (coloque-a em `reason` ou `disallowedStateReason`).

**Chaves recomendadas para observabilidade e diagnóstico:**

- `policy`: identificador público e estável da política (ex.: `employee-operation-policy`)
- `publicReason`: explicação estruturada para auditoria ou clientes customizados
- `blockedOperation`: operação canônica bloqueada
- `contextual`: `true` quando a decisão depende de contexto ou item
- `resourceState`: estado público do recurso, quando seguro
- `requiredAuthorities` / `missingAuthorities`: authorities públicas quando já
  fizerem parte do contrato
- `allowedStates`: estados públicos aceitos quando declarados na annotation
- `denialCategory` / `accessClass`: quando aplicáveis a integrações com
  `praxis-authz-starter` e verificadores de analytics

**Nunca publique na metadata:**

- SQL, nome de package, procedure ou stack trace;
- nomes de motores legados, bancos proprietários, `ROWID`, locators internos ou
  guards privados;
- identificadores internos de tenant, usuário técnico, sessão ou empresa que
  não façam parte do contrato público;
- mensagens cruas de exceções internas.

### Como interpretar os sinais reais no contrato HTTP

| Sinal publicado no payload | Significado |
| --- | --- |
| `supported = false` ou `reason = "operation-not-supported"` | A operação não existe ou não está habilitada estruturalmente no recurso |
| `supported = true` e `availability.allowed = false` | Existe no contrato, mas está negada no contexto atual (ver `availability.reason`) |
| `scope = "COLLECTION"` | Decisão avaliada em nível de coleção, sem `resourceId` |
| `scope = "ITEM"` com `resourceId` resolvido | Decisão avaliada para um registro concreto |
| `scope = "ITEM"` com `reason = "resource-context-required"` | A action/surface/operação existe, mas a consulta sem `resourceId` não tem contexto de item suficiente |

Ao investigar ou explicar uma negativa, leia primeiro `availability.reason` (e
eventual `disallowedStateReason`) e aponte a superfície canônica
correspondente:

- operação de recurso → `/capabilities` (`operations`)
- workflow → `/actions`, `/{id}/actions` ou `/capabilities` (`actions`)
- experiência de UI → `/surfaces`, `/{id}/surfaces` ou `/capabilities` (`surfaces`)
- schema estrutural → `/schemas/filtered`

## 7. Evitando N+1

Quando a disponibilidade de operações, surfaces e actions depende do mesmo
estado do item, o starter compartilha o `ResourceStateSnapshot` dentro do
escopo da requisição (`ResourceStateSnapshotScope`) para que o registro seja
carregado uma única vez por fluxo contextual.

Boas práticas:

- Prefira `toResourceStateSnapshot(E entity)` ou um
  `ResourceStateSnapshotProvider` por recurso que carregue apenas estado
  público e metadata mínima.
- Regras (`ActionAvailabilityRule`, `SurfaceAvailabilityRule`,
  `ResourceOperationAvailabilityRule`) devem ler o snapshot recebido no
  contexto em vez de consultar o repository novamente.
- Providers que consultam sistemas externos devem fazer cache ou carregamento
  em lote no host quando avaliados sobre coleções.
- Evite iniciar projeções de discovery dentro de uma `@Transactional` ativa
  quando o ciclo de vida governado de OpenAPI/bulk estiver instalado —
  `ResourceOperationAvailabilityEvaluator` exige iniciar a projeção fora de
  transações operacionais para não invocar políticas do host sob lock de
  leitura de schema.
- Inclua testes de host sobre uma coleção com vários itens para detectar
  regressões de N+1.

## 8. Exemplo de referência neutro no starter

A suíte E2E do próprio starter demonstra esse padrão completo sem depender de
nenhum sistema legado externo:

- Em `E2eFixtureAvailabilitySupport`: `EmployeeSurfaceStateSnapshotProvider`
  publica o estado público do funcionário e
  `EmployeeResourceOperationAvailabilityProvider` bloqueia `delete` quando o
  funcionário está em `LEAVE`.
- `@WorkflowAction(id = "approve")` exige estado `INACTIVE`; `@UiSurface(id = "profile")`
  exige estado `ACTIVE`.
- `CapabilityConsistencyE2ETest` prova que `/capabilities` e `_links` concordam
  para a operação negada.
- `ActionCatalogE2ETest`, `SurfaceCatalogE2ETest` e `HypermediaDiscoveryE2ETest`
  provam que actions e surfaces publicam a mesma disponibilidade nos endpoints
  dedicados e no snapshot agregado.

Em um host corporativo, motores legados, IAM ou regras regulatórias ficam
totalmente encapsulados atrás da SPI — nenhum detalhe interno vaza para o
contrato público do Praxis.

## 9. Matchers de segurança para consultas POST vs. jobs assíncronos

No Spring Security 6.5+, o `PathPatternParser` rejeita curingas `/**/` no meio
do path (como `/**/filter`). Para configurar CSRF e autorização no
`SecurityFilterChain` sem capturar mutações por engano, use os matchers prontos
de `PraxisMetadataRequestMatchers` (profundidade padrão de 1 a 3 segmentos de
recurso sob `/api`, ajustável via `rootPrefix` e `maxResourceDepth`):

- **`PraxisMetadataRequestMatchers.readOnlyPostPatterns(...)`**: cobre rotas
  `POST` somente leitura (`/filter`, `/filter/cursor`, `/locate`, `/export`,
  `/stats/group-by`, `/stats/timeseries`, `/stats/distribution`,
  `/stats/comparison`, `/stats/inference`, `/stats/anomalies`,
  `/stats/simulation`, `/stats/counterfactual`, `/stats/recipes/*`,
  `/options/filter`, `/option-sources/*/options/filter`,
  `/option-sources/*/options/by-ids`), sem jamais englobar comandos nem
  confirmações de bulk.
- **`PraxisMetadataRequestMatchers.intelligenceJobPostPatterns(...)`**: cobre
  exclusivamente as rotas `POST` *stateful* de submissão de jobs assíncronos
  (`/stats/simulation/jobs` e `/stats/counterfactual/jobs`), mantendo CSRF e
  autorização de criação explícitas.
- **`PraxisMetadataRequestMatchers.intelligenceJobPollAndCancelPatterns(...)`**:
  cobre consulta (`GET /api/praxis/intelligence/jobs/*`) e cancelamento
  (`POST`/`DELETE /api/praxis/intelligence/jobs/*/cancel`).

## 10. Checklist de aceite para hosts

Antes de liberar um recurso para consumo por UI e assistentes de IA, verifique:

1. `_links` e `/capabilities` (`operations`) concordam para `create`, `edit`,
   `delete`, `duplicate-draft`, `all`, `filter`, `cursor` e `export`?
2. Consultas e estatísticas protegidas têm ao menos um teste `allow` e um teste
   `deny` por principal?
3. `canonicalOperations = true` nunca é interpretado como autorização?
4. `/actions` (e `/{id}/actions`) concorda com `capabilities.actions` no mesmo
   contexto?
5. `/surfaces` (e `/{id}/surfaces`) concorda com `capabilities.surfaces` no
   mesmo contexto?
6. A disponibilidade de item foi testada com ao menos um cenário `allow` e um
   `deny`?
7. Todas as negativas usam apenas metadata pública segura (sem SQL, stack
   trace, nomes internos ou dados privados)?
8. Quando um provider ou serviço externo falha, operações protegidas respondem
   em modo **fail-closed** (`AvailabilityDecision.deny(...)` no provider e
   bloqueio efetivo no endpoint)?
9. Collection capabilities nunca substituem item capabilities quando a regra
   depende do registro?
10. Os testes do host validam o contrato sem acoplar detalhes privados à
    semântica pública?

## Glossário

| Termo | Significado neste guia |
| --- | --- |
| Availability (disponibilidade) | Decisão contextual sobre o que está permitido agora para o usuário e registro atuais |
| `AvailabilityDecision` | Record publicado pelo starter com `allowed`, `reason` e `metadata` pública |
| Enforcement | Validação obrigatória executada no backend ao processar a requisição HTTP |
| Fail-closed | Política de negar acesso/execução quando falta contexto, estado ou resposta de um guard |
| N+1 | Problema de desempenho ao consultar o banco repetidamente para cada item ou regra avaliada |
| `ResourceStateSnapshot` | Retrato compartilhado do estado e overrides contextuais de um registro dentro de uma requisição |
| SPI | *Service Provider Interface*: ponto de extensão que o host implementa para plugar regras próprias |

## Relação com os demais guias

- Use o [Guia 04](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
  para decidir a camada certa (`resource`, `@ResourceIntent`, `@UiSurface`,
  `@WorkflowAction` ou `capability`).
- Use o [Guia 06](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md) para
  redigir textos claros e precisos nas annotations e mensagens de indisponibilidade.
- Use este guia de **Disponibilidade Contextual Corporativa** para plugar
  regras dinâmicas de permissão, estado e políticas corporativas atrás das SPIs
  canônicas.
