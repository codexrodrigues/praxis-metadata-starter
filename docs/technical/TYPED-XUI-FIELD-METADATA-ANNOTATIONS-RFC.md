# RFC (`PLAT-EVO-G`) — Typed Field-Level `x-ui` Annotations (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange` & Request-Scoped Shortcut SPI)

- **ID:** `PLAT-EVO-G`
- **Status:** `implemented (Waves 1–3 + P0/P1 hardening in praxis-metadata-starter; host migration pending)`
- **Date:** `2026-12-10`
- **Canonical Owner:** `praxis-metadata-starter` (annotations, `FieldConfigProperties`, `CustomOpenApiResolver`, `ApiDocsController` request-scoped enrichment SPI, `SemanticMetadataReviewer`, `XUiFieldSchemaRegistry`, `docs/spec/x-ui-field.schema.json`) with zero-breaking wire parity in `praxis-ui-angular` (`@praxisui/core`, `@praxisui/dynamic-fields`)
- **Affected Consumers:** `praxis-api-quickstart`, `praxis-workforce-showcase`, `@praxisui/core`, `@praxisui/dynamic-fields`, `@praxisui/table`, `@praxisui/dynamic-form`, `@praxisui/ai`
- **Outcome Class:** `platform-gap`
- **Change Classification:** `arquitetural` + `transversal` + `contrato-publico` (`x-ui`, `@UiFormat`, `CurrencyPosition`, `@UiRange`, `@UiRangePreset`, `@UiRangeMark`, `@UiRangeBand`, `UiAutoBoolean`, `RangeOperatorMode`, `RangeSemanticTone`, `@UiPresentation`, `PresentationPresenter`, `PresentationAppearance`, `PresentationTone`, `@UiDateRange`, `@UiDateRangePreset`, `@UiInlineOverlay`, `@UiOverlayAction`, `DateRangeBuiltInShortcut`, `DateRangePresetsPosition`, `DateRangeOverlayApplyMode`, `DateRangePresetPlacement`, `OverlayActionAppearance`, `OverlayActionColorRole`, `FieldConfigProperties`, `docs/spec/x-ui-field.schema.json`, `ResolverUtils` stereotype merge, `/schemas/filtered` request-scoped shortcut SPI)

---

## 1. Objective

Eliminate raw JSON strings and untyped dot-notation entries inside `@UISchema(extraProperties = {@ExtensionProperty(...)})` across the four orthogonal field-level UI configuration families in corporate hosts — **`@UiFormat`** (scalar & shared formatting/localization), **`@UiRange*`** (numeric/monetary range controls), **`@UiPresentation`** (declarative readonly/table presentation), and **`@UiDateRange*` + request-scoped dynamic shortcut SPI** (plus consolidating `INLINE_RELATIVE_PERIOD` onto existing `@UISchema(optionItems / optionEnum)`) — while keeping `@UISchema` concise (without bloating its ~90 attributes) and preserving 100% wire compatibility with `x-ui-field.schema.json` and `@praxisui/*`.

Related schema specification: [x-ui-field.schema.json](../spec/x-ui-field.schema.json).

---

## 2. Observed Evidence, Affected Jobs & Workaround Cost

### 2.1 Empirical Audit Across Reference Hosts & Starter Tests

An inventory of **350** `@ExtensionProperty` declarations across `praxis-api-quickstart` (**249** occurrences), `praxis-workforce-showcase` (**24** occurrences), and `praxis-metadata-starter` tests (**77** occurrences) shows four distinct recurring families forcing host developers onto untyped strings or escaped JSON:

| Family | Observed `extraProperties` Keys | Observed Volume | Current Host Workaround & Key Insight |
|---|---|---:|---|
| **A. Scalar & Shared Value Formatting** (`CURRENCY_INPUT`, `PRICE_RANGE`, `INLINE_CURRENCY_RANGE`, `DATE_PICKER`, `DATE_TIME_PICKER`) | `locale` (44× in quickstart: 22× on scalar `BigDecimal`, 20× on scalar `LocalDate`/`OffsetDateTime`), `currency` (24× quickstart + 6× showcase + 1× starter test; 21+ on scalar `BigDecimal`), `decimalPlaces` (24× quickstart; 22× on scalar `BigDecimal`), `displayFormat` (20× quickstart — **100% on scalar `LocalDate`/`OffsetDateTime`**) | ~119× | Scalar `BigDecimal` (`CURRENCY_INPUT`) and scalar `LocalDate`/`OffsetDateTime` (`DATE_PICKER`) fields repeat `currency`/`locale`/`decimalPlaces`/`displayFormat` manually across dozens of DTOs because no typed formatting annotation exists. |
| **B. Numeric & Monetary Range Controls** (`PRICE_RANGE`, `INLINE_CURRENCY_RANGE`, `RANGE_SLIDER`, `INLINE_RANGE`, `INLINE_PERIOD_RANGE`, `TIME_RANGE`) | `quickPresets`, `operatorModes`, `defaultOperatorMode`, `marks`, `semanticBands`, `inlineDistribution`, `inlinePanelTitle`, `inlinePanelIcon`, `inlinePanelIconColor`, `showAnchors`, `sliderStep`, `shiftStep`, `minDistance`, `maxDistance`, `requireTwoBounds`, `inputMinLabel`, `inputMaxLabel`, `inputExactLabel`, `startLabel`, `endLabel` | ~10× in starter tests + blueprint/host usage | Escaped JSON arrays/objects inside `@ExtensionProperty(name = "quickPresets", value = "[{\"id\":\"upto-5k\",...}]")` and untyped string keys on range filter DTOs. |
| **C. Declarative Readonly Presentation** (`x-ui.presentation` + `presentationRules`) | `presentation.presenter` (28× quickstart / 35× total), `presentation.appearance` (28× quickstart / 31× total), `presentation.prefix` (12× quickstart / 13× total), `presentation.icon` (7× quickstart), `presentation.tone` (3× quickstart / 8× total), `presentation.tooltip` (3× quickstart / 4× total), `presentation.suffix` (4× showcase/tests), `presentation.interactions.*` (5× starter tests: 4× `quickView`, 1× `copy`), `presentation.iconTrue`/`iconFalse`/`labelTrue`/`labelFalse`/`toneTrue`/`toneFalse` (6× starter tests), `presentationRules` (19× showcase/tests) | ~125× | Dot-notation strings repeated across DTOs without compile-time enum checking or IDE autocomplete, even though `CustomOpenApiResolver` validates `presentation` tokens at schema generation time. |
| **D. Date-Range Shortcuts & Relative Periods** (`DATE_RANGE`, `INLINE_DATE_RANGE`, `INLINE_RELATIVE_PERIOD`) | `relativePeriodOptions` (9× quickstart on `INLINE_RELATIVE_PERIOD`), `shortcuts` (2×), `inlineQuickPresets` (2×), `inlineOverlay` (2×) | ~15× | Support classes holding raw JSON text blocks (`QuickstartBusinessDateRangeUiOptions`, `QuickstartRelativePeriodUiOptions`) manually wired into `@UISchema(extraProperties = ...)`, even though `InlineRelativePeriodComponent` already supports `x-ui.options` and ships localized defaults. |

### 2.2 Silent Failure & Schema Drift Identified

1. **Incomplete fail-closed JSON parsing in `CustomOpenApiResolver#parseStrictStructuredValue`:**
   - Only `conditionalDisplay`, `conditionalRequired`, `conditionalValidation`, and `presentationRules` currently route through `parseStrictStructuredValue(...)`.
   - Every other structured `extraProperties` key (`quickPresets`, `operatorModes`, `marks`, `semanticBands`, `inlineDistribution`, `shortcuts`, `inlineQuickPresets`, `inlineOverlay`, `relativePeriodOptions`) falls back via `parseNestedExtraPropertyValue` (`catch (Exception ignored)`) to returning the malformed literal as a raw `String` without failing startup or tests.
   - Furthermore, `parseStrictStructuredValue` currently hardcodes a Json Logic error message (`"...must contain valid JSON before it can be validated as canonical Json Logic."`) and only invokes JSON parsing when `startsLikeStructuredLiteral` (`{`, `[`, `"`) is true — meaning a malformed string that does not start with `{`, `[`, or `"` (for example, `invalid-json`) on an array/object-only key (`shortcuts`, `inlineOverlay`, `semanticBands`) still falls back silently to `String`.
