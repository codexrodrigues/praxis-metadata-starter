# RFC (`PLAT-EVO-H`) — Typed Conditional UI Annotations (`@UiWhen`, `@UiWhens` & `@UiCondition`)

- **ID:** `PLAT-EVO-H`
- **Status:** `implemented (Waves 1–3 in praxis-metadata-starter + conditionalRequired runtime/reconciler parity in praxis-ui-angular)`
- **Date:** `2026-12-16`
- **Canonical Owner:** `praxis-metadata-starter` (`org.praxisplatform.uischema.annotation`, `ResolverUtils`, `CustomOpenApiResolver`, `SemanticMetadataReviewer`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `docs/spec/x-ui-field.schema.json`) with zero-breaking wire parity in `praxis-ui-angular` (`@praxisui/core`, `@praxisui/dynamic-form`, `@praxisui/metadata-editor`)
- **Affected Consumers:** `praxis-api-quickstart`, `praxis-workforce-showcase`, `@praxisui/core`, `@praxisui/dynamic-form`, `@praxisui/metadata-editor`, `@praxisui/visual-builder`, `@praxisui/ai`
- **Outcome Class:** `platform-gap`
- **Change Classification:** `arquitetural` + `transversal` + `contrato-publico` (`@UiWhen`, `@UiWhens`, `@UiCondition`, `UiConditionEffect`, `ConditionMatch`, `ConditionOperator`, `ResolverUtils` repeatable BFS unwrapping, `CustomOpenApiResolver` precedence & fail-closed conflict checks, `SemanticMetadataReviewer` `uiwhen-*` / `uischema-conditional-*` diagnostics, `PraxisExpressionStaticValidator` top-level `conditional*` DTO reference checks)

---

## 1. Objective

Encapsulate and replace raw JSON Logic strings inside `@UISchema(conditionalDisplay = "...", conditionalRequired = "...", conditionalReadOnly = "...")` with compile-time typed, repeatable, meta-annotation-composable conditional annotations (**`@UiWhen`** / **`@UiWhens`** + **`@UiCondition`**), allowing a single condition declaration to govern multiple UI effects simultaneously (e.g., `DISPLAY` + `REQUIRED`) while compiling deterministically in `CustomOpenApiResolver` into the exact canonical JSON Logic wire contract (`x-ui.conditionalDisplay`, `x-ui.conditionalRequired`, `x-ui.conditionalReadOnly`) with **zero breaking change** to `docs/spec/x-ui-field.schema.json`, `XUiFieldSchemaRegistry`, or `@praxisui/*`.

Related schema specification: [x-ui-field.schema.json](../spec/x-ui-field.schema.json).  
Predecessor typed-annotation RFC: [TYPED-XUI-FIELD-METADATA-ANNOTATIONS-RFC.md](TYPED-XUI-FIELD-METADATA-ANNOTATIONS-RFC.md) (`PLAT-EVO-G`).

---

## 2. Observed Evidence, Current Gaps & Workaround Cost

Inspection of `praxis-metadata-starter` and `praxis-ui-angular` identifies four structural limitations in the current conditional authoring model:

### 2.1 Raw JSON Strings and Forced Duplication in `@UISchema`

- In `src/main/java/org/praxisplatform/uischema/extension/annotation/UISchema.java` (lines 180, 222, 224), `conditionalRequired()`, `conditionalDisplay()`, and `conditionalReadOnly()` remain raw `String` attributes.
- Developers must hand-craft JSON strings (either escaped or via multi-line Java text blocks) and repeat the **exact same condition** across both `conditionalDisplay` and `conditionalRequired` whenever a conditionally shown field is also required when visible.
- Neither the Java compiler nor IDE autocomplete checks referenced field names, operator semantics, or literal value types / `Enum` constants.

### 2.2 Broken `@UISchema` Meta-Annotation Composition

- `CustomOpenApiResolver#resolveSchemaWithPrecedence` (line 410) resolves a single `@UISchema` instance via `ResolverUtils.getAnnotation(UISchema.class, annotations)`.
- Unlike `PLAT-EVO-G` orthogonal annotations (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`), `@UISchema` cannot be merged across a host stereotype and a field-level `@UISchema`.
- Consequently, the stereotype pattern currently illustrated in `docs/concepts/ui-schema.md` (`@OnlyForLegalEntity` meta-annotated with `@UISchema(conditionalDisplay = ..., conditionalRequired = ...)` stacked with a field-level `@UISchema(label = ..., controlType = ...)`) **silently shadows** `@OnlyForLegalEntity` at runtime because the direct `@UISchema` replaces the meta-annotated `@UISchema` completely.
- Separating conditional semantics into `@UiWhen` (`@Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})`) restores true stereotype composition alongside field-level `@UISchema(...)`.

### 2.3 Verified Static Validation Blind Spots

1. **Asymmetric validation in `SemanticMetadataReviewer`:** `reviewUiSchemaStructuralContracts` (lines 5650–5664) parses and validates `uiSchema.conditionalReadOnly()` (`uischema-conditional-readonly-invalid`), but **does not** validate `uiSchema.conditionalDisplay()` or `uiSchema.conditionalRequired()`.
2. **No DTO field-existence or type/enum validation:** Neither `SemanticMetadataReviewer` nor `PraxisExpressionStaticValidator#validateSchemaExpressions` (lines 264–322) inspects top-level `x-ui.conditionalDisplay`, `x-ui.conditionalRequired`, `x-ui.conditionalReadOnly`, or `x-ui.validation.conditionalRequired` against the DTO's actual properties (`validPropNames`) or property types/enums. A typo such as `{"var": "contratType"}` passes both `SemanticMetadataReviewer` and `PraxisExpressionStaticValidator` silently.
3. **Missing `conditionalReadOnly` in `CustomOpenApiResolver#isJsonLogicConditionProperty`:** `CustomOpenApiResolver#isJsonLogicConditionProperty` (lines 3668–3673) checks `conditionalDisplay`, `conditionalRequired`, and `validation.conditionalRequired`, omitting `conditionalReadOnly`. As a result, `@ExtensionProperty(name = "conditionalReadOnly", ...)` bypasses `parseStrictStructuredValue` / `validateJsonLogicCondition` when supplied via `extraProperties`.
4. **No `@Repeatable` unwrapping in `ResolverUtils`:** `ResolverUtils#getAnnotationsInPrecedenceOrder` (lines 45–93) performs BFS over meta-annotations, but does not unwrap Java `@Repeatable` container annotations (e.g., `@UiWhens`), which is required when multiple `@UiWhen` declarations appear on the same field or inside the same stereotype annotation.

### 2.4 Verified Angular Runtime Context & Consumer Parity (`@praxisui/core`, `@praxisui/dynamic-form`)

- **Variable root path (`{"var": "<field>"}` vs. `"form.<field>"`):**
  - Inspection of `PraxisDynamicForm#evaluateAndApplyRules` and `evaluateFieldConditionExpression` (`projects/praxis-dynamic-form/src/lib/praxis-dynamic-form.ts`, lines 6552–6786) confirms that `conditionalDisplay` and `conditionalReadOnly` are evaluated via `PraxisJsonLogicService.matches` against flat form data:
    `evaluationData = { ...this.form.getRawValue(), ...(evaluated.fieldValues || {}) }`.
  - In `PraxisJsonLogicService#resolveVarPath` (lines 710–729), `readPath(context.data, path)` splits `"form.personType"` into `["form", "personType"]`, which resolves to `undefined` unless the form actually has a nested `"form"` sub-group.
  - Therefore, compiled `@UiWhen` expressions **must emit bare DTO property paths** (e.g., `{"var": "personType"}`, or `{"var": "address.countryCode"}` for nested DTO objects), matching the canonical tests in `praxis-dynamic-form.wave1-contracts.spec.ts` (`{ '===': [{ var: 'status' }, 'LOCKED'] }`) and `schema-normalizer.service.spec.ts`.
  - Note that `PraxisExpressionStaticValidator#normalizeVarName` (lines 1236–1251) continues to accept legacy `"form."` prefixes when validating raw JSON Logic in `extraProperties` or `@UISchema`.
