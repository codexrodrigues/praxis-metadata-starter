# Especificacao de Metadados (x-ui) - v1.0.0

## Objetivo

- Padronizar, de forma agnostica de tecnologia, o contrato de metadados que a UI Praxis consome.
- Permitir que qualquer backend produza JSON alinhado ao contrato e valide localmente contra os JSON Schemas desta pasta.

## Escopo de validacao (JSON)

- x-ui de campo (por propriedade OpenAPI): `x-ui-field.schema.json` (também empacotado em `META-INF/praxis/spec/x-ui-field.schema.json` e validável programaticamente via `XUiFieldSchemaRegistry.findUnknownTopLevelKeys(...)` / `allowedTopLevelKeys()`)
- x-ui em nivel de operacao (por path+operation do OpenAPI): `x-ui-operation.schema.json`
- determinacoes backend reativas em formularios: `reactive-determinations.md`
- campos customizados por tenant e fatos de dominio: `custom-fields-and-resource-facts.md`
- presenca, omissao e `null` explicito em `PATCH` tipados: `PARTIAL-UPDATE-PRESENCE.md`
- x-ui.resource no payload final consumido pela UI (`/schemas/filtered`): `x-ui-resource.schema.json`
- x-ui.analytics como draft validavel: `x-ui-analytics.schema.json`
- x-ui.chart como draft validavel: `x-ui-chart.schema.json`
- checklist de publicacao do draft: `x-ui-chart-publication-checklist.md`
- catalogo semantico de dominio: `domain-catalog.md`

## Especificações complementares e RFCs

- Conceitos fundamentais e guia de annotations tipadas: [Hub de Conceitos Fundamentais](../concepts/index.md) e [Guia Prático de Annotations Tipadas `x-ui`](../guides/TYPED-XUI-ANNOTATIONS-GUIDE.md)
- Operações em lote metadata-driven: [lifecycle governado](BULK-OPERATION-LIFECYCLE.md) especifica provider, perfil efetivo, composição e publication/suspension duráveis do descriptor.
- Capacity bulk: [ocupação e provas operacionais](BULK-CAPACITY-OCCUPANCY.md) documenta instalação, isolamento de ocupação e limites de execução.
- Administração local de capacidade: [contrato e roteiro operacional](BULK-CAPACITY-LOCAL-ADMINISTRATION.md), com `INSPECT` e `FENCE` explícitos.
- Charts metadata-driven: `x-ui-chart-rfc.md`
  - define a direcao canonica de `x-ui.chart` como extensao governada da plataforma
  - complementado por `x-ui-chart.schema.json` como draft validavel inicial
  - publicacao assistida por `x-ui-chart-publication-checklist.md`, com gates minimos de contrato, host operacional e consumo pelo runtime oficial
- Analytics semantics metadata-driven: `x-ui-analytics-rfc.md`
  - define a direcao canonica de `x-ui.analytics` como projecao semantica analitica de operacao
  - usa `projections[]` para manter a neutralidade de `praxis.stats`
  - convive com `x-ui.chart`, que permanece como especializacao opcional
- Option sources metadata-driven: `x-ui-option-source-rfc.md`
  - documenta a arquitetura de referência para fontes de opções derivadas (`x-ui.optionSource`), já publicada e consumida entre o starter e o runtime Angular (`OptionSourceRegistry` / `EntityLookupDescriptor`)
- Domain catalog AI-operable: `domain-catalog.md`
  - define `/schemas/domain` como vocabulario semantico derivado de actions, surfaces, option sources e schemas
  - documenta `x-domain-governance` como materializacao OpenAPI de `@DomainGovernance`
  - separa governanca de dominio do contrato estrutural de `/schemas/filtered`

## Vocabulario (resumo)

