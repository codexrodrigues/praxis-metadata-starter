# RFC (`PLAT-EVO-C`) — Dynamic `@Threshold` (`ratioToTarget`, `*Expr`, Half-Open Bounds) & `TrailKind.DISTRIBUTION_QUANTILES` in `@CalculationMemory`

- **ID:** `PLAT-EVO-C`
- **Status:** `proposed`
- **Date:** `2026-11-30`
- **Canonical Owner:** `praxis-metadata-starter` (annotations, `CustomOpenApiResolver`, `CalculationMemoryMetadataResolver`, `PraxisExpressionStaticValidator`, `docs/spec/`) with coordinated runtime materialization in `praxis-ui-angular` (`@praxisui/core`, `@praxisui/table`, `@praxisui/charts`, `@praxisui/crud`, `@praxisui/rich-content`)
- **Affected Consumers:** `praxis-api-quickstart`, `praxis-workforce-showcase`, `@praxisui/core`, `@praxisui/table`, `@praxisui/charts`, `@praxisui/crud`, `@praxisui/rich-content`, `@praxisui/ai`
- **Outcome Class:** `platform-gap`
- **Change Classification:** `arquitetural` + `transversal` + `contrato-publico` (`x-ui`, `@MicroVisualization`, `@Threshold`, `@CalculationMemory`, `@CalculationTrail`, `StepKind`, `docs/spec/*.schema.json`)

---

## 1. Objective

Close two expressive gaps discovered in multi-tier fiscal and stochastic-simulation resources:
1. Enable dynamic, target-relative, non-overlapping threshold bands in `@MicroVisualization` / `@Threshold` (`minExpr`, `maxExpr`, `valueExpr`, `equalsExpr`, `labelExpr`, `ratioToTarget`, `minExclusive`, `maxExclusive`), statically validated by `PraxisExpressionStaticValidator` and evaluated per row with cache-safe dependency tracking in `@praxisui/core` and `@praxisui/table`.
2. Add explicit trail taxonomy (`TrailKind`: `ADDITIVE_WATERFALL`, `DISTRIBUTION_QUANTILES`, `RATIO_COMPARISON`) and statistical `StepKind` roles (`QUANTILE`, `TAIL_RISK`, `PROBABILITY`, `BENCHMARK`, `DELTA`, `METRIC`) to `@CalculationMemory` / `@CalculationTrail` so quantile envelopes (`P05`/`P25`/`P50`/`P75`/`P95`/`CVaR95`), exceedance probabilities, and pre/post ratio comparisons are modeled faithfully without inventing artificial additive algebraic identities.

Related schema specification: [x-ui-field.schema.json](../spec/x-ui-field.schema.json).

---

## 2. Observed Evidence, Affected Jobs & Workaround Cost

### 2.1 Gap 1 — Static-Only `@Threshold` Constants vs Tiered Ceilings

- **Affected job:** Enterprise payroll and budget tables render occupancy or spending indicators (`personnelSpendPct`) against statutory limits that vary per row (`row.statutoryCeilingPct` = 49% for central executive tiers, 54% for regional agencies, 60% for consolidated fiscal entities).
- **Current limitation observed:**
  - `org.praxisplatform.uischema.annotation.Threshold` only defines compile-time constants (`double min()`, `double max()`, `double value()`, `String equalsValue()`, `String tone()`, `String label()`).
  - `CustomOpenApiResolver.applyMicroVisualization(...)` requires at least one static constant in `Threshold` (otherwise logs a warning and discards the threshold) and does not serialize threshold-level `*Expr` attributes.
  - `docs/spec/x-ui-field.schema.json` declares `"additionalProperties": false` on `presentation.visualization.thresholds.items`.
  - `PraxisExpressionStaticValidator` validates `VISUALIZATION_EXPR_KEYS` at the visualization root (`thresholdsExpr`, `valueExpr`, `targetExpr`, etc.) **but never inspects items inside `viz.get("thresholds")`**.
