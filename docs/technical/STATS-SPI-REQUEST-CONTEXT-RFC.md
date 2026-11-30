# RFC (`PLAT-EVO-B`) — Request and Filter Context Propagation in Statistical Intelligence SPIs

- **ID:** `PLAT-EVO-B`
- **Status:** `proposed`
- **Date:** `2026-11-30`
- **Canonical Owner:** `praxis-metadata-starter` (`org.praxisplatform.uischema.service.base`, `org.praxisplatform.uischema.stats`)
- **Affected Consumers:** `praxis-intelligence-starter`, `praxis-api-quickstart`, `praxis-workforce-showcase`
- **Outcome Class:** `supported-partially`
- **Change Classification:** `arquitetural` + `contrato-publico` (backward-compatible Java SPI overloads in `AbstractBaseQueryResourceService`; zero HTTP wire change)

---

## 1. Objective

Propagate the typed statistical request (`AnomalyScanStatsRequest<FilterDTO>`, `InferenceStatsRequest<FilterDTO>`, `StochasticSimulationStatsRequest<FilterDTO>`, `CounterfactualStatsRequest<FilterDTO>`) and the effective `Specification<E>` (already composed with `ResourceFilterAccessScope<E>`) to all protected statistical intelligence customization hooks in `AbstractBaseQueryResourceService`, eliminating host reliance on `ThreadLocal` state or generic fallback policies.

Related statistical baseline: [STATS-COMPARISON-RFC.md](STATS-COMPARISON-RFC.md).

---

## 2. Observed Evidence, Affected Job & Workaround Cost

### 2.1 Affected Job

When building multi-tenant analytical endpoints (`/stats/anomalies`, `/stats/inference`, `/stats/simulation`, `/stats/simulation/jobs`, `/stats/counterfactual`, `/stats/counterfactual/jobs`), domain services frequently need request-scoped and filter-scoped parameters to configure analytical SPIs:
- **Custom anomaly / inference tabular frame construction:** selecting cohort partition keys, extra computed columns, effective reference date (`request.asOfDate()`), or domain filters (`request.filter()`) that affect how `TabularFrameSource` projects rows.
- **Anchor scenario revalidation in stochastic simulation:** selecting the fiscal tier, statutory limit schedule, or effective date (`request.asOfDate()` / filter scope) used by `AnchorScenarioRevalidator` to recompute deterministic anchor outcomes with `BigDecimal` precision.
- **Rule validation in counterfactual search:** loading tenant-scoped or cohort-scoped rule bundles, reference caps, or domain invariants for `CounterfactualRuleValidator` based on the resolved request (`resolvedRequest` from `resolveCounterfactualRequest`) and `effectiveSpecification`.

### 2.2 Asymmetric Gap in `AbstractBaseQueryResourceService`

Currently, `AbstractBaseQueryResourceService<E, ResponseDTO, ID, FilterDTO extends GenericFilterDTO>` is inconsistent across its analytical hooks:

1. **Already contextual:**
   - `protected List<SimulationModelPoint> resolveSimulationModelPoints(StochasticSimulationStatsRequest<FilterDTO> request, Specification<E> effectiveSpecification)`
   - `protected CounterfactualStatsRequest<FilterDTO> resolveCounterfactualRequest(CounterfactualStatsRequest<FilterDTO> request, Specification<E> effectiveSpecification)`
