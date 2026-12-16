# Semantic Metadata Authoring

Use este guia quando um host precisa acelerar metadata de DTOs sem transformar a IA em geradora de
texto de dominio plausivel.

## Fronteiras

- `@Schema(description = ...)` descreve o significado de negocio do campo.
- `@UISchema` descreve apresentacao, controles, layout e comportamento de UI.
- `@DomainGovernance` descreve classificacao (`preset`, `kind`, `classification`, `dataCategory`, `complianceTags`, `reason`, `confidence`), elegibilidade de exportacao (`exportable`) e uso por IA (`@AiUsagePolicy`), sendo publicado em `x-domain-governance` e no `/schemas/domain`. Suporta `@Target({ElementType.FIELD, ElementType.METHOD, ElementType.TYPE, ElementType.ANNOTATION_TYPE})`, permitindo heranca monotônica da classe/interface para os campos. (Nota: metadados organizacionais como `owner`, `steward` e `retentionPolicy` pertencem a `GovernanceSummary` de `/schemas/domain` e a `DomainRuleDefinition` no `praxis-config-starter`, nao sendo atributos da annotation `@DomainGovernance`).
- `@DomainLineage` descreve a linhagem semantica deterministica (`attributeId`, `sourceClass`, `sourcePaths`, `sourceResourceKey`, `transformation`) de um atributo projetado em DTO a partir de uma Entidade JPA ou classe ancestral, publicada em `x-domain-governance.lineage` e validada para impedir que o DTO enfraqueca a governanca da origem (`lineage-governance-weakened`). Em DTOs, `@DomainLineage` complementa (e nao substitui) a declaracao de `@DomainGovernance`.
- `LegalTreatmentPurpose` (`legalPurpose` e `legalBasisRef` em `@UiSurface` e `@WorkflowAction`) declara a finalidade e a base legal LGPD de cada superficie de visualizacao ou comando de negocio.
- `@UISchema(preset = ...)` reduz repeticao visual, mas nao escreve descricao de dominio.

## Presets

Presets canonicos disponiveis:

- `ENTERPRISE_ID`
- `ENTERPRISE_CODE`
- `ENTERPRISE_NAME`
- `ENTERPRISE_STATUS`
- `DATE_RANGE`
- `MONETARY_AMOUNT`
- `BOOLEAN_FLAG`
- `LEGAL_DOCUMENT_REFERENCE`
- `TENANT_LABEL`
- `AUDIT_TIMESTAMP`
- `CPF_CNPJ`
- `EMAIL_CONTACT`
- `PHONE_CONTACT`
- `INTEGER_COUNTER`
- `PERCENTAGE_RATE`
- `LOCAL_DATE` (`DATE` + `DATE_PICKER`, ícone `"calendar_today"`)
- `LOCAL_DATE_TIME` (`DATE` + `DATE_TIME_PICKER`, ícone `"schedule"`)
- `ENTITY_LOOKUP` (`NUMBER` + `ENTITY_LOOKUP`, `valueField = "id"`, `displayField = "label"`, ícone `"link"`)

### Formatação Numérica (`NumericFormat.AUTO`), `YEAR`/`FRACTION`, `DateGranularity` e Opções Tipadas (`PraxisUiOptionEnum`)

- O default de `@UISchema(numericFormat = ...)` é `NumericFormat.AUTO`: campos numéricos que declarem explicitamente `NumericFormat.INTEGER` (ou usem `INTEGER_COUNTER`) sempre publicam `"numericFormat": "integer"` em `x-ui`, `NumericFormat.YEAR` formata anos civis sem separador de milhar (e exportação `"0"`), e `NumericFormat.FRACTION` promove automaticamente `x-ui.valuePresentation.type = "percentage"`, enquanto o padrão `AUTO` evita emitir `"integer"` indevidamente em campos não-inteiros.
- Controles temporais suportam `@UISchema(defaultGranularity = DateGranularity.DAY | MONTH | YEAR)` em substituição a `extraProperties`.
- Quando um `enum` passado em `@UISchema(optionEnum = MeuEnum.class)` implementa `PraxisUiOptionEnum`, o starter publica `value`, `label`, `icon` e `tone` em `x-ui.options` no formato canônico de `@UiOption` (e campos escalares com `controlType = AUTO`, sem `endpoint`/`optionSource`, são promovidos automaticamente para `select`), e `EntityLookupDescriptor.directoryBuilderFromDto(...)` detecta automaticamente esse campo (ou `@ResourceState`) para preencher `status`, `statusLabels` e `selectionPolicy` (`selectableInLookup()`).