- **Equality & nullability semantics in `PraxisJsonLogicService`:**
  - `canonicalStrictEquals` (`===` / `!==`, lines 1690–1698) enforces strict equality (`undefined !== null`, `0 !== false`, `"1" !== 1`) and is also used by `in` (`evaluateIn`, line 450).
  - `canonicalLooseEquals` (`==` / `!=`, lines 1700–1707) treats `null == undefined` as `true` (`left == null && right == null`).
  - `isBlank` (lines 1112–1131) returns `true` for `undefined`, `null`, blank strings, and empty arrays.
  - Ordered comparisons (`>`, `>=`, `<`, `<=`) throw `RULE_ARGUMENT_TYPE_INVALID` when either operand is `null`/`undefined` (`assertComparable`, lines 731–745), which `evaluateFieldConditionExpression` catches fail-closed and returns `false`.
- **Angular `conditionalRequired` runtime & reconciler gap (tracked outside starter wire contract):**
  - `@praxisui/core` (`schema-normalization-kernel.ts` lines 2395–2402, `field-definition-mapper.ts` lines 1436–1438) already normalizes and maps `x-ui.conditionalRequired` onto `FieldMetadata.conditionalRequired`.
  - However, three Angular runtime/reconciliation touchpoints currently handle `conditionalDisplay` and `conditionalReadOnly` without `conditionalRequired`:
    1. `SERVER_OWNED_FIELD_SEMANTIC_KEYS` (`projects/praxis-core/src/lib/models/form/server-owned-field-semantics.ts`, L14–15) lists `conditionalReadOnly` and `conditionalDisplay` only;
    2. `applyLocalCustomizations` (`projects/praxis-core/src/lib/reconcilers/form-config-reconciler.ts`, L48–49) propagates `conditionalReadOnly` and `conditionalDisplay` from server `base` only;
    3. `PraxisDynamicForm#evaluateAndApplyRules` (`praxis-dynamic-form.ts`) executes reactive loops for `conditionalReadOnly` and `conditionalDisplay` only.
  - Tracking reactive `conditionalRequired` propagation and enforcement across `@praxisui/core` and `@praxisui/dynamic-form` is a companion Angular follow-up with zero impact on the `x-ui` wire contract.

---

## 3. Native Platform Inventory & Adherence Matrix

| Capability | Current Source | Adherence |
|---|---|---|
| Canonical `x-ui` JSON Logic wire contract (`conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly`) | `docs/spec/x-ui-field.schema.json`, `FieldConfigProperties`, `ValidationProperties`, `@praxisui/core` | `already-supported` |
| Backend JSON Logic operator/arity validation | `JsonLogicExpressionValidator` | `already-supported` |
| Typed multi-slot literal pattern (`values`, `bool`, `number`, `decimal`) | `@FilterCriterion` (`org.praxisplatform.uischema.annotation`) | `already-supported` (design precedent) |
| Meta-annotation BFS traversal for orthogonal `PLAT-EVO-G` annotations | `ResolverUtils#getAnnotationsInPrecedenceOrder`, `SemanticMetadataReviewer#findMemberAnnotationsInPrecedenceOrder` | `already-supported` (needs `@Repeatable` container unwrapping) |
| Compile-time typed conditional annotations with multi-effect reuse & composition | No typed annotation exists; `@UISchema` strings only | `platform-gap` |
| Static DTO field/type/enum validation & fail-closed `conditionalReadOnly` `extraProperties` parsing | Only `conditionalReadOnly` syntax checked in reviewer; no variable existence or type/enum checks | `supported-partially` |

---

## 4. Evaluated Alternatives & Rejected Options

| Option | Description | Decision & Rationale |
|---|---|---|
| **Option 1 (Rejected)** | Add typed condition attributes directly onto `@UISchema`. | **Rejected.** `@UISchema` already has ~90 attributes, cannot be `@Repeatable`, and cannot compose stereotype conditions when a field also declares its own `@UISchema(label = ...)`. |
| **Option 2 (Rejected)** | Standardize Java Text Blocks inside `@UISchema` stereotype meta-annotations as the permanent pattern. | **Rejected.** Fails whenever the target field declares `@UISchema(label = ...)` due to single-`@UISchema` shadowing, forces condition duplication for `DISPLAY` + `REQUIRED`, and provides zero compile-time safety on field names, operators, or enum values. |
| **Option 3 (Rejected)** | Introduce a custom textual expression DSL (e.g., `"personType == 'LEGAL_ENTITY'"`). | **Rejected.** Directly contradicts Praxis's JSON Logic convergence policy enforced in `docs/spec/x-ui-field.schema.json`, `CustomOpenApiResolver`, and `ExplicitAdvancedPropsTest`. |
| **Option 4 (Rejected)** | Introduce three separate annotations (`@UiDisplayWhen`, `@UiRequiredWhen`, `@UiReadOnlyWhen`). | **Rejected.** Forces duplicating identical predicates twice for the most common corporate pattern (`DISPLAY` + `REQUIRED`) and triples repeatable/reviewer surface area. |
| **Option 5 (Accepted)** | Introduce repeatable sibling annotation **`@UiWhen`** (`@Repeatable(UiWhens.class)`, `@Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})`) with nested **`@UiCondition`**, **`UiConditionEffect`**, **`ConditionMatch`**, and **`ConditionOperator`**, compiling deterministically to canonical JSON Logic in `CustomOpenApiResolver` while preserving raw `@UISchema` JSON Logic as an explicit escape hatch for complex trees. | **Accepted.** Eliminates condition duplication across `DISPLAY`/`REQUIRED`/`READ_ONLY`, unlocks true stereotype meta-annotation composition, enables full static DTO field/type/enum auditing in `SemanticMetadataReviewer` and `PraxisExpressionStaticValidator`, and preserves 100% wire parity with `x-ui-field.schema.json` and `@praxisui/*`. |

---

## 5. Proposed Canonical Architecture & Contracts

### 5.1 Package & Public Java API (`org.praxisplatform.uischema.annotation`)

All new types live in `org.praxisplatform.uischema.annotation`, alongside `@FilterCriterion`, `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, and `@UiInlineOverlay`.

```java
package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Target UI behavior governed by a {@link UiWhen} conditional rule.
 */
public enum UiConditionEffect {
    /** Emits {@code x-ui.conditionalDisplay}. */
    DISPLAY("conditionalDisplay"),
    /** Emits {@code x-ui.conditionalRequired} (matching {@code @UISchema(conditionalRequired)} root emission). */
    REQUIRED("conditionalRequired"),
    /** Emits {@code x-ui.conditionalReadOnly}. */
    READ_ONLY("conditionalReadOnly");

    private final String wireKey;

    UiConditionEffect(String wireKey) {
        this.wireKey = wireKey;
    }

    public String wireKey() {
        return wireKey;
    }
}

/**
 * Boolean combination strategy across multiple clauses inside a single {@link UiWhen}.
 */
public enum ConditionMatch {
    /** Logical conjunction ({@code and}). */
    ALL("and"),
    /** Logical disjunction ({@code or}). */
    ANY("or");

    private final String jsonLogicOperator;

    ConditionMatch(String jsonLogicOperator) {
        this.jsonLogicOperator = jsonLogicOperator;
    }

    public String jsonLogicOperator() {
        return jsonLogicOperator;
    }
}

/**
 * Compile-time typed predicate operators compiled to canonical Praxis JSON Logic.
 */
public enum ConditionOperator {
    /**
     * Infers {@link #EQUALS} when 1 literal or {@code valueField} is present,
     * or {@link #IN} when 2+ literals are present.
     */
    AUTO,
    EQUALS,
    NOT_EQUALS,
    IN,
    NOT_IN,
    TRUTHY,
    FALSY,
    IS_NULL,
    IS_NOT_NULL,
    IS_BLANK,
    IS_NOT_BLANK,
    GREATER_THAN,
    GREATER_THAN_OR_EQUALS,
    LESS_THAN,
    LESS_THAN_OR_EQUALS,
    CONTAINS,
    NOT_CONTAINS,
    STARTS_WITH,
    ENDS_WITH
}
```

#### Nested Clause Annotation: `@UiCondition`

```java
/**
 * Individual typed predicate clause used inside {@link UiWhen#conditions()}.
 * Follows {@link FilterCriterion} single-element array ergonomics (JLS §9.7.1)
 * for concise literal declarations without ambiguity between omitted values and {@code false}/{@code 0}.
 */
