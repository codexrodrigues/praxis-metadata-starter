# Declarative UI (Interface Declarativa Corporativa)

## Definição

**Declarative UI** (Interface Declarativa) descreve **o que** uma tela, listagem, formulário, gráfico ou comando de negócio representa e exige, delegando **como** os controles visuais, estados de validação, concorrência e fluxos HTTP são instanciados ao runtime da plataforma.

---

## Taxonomia Declarativa do `praxis-metadata-starter`

Em vez de replicar código imperativo de formulários, colunas, modais, barras de filtro e gráficos em cada módulo, o backend declara a intenção em **seis famílias de annotations tipadas**, todas compiladas em contratos JSON padronizados:

| Família Declarativa | Annotations Canônicas | O Que Declara sem Código Imperativo de Tela |
| --- | --- | --- |
| **1. Campo, Tipo & Formatação** | `@UISchema`, `UISchemaPreset`, `@UiOption`, `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay` | Controle visual (`FieldControlType`), rótulo curto, grupo, ordem, `colSpan`, opções estáticas tipadas, formatação monetária/numérica/temporal, faixas com presets, apresentação read-only/badge e overlays inline. |
| **2. Layout & Explicabilidade Visual** | `@FormLayout` (`@FormLayoutSection`, `@FormLayoutStep`), `@TableView`, `@MicroVisualization` (`@Threshold`), `@CalculationMemory` (`@CalculationTrail`, `@CalculationStep`), `@ResourceHierarchy`, `@ResourceTimeline`, `@ResourceProgression`, `@ResourceSchedule` | Estrutura em abas/acordeão/stepper, projeção tabular padrão, gráficos in-cell em tabelas, memória de cálculo auditável em waterfall e metadados de hierarquia, linha do tempo, progressão e agenda. |
| **3. Identidade & Descoberta 360°** | `@ApiResource`, `@ApiGroup`, `@ResourceIdentity`, `@ResourceReference`, `@UiSurface` (`READ_PROJECTION`, `VIEW`, `PARTIAL_FORM`, `CHART`, `relatedResource`) | Identidade estável (`resourceKey`), título/subtítulo/metadados executivos de Quick View, navegação cruzada entre recursos e superfícies master-detail. |
| **4. Pesquisa, Filtros Rápidos & Analytics** | `@Filterable`, `@QuickFilter` (`@FilterCriterion`), `@DefaultSortColumn`, `@UiAnalytics` (`@AnalyticsProjection`), `@VerifiedAnalyticalRecipe` | Operadores JPA (`LIKE`, `IN`, `BETWEEN`, `EXISTS`, temporais *SARGable*), busca ampla *Omnibox* (`relations`), chips de filtro rápido, ordenação padrão e projeções analíticas com *cross-filter* e receitas certificadas. |
| **5. Ciclo de Vida, Intenções & Lote** | `@ResourceIntent`, `@WorkflowAction`, `@ResourceState`, `@DraftCleared`, `@BulkEditable`, `@BulkResourceOperations`, `@BulkOperation` | Manutenções parciais `PATCH`, comandos explícitos de transição com `If-Match`/`Idempotency-Key`, duplicação assistida (`duplicate-draft`) e edição/comandos em lote nos 3 modos (`UNIFORM_UPDATE`, `PER_ITEM_UPDATE`, `DOMAIN_COMMAND`). |
| **6. Reatividade, Extensibilidade & Governança** | `@ReactiveDetermination` (`@DeterminationInput`, `@DeterminationOutput`), `@CustomFields`, `@ResourceFact`, `@ContextScopeBinding`, `@DomainGovernance`, `@DomainLineage`, `@AiUsagePolicy` | Prévias reativas não persistentes em `POST`, campos dinâmicos JSONB por tenant, fatos determinísticos de domínio, vínculo contextual de sessão e classificação LGPD/LAI/IA. |

---

## O Que Fica Declarativo no Backend vs O Que Fica no Runtime

- **Permanece declarativo no backend:** semântica do domínio, tipos, obrigatoriedades, regras condicionais em JSON Logic, opções e cascatas (`OptionSourceDescriptor`), fluxos disponíveis, políticas de proteção de dados e micro-visualizações baseadas nos dados.
- **Permanece no runtime e na camada de configuração (`@praxisui/*` e `praxis-config-starter`):** tema visual, CSS/tokens do Design System, responsividade, composição livre de painéis (`@praxisui/page-builder`), preferências pessoais do usuário (`ui_user_config`) e adaptações governadas por tenant.

Essa fronteira evita que o backend seja poluído com marcação HTML/CSS e impede que o frontend precise duplicar regras estruturais do domínio.

---

## Referências Cruzadas

- [Conceito: `@UISchema`, Annotations Tipadas e Metadados `x-ui`](ui-schema.md)
- [Modelo Semântico de Recursos](semantic-resource-model.md)
- [Data Schema, Domain Governance Schema e UI Schema](ui-schema-vs-data-schema.md)
- [Guia 00 — Blueprint Completo de um Recurso Praxis (20 Pilares)](../guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](../guides/GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