2. **Loose, missing, or root-vs-nested mismatched entries in `docs/spec/x-ui-field.schema.json`:**
   - `quickPresets` allows `{ "type": ["string", "object"] }` with no closed item contract for `{id, label, icon, min, max, start, end, minPrice, maxPrice, value, mode, clear}`. Any closed schema for `rangeQuickPreset` must also preserve `start` and `end` as `["number", "string"]` because Angular `InlinePeriodRangePreset` (`inlinePeriodRange`) and `MaterialTimeRangeQuickPreset` (`timeRange`) use string values (e.g., `"2026-01"`, `"08:00"`).
   - `numericFormat.enum` omits `"year"`, even though `NumericFormat.YEAR` is already published by `CustomOpenApiResolver` and `ResourceExportSupport`.
   - `displayFormat` (20× in `praxis-api-quickstart`) and `relativePeriodOptions` (9× in `praxis-api-quickstart`) are absent from `x-ui-field.schema.json`, `FieldConfigProperties`, and `XUiFieldSchemaRegistry`.
   - `tone`, `toneTrue`, `toneFalse`, `iconTrue`, `iconFalse`, `labelTrue`, and `labelFalse` exist in `x-ui-field.schema.json` **only inside `properties.presentation.properties`**, not at root `properties` (`additionalProperties: false`). Meanwhile, `CustomOpenApiResolver#applyUISchemaExplicitValues` serializes `@UISchema(tone, toneTrue, toneFalse, iconTrue, iconFalse, labelTrue, labelFalse)` at the `x-ui` root.
3. **Missing constants in `FieldConfigProperties.java`:**
   - `currency`, `locale`, `currencyPosition`, `showCurrencySymbol`, `decimalPlaces`, `allowNegative`, `displayFormat`, `quickPresets`, `quickPresetsAuto`, `quickPresetsLabels`, `startLabel`, and `endLabel` exist in `x-ui-field.schema.json` and Angular metadata interfaces, but lack constants in `FieldConfigProperties.java`.

---

## 3. Native Platform Inventory & Adherence Matrix

| Capability | Current Source | Adherence |
|---|---|---|
| Static choice options (`@UiOption`, `optionEnum`, `PraxisUiOptionEnum`) | `@UISchema(optionItems / optionEnum)` + `SemanticMetadataReviewer` | `already-supported` |
| Relative-period filter presets (`INLINE_RELATIVE_PERIOD`) | `InlineRelativePeriodComponent` already reads `x-ui.options` (`@UISchema(optionItems / optionEnum)`) and ships `defaultRelativePeriodOptions()` with i18n | `already-supported` (migration from `relativePeriodOptions` text blocks needed) |
| Typed quick filters (`@FilterCriterion`), form layout (`@FormLayout`), micro-viz (`@MicroVisualization`/`@Threshold`), calc memory (`@CalculationMemory`) | Dedicated sibling annotations + `CustomOpenApiResolver` + `PraxisExpressionStaticValidator` | `already-supported` |
| Typed temporal granularity (`DateGranularity`) | `@UISchema(defaultGranularity = ...)` + `XUiFieldSchemaRegistry` | `already-supported` |
| Scalar & shared value formatting (`@UiFormat`: `locale`, `displayFormat`, `currency`, `decimalPlaces`, `allowNegative`) | Only untyped `@ExtensionProperty` strings; missing constants in `FieldConfigProperties`; `displayFormat` missing from `x-ui-field.schema.json` | `platform-gap` |
| Monetary & numeric range presets/marks/bands/operators (`@UiRange*`) | Only untyped `@ExtensionProperty` strings; missing constants in `FieldConfigProperties`; silent JSON fallback | `platform-gap` |
| Declarative readonly presentation (`@UiPresentation`: `presenter`, `appearance`, `tone`, `icon`, `label`, `prefix`, `suffix`, `badge`, `tooltip`, `interactions.*`) | Typed boolean/icon/tone attributes on `@UISchema` write to root `x-ui.*`, whereas `table-config-reconciler.ts` (`chip`, `badge`, `status`, `progress`, `rating`) and `resource-quick-view.service.ts` (`tone`) read `x-ui.presentation.tone` / `x-ui.presentation.icon` (and `x-ui-field.schema.json` only declares `tone` inside `presentation`) | `supported-partially` |
| Date-range shortcuts & dynamic business periods (`@UiDateRange*` + request-scoped SPI) | Only raw JSON text blocks; `DateRangePresetsPosition` / `DateRangeOverlayApplyMode` / `DateRangePresetPlacement` / `@UiOverlayAction` + request-scoped `/schemas/filtered` SPI missing | `platform-gap` |

---

## 4. Evaluated Alternatives & Rejected Options

| Option | Description | Decision & Rationale |
|---|---|---|
| **Option 1 (Rejected)** | Add 30+ new attributes directly onto `@UISchema`. | **Rejected.** `@UISchema` already has ~90 attributes and is **not** mergeable via Java meta-annotation composition when a field needs both a host stereotype (`@UISchema` meta-annotation) and a field-specific `@UISchema(label = ...)`. Adding nested arrays (`presets`, `marks`, `semanticBands`, `shortcuts`) also bloats simple fields and breaks the sibling-annotation precedent (`@ResourceReference`, `@MicroVisualization`, `@FormLayout`, `@TableView`). |
| **Option 2 (Rejected)** | Standardize Java Text Blocks (`"""..."""`) inside `@ExtensionProperty` as the permanent authoring model. | **Rejected.** Text blocks improve readability marginally while preserving zero compile-time type safety, zero IDE autocomplete, and fragile string keys. |
| **Option 3 (Rejected)** | Overload `@UiRange` / `@UiDateRange` onto scalar `BigDecimal` / `LocalDate` fields, or split scalar formatting into three separate annotations (`@UiCurrency`, `@UiNumber`, `@UiTemporal`) duplicating `locale`. | **Rejected.** Annotating a scalar salary (`CURRENCY_INPUT`) with `@UiRange` or a birth date (`DATE_PICKER`) with `@UiDateRange` misrepresents domain semantics, while three separate scalar annotations fragment `locale` and prevent one cohesive stereotype model. |
| **Option 4 (Rejected)** | Omit `tone`/`icon`/`label`/`interactions.*` from `@UiPresentation`, keep `String variant()`, reuse `QuickFilterTone` (10 tokens) for 5-tone range guides, or put dynamic date-shortcut SPI inside `GlobalOpenApiCustomizer`. | **Rejected.** Angular `table-config-reconciler.ts` and `resource-quick-view.service.ts` read `x-ui.presentation.tone` and `x-ui.presentation.icon` (and `@UISchema(icon = ...)` often differs from `presentation.icon`); `variant` is an untyped legacy alias of `presenter`; `rangeSliderMark`/`rangeSliderSemanticBand` strictly allow 5 tones (`neutral`, `info`, `success`, `warning`, `danger`); and OpenAPI customizers run once on shared cached documents, which would freeze server clock dates and risk cross-tenant leaks. |
| **Option 5 (Accepted)** | Introduce four orthogonal, meta-annotation-composable sibling families across phased waves — **`@UiFormat`** + **`@UiRange*`** (Wave 1), complete **`@UiPresentation`** (Wave 2), and **`@UiDateRange*` + request-scoped `ApiDocsController` shortcut SPI** (Wave 3) — consolidate `INLINE_RELATIVE_PERIOD` on `@UISchema(optionItems / optionEnum)`, harden `CustomOpenApiResolver` fail-closed JSON parsing, and enforce via `SemanticMetadataReviewer`. | **Accepted.** Eliminates semantic abuse on scalar fields, enables clean host stereotypes (`@BrlCurrency`, `@BrDate`, `@SalaryRangeDefaults`), preserves 100% wire parity with `@praxisui/*`, keeps `X-Schema-Hash` neutral for non-adopters, and isolates dynamic temporal/tenant periods safely in `/schemas/filtered`. |

