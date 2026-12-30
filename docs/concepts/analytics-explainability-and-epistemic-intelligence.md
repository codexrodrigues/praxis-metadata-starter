# Analytics Governado, Explicabilidade e Inteligência Estatística Epistêmica

## Definição

Em aplicações corporativas tradicionais, há um abismo entre "exibir um número na tabela", "montar um gráfico de dashboard" e "rodar análises estatísticas ou modelos preditivos". Na **Praxis Platform**, toda a jornada analítica é contínua, auditável e regida por um princípio inegociável: **nunca confundir fato normativo determinístico com probabilidade estatística, simulação estocástica ou recomendação de IA**.

---

## A Escada Analítica de 5 Degraus da Plataforma Praxis

```mermaid
flowchart LR
    d1["1. @MicroVisualization\nGráficos in-cell + @Threshold\n(emptyText vs fallbackText)"] --> d2["2. @CalculationMemory\nMemória de cálculo auditável\nem waterfall na gaveta 360°"]
    d2 --> d3["3. /stats/* & CollectionExport\nStatsFieldRegistry + @UiAnalytics\ncross-filter, k-anonimato e XLSX/CSV"]
    d3 --> d4["4. @VerifiedAnalyticalRecipe\nKPIs certificados com lockedCriteria\ne VerifiedRecipeProvenance"]
    d4 --> d5["5. praxis.intelligence/v1 (Opt-in)\nJava 21 ↔ Python Stateless\nInferência, Anomalias, QMC Sobol + BigDecimal,\nContrafactuais + Taxonomia Epistêmica"]
```

### Degrau 1 — Micro-Visualizações In-Cell (`@MicroVisualization` + `@Threshold`)
Campos quantitativos ou proporcionais reais em `ResponseDTO` declaram `@MicroVisualization` (`BULLET`, `RADIAL`, `HARVEY_BALL`, `STACKED_BAR`, `COMPARISON`, `DELTA`, `PROCESS_FLOW`, `LINE`, `AREA`, `COLUMN`) com bandas `@Threshold` estáticas ou relativas a meta. A especificação separa explicitamente **`emptyText`** (para ausência legítima de dado no domínio) de **`fallbackText`** (texto acessível seguro que nunca vaza valores mascarados).

### Degrau 2 — Memória de Cálculo Explicável (`@CalculationMemory` + `@CalculationTrail`)
Recursos com apurações auditáveis (remuneração, impostos, benefícios, tetos, progressões, SLAs) declaram `@CalculationMemory` (`@CalculationTrail` e `@CalculationStep`, incluindo trilhas de distribuição/quantis) no `ResponseDTO`. O starter publica `x-ui.calculationMemory` em `/schemas/filtered` (`schemaType=response`) e valida as expressões estaticamente, permitindo à UI abrir automaticamente a decomposição em *waterfall* na gaveta analítica.

### Degrau 3 — Agregações Governadas & Exportação (`StatsFieldRegistry` + `@UiAnalytics` + `CollectionExport`)
- **`/stats/{group-by,timeseries,distribution,comparison}`:** executam *pushdown* SQL governado por `StatsFieldRegistry` e `StatsSupportConfig` (em `AUTO` por padrão quando há campos registrados e `DISABLED` caso contrário), separando `key` e `label` de buckets, aplicando limites de `StatsProperties` e supressão por *k*-anonimato (`minBucketCount`), e expondo descoberta em `/stats/capabilities`.
- **`@UiAnalytics` (`@AnalyticsProjection`):** publica `x-ui.analytics` com *cross-filter* tipado (`keyFilterField`), abertura de registro 360° (`recordOpen` via `resourceKey + surfaceId`) e `governance.policyRefs`.
- **`POST /{resource}/export`:** exportação governada em `CSV`, `JSON` e `EXCEL` (5 escopos, síncrona com headers `X-Export-*` ou diferida `202 Accepted`), com allowlist derivada de `@DomainGovernance`, proteção contra *formula injection* e `CollectionExportFieldPresentation`.

### Degrau 4 — Receitas Analíticas Verificadas (`@VerifiedAnalyticalRecipe`)
`GET /{resource}/stats/recipes` e `POST /{resource}/stats/recipes/{recipeId}` publicam indicadores de negócio homologados no servidor com `lockedCriteria` invioláveis, `adjustableParams` restritos por allowlist e carimbo `VerifiedRecipeProvenance` — garantindo que painéis executivos e agentes de IA consultem métricas oficiais sem inventar agregações erradas.

