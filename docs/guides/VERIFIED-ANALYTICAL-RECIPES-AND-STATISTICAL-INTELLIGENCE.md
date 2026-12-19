# Receitas Analíticas Verificadas e Endpoints de Inteligência Estatística

Este guia descreve como declarar e operar **receitas analíticas verificadas** (`@VerifiedAnalyticalRecipe`) e os endpoints determinísticos e poliglotas da **Praxis Intelligence Platform (`praxis.intelligence/v1`)** sobre recursos metadata-driven baseados em `AbstractResourceQueryController`.

> **Escopo:** Todos os exemplos deste guia usam recursos corporativos neutros (por exemplo `workforce.assignments` e `/api/workforce/assignments`) compatíveis com `StatsFieldRegistry`, `ResourceFilterAccessScope` e consumidores `@praxisui/charts` / `@praxisui/ai`. Para a visão completa de todos os 7 planos da plataforma, consulte [Ecossistema Praxis Platform — Arquitetura Completa e Extensão de Inteligência Estatística](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md).

## Arquitetura da Extensão Poliglota (`praxis.intelligence/v1`)

Os recursos expostos pelo **`praxis-metadata-starter`** integram três componentes dedicados quando a inteligência estatística *opt-in* é habilitada (`praxis.intelligence.enabled=true` e `StatsSupportMode.AUTO` / `ENABLED`):

```mermaid
flowchart LR
    host["praxis-metadata-starter\nAbstractResourceQueryController (/stats/*)"] -->|"1. TabularFrameSource + Allowlist"| starter["praxis-intelligence-starter (JVM)\nHMAC-SHA256 + ndjson+gzip + SHA-256"]
    starter <-->|"2. 11 JSON Schemas (praxis.intelligence/v1)"| python["praxis-intelligence-python (Stateless)\nPolars, NumPy, SciPy, Statsmodels, QMC"]
    starter -->|"3. BigDecimal Anchor Revalidation"| anchors["TwoLayerStochasticSimulationService"]
    starter -->|"4. Gate Contrafactual Fail-Closed"| rules["praxis-rules-engine + RuleValidatedCounterfactualService"]
```

- **Zero PII e Integridade (`praxis-intelligence-starter`):** pseudonimização efêmera `HMAC-SHA256` de 256 bits por requisição (chave descartada em memória no `finally`), streaming `ndjson+gzip` em memória constante apenas das colunas de allowlist, verificação estrita do `dataSnapshotSha256` e supressão idempotente por *k*-anonimato (`KAnonymitySuppressionGuard`).
- **Taxonomia Epistêmica & Proveniência (`praxis-intelligence-contracts`):** todo resultado declara uma das 5 classes fechadas de `EpistemicKind` (`DETERMINISTIC_LAW`, `CALIBRATED_PROBABILITY`, `STOCHASTIC_SIMULATION`, `CAUSAL_HYPOTHESIS`, `OPTIMIZATION_RESULT`), `AnalyticalProvenance` (`dataSnapshotSha256`, `assumptionsSha256`, `dependencyLockSha256`, `seed`, `modelCardId`) e `ModelCardDescriptor`.
- **Contrafactuais Somente com Aprovação por Regras (`praxis-rules-engine`):** candidatos emitidos pelo otimizador Python nascem como `CANDIDATE_UNVERIFIED` e só se tornam visíveis à UI ou ao assistente (`praxis-config-starter`) após aprovação determinística como `VALIDATED_BY_RULES_ENGINE`.

---

## 1. Receitas Analíticas Verificadas (`@VerifiedAnalyticalRecipe`)

A anotação `@VerifiedAnalyticalRecipe` (repetível via `@VerifiedAnalyticalRecipes`) ancora indicadores analíticos governados diretamente no código do recurso, evitando que clientes ou agentes de IA precisem inferir métricas, campos ou critérios obrigatórios de negócio.

### Principais atributos