- Campo (x-ui por propriedade)
  - Identificacao/Apresentacao: `name`, `label`, `description`, `group`, `order`, `width`
  - Tipo/Componente: `type` (enum), `controlType` (enum), `placeholder`, `defaultValue`
  - Estado/Validacao: `disabled`, `readOnly`, `editable`, `unique`, `mask`, `sortable`, `filterable`
  - Visibilidade: `hidden`, `tableHidden`, `formHidden`
  - Acesso contextual: `fieldAccess{ visibleForAuthorities?, editableForAuthorities?, reason? }` declara politica de leitura/edicao por authority canonica para renderizacao runtime e validacao backend do host; `reason` e explicativo e nao e politica suficiente sozinho
  - Dependencias/Condicionais: `conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly`, `conditionalValidation[]`, `dependentField`, `resetOnDependentChange`
    - `dependentField` e legado/condicional; cascata de option-source deve usar `optionSource.dependsOn`.
    - `conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly` e `conditionalValidation[].condition` publicam Json Logic canonico, validado no backend contra a matriz de operadores do runtime Angular, incluindo aridade e shape basico de argumentos literais. DSL textual e condicionais JSON Schema nao fazem parte do contrato `x-ui`. No Java, `@UiWhen` / `@UiCondition` (`PLAT-EVO-H`, ver [RFC de Annotations Condicionais Tipadas](../technical/TYPED-XUI-CONDITIONAL-ANNOTATIONS-RFC.md)) compilam para exatamente esse mesmo contrato wire JSON Logic e sao auditados estaticamente por `SemanticMetadataReviewer` e `PraxisExpressionStaticValidator`.
    - `conditionalValidation[]` e contrato `x-ui` JSON/config-driven: cada regra publica `condition` em Json Logic serializavel e `validators` declarativos. DTOs Java podem materializar esse contrato por `extraProperties` estruturado, mas o starter nao promove uma annotation Java rica como fonte primaria para regras Json Logic complexas.
    - Eventos de campo nao devem virar callbacks genericos ou scripts locais no `x-ui`.
      Quando a mudanca de um campo precisa recarregar opcoes de outro, publique a
      cascata como `optionSource.dependsOn` e, quando necessario, `dependencyFilterMap`.
      Quando a mudanca representa comando de negocio, modele endpoint real e `@WorkflowAction`.
  - Layout/Icone: `hint`, `helpText`, `tooltipOnHover`, `icon*`
  - Selecao/Opcaoes: `options[]`, `endpoint`, `valueField`, `displayField`, `multiple`, `emptyOptionText`
    - No runtime Angular, a UI Praxis normaliza esses campos para `resourcePath`, `optionValueKey` e `optionLabelKey`.
    - Quando publicado, `optionSource` e a forma canonica de descrever fontes derivadas de options; `endpoint` permanece como contrato de options remotas diretas.
    - `optionSource.dependsOn` e a origem canonica de cascata metadata-driven; `optionSource.dependencyFilterMap` explicita o mapeamento dependencia -> chave de filtro quando necessario.
  - Atalhos de periodo: `shortcuts[]`, `inlineQuickPresets` e `inlineOverlay`
    - `shortcuts[]` aceita identificadores built-in oficiais (`today`, `yesterday`, `thisWeek`, `lastWeek`, `thisMonth`, `lastMonth`, `thisYear`, `lastYear`) e presets estaticos resolvidos pelo backend/dominio para `dateRange` e `inlineDateRange`.
    - Presets estaticos usam `id`, `label`, `startDate`, `endDate`, `timeZone?`, `icon?`, `description?`, `tone?`, `effectiveFrom?` e `effectiveTo?`.
    - `startDate`, `endDate`, `effectiveFrom` e `effectiveTo` usam data civil `YYYY-MM-DD`; regras fiscais, legais, eleitorais, feriados e dias contaveis devem ser resolvidas antes da publicacao.
    - `inlineQuickPresets.position` aceita `auto`, `footer`, `start` e `end`; `start/end` sao posicoes logicas e devem respeitar RTL no consumidor.
    - O JSON publicado pelo backend MUST NOT conter `calculateRange`, callbacks, scripts ou expressoes de regra de negocio executadas no frontend.
  - Numerico: `numericFormat` (enum), `numericStep`, `numericMin`, `numericMax`, `numericMaxLength`
  - Faixas monetarias (`priceRange` / `inlineCurrencyRange`): `currency`, `currencyPosition`, `showCurrencySymbol`, `decimalPlaces`, `locale`, `thousandsSeparator`, `decimalSeparator`, `allowNegative`, `inlinePanelTitle`, `inlinePanelIcon`, `inlinePanelIconColor`, `showAnchors`, `showTicks`, `showInlineInputs`, `sliderStep`, `shiftStep`, `minDistance`, `maxDistance`, `requireTwoBounds`, `operatorModes`, `defaultOperatorMode`, `inputMinLabel`, `inputMaxLabel`, `inputExactLabel`, `quickPresets[]`, `quickPresetsAuto`, `quickPresetsLabels`, `marks[]`, `semanticBands[]` e `inlineDistribution`
  - Apresentacao de valor: `valuePresentation{ type, style?, format?, currency?, number? }` como contrato canonico de display/read-only para valores escalares
  - Apresentacao visual readonly/list/table-cell: `presentation{ presenter, tone?, appearance?, icon?, label?, prefix?, suffix?, tooltip?, valuePresentation?, visualization?, interactions? }`; consumidores podem materializar como `chip`, `badge`, `status`, `iconValue` ou microvisualizacao sem alterar o valor bruto usado para sort/filter/export. `label` representa texto fixo opcional da apresentacao; omita `label` quando o consumidor deve exibir o valor da linha/campo. `prefix` e `suffix` sao afixos visuais, como `#` em codigos corporativos. `interactions` aceita flags booleanas (`copy`, `details`, `expand`, `link`) e o binding opcional `quickView` (objeto nao vazio, alinhado a `ResourceQuickViewBinding`).