### Anotações Estruturais Zero-Duplicação (`Table`, `Form`, `State`, `Workflow`, `Calculo`, `Contexto`)

- **Projeção Tabular (`@TableView`):** declara `columns`, `pinnedStart` e `pinnedEnd` no `ResponseDTO`, ocultando automaticamente (`tableHidden = true`) todas as demais propriedades e atribuindo `tableOrder`/`pinned`.
- **Layout, Condicionais & Visibilidade de Formulário (`@FormLayout` / `@FormLayoutSection` / `@FormLayoutStep`, `@UiFormLayout`, `@UiSection`, `@UiWhen`, `@UISchema`):** `@FormLayout` (incluindo `FormLayoutMode.AUTO`, `stepperReviewStep`, `draftPersistence` e flags de exibição por modo) organiza seções e etapas em `x-ui.formLayout`; `@UiWhen` / `@UiCondition` declara condicionais tipadas (`DISPLAY`, `REQUIRED`, `READ_ONLY`) em compilação sem duplicar JSON Logic em `@UISchema`; e `@UISchema` aceita `colSpan` (`1..12`), `sortPath` (servidor-only) e atributos condicionais legados como *escape hatch* para expressões complexas.
- **Ciclo de Vida, Draft, Contexto e Visões Temporais:** `@ResourceState` identifica o campo de estado e `initialStates`/`putMutableStates`; `@DraftCleared` zera campos protegidos/únicos automaticamente em `duplicate-draft` (`x-ui.draftCleared = true`); `@ContextScopeBinding` vincula campo ou recurso a `ScopeDimension` (`x-ui.contextBinding`); `@ResourceProgression`, `@ResourceTimeline` e `@ResourceSchedule` publicam `x-ui.progression`, `x-ui.timeline` e `x-ui.schedule` apenas em `schemaType=response`.
- **Ergonomia de Ações, Analytics, Ordenação, Bulking & Cálculo:** `@UiAnalytics` aceita nível de classe (`ElementType.TYPE`, anexando a `/stats/group-by` ou `/filter`); `@BulkEditable` e `@DefaultSortColumn` aceitam getters e componentes de `record`; `@WorkflowAction` suporta `icon`, `tone`, `modifiedFields` e `disallowedStateReason`; e `@CalculationTrail#steps` aceita etapas arbitrárias `@CalculationStep` validadas por `PraxisExpressionStaticValidator`.

### Presets de Governança (`DomainGovernancePreset`) e Meta-Anotações Compostas

Para evitar repetição de atributos LGPD/segurança e políticas de IA em cada campo, `@DomainGovernance` aceita `preset = DomainGovernancePreset.*` (qualquer atributo explícito sobrescreve o preset):

