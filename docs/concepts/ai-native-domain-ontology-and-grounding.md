# Ontologia de Domínio, Fatos Determinísticos e Arquitetura AI-Native (MCP & A2UI)

## A Tese Central da Praxis Platform

> **Não construir IA ao lado da aplicação. Construir uma aplicação que, por definição, já seja legível e operável por IA — dentro de limites determinísticos e *fail-closed*.**

Quando equipes tentam adicionar assistentes de IA sobre APIs REST opacas, o modelo de linguagem precisa adivinhar payloads, ler código-fonte inteiro ou calcular regras financeiras e jurídicas por probabilidade — gerando alto consumo de tokens, alucinações e risco de vazamento de dados pessoais.

Na **Praxis Platform**, o próprio backend publica uma **ontologia operacional legível por máquina** (`/schemas/domain`), **fatos certificados** (`@ResourceFact`), **capacidades contextuais** (`/{resource}/capabilities`) e **guardas de privacidade**, permitindo que agentes de IA operem sistemas corporativos com precisão, economia de contexto e aprovação humana rastreável.

---

## 1. Catálogo Semântico `/schemas/domain` (`praxis.domain-catalog/v0.2`)

Enquanto `/schemas/filtered` entrega a estrutura exata para renderização de formulários e tabelas, `GET /schemas/domain` (produzido por `SemanticDomainCatalogService`) publica o **grafo semântico do domínio** sem duplicar JSON Schemas completos:

- **Conceitos e raízes (`concept` + `ConceptRootBinding`):** conecta cada `resourceKey` ao seu papel (`DEFINITION` ou `REFERENCE`), `capabilities`, `optionSources`, `readOnly` e relacionamentos navegáveis.
- **Governança e linhagem embutidas:** projeta `@DomainGovernance` (`@AiUsagePolicy`, `exportable`), `@DomainLineage` (`same_as`, `materializes`, `depends_on`) e `LegalTreatmentPurpose` (`legalPurpose`, `legalBasisRef`), sinalizando exatamente o que a IA pode ver, usar em raciocínio ou nunca acessar.
- **Regras e determinações descobertas:** publica `DomainRuleSetDescriptor` e `RuleDocumentationDescriptor` (incluindo parâmetros ativos por tenant, invariantes e dependências) e bindings de `ReactiveDeterminationCatalogSource`.
- **Proteção operacional:** cache LRU configurável (`praxis.domain-catalog.cache.max-entries`) e parâmetro `?strict=true` que executa `DomainCatalogSemanticValidator` em modo *fail-closed* antes da ingestão por pipelines de IA.

---

## 2. Fatos Determinísticos de Domínio (`@ResourceFact`)

Em domínios corporativos, muitas perguntas críticas dependem de fatos derivados (por exemplo: *"este contrato possui saldo disponível?"*, *"há acúmulo ativo?"*, *"quantos dias faltam para o vencimento?"*). Sem um contrato explícito, um LLM tenta recalcular isso a partir de campos brutos e erra.

Com **`@ResourceFact`** (ou `ResourceFactCatalogProvider`), o backend declara fatos determinísticos no catálogo `/schemas/domain` com:
- **`label` executivo curto**, ícone, tom (`QuickFilterTone`), `valuePresentation` e `@Threshold`.
- **Contrato de autoridade explícito:** `authority` (`server_computed` vs `persisted_state`), `evaluationPhase` (`post_read`, `pre_write`, `query_projection`), `missingValuePolicy` (`fail_closed`), `scope` (`item` vs `collection`) e `deterministic = true`.

---

## 3. Plano de Controle de IA, Proteção de PII e Protocolos Abertos (MCP + A2UI)

Quando o host adota o **`praxis-config-starter`**, a semântica publicada pelo `praxis-metadata-starter` conecta-se diretamente a uma infraestrutura governada de agentes e interfaces generativas:

```mermaid
flowchart LR
    meta["praxis-metadata-starter\n/schemas/domain, /schemas/catalog,\n/capabilities, @ResourceFact"] --> cfg["praxis-config-starter\napi_metadata (RAG) + ai_registry\n+ @ContextScopeBinding"]
    cfg --> sec["Fronteira Fail-Closed\nTurnScopedPiiVault (tokeniza PII)\n+ AgentSecurityGuard (entrada/saída)"]
    sec --> llm["Provedor LLM Intercambiável\n(Gemini/Vertex com cache explícito\nou gateway OpenAI-compatible)"]
    llm --> mcp["MCP (Model Context Protocol)\nDescoberta e chamada governada de tools"]
    llm --> a2ui["A2UI v1.0 (SSE)\nProjeção incremental de UI generativa"]
    mcp --> prop["OperationalAgentProposalService\nProposta rastreável (Aprovação 4-Olhos)"]
    prop --> exec["@WorkflowAction (If-Match + Idempotency-Key)\nExecução autoritativa no host"]
```

- **Isolamento de contexto (`@ContextScopeBinding`):** vincula recursos e campos à dimensão contextual da sessão (`ScopeDimension`), garantindo que o assistente opere apenas no tenant, unidade organizacional e escopo de leitura ativos.
- **Proteção de dados pessoais no prompt (`TurnScopedPiiVault` + `AgentSecurityGuard`):** dados pessoais classificados em `@DomainGovernance` são tokenizados antes de sair para modelos externos e inspecionados na entrada, saída e anexos em modo *fail-closed*.
- **Interoperabilidade por padrões abertos:**
  - **MCP (Model Context Protocol):** expõe capacidades descobertas em `praxis-metadata-starter` como ferramentas governadas e tipadas, reduzindo drasticamente os tokens necessários para o agente entender a API.
  - **A2UI v1.0:** permite que o agente projete cartões, tabelas, formulários e resumos analíticos em streaming SSE reutilizando os mesmos contratos `x-ui` do runtime `@praxisui/*`.
- **Human-in-the-loop obrigatório:** nenhum agente aplica mutações críticas diretamente às escuras; decisões e contrafactuais geram **propostas rastreáveis** vinculadas ao turno de origem e revisadas por aprovação humana antes da execução transacional (`If-Match` + `Idempotency-Key`).

---

## Referências Cruzadas

- [Ecossistema Praxis Platform — Arquitetura Completa](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
- [Ontologia e Catálogo Semântico de Domínio](../guides/DOMAIN-CATALOG-ONTOLOGY.md)
- [Campos Customizados por Tenant e Fatos de Domínio](../spec/custom-fields-and-resource-facts.md)
- [Governança de Domínio, Linhagem e Autorização Zero-Blueprint](domain-governance-lineage-and-authz.md)
- [Analytics Governado e Inteligência Epistêmica](analytics-explainability-and-epistemic-intelligence.md)