### Matriz canonica de tons semanticos e superficies (`x-ui.presentation`)

- Tons semanticos aceitos pelo starter e pelo JSON Schema:
  - **7 tons canonicos:** `neutral`, `primary`, `secondary`, `info`, `success`, `warning`, `danger`.
  - **4 aliases normalizados no runtime `@praxisui/core` (`normalizeTone`):** `muted -> neutral`, `positive -> success`, `critical | negative -> danger`.
- Correspondencia entre superficies oficiais (`Table`, `Quick View`, `FieldShell`, `List` e `microVisualization`):
  - **Celulas de tabela (`@praxisui/table`):** `badge`/`chip` mapeiam `neutral/muted -> basic`, `danger/critical/negative -> warn`, preservando `primary`, `secondary`, `accent`, `info`, `success`, `warning`; renderer `icon` suporta `text`, `textField`, `prefix`, `suffix`, `tooltip` e `quickView`.
  - **Quick View (`@praxisui/dialog`):** `summaryItems[].tone` aplica `data-tone` para os 7 tons canonicos; itens LGPD mascarados suprimem badges de tom semantico e acoes de copia, exibindo o selo de governanca e `maskReason`.
  - **Fichas e drawers readonly (`FieldShell` em `@praxisui/dynamic-fields`):** materializam `data-presentation-tone`, `data-presentation-appearance` (`plain | soft | outlined | filled`), `icon`, `prefix`/`suffix` (sem afixos sobre valores vazios ou mascarados) e hidratam `@MicroVisualization` a partir de `*Expr` ou do valor do controle (com supressao visual para campos mascarados).
  - **Exemplo neutro:** `{ "presenter": "chip", "tone": "secondary", "appearance": "soft", "interactions": { "quickView": { "resourceKey": "workforce.employees", "surfaceId": "detail" } } }`.
  - Validacao (top-level): `required`, `minLength`, `maxLength`, `min`, `max`, `pattern`, `range`, mensagens (`*Message`), alem de `email`, `url`, `matchField`, `uniqueValidator`, `customValidator`, `asyncValidator`, `minWords`, `validationTrigger(s)`, `validationDebounce`, `showInlineErrors`, `errorPosition`
  - Validacao agrupada: bloco `validation{}` com chaves basicas quando o produtor optar por agrupar regras no mesmo namespace