2. **Missing request and specification context:**
   - `protected TabularFrameSource buildAnomalyTabularFrameSource(String datasetKey, Specification<E> effectiveSpecification, StatsEligibility.ResolvedAnomalyColumns resolved, int maxRows)` — receives `effectiveSpecification` (and `datasetKey`), **but not `AnomalyScanStatsRequest<FilterDTO> request`** (hiding `filter`, `asOfDate`, `methods`, `minCohortSize`, `columnMapping`).
   - `protected TabularFrameSource buildInferenceTabularFrameSource(String datasetKey, Specification<E> effectiveSpecification, StatsEligibility.ResolvedInferenceFields resolved, int maxRows)` — receives `effectiveSpecification`, **but not `InferenceStatsRequest<FilterDTO> request`** (hiding `filter`, `asOfDate`, `tests`, `variableOrRetroactiveEligible`).
   - `protected AnchorScenarioRevalidator resolveAnchorScenarioRevalidator()` — zero-argument; called inside `stochasticSimulationStats(...)` and `submitStochasticSimulationJob(...)` **after** `specification`, `modelPoints`, and `contractRequest` have already been resolved, yet receives neither `StochasticSimulationStatsRequest<FilterDTO>` nor `Specification<E>`.
   - `protected CounterfactualRuleValidator resolveCounterfactualRuleValidator()` — zero-argument; called inside `counterfactualStats(...)` and `submitCounterfactualJob(...)` after `effectiveSpec`, `resolvedRequest`, and `contractRequest` are resolved — **and ALSO called inside `getStructuralCapabilities()` with no request context**.

### 2.3 Current Workaround & Its Cost

Hosts currently face two brittle workarounds:
1. Storing request attributes or domain parameters in `ThreadLocal` inside `resolveSimulationModelPoints` / `resolveCounterfactualRequest` and reading them inside `resolveAnchorScenarioRevalidator()` / `resolveCounterfactualRuleValidator()`, risking stale leaks across pooled threads or breaking async job submissions.
2. Falling back to default/generic statutory policies when `resolveAnchorScenarioRevalidator()` cannot inspect the active filter/tenant parameter set, causing divergence between the surrogate/search layers and real governed domain rules.

---

## 3. Native Platform Inventory & Adherence Matrix

| Capability | Current Source in `praxis-metadata-starter` | Adherence |
|---|---|---|
| Unified stats axis governance | `StatsSupportConfig` + `BaseResourceQueryService.getStatsSupportConfig()` | `already-supported` |
| Tenant/scope specification composition | `resolveResourceFilterQuery(request.filter(), Pageable.unpaged()).effectiveSpecification()` | `already-supported` |
| Contextual simulation model-point hook | `resolveSimulationModelPoints(StochasticSimulationStatsRequest<FilterDTO>, Specification<E>)` | `already-supported` |
| Contextual counterfactual request enrichment hook | `resolveCounterfactualRequest(CounterfactualStatsRequest<FilterDTO>, Specification<E>)` | `already-supported` |
| Contextual frame-source hooks (`anomaly`, `inference`) | `buildAnomalyTabularFrameSource(...)` / `buildInferenceTabularFrameSource(...)` omit request DTO | `supported-partially` |
| Contextual validator/revalidator hooks (`simulation`, `counterfactual`) | `resolveAnchorScenarioRevalidator()` and `resolveCounterfactualRuleValidator()` take 0 args | `supported-partially` |
| Request-less capability readiness check | `getStructuralCapabilities()` calls `resolveCounterfactualRuleValidator()` directly | `supported-partially` |

---

## 4. Evaluated Alternatives & Rejected Options

| Option | Description | Decision & Rationale |
|---|---|---|
| **Option 1 (Rejected)** | Change the existing signatures in place (delete the 0-arg and 4-arg methods). | **Rejected.** Breaks every existing subclass overriding `buildAnomalyTabularFrameSource`, `resolveAnchorScenarioRevalidator()`, or `resolveCounterfactualRuleValidator()` — unnecessary breakage when default-delegating overloads solve it cleanly. |
| **Option 2 (Rejected)** | Pass context via a `ThreadLocal` holder managed by `AbstractBaseQueryResourceService`. | **Rejected.** Implicit side-channel state complicates unit tests, breaks reactive/virtual-thread handoff, and hides dependencies from method contracts. |
| **Option 3 (Accepted)** | Introduce backward-compatible contextual `protected` overloads that delegate by default to the legacy signatures, paired with an explicit `isCounterfactualRuleValidatorAvailable()` capability hook using `ClassValue<Boolean>` override detection and short read-only transaction boundary alignment. | **Accepted.** Zero breakage for existing hosts, explicit type-safe contracts for new/migrated resources, symmetric across all 4 intelligence endpoints, and safe for `getStructuralCapabilities()`. |

