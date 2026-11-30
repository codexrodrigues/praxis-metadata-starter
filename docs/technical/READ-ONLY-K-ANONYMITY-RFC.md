# RFC (`PLAT-EVO-D`) — Declarative `k-anonymity` Enforcement in `AbstractReadOnlyResourceService`

- **ID:** `PLAT-EVO-D`
- **Status:** `proposed`
- **Date:** `2026-11-30`
- **Canonical Owner:** `praxis-metadata-starter` (`org.praxisplatform.uischema.privacy`, `org.praxisplatform.uischema.service.base`, `org.praxisplatform.uischema.capability`, `org.praxisplatform.uischema.controller.docs`)
- **Affected Consumers:** `praxis-api-quickstart`, `praxis-workforce-showcase`, `praxis-intelligence-starter`, `@praxisui/table`, `@praxisui/core`
- **Outcome Class:** `platform-gap`
- **Change Classification:** `arquitetural` + `transversal` + `contrato-publico` (`AbstractReadOnlyResourceService`, `x-ui.resource`, `ResourceStructuralCapabilities`, `CapabilitySnapshot`)

---

## 1. Objective

Provide a first-class, declarative `k-anonymity` privacy contract on `AbstractReadOnlyResourceService` and read-only projection resources so that aggregated read endpoints (`GET /{id}`, `GET /all`, `POST /filter`, `POST /filter/cursor`, `POST /export`, contextual summaries) enforce minimum cell/cohort thresholds (`k >= N`) uniformly across filtering, masking, sorting, and export — while preserving unredacted internal inputs for statistical shrinkage/closure endpoints (`/stats/anomalies`, `/stats/simulation`) under strict outbound `k >= N` clamps.

Related resource schema contract: [x-ui-resource.schema.json](../spec/x-ui-resource.schema.json).

---

## 2. Observed Evidence, Affected Job & Workaround Cost

### 2.1 Affected Job

Enterprise analytics frequently expose read-only SQL view or materialized-view projections via `AbstractReadOnlyResourceController` + `AbstractReadOnlyResourceService` (for example, unit-level compensation benchmarking `workforce.unit-compensation-radar` or departmental turnover summaries). Each row aggregates `N` underlying individuals (`cohortCount`) and exposes sensitive aggregates (`unitPayrollTotal`, `meanCompensation`, `outlierCount`).

Even when the resource's documentation promises `k >= 5` suppression:
- `/stats/group-by` (`StatsFieldDescriptor.withMinBucketCount(...)`), `/stats/timeseries`, `/stats/comparison`, and `/stats/simulation` enforce primary and complementary `k`-anonymity suppression natively in `JpaStatsQueryExecutor` and `AbstractBaseQueryResourceService`;
- **however, standard REST read paths (`GET /{id}`, `POST /filter`, `POST /filter/cursor`, `POST /export`) have NO declarative `k-anonymity` guard** in `AbstractReadOnlyResourceService`!

### 2.2 Observed Failure Modes Without Platform Support

1. **Direct micro-cohort leakage:** A unit with `cohortCount = 1` returned by `GET /{id}` or `POST /filter` directly reveals an individual employee's exact salary via `unitPayrollTotal` / `meanCompensation`.
2. **Side-channel filter/sort leakage:** Even if a host manually masks DTO fields in `enrichResponses(...)`, allowing `POST /filter` range queries (`meanCompensation >= 15000`) or `Sort.by("meanCompensation")` over rows with `cohortCount < k` enables an attacker to recover masked numbers by binary search or relative ordering.
3. **Broken `/stats/anomalies` Empirical Bayes shrinkage:** If a host naively bakes `WHERE cohort_count >= 5` into the SQL view itself or into `resolveResourceFilterAccessScope()`, small cohorts disappear from `/stats/anomalies` `TabularFrameSource`, degrading Empirical Bayes shrinkage estimators that intentionally borrow strength across small units before applying outbound `k`-anonymity suppression!

### 2.3 Current Workaround & Its Cost