- Operacao (x-ui por operacao)
  - `displayColumns` (string[]), `displayFields` (string[]), `filterFields` (string[]), `responseSchema` (string), `relatedEntitiesEndpoints` (string[]), `analytics`, `reactiveDeterminations`
  - `reactiveDeterminations[]` publica somente bindings estruturais tenant-neutral para capabilities POST resolvidas pelo OpenAPI canônico
- Analytics (x-ui.analytics)
  - `projections[]`
  - cada projection define `id`, `intent`, `source`, `bindings`, `defaults`, `presentationHints` e `interactions`
  - a escolha de apresentacao continua no runtime consumidor
- Recurso (x-ui.resource)
  - `idField` (string), `idFieldValid` (boolean), `idFieldMessage?` (string, opcional)
  - `readOnly` (boolean)
  - `capabilities` (mapa boolean com chaves conhecidas: `create`, `update`, `delete`, `options`, `byId`, `all`, `filter`, `cursor`; valores adicionais MAY existir e DEVEM ser boolean)
  - `identity?` declara, somente em schemas de resposta, a identidade estruturada do registro: `keyField?`, `titleField?`, `metadataFields?`, `displayLabelField?` e diagnostico `valid/invalidFields/message`
  - os campos de `identity` referenciam propriedades reais do schema; runtimes MUST NOT inferir esses papeis por nome de propriedade nem decompor `displayLabel`
- Chart (x-ui.chart)
  - `version`, `kind`, `preset`, `source`, `orientation`
  - `dimensions`, `metrics`, `aggregations`, `filters`, `sort`, `limit`
  - `metrics[].seriesKind`, `metrics[].axis`, `metrics[].color`
  - `gauge.scale.min`, `gauge.scale.max`
  - `state`, `events`, `legend`, `labels`, `tooltip`, `theme`
- Domain governance (`x-domain-governance` por propriedade OpenAPI)
  - `annotationType`, `classification`, `dataCategory`, `complianceTags`
  - `aiUsage.visibility`, `aiUsage.trainingUse`, `aiUsage.ruleAuthoring`, `aiUsage.reasoningUse`
  - `reason`, `source`, `confidence`

## Tipos e Enums

- `type` (FieldDataType): `text | number | email | date | password | file | url | boolean | json`
- `controlType` (FieldControlType): ver enum completo no JSON Schema
- `numericFormat` (NumericFormat): `integer | year | decimal | currency | scientific | time | date | date-time | duration | number | fraction | percent` (sentinela padrão `auto` não é emitida)
- `x-ui.chart.kind`: `bar | combo | horizontal-bar | line | pie | donut | area | stacked-bar | stacked-area | scatter | funnel | pyramid | treemap | gauge`
- `x-ui.chart.source.kind`: `praxis.stats | derived`
- `x-ui.analytics.intent`: `ranking | trend | distribution | composition | comparison | correlation`
- `x-ui.analytics.source.operation`: `group-by | timeseries | distribution | comparison`
- `x-ui.analytics.presentationHints.preferredFamilies`: `chart | analytic-table | kpi | summary-list`
- `x-ui.analytics.governance.policyRefs[]`: identidade/versionamento da policy,
  papel, campo de resultado e atestacao opcional; nunca thresholds ou expressoes