---

## 5. Proposed Canonical Architecture & Contracts

### 5.1 Contextual Overloads in `AbstractBaseQueryResourceService`

All 4 statistical intelligence SPI factories gain a contextual `protected` overload that defaults to delegating to the existing signature:

```java
protected TabularFrameSource buildInferenceTabularFrameSource(
        InferenceStatsRequest<FilterDTO> request,
        String datasetKey,
        Specification<E> effectiveSpecification,
        StatsEligibility.ResolvedInferenceFields resolved,
        int maxRows
) {
    return buildInferenceTabularFrameSource(datasetKey, effectiveSpecification, resolved, maxRows);
}

protected TabularFrameSource buildAnomalyTabularFrameSource(
        AnomalyScanStatsRequest<FilterDTO> request,
        String datasetKey,
        Specification<E> effectiveSpecification,
        StatsEligibility.ResolvedAnomalyColumns resolved,
        int maxRows
) {
    return buildAnomalyTabularFrameSource(datasetKey, effectiveSpecification, resolved, maxRows);
}

@Nullable
protected AnchorScenarioRevalidator resolveAnchorScenarioRevalidator(
        StochasticSimulationStatsRequest<FilterDTO> request,
        Specification<E> effectiveSpecification
) {
    return resolveAnchorScenarioRevalidator();
}

@Nullable
protected CounterfactualRuleValidator resolveCounterfactualRuleValidator(
        CounterfactualStatsRequest<FilterDTO> request,
        Specification<E> effectiveSpecification
) {
    return resolveCounterfactualRuleValidator();
}
```

#### Call-Site Wiring Inside `AbstractBaseQueryResourceService`

| Caller Method | Contextual Hook Call | Exact Arguments Passed |
|---|---|---|
| `inferenceStats(request)` | `buildInferenceTabularFrameSource(request, contractRequest.datasetKey(), specification, resolved, properties.maxInMemorySampleRows())` | Original validated `request` + scoped `specification` |
| `anomalyScanStats(request)` | `buildAnomalyTabularFrameSource(request, contractRequest.datasetKey(), specification, resolved, properties.maxInMemorySampleRows())` | Original validated `request` + scoped `specification` |
| `stochasticSimulationStats(request)` | `resolveAnchorScenarioRevalidator(request, specification)` | Validated `request` + scoped `specification` (after `resolveSimulationModelPoints`) |
| `submitStochasticSimulationJob(request)` | `resolveAnchorScenarioRevalidator(request, specification)` | Validated `request` + scoped `specification` |
| `counterfactualStats(request)` | `resolveCounterfactualRuleValidator(resolvedRequest, effectiveSpec)` | **`resolvedRequest`** (post-`resolveCounterfactualRequest`) + scoped `effectiveSpec` |
| `submitCounterfactualJob(request)` | `resolveCounterfactualRuleValidator(resolvedRequest, effectiveSpec)` | **`resolvedRequest`** (post-`resolveCounterfactualRequest`) + scoped `effectiveSpec` |

> **Important Ordering Invariant:** In `counterfactualStats` and `submitCounterfactualJob`, `resolveCounterfactualRuleValidator` MUST receive `resolvedRequest` (the enriched request returned by `resolveCounterfactualRequest(request, effectiveSpec)`), not the raw pre-enrichment `request`. That ensures any server-hydrated `baselineValue`, `targetValue`, `asOfDate`, or clamped `mutableLevers` are immediately visible to the rule validator factory.

### 5.2 Solving `getStructuralCapabilities()` Discovery Without a Request

In `AbstractBaseQueryResourceService.getStructuralCapabilities()` (lines 201-210), capability discovery runs at metadata/discovery time when **no HTTP request or `FilterDTO` exists**:

```java
CounterfactualRuleValidator cfValidator = resolveCounterfactualRuleValidator();
boolean counterfactual = properties.enabled()
        && counterfactualSupportMode != null
        && counterfactualSupportMode != StatsSupportMode.DISABLED
        && ((cfOrchestrator != null && cfOrchestrator.isRuleValidatorReady(cfValidator))
                || (intelligenceExecutor != null && cfValidator != null));
```

Meanwhile, `RuleValidatedCounterfactualService.isRuleValidatorReady(perResourceValidator)` returns `perResourceValidator != null || defaultValidator != null || !properties.isRequireRuleValidator()`. If a subclass overrides **only** the new 2-arg `resolveCounterfactualRuleValidator(request, effectiveSpec)` and leaves the 0-arg `resolveCounterfactualRuleValidator()` returning `null`, `getStructuralCapabilities()` would falsely publish `statsCounterfactual = false` whenever `requireRuleValidator = true`!

**Canonical Solution:**
1. Add a `ClassValue<Boolean>` detector (following the `StatsSupportConfig` override-detection pattern using `AopUtils.getTargetClass(getClass())`) checking whether the concrete subclass overrides `resolveCounterfactualRuleValidator(CounterfactualStatsRequest, Specification)`.
2. Introduce a protected capability readiness hook:
   ```java
   protected boolean isCounterfactualRuleValidatorAvailable() {
       return resolveCounterfactualRuleValidator() != null
               || CONTEXTUAL_CF_VALIDATOR_OVERRIDE.get(AopUtils.getTargetClass(getClass()));
   }
   ```
3. In `getStructuralCapabilities()`, compute readiness symmetrically across both orchestrator and direct-executor paths while preserving `RuleValidatedCounterfactualService.isRuleValidatorReady(...)`:
   ```java
   CounterfactualRuleValidator staticValidator = resolveCounterfactualRuleValidator();
   boolean validatorAvailable = isCounterfactualRuleValidatorAvailable();
   boolean counterfactual = properties.enabled()
           && counterfactualSupportMode != null
           && counterfactualSupportMode != StatsSupportMode.DISABLED
           && ((cfOrchestrator != null && (validatorAvailable || cfOrchestrator.isRuleValidatorReady(staticValidator)))
                   || (intelligenceExecutor != null && validatorAvailable));
   ```
   This guarantees:
   - Subclasses overriding only the 2-arg contextual resolver (`validatorAvailable == true`) publish `statsCounterfactual = true`;
   - Hosts with a starter-level `defaultValidator` or `requireRuleValidator = false` still honor `cfOrchestrator.isRuleValidatorReady(staticValidator)`;
   - Hosts disabling counterfactuals via `StatsSupportConfig` (`StatsSupportMode.DISABLED`, already wired in Wave 2) continue to suppress `statsCounterfactual` orthogonally.
4. At actual request execution (`counterfactualStats` / `submitCounterfactualJob`), enforcement remains **strictly fail-closed**: if the contextual `resolveCounterfactualRuleValidator(resolvedRequest, effectiveSpec)` returns `null` and no orchestrator handles it, `AbstractBaseQueryResourceService` throws `IntelligenceExecutionException(INTELLIGENCE_ENGINE_UNAVAILABLE, ...)` as it does today.

### 5.3 Short Read-Only Transaction Boundary, Async Thread-Safety & Persistence Invariants

Inspecting `AbstractBaseQueryResourceService` confirms an important transactional asymmetry today:
- `resolveSimulationModelPoints(request, specification)` (lines 1824, 1913) and `resolveCounterfactualRequest(request, effectiveSpec)` (lines 1969, 2067) already execute inside `executeInShortReadOnlyStatsTx(...)`.
- `resolveAnchorScenarioRevalidator()` (lines 1840, 1929) and `resolveCounterfactualRuleValidator()` (lines 1974, 2080) currently execute **outside** `executeInShortReadOnlyStatsTx(...)`.