Hosts manually duplicate filtering or DTO-nulling logic in `enrichResponses(...)`, `findById(...)`, `resolveResourceFilterAccessScope()`, and `exportCollection(...)` on every read-only aggregate service — often forgetting `filterByCursor`, `findAllById`, `locate`, `readContextualSurfaceSummary`, or `POST /filter` range predicates on masked fields, and lacking any `x-ui` / capability signal to tell UI consumers why fields are suppressed.

---

## 3. Native Platform Inventory & Adherence Matrix

| Capability | Current Source in `praxis-metadata-starter` | Adherence |
|---|---|---|
| Stats bucket `k`-anonymity (`minBucketCount`, primary + complementary suppression) | `StatsProperties.defaultMinBucketCount`, `StatsFieldDescriptor.withMinBucketCount`, `JpaStatsQueryExecutor`, `AbstractBaseQueryResourceService` (`comparisonStats`, `StatsEligibility`) | `already-supported` (only on `/stats/*`) |
| Row-level scope composition across queries | `AbstractBaseQueryResourceService.resolveEffectiveFilterAccessScope()` + `ResourceFilterAccessScope<E>` | `already-supported` |
| Response decoration & export field filtering | `toResponses(...)`, `toResourceRepresentation(...)`, `ResourceGovernanceInterceptor` (`decorateResponse`, `decorateResponses`, `authorizeExport`) | `supported-partially` |
| Read-only resource base hierarchy | `AbstractReadOnlyResourceService` (currently only 4 pass-through constructors) | `platform-gap` |
| Canonical privacy suppression wire tokens | `org.praxisplatform.intelligence.contracts.provenance.SuppressionStatus` (`EXACT_RELEASE`, `SUPPRESSED_PRIMARY_K_ANONYMITY`, `SUPPRESSED_SECONDARY_COMPLEMENTARY`) | `already-supported` |
| `x-ui.resource` & capabilities publication for read-only privacy | `ApiDocsController`, `docs/spec/x-ui-resource.schema.json`, `ResourceStructuralCapabilities`, `CapabilitySnapshot` | `platform-gap` |

---

## 4. Evaluated Alternatives & Rejected Options

| Option | Description | Decision & Rationale |
|---|---|---|
| **Option 1 (Rejected)** | Enforce `WHERE cohort_count >= k` permanently inside SQL views for all read-only endpoints. | **Rejected.** Starves internal analytical motors (`/stats/anomalies` Empirical Bayes shrinkage) of small-cohort prior evidence and prevents partial `MASK_SENSITIVE_FIELDS` views that intentionally publish non-sensitive directory rows (`unitCode`, `unitName`) while redacting sensitive metrics. |
| **Option 2 (Rejected)** | Leave `k-anonymity` masking to manual `enrichResponses(...)` overrides per host service. | **Rejected.** Fails to guard `POST /filter` / `Sort` side-channel probing, forgets `findById` / `export` / `cursor` / `locate`, and publishes no `x-ui` / capability contract to UI consumers. |
| **Option 3 (Accepted)** | Add a declarative `ReadOnlyKAnonymityPolicy` / `@ReadOnlyKAnonymity` contract in `AbstractReadOnlyResourceService` enforcing `FILTER_OUT` or `MASK_SENSITIVE_FIELDS` across all read/export endpoints, guarding `FilterDTO`/`Sort` against side-channel probing, clamping `/stats/*` min-bucket floors, and publishing `x-ui.resource.privacy`. | **Accepted.** Centralizes privacy invariants once in the canonical read-only starter boundary and exposes explicit metadata for `@praxisui/table` / Quick View consumers. |

---

## 5. Proposed Canonical Architecture & Contracts

### 5.1 Declarative Privacy Contract (`org.praxisplatform.uischema.privacy`)

#### A. Policy Mode & Descriptor