- `LGPD_PERSONAL_ID` (`PRIVACY`, `CONFIDENTIAL`, `PERSONAL`, tags `{"LGPD", "PII"}`, `exportable = false`, `visibility = MASK`)
- `LGPD_PERSONAL_CONTACT` (`PRIVACY`, `CONFIDENTIAL`, `PERSONAL`, tags `{"LGPD", "PII"}`, `exportable = true`, `visibility = MASK`)
- `LGPD_PERSONAL_DATA` (`PRIVACY`, `CONFIDENTIAL`, `PERSONAL`, tags `{"LGPD", "PII"}`, `exportable = true`, `visibility = MASK`)
- `LGPD_SENSITIVE_DATA` (`PRIVACY`, `RESTRICTED`, `SENSITIVE_PERSONAL`, tags `{"LGPD", "LGPD_ART_11", "SENSITIVE_PII"}`, `exportable = false`, `visibility = DENY`, `trainingUse = DENY`, `ruleAuthoring = DENY`, `reasoningUse = DENY`)
- `CONFIDENTIAL_FINANCIAL` (`COMPLIANCE`, `CONFIDENTIAL`, `FINANCIAL`, tags `{"LGPD", "FINANCIAL_CONFIDENTIAL"}`, `exportable = false`, `visibility = MASK`)
- `PUBLIC_TRANSPARENCY_REMUNERATION` (`COMPLIANCE`, `PUBLIC`, `FINANCIAL`, tags `{"LAI", "LGPD_ART_23", "PUBLIC_TRANSPARENCY_REMUNERATION"}`, `exportable = true`, `visibility = ALLOW`)
- `SECURITY_CREDENTIAL` (`SECURITY`, `RESTRICTED`, `CREDENTIAL`, tags `{"SECURITY", "CREDENTIAL"}`, `exportable = false`, `visibility = DENY`, `trainingUse = DENY`, `ruleAuthoring = DENY`, `reasoningUse = DENY`)
- `INTERNAL_OPERATIONAL` (`COMPLIANCE`, `INTERNAL`, `OPERATIONAL`, tags `{"INTERNAL_POLICY"}`, `exportable = true`, `visibility = ALLOW`)
- `CONFIDENTIAL_OPERATIONAL` (`SECURITY`, `CONFIDENTIAL`, `OPERATIONAL`, tags `{"INTERNAL_POLICY", "OPERATIONAL_SECURITY"}`, `exportable = true`, `visibility = SUMMARIZE_ONLY`, `reasoningUse = REVIEW_REQUIRED`)
- `LEGAL_COMPLIANCE` (`COMPLIANCE`, `INTERNAL`, `LEGAL`, tags `{"COMPLIANCE", "INTERNAL_POLICY", "REGULATORY"}`, `exportable = true`, `visibility = ALLOW`)