@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiCondition {

    /**
     * Referenced property name (or dotted nested path) in the same DTO.
     * Emits {@code {"var": "<field>"}} without synthetic root prefixes.
     */
    String field();

    /** Comparison or unary predicate operator. Defaults to {@link ConditionOperator#AUTO}. */
    ConditionOperator operator() default ConditionOperator.AUTO;

    /** String, Enum wire value, or ISO-8601 temporal literal(s). */
    String[] values() default {};

    /** Explicit boolean literal(s) (e.g., {@code bool = true} or {@code bool = false}). */
    boolean[] bool() default {};

    /** Explicit integer literal(s) (e.g., {@code number = 10}). */
    long[] number() default {};

    /** Explicit finite decimal literal(s) (e.g., {@code decimal = 12.5}). */
    double[] decimal() default {};

    /**
     * Optional peer DTO property path used as the right-hand operand ({@code {"var": "<valueField>"}})
     * for field-to-field comparisons (e.g., {@code discountAmount > maxDiscountAmount}).
     */
    String valueField() default "";
}
```

#### Repeatable & Composable Rule Annotation: `@UiWhen` and Container `@UiWhens`

```java
/**
 * Declares a typed, compile-time checked conditional UI rule governing one or more
 * {@link UiConditionEffect}s on the annotated DTO field/accessor/record component or
 * host stereotype annotation ({@link ElementType#ANNOTATION_TYPE}).
 *
 * <p>Supports two mutually exclusive authoring forms:</p>
 * <ol>
 *   <li><strong>Inline single-clause shorthand:</strong> populate {@link #field()} + operator/value slots.</li>
 *   <li><strong>Multi-clause compound rule:</strong> leave {@link #field()} blank and populate
 *       {@link #conditions()} combined by {@link #match()}.</li>
 * </ol>
 */
@Documented
@Repeatable(UiWhens.class)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiWhen {

    /** One or more target effects governed by this condition (must be non-empty, no duplicates). */
    UiConditionEffect[] effects();

    // --- Inline single-clause shorthand ---
    String field() default "";
    ConditionOperator operator() default ConditionOperator.AUTO;
    String[] values() default {};
    boolean[] bool() default {};
    long[] number() default {};
    double[] decimal() default {};
    String valueField() default "";

    // --- Multi-clause form ---
    UiCondition[] conditions() default {};
    ConditionMatch match() default ConditionMatch.ALL;

    /** Negates the compiled clause or combined group using {@code {"!": [<expr>]}}. */
    boolean negate() default false;
}

/**
 * Repeatable container for {@link UiWhen}.
 */
@Documented
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiWhens {
    UiWhen[] value();
}
```

> **Authoring ergonomics:** Because Java JLS §9.7.1 allows omitting `{}` on single-element arrays, common single-effect and multi-effect rules remain compact:
> ```java
> @UiWhen(
>     effects = {UiConditionEffect.DISPLAY, UiConditionEffect.REQUIRED},
>     field = "personType",
>     values = "LEGAL_ENTITY"
> )
> ```

---

### 5.2 Canonical Compilation Matrix (`@UiWhen` → JSON Logic)

`CustomOpenApiResolver` compiles every `@UiWhen` into a canonical `Map<String, Object>` AST validated through `JsonLogicExpressionValidator#validateCondition(..., propertyPath, false)` before insertion into `x-ui`.

#### A. Literal Slot Resolution & Exclusivity

1. At most **one** literal slot (`values`, `bool`, `number`, `decimal`) or `valueField` may be populated on a single clause (`UiCondition` or inline `@UiWhen`). Populating more than one throws `IllegalArgumentException` (`uiwhen-predicate-ambiguous`).
2. For inline vs. compound exclusivity on `@UiWhen`:
   - Inline form requires non-blank `field()` and empty `conditions()`.
   - Compound form requires non-empty `conditions()` and blank `field()`, blank `valueField()`, `operator() == AUTO`, and empty literal arrays on `@UiWhen`.
   - Mixing both or omitting both throws `IllegalArgumentException` (`uiwhen-predicate-missing` / `uiwhen-predicate-ambiguous`).
3. **Numeric normalization:**
   - `long[] number()` compiles directly to `Long` (or `Integer` if within `Integer` range, consistent with Jackson JSON number serialization).
   - `double[] decimal()` rejects `NaN` and `Infinity` (`IllegalArgumentException`), then computes `BigDecimal normalized = BigDecimal.valueOf(d).stripTrailingZeros()`. When `normalized.scale() <= 0`, emit an integral `Long` (`normalized.longValueExact()` when in `long` range, else `normalized.toBigIntegerExact()`) instead of `BigDecimal` so values like `15.0` or `1000.0` serialize as plain JSON integers (`15`, `1000`) and never scientific notation (`1E+3`).
4. **RHS operand resolution:**
   - If `valueField` is non-blank, RHS is `Map.of("var", valueField.trim())`.
   - Otherwise, RHS comes from the single populated literal array (`List<Object>`).

#### B. `ConditionOperator.AUTO` Inference

When `operator == ConditionOperator.AUTO`:
- If `valueField` is non-blank **or** the populated literal array has `length == 1` → resolves to **`EQUALS`**.
- If the populated literal array has `length >= 2` → resolves to **`IN`**.
- If `valueField` is blank and all literal arrays are empty → throws `IllegalArgumentException` (unary operators `TRUTHY`, `FALSY`, `IS_NULL`, `IS_NOT_NULL`, `IS_BLANK`, `IS_NOT_BLANK` must always be declared explicitly).

#### C. Operator Compilation Table

Let `V = {"var": "<field>"}` and `R = {"var": "<valueField>"}` or scalar literal `L`, and `A = [L1, L2, ...]`.

| `ConditionOperator` | Allowed RHS | Canonical JSON Logic Output | Runtime Semantics (`PraxisJsonLogicService`) |
|---|---|---|---|
| `EQUALS` | 1 literal or `valueField` | `{"===": [V, R]}` | Strict equality (`canonicalStrictEquals`); `null` / `undefined` do not match non-null literals. |
| `NOT_EQUALS` | 1 literal or `valueField` | `{"!==": [V, R]}` | Strict inequality (`!canonicalStrictEquals`). |
| `IN` | 1+ literals (`values`/`number`/`decimal`/`bool`) | `{"in": [V, A]}` | Array membership via `canonicalStrictEquals`; 1-element array also allowed when explicit `IN` is desired. |
| `NOT_IN` | 1+ literals | `{"!": [{"in": [V, A]}]}` | Negated membership. |
| `TRUTHY` | None (0 literals, blank `valueField`) | `{"!!": [V]}` | Truthy check (`true`, non-zero number, non-empty string/array, non-null object). |
| `FALSY` | None | `{"!": [V]}` | Negated truthy (`false`, `0`, `""`, `[]`, `null`, `undefined`). |
| `IS_NULL` | None | `{"==": [V, null]}` | Uses loose `==` intentionally so both `null` and `undefined` evaluate `true` (`canonicalLooseEquals(undefined, null) === true`). |
| `IS_NOT_NULL` | None | `{"!=": [V, null]}` | Uses loose `!=` intentionally so both `null` and `undefined` evaluate `false`. |
| `IS_BLANK` | None | `{"isBlank": [V]}` | Native Praxis operator: `true` for `null`, `undefined`, whitespace-only `String`, or empty `List`. |
| `IS_NOT_BLANK` | None | `{"!": [{"isBlank": [V]}]}` | Negated `isBlank`. |
| `GREATER_THAN` | 1 numeric/string literal or `valueField` | `{">": [V, R]}` | Ordered `>` (fails closed to `false` in `praxis-dynamic-form` when `V` is `null`/`undefined`). |
| `GREATER_THAN_OR_EQUALS` | 1 numeric/string literal or `valueField` | `{">=": [V, R]}` | Ordered `>=`. |
| `LESS_THAN` | 1 numeric/string literal or `valueField` | `{"<": [V, R]}` | Ordered `<`. |
| `LESS_THAN_OR_EQUALS` | 1 numeric/string literal or `valueField` | `{"<=": [V, R]}` | Ordered `<=`. |
| `CONTAINS` | 1 scalar literal (`values`/`number`/`decimal`/`bool`) or `valueField` | `{"contains": [V, R]}` | Returns `false` when `V` is `null`/`undefined`; substring `.includes()` for strings, `canonicalStrictEquals` element match for arrays/collections. |
| `NOT_CONTAINS` | 1 scalar literal (`values`/`number`/`decimal`/`bool`) or `valueField` | `{"!": [{"contains": [V, R]}]}` | Negated `contains` (evaluates to `true` when `V` is `null`/`undefined`). |
| `STARTS_WITH` | 1 string literal or `valueField` | `{"startsWith": [V, R]}` | String prefix check (`false` when `V` is `null`/`undefined`). |
| `ENDS_WITH` | 1 string literal or `valueField` | `{"endsWith": [V, R]}` | String suffix check (`false` when `V` is `null`/`undefined`). |

