# Dynamic Component Rendering (Renderização Dinâmica em Runtime)

## Definição

**Dynamic Component Rendering** é a capacidade de o cliente selecionar, instanciar, hidratar e compor componentes visuais em tempo de execução a partir de contratos semânticos (`controlType`, `valuePresentation`, `presentation`, `presentationRules`, `optionSource`, `microVisualization`, `calculationMemory`, `x-ui.chart`), sem templates HTML estáticos acoplados a cada campo de cada entidade.

---

## Como o `praxis-metadata-starter` Alimenta a Renderização Dinâmica

O starter publica em `/schemas/filtered`, `/schemas/surfaces`, `/schemas/actions` e `/{resource}/capabilities` todos os sinais necessários para múltiplos renderizadores em runtime:

### 1. Controles de Entrada Especializados (79 `FieldControlType`)
- **Formulários e diálogos:** mapeia intenções como `INPUT`, `TEXTAREA`, `SELECT`, `SEARCHABLE_SELECT`, `ASYNC_SELECT`, `AUTO_COMPLETE`, `DATE_PICKER`, `DATE_TIME_PICKER`, `CURRENCY_INPUT`, `CPF_CNPJ_INPUT`, `PHONE`, `TOGGLE`, `CHECKBOX`, `BUTTON_TOGGLE`, `CRON_BUILDER` e `FILE_UPLOAD`.
- **Lookups corporativos (`ENTITY_LOOKUP` + `EntityLookupDescriptor`):** conecta seletores a `x-ui.optionSource` com `/options/filter` e `/options/by-ids`, diálogo de busca com colunas configuradas (`LookupDialogDescriptor`), regras de elegibilidade (`LookupSelectionPolicy`), pré-visualização em drawer 360° (`LookupDetailDescriptor`) e cascatas declarativas (`dependsOn` + `dependencyFilterMap`).
- **Família compacta `INLINE_*` (`@UiInlineOverlay` + `@UiDateRange` + `@UiRange`):** resolve filtros inline em barras de pesquisa (`INLINE_ENTITY_LOOKUP`, `INLINE_CURRENCY_RANGE` com histograma `inlineDistribution` e `operatorModes`, `INLINE_DATE_RANGE` com atalhos dinâmicos via `DateRangeShortcutProvider`, `INLINE_RELATIVE_PERIOD`, `INLINE_MULTISELECT`, etc.).

### 2. Renderizadores de Leitura, Tabela e Explicabilidade
- **Formatação escalar (`valuePresentation` + `@UiFormat`):** formata moeda, percentual, data, ano sem separador de milhar (`NumericFormat.YEAR`), inteiro (`NumericFormat.INTEGER`), booleano e texto mascarado preservando o valor bruto para ordenação e exportação.
- **Invólucros e regras visuais (`@UiPresentation` + `presentationRules`):** materializa `badge`, `chip`, `status`, `iconValue` e regras visuais dinâmicas em JSON Logic (*first-match* avaliado em runtime).
- **Micro-visualizações in-cell (`@MicroVisualization` + `@Threshold`):** renderiza `BULLET`, `RADIAL`, `HARVEY_BALL`, `STACKED_BAR`, `COMPARISON`, `DELTA` e `PROCESS_FLOW` dentro de células e cartões, respeitando `emptyText` (quando nulo legítimo) separado de `fallbackText` (protegido contra vazamento em células mascaradas).
- **Memória de cálculo (`@CalculationMemory`):** hidrata automaticamente a gaveta analítica com decomposição passo a passo em waterfall (`@CalculationTrail` + `@CalculationStep`).

### 3. Gráficos, Superfícies Compostas, Interfaces Generativas e Cockpit
- **Gráficos declarativos (`x-ui.chart` + `@UiAnalytics`):** `@praxisui/charts` renderiza séries conectadas a `praxis.stats` com *cross-filter* tipado e abertura de detalhe (`recordOpen`).
- **Composição de páginas e master-detail:** `@praxisui/page-builder` conecta widgets por portas declaradas, enquanto `relatedResource` renderiza coleções filhas em abas e drawers 360°.
- **Interfaces generativas (`A2UI v1.0`) e badges epistêmicos:** o plano de controle (`praxis-config-starter`) projeta interfaces incrementais para agentes de IA usando o mesmo vocabulário, exibindo badges epistêmicos (`EpistemicKind`) sobre resultados estatísticos e contrafactuais.
- **Prova imediata no backend (`/praxis/cockpit`):** o Cockpit embarcado utiliza esses metadados em tempo real para materializar tabelas, filtros, formulários, gráficos e diálogos de `@WorkflowAction` sem frontend dedicado.

---

## Referências Cruzadas

- [Conceito: `@UISchema`, Annotations Tipadas e Metadados `x-ui`](ui-schema.md)
- [Heurística de `FieldControlType` e Catálogo de Controles](CONTROLTYPE-HEURISTICA.md)
- [Headless UI, Tokens Semânticos e Design Systems](headless-ui-and-design-systems.md)
- [Schema-driven UI](schema-driven-ui.md)
- [Referências públicas: Angular Dynamic Component Loader](https://angular.dev/guide/components/programmatic-rendering) · [Web Components](https://developer.mozilla.org/en-US/docs/Web/API/Web_components)