To allow hosts to query JPA parameters, statutory tiers, or active rule sets inside contextual resolvers without risking `LazyInitializationException` — while never holding JDBC connections across remote intelligence HTTP calls:
1. **Wrap Contextual Resolvers in Short Read-Only Stats Transactions:**
   - Inside `stochasticSimulationStats` and `submitStochasticSimulationJob`, resolve `resolveAnchorScenarioRevalidator(request, specification)` inside `executeInShortReadOnlyStatsTx(...)` (coalesced with `resolveSimulationModelPoints` or in its own immediate short read-only tx), **before** calling `orchestrator.executeStochasticSimulation(...)` / `executor.executeStochasticSimulation(...)`.
   - Inside `counterfactualStats` and `submitCounterfactualJob`, resolve `resolveCounterfactualRuleValidator(resolvedRequest, effectiveSpec)` inside `executeInShortReadOnlyStatsTx(...)` (right after or coalesced with `resolveCounterfactualRequest`), **before** calling `orchestrator.executeCounterfactualSearch(...)` / `submitCounterfactualJob(...)`.
2. **Async Worker Thread-Safety Contract (`submitStochasticSimulationJob` / `submitCounterfactualJob`):**
   - Verified in `RuleValidatedCounterfactualService.submitSearchAndValidateJob` (lines 145-146): the validator/revalidator instance returned by `resolveCounterfactualRuleValidator(...)` and `resolveAnchorScenarioRevalidator(...)` is captured into the async callback `raw -> validateCandidates(request, raw, effectiveValidator)` and executed later on a background worker thread, off the HTTP request thread and outside any Hibernate `Session`!
   - Therefore, host contextual resolvers **MUST capture immutable value snapshots materialized inside the short read-only transaction** (for example: immutable tier cap DTOs, precompiled rule snapshots, tenant ID, and `asOfDate`) and **MUST NEVER** close over `HttpServletRequest`, Spring `RequestContextHolder`, custom `ThreadLocal`s, or live JPA entities / lazy proxies inside the returned functional interface.
3. **Tenant Scope Preservation (`TabularFrameSource`):**
   - For `buildAnomalyTabularFrameSource` and `buildInferenceTabularFrameSource`, any host overrides executing custom JPA queries MUST compose `effectiveSpecification` (never replace it silently) so `ResourceFilterAccessScope<E>` multi-tenant isolation remains inviolable.

### 5.4 Neutral Domain Example (`payroll` / `workforce`)

Consider a `payroll.budget-simulations` service supporting multi-tier fiscal caps:
- Override `resolveAnchorScenarioRevalidator(request, effectiveSpecification)` to query the active `budget.fiscal-parameters` for `request.filter().getOrganizationId()` as of `request.asOfDate()` inside a short read-only snapshot, then return an immutable `(stochasticReq, anchor) -> exactBigDecimalFormula(tierCap, anchor)` lambda.
- Override `resolveCounterfactualRuleValidator(resolvedRequest, effectiveSpec)` to bind the tenant's active `payroll` rule bundle (`pkg_legacy_rules` / `PraxisRulesEngine` slot parameters) for `resolvedRequest.asOfDate()`.
- Override `buildAnomalyTabularFrameSource(request, datasetKey, effectiveSpec, resolved, maxRows)` to tailor cohort grouping or synthetic entity keys when `request.methods()` includes `BENFORD` or `EMPIRICAL_BAYES_SHRINKAGE` without touching `ThreadLocal`.

---

## 6. Public Contract Impact & Backward Compatibility Checklist

| Surface | Impact | Compatibility Strategy |
|---|---|---|
| `OpenAPI` / HTTP wire / `x-ui` / `@UISchema` | None. | Zero wire schema changes. |
| `BaseResourceQueryService` | None (`getStatsSupportConfig()` untouched). | 100% compatible. |
| `AbstractBaseQueryResourceService` | 4 new `protected` contextual overloads + `isCounterfactualRuleValidatorAvailable()` protected method. | 100% backward-compatible: default bodies delegate to legacy 0-arg / 4-arg methods. |
| `praxis-intelligence-contracts` (`TabularFrameSource`, `AnchorScenarioRevalidator`, `CounterfactualRuleValidator`) | None. | Interfaces remain untouched. |
| `StatsSupportConfig` (Wave 2) | Fully orthogonal; mode resolution continues via `resolveStatsSupportConfig()`. | Cleanly composable. |

