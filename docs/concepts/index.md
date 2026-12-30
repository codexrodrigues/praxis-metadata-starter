# Conceitos Fundamentais da Plataforma Praxis

Mapa conceitual oficial da **Praxis Platform** — uma plataforma corporativa *AI-native* semanticamente orientada, em que recursos, regras, ações, dados e políticas são descritos uma única vez e operados uniformemente por **interfaces tradicionais (`@praxisui/*`)**, **interfaces generativas (`A2UI v1.0`)**, **agentes de IA (`MCP`)** e **integrações corporativas**.

Em vez de colar IA ao lado de APIs opacas, estes **17 conceitos arquiteturais** explicam como aplicações construídas sobre o `praxis-metadata-starter` e seus planos irmãos já nascem legíveis, auditáveis e operáveis por humanos e por IA dentro de limites determinísticos e *fail-closed*.

## Navegação Rápida

- [Home da documentação](../index.md)
- [Ecossistema Completo (7 Planos & Inteligência Estatística)](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
- [Visão arquitetural do starter](../architecture-overview.md)
- [Hub dos guias operacionais](../guides/index.md)
- [Índice para Crawlers e LLMs (`llms.txt`)](../llms.txt)

---

## Bloco 1 — Fundação Semântica e Contratos de UI

| Conceito | O Que Esclarece |
| --- | --- |
| [Self-describing APIs](self-describing-apis.md) | Os 5 pilares (`resource`, `surface`, `action`, `capability`, `HATEOAS`), `resourceKey` vs `resourcePath`, as 6 superfícies HTTP (`/schemas/*` + `/capabilities`) e `_fieldAccess`. |
| [Modelo Semântico de Recursos](semantic-resource-model.md) | Separação entre `@ApiResource`, `@ResourceIntent` (`PATCH` + `PartialUpdateInput`), `@UiSurface` (Quick View 360° + `relatedResource`), `@WorkflowAction`, `duplicate-draft` e paginação keyset. |
| [Data, Governance & UI Schema](ui-schema-vs-data-schema.md) | Os 4 planos no mesmo DTO, separação de `Response`/`Create`/`Update`/`Filter`/`Draft`, regra editorial `label` vs `helpText` vs `@Schema(description)` e transporte legado vs semântica. |
| [`@UISchema`, Annotations Tipadas e `x-ui`](ui-schema.md) | Precedência do `CustomOpenApiResolver`, `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange` (`DateRangeShortcutProvider`), `@UiInlineOverlay`, `UISchemaPreset`, `@UiOption`/`optionEnum`, JSON Logic e `@FormLayout`. |
| [Heurística de `FieldControlType` e Controles](CONTROLTYPE-HEURISTICA.md) | Regras reais de inferência por schema/nome/faixa e catálogo completo das **79 constantes** de `FieldControlType`, incluindo a família de 28 controles `INLINE_*`. |

---

## Bloco 2 — Renderização, Design Systems e Padrões Abertos

| Conceito | O Que Esclarece |
| --- | --- |
| [Declarative UI](declarative-ui.md) | As 6 famílias declarativas de annotations do starter e a fronteira exata entre o que é declarado no backend e o que pertence ao runtime visual. |
| [Schema-driven UI](schema-driven-ui.md) | Resolução contextual por operação (`/schemas/filtered`), os **4 níveis progressivos** do runtime `@praxisui/*`, precedência de layout, `ETag`/`X-Schema-Hash`/`Vary` e A2UI. |
| [Dynamic Component Rendering](dynamic-component-rendering.md) | Materialização em runtime de `ENTITY_LOOKUP`, família `INLINE_*`, `valuePresentation`, `presentationRules`, `@MicroVisualization`, `@CalculationMemory`, `x-ui.chart`, `Page Builder` e `/praxis/cockpit`. |
| [Headless UI e Tokens Semânticos](headless-ui-and-design-systems.md) | Vocabulário agnóstico de CSS (`PresentationTone`, `QuickFilterTone`, `PresentationAppearance`, ícones em `snake_case`, `fallbackText`) e os 4 materializadores sobre o mesmo contrato. |
| [Metadata-driven e Backend-agnostic](metadata-driven-backend-agnostic.md) | A pilha de padrões abertos de borda (OpenAPI 3.0, JSON Schema Draft 2020-12, JSON Logic, RFC 9110, RFC 9457, HATEOAS, OPA Rego v1, MCP, A2UI v1.0 e `praxis.intelligence/v1`). |

---

## Bloco 3 — Configuração, Regras, Governança, Autorização e Lote

| Conceito | O Que Esclarece |
| --- | --- |
| [Configuration-driven Development & Clean Core](configuration-driven-development.md) | Modelo em 5 camadas: contrato em código, `@CustomFields` (JSONB), baseline *Clean Core* + overlay 4-olhos (`praxis-config-starter` + `praxis-policy-studio`), `ui_user_config` e multi-realm. |
| [Motores de Regras, Especificações e Determinações](rules-engines-and-specifications.md) | Separação `BUSINESS` (`praxis-rules-engine`, 5 estados, grafo ontológico em 5 raízes) vs `AUTHORIZATION`, especificações JPA (`relations`, `EXISTS`, *SARGable*, `@QuickFilter`, `ResourceSortRegistry`) e `@ReactiveDetermination`. |
| [Governança de Domínio, Linhagem e Autorização Zero-Blueprint](domain-governance-lineage-and-authz.md) | `@DomainGovernance`, `@AiUsagePolicy`, `@DomainLineage`, `LegalTreatmentPurpose`, `_fieldAccess`, introspecção Zero-Blueprint e pipeline PEP de 15 etapas (`praxis-authz-*` + OPA Rego v1 + Kleene 3VL + mascaramento LGPD). |
| [Operações em Lote Governadas](governed-bulk-operations.md) | Os 3 modos (`UNIFORM_UPDATE`, `PER_ITEM_UPDATE`, `DOMAIN_COMMAND`), protocolo em 2 fases (`evaluation → proposal → confirm → execution/results`), coorte congelada, `Idempotency-Key` e fotografia imutável OpenAPI. |

---

## Bloco 4 — IA Nativa, Analytics Epistêmico e Verificação de Contratos

| Conceito | O Que Esclarece |
| --- | --- |
| [Ontologia de Domínio e Arquitetura AI-Native](ai-native-domain-ontology-and-grounding.md) | `/schemas/domain` (`praxis.domain-catalog/v0.2`), `@ResourceFact`, `@ContextScopeBinding`, `TurnScopedPiiVault`, `AgentSecurityGuard`, **MCP**, **A2UI v1.0** e confirmação humana, com `FOUR_EYES` conforme risco ou política. |
| [Analytics Governado e Inteligência Epistêmica](analytics-explainability-and-epistemic-intelligence.md) | A escada analítica de 5 degraus: `@MicroVisualization`, `@CalculationMemory`, `/stats/*` + `CollectionExport`, `@VerifiedAnalyticalRecipe` e `praxis.intelligence/v1` (Java ↔ Python, QMC Sobol + `BigDecimal`, *k*-anonimato e **Taxonomia Epistêmica de 5 Classes**). |
| [Verificação Estática e Prova Viva de Contratos](semantic-contract-verification.md) | Gates *shift-left* e *fail-closed*: `SemanticMetadataReviewer`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `OptionSourcePublicationDiagnostics`, `FilterableIndexAdvisor`, `?strict=true` e `/praxis/cockpit`. |

---

## Trilhas de Leitura por Perfil

- **Arquiteto de Plataforma:** [Self-describing APIs](self-describing-apis.md) → [Modelo Semântico de Recursos](semantic-resource-model.md) → [Configuration-driven & Clean Core](configuration-driven-development.md) → [Governança & Autorização Zero-Blueprint](domain-governance-lineage-and-authz.md) → [Ontologia AI-Native](ai-native-domain-ontology-and-grounding.md).
- **Engenheiro Backend (Spring Boot / Java 21):** [Data vs Domain vs UI Schema](ui-schema-vs-data-schema.md) → [`@UISchema` e `x-ui`](ui-schema.md) → [Regras, Especificações e Determinações](rules-engines-and-specifications.md) → [Operações em Lote Governadas](governed-bulk-operations.md) → [Verificação Estática de Contratos](semantic-contract-verification.md).
- **Engenheiro Frontend (Angular / UI Dinâmica):** [Declarative UI](declarative-ui.md) → [Schema-driven UI](schema-driven-ui.md) → [Dynamic Component Rendering](dynamic-component-rendering.md) → [Headless UI & Tokens Semânticos](headless-ui-and-design-systems.md) → [Heurística de `FieldControlType`](CONTROLTYPE-HEURISTICA.md).
- **Engenharia de IA, Dados & Segurança:** [Ontologia AI-Native (MCP & A2UI)](ai-native-domain-ontology-and-grounding.md) → [Governança, Linhagem & Autorização OPA](domain-governance-lineage-and-authz.md) → [Analytics & Inteligência Epistêmica](analytics-explainability-and-epistemic-intelligence.md) → [Verificação Estática](semantic-contract-verification.md).