```java
package org.praxisplatform.uischema.privacy;

public enum ReadOnlyKAnonymityMode {
    /**
     * Suppresses entire cohorts with count < minBucketCount at the JPA Specification boundary
     * (404 on direct GET /{id} without existence disclosure, omitted from /filter, /cursor, /export).
     */
    FILTER_OUT,

    /**
     * Keeps directory rows visible while redacting sensitive metric fields (and optionally the exact
     * cohort count field) to null and stamping suppression status aligned with SuppressionStatus.
     */
    MASK_SENSITIVE_FIELDS
}

public record ReadOnlyKAnonymityPolicy(
        String countEntityProperty,
        String countDtoField,
        int minBucketCount,
        ReadOnlyKAnonymityMode mode,
        Set<String> maskedDtoFields,
        boolean maskCountField,
        @Nullable String suppressionStatusField,
        boolean complementarySuppressionEnabled,
        List<String> partitionKeyFields,
        int maxPartitionCells,
        boolean applyToStatsTabularSource
) {
    // Compact constructor validates:
    // - countEntityProperty non-blank;
    // - minBucketCount >= 2;
    // - mode non-null;
    // - maskedDtoFields non-empty when mode == MASK_SENSITIVE_FIELDS;
    // - complementarySuppressionEnabled requires non-empty partitionKeyFields and maxPartitionCells >= 1.
    public static Builder builder(String countEntityProperty, int minBucketCount) { ... }
}
```

> **Fail-Closed Default on `maskCountField`:** In `MASK_SENSITIVE_FIELDS` mode, `maskCountField` defaults to `true` when `countDtoField` is exposed, because publishing `cohortCount = 1` alongside redacted metrics leaks the existence of a unique outlier; hosts that only publish coarse buckets or deliberately allow counts must opt out explicitly (`maskCountField(false)`).

#### B. Canonical Annotation Placement (`@ReadOnlyKAnonymity`)

Because `AbstractReadOnlyResourceService` has **no reference** to the Spring MVC `@RestController` class (whereas it owns `getResponseDtoClass()` and `this.getClass()`, matching `@ResourceIdentity` and `@CalculationMemory`), `@ReadOnlyKAnonymity` MUST be placed canonically on the **`ResponseDTO` class** (preferred — enabling shared discovery across `AbstractReadOnlyResourceService`, `ApiDocsController`, and `CustomOpenApiResolver`) or on the **`AbstractReadOnlyResourceService` subclass** — **never on the Controller class**:

```java
@Target({ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ReadOnlyKAnonymity {
    String countEntityProperty();
    String countDtoField() default "";
    int minBucketCount() default 5;
    ReadOnlyKAnonymityMode mode() default ReadOnlyKAnonymityMode.FILTER_OUT;
    String[] maskedDtoFields() default {};
    boolean maskCountField() default true;
    String suppressionStatusField() default "";
    boolean complementarySuppression() default false;
    String[] partitionKeyFields() default {};
    int maxPartitionCells() default 5_000;
    boolean applyToStatsTabularSource() default false;
}
```

#### C. `AbstractReadOnlyResourceService` & Startup Validation Hooks

```java
protected Optional<ReadOnlyKAnonymityPolicy> resolveReadOnlyKAnonymityPolicy() {
    // Resolution order:
    // 1. Subclass override;
    // 2. @ReadOnlyKAnonymity on getResponseDtoClass();
    // 3. @ReadOnlyKAnonymity on this.getClass() (service bean target class);
    // and clamps minBucketCount = Math.max(declaredMin, resolveEffectiveGlobalMinBucketFloor()).
}

/**
 * Immutable/POJO-safe redaction seam invoked inside toResponses(...),
 * toResourceRepresentation(...), exportCollection(...), and readContextualSurfaceSummary(...).
 */
protected ResponseDTO maskSuppressedResponse(
        E entity,
        ResponseDTO dto,
        SuppressionStatus status,
        ReadOnlyKAnonymityPolicy policy
) {
    // Default starter implementation supports BOTH Java records (canonical constructor reconstruction /
    // ObjectMapper tree copy) and mutable POJO DTOs; hosts may override for zero-reflection speed.
}
```