- `x-ui.optionSource.type`: `RESOURCE_ENTITY | DISTINCT_DIMENSION | CATEGORICAL_BUCKET | LIGHT_LOOKUP | STATIC_CANONICAL`
- `x-ui.fieldAccess.*ForAuthorities`: authorities canonicas do host, alinhadas ao contexto de seguranca usado por surfaces/actions. Elas nao sao automaticamente equivalentes a `x-ui.resource.capabilities` ou ao runtime context `capabilities` sem mapeamento explicito do host
- `x-ui.shortcuts[].tone`: `neutral | info | success | warning`
- `x-ui.inlineQuickPresets.position`: `auto | footer | start | end`
- `x-ui.inlineOverlay.applyMode`: `auto | explicit | immediate | onDone | confirm`
- `x-domain-governance.annotationType`: `privacy | security | compliance`
- `x-domain-governance.classification`: `public | internal | confidential | restricted`
- `x-domain-governance.dataCategory`: `credential | sensitive_personal | personal | financial | operational | legal`
- `x-domain-governance.aiUsage.*`: `allow | deny | mask | review_required | summarize_only`

## Obrigatoriedade e Defaults

- Campo (x-ui): nao ha campos obrigatorios universais. A UI consegue inferir `type/controlType` por heuristica, mas recomenda-se prover ao menos `type` e `label`.
- Operacao (x-ui): todos opcionais; sugerem preferencias de renderizacao.
- Analytics (x-ui.analytics):
  - MUST conter `projections[]`
  - cada projection MUST conter `id`, `intent`, `source` e `bindings.primaryMetrics`
  - MUST NOT fixar renderer, engine ou layout
- Recurso (x-ui.resource): MUST conter `idField`, `idFieldValid`, `readOnly`, `capabilities`; `idFieldMessage` e opcional e presente quando `idFieldValid=false`. Em schemas de resposta, `identity` e opt-in e, quando presente, MUST conter `valid` e ao menos `keyField`, `titleField` ou `displayLabelField`; schemas de request MUST NOT publica-lo.
- Chart (x-ui.chart):
  - MUST conter `version`, `kind` e `source`
  - quando `source.kind = "praxis.stats"`, MUST conter `source.resource` e `source.operation`
  - quando `source.operation = "timeseries"`, MUST conter `source.options.granularity`
  - `gauge` MUST conter uma dimensao, exatamente uma metrica e `gauge.scale`; com `praxis.stats`, MUST usar `group-by` e `source.options.limit=1`

## Precedencia (normativa)

No `CustomOpenApiResolver.resolveSchemaWithPrecedence`, a precedência efetiva segue esta ordem:

1. Defaults de `@UISchema` (ou equivalente no backend)
2. Deteccao automatica (OpenAPI type/format/enum + heuristicas por nome e `@Filterable` range)
2.5. `UISchemaPreset` + `@MicroVisualization`
3. Valores explicitos de `@UISchema`
4. Bean Validation (ex.: `@NotNull`, `@NotBlank`, `@Size`, `@Min`, `@Max`, `@Pattern`, `@Email` -> chaves de validacao no `x-ui`)
4.2. Annotations tipadas `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange` e `@UiInlineOverlay`
4.5. `valuePresentation` (ex.: `NumericFormat.FRACTION` -> `percentage`)
4.6. `@ResourceReference` (binding de Quick View / superfície relacionada)
5. `extraProperties`/`custom.*` (precedencia maxima, seguido por herança via `FilterFieldMetadataInheritanceSupport`)

- Para display/read-only, `valuePresentation` define formatacao escalar; `presentation` define a semantica visual readonly/list/table-cell; `format` permanece como override explicito quando presente no consumidor.

## Normas (MUST/SHOULD/MAY)

