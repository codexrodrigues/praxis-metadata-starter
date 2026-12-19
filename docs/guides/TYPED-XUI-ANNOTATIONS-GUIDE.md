# Guia Prático — Annotations Tipadas de Metadados `x-ui` (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`, `@UiWhen`)

Este guia descreve como declarar formatação escalar, configurações de faixa numérica/temporal, apresentação declarativa de leitura/tabela, atalhos de intervalo de datas (estáticos e dinâmicos por requisição), overlays inline e regras condicionais declarativas usando annotations Java tipadas — eliminando JSON escapado e strings soltas em `@UISchema(extraProperties = ...)` e `@UISchema(conditional*)`.

Especificações técnicas completas: [`TYPED-XUI-FIELD-METADATA-ANNOTATIONS-RFC.md`](../technical/TYPED-XUI-FIELD-METADATA-ANNOTATIONS-RFC.md), [`TYPED-XUI-CONDITIONAL-ANNOTATIONS-RFC.md`](../technical/TYPED-XUI-CONDITIONAL-ANNOTATIONS-RFC.md) e [`x-ui-field.schema.json`](../spec/x-ui-field.schema.json).

---

## 1. Visão Geral das Annotations e Precedência

| Annotation | Alvo principal | Contrato publicado em `x-ui` |
|---|---|---|
| `@UiFormat` | Campos monetários, decimais, numéricos escalares/faixa e temporais | `currency`, `locale`, `currencyPosition`, `showCurrencySymbol`, `decimalPlaces`, `allowNegative`, `displayFormat` (+ inferência de `valuePresentation`) |
| `@UiRange` | `PRICE_RANGE`, `INLINE_CURRENCY_RANGE`, `RANGE_SLIDER`, `INLINE_RANGE`, `SLIDER` | `quickPresets`, `quickPresetsAuto`, `operatorModes`, `defaultOperatorMode`, `marks`, `semanticBands`, `inlinePanelTitle`, `sliderStep`, `minDistance`, etc. |
| `@UiPresentation` | Colunas/campos de exibição (badges, chips, booleanos, ícones, afixos, interações) | `presentation.*` (com merge não-destrutivo sobre `@MicroVisualization` e atributos de `@UISchema`) |
| `@UiDateRange` | `DATE_RANGE`, `DATE_TIME_RANGE`, `INLINE_DATE_RANGE`, `INLINE_PERIOD_RANGE`, `INLINE_YEAR_RANGE`, `INLINE_MONTH_RANGE` | `shortcuts` (built-ins + estáticos `@UiDateRangePreset`) e `inlineQuickPresets` |
| `@UiInlineOverlay` | Qualquer controle `INLINE_*` (`INLINE_CURRENCY_RANGE`, `INLINE_ENTITY_LOOKUP`, `INLINE_MULTISELECT`, `INLINE_DATE_RANGE`, ...) | `inlineOverlay` (`applyMode`, `actions.apply`, `actions.cancel`, `actions.clear`) |
| `@UiWhen` / `@UiCondition` (`@Repeatable(UiWhens.class)`) | Campos de formulário, DTOs e estereótipos que governam visibilidade, obrigatoriedade ou somente leitura | `conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly` (em JSON Logic canônico na raiz de `x-ui`) |

### Ordem de Precedência e Estereótipos Compostos

Todas as seis annotations possuem `@Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})` e suportam **estereótipos de domínio** compostos no projeto host:

1. Estereótipos mais profundos / meta-annotations (ex.: `@BrlCurrency` anotada com `@UiFormat(currency = "BRL", locale = "pt-BR", decimalPlaces = 2)` ou `@OnlyForLegalEntity` anotada com `@UiWhen(...)`).
2. Annotation tipada declarada diretamente no campo/getter/componente de `record`: nas annotations de valor único (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`), faz **merge por atributo** sobrescrevendo apenas os atributos explícitos; já em **`@UiWhen` (`@Repeatable`)**, declarações repetidas em efeitos ortogonais coexistem livremente e declarações que compartilham o mesmo `UiConditionEffect` são compostas deterministicamente via `and` (com deduplicação de cláusulas idênticas, do estereótipo mais profundo para a declaração direta).
3. `@UISchema(extraProperties = ...)` (e atributos legados `conditionalDisplay`/`conditionalRequired`/`conditionalReadOnly` de `@UISchema`): mantêm precedência de *escape hatch* para JSON Logic complexo, porém declarar o mesmo atributo ou `UiConditionEffect` em ambos gera falha *fail-closed* no `CustomOpenApiResolver` e `ERROR` no `SemanticMetadataReviewer`.

---

## 2. `@UiFormat` — Formatação Escalar, Temporal e Herança em Filtros

Use `@UiFormat` diretamente em campos escalares (`BigDecimal`, `LocalDate`, `OffsetDateTime`) ou de filtro em vez de `extraProperties` manuais:

```java
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@UiFormat(currency = "BRL", locale = "pt-BR", decimalPlaces = 2)
public @interface BrlCurrency {}
```

Sobrescrevendo apenas a precisão decimal no DTO:

```java
@Schema(description = "Valor unitário de referência do item na tabela de custos.")
@UISchema(label = "Valor unitário", controlType = FieldControlType.CURRENCY_INPUT)
@BrlCurrency
@UiFormat(decimalPlaces = 4) // herda currency="BRL" e locale="pt-BR" do estereótipo
private BigDecimal unitCost;
```

- **Promoção de `valuePresentation`:** quando um campo numérico escalar publica `x-ui.currency` via `@UiFormat(currency = ...)` (mesmo sem `preset = MONETARY_AMOUNT` ou `numericFormat = CURRENCY`), o `CustomOpenApiResolver` promove automaticamente `x-ui.valuePresentation.type = "currency"`. Em campos de faixa/array ou `input` textual puro, `valuePresentation` não é mutado.
- **Herança automática para `FilterDTO`:** o `FilterFieldMetadataInheritanceSupport` herda do `ResponseDTO` (ou de campos irmãos) as chaves omitidas de `@UiFormat`:
  - chaves numéricas (`currency`, `locale`, `decimalPlaces`, `currencyPosition`, `showCurrencySymbol`, `allowNegative`) para filtros compatíveis (`BETWEEN`, `GREATER_OR_EQUAL`, `LESS_OR_EQUAL`, `EQUAL`, ranges numéricos);
  - chaves temporais (`locale`, `displayFormat`) para filtros temporais (`BETWEEN`, `ON_DATE`, `GREATER_OR_EQUAL`, `LESS_OR_EQUAL`).
  - Filtros de texto livre (`LIKE`), booleanos (`IS_TRUE`/`IS_NULL`), cardinalidade (`SIZE_*`) e janelas inteiras relativas (`IN_LAST_DAYS`/`IN_NEXT_DAYS`) não herdam formatação monetária ou `displayFormat`.

---

## 3. `@UiRange` — Sliders e Popovers Numéricos/Monetários

```java
@Schema(description = "Faixa de orçamento mensal alocada ao centro de custo.")
@UISchema(
    label = "Orçamento mensal",
    type = FieldDataType.NUMBER,
    controlType = FieldControlType.INLINE_CURRENCY_RANGE,
    numericMin = "0",
    numericMax = "100000",
    numericStep = "500",
    icon = "payments"
)
@BrlCurrency
@UiRange(
    panelTitle = "Faixa orçamentária",
    panelIcon = "payments",
    showAnchors = UiAutoBoolean.AUTO,
    operatorModes = {
        RangeOperatorMode.BETWEEN,
        RangeOperatorMode.GTE,
        RangeOperatorMode.LTE,
        RangeOperatorMode.EQ
    },
    defaultOperatorMode = RangeOperatorMode.BETWEEN,
    sliderStep = "1000",
    presets = {
        @UiRangePreset(id = "upto-10k", label = "Até R$ 10 mil", max = "10000", mode = RangeOperatorMode.LTE)
    }
)
@UiInlineOverlay(applyMode = DateRangeOverlayApplyMode.EXPLICIT)
@Filterable(operation = FilterOperation.BETWEEN, relation = "monthlyBudget", inline = true)
private List<BigDecimal> monthlyBudgetRange;
```

- Controles puramente contínuos (`RANGE_SLIDER`, `INLINE_RANGE`) não consomem `operatorModes`/`defaultOperatorMode`/`showOperatorModes` — o `SemanticMetadataReviewer` acusa erro caso sejam declarados neles.
- Use `min`/`max`/`value` (nunca limites legados inconsistentes) respeitando `numericMin`/`numericMax` e `@Min`/`@Max`/`@DecimalMin`/`@DecimalMax`.

---

## 4. `@UiPresentation` — Apresentação em Leitura e Tabela

Use `@UiPresentation` para `badge`, `chip`, `status`, `iconValue`, booleanos semânticos e interações de exibição:

```java
@Schema(description = "Indica se o centro de custo está ativo para novos lançamentos.")
@UISchema(label = "Situação", controlType = FieldControlType.TOGGLE)
@UiPresentation(
    presenter = PresentationPresenter.BADGE,
    appearance = PresentationAppearance.SOFT,
    iconTrue = "check_circle",
    iconFalse = "pause_circle",
    labelTrue = "Ativo",
    labelFalse = "Suspenso",
    toneTrue = PresentationTone.SUCCESS,
    toneFalse = PresentationTone.WARNING,
    copyable = UiBoolean.FALSE
)
private Boolean active;
```

- Mantém compatibilidade com atributos diretos de `@UISchema` e faz merge de submapas com `@MicroVisualization`.
- Ícones em `@UiPresentation` devem ser ligaduras Material em `snake_case` minúsculo (`uipresentation-icon-invalid`), e redundâncias como ícone `attach_money` junto de formato monetário ou prefixo `$` são sinalizadas por `presentation-icon-affix-redundant`.

---

## 5. `@UiDateRange` & `DateRangeShortcutProvider` SPI

Para atalhos estáticos de calendário e opções de exibição rápida em controles de período (`DATE_RANGE`, `INLINE_DATE_RANGE`, etc.):

```java
@Schema(description = "Intervalo de competência para apuração dos lançamentos.")
@UISchema(label = "Competência", controlType = FieldControlType.INLINE_DATE_RANGE)
@UiDateRange(
    builtInShortcuts = {DateRangeBuiltInShortcut.THIS_MONTH, DateRangeBuiltInShortcut.LAST_MONTH},
    quickPresetsEnabled = UiBoolean.TRUE,
    quickPresetsMaxVisible = 3,
    quickPresetsPosition = DateRangePresetsPosition.FOOTER
)
@UiInlineOverlay(applyMode = DateRangeOverlayApplyMode.ON_DONE)
@Filterable(operation = FilterOperation.BETWEEN, relation = "referenceDate", inline = true)
private List<LocalDate> competencePeriod;
```

### Atalhos Dinâmicos por Requisição (`DateRangeShortcutProvider`)

Períodos que dependem da data corrente, do fuso horário civil ou do tenant **nunca** devem ir para `CustomOpenApiResolver` (que gera cache estático de OpenAPI). Implemente um bean `DateRangeShortcutProvider` para enriquecer `/schemas/filtered` por requisição:

```java
@Component
public class FiscalQuarterShortcutProvider implements DateRangeShortcutProvider {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");

    @Override
    public List<StaticDateRangePreset> resolveShortcuts(DateRangeShortcutContext context) {
        if (!"payrolls".equals(context.resourceKey()) || !"competencePeriod".equals(context.fieldName())) {
            return List.of();
        }
        LocalDate today = context.referenceDate(BUSINESS_ZONE);
        LocalDate monthStart = today.withDayOfMonth(1);
        return List.of(
            new StaticDateRangePreset("current-competence", "Competência atual", monthStart, monthStart.withDayOfMonth(today.lengthOfMonth()))
                .withOrder(1)
                .withPlacement(DateRangePresetPlacement.BEFORE_BUILT_INS)
        );
    }
}
```

- `context.referenceDate(ZoneId)` projeta o instante do `Clock` do enricher para o fuso informado (evitando viradas incorretas de data entre UTC e o fuso operacional do cliente).
- `withOrder(Integer)` ordena os presets retornados (menor primeiro) e é serializado em `x-ui.shortcuts[].order`.
- `withPlacement(DateRangePresetPlacement.BEFORE_BUILT_INS | AFTER_BUILT_INS)` controla apenas no servidor se o preset entra antes ou depois dos atalhos declarados no DTO (não é serializado no JSON final).
- Sempre que `DateRangeShortcutSchemaEnricher` contribui atalhos dinâmicos, `/schemas/filtered` incorpora o fingerprint em `ETag`/`X-Schema-Hash` e responde com `Cache-Control: private`.
- Evite configurar `quickPresetsEnabled` / `quickPresetsPosition` em `DATE_RANGE` ou `DATE_TIME_RANGE` não-inline (`uidaterange-inline-options-on-non-inline-control`).

---

## 6. `@UiInlineOverlay` — Configuração de Overlay para Todos os Controles `INLINE_*`

Use `@UiInlineOverlay` de forma ortogonal em qualquer controle inline (`INLINE_ENTITY_LOOKUP`, `INLINE_CURRENCY_RANGE`, `INLINE_MULTISELECT`, `INLINE_DATE_RANGE`, `INLINE_NUMBER`, etc.) para configurar `applyMode` e os botões `applyAction`, `cancelAction` e `clearAction`:

```java
@UISchema(label = "Departamento", controlType = FieldControlType.INLINE_ENTITY_LOOKUP)
@UiInlineOverlay(
    applyMode = DateRangeOverlayApplyMode.CONFIRM,
    applyAction = @UiOverlayAction(label = "Aplicar filtro", icon = "done", colorRole = OverlayActionColorRole.PRIMARY),
    clearAction = @UiOverlayAction(label = "Limpar", icon = "clear_all", appearance = OverlayActionAppearance.TEXT)
)
@Filterable(operation = FilterOperation.IN, relation = "department.id", inline = true)
private List<Long> departmentIds;
```

- Declarar `@UiInlineOverlay` em controle não-inline (como `INPUT` ou `DATE_RANGE`) acusa `ERROR` (`uiinlineoverlay-incompatible-control`).
- Em `@UiDateRange`, os atributos `overlayApplyMode`, `applyAction`, `cancelAction` e `clearAction` seguem suportados por compatibilidade, mas prefira `@UiInlineOverlay` como superfície ortogonal para qualquer controle `INLINE_*`.

---

## 7. `@UiWhen`, `@UiWhens` & `@UiCondition` — Regras Condicionais Tipadas

Use `@UiWhen` para declarar visibilidade (`UiConditionEffect.DISPLAY`), obrigatoriedade (`UiConditionEffect.REQUIRED`) e estado somente leitura (`UiConditionEffect.READ_ONLY`) em tempo de compilação, compilados pelo `CustomOpenApiResolver` para exatamente o mesmo contrato JSON Logic na raiz de `x-ui` (`conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly`) — com zero *breaking change* em `x-ui-field.schema.json` ou no runtime `@praxisui/*`.

### Forma curta *inline* (cláusula única) e múltiplos efeitos sem duplicação

Quando uma mesma condição governa mais de um efeito (como exibir **e** tornar obrigatório um campo), passe todos os efeitos desejados em `effects`:

```java
@Schema(description = "Registro fiscal da pessoa jurídica exigido quando o contratado é empresa.")
@UiWhen(
    effects = {UiConditionEffect.DISPLAY, UiConditionEffect.REQUIRED},
    field = "personType",
    values = "LEGAL_ENTITY"
)
@UISchema(label = "CNPJ", controlType = FieldControlType.CPF_CNPJ_INPUT, group = "documentos")
private String taxRegistration;
```

- **Inferência de `ConditionOperator.AUTO`:**
  - `1` literal em `values`/`number`/`decimal`/`bool` ou `valueField = "..."` → operador `===`;
  - `2+` literais em `values`/`number`/`decimal` → operador `in`;
  - operadores unários (`TRUTHY`, `FALSY`, `IS_NULL`, `IS_NOT_NULL`, `IS_BLANK`, `IS_NOT_BLANK`) não recebem literais nem `valueField`.
- **Literais tipados por slot:** `values` (`String[]`, enums e datas/instantes ISO-8601), `number` (`long[]`), `decimal` (`double[]`, normalizados sem notação científica), `bool` (`boolean[]`), além de `valueField` para comparação campo-a-campo (ex.: `discountAmount > maxDiscountAmount`) e `negate = true` para envolver a cláusula ou grupo em `{"!": [...]}`.
- **Operadores suportados (`ConditionOperator`):** `EQUALS`, `NOT_EQUALS`, `IN`, `NOT_IN`, `TRUTHY`, `FALSY`, `IS_NULL`, `IS_NOT_NULL`, `IS_BLANK`, `IS_NOT_BLANK`, `GREATER_THAN`, `GREATER_THAN_OR_EQUALS`, `LESS_THAN`, `LESS_THAN_OR_EQUALS`, `CONTAINS`, `NOT_CONTAINS`, `STARTS_WITH`, `ENDS_WITH`. (Em coleções, `CONTAINS`/`NOT_CONTAINS` valida compatibilidade com o tipo do elemento; em `String`, compila para o operador nativo correspondente.)

### Forma composta (`conditions` + `match`) e `@UiWhen` repetível

Para regras multi-cláusula, deixe `field` em branco e use `conditions = {@UiCondition(...), ...}` com `match = ConditionMatch.ALL` (`and`) ou `ConditionMatch.ANY` (`or`):

```java
@UiWhen(
    effects = UiConditionEffect.READ_ONLY,
    match = ConditionMatch.ANY,
    conditions = {
        @UiCondition(field = "status", operator = ConditionOperator.IN, values = {"APPROVED", "CLOSED"}),
        @UiCondition(field = "lockedByAudit", bool = true)
    }
)
@UiWhen(
    effects = UiConditionEffect.DISPLAY,
    field = "contractCategory",
    values = {"SERVICE", "CONSULTING"}
)
@UISchema(label = "Valor teto aprovado", controlType = FieldControlType.CURRENCY_INPUT)
private BigDecimal approvedCeiling;
```

- **Repetibilidade e estereótipos compostos:** `@UiWhen` possui `@Repeatable(UiWhens.class)` e `@Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})`. Ao combinar um estereótipo (ex.: `@OnlyForLegalEntity`) com `@UISchema` no campo (ou mesmo sem `@UISchema`), não há sombreamento entre eles e cada efeito recebe o JSON Logic compilado na ordem *estereótipo mais profundo → declaração direta*.
- **Mesmo efeito em múltiplos `@UiWhen`:** as condições são compostas com `and` e cláusulas duplicadas são deduplicadas. Empilhar vários `@UiWhen` sobre `READ_ONLY` emite `WARNING` (`uiwhen-stacked-readonly-implicit-and`) para incentivar `match = ANY` ou um único bloco explícito quando a intenção for disjuntiva.

### Conflitos *fail-closed* e auditoria estática (`SemanticMetadataReviewer` + `PraxisExpressionStaticValidator`)

- **Conflito no mesmo efeito:** declarar `@UiWhen` e `@UISchema(conditionalDisplay / conditionalRequired / conditionalReadOnly)` ou `@UISchema(extraProperties = ...)` para o mesmo efeito lança `IllegalArgumentException` no `CustomOpenApiResolver` e reporta `ERROR` no `SemanticMetadataReviewer` (`uiwhen-legacy-conflict` / `uiwhen-extra-property-conflict`). Efeitos ortogonais no mesmo campo (ex.: `@UiWhen(effects = DISPLAY, ...)` + `conditionalReadOnly` complexo em `@UISchema`) continuam permitidos.
- **Diagnósticos em tempo de teste/build:** o `SemanticMetadataReviewer` valida caminhos contra os nomes wire reais do DTO (incluindo `@JsonProperty`, componentes de `record` e herança), rejeita autorreferência (`uiwhen-self-reference`) e ciclos entre campos (`uiwhen-dependency-cycle`), verifica compatibilidade de tipos e literais de `Enum` / `@JsonValue` / `@UiOption` (`uiwhen-value-type-incompatible`, `uiwhen-enum-value-unknown`, `uiwhen-option-value-unknown`), sinaliza prefixo legado `"form."` (`uischema-conditional-legacy-form-prefix`) e sugere migração com `uiwhen-prefer-typed-annotation` quando um JSON Logic simples em `@UISchema` pode virar `@UiWhen`. O `PraxisExpressionStaticValidator` também valida as referências `var` de `conditionalDisplay`, `conditionalRequired` e `conditionalReadOnly` contra as propriedades do DTO.

### Limite de responsabilidade na plataforma

| Necessidade | Mecanismo canônico |
|---|---|
| Visibilidade, obrigatoriedade ou somente leitura declarativa no DTO Java | **`@UiWhen` / `@UiCondition`** |
| JSON Logic composto avançado (`yearsSince`, aritmética, `if`, árvores mistas `and`/`or`) | `@UISchema(conditional*)` como *escape hatch* |
| Regras de UX customizadas por tenant em runtime sem deploy Java | `@praxisui/visual-builder` + `praxis-config-starter` |
| Invariantes de negócio autoritativas, validações cross-record e bloqueios de transição | `praxis-rules-engine` (e `conditionalValidation[]` quando config-driven) |

---

## 8. Metadados Declarativos de Páginas Compostas e Visualizações Especializadas

Além das annotations de campo acima, o starter oferece annotations tipadas para acoplamento semântico entre widgets, árvores hierárquicas, raias temporais paralelas e dicas de visualização analítica:

| Annotation | Alvo | Contrato publicado em `x-ui` | Uso principal |
|---|---|---|---|
| `@SemanticDimension("workforce.unit_code")` | Campo / getter / componente de `record` / estereótipo (`ANNOTATION_TYPE`) | `x-ui.semanticDimensionKey` (regex `^[a-z][a-z0-9._:-]*$`) | Liga filtros globais de dashboards declarativos a campos equivalentes em recursos diferentes, de forma ortogonal a `@ContextScopeBinding` (`ScopeDimension`). |
| `@ResourceHierarchy(...)` | Classe `ResponseDTO` (`TYPE`) | `x-ui.hierarchy` (`parentField`, `parentLabelField`, `hierarchyPathField`, `levelField`, `childrenCountField`, `leafIndicatorField`, `effectiveFromField`, `effectiveToField`, `extinctField`, `referenceDateFilterField`, `subtreeFilterField`, `includeSubtreeFilterField`, `hierarchyKindFilterField`, `auxiliaryParentFields`) | Descreve contratos auto-referenciados pai-filho para `<praxis-organogram>` e agregações `/stats/hierarchy`. |
| `@ResourceTimelineLanes(...)` | Classe `ResponseDTO` (`TYPE`) | `x-ui.timelineLanes` (`laneKeyField`, `laneLabelField`, `groupField`, `titleField`, `startDateField`, `endDateField`, `kindField`, `statusField`, `toneField`, `openEndedPolicy`, `mutuallyExclusiveGroupField`, ...) | Publica contratos neutros de raias temporais paralelas (Gantt / escalas) com paridade 1:1 com `PraxisSchemaTimelineLanesMetadata` (`<praxis-timeline-lanes>`). |
| `@VerifiedAnalyticalRecipe(preferredChartType = ..., kpiHint = @AnalyticalRecipeKpiHint(...))` | Controller / método (`TYPE`, `METHOD`) | `x-ui.analytics.verifiedRecipes[]` (`preferredChartType`, `kpiHint` com `polarity`, `unitSingular`, `unitPlural`, `suggestedDerivationKind`, `suggestedVisualizationKind`, `referenceTarget`, `suggestedThresholds[]` via `@AnalyticalRecipeKpiThreshold(min, max, value, tone, label, operator)`) | Informa ao `@praxisui/charts`, KPI cards e agentes de IA a visualização preferencial (`donut`, `sunburst`, `treemap`, `sankey`, `chord`, etc.) e limiares semânticos governados no backend. |

## Referências

- [Conceito: UI Schema (`x-ui`)](../concepts/ui-schema.md)
- [Semantic Metadata Authoring](SEMANTIC-METADATA-AUTHORING.md)
- [RFC (`PLAT-EVO-G`) — Typed Field-Level `x-ui` Annotations](../technical/TYPED-XUI-FIELD-METADATA-ANNOTATIONS-RFC.md)
- [RFC (`PLAT-EVO-H`) — Typed Conditional UI Annotations (`@UiWhen` / `@UiCondition`)](../technical/TYPED-XUI-CONDITIONAL-ANNOTATIONS-RFC.md)
