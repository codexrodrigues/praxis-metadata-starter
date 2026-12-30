# Schema-driven UI (Interfaces Guiadas por Contrato)

## Definição

**Schema-driven UI** é o padrão arquitetural em que interfaces de usuário — tabelas corporativas, barras de filtro, formulários com múltiplas etapas, gavetas de detalhe 360°, diálogos de workflow, operações em lote e painéis analíticos — são materializadas dinamicamente em tempo de execução a partir de contratos estruturais e semânticos publicados pelo backend. Na **Praxis Platform**, o mesmo contrato que alimenta interfaces tradicionais (`@praxisui/*`) alimenta também interfaces generativas (`A2UI v1.0`), o `/praxis/cockpit` e agentes de IA.

---

## Por que o Schema-driven Praxis Vai Além de "Formulários via JSON Schema"

Ferramentas de mercado como JSON Forms, Formly ou `react-jsonschema-form` concentram-se em renderizar campos de um formulário isolado a partir de JSON Schema estático. Em aplicações corporativas reais, isso deixa descobertos tabelas, filtros avançados, lookups relacionais, permissões contextuais, ciclos de vida, ações em lote e analytics.

O `praxis-metadata-starter` resolve o ciclo completo do recurso:

1. **Resolução contextual por operação (`/schemas/filtered`):** em vez de um schema genérico único por entidade, `/schemas/filtered?path=...&operation=...&schemaType=request|response` devolve os campos exatos, obrigatoriedades, `x-ui.resource`, `x-ui.formLayout`, `x-ui.calculationMemory`, `x-ui.reactiveDeterminations` e `x-ui.optionSource` daquela operação específica (`POST`, `PUT`, `PATCH`, `/filter`, `/actions/{actionKey}`).
2. **Enriquecimento semântico (`CustomOpenApiResolver`):** unifica `@Schema`, `@UISchema`, annotations tipadas (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`), `@MicroVisualization`, `@Filterable`, `@CustomFields` e Bean Validation em metadados normalizados.
3. **Descoberta operacional ao redor do schema:** `/{resource}/capabilities`, `/schemas/surfaces`, `/schemas/actions` e `/schemas/domain` informam o que está permitido agora, quais experiências 360° existem e quais comandos de negócio ou lote podem ser disparados.
4. **Cache forte e revalidação segura:** respostas incluem `ETag` forte, `X-Schema-Hash` determinístico e cabeçalho `Vary` consistente entre `200` e `304` (emitindo `Cache-Control: private` quando há atalhos dinâmicos via `DateRangeShortcutProvider` ou enriquecimento por autorização via `FilteredSchemaAuthorizationEnricher`).

---

## Os 4 Níveis Progressivos de Adoção no Runtime (`@praxisui/*`)

Uma preocupação comum ao adotar UI guiada por schema é perder flexibilidade quando uma tela exige composição executiva ou fluxo sob medida. Por isso, o runtime oficial `@praxisui/*` opera em **quatro níveis progressivos** sobre os mesmos serviços e schemas do starter:

| Nível | Como Funciona | Pacotes / Superfícies Principais |
| --- | --- | --- |
| **Nível 1 — Automático Completo** | Renderiza fluxos completos de recurso, tabelas com `@MicroVisualization`, barras de filtro inline, `@QuickFilter`, paginação cursor, exportação e ações em lote diretamente de `resourcePath` + `/schemas/filtered`. | `@praxisui/crud`, `@praxisui/table`, `@praxisui/dynamic-form`, `@praxisui/list`, `@praxisui/charts` |
| **Nível 2 — Composição & Jornadas** | Compõe cockpits executivos, portais multi-widget com conexões entre portas, assistentes multi-etapas e formulários editoriais guiados sem reescrever infraestrutura HTTP. | `@praxisui/page-builder`, `@praxisui/stepper`, `@praxisui/editorial-forms`, `@praxisui/tabs`, `@praxisui/expansion` |
| **Nível 3 — HTML/CSS Manual com Ponte Semântica** | O desenvolvedor escreve o template HTML/CSS sob medida, mas herda validações, máscaras, `optionSource`, labels e persistência de metadados do schema publicado. | `@praxisui/manual-form` + `@praxisui/metadata-editor` |
| **Nível 4 — Telas & Dossiês Customizados** | Visões altamente especializadas (como dossiês 360°, linhas do tempo, grafos e organogramas) consomem diretamente `GenericCrudService`, `SchemaMetadataClient`, `ResourceDiscoveryService` e `capabilities`. | `@praxisui/core` + componentes de domínio |

---

## Experiências Corporativas Materializadas pelo Schema

- **Quick View 360° e Gaveta Analítica:** `@ResourceIdentity`, `@ResourceReference` (`quickViewVisible`/`quickViewOrder`) e `@CalculationMemory` hidratam automaticamente cartões de inspeção rápida e gavetas com trilha de cálculo em waterfall.
- **Filtros Inteligentes e Scope Bar:** `@QuickFilter` (`@FilterCriterion`), `@UiDateRange`, `@UiRange` (com histograma `inlineDistribution`) e `@UiInlineOverlay` constroem barras de filtro com aplicação imediata ou explícita.
- **Precedência de Layout sem Conflito com Preferências Salvas:** `@FormLayout` (`x-ui.formLayout`) orienta abas, acordeão ou stepper como fallback de 4º nível (`[layoutMode]` > `[formLayout]` > `FormConfig.layout` > `x-ui.formLayout`), preservando customizações do usuário em `praxis-config-starter` (`ui_user_config`).
- **Interfaces Generativas (`A2UI v1.0`) e `/praxis/cockpit`:** agentes de IA em `praxis-config-starter` projetam superfícies generativas sobre o mesmo vocabulário semântico, enquanto o `/praxis/cockpit` embutido permite homologar qualquer endpoint sem frontend dedicado.

---

## Referências Cruzadas

- [Conceito: `@UISchema`, Annotations Tipadas e Metadados `x-ui`](ui-schema.md)
- [UI Schema vs Data Schema](ui-schema-vs-data-schema.md)
- [Dynamic Component Rendering](dynamic-component-rendering.md)
- [Guia 03 — Runtime Angular de Recursos Completo](../guides/GUIA-03-AI-FRONTEND-CRUD-ANGULAR.md)
- [Referências públicas: JSON Forms](https://jsonforms.io/) · [Formly (Angular)](https://formly.dev/)