---

## 5. Proposed Canonical Architecture & Contracts

### 5.1 Cross-Cutting Design Invariants

1. **Meta-annotation composition (`ANNOTATION_TYPE`):**
   - All new field-level annotations (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`) declare `@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})`.
   - Because `@UiFormat` is decoupled from `@UISchema`, hosts can compose reusable formatting stereotypes directly alongside field-specific `@UISchema(...)`, `@UiRange(...)`, or `@UiDateRange(...)`:
     ```java
     @Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})
     @Retention(RetentionPolicy.RUNTIME)
     @UiFormat(currency = "BRL", locale = "pt-BR", decimalPlaces = 2)
     public @interface BrlCurrency {}

     @Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})
     @Retention(RetentionPolicy.RUNTIME)
     @UiFormat(locale = "pt-BR", displayFormat = "dd/MM/yyyy")
     public @interface BrDate {}
     ```
   - `ResolverUtils.getAnnotation(...)` and `SemanticMetadataReviewer#findMemberAnnotation` / `#findDeclaredAccessorAnnotation` **already** resolve meta-annotations recursively. The new `uiformat-*` / `uirange-*` / `uipresentation-*` / `uidaterange-*` validations reuse `findMemberAnnotation` and cover host stereotype annotations with focused unit tests—no rewrite of the lookup mechanism is required.
2. **Deterministic resolution order in `CustomOpenApiResolver`:**
   - All sibling processors (`applyUiFormat`, `applyUiRange`, `applyUiDateRange`, `applyUiPresentation`) run in **both** paths (when `@UISchema` is present and when `@UISchema` is absent, matching `applyMicroVisualization` and `applyResourceReference`).
   - When `@UISchema` is present inside `resolveSchemaWithPrecedence(...)`, the order is:
     1. `applyUISchemaDefaults` → `applySchemaBasedDetection` → `applyUISchemaPreset`
     2. `applyMicroVisualization`
     3. `applyUISchemaExplicitValues` → `applyTextualPresentationOverrides`
     4. `processJakartaValidationAnnotations`
     5. **`applyUiFormat` → `applyUiRange` → `applyUiDateRange` → `applyUiPresentation`**
     6. `applyValuePresentation` (runs *after* `applyUiFormat`, keeping `array`-backed range filters safe from unintended `valuePresentation` mutation)
     7. `applyResourceReference`
     8. **`applyExtraProperties`** (highest-precedence escape hatch)
   - **Critical ordering & merge invariants:**
     - Running `applyUiPresentation` **after** `applyUISchemaExplicitValues` avoids the existing preset override where `applyUISchemaExplicitValues` writes `@UISchema.icon()` into `presentation.icon` whenever `preset != NONE`.
     - `applyUiPresentation` **must merge** into any existing `x-ui.presentation` map (via `computeIfAbsent("presentation", ...)`), **never** replace the map, so `@MicroVisualization`'s `presentation.presenter = "microVisualization"` and `presentation.visualization` are preserved intact.
     - Any future opt-in propagation of `@UiFormat.currency()` / `decimalPlaces()` / `displayFormat()` into `x-ui.valuePresentation` must remain restricted to scalar fields (`CURRENCY_INPUT`, `DATE_PICKER`, `DATE_TIME_PICKER`, `BigDecimal`, `LocalDate`, `OffsetDateTime`), never mutating `array`-backed range filters (`List<BigDecimal>`).
3. **`X-Schema-Hash` / `ETag` neutrality:**
   - 100% opt-in: DTOs that do not declare the new annotations produce byte-identical OpenAPI extensions and unchanged `X-Schema-Hash` digests.
4. **Distinct tri-state vs. four-state booleans:**
   - Reuse existing `UiBoolean` (`AUTO` = omitted, `TRUE` = `true`, `FALSE` = `false`) for standard boolean flags (`showCurrencySymbol`, `allowNegative`, `showInlineInputs`, `requireTwoBounds`, `quickPresetsAuto`, `showMarks`, `showOperatorModes`, `copyable`, `details`, `expandable`, `linkable`, `quickPresetsEnabled`, `visible`).
   - Introduce `UiAutoBoolean` (`UNSPECIFIED` = omitted, `AUTO` = `"auto"`, `TRUE` = `true`, `FALSE` = `false`) specifically for schema properties typed as `boolean | "auto"` (`showAnchors`, `showTicks`).
   - Every new string-valued enum that can map to `"auto"` in JSON (`DateRangePresetsPosition`, `DateRangeOverlayApplyMode`) **must** declare `UNSPECIFIED("")` as its default sentinel so `"auto"` remains an explicit wire opt-in.
5. **Decimal precision & numeric normalization in Java annotations:**
   - Express numeric bounds/steps in annotations as `String` (validated and parsed via `BigDecimal` during schema resolution), avoiding binary IEEE-754 `double` rounding on monetary values and keeping `""` as explicit omission (`null`).
   - Reject non-finite values (`NaN`, `Infinity`) and normalize finite numeric outputs cleanly (`stripTrailingZeros()` or integer/decimal JSON number serialization consistent with existing `CustomOpenApiResolver` behavior).
6. **Strict Static vs. Dynamic Boundary:**
   - **Static annotations** own compile-time structural configuration (`@UiFormat`, `@UiRange*`, static `@UiPresentation`, `@UiDateRange*` with `builtInShortcuts` + fixed `StaticDateRangePreset` items).
   - **Dynamic domain data** stays out of static annotations: `inlineDistribution` backed by live data belongs to `/stats/distribution` or runtime enrichment; moving fiscal/electoral/payroll periods relative to the current date/tenant belong to the **request-scoped `/schemas/filtered` SPI** in `ApiDocsController` (Section 5.4.C); and multi-branch JSON Logic expressions (`presentationRules`, `conditionalValidation`) remain outside flat annotations.

---

### 5.2 Wave 1 — `@UiFormat`, `@UiRange*` & Schema/Parser Hardening (Immediate Priority)

#### A. Scalar & Shared Formatting Contract: `@UiFormat` (`org.praxisplatform.uischema.annotation`)

`@UiFormat` owns scalar and shared value formatting/localization across both scalar fields (`CURRENCY_INPUT`, `NUMERIC_TEXT_BOX`, `DATE_PICKER`, `DATE_TIME_PICKER`) and range fields (`PRICE_RANGE`, `INLINE_CURRENCY_RANGE`, `DATE_RANGE`, `INLINE_DATE_RANGE`):

```java
public enum CurrencyPosition {
    AUTO(""),
    BEFORE("before"),
    AFTER("after");
    // wireValue(): "" (omitted) | "before" | "after"
}

@Documented
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiFormat {
    /** BCP-47 locale tag for formatting and parsing (e.g., "pt-BR", "en-US"). Serializes x-ui.locale. */
    String locale() default "";

    /** Display format pattern or preset (e.g., "dd/MM/yyyy", "dd/MM/yyyy HH:mm", "month-short-range"). Serializes x-ui.displayFormat. */
    String displayFormat() default "";

    /** ISO-4217 currency code (e.g., "BRL", "USD", "EUR"). Serializes x-ui.currency. */
    String currency() default "";

    /** Currency symbol placement relative to the numeric value. Serializes x-ui.currencyPosition. */
    CurrencyPosition currencyPosition() default CurrencyPosition.AUTO;

    /** Controls display of currency symbol/badge in inputs and headers. Serializes x-ui.showCurrencySymbol. */
    UiBoolean showCurrencySymbol() default UiBoolean.AUTO;

    /** Explicit fractional decimal places (>= 0); -1 omits the key. Serializes x-ui.decimalPlaces. */
    int decimalPlaces() default -1;

    /** Whether negative values are accepted. Serializes x-ui.allowNegative. */
    UiBoolean allowNegative() default UiBoolean.AUTO;
}
```