- **Startup Schema & Nullability Validator (`ReadOnlyKAnonymityStartupValidator`):**
  1. Verify `countEntityProperty` resolves on entity `E`, and every entry in `maskedDtoFields` (plus `countDtoField` / `suppressionStatusField` when declared) exists on `ResponseDTO`;
  2. Reject any **primitive** field (`int`, `long`, `double`, `boolean`, etc.) declared in `maskedDtoFields` or `countDtoField` when `maskCountField == true` (fields subject to null redaction MUST use nullable boxed/reference types);
  3. Reject `FILTER_OUT` or `MASK_SENSITIVE_FIELDS` configurations where an `OptionSourceDescriptor` projects a masked property into its `label`, `description`, or `code` path.
  4. When `complementarySuppressionEnabled == true`, require non-empty `partitionKeyFields` and positive `maxPartitionCells` (default `5_000`).

### 5.2 Enforcement Semantics Across All Read, Option & Export Paths

#### 1. `FILTER_OUT` Mode
- Automatically composes `(root, query, cb) -> cb.greaterThanOrEqualTo(resolvePath(root, policy.countEntityProperty()), policy.minBucketCount())` inside `resolveEffectiveFilterAccessScope()` for all standard REST operations (`filter`, `filterByCursor`, `findAll`, `findAllById`, `findById`, `assertItemAccessible`, `locate`, `exportCollection`, `readContextualSurfaceSummary`).
- **Option-Source Protection (`filterOptions`, `findOptionsByIds`, `filterOptionSourceOptions` in `AbstractBaseQueryResourceService` lines 1362-1415):** applies the exact same `count >= minBucketCount` `Specification<E>` boundary to option search and by-ID hydration endpoints so suppressed micro-cohorts cannot be enumerated through autocomplete or entity lookup dropdowns.
- Direct `GET /{id}` on a row where `count < minBucketCount` behaves identically to an out-of-scope row (`404 Not Found`), preventing existence disclosure.
- **Documentation & Governance Warning:** `FILTER_OUT` prevents direct small-cell disclosure, **but does not automatically perform complementary suppression across paginated pages** if an external grand total is also published. When both grand totals and row slices exist without complementary closure, prefer `MASK_SENSITIVE_FIELDS` with `complementarySuppressionEnabled = true` or `/stats/*` endpoints.

#### 2. `MASK_SENSITIVE_FIELDS` Mode
- **Record-Safe & POJO-Safe DTO & Export Redaction:** Inside `toResponses(...)`, `toResourceRepresentation(...)`, `exportCollection(...)`, and `readContextualSurfaceSummary(...)`, delegates to `maskSuppressedResponse(entity, dto, status, policy)`:
  - Any row with `count < effectiveMinBucketCount` receives `SUPPRESSED_PRIMARY_K_ANONYMITY`: every field listed in `maskedDtoFields` (plus `countDtoField` if `maskCountField == true`) is nulled out cleanly — supporting both immutable Java `record` DTOs (canonical constructor reconstruction) and mutable POJOs — before JSON serialization or CSV/Excel `exportCollection(...)`, and `suppressionStatusField` (if declared) is set to `"SUPPRESSED_PRIMARY_K_ANONYMITY"`;
  - Rows with `count >= effectiveMinBucketCount` receive `"EXACT_RELEASE"` in `suppressionStatusField` (if declared);
  - **Fail-Closed Complementary Suppression Over Bounded Partitions (Paginated Safety):** complementary suppression is mathematically invalid over an arbitrary paginated slice (`page`/`size`) because hiding only one cell within a 20-row page ignores peer rows on adjacent pages! Therefore, when `complementarySuppressionEnabled == true`:
    - `partitionKeyFields` MUST be non-empty;
    - `findByFilter(...)` / `exportCollection(...)` evaluates primary + secondary lowest-count complementary suppression across the **full filtered partition cohort** (bounded by `maxPartitionCells` — failing closed with `422` / `503` if the filtered cohort exceeds `maxPartitionCells` unless the caller narrows filters to bounded partitions) **before** slicing the requested page or streaming export rows.