| Atributo | Finalidade |
| --- | --- |
| `id` / `title` / `description` / `intent` | Identificador estável (`kebab-case`), título curto e intenção de negócio usada em catálogos e IA. |
| `operation` | Família estatística: `AnalyticsOperation.GROUP_BY`, `TIMESERIES`, `DISTRIBUTION` ou `COMPARISON`. (`INFERENCE` e `ANOMALIES` não são executadas como receita via `/stats/recipes/{recipeId}`). |
| `field` / `dimensions` / `metric` / `metricField` / `metricAlias` | Campos canônicos registrados no `StatsFieldRegistry` do recurso e operação de agregação (`COUNT`, `DISTINCT_COUNT`, `SUM`, `AVG`, `MIN`, `MAX`, etc.). |
| `lockedCriteria` | Critérios de filtro (`@FilterCriterion`) aplicados **incondicionalmente no servidor por último** durante a compilação da consulta; nem clientes HTTP nem agentes de IA podem removê-los ou ampliá-los. |
| `adjustableParams` | Parâmetros limitados (`@AnalyticalRecipeParameter`) que o chamador pode enviar na execução (`parameters`), sujeitos à allowlist de `name`, `filterField`, `dataType`, `required`, `defaultValue`, `allowedValues`, `minValue` e `maxValue`. |
| `governanceTier` / `version` / `domainTags` | Nível de certificação (`AnalyticalRecipeGovernanceTier`: `CERTIFIED`, `OPERATIONAL`, `EXPLORATORY`), versão semântica e tags incluídas no digest determinístico. |
| `preferredChartType` / `kpiHint` | Dica visual preferencial (`"donut"`, `"bar"`, `"sunburst"`, `"treemap"`, `"sankey"`, `"chord"`, etc.) e metadados declarativos de KPI via `@AnalyticalRecipeKpiHint` (`polarity`, `unitSingular`, `unitPlural`, `suggestedDerivationKind`, `suggestedVisualizationKind`, `referenceTarget`, `suggestedThresholds` com `@AnalyticalRecipeKpiThreshold(min, max, value, tone, label, operator)`). |

Exemplo neutro de declaração em controller:

```java
@VerifiedAnalyticalRecipe(
    id = "active-headcount-by-department",
    title = "Quadro ativo por unidade",
    description = "Distribui o efetivo ativo por unidade organizacional com filtro travado para status ACTIVE.",
    intent = "headcount ativo por departamento",
    operation = AnalyticsOperation.GROUP_BY,
    field = "departmentName",
    metric = StatsMetric.COUNT,
    orderBy = StatsBucketOrder.VALUE_DESC,
    limit = 12,
    governanceTier = AnalyticalRecipeGovernanceTier.CERTIFIED,
    lockedCriteria = {
        @FilterCriterion(field = "status", values = { "ACTIVE" })
    },
    adjustableParams = {
        @AnalyticalRecipeParameter(
            name = "limit",
            dataType = "integer",
            defaultValue = "12",
            minValue = "1",
            maxValue = "50",
            description = "Quantidade máxima de unidades exibidas."
        )
    },
    version = "1.0.0"
)
```

Para receitas geradas programaticamente fora do controller (por exemplo a partir de catálogos configuráveis do host), registre um bean que implemente `VerifiedAnalyticalRecipeProvider`.

---

## 2. Descoberta e Execução Fail-Closed (`/stats/recipes`)

`AbstractResourceQueryController` publica automaticamente as receitas descobertas em múltiplas superfícies:

- **OpenAPI / Schema (`x-ui.analytics.verifiedRecipes` e `/schemas/domain`):** expõe os metadados completos, parâmetros ajustáveis e indicadores de critérios travados.
- **HATEOAS (`stats-recipes`):** quando o recurso possui receitas anotadas ou via `VerifiedAnalyticalRecipeProvider`, o link `stats-recipes` aponta para `GET /{resource}/stats/recipes`.
- **`GET /{resource}/stats/recipes`:** retorna apenas as receitas cuja operação estatística subjacente (`statsGroupBy`, `statsTimeSeries`, `statsDistribution`, `statsComparison`) está disponível no escopo de availability atual e aprovada pelos beans `VerifiedAnalyticalRecipeAuthorizationFilter` ativos (por exemplo, `AuthzVerifiedAnalyticalRecipeAuthorizationFilter` quando o host utiliza `praxis-authz-starter`, ocultando receitas que referenciam campos negados por `FIELD_USE`).
- **`POST /{resource}/stats/recipes/{recipeId}`:** executa a receita selecionada em modo **fail-closed**, recebendo `VerifiedRecipeExecutionRequest(parameters, timezone)`:
  1. Verifica existência da receita (`404 Not Found` se desconhecida);
  2. Verifica availability da operação estatística (`assertCollectionOperationAvailable`) e governança da receita (`enforceVerifiedRecipeGovernance`);
  3. Compila os filtros no servidor combinando os `adjustableParams` validados e mesclando `lockedCriteria` por último; qualquer parâmetro não declarado, fora da faixa ou conflitando com critério travado retorna `400 Bad Request`;
  4. Retorna `VerifiedRecipeExecutionResponse` contendo exatamente um payload tipado (`groupBy`, `timeSeries`, `distribution` ou `comparison`) e o carimbo imutável `VerifiedRecipeProvenance` (`recipeId`, `title`, `resourceKey`, `version`, `governanceTier`, `provenanceDigest`, `operation`, `lockedFilters`, `appliedParameters`, `adjustableParamNames`, `endpointPath`).

---

## 3. Inferência Estatística e Varredura de Anomalias (`/stats/inference` e `/stats/anomalies`)

Por padrão *fail-closed*, `AbstractBaseQueryResourceService` publica `inference` e `anomaly` como **`StatsSupportMode.DISABLED`** (`501 Not Implemented` quando invocados). Para habilitar os endpoints em um recurso que já publica `StatsFieldRegistry` (e com `ResourceIntelligenceExecutor` configurado no host), o service deve sobrescrever canonicamente `getStatsSupportConfig()` (usando `StatsSupportConfig.builder()` com `.inference(StatsSupportMode.AUTO)` / `.anomaly(StatsSupportMode.AUTO)`, ou `StatsSupportConfig.disabledBuilder()` para opt-in granular por eixo — os getters legados individuais permanecem apenas por compatibilidade).

### Endpoints e contratos

| Operação | Endpoint HTTP | Request DTO | Verificação de Availability |
| --- | --- | --- | --- |
| Inferência por coortes | `POST /{resource}/stats/inference` | `InferenceStatsRequest<FD>` | `"statsInference"` (`403` quando indisponível, `501` quando desabilitado no recurso, `503` quando o motor externo/executor está indisponível) |
| Varredura de anomalias | `POST /{resource}/stats/anomalies` | `AnomalyScanStatsRequest<FD>` | `"statsAnomalies"` (`403` quando indisponível, `501` quando desabilitado, `503` quando o motor está indisponível) |

### Invariantes obrigatórios de segurança e rigor estatístico

1. **Escopo de acesso e filtro tipado (`FD`):** O filtro `request.filter()` passa pelo `ResourceFilterAccessScope` resolvido no servidor antes de extrair qualquer dado tabular. O parâmetro `datasetKey`, quando enviado, deve corresponder exatamente ao `resourceKey` canônico do recurso (`IllegalArgumentException` -> `400 Bad Request`).
2. **Piso de k-anonimato imposto pelo servidor:** Em `toInferenceRequest(canonicalResourceKey, effectiveMinBucketCount)` e `toAnomalyScanRequest(canonicalResourceKey, effectiveMinBucketCount)`, o limiar mínimo de k-anonimato por coorte nunca pode ser reduzido abaixo do piso governado pelo servidor. Grupos menores são suprimidos (`suppressedCellCount` / `suppressionStatus`).
3. **Parâmetros padronizados:**
   - **`InferenceStatsRequest<FD>`:** `filter`, `requestId`, `datasetKey`, `tests` (`List<InferenceTestKind>`), `groupByField`, `expectedField`, `observedField`, `residualField`, `variableOrRetroactiveEligible`, `alpha` (padrão `0.05`), `materialityThreshold`, `minBucketCount`, `seed`, `asOfDate`.
   - **`AnomalyScanStatsRequest<FD>`:** `filter`, `requestId`, `datasetKey`, `methods` (`Set<AnomalyMethod>`), `columnMapping` (`AnomalyColumnMapping.canonical()` quando omitido), `alpha` (`0.05` para controle BH FDR), `materialityThreshold`, `madThreshold` (`3.5` para escore robusto MAD), `minCohortSize` (`15`), `minGroupSize` (`20`), `enableBenford` (habilitado automaticamente quando omitido e `methods` contém `NIGRINI_BENFORD`; `false` caso contrário), `minBenfordSamples` (`500`), `minBucketCount`, `maxFindings` (`200`), `seed`, `asOfDate`.