> **Intentional boundary for `YEAR_INPUT` object-form `displayFormat`:** `MaterialYearInputMetadata` supports `displayFormat` as `{ locale?: string; digits?: number }`. That specialized object shape remains supported by the polymorphic `displayFormat` (`string | object`) contract in `x-ui-field.schema.json` and `extraProperties` without complicating scalar `@UiFormat.displayFormat()` (`String`).

#### B. Numeric & Monetary Range Contract: `@UiRange`, `@UiRangePreset`, `@UiRangeMark`, `@UiRangeBand`

`@UiRange` focuses strictly on range/slider controls and popover chrome, delegating currency/locale/decimal formatting to `@UiFormat`:

```java
public enum UiAutoBoolean {
    UNSPECIFIED(null),
    AUTO("auto"),
    TRUE(Boolean.TRUE),
    FALSE(Boolean.FALSE);
    // wireValue(): Object (null | "auto" | Boolean)
}

public enum RangeOperatorMode {
    UNSPECIFIED(""),
    BETWEEN("between"),
    GTE("gte"),
    LTE("lte"),
    EQ("eq");
}

public enum RangeSemanticTone {
    UNSPECIFIED(""),
    NEUTRAL("neutral"),
    INFO("info"),
    SUCCESS("success"),
    WARNING("warning"),
    DANGER("danger");
}

@Documented
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiRange {
    // Inline popover chrome & track controls
    String panelTitle() default "";
    String panelIcon() default "";
    String panelIconColor() default "";
    UiAutoBoolean showAnchors() default UiAutoBoolean.UNSPECIFIED;
    UiAutoBoolean showTicks() default UiAutoBoolean.UNSPECIFIED;
    UiBoolean showInlineInputs() default UiBoolean.AUTO;
    UiBoolean discrete() default UiBoolean.AUTO;

    // Steps & distance constraints
    String sliderStep() default "";
    String shiftStep() default "";
    String minDistance() default "";
    String maxDistance() default "";
    UiBoolean requireTwoBounds() default UiBoolean.AUTO;

    // Sub-input labels (inline popovers vs form dual-input PRICE_RANGE)
    String inputMinLabel() default "";
    String inputMaxLabel() default "";
    String inputExactLabel() default "";
    String startLabel() default "";
    String endLabel() default "";

    // Operators (showOperatorModes = FALSE serializes operatorModes: false)
    UiBoolean showOperatorModes() default UiBoolean.AUTO;
    RangeOperatorMode[] operatorModes() default {};
    RangeOperatorMode defaultOperatorMode() default RangeOperatorMode.UNSPECIFIED;

    // Quick presets & visual guides (showMarks = TRUE/FALSE serializes marks: true/false)
    UiRangePreset[] presets() default {};
    UiBoolean quickPresetsAuto() default UiBoolean.AUTO;
    UiBoolean showMarks() default UiBoolean.AUTO;
    UiRangeMark[] marks() default {};
    UiRangeBand[] semanticBands() default {};
}

@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiRangePreset {
    String id() default "";
    String label();
    String icon() default "";
    String min() default "";
    String max() default "";
    String value() default "";
    RangeOperatorMode mode() default RangeOperatorMode.UNSPECIFIED;
}

@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiRangeMark {
    String value();
    String label() default "";
    RangeSemanticTone tone() default RangeSemanticTone.UNSPECIFIED;
    boolean disabled() default false;
}

@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiRangeBand {
    String start();
    String end();
    String label() default "";
    RangeSemanticTone tone() default RangeSemanticTone.UNSPECIFIED;
    String color() default "";
}
```

> **Intentional boundary for `quickPresetsLabels`:** Customizing auto-generated preset labels (`low`, `middle`, `high`, `uptoMid`, `fromMid`, `full`) remains outside `@UiRange` (handled by `@praxisui/dynamic-fields` i18n or `extraProperties` when overridden per field) so DTOs stay free of UI i18n label dictionaries.

**Serialization & operator inference rules for `@UiRange*`:**
- `@UiRangePreset` bounds **must serialize as `"min"` and `"max"`** (plus `"value"` for exact mode and `"mode"` when resolved, omitting blank `"id"` and blank `"icon"`).
- When `mode == RangeOperatorMode.UNSPECIFIED`:
  - `min` and `max` both non-blank → `"between"` (or `"eq"` if numerically equal);
  - only `min` non-blank → `"gte"`;
  - only `max` non-blank → `"lte"`;
  - only `value` non-blank → `"eq"`.
- `@UiRangeMark.disabled()` is serialized **only when `true`** (omitted when `false`, preserving compact payloads).

#### C. Verified Angular Consumer Matrix (`@praxisui/dynamic-fields`)

Inspection of the Angular runtime components confirms the exact consumption boundaries:

| Angular Component | Consumed `x-ui` Keys | Non-Consumed / Boundary Notes |
|---|---|---|
| `InlineCurrencyRangeComponent` (`inline-currency-range.component.ts`, lines 5466–5474) | `currency`, `currencyPosition`, `showCurrencySymbol`, `decimalPlaces`, `locale`, `allowNegative`, `inlinePanel*`, `showAnchors`, `showInlineInputs`, `sliderStep`, `shiftStep`, `minDistance`, `maxDistance`, `requireTwoBounds`, `inputMinLabel`, `inputMaxLabel`, `inputExactLabel`, `operatorModes`, `defaultOperatorMode`, `quickPresets` (`minPrice ?? start ?? min ?? from`, `maxPrice ?? end ?? max ?? to`, `value`, `mode`), `marks`, `semanticBands` | Toolbar filter auto-promoted from `PRICE_RANGE` or `INLINE_CURRENCY_RANGE`. |
| `InlineRangeSliderComponent` (`inline-range-slider.component.ts`, lines 4856–4886) | `quickPresets` (`start ?? min ?? from`, `end ?? max ?? to`, `value` — **does not read `minPrice`/`maxPrice`**), `marks`, `semanticBands`, `showAnchors`, `showTicks`, `discrete`, `inlinePanel*`, `showInlineInputs`, `sliderStep`, `shiftStep`, `minDistance`, `maxDistance`, `inputMinLabel`, `inputMaxLabel` | **Does NOT consume `operatorModes` or `defaultOperatorMode`.** |
| `MaterialPriceRangeComponent` (`material-price-range.component.ts`, lines 282–330) | `currency`, `currencyPosition`, `decimalPlaces`, `locale`, `allowNegative`, `startLabel`, `endLabel`, `startPlaceholder`, `endPlaceholder`, `hideSubLabels` | Form dual-input control; **does not forward `showCurrencySymbol`** to inner `MaterialCurrencyComponent` and **does not read `inputMinLabel`/`inputMaxLabel`**. |
| `MaterialRangeSliderComponent` (`material-range-slider.component.ts`, lines 206–224, 1057–1115) | `marks`, `semanticBands`, `showTicks`, `discrete`, `shiftStep`, `minDistance`, `maxDistance` | Form range slider; **does NOT consume `quickPresets` or `operatorModes`**. |

#### D. Neutral Examples (`workforce.employees` DTOs)

**1. Scalar fields with host stereotypes (`@BrlCurrency`, `@BrDate`):**
```java
@Schema(description = "Salário base mensal contratual do colaborador.")
@UISchema(preset = UISchemaPreset.MONETARY_AMOUNT, label = "Salário base", group = "Remuneração", order = 10)
@BrlCurrency
private BigDecimal baseSalary;

@Schema(description = "Data de nascimento civil do colaborador.")
@UISchema(preset = UISchemaPreset.LOCAL_DATE, label = "Data de nascimento", group = "Identificação", order = 20)
@BrDate
private LocalDate birthDate;
```