- **Anti-Side-Channel Query, Sort & Option-Source Guard (CRITICAL):**
  - If a caller sends a `POST /filter` predicate referencing any masked field (including mapped entity paths of `maskedDtoFields` or `countDtoField`), `AbstractReadOnlyResourceService` automatically conjoins `countEntityProperty >= effectiveMinBucketCount` to that predicate (or rejects unguarded range/comparison predicates on masked fields with `400 InvalidFilterPayloadException`), **ensuring suppressed rows cannot be bisected with range filters**.
  - If a caller requests `Sort` on a masked field, `JpaSpecification` / query execution rejects sorting on protected metric columns or translates `ORDER BY CASE WHEN count >= :k THEN metric ELSE NULL END` (`NULLS LAST`) so suppressed rows never reveal their relative rank!
  - `OptionSourceDescriptor` startup validation forbids projecting any `maskedDtoFields` (or unmasked `countDtoField` when `maskCountField == true`) in option source display/code properties.

#### 3. Boundary with `/stats/anomalies`, `/stats/inference`, and `/stats/simulation`
- When `policy.applyToStatsTabularSource() == false` (default for `MASK_SENSITIVE_FIELDS` / shrinkage views):
  - `buildAnomalyTabularFrameSource`, `buildInferenceTabularFrameSource`, and `resolveSimulationModelPoints` intentionally read the underlying rows **without** injecting the read-only `FILTER_OUT` predicate, allowing statistical estimators (such as Empirical Bayes shrinkage) to compute reliable priors over the full population;
  - Simultaneously, `AbstractBaseQueryResourceService` **automatically clamps** `effectiveMinBucketCount = Math.max(policy.minBucketCount(), requestedOrGlobalMinBucketCount)` in `anomalyScanStats`, `inferenceStats`, `stochasticSimulationStats`, `groupByStats`, `timeSeriesStats`, `distributionStats`, and `comparisonStats` — guaranteeing **fail-closed outbound `k`-anonymity** even if a caller passes a lower `minBucketCount` in the stats request!
- When `policy.applyToStatsTabularSource() == true`: the `count >= k` filter is enforced in the stats tabular source as well.

### 5.3 Metadata, `x-ui.resource` & Capability Publication

1. **`ReadOnlyPrivacyCapability`** (`org.praxisplatform.uischema.capability`):
   ```java
   public record ReadOnlyPrivacyCapability(
           boolean kAnonymityEnabled,
           int minBucketCount,
           ReadOnlyKAnonymityMode mode,
           Set<String> maskedFields,
           @Nullable String suppressionStatusField,
           boolean complementarySuppressionEnabled
   ) {}
   ```
2. **Capabilities (`ResourceStructuralCapabilities` & `CapabilitySnapshot`):**
   - Add `@Nullable ReadOnlyPrivacyCapability privacy` (preserving backward-compatible constructor overloads).
3. **`x-ui.resource.privacy` (`ApiDocsController` + `docs/spec/x-ui-resource.schema.json`):**
   - Publish `privacy` under `x-ui.resource` (`"kAnonymityEnabled"`, `"minBucketCount"`, `"mode"`, `"maskedFields"`, `"suppressionStatusField"`).
   - Update `docs/spec/x-ui-resource.schema.json` to add `"privacy"` cleanly while preserving `"additionalProperties": false`.
4. **Field-level privacy schema (`x-ui.privacy.kAnonymityMasked = true` + `docs/spec/x-ui-field.schema.json`):**
   - Annotate properties listed in `maskedDtoFields` (resolved via `@ReadOnlyKAnonymity` on `ResponseDTO` or `service.resolveReadOnlyKAnonymityPolicy()`) with `"privacy": { "kAnonymityMasked": true }`.
   - Because `docs/spec/x-ui-field.schema.json` enforces `"additionalProperties": false` at root (line 6), formally add optional `"privacy": { "type": "object", "additionalProperties": false, "properties": { "kAnonymityMasked": { "type": "boolean" } } }` to `x-ui-field.schema.json` so `@praxisui/table` and Quick View render an explicit localized privacy indicator (e.g., `"Suppressed (k < 5)"`) when cell value is `null` and row status is `SUPPRESSED_*`, rather than displaying misleading zeros or empty dashes.