> **Design note on ordered comparisons (`>`, `>=`, `<`, `<=`) with null/undefined:**  
> `PraxisJsonLogicService#assertComparable` throws `RULE_ARGUMENT_TYPE_INVALID` when either operand is `null`/`undefined`, and `PraxisDynamicForm#evaluateFieldConditionExpression` catches it and returns `false`. Emitting `{">": [{"var": "discountPercent"}, 15]}` directly (rather than wrapping every comparison in `{"and": [{"!=": [...]}, ...]}`) keeps the compiled JSON Logic clean, readable, and compatible with `@praxisui/visual-builder` round-tripping.

> **Design note on tri-state booleans (`bool = false` vs. `FALSY`) and temporal offset comparisons:**  
> - `bool = false` compiles to `{"===": [{"var": "active"}, false]}` (matches **only** explicit `false`, returning `false` when `null`/`undefined`), whereas `operator = FALSY` compiles to `{"!": [{"var": "active"}]}` (matches `false`, `null`, and `undefined`).  
> - Ordered comparisons (`>`, `>=`, `<`, `<=`) compare string values lexicographically: exact for ISO-8601 `LocalDate`, `YearMonth`, `LocalDateTime`, and UTC `Instant`, but unsafe across `OffsetDateTime` / `ZonedDateTime` values carrying mixed timezone offsets (use raw JSON Logic `{"date": ...}` when mixed offsets can occur).

> **Design note on null/undefined semantics for negated operators (`NOT_EQUALS`, `NOT_IN`, `NOT_CONTAINS`):**  
> In `PraxisJsonLogicService`, `contains`, `startsWith`, and `endsWith` return `false` (rather than throwing) when `V` is `null`/`undefined`, and `canonicalStrictEquals` returns `false` when comparing `null`/`undefined` against a non-null literal. Consequently, `NOT_CONTAINS`, `NOT_EQUALS`, and `NOT_IN` evaluate to `true` when the referenced field is unset (e.g., on empty create forms). When unset values must **not** trigger the effect, combine with `IS_NOT_NULL` or `IS_NOT_BLANK` using `ConditionMatch.ALL`.

> **Verified 3-way runtime & `@praxisui/visual-builder` parity:**  
> - Operator semantics match across `JsonLogicExpressionValidator` (`praxis-metadata-starter`), `PraxisJsonLogicService` (`@praxisui/core`), and `DefaultPraxisJsonLogicOperators` (`praxis-rules-engine`).  
> - In `@praxisui/visual-builder` (`rule-builder.service.ts` L1649–1900): `EQUALS`, `NOT_EQUALS`, `IN`, `NOT_IN`, `IS_NULL`, `IS_NOT_NULL` (preserving `rawOperator: "=="`/`"!="`), `GREATER_THAN*`, `LESS_THAN*`, `CONTAINS`, `NOT_CONTAINS`, `STARTS_WITH`, `ENDS_WITH`, `valueField`, `ALL`, `ANY`, and `negate` round-trip as first-class visual nodes (`FIELD_CONDITION`, `NOT_GROUP`, `AND_GROUP`, `OR_GROUP`), while `TRUTHY` (`!!`), `FALSY` (`!` over `var`), `IS_BLANK`, and `IS_NOT_BLANK` round-trip losslessly via `RuleNodeType.EXPRESSION` (`rawJsonLogic`).

#### D. Grouping, Negation & Multi-Rule Composition per `UiConditionEffect`

1. **Intra-`@UiWhen` clause combination:**
   - 1 clause → compiled clause map directly (no redundant `and`/`or` wrapper).
   - 2+ clauses → `Map.of(match.jsonLogicOperator(), List.of(clause1, clause2, ...))`.
2. **Negation (`negate = true`):**
   - Wraps the single clause or `and`/`or` group in `Map.of("!", List.of(expr))`.
3. **Cross-`@UiWhen` composition for the same `UiConditionEffect`:**
   - When multiple `@UiWhen` declarations (from stereotypes and/or repeated direct annotations) target the same `UiConditionEffect` (e.g., two separate rules both targeting `READ_ONLY` or `DISPLAY`):
     - Collect compiled expressions in deterministic precedence order (**deepest meta-annotation stereotype → closest stereotype → direct annotations in declaration order**).
     - Combine with **`and`**, flattening any top-level `{"and": [...]}` clauses and **deduplicating identical clause expressions** (preserving first-seen order) so `javac` propagation across Java `record` components/fields/accessors never yields `{"and": [expr, expr]}`.
     - Single expression remains unwrapped.
   - Disjunction (`OR`) across conditions is expressed explicitly inside a single `@UiWhen(..., match = ConditionMatch.ANY, conditions = {...})` so cross-rule stacking never becomes order-ambiguous.

---

### 5.3 Meta-Annotation Composition & `ResolverUtils` Repeatable Unwrapping

`ResolverUtils#getAnnotationsInPrecedenceOrder` currently walks meta-annotations via BFS, but `annotationType.getAnnotations()` returns `@UiWhens` (the container) instead of individual `@UiWhen` annotations when two or more `@UiWhen` appear on the same element or stereotype.

#### A. Required `ResolverUtils` Extension

Add a generic repeatable-aware BFS collector in `ResolverUtils`:

```java
public static <A extends Annotation, C extends Annotation> List<A> getRepeatableAnnotationsInPrecedenceOrder(
        Class<A> annotationType,
        Class<C> containerType,
        Function<C, A[]> containerExtractor,
        Annotation... annotations
)
```

Behavior:
1. Traverse levels using the same BFS + `visited` cycle guard as `getAnnotationsInPrecedenceOrder`.
2. At each level, for each annotation:
   - If `annotationType.isInstance(annotation)`, add it to `levelMatches`.
   - Else if `containerType.isInstance(annotation)`, unpack `containerExtractor.apply(container)` in declaration order into `levelMatches`.
   - Recurse into `annotation.annotationType().getAnnotations()` (unwrapping meta-annotations on stereotype interfaces, including `@Repeatable` containers declared on stereotypes).
3. **Preserve forward declaration order (critical difference from `getAnnotationsInPrecedenceOrder`):** whereas `getAnnotationsInPrecedenceOrder` reverses matches within each level for override-merge semantics, `getRepeatableAnnotationsInPrecedenceOrder` iterates `levels` from `size() - 1` down to `0` (deepest stereotype → direct annotations) and iterates `levelMatches` **forward (`0` to `size() - 1`)**, preserving exact author declaration order inside `{"and": [rule1, rule2, ...]}`.
4. **Java `record` & field/accessor deduplication invariant:** because `@UiWhen` declares `@Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})`, `javac` copies a single `@UiWhen` declared on a Java `record` component onto the `RecordComponent`, backing `Field`, and accessor `Method`. Both `ResolverUtils#getRepeatableAnnotationsInPrecedenceOrder` and `SemanticMetadataReviewer#findMemberRepeatableAnnotationsInPrecedenceOrder(...)` (spanning superclass hierarchy → field → record component → accessor method) **must deduplicate** identical annotation instances (via `LinkedHashSet` / `Annotation#equals` preserving first-seen forward order) so a single `@UiWhen(effects = READ_ONLY)` on a `record` never duplicates clauses or falsely fires `uiwhen-stacked-readonly-implicit-and`.

#### B. Neutral Domain Examples (`workforce.*`, `catalog.*`, `billing.*`)

**1. Reusable Host Stereotype (`workforce.*`):**
```java
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})
@UiWhen(
    effects = {UiConditionEffect.DISPLAY, UiConditionEffect.REQUIRED},
    field = "workerType",
    values = "CONTRACTOR"
)
public @interface OnlyForContractor {}
```

Usage on `WorkforceWorkerCreateDTO` alongside field-specific `@UISchema` (works cleanly without shadowing):
```java
@Schema(description = "Identificador fiscal da empresa contratada para prestacao de servicos.")
@OnlyForContractor
@UISchema(
    label = "CNPJ da contratada",
    controlType = FieldControlType.CPF_CNPJ_INPUT,
    icon = "business",
    group = "Contratacao",
    order = 40,
    colSpan = 6
)
private String vendorTaxId;
```

Published `x-ui` fragment (100% canonical JSON Logic):
```json
{
  "label": "CNPJ da contratada",
  "controlType": "cpfCnpjInput",
  "icon": "business",
  "group": "Contratacao",
  "order": "40",
  "colSpan": 6,
  "conditionalDisplay": { "===": [{ "var": "workerType" }, "CONTRACTOR"] },
  "conditionalRequired": { "===": [{ "var": "workerType" }, "CONTRACTOR"] }
}
```