**2. Range filter field composing `@BrlCurrency` + `@UiRange`:**
```java
@Schema(description = "Faixa de remuneração bruta contratual utilizada para filtrar registros.")
@UISchema(
    label = "Faixa salarial",
    type = FieldDataType.NUMBER,
    controlType = FieldControlType.PRICE_RANGE,
    numericFormat = NumericFormat.CURRENCY,
    numericMin = "0",
    numericMax = "50000",
    numericStep = "100",
    icon = "payments"
)
@BrlCurrency
@UiRange(
    panelTitle = "Faixa salarial contratada",
    panelIcon = "payments",
    showAnchors = UiAutoBoolean.AUTO,
    sliderStep = "500",
    operatorModes = {
        RangeOperatorMode.BETWEEN,
        RangeOperatorMode.GTE,
        RangeOperatorMode.LTE,
        RangeOperatorMode.EQ
    },
    defaultOperatorMode = RangeOperatorMode.BETWEEN,
    presets = {
        @UiRangePreset(id = "upto-5k", label = "Até R$ 5 mil", max = "5000", mode = RangeOperatorMode.LTE),
        @UiRangePreset(id = "5k-15k", label = "R$ 5 mil a 15 mil", min = "5000", max = "15000", mode = RangeOperatorMode.BETWEEN),
        @UiRangePreset(id = "above-15k", label = "Acima de R$ 15 mil", min = "15000", mode = RangeOperatorMode.GTE)
    },
    marks = {
        @UiRangeMark(value = "5000", label = "Piso", tone = RangeSemanticTone.INFO),
        @UiRangeMark(value = "30000", label = "Teto", tone = RangeSemanticTone.WARNING)
    },
    semanticBands = {
        @UiRangeBand(start = "0", end = "5000", label = "Inicial", tone = RangeSemanticTone.INFO),
        @UiRangeBand(start = "30000", end = "50000", label = "Teto", tone = RangeSemanticTone.WARNING)
    }
)
@Filterable(operation = FilterOperation.BETWEEN, relation = "baseSalary", inline = true)
private List<BigDecimal> salaryBetween;
```

Published `x-ui` fragment (100% identical to what Angular already consumes):
```json
{
  "currency": "BRL",
  "locale": "pt-BR",
  "decimalPlaces": 2,
  "inlinePanelTitle": "Faixa salarial contratada",
  "inlinePanelIcon": "payments",
  "showAnchors": "auto",
  "sliderStep": 500,
  "operatorModes": ["between", "gte", "lte", "eq"],
  "defaultOperatorMode": "between",
  "quickPresets": [
    { "id": "upto-5k", "label": "Até R$ 5 mil", "max": 5000, "mode": "lte" },
    { "id": "5k-15k", "label": "R$ 5 mil a 15 mil", "min": 5000, "max": 15000, "mode": "between" },
    { "id": "above-15k", "label": "Acima de R$ 15 mil", "min": 15000, "mode": "gte" }
  ],
  "marks": [
    { "value": 5000, "label": "Piso", "tone": "info" },
    { "value": 30000, "label": "Teto", "tone": "warning" }
  ],
  "semanticBands": [
    { "start": 0, "end": 5000, "label": "Inicial", "tone": "info" },
    { "start": 30000, "end": 50000, "label": "Teto", "tone": "warning" }
  ]
}
```

#### E. Schema, Constants & Strict Parsing Hardening (Wave 1)

1. **`FieldConfigProperties.java`:** add all missing canonical constants: `CURRENCY`, `LOCALE`, `CURRENCY_POSITION`, `SHOW_CURRENCY_SYMBOL`, `DECIMAL_PLACES`, `ALLOW_NEGATIVE`, `DISPLAY_FORMAT`, `QUICK_PRESETS`, `QUICK_PRESETS_AUTO`, `QUICK_PRESETS_LABELS`, `START_LABEL`, `END_LABEL`.
2. **`docs/spec/x-ui-field.schema.json` (single versioned source, packaged into `META-INF/praxis/spec/x-ui-field.schema.json` at build time):**
   - Add closed `definitions.rangeQuickPreset` (`additionalProperties: false`, properties: `id`, `label`, `icon`, `min`/`max`/`minPrice`/`maxPrice`/`value` as `number`, **`start` and `end` as `["number", "string"]`** to preserve `InlinePeriodRangePreset` & `MaterialTimeRangeQuickPreset`, `mode` referencing `inlineCurrencyRangeOperatorMode`, `clear` as `boolean`, `required: ["label"]`).
   - Update `properties.quickPresets` to reference `rangeQuickPreset` while preserving `boolean` (`quickPresets: false`), numeric shorthand (`[100, 500]`), and legacy `string` JSON: `oneOf: [ { "type": "boolean" }, { "type": "array", "items": { "oneOf": [ { "$ref": "#/definitions/rangeQuickPreset" }, { "type": "number" }, { "type": "string" } ] } }, { "type": "string" } ]`.
   - Add `"year"` to `properties.numericFormat.enum`.
   - Add polymorphic `properties.displayFormat` (`oneOf: [ { "type": "string", "minLength": 1 }, { "type": "object", "additionalProperties": true } ]`), enabling Wave 1 `@UiFormat.displayFormat()` validation immediately.
3. **`CustomOpenApiResolver` fail-closed parsing:**
   - Refactor `parseStrictStructuredValue(String rawValue, String propertyPath, ...)` so its error message is generic (`propertyPath + " must contain valid JSON."`, never hardcoded to `"Json Logic"` for range/date keys).
   - Enforce **per-key expected JSON shape** for structured `extraProperties` (`quickPresets`, `operatorModes`, `marks`, `semanticBands`, `inlineDistribution`, `shortcuts`, `inlineQuickPresets`, `inlineOverlay`) so **non-brace malformed strings** (like `"not-json"`) also throw `IllegalArgumentException` instead of falling back to raw `String`:
     - `shortcuts`, `semanticBands`: must parse as `List<?>` (reject plain strings/objects/booleans);
     - `inlineOverlay`: must parse as `Map<?, ?>`;
     - `inlineQuickPresets`: must parse as `Boolean` or `Map<?, ?>` (preserving array form only if consumed by `InlineCurrencyRangeComponent`);
     - `operatorModes`, `marks`, `quickPresets`: must parse as `Boolean` or `List<?>` (preserving legacy scalar `String` only if explicitly allowed by schema, or failing closed on invalid JSON array literals);
     - `inlineDistribution`: must parse as `List<?>` or `Map<?, ?>`.
4. **`SemanticMetadataReviewer` checks (`uiformat-*` and `uirange-*`):**
   - **`uiformat-*`:**
     - `ERROR`: `uiformat-currency-invalid-iso4217` (must match `[A-Z]{3}` / `Currency.getAvailableCurrencies()` or valid uppercase 3-letter ISO code); `uiformat-locale-invalid` (non-empty BCP-47 tag must resolve cleanly); `uiformat-decimal-places-invalid` (`< -1`); `uiformat-currency-on-non-numeric-control` (`currency` / `currencyPosition` / `showCurrencySymbol` / `decimalPlaces` / `allowNegative` declared on temporal/text/boolean controls); `uiformat-display-format-incompatible` (`displayFormat` declared on currency/numeric-range controls unless period/year range); `uiformat-extra-property-conflict` (same key declared on both `@UiFormat` and `@UISchema.extraProperties`).
     - `WARNING`: `uiformat-prefer-typed-annotation` when `@UISchema.extraProperties` declares `currency`, `locale`, `currencyPosition`, `showCurrencySymbol`, `decimalPlaces`, `allowNegative`, or `displayFormat` without `@UiFormat`.
   - **`uirange-*`:**
     - `ERROR`: `uirange-control-type-incompatible` (target control is not a range/slider control: `PRICE_RANGE`, `INLINE_CURRENCY_RANGE`, `RANGE_SLIDER`, `INLINE_RANGE`, `INLINE_RATING`, `INLINE_DISTANCE_RADIUS`, `INLINE_SCORE_PRIORITY`, `TIME_RANGE`, `INLINE_PERIOD_RANGE`, `INLINE_YEAR_RANGE`, `INLINE_MONTH_RANGE`); `uirange-operator-modes-unsupported` (declaring `operatorModes`, `defaultOperatorMode`, `showOperatorModes`, or preset `mode` on `RANGE_SLIDER` / `INLINE_RANGE`, which do not consume operator modes in Angular); `uirange-bounds-invalid` (non-numeric or non-finite `sliderStep`/`shiftStep`/`minDistance`/`maxDistance`/`min`/`max`/`value`/`start`/`end`; `sliderStep <= 0`; `shiftStep <= 0`; `minDistance < 0`; `maxDistance <= 0`; `minDistance > maxDistance`; `min > max`; `start >= end`; `value` combined with `min` or `max` on `@UiRangePreset`; `mode` incompatible with bounds; declared `min`/`max`/`value`/`mark`/`band` outside effective `[min, max]` resolved from `@UISchema(numericMin/numericMax/min/max)` or Bean Validation `@Min`/`@Max`/`@DecimalMin`/`@DecimalMax` when present); `uirange-preset-label-blank`; `uirange-preset-duplicate-id` (on non-blank `id`s); `uirange-preset-icon-invalid` / `uirange-panel-icon-invalid` (not lowercase `snake_case`); `uirange-default-operator-not-enabled`; `uirange-marks-conflict` (`showMarks = FALSE` + non-empty `marks`); `uirange-operator-modes-conflict` (`showOperatorModes = FALSE` + non-empty `operatorModes`); `uirange-extra-property-conflict` (same key declared on both `@UiRange` and `@UISchema.extraProperties`).
     - `WARNING`: `uirange-prefer-typed-annotation` when `@UISchema.extraProperties` declares range keys (`quickPresets`, `operatorModes`, `marks`, `semanticBands`, `inlinePanelTitle`, `inlinePanelIcon`, `showAnchors`, `sliderStep`, `startLabel`, `endLabel`, etc.) without `@UiRange`.