### 5.4 Neutral Domain Example (`workforce.unit-compensation-radar`)

```java
@ReadOnlyKAnonymity(
    countEntityProperty = "headcount",
    countDtoField = "headcount",
    minBucketCount = 5,
    mode = ReadOnlyKAnonymityMode.MASK_SENSITIVE_FIELDS,
    maskedDtoFields = {"totalPayrollCost", "meanCompensation", "outlierSharePct"},
    suppressionStatusField = "suppressionStatus",
    complementarySuppression = true,
    partitionKeyFields = {"organizationCode"}
)
public record UnitCompensationRadarResponseDTO(
        Long unitId,
        String unitCode,
        String unitName,
        String organizationCode,
        Integer headcount,              // boxed Integer (nullable when masked)
        BigDecimal totalPayrollCost,    // nullable when masked
        BigDecimal meanCompensation,    // nullable when masked
        BigDecimal outlierSharePct,     // nullable when masked
        String suppressionStatus
) {}

@ApiResource(resourceKey = "workforce.unit-compensation-radar")
public class UnitCompensationRadarController
        extends AbstractReadOnlyResourceController<UnitCompensationRadarResponseDTO, Long, UnitCompensationRadarFilterDTO> { ... }
```
- `GET /api/workforce/unit-compensation-radar/42` (where `headcount = 2`): `maskSuppressedResponse(...)` reconstructs the Java `record` DTO via its canonical constructor with `unitCode`, `unitName`, `organizationCode`, `suppressionStatus = "SUPPRESSED_PRIMARY_K_ANONYMITY"`, and `null` for `headcount`, `totalPayrollCost`, `meanCompensation`, `outlierSharePct`.
- `POST /api/workforce/unit-compensation-radar/filter` with `meanCompensation >= 12000`: excludes `headcount < 5` rows automatically from matching the predicate (preventing probing), and when complementary suppression is active over `organizationCode` partitions within `maxPartitionCells`, prevents singleton primary suppressions within an organization partition.
- `POST /api/workforce/unit-compensation-radar/stats/anomalies`: reads all units internally for Empirical Bayes shrinkage, while clamping `minBucketCount >= 5` on emitted `AnomalyScanResponse` findings.

---

## 6. Public Contract Impact & Backward Compatibility Checklist

| Surface | Impact | Compatibility Strategy |
|---|---|---|
| `AbstractReadOnlyResourceService` | New `resolveReadOnlyKAnonymityPolicy()` + record-safe `maskSuppressedResponse(...)` hooks and `ReadOnlyKAnonymityStartupValidator`. | 100% opt-in (`Optional.empty()` by default); existing read-only services behave unchanged unless `@ReadOnlyKAnonymity` on `ResponseDTO`/Service or override is declared. |
| `x-ui.resource` & `docs/spec/x-ui-resource.schema.json` | Additive optional `"privacy"` object under `x-ui.resource`. | Update `x-ui-resource.schema.json` (`additionalProperties: false`); omitted when disabled. |
| `x-ui` field spec (`docs/spec/x-ui-field.schema.json`) | Additive optional `"privacy": { "kAnonymityMasked": true }` on masked fields. | Update `x-ui-field.schema.json` (`additionalProperties: false` at root); omitted on unmasked fields. |
| `ResourceStructuralCapabilities` & `CapabilitySnapshot` | Additive `@Nullable ReadOnlyPrivacyCapability privacy` component. | Preserve existing canonical constructor overloads delegating with `null`. |
| `POST /filter`, `Sort` & `/options` | Enforces `count >= k` guard on filter predicates, sort keys, `filterOptions`, and `findOptionsByIds`. | Intentional security/privacy boundary; returns `400`/`422` or safe-masked predicate rather than leaking private values. |
| `@praxisui/table`, `@praxisui/core`, docs & examples | Reads `x-ui.resource.privacy`, `x-ui.privacy.kAnonymityMasked`, and row `suppressionStatusField` to render privacy badge instead of `0`/blank; sync table/read-only guides & examples. | Non-breaking progressive enhancement. |