### Degrau 5 — Praxis Intelligence Platform (`praxis.intelligence/v1`, *Opt-In Fail-Closed*)
Para decisões quantitativas avançadas, a plataforma conecta a JVM (`praxis-intelligence-contracts` + `praxis-intelligence-starter`) ao sidecar *stateless* `praxis-intelligence-python` (`Polars`, `NumPy`, `SciPy`, `Statsmodels`):

- **Minimização de dados e integridade criptográfica:** em inferência e anomalias, apenas colunas em allowlist (`TabularFrameSource.columns()`) fluem por streaming `ndjson+gzip`, com chaves de entidade pseudonimizadas por `HMAC-SHA256` (chave efêmera zerada ao final), e a JVM compara o `dataSnapshotSha256` devolvido com o hash do fluxo enviado. Simulação e busca contrafactual enviam agregados, premissas e alavancas. `KAnonymitySuppressionGuard` aplica supressão primária e complementar em inferência, anomalias e simulação.
- **4 motores analíticos:**
  1. **Inferência calibrada (`/stats/inference`):** 7 famílias de testes com ajuste Benjamini-Hochberg FDR por família.
  2. **Varredura de anomalias (`/stats/anomalies`):** 5 detectores robustos (incluindo MAD robusto, Grubbs ESD, Benford/Nigrini com guarda amostral e Empirical Bayes de Kleinman).
  3. **Simulação estocástica em 2 camadas (`/stats/simulation`):** surrogate vetorial QMC Sobol + correlação de postos por Iman-Conover em Python seguido de **revalidação determinística em `BigDecimal` na JVM** sobre cenários-âncora, quando o recurso fornece `AnchorScenarioRevalidator`. O desvio acima da tolerância marca a âncora como `REVALIDATED_DRIFT_EXCEEDED` e, se o disjuntor estiver habilitado (*opt-in*), interrompe a execução com `409 DRIFT_CIRCUIT_OPEN`.
  4. **Busca contrafactual validada por regras (`/stats/counterfactual`):** candidatos gerados em Python nascem rotulados como `CANDIDATE_UNVERIFIED` e só chegam ao cliente após filtragem no `praxis-rules-engine` (`VALIDATED_BY_RULES_ENGINE`), podendo originar propostas sujeitas a confirmação humana, com `FOUR_EYES` quando o risco (padrão: `CRITICAL`) ou a política publicada exigir.

---

## Taxonomia Epistêmica de 5 Classes (`EpistemicKind`)

Todo resultado da extensão `praxis.intelligence/v1` declara um `EpistemicKind` em `AnalyticalProvenance`, a partir do qual os consumidores derivam o `EpistemicEnvelope`. Os quatro motores emitem `CALIBRATED_PROBABILITY`, `STOCHASTIC_SIMULATION` e `OPTIMIZATION_RESULT`; as outras duas classes são usadas na rotulagem do agente operacional:

| Classe (`EpistemicKind`) | Natureza | Regra de Interpretação na UI e em Agentes |
| --- | --- | --- |
| **`DETERMINISTIC_LAW`** | Cálculo ou regra normativa exata (`BigDecimal` / DAG) | Fonte autoritativa; explica memória de cálculo passo a passo. |
| **`CALIBRATED_PROBABILITY`** | Teste estatístico ou detector com erro controlado (`qValueFdr`) | Exibe tamanho amostral e limite de confiança; não afirma causalidade. |
| **`STOCHASTIC_SIMULATION`** | Projeção probabilística de cenários (`P05`–`P95`, `CVaR95`) | Exibe semente, âncoras revalidadas e aviso contra *drift*. |
| **`CAUSAL_HYPOTHESIS`** | Hipótese exploratória sob premissas declaradas | Exige corroboração empírica e revisão humana antes de decisão. |
| **`OPTIMIZATION_RESULT`** | Recomendação contrafactual ou alocação sob restrições | Exige `VALIDATED_BY_RULES_ENGINE` e confirmação humana, com `FOUR_EYES` conforme risco ou política. |

---

## Referências Cruzadas

- [Ecossistema Praxis Platform — Arquitetura Completa & Inteligência Estatística](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
- [Receitas Analíticas Verificadas e Inteligência Estatística](../guides/VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md)
- [Exportação Canônica de Coleções](../guides/COLLECTION-EXPORT.md)
- [Ontologia de Domínio e Arquitetura AI-Native](ai-native-domain-ontology-and-grounding.md)
- Especificações: [`x-ui.chart` RFC](../spec/x-ui-chart-rfc.md) · [`x-ui.analytics` RFC](../spec/x-ui-analytics-rfc.md)