**2. Multi-Clause Disjunction + Peer-Field Comparison (`catalog.*` & `billing.*`):**
```java
@Schema(description = "Justificativa obrigatoria para descontos acima do limite padrao ou promocoes manuais.")
@UiWhen(
    effects = {UiConditionEffect.DISPLAY, UiConditionEffect.REQUIRED},
    match = ConditionMatch.ANY,
    conditions = {
        @UiCondition(field = "discountPercent", operator = ConditionOperator.GREATER_THAN, decimal = 15.0),
        @UiCondition(field = "overrideReasonCode", operator = ConditionOperator.IN, values = {"PROMO", "MANAGER_OVERRIDE"})
    }
)
@UiWhen(
    effects = UiConditionEffect.READ_ONLY,
    field = "invoiceStatus",
    values = {"ISSUED", "CANCELLED"}
)
@UISchema(label = "Justificativa do desconto", controlType = FieldControlType.TEXTAREA, colSpan = 12)
private String discountJustification;
```

Published `x-ui` fragment:
```json
{
  "conditionalDisplay": {
    "or": [
      { ">": [{ "var": "discountPercent" }, 15] },
      { "in": [{ "var": "overrideReasonCode" }, ["PROMO", "MANAGER_OVERRIDE"]] }
    ]
  },
  "conditionalRequired": {
    "or": [
      { ">": [{ "var": "discountPercent" }, 15] },
      { "in": [{ "var": "overrideReasonCode" }, ["PROMO", "MANAGER_OVERRIDE"]] }
    ]
  },
  "conditionalReadOnly": {
    "in": [{ "var": "invoiceStatus" }, ["ISSUED", "CANCELLED"]]
  }
}
```

---

### 5.4 Exact Precedence & Fail-Closed Conflict Semantics in `CustomOpenApiResolver`

#### A. Deterministic Pipeline Placement

Inside `CustomOpenApiResolver#resolveSchemaWithPrecedence(Schema<?> property, Annotation[] annotations)` (lines 409–457):

1. Etapa 1: `applyUISchemaDefaults`
2. Etapa 2: `applySchemaBasedDetection`
3. Etapa 2.5: `applyUISchemaPreset` + `applyMicroVisualization`
4. Etapa 3: `applyUISchemaExplicitValues` (parses legacy `@UISchema.conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly` if non-blank) → `applyTextualPresentationOverrides`
5. Etapa 4: `processJakartaValidationAnnotations`
6. Etapa 4.2: `applyUiFormat` → `applyUiRange` → `applyUiPresentation` → `applyUiDateRange` → `applyUiInlineOverlay` → **`applyUiWhen(property, annotations)`**
7. Etapa 4.5: `applyValuePresentation`
8. Etapa 4.6: `applyResourceReference`
9. Etapa 5: **`applyExtraProperties`**

In `applyBeanValidatorAnnotations(...)` (lines 342–350, when `@UISchema` is absent), **`applyUiWhen(property, annotations)`** runs alongside `applyUiFormat`, `applyUiRange`, `applyUiPresentation`, `applyUiDateRange`, `applyUiInlineOverlay`, and `applyResourceReference`. Matching `applyUiFormat` (lines 2385–2389), it guards `if (property.getName() != null)` before calling `OpenApiUiUtils.populateUiName(...)` and `OpenApiUiUtils.populateUiLabel(...)` (using `"<unnamed>"` fallback in conflict/validation error messages) so DTOs without `@UISchema` still emit valid `x-ui.conditionalDisplay`, `x-ui.conditionalRequired`, and `x-ui.conditionalReadOnly`. `@UiWhen` is also fully orthogonal to `@UISchema(dependentField = ..., resetOnDependentChange = true)`.

#### B. Fail-Closed Conflict Rules (Per Effect)

Conflicts are evaluated **per effect** (`DISPLAY`, `REQUIRED`, `READ_ONLY`), never silently overwriting a typed `@UiWhen` declaration or a legacy string declaration:

1. **Legacy `@UISchema` attribute vs. `@UiWhen` (Etapa 3 vs. Etapa 4.2):**
   - If `@UISchema` already populated `conditionalDisplay` (non-empty `conditionalDisplay()`) AND `@UiWhen` targets `UiConditionEffect.DISPLAY` → **throw `IllegalArgumentException`** (`"Field '<name>' cannot declare both @UISchema(conditionalDisplay) and @UiWhen(effects = DISPLAY)."`).
   - Same fail-closed check for `conditionalRequired` vs. `REQUIRED` and `conditionalReadOnly` vs. `READ_ONLY`.
2. **`@UiWhen` vs. `@UISchema.extraProperties` (Etapa 4.2 vs. Etapa 5):**
   - Track the set of effects materialized by `@UiWhen` on `property` (e.g., via a local/context set passed into `applyExtraProperties` or checking prior population before `applyExtraProperties`).
   - Evaluate this conflict check against the raw trimmed `key` (`conditionalDisplay`, `conditionalRequired`, `validation.conditionalRequired`, `conditionalReadOnly`) **before** `applyExtraProperties` dispatches dotted keys (`key.contains(".")`) to `putNestedExtraProperty(...)` — throwing `IllegalArgumentException` whenever an owned `UiConditionEffect` collides.
3. **Orthogonal coexistence allowed:**
   - A field may use `@UiWhen(effects = READ_ONLY, ...)` for a simple status lock alongside `@UISchema(conditionalDisplay = "<complex-json-logic>")` for an expression outside `@UiWhen`'s grammar.
4. **Parser hardening (`isJsonLogicConditionProperty`):**
   - Update `CustomOpenApiResolver#isJsonLogicConditionProperty` (lines 3668–3673) to include `FieldConfigProperties.CONDITIONAL_READ_ONLY.getValue()` so `extraProperties` targeting `conditionalReadOnly` also fail closed on malformed JSON or unsupported JSON Logic operators.