---

## 7. Phased Adoption, Migration & Workaround Removal Plan

1. **Phase 1 — Core Privacy Policy & Enforcement (`praxis-metadata-starter`):**
   - Add `org.praxisplatform.uischema.privacy.*` (`ReadOnlyKAnonymity`, `ReadOnlyKAnonymityMode`, `ReadOnlyKAnonymityPolicy`, `ReadOnlyPrivacyEnforcementSupport`, `ReadOnlyKAnonymityStartupValidator`).
   - Wire into `AbstractReadOnlyResourceService` (and query/option/representation/export/filter/sort pipeline in `AbstractBaseQueryResourceService` when read-only privacy policy is active).
   - Wire into `CapabilityService`, `ApiDocsController`, `docs/spec/x-ui-resource.schema.json`, and `docs/spec/x-ui-field.schema.json`.
2. **Phase 2 — Reference Proofs & Docs (`praxis-api-quickstart` & `praxis-workforce-showcase`):**
   - Adopt `@ReadOnlyKAnonymity` on neutral Java `record` benchmark view DTOs in `praxis-api-quickstart`, update starter read-only security guides, and remove hand-rolled `FILTER_OUT`/`MASK` workarounds in enterprise showcases.
3. **Phase 3 — UI Materialization (`praxis-ui-angular`):**
   - Materialize `x-ui.resource.privacy`, `x-ui.privacy.kAnonymityMasked`, and `suppressionStatus` cell badges natively in `@praxisui/table` and Quick View, updating table schema docs and examples.

---

## 8. Neutral Acceptance Criteria & Focused Verification

Reproducible with an H2/Postgres read-only entity & Java `record` `ResponseDTO` in `praxis-metadata-starter`:
1. **`FILTER_OUT` + Option-Source suite:** Given cohorts with `count = 1, 4, 5, 12` and `minBucketCount = 5`, `POST /filter`, `POST /filter/cursor`, `GET /all`, `POST /export`, `GET /{id}` (`count = 1` -> `404`), `filterOptions`, and `findOptionsByIds` never expose `count < 5` rows.
2. **Java `record` `MASK_SENSITIVE_FIELDS` + Complementary suite:** `GET /{id}`, `POST /filter`, and `POST /export` for `count = 3` return `null` on all `maskedDtoFields` and `countDtoField` cleanly on a Java `record` DTO, set `suppressionStatus = "SUPPRESSED_PRIMARY_K_ANONYMITY"`, and enforce complementary suppression across `partitionKeyFields` before page slicing (failing closed when cohort exceeds `maxPartitionCells`).
3. **Startup Validation & Anti-Side-Channel test:** Primitive `maskedDtoFields` or `OptionSourceDescriptor` referencing masked properties fails startup; filtering `meanCompensation >= X` or sorting by `meanCompensation DESC` never surfaces or distinguishes `count < 5` cohorts by their hidden metric values.
4. **Stats floor clamp test:** Calling `/stats/anomalies` with `minBucketCount = 2` on a resource declaring `@ReadOnlyKAnonymity(minBucketCount = 5)` clamps effective `minBucketCount` to `5` while allowing internal shrinkage estimators to see all cohorts when `applyToStatsTabularSource = false`.
5. **Schema & Capabilities test:** `/schemas/filtered` validates against both `docs/spec/x-ui-resource.schema.json` and `docs/spec/x-ui-field.schema.json` and `/capabilities` publishes `privacy.kAnonymityEnabled = true`.
6. **Success Metric:** `0` duplicated manual `k-anonymity` SQL/mapper/export filters in read-only host services.