---

### 5.3 Wave 2 — Complete `@UiPresentation`

#### A. Alignment with `x-ui-field.schema.json` and Angular Consumers

Inspection of `x-ui-field.schema.json` (lines 487–525), `table-config-reconciler.ts` (lines 632–694), and `resource-quick-view.service.ts` (lines 1657–1663) proves two facts:
1. `@UISchema(tone, iconTrue, iconFalse, toneTrue, toneFalse, labelTrue, labelFalse)` emits keys at the **root** `x-ui.*`, whereas `x-ui-field.schema.json` defines `tone`, `toneTrue`, `toneFalse`, `iconTrue`, `iconFalse`, `labelTrue`, and `labelFalse` **inside `x-ui.presentation`** (and Angular table renderers for `chip`, `badge`, `status`, `progress`, `rating` read `presentation.tone` and `presentation.icon`, not root `x-ui.tone` / `x-ui.icon`).
2. `presentation.icon` is often intentionally distinct from `@UISchema.icon` (form control icon vs. readonly badge/cell icon), and `presentation.variant` is an untyped legacy alias of `presentation.presenter` (must **not** be exposed as `String variant()`).

Therefore, **`@UiPresentation` owns the full static scalar/interaction surface of `x-ui.presentation`**:

```java
public enum PresentationPresenter {
    AUTO(""),
    TEXT("text"),
    BADGE("badge"),
    CHIP("chip"),
    STATUS("status"),
    ICON_VALUE("iconValue"),
    PROGRESS("progress"),
    RATING("rating"),
    MICRO_VISUALIZATION("microVisualization");
    // Note: Angular FieldPresenterKind also defines 'code'; aligning 'code' in schema/resolver is tracked separately if needed.
}

public enum PresentationAppearance {
    AUTO(""),
    PLAIN("plain"),
    SOFT("soft"),
    OUTLINED("outlined"),
    FILLED("filled");
}

public enum PresentationTone {
    UNSPECIFIED(""),
    NEUTRAL("neutral"),
    MUTED("muted"),
    PRIMARY("primary"),
    SECONDARY("secondary"),
    INFO("info"),
    SUCCESS("success"),
    WARNING("warning"),
    DANGER("danger"),
    CRITICAL("critical"),
    POSITIVE("positive"),
    NEGATIVE("negative");
}

@Documented
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiPresentation {
    PresentationPresenter presenter() default PresentationPresenter.AUTO;
    PresentationAppearance appearance() default PresentationAppearance.AUTO;
    PresentationTone tone() default PresentationTone.UNSPECIFIED;
    String icon() default "";
    String label() default "";
    String prefix() default "";
    String suffix() default "";
    String badge() default "";
    String tooltip() default "";

    // Readonly boolean-state overrides inside x-ui.presentation
    String iconTrue() default "";
    String iconFalse() default "";
    String labelTrue() default "";
    String labelFalse() default "";
    PresentationTone toneTrue() default PresentationTone.UNSPECIFIED;
    PresentationTone toneFalse() default PresentationTone.UNSPECIFIED;

    // Readonly interactions (x-ui.presentation.interactions.*)
    UiBoolean copyable() default UiBoolean.AUTO;
    UiBoolean details() default UiBoolean.AUTO;
    UiBoolean expandable() default UiBoolean.AUTO;
    UiBoolean linkable() default UiBoolean.AUTO;
}
```

> **Boundary with `@UISchema` boolean attributes & `@MicroVisualization`:** `@UISchema(toneTrue/toneFalse/iconTrue/iconFalse/labelTrue/labelFalse)` continues functioning as before for root `x-ui.*` / `table-config-reconciler.ts#resolveBooleanToneConditionalRenderers` backward compatibility; `@UiPresentation` maps directly to `x-ui.presentation.*` and merges into any existing `x-ui.presentation` object (preserving `visualization` from `@MicroVisualization` and `interactions.quickView`).

#### B. Reviewer Rules (`uipresentation-*`) & Regression Guard

- `ERROR`:
  - `uipresentation-conflict-with-microvisualization` (`@UiPresentation(presenter != AUTO, != MICRO_VISUALIZATION)` combined with `@MicroVisualization`);
  - `uipresentation-icon-invalid` (`icon` / `iconTrue` / `iconFalse` not lowercase `snake_case`);
  - `uipresentation-extra-property-conflict` (same key declared in both `@UiPresentation` and `extraProperties` `presentation.*`).
- `WARNING`:
  - `uipresentation-prefer-typed-annotation` when `extraProperties` uses `presentation.presenter`, `presentation.variant`, `presentation.appearance`, `presentation.tone`, `presentation.icon`, `presentation.label`, `presentation.prefix`, `presentation.suffix`, `presentation.badge`, `presentation.tooltip`, `presentation.iconTrue`/`iconFalse`/`labelTrue`/`labelFalse`/`toneTrue`/`toneFalse`, or `presentation.interactions.{copy,details,expand,link}` without `@UiPresentation`.
- **Mandatory update to `SemanticMetadataReviewer#reviewPresentationIconAffixRedundancy`:** update the existing redundancy checker so it inspects `@UiPresentation` (`icon`, `prefix`, `suffix`) alongside `@UISchema` and `extraProperties`—preventing silent deactivation of `presentation-icon-affix-redundant` when DTOs migrate off `extraProperties`.

---

### 5.4 Wave 3 — `@UiDateRange*`, `@UiOverlayAction`, Relative-Period Consolidation & Request-Scoped Shortcut SPI

#### A. Consolidating `INLINE_RELATIVE_PERIOD` (`relativePeriodOptions`)

Inspection of `InlineRelativePeriodComponent` (`inline-relative-period.component.ts`, lines 818–824 & 1414–1424) shows it already consumes `x-ui.options` (`@UISchema(optionItems = ...)` / `optionEnum = ...`) and ships localized `defaultRelativePeriodOptions()` (`today`, `yesterday`, `last7`, `last30`, `thisMonth`, `lastMonth`, `thisQuarter`, `thisYear`).
- Therefore, Wave 3 **does not introduce a redundant parallel `@UiRelativePeriod` annotation**: hosts migrate `QuickstartRelativePeriodUiOptions` usages onto `@UISchema(optionEnum = ...)` / `@UISchema(optionItems = ...)` (or omit when standard localized defaults suffice).
- `x-ui-field.schema.json` and `FieldConfigProperties` may still document `relativePeriodOptions` (`array` of `{value, label, icon?}`) strictly for backward-compatible validation of legacy payloads.

#### B. Static `@UiDateRange`, `@UiDateRangePreset` & `@UiOverlayAction` Contracts