---

## 7. Phased Adoption, Migration & Workaround Removal Plan

1. **Phase 1 — Starter Implementation (`praxis-metadata-starter`):**
   - Add the 4 contextual overloads + `ClassValue` override detector + `isCounterfactualRuleValidatorAvailable()`.
   - Update call sites in `inferenceStats`, `anomalyScanStats`, `stochasticSimulationStats`, `submitStochasticSimulationJob`, `counterfactualStats`, `submitCounterfactualJob`, and `getStructuralCapabilities()`.
   - Add Javadoc explaining async snapshot immutability and `effectiveSpecification` retention invariants.
2. **Phase 2 — Reference Host Proofs (`praxis-api-quickstart` & `praxis-workforce-showcase`):**
   - Update `praxis-api-quickstart` simulation/counterfactual/anomaly test resources to use the contextual overloads instead of generic fallback policies.
   - Remove any `ThreadLocal` bridging or zero-context policy fallbacks in consumer hosts.
3. **Phase 3 — Cleanup Consideration (Future Major):**
   - Legacy 0-arg `resolveAnchorScenarioRevalidator()` / `resolveCounterfactualRuleValidator()` and 4-arg `build*TabularFrameSource(...)` remain supported in `8.x` and can be marked `@Deprecated(forRemoval = false)` pointing to the contextual overloads if desired.

---

## 8. Neutral Acceptance Criteria & Focused Verification

1. **Contextual Invocation Tests (`AbstractBaseQueryResourceService` unit suite):**
   - Verify `anomalyScanStats` passes the exact `AnomalyScanStatsRequest` + `effectiveSpecification` to `buildAnomalyTabularFrameSource(request, ...)`.
   - Verify `inferenceStats` passes the exact `InferenceStatsRequest` + `effectiveSpecification` to `buildInferenceTabularFrameSource(request, ...)`.
   - Verify `stochasticSimulationStats` and `submitStochasticSimulationJob` pass `StochasticSimulationStatsRequest` + `effectiveSpecification` to `resolveAnchorScenarioRevalidator(request, ...)`.
   - Verify `counterfactualStats` and `submitCounterfactualJob` pass **`resolvedRequest`** (mutated by `resolveCounterfactualRequest`) + `effectiveSpecification` to `resolveCounterfactualRuleValidator(resolvedRequest, ...)`, and execute inside `executeInShortReadOnlyStatsTx(...)` before any external HTTP call.
2. **Capability & Async Snapshot Safety Tests:**
   - A subclass overriding **only** the 2-arg `resolveCounterfactualRuleValidator(req, spec)` MUST report `statsCounterfactual = true` in `getStructuralCapabilities()`, while honoring `StatsSupportConfig` overrides and failing closed with `INTELLIGENCE_ENGINE_UNAVAILABLE` if `resolveCounterfactualRuleValidator(req, spec)` returns `null` at runtime.
   - Async submission tests confirm `RuleValidatedCounterfactualService.submitSearchAndValidateJob` / `submitStochasticSimulationJob` execute captured immutable validator/revalidator snapshots off the request thread after `executeInShortReadOnlyStatsTx` completes.
3. **Legacy Compatibility & Docs Check:**
   - Existing subclasses overriding only the 0-arg or 4-arg hooks continue working identically without modification; update `praxis-metadata-starter` statistical guides (`STATS-COMPARISON-RFC.md` / SPI docs) and `praxis-api-quickstart` reference examples to showcase the contextual overloads.
4. **Success Metric:** `0` `ThreadLocal` context bridges or generic default statutory policies required by hosts implementing multi-tenant `/stats/*` intelligence SPIs.