- MUST: chaves canonicas devem seguir tipos/semantica dos JSON Schemas.
- SHOULD: extensoes privadas usarem o prefixo `custom.`.
- MUST: `capabilities` conter apenas valores boolean; chaves adicionais sao permitidas.
- SHOULD: publicar `x-ui.valuePresentation` para campos escalares de exibicao quando a intencao semantica estiver clara.
- SHOULD: publicar `x-ui.presentation` quando a semantica canonica do campo exigir materializacao visual em listas ou tabelas, como siglas em chip, categorias em badge ou codigo/unidade com `prefix`/`suffix` e `tooltip`.
- SHOULD: publicar `x-ui.presentationRules` (array ordenado de `{ when, set | effect }`) quando a apresentacao visual em modo somente leitura ou celula de tabela depender de outros campos do registro (validado `fail-closed` contra Json Logic canonico e `#/properties/presentation`). Em superficies tabulares e de resumo (`first-match`), vence a primeira regra satisfeita; `presentationRules` nunca alteram o valor bruto usado em ordenacao, filtro, exportacao ou envio de formulario.
- MUST NOT: publicar `x-ui.valuePresentation` automatico para ranges, selecoes, arrays, objects ou IDs semanticos sem override explicito.
- MUST NOT: usar `x-ui.icon` isolado como instrucao global para renderizar icone em celula; icone de celula deve vir de `x-ui.presentation.icon` combinado com `presentation.presenter`.
- MUST NOT: sobrecarregar `x-ui.valuePresentation` para chips, badges ou prefixos visuais.
- MUST: preservar semantica textual para codigos, documentos e identificadores numericos de legado quando o backend declarar `x-ui.type=text`, controle textual ou mascara textual. Nesses casos, o OpenAPI pode continuar publicando transporte numerico, mas a UI nao deve receber `valuePresentation` numerico automatico.
- SHOULD: `/schemas/filtered` enviar `ETag` forte e `X-Schema-Hash` e expor via `Access-Control-Expose-Headers`.
- SHOULD: publicacoes de `x-ui.chart` explicitar restricoes executaveis do runtime oficial sem criar contrato paralelo.
- SHOULD: publicacoes de `x-ui.analytics` manterem a semantica estritamente analitica, sem reempacotar detalhes especificos de chart.
- SHOULD: hosts self-describing declararem governanca sensivel com `@DomainGovernance` em vez de depender apenas de heuristicas por nome de campo.
- SHOULD: campos corporativos com restricao de leitura ou edicao publicarem `x-ui.fieldAccess`; o frontend pode usar o bloco para UX condicional quando houver evaluator/mapeamento confiavel, mas o backend continua responsavel por aplicar a autorizacao efetiva.
- MUST: `x-ui.fieldAccess`, quando presente, conter `visibleForAuthorities` ou `editableForAuthorities`; `reason` sozinho e apenas explicacao e nao define politica executavel.
- MUST: atalhos corporativos de `dateRange` e `inlineDateRange` publicarem apenas periodos estaticos resolvidos ou ids built-in oficiais (`today`, `yesterday`, `thisWeek`, `lastWeek`, `thisMonth`, `lastMonth`, `thisYear`, `lastYear`); callbacks como `calculateRange` pertencem a composicao TypeScript local e nao ao JSON `x-ui`.
- MUST: o payload de filtro continuar representado por datas resolvidas (`startDate`, `endDate`); um id de atalho pode apoiar observabilidade, mas nao substitui o intervalo.
- MAY: incluir `specVersion` em um envelope/meta do payload para auditoria.

## Versionamento da especificacao

- `specVersion`: `1.0.0`. SemVer:
  - `MAJOR`: alteracoes incompativeis
  - `MINOR`: adicoes retrocompativeis
  - `PATCH`: correcoes editoriais e ajustes de descricao

## Arquivos (machine-readable)

- `x-ui-field.schema.json` - valida x-ui de campo
- `x-ui-operation.schema.json` - valida x-ui por operacao
- `reactive-determinations.md` - define o SPI, a projecao fechada e a fronteira tenant-neutral de `x-ui.reactiveDeterminations`
- `x-ui-resource.schema.json` - valida x-ui.resource no payload final
- `x-ui-analytics.schema.json` - valida o draft inicial de `x-ui.analytics`
- `x-ui-chart.schema.json` - valida o draft inicial de `x-ui.chart`

## Drafts e RFCs