4. **Sem fallback fabricado:** Ausência de executor configurado falha fechado com `503 Service Unavailable` / estado `ENGINE_UNAVAILABLE`, preservando o limite de registros filtrados (`413 Payload Too Large` quando excedido).

---

## 4. Simulação Estocástica em Duas Camadas e Busca Contrafactual (`/stats/simulation` e `/stats/counterfactual`)

Por padrão *fail-closed*, `AbstractBaseQueryResourceService` também mantém `simulation` e `counterfactual` como **`StatsSupportMode.DISABLED`**. Recursos neutros (ex.: `workforce.budgets`) habilitam os fluxos síncrono e assíncrono via `getStatsSupportConfig()` (`StatsSupportConfig.builder().simulation(StatsSupportMode.AUTO).counterfactual(StatsSupportMode.AUTO).build()`) com os seguintes contratos:

| Operação | Endpoint HTTP | Request DTO | Orquestrador / Validador SPI |
| --- | --- | --- | --- |
| Simulação síncrona | `POST /{resource}/stats/simulation` | `StochasticSimulationStatsRequest<FD>` | `StochasticSimulationOrchestrator` + `AnchorScenarioRevalidator` (`toleranceRatio` padrão `0.02d`) |
| Submissão assíncrona de simulação | `POST /{resource}/stats/simulation/jobs` | `StochasticSimulationStatsRequest<FD>` | `StochasticSimulationOrchestrator#submitStochasticSimulationJob(...)` -> `202 Accepted` (`Location` + `_links`) |
| Busca contrafactual síncrona | `POST /{resource}/stats/counterfactual` | `CounterfactualStatsRequest<FD>` | `CounterfactualSearchOrchestrator` + `CounterfactualRuleValidator` |
| Submissão assíncrona contrafactual | `POST /{resource}/stats/counterfactual/jobs` | `CounterfactualStatsRequest<FD>` | `CounterfactualSearchOrchestrator#submitCounterfactualJob(...)` -> `202 Accepted` |

### Invariantes da camada de serviço e segurança

1. **`ResourceFilterAccessScope.Mode.DENIED` falha fechado com `403 Forbidden`** antes de derivar pontos ou iniciar orquestração.
2. **Derivação no servidor (`resolveSimulationModelPoints` / `resolveCounterfactualRequest`):** executa dentro de transação curta somente leitura (`resolveReadOnlyStatsTransactionTemplate()`) antes de chamadas remotas. Quando `resolveSimulationModelPoints` retorna lista vazia não nula, o serviço lança `INSUFFICIENT_SAMPLE_SIZE` (`422`) e nunca aceita fallback para `modelPoints` do cliente.
3. **Revalidação determinística (`0.02d` = 2%):** tanto na orquestração via `StochasticRevalidationPolicy` quanto na revalidação inline, qualquer célula suprimida por k-anonimato bloqueia revalidação exata (`K_ANONYMITY_SUPPRESSED`, `422`), âncoras não revalidadas são rejeitadas (`CONTRACT_VERSION_MISMATCH`, `503`), e `getFailOnAnchorDriftExceeded() == true` abre o circuito com `DRIFT_CIRCUIT_OPEN` (`409`).
4. **Endpoints stateful de jobs vs CSRF:** rotas `/stats/simulation/jobs` e `/stats/counterfactual/jobs` criam estado e pertencem a `PraxisMetadataRequestMatchers.intelligenceJobPostPatterns(...)` (e `/api/praxis/intelligence/jobs/*` em `intelligenceJobPollAndCancelPatterns(...)`), nunca misturadas em `readOnlyPostPatterns()`.