```java
public enum DateRangeBuiltInShortcut {
    TODAY("today"),
    YESTERDAY("yesterday"),
    THIS_WEEK("thisWeek"),
    LAST_WEEK("lastWeek"),
    THIS_MONTH("thisMonth"),
    LAST_MONTH("lastMonth"),
    THIS_YEAR("thisYear"),
    LAST_YEAR("lastYear");
}

public enum DateRangePresetsPosition {
    UNSPECIFIED(""),
    AUTO("auto"),
    FOOTER("footer"),
    START("start"),
    END("end");
}

public enum DateRangeOverlayApplyMode {
    UNSPECIFIED(""),
    AUTO("auto"),
    EXPLICIT("explicit"),
    IMMEDIATE("immediate"),
    ON_DONE("onDone"),
    CONFIRM("confirm");
}

public enum DateRangePresetPlacement {
    AFTER_BUILT_INS,
    BEFORE_BUILT_INS
}

public enum OverlayActionAppearance {
    UNSPECIFIED(""),
    TEXT("text"),
    OUTLINED("outlined"),
    FILLED("filled"),
    ELEVATED("elevated");
}

public enum OverlayActionColorRole {
    UNSPECIFIED(""),
    PRIMARY("primary"),
    NEUTRAL("neutral"),
    WARNING("warning"),
    DANGER("danger");
}

@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiOverlayAction {
    String label() default "";
    String ariaLabel() default "";
    String icon() default "";
    UiBoolean visible() default UiBoolean.AUTO;
    OverlayActionAppearance appearance() default OverlayActionAppearance.UNSPECIFIED;
    OverlayActionColorRole colorRole() default OverlayActionColorRole.UNSPECIFIED;
}

@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiDateRangePreset {
    String id();
    String label();
    String startDate();      // ISO YYYY-MM-DD
    String endDate();        // ISO YYYY-MM-DD
    String timeZone() default "";
    String icon() default "";
    String description() default "";
    PresentationTone tone() default PresentationTone.UNSPECIFIED;
    String effectiveFrom() default ""; // ISO YYYY-MM-DD
    String effectiveTo() default "";   // ISO YYYY-MM-DD
}

@Documented
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiDateRange {
    DateRangeBuiltInShortcut[] builtInShortcuts() default {};
    UiDateRangePreset[] presets() default {};
    DateRangePresetPlacement presetPlacement() default DateRangePresetPlacement.AFTER_BUILT_INS;

    UiBoolean quickPresetsEnabled() default UiBoolean.AUTO;
    int quickPresetsMaxVisible() default -1;
    DateRangePresetsPosition quickPresetsPosition() default DateRangePresetsPosition.UNSPECIFIED;

    DateRangeOverlayApplyMode overlayApplyMode() default DateRangeOverlayApplyMode.UNSPECIFIED;
    UiOverlayAction applyAction() default @UiOverlayAction;
    UiOverlayAction cancelAction() default @UiOverlayAction;
    UiOverlayAction clearAction() default @UiOverlayAction;
}
```

#### C. Request-Scoped Dynamic Business Period SPI (`ApiDocsController`, NOT OpenAPI Startup)

Moving fiscal, legal, electoral, or payroll periods (e.g., *"Current payroll competence"*, *"Open fiscal quarter"*) depends on the **current date** and **tenant context**.
- **Architectural constraint:** This SPI **must NOT** run inside `CustomOpenApiResolver` or `GlobalOpenApiCustomizer` (which execute once on the shared cached OpenAPI document in `openApiDocumentService`, which would freeze server clock dates at JVM startup and risk cross-tenant leaks).
- **Canonical placement:** Execute the SPI (`DateRangeShortcutProvider` / `DynamicFieldProjectionEnricher`) in the **request-scoped `/schemas/filtered` projection pipeline in `ApiDocsController`**, alongside `CustomFieldSchemaEnricher`, operating only on the per-request cloned `schemaMap`:
  1. Receives `(resourceKey, fieldName, tenant, referenceDate / Clock)` and merges dynamic `StaticDateRangePreset` items into `x-ui.shortcuts` (preserving deterministic order and static entries).
  2. Returns a deterministic **`fingerprint`** incorporated into `ApiDocsController`'s cache key, `X-Schema-Hash`, and strong `ETag`.
  3. Switches `Cache-Control` to `private` (and bounded TTL / `no-cache` when clock-sensitive) whenever dynamic shortcuts are contributed.
  4. Remains explicitly outside immutable `PublishedSchemaPhotograph` digests, keeping structural schema photographs pure and reproducible.

---

## 6. Public Contract Impact & Backward Compatibility Checklist

| Surface | Impact | Compatibility Strategy |
|---|---|---|
| `@UiFormat`, `CurrencyPosition` (Wave 1) | Additive orthogonal formatting annotation under `org.praxisplatform.uischema.annotation`. | 100% opt-in; eliminates scalar misuse of `@UiRange`/`@UiDateRange`; composable via host stereotypes. |
| `@UiRange`, `@UiRangePreset`, `@UiRangeMark`, `@UiRangeBand`, `UiAutoBoolean`, `RangeOperatorMode`, `RangeSemanticTone` (Wave 1) | Additive range annotation family under `org.praxisplatform.uischema.annotation`. | 100% opt-in; existing `extraProperties` remain valid with higher precedence (`applyExtraProperties` runs last). |
| `@UiPresentation`, `PresentationPresenter`, `PresentationAppearance`, `PresentationTone` (Wave 2) | Additive annotation publishing `x-ui.presentation.*` with map merge semantics. | 100% opt-in; preserves `@MicroVisualization` and `@UISchema` root boolean overrides. |
| `@UiDateRange`, `@UiDateRangePreset`, `@UiOverlayAction`, enums & request-scoped SPI (Wave 3 + P1) | Additive annotation + request-scoped `ApiDocsController` SPI (`tenant`, `Clock`, `referenceDate(ZoneId)`, `order`, `placement`, `fingerprint`). | 100% opt-in; eliminates `QuickstartBusinessDateRangeUiOptions`; `QuickstartRelativePeriodUiOptions` migrates to `@UISchema(optionItems / optionEnum)`. |
| `@UiInlineOverlay` (P0) | Orthogonal inline overlay annotation (`applyMode`, `applyAction`, `cancelAction`, `clearAction`) usable on all `INLINE_*` controls (`INLINE_CURRENCY_RANGE`, `INLINE_ENTITY_LOOKUP`, `INLINE_MULTISELECT`, `INLINE_DATE_RANGE`, etc.). | 100% opt-in; decouples `inlineOverlay` from `@UiDateRange` compatibility and eliminates contradictory warnings on non-date-range inline controls. |
| `FieldConfigProperties` & `docs/spec/x-ui-field.schema.json` | Adds 15 constants (`CURRENCY`, `LOCALE`, `CURRENCY_POSITION`, `SHOW_CURRENCY_SYMBOL`, `DECIMAL_PLACES`, `ALLOW_NEGATIVE`, `DISPLAY_FORMAT`, `QUICK_PRESETS`, `QUICK_PRESETS_AUTO`, `QUICK_PRESETS_LABELS`, `START_LABEL`, `END_LABEL`, `SHORTCUTS`, `INLINE_QUICK_PRESETS`, `INLINE_OVERLAY`); adds `rangeQuickPreset` (`start`/`end` as `["number", "string"]`, preserving `boolean` and numeric arrays); adds `"year"` to `numericFormat`; adds polymorphic `displayFormat` and `staticDateRangePreset.order`. | Backward-compatible schema evolution; supports `InlinePeriodRangePreset`, `MaterialTimeRangeQuickPreset`, and `MaterialYearInputMetadata`. |
| `CustomOpenApiResolver` & `FilterFieldMetadataInheritanceSupport` | Emits `"min"`/`"max"` for `@UiRangePreset`, omits `disabled=false` on marks; performs attribute-level stereotype + direct override merge via `ResolverUtils.getAnnotationsInPrecedenceOrder(...)`; infers `valuePresentation.type = "currency"` when scalar fields publish `x-ui.currency`; inherits omitted `@UiFormat` keys onto compatible `FilterDTO` targets (`BETWEEN`, `GREATER_OR_EQUAL`, `LESS_OR_EQUAL`, `ON_DATE`); enforces per-key strict JSON & type validation on structured `extraProperties`. | Zero breaking change for Angular; catches previously silent malformed JSON (including non-brace strings) at build/test time. |
| `SemanticMetadataReviewer` | Performs precedence-ordered stereotype merge across `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`; emits `ERROR` on invalid annotation values or `@Ui*` + `extraProperties` conflicts; emits `WARNING` on `*-prefer-typed-annotation` (including `uiinlineoverlay-prefer-typed-annotation` and `uidaterange-inline-options-on-non-inline-control`); updates `reviewPresentationIconAffixRedundancy` for `@UiPresentation`. | Gradual adoption: existing host gate tests checking `ERROR` severity do not break prematurely. |
| `GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md`, `AI-RESOURCE-BLUEPRINT.md` & `TYPED-XUI-ANNOTATIONS-GUIDE.md` | Replace raw JSON `@ExtensionProperty` examples with `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay` and publish dedicated practical guide. | Documentation synchronized with Waves 1–3 + P0/P1 implementation in `praxis-metadata-starter`. |