5. **Root-key parity for `REQUIRED` & schema description note:**
   - Verified in `CustomOpenApiResolver.java` lines 1798–1806: both `FieldConfigProperties.CONDITIONAL_REQUIRED.getValue()` and `ValidationProperties.CONDITIONAL_REQUIRED.getValue()` evaluate to the root key `"conditionalRequired"`, so `@UISchema(conditionalRequired = ...)` emits **only** root `x-ui.conditionalRequired` (never a nested `x-ui.validation.conditionalRequired` object). `UiConditionEffect.REQUIRED` preserves exact byte-for-byte wire parity by emitting only root `x-ui.conditionalRequired` (which `@praxisui/core`'s `schema-normalization-kernel.ts` L2396 reads).
   - The stale prose description on `docs/spec/x-ui-field.schema.json` L941 mentioning mirroring into `validation.conditionalRequired` will be clarified in Wave 3 without altering any JSON Schema properties; `applyExtraProperties` still rejects conflicting manual `@ExtensionProperty(name = "validation.conditionalRequired", ...)` when `UiConditionEffect.REQUIRED` is active.

> **Property-Scoped vs. DTO-Scoped Validation Boundary:**  
> `CustomOpenApiResolver` processes each property individually without access to sibling DTO fields; therefore, it fails closed on `@UiWhen` annotation syntax, arity, exclusivity, finite numbers, compiled JSON Logic validity, and `@UISchema`/`extraProperties` conflicts. Cross-field DTO existence (`uiwhen-field-unknown`), `@JsonProperty` resolution, nested dotted path traversal, self-reference checks, type/enum/option compatibility, and coherence warnings execute in `SemanticMetadataReviewer` (full DTO class reflection) and `PraxisExpressionStaticValidator` (complete resolved OpenAPI schema).

---

### 5.5 Static Auditing Contract (`SemanticMetadataReviewer` & `PraxisExpressionStaticValidator`)

#### A. Legacy `@UISchema` Parity in `SemanticMetadataReviewer#reviewUiSchemaStructuralContracts`

Extend `reviewUiSchemaStructuralContracts` (currently checking only `conditionalReadOnly`, lines 5650–5664) so all three string attributes receive fail-closed JSON Logic syntax & operator validation:

| Code | Severity | Trigger |
|---|---|---|
| `uischema-conditional-display-invalid` | `ERROR` | `@UISchema(conditionalDisplay)` is invalid JSON or fails `JsonLogicExpressionValidator`. |
| `uischema-conditional-required-invalid` | `ERROR` | `@UISchema(conditionalRequired)` is invalid JSON or fails `JsonLogicExpressionValidator`. |
| `uischema-conditional-readonly-invalid` | `ERROR` | Existing check for `@UISchema(conditionalReadOnly)`. |
| `uischema-conditional-legacy-form-prefix` | `WARNING` | `@UISchema(conditionalDisplay / conditionalReadOnly)` references `{"var": "form.<field>"}`, which resolves to `undefined` against `PraxisDynamicForm`'s flat `evaluationData` (migrate to `@UiWhen` or bare `{"var": "<field>"}`). |

#### B. Typed `@UiWhen` / `@UiCondition` Diagnostics (`uiwhen-*`)

`SemanticMetadataReviewer` inspects all `@UiWhen` annotations resolved via `findMemberRepeatableAnnotationsInPrecedenceOrder(...)` against a **wire-name-authoritative** property map of the target DTO: unlike `collectDtoPropertyNames` (lines 4119–4157, which retains *both* the Java name and `@JsonProperty.value()`), `@UiWhen` resolution replaces the Java member name whenever a non-blank `@JsonProperty.value()` is declared (because Angular `FormGroup` keys are serialized wire names), spans superclass hierarchy, Java `record` components, getter properties, and nested DTO classes for dotted paths (`address.countryCode`), and emits `uiwhen-field-unknown` with a diagnostic hint when an author references the superseded Java name.

| Code | Severity | Trigger & Validation Rule |
|---|---|---|
| `uiwhen-effects-empty` | `ERROR` | `@UiWhen.effects()` is empty. |
| `uiwhen-effects-duplicate` | `ERROR` | `@UiWhen.effects()` lists the same `UiConditionEffect` more than once. |
| `uiwhen-predicate-missing` | `ERROR` | Both `field()` is blank and `conditions()` is empty, or `operator == AUTO` with zero literals and blank `valueField()`. |
| `uiwhen-predicate-ambiguous` | `ERROR` | Mixes inline `field()` with `conditions()`, populates more than one literal slot (`values`/`bool`/`number`/`decimal`/`valueField`), or sets inline operator/values alongside `conditions()`. |
| `uiwhen-field-blank` | `ERROR` | A `@UiCondition` inside `conditions()` declares a blank `field()`. |
| `uiwhen-field-unknown` | `ERROR` | Referenced `field` or `valueField` (or intermediate segment of a dotted nested DTO path `address.countryCode`) does not exist in the wire-name-authoritative DTO property map (or uses a Java field name superseded by `@JsonProperty`). |
| `uiwhen-self-reference` | `ERROR` | `field` (or `valueField`) references the annotated property itself for any `UiConditionEffect` (`DISPLAY`, `REQUIRED`, or `READ_ONLY`). Self-referencing `READ_ONLY` on interactive forms disables the control on the first keystroke in create mode; persisted-record locking should reference a lifecycle/key field such as `@UiWhen(effects = READ_ONLY, field = "id", operator = IS_NOT_NULL)`. |
| `uiwhen-dependency-cycle` | `ERROR` | Multi-field cyclic dependency (`A -> B -> A` or longer cycle via `field`/`valueField` across `DISPLAY`, `REQUIRED`, `READ_ONLY` on the same DTO), detected by DFS to prevent mutual visibility/read-only deadlocks. |
| `uiwhen-operator-value-mismatch` | `ERROR` | Unary operator (`TRUTHY`, `FALSY`, `IS_NULL`, `IS_NOT_NULL`, `IS_BLANK`, `IS_NOT_BLANK`) given literals/`valueField`; `EQUALS`/`NOT_EQUALS`/comparison/string operator given `>1` literal; `IN`/`NOT_IN` given `0` literals or `valueField`; `decimal` contains `NaN`/`Infinity`. |
| `uiwhen-operator-type-incompatible` | `ERROR` | `IS_BLANK`/`IS_NOT_BLANK` applied to a `Boolean` or scalar `Number`/`Enum` property; `STARTS_WITH`/`ENDS_WITH` applied to non-string properties; `CONTAINS`/`NOT_CONTAINS` applied to non-string/non-collection properties; ordered comparison (`>`, `>=`, `<`, `<=`) applied to `Boolean` or non-comparable `Enum`. |
| `uiwhen-value-type-incompatible` | `ERROR` | Literal slot mismatches target property Java type (or `Collection` element type for `CONTAINS`/`NOT_CONTAINS`, or `@JsonValue` return type on an `Enum` — accepting `number()` when `@JsonValue` returns an integral type), e.g., `bool` on `BigDecimal`/`String`, `number`/`decimal` on `Boolean`, `values` with non-parseable literal on `Integer`/`Long`/`BigDecimal`/`LocalDate`/`LocalDateTime`. Also checks `valueField` compatibility with `field` when both types are resolved. |
| `uiwhen-enum-value-unknown` | `ERROR` | Target `field` resolves to a Java `Enum` (or `Collection<Enum>` for `CONTAINS`/`NOT_CONTAINS`), and a literal in `values()` (or `number()` when `@JsonValue` returns an integral type) does not match any valid wire token (`@JsonValue`, `PraxisUiOptionEnum#value()`, or `Enum.name()`). |
| `uiwhen-legacy-conflict` | `ERROR` | Same `UiConditionEffect` declared on both `@UiWhen` and `@UISchema(conditionalDisplay/conditionalRequired/conditionalReadOnly)`. |
| `uiwhen-extra-property-conflict` | `ERROR` | Same `UiConditionEffect` declared on both `@UiWhen` and `@UISchema.extraProperties` (`conditionalDisplay`, `conditionalRequired`, `validation.conditionalRequired`, `conditionalReadOnly`). |
| `uiwhen-option-value-unknown` | `WARNING` | Target `field` is a `String` declaring `@UISchema(optionItems = ...)` or `optionEnum = ...`, and a literal in `values()` is outside the closed option catalog. |
| `uiwhen-prefer-typed-annotation` | `WARNING` | `@UISchema(conditionalDisplay/conditionalRequired/conditionalReadOnly)` or `extraProperties` contains a raw JSON Logic expression that is **structurally isomorphic** to a single `@UiWhen` (only `===`/`==`/`!==`/`!=`/`>`/`>=`/`<`/`<=`/`in`/`!!`/`!`/`isBlank`/`contains`/`startsWith`/`endsWith`/`and`/`or` over `{"var": "<dtoField>"}` or legacy `{"var": "form.<dtoField>"}` + non-null scalar literals). **Never** fires on complex expressions (arithmetic, `yearsSince`, `if`, `some`/`all`/`none`, regex `matches`, or multi-level mixed `and`/`or` trees). |
| `uiwhen-redundant-match-on-single-clause` | `WARNING` | `@UiWhen` uses `conditions = {singleItem}` with explicit `match = ConditionMatch.ANY` (single clause makes `ANY` redundant). |
| `uiwhen-stacked-readonly-implicit-and` | `WARNING` | Multiple separate `@UiWhen` declarations target `UiConditionEffect.READ_ONLY` on the same field, alerting authors that stacked annotations compose via `AND` rather than `OR` (use `match = ConditionMatch.ANY` if disjunction is intended). |
| `uiwhen-required-redundant-with-unconditional` | `WARNING` | `@UiWhen(effects = REQUIRED)` combined with unconditional `@NotNull`, `@NotBlank`, `@NotEmpty`, or `@UISchema(required = true)`. |
| `uiwhen-readonly-redundant-with-unconditional` | `WARNING` | `@UiWhen(effects = READ_ONLY)` combined with `@UISchema(readOnly = true)` (unconditional `readOnly` masks `conditionalReadOnly` in `PraxisDynamicForm`). |
| `uiwhen-display-conflicts-with-unconditional-hidden` | `WARNING` | `@UiWhen(effects = DISPLAY)` combined with `@UISchema(hidden = true)` or `@UISchema(formHidden = true)`. |
| `uiwhen-effect-unusual-on-filter-dto` | `WARNING` | `@UiWhen` declares `UiConditionEffect.REQUIRED` or `READ_ONLY` on a `GenericFilterDTO` subclass (allowing `DISPLAY` for conditional filter inputs, aligned with `CustomFieldSchemaEnricher` L96–100). |
| `uiwhen-temporal-offset-comparison` | `WARNING` | Ordered comparison (`>`, `>=`, `<`, `<=`) on an `OffsetDateTime` or `ZonedDateTime` field where lexicographical ISO comparison can fail across mixed offsets (recommend raw JSON Logic `{"date": ...}` when mixed offsets are possible). |

> **Transitive `DISPLAY` chains (`A -> B -> C`):** When field `C` displays based on `B`, and `B` is hidden/disabled because `A` changed, `PraxisDynamicForm` disables `B` while `form.getRawValue()` retains `B`'s prior value unless `@UISchema(dependentField = "A", resetOnDependentChange = true)` (or explicit `ConditionMatch.ALL` over `A` and `B`) is used.

#### C. Extending `PraxisExpressionStaticValidator`

Update `PraxisExpressionStaticValidator#validateSchemaExpressions` (lines 264–322) to validate variable references in:
- `uiMap.get("conditionalDisplay")`
- `uiMap.get("conditionalRequired")`
- `uiMap.get("conditionalReadOnly")`
- `uiMap.get("validation")` → `conditionalRequired`

against `validPropNames`. This guarantees that **both** `@UiWhen`-compiled rules and hand-written raw JSON Logic in `@UISchema` / `extraProperties` fail `PraxisExpressionStaticValidator.validateDtoClasses(dtoClasses, true)` whenever they reference a nonexistent DTO field.

---

### 5.6 Architectural Scope Boundaries (4-Layer Matrix)

Clear separation of responsibilities prevents overloading Java DTO annotations with runtime business-rule engines or visual builder state:

| Layer | Canonical Owner | What Belongs Here | What Does NOT Belong Here |
|---|---|---|---|
| **1. Typed DTO Conditional Annotations** (`@UiWhen`, `@UiCondition`) | `praxis-metadata-starter` (Java DTOs) | Static, field-coupled UX rules (`DISPLAY`, `REQUIRED`, `READ_ONLY`) using flat/nested DTO field comparisons (`===`, `!==`, `in`, `!!`, `!`, `isBlank`, numeric/temporal comparisons, 1-level `and`/`or`), reusable via host stereotypes. | Arithmetic (`+`, `*`), temporal calculations (`yearsSince`, `inLast`), `if`/`reduce`/`some`, regex `matches`, `conditionalValidation[]` bundles, `presentationRules[]`, tenant-customizable rules, or authoritative domain validation. |
| **2. Raw JSON Logic in `x-ui`** (`@UISchema.conditional*` / `extraProperties`) | `praxis-metadata-starter` (Java DTOs + `JsonLogicExpressionValidator`) | Complex static UX expressions (multi-level nested boolean trees, arithmetic, `yearsSince`, regex `matches`), `conditionalValidation[]`, and `presentationRules[]`. | Rules that depend on per-tenant configuration without redeploying Java, or server security/persistence invariants. |
| **3. Visual UI Rules & Per-Tenant Overrides** | `@praxisui/visual-builder` + `praxis-config-starter` | Runtime/authoring-studio customization of form/table UI rules (`conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly`, `conditionalValidation`, `presentationRules`, section/action rules) persisted in `ui_user_config` without Java recompile. | Compile-time DTO baseline invariants or server-enforced domain/security rules. |
| **4. Authoritative Business Rules, Authz & Reactive Calculations** | `praxis-rules-engine` + `praxis-authz-*` + `@ReactiveDetermination` + Service Layer | Authoritative domain calculations, stateful workflow transitions (`@WorkflowAction`), field-level authorization (`@DomainGovernance` / `praxis-authz-starter`), server-side Bean Validation / cross-field invariants, and non-persisted server previews (`@ReactiveDetermination`). | `@UiWhen` is **strictly UX guidance** in `/schemas/filtered` and **never** replaces server-side `@NotNull`/service validation or `praxis-authz-*` enforcement. |

---

## 6. Public Contract Impact, Wire Compatibility & Angular Consumer Matrix

### 6.1 Starter & Contract Surface Impact

| Surface | Impact | Compatibility Strategy |
|---|---|---|
| `@UiWhen`, `@UiWhens`, `@UiCondition`, `UiConditionEffect`, `ConditionMatch`, `ConditionOperator` | Additive public API in `org.praxisplatform.uischema.annotation`. | 100% opt-in; existing DTOs unchanged. |
| `ResolverUtils` | Adds `getRepeatableAnnotationsInPrecedenceOrder(...)`. | Backward-compatible additive utility; existing `getAnnotation` and `getAnnotationsInPrecedenceOrder` unchanged. |
| `CustomOpenApiResolver` | Adds `applyUiWhen(...)` in `resolveSchemaWithPrecedence` and `applyBeanValidatorAnnotations`; adds fail-closed conflict checks; includes `conditionalReadOnly` in `isJsonLogicConditionProperty`. | Zero wire change; compiles to exact existing root `x-ui.conditionalDisplay`, `x-ui.conditionalRequired`, and `x-ui.conditionalReadOnly`. |
| `docs/spec/x-ui-field.schema.json` & `XUiFieldSchemaRegistry` | **No wire schema key or shape change required.** `XUiFieldSchemaRegistry.allowedTopLevelKeys()` remains identical; Wave 3 clarifies only the stale prose note at L941 regarding `validation.conditionalRequired` mirroring. | 100% wire compatible (`X-Schema-Hash` unchanged for non-adopting DTOs). |
| `SemanticMetadataReviewer` & `PraxisExpressionStaticValidator` | Adds `uiwhen-*` diagnostics, completes `uischema-conditional-display-invalid` / `uischema-conditional-required-invalid`, and checks `conditional*` DTO variable references in `validateSchemaExpressions`. | Gradual adoption: legacy raw JSON Logic remains valid when syntactically and structurally sound; `uiwhen-prefer-typed-annotation` is `WARNING` only when representable. |
| `docs/concepts/ui-schema.md` | Replace the shadowed `@OnlyForLegalEntity` `@UISchema` snippet with `@UiWhen` stereotype composition. | Eliminates broken documentation example. |

### 6.2 Verified Angular Consumer Matrix (`praxis-ui-angular`)

| Angular Package / File | Observed Consumption Status | Notes |
|---|---|---|
| `@praxisui/core` — `SchemaNormalizationKernel` (`schema-normalization-kernel.ts` L2387–2419) | **Consumes all 3 keys** (`conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly`) | Normalizes `x-ui.conditional*` into `FieldDefinition`. Zero changes needed. |
| `@praxisui/core` — `FieldDefinitionMapper` (`field-definition-mapper.ts` L734, L1433–1438) | **Maps all 3 keys** onto `FieldMetadata` | Preserves `conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly`. Zero changes needed. |
| `@praxisui/core` — `SERVER_OWNED_FIELD_SEMANTIC_KEYS` (`server-owned-field-semantics.ts` L14–15) & `applyLocalCustomizations` (`form-config-reconciler.ts` L48–49) | **Propagates `conditionalDisplay` & `conditionalReadOnly` only** | Missing `conditionalRequired` in server-owned reconciliation list and form reconciler; tracked in Angular parity item (D5). |
| `@praxisui/dynamic-form` — `PraxisDynamicForm` (`praxis-dynamic-form.ts` L6552–6786) | **Executes `conditionalDisplay` & `conditionalReadOnly`** via `PraxisJsonLogicService` over flat `evaluationData` | `conditionalRequired` runtime enforcement in `PraxisDynamicForm` is not yet wired to `evaluateAndApplyRules`; tracked in Angular parity item (D5). |
| `@praxisui/visual-builder` — `RuleBuilderService` (`rule-builder.service.ts` L1649–1900) | **Full round-trip parity** (visual nodes for `EQUALS`..`ENDS_WITH`, `IS_NULL`/`IS_NOT_NULL`, `ALL`/`ANY`, `negate`; lossless `EXPRESSION` fallback for `TRUTHY`, `FALSY`, `IS_BLANK`, `IS_NOT_BLANK`) | Zero changes required for canonical `@UiWhen` output. |
| `@praxisui/metadata-editor` — `praxis-metadata-editor-authoring-manifest.ts` (L86–87) | **Exposes `conditionalRequired` & `conditionalDisplay`** | Compatible with compiled JSON Logic emitted by `@UiWhen`. |

---

## 7. Phased Implementation & Migration Plan

1. **Wave 1 — Core Compilation & Precedence (`praxis-metadata-starter`):**
   - Implement `UiConditionEffect`, `ConditionMatch`, `ConditionOperator`, `@UiCondition`, `@UiWhen`, and `@UiWhens` in `org.praxisplatform.uischema.annotation`.
   - Add `ResolverUtils#getRepeatableAnnotationsInPrecedenceOrder(...)`.
   - Implement `CustomOpenApiResolver#applyUiWhen(...)`, fail-closed conflict checks against `@UISchema` and `extraProperties`, and add `CONDITIONAL_READ_ONLY` to `isJsonLogicConditionProperty(...)`.
2. **Wave 2 — Static Governance & Validation (`praxis-metadata-starter`):**
   - Implement `uiwhen-*` and `uischema-conditional-display-invalid` / `uischema-conditional-required-invalid` in `SemanticMetadataReviewer` (with inherited/record/nested-path DTO resolution and `@JsonValue`/`PraxisUiOptionEnum` literal checks).
   - Extend `PraxisExpressionStaticValidator#validateSchemaExpressions` to verify variable names inside `x-ui.conditionalDisplay`, `x-ui.conditionalRequired`, `x-ui.conditionalReadOnly`, and `x-ui.validation.conditionalRequired`.
3. **Wave 3 — Documentation, Ecosystem & Optional Angular Parity:**
   - Update `docs/concepts/ui-schema.md` (fix `@OnlyForLegalEntity` snippet), `docs/spec/README.md` (document `conditionalReadOnly` alongside `conditionalDisplay` and `conditionalRequired` at L50–52), `docs/spec/x-ui-field.schema.json` (clarify stale prose at L941), `docs/guides/TYPED-XUI-ANNOTATIONS-GUIDE.md`, `AI-RESOURCE-BLUEPRINT.md`, `GUIA-00`, and companion skill `praxis-dto-annotations`.
   - Track companion `praxis-ui-angular` task to add `conditionalRequired` to `SERVER_OWNED_FIELD_SEMANTIC_KEYS` (`server-owned-field-semantics.ts`), `applyLocalCustomizations` (`form-config-reconciler.ts`), and `PraxisDynamicForm#evaluateAndApplyRules` (`praxis-dynamic-form.ts`).

---

## 8. Neutral Acceptance Criteria & Verification Matrix

1. **Compiler & Wire Parity (`UiWhenOpenApiResolverTest`, `ExplicitAdvancedPropsTest`, `ResolverUtilsTest`):**
   - Single-clause inline `@UiWhen` and compound `conditions()` (`ALL`/`ANY`, `negate = true`) compile to exact canonical JSON Logic for every `ConditionOperator` (including `CONTAINS`/`NOT_CONTAINS` over `String` and `List<Long>`/`List<Enum>`, plus `NOT_CONTAINS` nullability check) and `AUTO` inference (`1` literal → `===`, `2+` literals → `in`, `valueField` → `=== {"var": "<valueField>"}`).
   - Multi-effect declaration (`effects = {DISPLAY, REQUIRED}`) emits identical compiled JSON Logic into root `x-ui.conditionalDisplay` and `x-ui.conditionalRequired`, matching `@UISchema(conditionalDisplay = ..., conditionalRequired = ...)` byte-for-byte.
   - Repeatable `@UiWhen` on a field and meta-annotated host stereotypes (`@OnlyForContractor`) compose deterministically alongside field-level `@UISchema(label = ...)` without shadowing, preserve forward declaration order (`@UiWhens({r1, r2})` emits `[r1, r2]`, tested explicitly in `ResolverUtilsTest`), and also work when `@UISchema` is absent.
   - Full `ModelConverters.resolveAsResolvedSchema(new AnnotatedType(RecordDTO.class))` test on a Java `record` (covering single `@UiWhen`, repeatable `@UiWhen`, and stereotype `@OnlyForContractor`) emits zero duplicate `and` clauses and triggers zero false `uiwhen-stacked-readonly-implicit-and`.
   - `double` normalization (`15.0` → `15`, `1000.0` → `1000` with no `1E+3` scientific notation, `12.5` → `12.5`) works cleanly and rejects `NaN`/`Infinity`.
   - Fail-closed conflict errors throw `IllegalArgumentException` when `@UiWhen` collides with `@UISchema(conditional*)` or `@UISchema(extraProperties = ...)` (checked before dotted-key dispatch) on the same effect, while allowing orthogonal effects on the same field.
   - `@ExtensionProperty(name = "conditionalReadOnly", value = "not-json")` throws `IllegalArgumentException`.
   - DTOs without `@UiWhen` preserve byte-identical OpenAPI extensions and `X-Schema-Hash` digests.
2. **Schema & `/schemas/filtered` Contract Conformance (`XUiFieldSchemaRegistry`, `ApiDocsControllerSchemaHashTest`):**
   - Every `x-ui` payload generated from `@UiWhen` validates cleanly against `XUiFieldSchemaRegistry.loadSchema(...)` (`docs/spec/x-ui-field.schema.json` / `META-INF/praxis/spec/x-ui-field.schema.json`) with zero extra top-level keys.
3. **Static Auditing (`SemanticMetadataReviewerTest`, `PraxisExpressionStaticValidatorTest`):**
   - All `uiwhen-*` `ERROR` and `WARNING` codes (including wire-name-authoritative `@JsonProperty` rejecting superseded Java field names, numeric `@JsonValue` `Enum`, `uiwhen-self-reference` on all three effects, `uiwhen-dependency-cycle`, `uiwhen-effect-unusual-on-filter-dto`, `uiwhen-temporal-offset-comparison`, `uiwhen-required-redundant-with-unconditional`, `uiwhen-readonly-redundant-with-unconditional`, `uiwhen-display-conflicts-with-unconditional-hidden`, and `uischema-conditional-legacy-form-prefix`) and `uischema-conditional-display-invalid` / `uischema-conditional-required-invalid` trigger accurately on invalid fixtures (unknown DTO fields, incompatible Java types, unknown `Enum` values with `@JsonValue` / `PraxisUiOptionEnum`, legacy/extraProperty conflicts).
   - `uiwhen-prefer-typed-annotation` emits `WARNING` for representable raw JSON Logic and emits **zero** warnings for complex expressions (`yearsSince`, arithmetic, `if`, nested mixed `and`/`or` trees, `some`/`all`/`none`).
   - `PraxisExpressionStaticValidator.validateDtoClasses(dtoClasses, true)` catches broken variable references inside `x-ui.conditionalDisplay`, `x-ui.conditionalRequired`, and `x-ui.conditionalReadOnly`.

---

## 9. Open Architectural Decisions (Before Java Implementation)

| # | Decision Topic | Proposed Default (Recommended) | Alternative |
|---|---|---|---|
| **D1** | **Annotation naming** | **`@UiWhen` / `@UiWhens` + `@UiCondition`** — short, idiomatic with `@UiFormat`/`@UiRange`/`@UiPresentation`, reads naturally (`@UiWhen(effects = DISPLAY, field = "status", values = "ACTIVE")`). | `@UiConditional` / `@UiConditionals` + `@UiCondition` — slightly more verbose, matches `@UISchema(conditional*)` prefix. |
| **D2** | **Multiple `@UiWhen` targeting the same `UiConditionEffect`** | **Compose via `and`** (deepest stereotype → direct declaration order, with clause deduplication) + emit `WARNING` (`uiwhen-stacked-readonly-implicit-and`) when multiple separate `@UiWhen` target `READ_ONLY`. | **Fail closed with `ERROR`** forbidding two `@UiWhen` from sharing an effect, forcing a single `@UiWhen(conditions = {...})`. (Blocks composing two independent stereotypes that both guard `DISPLAY`.) |
| **D3** | **`decimal()` literal representation** | **`double[] decimal()`** (aligned with `@FilterCriterion`, ergonomic JLS single-element array syntax, normalized via `BigDecimal.valueOf` rejecting `NaN`/`Infinity`). | **`String[] decimal()`** (aligned with `@UiRange`, supports >15-digit arbitrary-precision monetary thresholds without `double` rounding). |
| **D4** | **Scope of Wave 1 effects** | **Strictly `DISPLAY`, `REQUIRED`, `READ_ONLY`** (`x-ui.conditionalDisplay`, `x-ui.conditionalRequired`, `x-ui.conditionalReadOnly`). | Also model `conditionalValidation[]` or `presentationRules[]` in `@UiWhen` (deferred: those carry complex multi-validator payloads or first-match presentation overrides better suited to raw JSON Logic or `@praxisui/visual-builder`). |
| **D5** | **Companion Angular `conditionalRequired` runtime parity** | **Track `@praxisui/core` (`server-owned-field-semantics.ts`, `form-config-reconciler.ts`) + `@praxisui/dynamic-form` (`PraxisDynamicForm#evaluateAndApplyRules`) `conditionalRequired` parity as a separate follow-up PR** in `praxis-ui-angular` (`schema-normalization-kernel.ts` already normalizes it; zero `x-ui` wire change). | Block `PLAT-EVO-H` Java starter merge until Angular reconciler and `PraxisDynamicForm` wire `conditionalRequired`. |