- **Current workaround & cost:**
  - Hosts either hardcode misleading single-tier thresholds (e.g., classifying 48% as `success` even when the row's statutory ceiling is 49%, violating the warning zone!), **or** normalize values inside DTO projection fields (`ratioOfCeiling = spend / ceiling * 100`) which decouples the cell readout from the real statutory metric and forces `@UISchema` presentation workarounds.

### 2.2 Gap 2 — Additive-Only `@CalculationTrail` vs Quantile & Distributional Outputs

- **Affected job:** Analytical drawers (`PraxisAnalyticalDrawerComponent`) and calculation breakdown components (`PraxisCalculationWaterfallComponent`) explain both deterministic legal formulas (`base + additions - deductions <= cap -> result`) **and** non-additive stochastic or distributional outcomes (`P05`, `P25`, `P50`, `P75`, `P95`, `CVaR95`, breach probabilities `P(spend > limit)`, or ratio comparisons such as pre/post inequality dispersion).
- **Current limitation observed:**
  - `@CalculationTrail` has no `kind()` discriminator (`TrailKind`).
  - `CalculationMemoryMetadataResolver`, `PraxisAnalyticalDrawerComponent` (`resolveCalculationTrail` / `resolveTrailBridgeSteps`), and `normalizeCalculationWaterfallTrails` (`@praxisui/charts`) assume every trail is an additive waterfall (`base -> addition -> deduction -> factor -> cap -> result` rendered in `bridge` / `pipeline` / waterfall bar modes).
  - `StepKind` (`org.praxisplatform.uischema.annotation.StepKind`) only contains `BASE`, `ADDITION`, `DEDUCTION`, `FACTOR`, `CAP`, `SUBTOTAL`.
- **Current workaround & cost:**
  - To avoid misleading waterfall bars or duplicating `baseExpr` into `additionExpr`, hosts write tautological formulas like `p90Terminal = p50Terminal + (p90Terminal - p50Terminal)` or stuff summary percentiles into generic `SUBTOTAL` steps — distorting probabilistic semantics in UI charts and AI explanations.

---

## 3. Native Platform Inventory & Adherence Matrix

| Capability | Current Source | Adherence |
|---|---|---|
| Micro-visualization expressions (`valueExpr`, `targetExpr`, `thresholdsExpr`) | `@MicroVisualization`, `CustomOpenApiResolver.applyMicroVisualization`, `PraxisExpressionStaticValidator` | `supported-partially` |
| Static inclusive threshold matching (`equals`, `min`, `max`, `value`) | `@Threshold`, `resolvePraxisMicroVisualizationTone(...)` (`@praxisui/core`, lines 323-335 inclusive bounds) | `supported-partially` |
| Dynamic per-threshold bounds (`*Expr`, `ratioToTarget`, half-open `minExclusive`/`maxExclusive`) | Not present in `@Threshold`, `x-ui-field.schema.json`, `@praxisui/core`, or `@praxisui/table` signature cache | `platform-gap` |
| Additive calculation memory (`@CalculationMemory`, `@CalculationTrail`, `@CalculationStep`) | `CalculationMemoryMetadataResolver`, `ApiDocsController` (`schemaType=response`), `PraxisAnalyticalDrawerComponent`, `PraxisCalculationWaterfallComponent` | `already-supported` (for additive trails) |
| Non-additive quantile/comparison trails (`TrailKind.DISTRIBUTION_QUANTILES`, `TrailKind.RATIO_COMPARISON`) | Not present in `@CalculationTrail`, `StepKind`, `PraxisExpressionStaticValidator`, `@praxisui/table`, `@praxisui/charts`, or `@praxisui/ai` | `platform-gap` |

---

## 4. Evaluated Alternatives & Rejected Options

| Option | Description | Decision & Rationale |
|---|---|---|
| **Option 1 (Rejected)** | Rely exclusively on `@MicroVisualization.thresholdsExpr()` returning raw JSON array strings/objects from DTO fields. | **Rejected.** Forces every DTO to materialize a synthetic JSON/list column per micro-visualization just to scale warning/danger percentages, bloating payload size and bypassing `@Threshold` declarative validation. |
| **Option 2 (Rejected)** | Allow arbitrary unvalidated `extraProperties` on `@Threshold` or keep `StepKind.SUBTOTAL` for stochastic quantiles, and keep inclusive `min`/`max` only. | **Rejected.** Weakens `x-ui-field.schema.json` (`additionalProperties: false`), disables `PraxisExpressionStaticValidator` compile/startup safety, leaves exact threshold boundary overlap (`num == 0.95` or `num == 1.00`) broken, and causes waterfall bridge renderers to draw cumulative sums over quantiles. |
| **Option 3 (Accepted)** | Extend `@Threshold` with `minExpr`/`maxExpr`/`valueExpr`/`equalsExpr`/`labelExpr`, `ratioToTarget`, and `minExclusive`/`maxExclusive`, and introduce `TrailKind` (`ADDITIVE_WATERFALL`, `DISTRIBUTION_QUANTILES`, `RATIO_COMPARISON`) + `StepKind.QUANTILE` (et al.) with strict static validation and multi-package Angular materialization. | **Accepted.** Preserves declarative governance, passes full expression checks at startup, removes exact boundary collisions, and separates additive waterfalls from quantile/ratio envelopes across `@praxisui/core`, `@praxisui/table`, `@praxisui/charts`, `@praxisui/crud`, `@praxisui/rich-content`, and `@praxisui/ai`. |

---

## 5. Proposed Canonical Architecture & Contracts

### 5.1 Part 1 — Dynamic `@Threshold`, `ratioToTarget` & Half-Open Boundary Semantics

#### A. Java Annotation Contract (`org.praxisplatform.uischema.annotation.Threshold`)

```java
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Target({})
public @interface Threshold {
    double min() default Double.NaN;
    String minExpr() default "";
    boolean minExclusive() default false;

    double max() default Double.NaN;
    String maxExpr() default "";
    boolean maxExclusive() default false;

    double value() default Double.NaN;
    String valueExpr() default "";

    String equalsValue() default "";
    String equalsExpr() default "";

    String tone() default "info";

    String label() default "";
    String labelExpr() default "";

    /**
     * When true, numeric bounds (min/max/value and their *Expr counterparts) are evaluated
     * against (resolvedValue / resolvedTarget) rather than raw resolvedValue, and bullet
     * bands scale proportionally against the enclosing visualization's target/targetExpr.
     */
    boolean ratioToTarget() default false;
}
```

> **Boundary Overlap Defect Caught & Fixed:** Verified in `projects/praxis-core/src/lib/models/presentation-visualization.model.ts` (lines 323-335): `resolvePraxisMicroVisualizationTone(...)` currently evaluates `min` and `max` **inclusively** (`num >= t.min && num <= t.max`) in declared order. Without `minExclusive` / `maxExclusive`, adjacent bands such as `[0, 0.90]`, `[0.90, 0.95]`, `[0.95, 1.00]`, `[1.00, +inf)` misclassify exact cutoffs (`0.95` matches `warning` instead of `danger`, and `1.00` matches `danger` instead of `critical`)! Adding `minExclusive` / `maxExclusive` (default `false` for backward compatibility) makes half-open bands `[min, max)` exact and deterministic.

#### B. OpenAPI `x-ui` Emission (`CustomOpenApiResolver.applyMicroVisualization`)

Inside `x-ui.presentation.visualization.thresholds[]`:
- Emit `"min"` or `"minExpr"`, `"max"` or `"maxExpr"`, `"value"` or `"valueExpr"`, `"equals"` or `"equalsExpr"`, `"tone"`, `"label"` or `"labelExpr"`, plus `"minExclusive": true`, `"maxExclusive": true`, and `"ratioToTarget": true` (boolean flags omitted when `false` for wire compactness).
- **Static & Mutual-Exclusivity Rules enforced by `CustomOpenApiResolver` / `PraxisExpressionStaticValidator`:**
  1. `hasCondition` is satisfied if at least one of `{min, minExpr, max, maxExpr, value, valueExpr, equalsValue, equalsExpr}` is declared; otherwise log warning and discard as today.
  2. Declaring both static and dynamic values for the same bound on a single `@Threshold` (e.g., both `min` and `minExpr`, `max` and `maxExpr`, `value` and `valueExpr`, `equalsValue` and `equalsExpr`, or `label` and `labelExpr`) is a **strict validation error** (fail startup in strict mode).
  3. Declaring `ratioToTarget = true` requires the enclosing `@MicroVisualization` to declare either a finite non-zero `target()` or a non-blank `targetExpr()`; otherwise reject with a validation error (never infer an arbitrary denominator).
  4. `tone()` remains validated against `QuickFilterTone.allowedWireValues()`.

#### C. `PraxisExpressionStaticValidator` & `x-ui-field.schema.json`

1. In `PraxisExpressionStaticValidator.validateSchemaExpressions(...)`, iterate `viz.get("thresholds")`:
   - For each threshold map `t` at index `i`, validate `"minExpr"`, `"maxExpr"`, `"valueExpr"`, `"equalsExpr"`, and `"labelExpr"` via `validateVizField(...)` against `validPropNames` (context: `schemaName + "." + propName + ".thresholds[" + i + "]." + key`).
   - Enforce mutual exclusivity between static/dynamic pairs and `ratioToTarget -> (target || targetExpr)` invariant.
2. In `docs/spec/x-ui-field.schema.json` under `presentation.visualization.properties.thresholds.items.properties` (retaining `"additionalProperties": false`):
   - Match the existing `thresholdsExpr` / `itemsExpr` schema shape (`{ "oneOf": [{ "type": "string", "minLength": 1 }, { "type": "object" }] }` supporting both expression strings and JsonLogic AST objects, identically to TypeScript `JsonLogicExpression | string`) for `"minExpr"`, `"maxExpr"`, `"valueExpr"`, `"equalsExpr"`, and `"labelExpr"`;
   - Add `"minExclusive": { "type": "boolean" }`, `"maxExclusive": { "type": "boolean" }`, and `"ratioToTarget": { "type": "boolean" }`.
3. **Tone Normalization Parity (`QuickFilterTone` vs `PraxisPresentationVisualizationTone`):**
   - `x-ui-field.schema.json` permits the 10-value `QuickFilterTone` set (`neutral`, `primary`, `secondary`, `info`, `success`, `warning`, `danger`, `critical`, `positive`, `negative`), whereas `@praxisui/core`'s `VISUALIZATION_TONES` / `STACKED_BAR_TONE_PAINT` supports the 6 visualization tones (`neutral`, `info`, `success`, `warning`, `danger`, `critical`). `@praxisui/core` MUST normalize alias tones deterministically (`positive -> success`, `negative -> danger`, `primary -> info`, `secondary -> neutral`, `muted -> neutral`) rather than dropping unknown tones at runtime!

#### D. `@praxisui/core` & Multi-Package Angular Materialization

1. **Models & Evaluator (`projects/praxis-core/src/lib/models/presentation-visualization.model.ts` & `PraxisMicroVizHostComponent`):**
   ```ts
   export interface PraxisPresentationVisualizationThreshold {
     label?: string;
     labelExpr?: JsonLogicExpression | string;
     value?: number;
     valueExpr?: JsonLogicExpression | string;
     min?: number;
     minExpr?: JsonLogicExpression | string;
     minExclusive?: boolean;
     max?: number;
     maxExpr?: JsonLogicExpression | string;
     maxExclusive?: boolean;
     equals?: unknown;
     equalsExpr?: JsonLogicExpression | string;
     ratioToTarget?: boolean;
     tone?: PraxisPresentationVisualizationTone;
   }
   ```
   - Per-row threshold resolution pipeline:
     - First evaluate `minExpr`, `maxExpr`, `valueExpr`, `equalsExpr`, and `labelExpr` against the row context (including related row columns and environment variables) and normalize any alias tone (`positive -> success`, etc.).
     - Compute bound checks with explicit exclusivity:
       - Lower bound check: `t.minExclusive ? num > t.min : num >= t.min`;
       - Upper bound check: `t.maxExclusive ? num < t.max : num <= t.max`.
     - If `t.ratioToTarget === true`:
       - **Fail-closed denominator guard:** resolve `effectiveTarget` from `targetExpr` / `target`; if `resolvedTarget === undefined || !Number.isFinite(resolvedTarget) || resolvedTarget <= 0`, skip ratio evaluation for that threshold (never divide by `0` or emit `NaN`/`Infinity`; fall back to next matching threshold or `fallbackTone` / `'neutral'`).
       - Otherwise compare `ratio = num / resolvedTarget` against the threshold's bounds and convert `bullet` band endpoints (`min * resolvedTarget`, `max * resolvedTarget`) before computing scale percentages in `PraxisMicroVizHostComponent`.
2. **Verified Table Row Signature Caching & Consumer Parity (`praxis-ui-angular`):**
   - `projects/praxis-table/src/lib/praxis-table.ts` (lines 26273-26335): update the micro-visualization signature dependency scanner (`signaturePaths`) to walk `thresholds[]` and `conditionalRenderers[].renderer.microVisualization.visualization.thresholds[]` (`minExpr`, `maxExpr`, `valueExpr`, `equalsExpr`, `labelExpr`) so table cell memoization invalidates whenever a referenced dynamic ceiling column (e.g., `row.prudentialAlertLimit`) changes!
   - Propagate dynamic threshold evaluation consistently across sibling micro-visualization consumers that normalize `thresholdsExpr`:
     - `projects/praxis-table/src/lib/components/praxis-analytical-drawer/praxis-analytical-drawer.component.ts` (line 5958 `applyArrayExpr('thresholds', viz.thresholdsExpr)`)
     - `projects/praxis-crud/src/lib/components/praxis-kpi-band/praxis-kpi-band.component.ts` (line 1497)
     - `projects/praxis-rich-content/src/lib/praxis-rich-content.ts` (line 7513)
     - `projects/praxis-table/src/lib/columns-config-editor/columns-config-editor.component.ts` (lines 5281, 6136) and authoring schema/manifests (`praxis-table-authoring-manifest.ts`, `praxis-crud-authoring-manifest.ts`).

#### E. Neutral Example (`payroll.fiscal-indicators`)

```java
@MicroVisualization(
    kind = MicroVisualizationKind.BULLET,
    valueExpr = "row.personnelSpendPct",
    targetExpr = "row.statutoryCeilingPct",
    maxExpr = "row.statutoryCeilingPct * 1.15",
    valueSuffix = "%",
    fallbackText = "Personnel expenditure ratio vs statutory ceiling",
    thresholds = {
        @Threshold(max = 0.90, maxExclusive = true, ratioToTarget = true, tone = "success", label = "Within compliant band (<90%)"),
        @Threshold(min = 0.90, max = 0.95, maxExclusive = true, ratioToTarget = true, tone = "warning", label = "Alert threshold [90%, 95%)"),
        @Threshold(min = 0.95, max = 1.00, maxExclusive = true, ratioToTarget = true, tone = "danger", label = "Prudential zone [95%, 100%)"),
        @Threshold(min = 1.00, ratioToTarget = true, tone = "critical", label = "Statutory ceiling reached or exceeded (>=100%)")
    }
)
private BigDecimal personnelSpendPct;
```
For an entity with `statutoryCeilingPct = 49.0`, `48.0%` yields `ratio = 0.9796 -> danger`; exact `49.0%` yields `ratio = 1.0000 -> critical` (skipping the half-open `[0.95, 1.00)` band cleanly); whereas for an entity with `statutoryCeilingPct = 54.0`, `48.0%` yields `ratio = 0.8889 -> success`.
*(Alternatively, when limits vary independently of a linear ratio — e.g., absolute currency bands — hosts use `@Threshold(minExpr = "row.prudentialWarningLimit", maxExpr = "row.prudentialAlertLimit", maxExclusive = true, tone = "warning")` directly without `ratioToTarget`.)*

---

### 5.2 Part 2 — `TrailKind.DISTRIBUTION_QUANTILES` & `TrailKind.RATIO_COMPARISON` in `@CalculationMemory`

#### A. Canonical `TrailKind` & Extended `StepKind` (`org.praxisplatform.uischema.annotation`)

```java
public enum TrailKind {
    /**
     * Classical deterministic decomposition: Base (+ Additions) (- Deductions) (* Factor) (<= Cap) -> Result.
     */
    ADDITIVE_WATERFALL("additive_waterfall"),

    /**
     * Non-additive quantile or probabilistic envelope (e.g., P05 / P25 / P50 / P75 / P95 / CVaR95,
     * exceedance probability, and statutory benchmark markers).
     */
    DISTRIBUTION_QUANTILES("distribution_quantiles"),

    /**
     * Comparative ratios or pre/post dispersion metrics (e.g., baseline vs simulated index,
     * concentration delta, compliance headrooms) that do not form a cumulative waterfall.
     */
    RATIO_COMPARISON("ratio_comparison");

    private final String wireValue;
    TrailKind(String wireValue) { this.wireValue = wireValue; }
    public String wireValue() { return wireValue; }
}
```

Extend `org.praxisplatform.uischema.annotation.StepKind` (already used by `@CalculationStep.kind()`):
```java
public enum StepKind {
    BASE("base"),
    ADDITION("addition"),
    DEDUCTION("deduction"),
    FACTOR("factor"),
    CAP("cap"),
    SUBTOTAL("subtotal"),
    QUANTILE("quantile"),
    TAIL_RISK("tail_risk"),
    PROBABILITY("probability"),
    BENCHMARK("benchmark"),
    DELTA("delta"),
    METRIC("metric");
    // wireValue() unchanged
}
```

Add `kind()` to `@CalculationTrail`:
```java
TrailKind kind() default TrailKind.ADDITIVE_WATERFALL;
```
No speculative extra attributes are added to `@CalculationStep`; quantile role semantics rest cleanly on `TrailKind` + `StepKind.QUANTILE` (and siblings) paired with existing `label`, `expr`, `format`, `hintExpr`, and `legalBasis`.

#### B. Serialization (`CalculationMemoryMetadataResolver`) & JSON Schema

- `CalculationMemoryMetadataResolver.toTrailMap(...)` emits `"kind": (trail.kind() != null ? trail.kind() : TrailKind.ADDITIVE_WATERFALL).wireValue()`.
- `toStepMap(...)` serializes new `StepKind` wire tokens (`"quantile"`, `"tail_risk"`, `"probability"`, `"benchmark"`, `"delta"`, `"metric"`) identically in `"kind"` and `"role"`.
- Publish `docs/spec/x-ui-calculation-memory.schema.json` formally documenting `x-ui.calculationMemory` (including `kind` enum `["additive_waterfall", "distribution_quantiles", "ratio_comparison"]` and all `StepKind` wire values), preventing undocumented contract drift.

#### C. Static Validation Rules (`PraxisExpressionStaticValidator`)

1. If `kind == "additive_waterfall"` (or omitted): preserve existing checks, including duplicate `baseExpr` vs `additionExpr`/`deductionExpr` detection.
2. If `kind == "distribution_quantiles"` or `"ratio_comparison"`:
   - Validate all header/result expressions (`visibleWhen`, `titleExpr`, `subtitleExpr`, `ruleCodeExpr`, `formulaExpr`, `capExpr`, `targetExpr`, `resultExpr`, `*HintExpr`, `legalBasisExpr`, `legalPurposeExpr`) and every `steps[s].{expr, hintExpr}` against DTO properties.
   - Require `steps` to be **non-empty** (non-additive trails cannot be defined with only additive fixed parcels).
   - **Forbid** additive-only fixed parcel attributes (`baseExpr`, `additionExpr`, `deductionExpr`, `factorExpr`) on `DISTRIBUTION_QUANTILES` / `RATIO_COMPARISON` trails so authors do not mix incompatible paradigms (reference bounds use `capExpr`/`targetExpr` or steps with `StepKind.BENCHMARK`/`CAP`).
   - Do **not** apply waterfall arithmetic duplication checks to `steps`.

#### D. Coordinated Angular Materialization (`@praxisui/core`, `@praxisui/table`, `@praxisui/charts`, `@praxisui/ai`)

1. **`@praxisui/core` (`projects/praxis-core/src/lib/models/table-config-v2.model.ts`):**
   - Update `PraxisAnalyticalDrawerCalculationStepRole` to include `'quantile' | 'tail_risk' | 'probability' | 'benchmark' | 'delta' | 'metric'`.
   - Add `readonly kind?: 'additive_waterfall' | 'distribution_quantiles' | 'ratio_comparison';` to `PraxisAnalyticalDrawerCalculationTrail`.
2. **`@praxisui/table` (`PraxisAnalyticalDrawerComponent`, lines 4789-4834 & 4936-5416):**
   - Default omitted `trail.kind` to `'additive_waterfall'`.
   - When `trail.kind === 'distribution_quantiles'` or `'ratio_comparison'`:
     - In `resolveCalculationTrail` / `resolveTrailBridgeSteps` / `resolveTrailWaterfallSegments`: **skip cumulative waterfall/bridge bar calculation** (return empty `waterfallSegments` and `bridgeSteps` so misleading stacked addition bars are never rendered!).
     - Render an ordered **Quantile Ladder & Percentile Band** (for `DISTRIBUTION_QUANTILES`) or **Comparative Ratio Strip** (for `RATIO_COMPARISON`), plotting markers against declared `CAP` / `TARGET` benchmarks and highlighting the primary `resultExpr` headline callout **without duplicating an identical step card when `resultExpr` points to one of the declared quantiles** (e.g., highlight the matching quantile anchor in the ladder).
3. **`@praxisui/charts` (`PraxisCalculationWaterfallComponent` & `normalizeCalculationWaterfallTrails`, `projects/praxis-charts/src/lib/components/praxis-calculation-waterfall/`):**
   - Preserve `kind?: 'additive_waterfall' | 'distribution_quantiles' | 'ratio_comparison'` on `PraxisCalculationWaterfallTrail`.
   - Update `normalizeCalculationWaterfallTrails(...)` (`praxis-calculation-waterfall.model.ts` lines 55-150): when `trail.kind === 'distribution_quantiles'` or `'ratio_comparison'`, **do NOT accumulate `runningStart`/`runningEnd` across steps**; emit a non-cumulative marker layout (point/band markers) or explicitly defer cumulative waterfall bars to `ADDITIVE_WATERFALL` trails.
4. **`@praxisui/ai` (`assistant-operational-block-list.component.ts` `calculationMemoryBlock`):**
   - Pass through `kind` and support `DISTRIBUTION_QUANTILES` / `RATIO_COMPARISON` trails seamlessly without rendering synthetic addition chains in assistant chat cards.

#### E. Neutral Example (`budget.stochastic-projections`)

```java
@CalculationMemory(
    title = "Stochastic budget exposure envelope",
    trails = {
        @CalculationTrail(
            id = "spend-quantile-envelope",
            kind = TrailKind.DISTRIBUTION_QUANTILES,
            title = "Projected personnel ratio distribution",
            subtitle = "Monte Carlo terminal horizon percentiles vs statutory ceiling",
            ruleCode = "FIN-TETO-STOCHASTIC-01",
            capLabel = "Statutory ceiling",
            capOperator = "≤",
            capExpr = "row.statutoryCeilingPct",
            capFormat = "percent",
            resultLabel = "Central projection (Median P50)",
            resultExpr = "row.p50SpendRatioPct",
            resultFormat = "percent",
            steps = {
                @CalculationStep(label = "P05 (Lower bound)", expr = "row.p05SpendRatioPct", kind = StepKind.QUANTILE, format = "percent"),
                @CalculationStep(label = "P25 (Lower quartile)", expr = "row.p25SpendRatioPct", kind = StepKind.QUANTILE, format = "percent"),
                @CalculationStep(label = "P50 (Median)", expr = "row.p50SpendRatioPct", kind = StepKind.QUANTILE, format = "percent"),
                @CalculationStep(label = "P75 (Upper quartile)", expr = "row.p75SpendRatioPct", kind = StepKind.QUANTILE, format = "percent"),
                @CalculationStep(label = "P95 (Stress bound)", expr = "row.p95SpendRatioPct", kind = StepKind.QUANTILE, format = "percent"),
                @CalculationStep(label = "Tail Risk (CVaR95)", expr = "row.cvar95SpendRatioPct", kind = StepKind.TAIL_RISK, format = "percent"),
                @CalculationStep(label = "Ceiling breach probability", expr = "row.breachProbability", kind = StepKind.PROBABILITY, format = "percent")
            }
        )
    }
)
```
Here `resultExpr` (`row.p50SpendRatioPct`) drives the trail's top summary callout header, while `steps` declare the full ordered `P05 -> P25 -> P50 -> P75 -> P95` quantile ladder plus `TAIL_RISK` and `PROBABILITY` rows; `PraxisAnalyticalDrawerComponent` highlights the `P50` quantile anchor in the ladder rather than emitting a duplicate second `P50` card.

---

## 6. Public Contract Impact & Backward Compatibility Checklist

| Surface | Impact | Compatibility Strategy |
|---|---|---|
| `@Threshold` & `@MicroVisualization` | Additive optional attributes (`*Expr`, `minExclusive`, `maxExclusive`, `ratioToTarget`). | 100% source & binary compatible (`*Exclusive` and `ratioToTarget` default to `false`). |
| `@CalculationTrail` & `StepKind` | Additive `kind()` (`ADDITIVE_WATERFALL`, `DISTRIBUTION_QUANTILES`, `RATIO_COMPARISON`) defaulting to `ADDITIVE_WATERFALL`; additive `StepKind` enum constants (`QUANTILE`, `TAIL_RISK`, `PROBABILITY`, `BENCHMARK`, `DELTA`, `METRIC`). | Backward compatible; omitted `"kind"` in JSON defaults to `'additive_waterfall'`. |
| `docs/spec/x-ui-field.schema.json` | Add `*Expr` (`oneOf` string/object), `minExclusive`, `maxExclusive`, and `ratioToTarget` inside `thresholds.items.properties`. | Strict schema (`additionalProperties: false`) preserved. |
| `docs/spec/x-ui-calculation-memory.schema.json` | New formal JSON schema for `x-ui.calculationMemory`. | Codifies runtime shape + `TrailKind` + new `StepKind` values. |
| `@praxisui/core`, `@praxisui/table`, `@praxisui/charts`, `@praxisui/crud`, `@praxisui/rich-content`, `@praxisui/ai` | Dynamic threshold `*Expr` + exclusivity + tone normalization + signature cache scan; `DISTRIBUTION_QUANTILES` / `RATIO_COMPARISON` rendering in drawer, waterfall model, AI block list, plus updates to `columns-config-editor` and authoring manifests (`praxis-table-authoring-manifest.ts`, `praxis-crud-authoring-manifest.ts`). | Non-breaking TS contract extensions; requires coordinated starter + Angular RC release. Sync docs/examples/AI corpus manifests (`npm run docs:sync` / registry checks). |

---

## 7. Phased Adoption, Migration & Workaround Removal Plan

1. **Phase 1 — Backend Metadata & Validation (`praxis-metadata-starter`):**
   - Implement `@Threshold` extensions (`*Expr`, `minExclusive`, `maxExclusive`, `ratioToTarget`), `TrailKind`, expanded `StepKind`, `CustomOpenApiResolver`, `CalculationMemoryMetadataResolver`, `PraxisExpressionStaticValidator`, and JSON schema updates (`x-ui-field.schema.json` + `x-ui-calculation-memory.schema.json`).
2. **Phase 2 — Frontend Materialization, Editors, Docs & AI Registry (`praxis-ui-angular`):**
   - Implement dynamic threshold evaluation + half-open exclusivity + alias tone normalization + `ratioToTarget` in `@praxisui/core`;
   - Update row signature invalidation + `PraxisAnalyticalDrawerComponent` quantile/ratio layout in `@praxisui/table`, `normalizeCalculationWaterfallTrails` in `@praxisui/charts`, sibling consumers in `@praxisui/crud` / `@praxisui/rich-content` / `@praxisui/ai`, and `columns-config-editor` / authoring manifests / docs & AI registry corpus.
3. **Phase 3 — Consumer Proofs (`praxis-api-quickstart` & `praxis-workforce-showcase`):**
   - Migrate tiered-ceiling DTOs from pre-normalized percentage columns / static thresholds to `ratioToTarget = true` + `maxExclusive = true` + `targetExpr`.
   - Replace tautological `P50 + (P90 - P50)` calculation trails with `TrailKind.DISTRIBUTION_QUANTILES`.

---

## 8. Neutral Acceptance Criteria & Focused Verification

1. **OpenAPI & Schema Conformance (`praxis-metadata-starter`):**
   - `CustomOpenApiResolver` emits `minExpr`, `maxExpr`, `valueExpr`, `equalsExpr`, `labelExpr`, `minExclusive`, `maxExclusive`, `ratioToTarget`, and `calculationMemory.trails[*].kind` cleanly; emitted payloads validate against `x-ui-field.schema.json` and `x-ui-calculation-memory.schema.json`.
2. **Static Expression Validation (`PraxisExpressionStaticValidatorTest`):**
   - Invalid property inside `thresholds[0].maxExpr` throws `InvalidDomainExpressionException` in strict mode.
   - `ratioToTarget = true` without `target` or `targetExpr` fails validation; static + dynamic conflict (`min` + `minExpr`) fails validation.
   - `TrailKind.DISTRIBUTION_QUANTILES` / `RATIO_COMPARISON` reject additive `additionExpr`/`deductionExpr` and empty `steps`, while accepting `QUANTILE`/`TAIL_RISK`/`PROBABILITY`/`BENCHMARK`/`DELTA`/`METRIC` steps referencing real DTO properties.
3. **Angular Runtime Unit, Cache & Accessibility Specs (`@praxisui/core`, `@praxisui/table`, `@praxisui/charts`):**
   - Half-open ratio thresholds classify `48%` (`ratio = 0.9796`) as `danger`, exact `49%` (`ratio = 1.0000`) as `critical` (never trapped in `[0.95, 1.00)`), `target <= 0`/`NaN` falls back cleanly, and updating a limit column referenced only in `thresholds[0].maxExpr` invalidates cell memoization in `PraxisTable`.
   - `PraxisAnalyticalDrawerComponent` and `normalizeCalculationWaterfallTrails` render `DISTRIBUTION_QUANTILES` without cumulative waterfall sums or duplicate `P50` cards, passing keyboard and forced-colors checks.
4. **Success Metric:** `0` synthetic normalized DTO ratio columns or fake additive quantile identities across `praxis-api-quickstart` and enterprise showcases.