Além disso, `@UISchema`, `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`, `@UiWhen`, `@DomainGovernance` e `@MicroVisualization` suportam `@Target(ElementType.ANNOTATION_TYPE)`, permitindo compor meta-anotações reutilizáveis resolvidas por `ResolverUtils` (veja [Guia de Annotations Tipadas `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md)).

Exemplo:

```java
@Schema(description = "Código operacional único utilizado para identificar a unidade organizacional nas integrações de orçamento.")
@UISchema(label = "Código", preset = UISchemaPreset.ENTERPRISE_CODE)
private String code;
```

O schema publicado inclui `x-ui.presentationPreset = "enterprise-code"` e a apresentacao
semantica de leitura/lista em `x-ui.presentation`, mas a descricao continua vindo do texto humano
em `@Schema`.

## Review

Use `SemanticMetadataReviewer` para produzir relatorios de autoria e auditoria de governanca:

```java
SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

// Revisao padrao do DTO
SemanticMetadataReviewReport report = reviewer.review(MeuDTO.class);

// Revisao com gate P50 (cruzando campos RESTRICTED/SENSITIVE_PERSONAL/CREDENTIAL contra OptionSources e StatsFieldRegistry)
SemanticMetadataReviewReport fullReport = reviewer.review(MeuDTO.class, optionSourceDescriptors, statsFieldRegistry);

// Revisao estrita (promove public-private-context-field-without-governance e
// sensitive-field-without-governance de WARNING para ERROR bloqueante)
SemanticMetadataReviewReport strictReport = reviewer.reviewStrictGovernance(MeuDTO.class);

// Revisao de contrato de ordenacao fail-closed (ResponseDTO vs Entidade)
SemanticMetadataReviewReport sortReport = reviewer.reviewSortContract(MeuDTO.class, MinhaEntidade.class);

// Revisao completa do Controller e dos OptionSources:
SemanticMetadataReviewReport ctrlReport = reviewer.reviewResourceController(MeuController.class, MeuResponseDTO.class, MeuFilterDTO.class);
SemanticMetadataReviewReport regReport = reviewer.reviewOptionSourceRegistry(optionSourceRegistry);

// Revisao de fatos (@ResourceFact) e finalidade legal LGPD (@UiSurface / @WorkflowAction)
SemanticMetadataReviewReport factsAndLegalReport = reviewer.reviewResourceFacts(MeuControllerOuProvider.class);
```

O reviewer aponta:

- **Qualidade Editorial de `@Schema` e `@UISchema`:**
  - `schema-description-missing`
  - `schema-description-copies-ui-label`
  - `schema-description-derived-from-field-name`
  - `preset-without-domain-description`
- **Condicionais Tipadas (`@UiWhen` / `@UiCondition`) e JSON Logic em `@UISchema`:**
  - `uiwhen-field-unknown`, `uiwhen-value-type-incompatible`, `uiwhen-enum-value-unknown`, `uiwhen-option-value-unknown`, `uiwhen-operator-type-incompatible`, `uiwhen-operator-value-mismatch`, `uiwhen-self-reference`, `uiwhen-dependency-cycle`
  - `uiwhen-legacy-conflict`, `uiwhen-extra-property-conflict`, `uiwhen-stacked-readonly-implicit-and`, `uiwhen-prefer-typed-annotation`
  - `uischema-conditional-display-invalid`, `uischema-conditional-required-invalid`, `uischema-conditional-readonly-invalid`, `uischema-conditional-legacy-form-prefix`
- **Quick Filters, Opcoes Tipadas (`@UiOption` / `optionEnum`), Bulking, Determinacoes & Calculo:**
  - `quick-filter-target-field-not-filterable`, `quick-filter-criteria-and-filter-conflict`, `quick-filter-count-insufficient`, `quick-filter-single-field-concentration`, `quick-filter-label-sentence-like`, `quick-filter-icon-not-snake-case`
  - `uischema-options-source-conflict`, `uischema-option-duplicate-value`, `uischema-option-label-blank`, `uischema-option-label-looks-like-sentence`, `uischema-option-icon-invalid`, `uischema-option-enum-invalid`
  - `bulk-protected-field-conflicts-with-bulk-editable`, `bulk-editable-clear-requires-nullable-schema`
  - `reactive-determination-duplicate-id`, `reactive-determination-input-field-unknown`, `reactive-determination-output-field-unknown`, `reactive-determination-scope-conflict`
  - Expressões SpEL / JSON Logic em `@CalculationTrail`/`@CalculationStep`, `@MicroVisualization` e na raiz de `x-ui` (`conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly`) são validadas estaticamente por `PraxisExpressionStaticValidator` (`validateDtoClasses(...)` / `validateControllerSurfaces(...)`).
- **Governança, Sensibilidade, Linhagem (`@DomainLineage`) e Modo Estrito:**
  - `public-private-context-field-without-governance` (ERROR em `reviewStrictGovernance`)
  - `sensitive-field-without-governance` (ERROR em `reviewStrictGovernance`)
  - `sensitive-field-public-classification`
  - `sensitive-field-allows-ai-training`
  - `lineage-governance-weakened` (quando a governança do DTO é menos restritiva que a origem declarada em `@DomainLineage`)
  - `invalid-domain-lineage` (quando `sourceClass`/`sourcePaths` de `@DomainLineage` não podem ser resolvidos)
- **Proteção de Superfícies Analíticas e Lookups (`P50`):**
  - `restricted-field-in-analytics-or-option-source` (quando um campo `RESTRICTED`, `CREDENTIAL` ou `SENSITIVE_PERSONAL` é exposto em `StatsFieldRegistry` ou `OptionSourceDescriptor`)
- **Finalidade Legal LGPD (`@UiSurface` / `@WorkflowAction`) e Fatos Determinísticos (`@ResourceFact`):**
  - `legal-basis-without-legal-purpose` (`legalBasisRef` preenchido com `legalPurpose = UNSPECIFIED`)
  - `legal-purpose-without-legal-basis-ref` (`legalPurpose` regulado como `LEGAL_OBLIGATION` ou `PUBLIC_POLICY` sem `legalBasisRef`)
  - `resource-fact-authority-invalid`, `resource-fact-evaluation-phase-invalid`, `resource-fact-missing-value-policy-invalid`, `resource-fact-scope-invalid`, `resource-fact-duplicate-key`, `resource-fact-source-field-unknown`, `resource-fact-label-looks-like-sentence`, `resource-fact-icon-not-snake-case`

O reviewer nao gera descricoes. Ele apenas mostra onde a autoria humana ainda precisa decidir
significado, limites, relacoes, impacto e governanca. Combine-o com `XUiFieldSchemaRegistry` para validar as chaves publicadas em `x-ui` contra o `x-ui-field.schema.json` empacotado no starter.

## MicroVisualization e precedência efetiva

`@MicroVisualization` publica a base de `x-ui.presentation` após os presets de
`@UISchema`. Overrides explícitos em `@UISchema.extraProperties` são aplicados por
último. Prefira paths de folhas, como `presentation.visualization.tone`, para
substituir somente uma propriedade e preservar `kind`, `target` e demais dados.
Um override do objeto completo substitui esse objeto; não representa um merge de
folhas. Metadados de controle, label, validação e options continuam independentes.

Em campos anotados com `@MicroVisualization`, quando o presenter efetivo é
`microVisualization`,
`presentation.visualization.fallbackText` deve ser uma string não vazia, com texto
do domínio legível para acessibilidade e indisponibilidade do gráfico. Pode vir
de `@MicroVisualization(fallbackText = "...")` ou de `extraProperties`; a validação
ocorre após os overrides. Valor ausente, vazio ou de outro tipo impede publicar
esse schema. Um presenter alternativo explícito, como `chip`, pode substituir a
microvisualização e não exige seu fallback. O starter não inventa texto de negócio.

```java
@MicroVisualization(kind = MicroVisualizationKind.BULLET, target = 90,
        valueExpr = "row.percentualAtendimento",
        fallbackText = "Meta de atendimento: 90%")
@UISchema(extraProperties = @ExtensionProperty(
        name = "presentation.visualization.tone", value = "warning"))
private Double percentualAtendimento;
```

Neste exemplo, `row.percentualAtendimento` e `target = 90` usam a mesma escala
percentual de 0 a 100. `valueExpr` fornece o valor da linha; sem valor estático ou
expressão, o renderer não recebe o valor do bullet e usa o fallback.

### Escala comparativa (`scaleScope`), limites (`min`/`max`), sufixo (`valueSuffix`) e linhas de referência

Em tabelas analíticas e KPIs corporativos, `@MicroVisualization` e `presentation.visualization` suportam diretamente (ou por override em `extraProperties`):

- `scaleScope`: `'row'` (padrão, normaliza a série localmente por linha) ou `'page'` (sincroniza o domínio `min`/`max` entre todas as linhas visíveis da página atual na tabela para comparação justa de magnitude).
- `min` / `minExpr` e `max` / `maxExpr`: limites explícitos ou dinâmicos por linha; quando definidos na linha, têm precedência sobre os limites sincronizados de página.
- `valueSuffix` / `valueSuffixExpr`: unidade ou sufixo contextual (ex.: `"%"`, `" ms"`, `" R$"`) exibido nos HUDs e pílulas de inspeção sem alterar o valor numérico bruto.
- `target` / `targetExpr`, `baseline` / `baselineExpr` e `pointsExpr`: além de `bullet`, `target` e `baseline` também projetam linhas horizontais tracejadas de meta/referência nas famílias canônicas de séries (`line`, `area`, `column`).
- `segmentsExpr`, `itemsExpr`, `thresholdsExpr`, `ariaLabel`, `ariaLabelExpr` e `fallbackTextExpr`: permitem vincular segmentos de `stackedBar`, etapas de `processFlow`, faixas de `thresholds` e textos acessíveis diretamente a propriedades ou expressões da linha.
- `emptyText` e `emptyTextExpr`: texto exibido quando o campo é legitimamente nulo no domínio (ex.: `"Sem prazo"`), mantendo-se estritamente separado de `fallbackText` (protegido contra vazamento em células mascaradas).

O Angular consome esse contrato efetivo; não deve corrigir schemas inválidos com
texto ou regras locais. A prova do resolver não substitui validação HTTP do host
ou implantação do artefato público.