- `x-ui-analytics-rfc.md` - proposta canonica para `x-ui.analytics`, separando capacidade analitica, projecao semantica e especializacao opcional de chart
- `x-ui-chart-rfc.md` - proposta canonica para `x-ui.chart`, separando semantica de plataforma de runtime Angular e detalhes de engine
- `x-ui-chart-publication-checklist.md` - gates minimos para publicar o draft `0.1.0` sem drift imediato entre starter, quickstart e `@praxisui/charts`
- `x-ui-option-source-rfc.md` - proposta canonica para `x-ui.optionSource`, separando recursos CRUD, fontes derivadas de options e backend interno de stats/distinct values
- `x-ui-field.schema.json` - ja aceita o bloco draft `optionSource` para validacao documental inicial, sem pressupor rollout completo no runtime
- `domain-catalog.md` - contrato narrativo de `/schemas/domain`, incluindo governanca explicita por `x-domain-governance`

## Exemplos e Fixtures

- Em `examples/` convivem dois tipos de artefato:
  - fixtures de validacao de schema, usados como base para CI e smoke local
  - exemplos canonicos de documentacao, usados para explicar o contrato esperado
- Fixtures de validacao:
  - `examples/x-ui-field.valid.json`
  - `examples/x-ui-field.invalid.json`
  - `examples/x-ui-field-field-access-reason-only.invalid.json`
  - `examples/x-ui-field-option-source-resource.valid.json`
  - `examples/x-ui-field-option-source-distinct.valid.json`
  - `examples/x-ui-field-option-source.invalid.json`
  - `examples/x-ui-field-date-range-shortcuts.valid.json`
  - `examples/x-ui-field-date-range-shortcuts.invalid.json`
  - `examples/x-ui-operation.valid.json`
  - `examples/x-ui-operation.invalid.json`
  - `examples/x-ui-resource.valid.json`
  - `examples/x-ui-resource.invalid.json`
  - `examples/x-ui-analytics.valid.json`
  - `examples/x-ui-analytics.invalid.json`
  - `examples/x-ui-chart.valid.json`
  - `examples/x-ui-chart.invalid.json`
  - `examples/x-ui-chart-funnel.valid.json`
  - `examples/x-ui-chart-pyramid.valid.json`
  - `examples/x-ui-chart-funnel.invalid.json`
  - `examples/x-ui-chart-treemap.valid.json`
  - `examples/x-ui-chart-treemap.invalid.json`
  - `examples/x-ui-chart-gauge.valid.json`
  - `examples/x-ui-chart-gauge-multiple-metrics.invalid.json`
  - `examples/x-ui-chart-gauge-missing-scale.invalid.json`
  - `examples/x-ui-chart-gauge-limit.invalid.json`
  - `examples/x-ui-chart-scatter-grouped-metrics.valid.json`
  - `examples/x-ui-chart-scatter-missing-metrics.invalid.json`
  - `examples/x-ui-chart-scatter-too-many-metrics.invalid.json`
- Exemplos canonicos de documentacao:
  - `examples/canonical-payload.json` - payload ilustrativo combinando campo, operacao e recurso
  - `examples/x-ui-chart.valid.json` - exemplo valido do draft inicial de `x-ui.chart`

## Observacoes

- `schemaId`, `ETag` e `X-Schema-Hash` sao praticas recomendadas para cache/304 e compoem a identidade de schema, mas nao fazem parte da validacao JSON desta pasta.
- O draft `x-ui.chart` esta pronto para publicacao controlada, mas continua em estado `draft` e deve ser tratado como contrato em evolucao.
- A primeira onda do draft amplia o contrato para `horizontal-bar`, `stacked-area` e `scatter`; a segunda onda introduz `combo` com semantica de serie por metrica; a terceira onda publica `funnel` e `pyramid` com ao menos uma dimensao e exatamente uma metrica; a quarta onda permite scatter agrupado com duas medidas, mantendo o modo simples de uma metrica; a quinta onda publica `treemap` como composicao categorial de uma dimensao e exatamente uma metrica; a sexta onda publica `gauge` escalar com um bucket, uma metrica e escala explicita.
- O runtime Angular oficial deve explicitar honestamente quando alguma parte do contrato ainda for mais ampla que a implementacao atual.