---

## 5. Agregações Hierárquicas e de Fluxo (`/stats/hierarchy` e `/stats/flow`)

Para visualizações de decomposição estrutural (`sunburst`, `treemap`) e de transição/origem-destino (`sankey`, `chord`), `AbstractResourceQueryController` publica dois endpoints analíticos single-resource **opt-in** (*fail-closed* como `StatsSupportMode.DISABLED` por padrão no `StatsSupportConfig` de 10 eixos):

| Operação | Endpoint HTTP | Request DTO | Modos (`effectiveMode()`) | Availability & Opt-in |
| --- | --- | --- | --- | --- |
| Hierarquia | `POST /{resource}/stats/hierarchy` | `HierarchyStatsRequest<FD>` | `HierarchyStatsMode.DIMENSIONS` (`dimensions[]` 2..N níveis) ou `HierarchyStatsMode.ADJACENCY` (`idField` + `parentField`, `rootKey`, `maxDepth`, `maxNodes`) | `"statsHierarchy"` + `StatsSupportConfig.builder().hierarchy(StatsSupportMode.AUTO)` |
| Fluxo | `POST /{resource}/stats/flow` | `FlowStatsRequest<FD>` | `FlowStatsMode.PAIR` (`sourceField` + `targetField`, `excludeSelfLoops`, `allowCycles`) ou `FlowStatsMode.STAGES` (`stages[]` sequenciais) | `"statsFlow"` + `StatsSupportConfig.builder().flow(StatsSupportMode.AUTO)` |

### Invariantes de segurança, projeção de rótulos e *k*-anonimato (SDC)

1. **Allowlist estrita no `StatsFieldRegistry` e `ResourceFilterAccessScope`:** todos os campos referenciados (`dimensions`, `idField`, `parentField`, `sourceField`, `targetField`, `stages` e métricas) são validados contra `StatsFieldRegistry` e executados sob o `ResourceFilterAccessScope` resolvido no servidor.
2. **Projeção determinística de rótulos em `ADJACENCY`:** quando o campo hierárquico publica uma coluna associada de rótulo, o suporte JPA projeta `MAX(label)` agrupado por nó pai/filho, evitando chaves técnicas cruas nos anéis de `sunburst` e blocos de `treemap`.
3. **Supressão *Statistical Disclosure Control* (SDC):**
   - Em **`/stats/hierarchy`**, aplica supressão *bottom-up* por `minBucketCount` (evitando vazamento de folhas pequenas por subtração contra o nó pai) e sinaliza `privacySuppressed` / `suppressedNodeCount` no payload.
   - Em **`/stats/flow`**, aplica supressão de arestas abaixo do piso de *k*-anonimato preservando conservação de fluxo e rejeitando ciclos quando `allowCycles = false` (padrão seguro para Sankey).
4. **Projeção de schema e segurança HTTP:** `/schemas/filtered` e `/schemas/domain` projetam `POST /{resource}/stats/hierarchy` e `POST /{resource}/stats/flow`, e `PraxisMetadataRequestMatchers.readOnlyPostPatterns()` já inclui ambos os sufixos para isenção CSRF limpa de consultas read-only.

## Referências

- [Conceito: Analytics, Explicabilidade e Inteligência Epistêmica](../concepts/analytics-explainability-and-epistemic-intelligence.md)
- [Ecossistema Praxis Platform — Arquitetura Completa e Extensão de Inteligência Estatística](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