---

## 7. Phased Adoption, Migration & Workaround Removal Plan

1. **Wave 1 — `praxis-metadata-starter` (`@UiFormat`, `@UiRange*` & Schema/Parser Hardening):**
   - Implement `@UiFormat`, `@UiRange*`, enums, all 12 `FieldConfigProperties` constants, `docs/spec/x-ui-field.schema.json` (`rangeQuickPreset` with `["number", "string"]` `start`/`end` + `boolean`/numeric shorthand preservation + `"year"` in `numericFormat` + polymorphic `displayFormat`), `CustomOpenApiResolver` (`applyUiFormat` + `applyUiRange` + strict typed JSON parsing), `uiformat-*`/`uirange-*` diagnostics + meta-annotation tests, and update `GUIA-00` / `AI-RESOURCE-BLUEPRINT.md`.
   - Migrate scalar `currency`/`locale`/`decimalPlaces`/`displayFormat` and range configs in `praxis-api-quickstart` and `praxis-workforce-showcase`.
2. **Wave 2 — `praxis-metadata-starter` (`@UiPresentation`):**
   - Implement `@UiPresentation`, `PresentationTone`, post-explicit merge ordering in `CustomOpenApiResolver`, `uipresentation-*` checks, and `reviewPresentationIconAffixRedundancy` support for `@UiPresentation`.
   - Migrate `presentation.*` entries in `praxis-api-quickstart` and `praxis-workforce-showcase`.
3. **Wave 3 — `praxis-metadata-starter` (`@UiDateRange*`, Relative-Period Consolidation & Request-Scoped Shortcut SPI):**
   - Implement `@UiDateRange*`, `@UiOverlayAction`, enums with `UNSPECIFIED` sentinels, and the request-scoped `/schemas/filtered` SPI in `ApiDocsController` (with `fingerprint`, `ETag`/`X-Schema-Hash`, and `Cache-Control: private`).
   - Remove `QuickstartBusinessDateRangeUiOptions` and `QuickstartRelativePeriodUiOptions` (migrating relative periods to `@UISchema(optionItems / optionEnum)` or component defaults) from `praxis-api-quickstart`.

---

## 8. Neutral Acceptance Criteria & Focused Verification

1. **Wire Parity & Schema Conformance (`CustomOpenApiResolverTest`, `ExplicitAdvancedPropsTest`, `InlineCurrencyRangeSchemaContractTest`, `DateRangeShortcutSchemaContractTest`, `DateGranularitySchemaContractTest`):**
   - `@UiFormat` on scalar `BigDecimal` / `LocalDate` / `OffsetDateTime` and `@UiFormat` + `@UiRange` on range filters serialize exact `x-ui` maps (`currency`, `locale`, `decimalPlaces`, `displayFormat`, `inlinePanelTitle`, `showAnchors: "auto"`, `operatorModes`, `quickPresets` using `"min"`/`"max"`, `marks` omitting `disabled: false`, `semanticBands`) that validate against `docs/spec/x-ui-field.schema.json` (and packaged `META-INF/praxis/spec/x-ui-field.schema.json`).
   - `@UiFormat(currency = "BRL")` without `@UISchema` and with `@UISchema` both produce consistent `x-ui.currency` while keeping `array` range fields safe from unintended `valuePresentation` mutation.
   - Malformed JSON (including non-brace strings like `"invalid"`) in structured `extraProperties` (`quickPresets`, `operatorModes`, `marks`, `semanticBands`, `shortcuts`, `inlineQuickPresets`, `inlineOverlay`, `inlineDistribution`) throws `IllegalArgumentException` with an accurate key-specific message instead of silently emitting a raw `String`.
2. **Merge & Precedence Stability (`@UiPresentation` + `@MicroVisualization` + `UISchemaPreset`):**
   - `@UISchema(preset = ..., icon = "toggle_on")` + `@UiPresentation(presenter = BADGE, icon = "shield", tone = WARNING)` preserves `x-ui.presentation.icon = "shield"` and `x-ui.presentation.tone = "warning"`.
   - `@MicroVisualization` + `@UiPresentation(appearance = SOFT, tooltip = "...")` preserves both `presentation.presenter = "microVisualization"`, `presentation.visualization`, and `@UiPresentation` attributes without map overwrite.
3. **Meta-Annotation, Hash & Request-Scoped SPI Isolation (`X-Schema-Hash`):**
   - Host stereotype annotations (`@BrlCurrency`, `@BrDate`, `@SalaryRangeDefaults`) resolve identically to direct field annotations in both `CustomOpenApiResolver` and `SemanticMetadataReviewer`.
   - Existing DTOs without the new annotations produce unchanged `X-Schema-Hash` digests.
   - Wave 3 dynamic date-range SPI varies cleanly by `tenant` and `Clock`, updates `X-Schema-Hash`/`ETag`, sets `Cache-Control: private`, and never leaks between tenants or across day boundaries.
4. **Reviewer Diagnostics (`SemanticMetadataReviewerTest`):**
   - Invalid ISO currency, invalid BCP-47 locale, negative `decimalPlaces`, invalid `UiRange` bounds (`sliderStep <= 0`, `minDistance > maxDistance`, `min > max`, `start >= end`, `value` combined with `min`/`max`, out-of-range vs effective min/max), invalid `snake_case` icons, missing `defaultOperatorMode` in `operatorModes`, `operatorModes` on `INLINE_RANGE`/`RANGE_SLIDER`, and `showMarks = FALSE` + `marks` emit `ERROR`.
   - `reviewPresentationIconAffixRedundancy` emits `WARNING` for redundant `@UiPresentation(icon = ..., prefix/suffix = ...)` just as it does for `extraProperties`.
   - Legacy `extraProperties` keys emit `WARNING` (`*-prefer-typed-annotation`); simultaneous declaration with `@Ui*` emits `ERROR` (`*-extra-property-conflict`).
5. **Cross-Stack Angular Parity (`@praxisui/dynamic-fields`, `@praxisui/table`, `@praxisui/core`):**
   - Serialized JSON from `@UiFormat` + `@UiRange` + `@UiRangePreset` (`min`/`max`/`value`/`mode`) hydrates `InlineCurrencyRangeComponent`, `InlineRangeSliderComponent`, `MaterialRangeSliderComponent`, `MaterialPriceRangeComponent` (`startLabel`/`endLabel`), `MaterialCurrencyComponent`, and `MaterialDatepickerComponent` identically in integration/spec fixtures.
   - Serialized `x-ui.presentation` from `@UiPresentation` hydrates `table-config-reconciler.ts` (`chip`, `badge`, `status`, `iconValue`) and `resource-quick-view.service.ts` identically.
6. **Success Metric:** `> 80%` reduction in `@ExtensionProperty` declarations across `praxis-api-quickstart` (eliminating ~203+ of 249 declarations across `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, and `@UISchema` static options) and `praxis-workforce-showcase`, with `0` escaped JSON strings for static range, date-shortcut, or relative-period configurations.
