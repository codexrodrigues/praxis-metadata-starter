# Ecossistema Praxis Platform — Arquitetura Completa e Extensão de Inteligência Estatística

> **Resumo para Arquitetos, Buscadores e IAs:** A **Praxis Platform** é uma plataforma corporativa *AI-native* semanticamente orientada em Java 21 / Spring Boot 3.5, Angular (`@praxisui/*`) e Python 3.12 (`Polars` / `NumPy` / `SciPy` / `Statsmodels`). O **`praxis-metadata-starter`** é sua fundação pública de contratos autodescritivos (*self-describing APIs*) — e integra um ecossistema modular completo com **motor determinístico de regras**, **autorização OPA/Rego + RLS/LGPD**, **plano de controle e agentes operacionais (MCP + A2UI)** e **extensão poliglota de Inteligência Estatística e Decisão Quantitativa (`praxis.intelligence/v1`)**.

**Demonstração ao vivo:** [Abrir o Praxis Cockpit](https://praxis-api-quickstart.onrender.com/praxis/cockpit) ·
**Portal Público:** [praxisui.dev](https://praxisui.dev/) ·
**Visão Arquitetural Base:** [architecture-overview.md](../architecture-overview.md) ·
**Índice para IAs:** [llms.txt](../llms.txt)

---

## 1. A Tese da Praxis Platform (*AI-Native* Determinística vs. "IA Colada ao Lado")

Em sistemas corporativos convencionais, tentar "adicionar IA" sobre APIs CRUD opacas gera quatro problemas crônicos:

1. **Fragmentação semântica e adivinhação de payload:** frontends e agentes de IA precisam duplicar tipos, máscaras, validações, combos relacionais, permissões e regras de negócio ou tentar adivinhar endpoints lendo código-fonte.
2. **Alucinação matemática e jurídica por LLMs:** modelos de linguagem são ótimos para orquestrar diálogo e interpretar intenções, mas não substituem testes de hipótese calibrados, cálculos financeiros em `BigDecimal` nem verificação determinística de conformidade legal.
3. **Vazamento de dados sensíveis (PII / LGPD):** serializar entidades ou tabelas diretamente para serviços analíticos ou prompts de LLM expõe nomes, documentos, salários e coortes pequenas sem pseudonimização nem *k*-anonimato.
4. **Mistura entre lei, probabilidade e recomendação:** telas e agentes apresentam estimativas heurísticas com a mesma aparência visual de cálculos legais exatos, sem taxonomia epistêmica, sem *Model Card* e sem aprovação humana rastreável.

A resposta da **Praxis Platform** é construir aplicações que já nascem **legíveis e operáveis por humanos, interfaces declarativas e agentes de IA desde o contrato do recurso**, apoiadas exclusivamente em padrões abertos de mercado: **OpenAPI 3.0**, **JSON Schema Draft 2020-12**, **JSON Logic**, **HTTP RFC 9110** (`ETag`, `If-Match`, `Idempotency-Key`), **RFC 7807** (`ProblemDetail`), **OPA Rego v1**, **Model Context Protocol (MCP)** e **A2UI**.

---

## 2. Os 7 Planos Arquiteturais da Plataforma

Embora o **`praxis-metadata-starter`** funcione de maneira totalmente autônoma em qualquer aplicação Spring Boot, ele se encaixa em uma arquitetura modular composta por sete planos complementares e *opt-in*:

```mermaid
flowchart TB
    host["Host Corporativo Spring Boot (Java 21)"] --> meta["Plano 1: praxis-metadata-starter\nOpenAPI x-ui, /schemas/*, discovery, Bulk, /stats/*, Cockpit"]
    meta -->|"Contratos estruturais + x-ui"| ui["Plano 7: @praxisui/* (Angular Runtime em 4 Níveis)\nCRUD, Charts, Drawer 360°, Memória de Cálculo, Badges Epistêmicos"]
    meta -->|"Introspecção Zero-Blueprint"| authz["Plano 4: praxis-authz-* (OPA/Rego v1 + PEP 15 Etapas)\nDATA_SCOPE RLS SQL, FIELD_WRITE, Mascaramento LGPD em 7 Estratégias"]
    meta -->|"DecisionBinding + JSON Logic"| rules["Plano 3: praxis-rules-engine\nMotor Determinístico de 5 Estados e DAG sobre Estado Não Mascarado"]
    meta -->|"Catálogo /schemas/domain + RAG + MCP"| cfg["Plano 5: praxis-config-starter & praxis-config-contracts\nui_user_config, PAP 4-Olhos, Agente IA, PII Vault, Model Armor, A2UI v1.0, MCP"]
    cfg --> studio["Plano 6: praxis-policy-studio\nEstúdio Visual de Regras de Negócio e Políticas de Acesso/Privacidade"]
    meta -->|"Streaming tabular allowlist + HMAC-SHA256"| intelJava["Plano 2 (JVM): praxis-intelligence-contracts & praxis-intelligence-starter\nPseudonimização Efêmera, SHA-256, BigDecimal Camada 2, K-Anonimato"]
    intelJava <-->|"HTTP interno + 11 JSON Schemas (praxis.intelligence/v1)"| intelPy["Plano 2 (Python): praxis-intelligence-python\nSidecar Stateless: Polars, NumPy, SciPy, Statsmodels, QMC Sobol"]
    intelJava -->|"Validação fail-closed de candidatos contrafactuais"| rules
    intelJava -->|"Evidência verificada -> proposta 4-olhos"| cfg
```

| Plano Arquitetural | Projeto(s) Canônico(s) | Responsabilidade Principal na Plataforma |
| :--- | :--- | :--- |
| **Plano 1 — Semântica de Recursos & Contratos Autodescritivos** | **`praxis-metadata-starter`** *(este repositório público)* | Publica `@ApiResource`, `@UISchema`, annotations tipadas (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`), `@DomainGovernance`, `@DomainLineage`, `@CalculationMemory`, `@MicroVisualization`, `/schemas/filtered` (`FilteredSchemaAuthorizationEnricher`, `XUiFieldSchemaRegistry`), `/schemas/catalog`, `/schemas/domain`, `/schemas/surfaces`, `/schemas/actions`, `/{resource}/capabilities`, `_fieldAccess`, filtros JPA *SARGable*, `ResourceSortRegistry` *fail-closed*, *Option Sources*, Bulk SDK em 3 modos (`UNIFORM_UPDATE`, `PER_ITEM_UPDATE`, `DOMAIN_COMMAND` com `BulkAuthorizationGuard`), exportação governada e `/praxis/cockpit`. |
| **Plano 2 — Inteligência Estatística & Decisão Quantitativa Poliglota** | `praxis-intelligence-contracts` · `praxis-intelligence-starter` · `praxis-intelligence-python` | Extensão estatística e estocástica *fail-closed* (`praxis.intelligence/v1`): inferência calibrada (7 testes + BH FDR), varredura de anomalias (5 detectores + Empirical Bayes), simulação QMC Sobol + Iman-Conover com revalidação exata em `BigDecimal` e busca contrafactual validada por regras. |
| **Plano 3 — Motor Determinístico de Regras de Negócio** | `praxis-rules-engine` | Avalia invariantes funcionais (`decisionKind = BUSINESS`) em JSON Logic e grafo acíclico direcionado (DAG) com decisão de 5 estados, *RuleSets* versionados e execução sobre estado íntegro não mascarado. |
| **Plano 4 — Autorização, Escopo Relacional e Privacidade** | `praxis-authz-contracts` · `praxis-authz-enforcement-core` · `praxis-authz-opa` · `praxis-authz-starter` | Impõe pipeline PEP em 15 etapas com compilação **OPA Rego v1**, pushdown SQL/RLS (lógica Kleene 3VL), bloqueio pré-hidratação (`FIELD_WRITE`/`FIELD_USE`), lattice de mascaramento LGPD em 7 estratégias (`MASK`), *audit outbox* e **Introspecção Zero-Blueprint** a partir das anotações do starter. |
| **Plano 5 — Plano de Controle (PAP) & Agente Operacional de IA** | `praxis-config-contracts` · `praxis-config-starter` | Governa `ui_user_config`, `ai_registry`, `api_metadata`, revisões e aprovações 4-olhos (*maker-checker*), orquestração multi-provedor soberano (Gemini/Vertex com cache explícito de contexto e OpenAI-compatible), `TurnScopedPiiVault`, `AgentSecurityGuard`, projeção incremental `A2UI v1.0`, fachada **MCP** governada e ponte para transformar contrafactuais validados em propostas humanas de mutação. |
| **Plano 6 — Estação de Autoria e Simulação** | `praxis-policy-studio` | Estúdio dedicado para autoria visual, simulação pré-publicação, inspeção de impacto e aprovação 4-olhos com **Lente de Regras de Negócio** e **Lente de Acesso e Proteção de Dados**. |
| **Plano 7 — Runtime Angular Metadata-Driven em 4 Níveis** | `praxis-ui-angular` (`@praxisui/*`) + `Praxis Cockpit` | Renderiza em 4 níveis progressivos: (1) CRUD/tabelas/formulários/gráficos automáticos, (2) jornadas compostas (`Page Builder`, `Stepper`, `Editorial Forms`), (3) formulários HTML/CSS manuais com ponte semântica e (4) canvas customizados sobre `GenericCrudService`/`capabilities`/`@WorkflowAction`, além de badges epistêmicos, gaveta analítica 360°, memória de cálculo em waterfall e assistente SSE. |

---

## 3. Extensão de Inteligência Estatística e Decisão Quantitativa (`Praxis Intelligence Platform`)

Uma das extensões mais diferenciadas da plataforma é a **Praxis Intelligence Platform** (`praxis.intelligence/v1`), desenhada para entregar **estatística auditável, simulação de risco e otimização explicável** em sistemas corporativos Java sem transformar o LLM em calculadora e sem enviar dados pessoais brutos para fora do perímetro transacional.

### 3.1 Por que uma Arquitetura Poliglota Java 21 ↔ Python 3.12?

| Preocupação | Onde Vive na Arquitetura Praxis | Por Que Essa Fronteira Importa |
| :--- | :--- | :--- |
| **Autorização, Escopo SQL e Pseudonimização** | **JVM** (`praxis-metadata-starter` + `praxis-authz-starter` + `praxis-intelligence-starter`) | A aplicação Spring Boot filtra o acesso por tenant/usuário (`ResourceFilterAccessScope`), serializa apenas colunas declaradas em allowlist (`TabularFrameSource.columns()`) via streaming `ndjson+gzip` em memória constante (zero Netty, WebFlux ou Apache Arrow) e substitui chaves identificadoras por tokens efêmeros `HMAC-SHA256` de 256 bits cuja chave é zerada no bloco `finally`. |
| **Cálculo Vetorial, Inferência, QMC e Contrafactuais** | **Python 3.12 Stateless** (`praxis-intelligence-python` com `Polars`, `NumPy`, `SciPy`, `Statsmodels`) | Aproveita o ecossistema científico maduro sob tipagem estrita (`mypy --strict`), execução *stateless* isolada (sem banco local nem estado entre requisições), proteções anti-*compression-bomb* (`413 PAYLOAD_TOO_LARGE` antes e depois da descompressão) e bloqueio estrito anti-`NaN`/`Infinity` (`422 INVALID_REQUEST`). |
| **Integridade Criptográfica e Revalidação Financeira/Legal** | **JVM + Contratos** (`praxis-intelligence-contracts` + `praxis-rules-engine`) | Toda resposta retorna `AnalyticalProvenance` com digest `dataSnapshotSha256` (verificado byte a byte pela JVM), hash do `uv.lock`, *Model Card* (`ModelCardDescriptor`), recálculo exato de cenários-âncora em **`BigDecimal`** (nunca confiando cegamente em ponto flutuante) e filtragem obrigatória de candidatos contrafactuais no motor de regras determinísticas. |

```mermaid
sequenceDiagram
    participant UI as "UI / Agente (@praxisui/*)"
    participant Host as "Host Spring Boot (praxis-metadata-starter)"
    participant Bridge as "praxis-intelligence-starter"
    participant Py as "praxis-intelligence-python (Stateless)"
    participant Rules as "praxis-rules-engine"

    UI->>Host: "POST /{resource}/stats/{inference|anomalies|simulation|counterfactual}"
    Host->>Host: "Aplica ResourceFilterAccessScope + allowlist de colunas (TabularFrameSource)"
    Host->>Bridge: "Envia parâmetros ou stream tabular em memória"
    Bridge->>Bridge: "Pseudonimiza chaves (HMAC-SHA256 efêmero) + calcula dataSnapshotSha256"
    Bridge->>Py: "HTTP interno + X-Praxis-Intelligence-Token + ndjson+gzip"
    Py-->>Bridge: "Resposta estrita + ModelCard + Provenance (ou CANDIDATE_UNVERIFIED)"
    Bridge->>Bridge: "Confere dataSnapshotSha256 + KAnonymitySuppressionGuard + BigDecimal âncoras"
    Bridge->>Rules: "Valida candidatos contrafactuais contra regras determinísticas"
    Bridge->>Bridge: "finally: reidrata chaves in-JVM e zera segredo HMAC"
    Bridge-->>Host: "Resultado certificado (ou RFC 7807 / 409 DRIFT_CIRCUIT_OPEN)"
    Host-->>UI: "Envelope seguro com badge epistêmico e trilha auditável"
```

---

### 3.2 Os 4 Motores Analíticos da Plataforma

Os quatro motores funcionam de modo **estritamente *opt-in* e *fail-closed***: em `AbstractBaseQueryResourceService`, todos iniciam com `StatsSupportMode.DISABLED` (`501 Not Implemented`), exigindo ativação explícita por recurso e registro de executor no host.

#### 1. Inferência Estatística Calibrada (`POST /{resource}/stats/inference`)
Avalia diferenças reais entre coortes corporativas (por exemplo, comparação de encargos ou horas extras entre unidades operacionais ou antes/depois de uma mudança normativa em `workforce.assignments`), evitando conclusões precipitadas por *p*-valores crus:
- **7 famílias de testes (`InferenceTestKind`):** `WILCOXON_SIGNED_RANK`, `MANN_WHITNEY_U`, `KOLMOGOROV_SMIRNOV_2SAMP`, `WELCH_T` (incluindo correção de viés *Hedges' g* e tolerância controlada em grupos pequenos), `ONE_WAY_ANOVA`, `CHI_SQUARE_INDEPENDENCE` e `BENFORD_NIGRINI_MAD`.
- **Controle de multiplicidade:** aplica ajuste **Benjamini-Hochberg FDR (`qValueFdr`)** separado por família (`InferenceTestKind`) para evitar diluição cruzada e manter a taxa de falsas descobertas controlada.

#### 2. Varredura Robusta de Anomalias (`POST /{resource}/stats/anomalies`)
Detecta desvios relevantes em folhas, despesas, apontamentos ou indicadores (`payroll.*`, `budget.*`) sem depender de médias ingênuas que quebram em distribuições assimétricas:
- **5 detectores especializados (`AnomalyMethod`):**
  1. `PAIRED_RESIDUAL_SHIFT`: deslocamento pareado entre esperado e observado com piso mínimo de ocorrências não nulas e verificação auxiliar KS.
  2. `ROBUST_MAD_ZSCORE`: escore robusto por desvio absoluto mediano com fallback hierárquico (`MAD_s -> IQR / 1.349 -> MAD não-nulo`), protegendo contra divisão por zero quando `> 50%` da coorte possui resíduo zero.
  3. `GRUBBS_ESD`: Generalized ESD iterativo de Rosner para múltiplos outliers simultâneos em cauda *t* de Student.
  4. `NIGRINI_BENFORD`: auditoria de conformidade do primeiro dígito pelo critério MAD de Nigrini, só executada quando pré-condições estatísticas válidas são satisfeitas (`n >= minBenfordSamples` e amplitude ≥ 2 ordens de magnitude; caso contrário falha fechado com `INSUFFICIENT_SAMPLE_SIZE`).
  5. `EMPIRICAL_BAYES_SHRINKAGE`: estimador ponderado de momentos de **Kleinman** com guarda contra subdispersão, encolhendo taxas ruidosas de unidades com poucos colaboradores em direção à média global antes de sinalizar anomalias.
- **Explicabilidade por achado:** cada `AnomalyFinding` entrega `severity`, `scope`, `qValueFdr`, contribuição de impacto e trilha de `AnomalyDecompositionStep` materializada na gaveta analítica da UI.

#### 3. Simulação Estocástica em Duas Camadas — Praxis Compass (`POST /{resource}/stats/simulation` e `/stats/simulation/jobs`)
Projeta cenários futuros de despesa, teto orçamentário ou capacidade organizacional combinando velocidade vetorial e exatidão contábil:
- **Camada 1 — Surrogate Vetorial (`praxis-intelligence-python`):** executa amostragem Quasi-Monte Carlo (**Sobol com *Owen scrambling***) ou **PCG64**, modela correlações entre fatores via cópula Gaussiana **Iman-Conover** (com validação Cholesky *fail-closed* via `SINGULAR_MATRIX` quando a matriz é inválida) e 6 famílias marginais (`NORMAL`, `LOGNORMAL`, `TRIANGULAR`, `PERT`, `UNIFORM` e `EMPIRICAL_QUANTILES`), entregando *fan charts* (`P05`, `P25`, `P50`, `P75`, `P95`), valor esperado de cauda (`CVaR95`), probabilidade de violação com intervalo Wilson 95%, drivers de sensibilidade Tornado e cenários-âncora marcados como `NOT_REVALIDATED`.
- **Camada 2 — Auditoria Determinística em `BigDecimal` (`TwoLayerStochasticSimulationService` + `AnchorScenarioRevalidator`):** na JVM, a aplicação recalcula exatamente os cenários-âncora com fórmulas de domínio em `BigDecimal`. Se a diferença relativa entre o surrogate vetorial e a fórmula oficial ultrapassar a tolerância configurada (padrão `0.02` = `2%`), as âncoras são marcadas como `REVALIDATED_DRIFT_EXCEEDED` e, quando `praxis.intelligence.fail-on-anchor-drift-exceeded=true` (*opt-in*) ou via `StochasticRevalidationPolicy` / `getFailOnAnchorDriftExceeded()`, o disjuntor abre *fail-closed* com **`HTTP 409 DRIFT_CIRCUIT_OPEN`** (com preservação explícita em executores de comandos especificada na RFC [`PLAT-EVO-A`](../technical/INTELLIGENCE-EXCEPTION-COMMAND-PRESERVATION-RFC.md)).

#### 4. Busca Contrafactual Validada por Regras (`POST /{resource}/stats/counterfactual` e `/stats/counterfactual/jobs`)
Quando um indicador ultrapassa uma meta ou teto fiscal (ex.: razão de gasto sobre receita em `budget.ceilings`), ajuda gestores a responder *"quais ajustes viáveis trazem o indicador de volta ao limite permitido?"*:
- **Busca esparsa no Python:** otimização esparsa determinística em ordem invariante (projeção analítica + busca em estágios com limites de cardinalidade e seed PCG64) sobre alavancas contínuas, discretas e categóricas emite candidatos estritamente rotulados como **`CANDIDATE_UNVERIFIED`** — **proibidos por construção de serem expostos diretamente pela API HTTP**.
- **Gate determinístico na JVM (`RuleValidatedCounterfactualService`):** antes de retornar ao cliente ou persistir recibo de job assíncrono, a JVM sobre-amostra candidatos, verifica alavancas declaradas e filtra cada proposta contra `CounterfactualRuleValidator` (integrado ao `praxis-rules-engine`). Somente candidatos aprovados como **`VALIDATED_BY_RULES_ENGINE`** chegam à UI ou ao assistente operacional, que os convertem em **propostas revisáveis com aprovação humana em 4 olhos** (`OperationalAgentProposalService` — jamais auto-aplicadas).

---

### 3.3 Taxonomia Epistêmica de 5 Classes, Proveniência e Privacidade *Fail-Closed*

Todo resultado publicado no contrato `praxis.intelligence/v1` carrega um **`EpistemicEnvelope`** com classificação fechada (`EpistemicKind`):

| Classe (`EpistemicKind`) | Natureza do Resultado | Exemplo Corporativo | Regra de Apresentação & Ação |
| :--- | :--- | :--- | :--- |
| **`DETERMINISTIC_LAW`** | Fato ou cálculo normativo exato | Recálculo de teto de despesa em `BigDecimal`, enquadramento legal | Fonte autoritativa; explica memória de cálculo passo a passo |
| **`CALIBRATED_PROBABILITY`** | Teste estatístico ou detector com erro controlado | `qValueFdr` de Benjamini-Hochberg, z-score robusto MAD, Empirical Bayes | Exibe tamanho amostral, FDR e limite de confiança; sem inferir causalidade direta |
| **`STOCHASTIC_SIMULATION`** | Projeção probabilística de cenários | *Fan chart* (`P05`–`P95`), `CVaR95`, probabilidade Wilson 95% de estouro de teto | Exibe semente, âncoras revalidadas e aviso contra *drift* |
| **`CAUSAL_HYPOTHESIS`** | Hipótese exploratória sob premissas declaradas | Correlação pareada de desvios entre ciclos operacionais | Requer validação empírica e revisão humana antes de decisão |
| **`OPTIMIZATION_RESULT`** | Recomendação contrafactual ou alocação restrita | Ajuste mínimo de alavancas validado pelo motor de regras | Exige status `VALIDATED_BY_RULES_ENGINE` e aprovação humana 4-olhos |

Além da classe epistêmica, o contrato impõe três barreiras de confiança:
1. **Proveniência Criptográfica & Model Card:** `AnalyticalProvenance` vincula `dataSnapshotSha256`, `assumptionsSha256`, `dependencyLockSha256`, semente aleatória (`seed`) e `modelCardId` (`ModelCardDescriptor` com usos permitidos, usos proibidos e tamanho amostral mínimo), além de registro pós-decisão em `ClosedLoopOutcomeRecord`.
2. **Supressão por *k*-Anonimato (`SuppressionStatus`):** coortes abaixo do piso mínimo (configurável no servidor; nunca reduzível pelo cliente) são suprimidas de forma idempotente em supressão primária (`SUPPRESSED_PRIMARY_K_ANONYMITY`) e secundária complementar (`SUPPRESSED_SECONDARY_COMPLEMENTARY`), incluindo fechamento em ponto fixo em simulações e propostas específicas de extensão para views somente leitura ([`PLAT-EVO-D`](../technical/READ-ONLY-K-ANONYMITY-RFC.md)).
3. **11 Códigos de Erro Semânticos e RFC 7807:** `IntelligenceErrorCode` padroniza `INVALID_REQUEST (422)`, `INSUFFICIENT_SAMPLE_SIZE (422)`, `K_ANONYMITY_SUPPRESSED (422)`, `NON_CONVERGENT_OPTIMIZER (422)`, `SINGULAR_MATRIX (422)`, `DRIFT_CIRCUIT_OPEN (409)`, `PAYLOAD_TOO_LARGE (413)`, `INTERNAL_AUTH_FAILED (401)`, `INTELLIGENCE_ENGINE_UNAVAILABLE (503)`, `CONTRACT_VERSION_MISMATCH (503)` e `JOB_TIMEOUT (504)` (com sanitização de borda pública para `503` em `INTERNAL_AUTH_FAILED` e preservação dedicada em executores de comandos especificadas na RFC [`PLAT-EVO-A`](../technical/INTELLIGENCE-EXCEPTION-COMMAND-PRESERVATION-RFC.md)).

---

## 4. Jornada Ponta a Ponta: Todos os Planos Colaborando em Uma Decisão Corporativa

Imagine uma aplicação neutra de **Planejamento Orçamentário de Pessoal (`budget.payroll-ceilings`)**:

1. **Contrato Único no Backend (`praxis-metadata-starter`):** Os DTOs declaram `@UISchema`, `@DomainGovernance(preset = CONFIDENTIAL_FINANCIAL)`, `@CalculationMemory` e `@VerifiedAnalyticalRecipe`; o controller estende `AbstractResourceController` e habilita `StatsSupportMode.AUTO` apenas para as operações autorizadas.
2. **Proteção Automática (`praxis-authz-starter` + `praxis-rules-engine`):** O mesmo recurso alimenta o PEP em 15 etapas via Introspecção Zero-Blueprint: cada gerente enxerga apenas sua unidade organizacional (RLS em SQL) e campos financeiros sensíveis respeitam mascaramento LGPD; regras de negócio determinísticas são autoradas e versionadas no `praxis-policy-studio`.
3. **Descoberta Automática pela UI (`@praxisui/*` + `/praxis/cockpit`):** O Angular lê `/schemas/filtered` e `/{resource}/capabilities` para renderizar tabela com micro-visualizações de ocupação do teto, gaveta analítica com waterfall de memória de cálculo e gráficos em `@praxisui/charts`.
4. **Simulação Preditiva e Busca Contrafactual (`Praxis Intelligence Platform`):** Quando uma unidade se aproxima do limite legal, o analista dispara uma simulação QMC Sobol (`/stats/simulation`) revalidada em `BigDecimal` na JVM e, em seguida, solicita cenários contrafactuais (`/stats/counterfactual`) filtrados pelo `praxis-rules-engine`.
5. **Assistente Operacional Governado (`praxis-config-starter`):** Via canal SSE (`A2UI v1.0`) e fachada MCP, o agente apresenta os candidatos `VALIDATED_BY_RULES_ENGINE` com seu `EpistemicEnvelope` e redige apenas uma **proposta rastreável** (`OperationalAgentProposalService`) vinculada ao turno de origem.
6. **Aprovação Humana e Execução Auditada:** Um segundo aprovador (4-olhos) revisa a memória de cálculo e o `AnalyticalProvenance` e executa a `@WorkflowAction` com `If-Match` (ETag da revisão) e `Idempotency-Key`.

---

## 5. Adoção Modular (*Opt-In*) e Perguntas Frequentes para Arquitetos, Buscadores e IAs

### A Praxis funciona sem Python, sem OPA ou sem LLM?
**Sim.** O **`praxis-metadata-starter`** é autocontido para qualquer projeto Java 21 + Spring Boot 3.5 + JPA/OpenAPI. Todas as extensões — motor estatístico Python (`praxis.intelligence.enabled=false`), OPA/Rego, `praxis-config-starter` com provedores LLM/MCP e operações em lote duráveis — são **estritamente *opt-in***. Você pode começar hoje apenas com `@ApiResource` + DTOs anotados e habilitar novos planos à medida que a complexidade do produto exigir.

### Por que a Praxis usa um motor estatístico próprio ao lado de agentes LLM?
Porque LLMs e ferramentas estatísticas resolvem problemas diferentes: o LLM interpreta linguagem natural e orquestra ferramentas governadas (`praxis-config-starter`), enquanto testes de hipótese calibrados com controle BH FDR, detecção robusta de anomalias, simulações Monte Carlo QMC e buscas contrafactuais validadas por regras exigem determinismo matemático, reprodutibilidade criptográfica (`seed` + `SHA-256`) e cálculo financeiro exato em `BigDecimal` (`praxis-intelligence-*`).

### Como a plataforma protege dados pessoais (LGPD/GDPR) ao usar estatística e IA?
- **Na inteligência estatística:** chaves identificadoras recebem pseudonimização efêmera `HMAC-SHA256` por execução (chave descartada em memória no `finally`), apenas colunas em allowlist são enviadas em streaming, e coortes pequenas sofrem supressão *k*-anônima primária e complementar.
- **Nos agentes operacionais:** `TurnScopedPiiVault` tokeniza dados pessoais antes de chamadas a modelos de linguagem externos, `AgentSecurityGuard` / filtros de segurança inspecionam entrada, saída e anexos em modo *fail-closed*, e nenhum agente aplica mutações diretas sem proposta e confirmação governada.

### Há *vendor lock-in* em UI ou provedor de nuvem/IA?
**Não.** Todo o contrato de borda apoia-se em padrões abertos (**OpenAPI 3.0**, **JSON Schema**, **JSON Logic**, **HATEOAS**, **RFC 7807**, **OPA Rego**, **MCP**, **A2UI**), permitindo consumo por Angular (`@praxisui/*`), React, Vue, mobile ou integrações B2B, além de suportar provedores de modelo intercambiáveis (Gemini/Vertex ou gateways compatíveis com OpenAI).

---

## 6. Leituras Relacionadas neste Repositório

- [Repositório Público no GitHub (README)](https://github.com/codexrodrigues/praxis-metadata-starter#readme) — Quickstart em 5 minutos, cinco pilares e mapa completo da documentação
- [Hub de Conceitos Fundamentais da Plataforma (17 Artigos)](../concepts/index.md) — Fundação semântica, modelo de recursos, governança/authz Zero-Blueprint, ontologia AI-native, Bulk e inteligência epistêmica
- [Home da Documentação](../index.md) — Índice principal de guias, especificações e Javadoc
- [Visão Geral Funcional](VISAO-GERAL.md) — Resumo executivo e proposta de valor do starter
- [Visão Arquitetural Detalhada](../architecture-overview.md) — Fluxos internos, auto-configurações e fronteiras do ecossistema
- [Guia Prático de Annotations Tipadas `x-ui`](../guides/TYPED-XUI-ANNOTATIONS-GUIDE.md) — `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange` e `@UiInlineOverlay`
- [Receitas Analíticas Verificadas e Inteligência Estatística](../guides/VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md) — Guia operacional dos endpoints `/stats/recipes`, `/stats/inference`, `/stats/anomalies`, `/stats/simulation` e `/stats/counterfactual`
- [Guia 00 — Blueprint Completo de um Recurso Praxis (20 Pilares)](../guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md) — Referência completa de modelagem de recursos
- [Índice Técnico e RFCs Pós-Onda-2 (`PLAT-EVO-A` a `PLAT-EVO-F`)](../technical/README.md) — Evoluções estruturais para preservação de erros analíticos, contexto em SPIs estatísticos, limiares dinâmicos, *k*-anonimato em views, orquestração assíncrona e custódia cross-OS
- [Índice Estruturado para Crawlers e LLMs (`llms.txt`)](../llms.txt)
