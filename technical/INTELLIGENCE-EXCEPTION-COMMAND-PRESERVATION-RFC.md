# RFC (`PLAT-EVO-A`) — Canonical Preservation of `IntelligenceExecutionException` in `GovernedResourceCommandExecutor`

- **ID:** `PLAT-EVO-A`
- **Status:** `proposed`
- **Date:** `2026-11-30`
- **Canonical Owner:** `praxis-metadata-starter` (`org.praxisplatform.uischema.command`, `org.praxisplatform.uischema.rest.exceptionhandler`)
- **Affected Consumers:** `praxis-intelligence-starter`, `praxis-api-quickstart`, `praxis-workforce-showcase`, `@praxisui/ai`, `@praxisui/dynamic-form`
- **Outcome Class:** `supported-partially` + `platform-gap`
- **Change Classification:** `arquitetural` + `contrato-publico` (Java SPI/runtime boundary; preserves canonical HTTP RFC 7807 error envelopes)

---

## 1. Objective

Preserve typed analytical engine failures (`IntelligenceExecutionException`) across `GovernedResourceCommandExecutor`, `AbstractResourceQueryController`, and `ResourceCommandHttpResponseAdapter` so that governed business commands invoking statistical simulation, counterfactual revalidation, anomaly checks, or privacy suppression guards surface their exact HTTP status, stable `errorCode`, sanitized `detail`, and `correlationId` (`X-Correlation-ID`) rather than collapsing into `500 UNEXPECTED_SANITIZED`.

Related baseline architecture: [GOVERNED-RESOURCE-COMMAND-EXECUTION-RFC.md](GOVERNED-RESOURCE-COMMAND-EXECUTION-RFC.md).

---

## 2. Observed Evidence, Affected Job & Workaround Cost

### 2.1 Affected Job

Enterprise hosts frequently embed analytical validation, stochastic impact simulation, or k-anonymity privacy checks inside governed `@WorkflowAction` commands and versioned item mutations (for example, materializing a draft payroll projection or validating a budget ceiling simulation before committing a workflow transition). When the analytical runtime fails deterministically (`409 DRIFT_CIRCUIT_OPEN`, `422 K_ANONYMITY_SUPPRESSED`, `422 NON_CONVERGENT_OPTIMIZER`, `422 INSUFFICIENT_SAMPLE_SIZE`, `413 PAYLOAD_TOO_LARGE`, `503 INTELLIGENCE_ENGINE_UNAVAILABLE`, `504 JOB_TIMEOUT`), HTTP callers and AI agents require the exact domain-safe `ProblemDetail` semantics to decide whether to abort, widen filters, or inspect drift provenance.

### 2.2 Root Cause Observed in Code

1. **`praxis-metadata-starter/pom.xml`** already declares a non-optional compile dependency on `io.github.codexrodrigues:praxis-intelligence-contracts` (`0.1.0-beta.2`), providing `org.praxisplatform.intelligence.contracts.error.IntelligenceExecutionException` and `IntelligenceErrorCode`.
2. **`org.praxisplatform.uischema.command.GovernedResourceCommandExecutor.execute(ResourceCommandExecutionRequest)`** already preserves canonical typed domain exceptions via an explicit pass-through catch:
   ```java
   } catch (ResourceVersionPreconditionException | PraxisRuleViolationException | CustomFieldValidationException ex) {
       // Preserve the canonical typed failure so GlobalExceptionHandler can materialize its
       // exact status, code, field targets and rule provenance. A generic command outcome
       // would collapse concurrency decisions or erase the five-state rule evaluation.
       throw ex;
   }
   ```
3. However, `IntelligenceExecutionException` (which extends `RuntimeException`) is **not** listed in that pass-through catch. Instead, it falls through to the trailing `catch (RuntimeException ex)` block, which erases `errorCode`, `httpStatus`, `detail`, and `correlationId` and returns `ResourceCommandExecutionResult.unexpected(request, "provider-exception", Map.of("exceptionType", ex.getClass().getSimpleName()))` (`ResourceCommandOutcome.UNEXPECTED_SANITIZED`).
4. **`ResourceCommandHttpResponseAdapter.toResponse(...)`** then converts `UNEXPECTED_SANITIZED` to `HTTP 500 Internal Server Error` with generic message `"Command execution failed."`.
5. By contrast, query-side intelligence endpoints in `AbstractResourceQueryController` (`/stats/inference`, `/stats/anomalies`, `/stats/simulation`, `/stats/counterfactual`) deliberately let `IntelligenceExecutionException` propagate to MVC advice (`IntelligenceExceptionHandler` in `praxis-intelligence-starter` or fallback `GlobalExceptionHandler.handleIntelligenceExecution` in `praxis-metadata-starter`).

### 2.3 Current Workaround & Its Cost

To avoid returning misleading `500` errors on governed commands, host controllers are forced to capture `IntelligenceExecutionException` into a mutable `AtomicReference<IntelligenceExecutionException>` inside the command lambda, convert it to a dummy return value or throw after exiting `executeVersionedItemCommand` / `executeGovernedCommand`, and manually rethrow. That boilerplate:
- leaks across every analytical command controller;
- risks storing incomplete/inconsistent side effects if wrapped inside idempotency receipts without exception rollback;
- diverges between direct-body (`executeVersionedItemCommandDirect`) and wrapped (`executeVersionedItemCommand`) helpers;
- hides internal service-to-service auth failure nuances (`INTERNAL_AUTH_FAILED`) if ad hoc handlers map raw status `401` to the public client.

---

## 3. Native Platform Inventory & Adherence Matrix

| Capability | Current Source in Platform | Adherence |
|---|---|---|
| Canonical analytical exception & wire codes | `org.praxisplatform.intelligence.contracts.error.IntelligenceExecutionException` (`errorCode()`, `correlationId()`, `detail()`) & `IntelligenceErrorCode` (`INVALID_REQUEST(422)`, `INTERNAL_AUTH_FAILED(401)`, `INSUFFICIENT_SAMPLE_SIZE(422)`, `K_ANONYMITY_SUPPRESSED(422)`, `NON_CONVERGENT_OPTIMIZER(422)`, `SINGULAR_MATRIX(422)`, `DRIFT_CIRCUIT_OPEN(409)`, `PAYLOAD_TOO_LARGE(413)`, `INTELLIGENCE_ENGINE_UNAVAILABLE(503)`, `CONTRACT_VERSION_MISMATCH(503)`, `JOB_TIMEOUT(504)`) | `already-supported` |
| Dedicated Servlet MVC advice when `praxis-intelligence-starter` is present | `org.praxisplatform.intelligence.starter.web.IntelligenceExceptionHandler` (`@Order(Ordered.HIGHEST_PRECEDENCE + 100)`) + `IntelligenceProblemDetailMapper` (`application/problem+json`, `ProblemDetail`, `X-Correlation-ID` header) | `already-supported` |
| Fallback MVC advice in `praxis-metadata-starter` | `org.praxisplatform.uischema.rest.exceptionhandler.GlobalExceptionHandler.handleIntelligenceExecution(...)` (`RestApiResponse.failure` + `CustomProblemDetail`, `errorCode`, `correlationId`, `traceId`, `X-Correlation-ID` header) | `already-supported` |
| Typed pass-through pattern in `GovernedResourceCommandExecutor` | Multi-catch pass-through for `ResourceVersionPreconditionException`, `PraxisRuleViolationException`, `CustomFieldValidationException` | `supported-partially` |
| Non-throwing / programmatic command execution boundary | `ResourceCommandExecutionResult`, `ResourceCommandOutcome`, `ResourceCommandMessage`, `ResourceCommandHttpResponseAdapter` (lacks `413`/`504` outcomes and intelligence metadata preservation) | `platform-gap` |
| Public-edge sanitization of `INTERNAL_AUTH_FAILED` | Currently returns `401` verbatim in fallback advice (`GlobalExceptionHandler`) and `IntelligenceProblemDetailMapper` | `platform-gap` |

---

## 4. Evaluated Alternatives & Rejected Options

| Option | Description | Decision & Rationale |
|---|---|---|
| **Option 1 (Rejected)** | Catch `IntelligenceExecutionException` inside `GovernedResourceCommandExecutor` and always convert it to `ResourceCommandOutcome` without rethrowing. | **Rejected for MVC defaults.** Flattening by default breaks `IntelligenceExceptionHandler` (`@Order(HIGHEST_PRECEDENCE + 100)`) and `GlobalExceptionHandler.handleIntelligenceExecution` parity, forces `ResourceCommandHttpResponseAdapter` to lose `ProblemDetail` fields unless duplicated, and prevents `JdbcResourceCommandReceiptStore` from rolling back naturally on Spring `RuntimeException` semantics when desired. |
| **Option 2 (Rejected)** | Keep `AtomicReference` workarounds or controller-level `try/catch` in each consumer host. | **Rejected.** Violates Praxis platform-first governance; duplicates delicate error/transaction handling across every consumer resource. |
| **Option 3 (Accepted — Dual Canonical Path)** | Default typed pass-through in `GovernedResourceCommandExecutor` **plus** an explicit non-throwing capture factory/adapter path for programmatic/async command callers, coupled with edge sanitization for `INTERNAL_AUTH_FAILED`. | **Accepted.** Aligns command flows 1:1 with `/stats/*` query endpoints for MVC callers while giving non-MVC/async callers lossless structured `ResourceCommandExecutionResult` translation. |

---

## 5. Proposed Canonical Architecture & Contracts

### 5.1 Default Typed Pass-Through in `GovernedResourceCommandExecutor`

Update `org.praxisplatform.uischema.command.GovernedResourceCommandExecutor.execute(ResourceCommandExecutionRequest)` to preserve `IntelligenceExecutionException` in the canonical typed pass-through block:

```java
} catch (ResourceVersionPreconditionException
        | PraxisRuleViolationException
        | CustomFieldValidationException
        | IntelligenceExecutionException ex) {
    // Preserve canonical typed failures so Spring MVC exception advice
    // (IntelligenceExceptionHandler or GlobalExceptionHandler) materializes exact
    // HTTP status, errorCode, correlationId, and transactional rollback semantics.
    throw ex;
}
```

#### Behavioral Guarantees of Pass-Through
1. **Controller parity (`AbstractResourceQueryController` & `AbstractCollectionCommandResourceController`):**
   - `executeGovernedCommand(...)`, `executeCollectionCommand(...)`, `executeItemCommand(...)`, `executeVersionedItemCommand(...)`, and `executeVersionedItemCommandDirect(...)` automatically propagate `IntelligenceExecutionException` to Spring MVC advice without `AtomicReference` wrappers.
2. **Idempotency & Transaction Integrity:**
   - Inside `executeVersionedItemCore(...)`, when `resourceCommandIdempotencyStore.execute(...)` wraps the mutation, throwing `IntelligenceExecutionException` aborts the transaction cleanly and **does not** persist a spurious idempotency receipt in `praxis_resource_command_receipts`, allowing safe retry after resolving drift or engine unavailability.
3. **Advice Precedence Unchanged:**
   - Hosts including `praxis-intelligence-starter` continue returning `application/problem+json` `ProblemDetail` via `IntelligenceExceptionHandler` (`type = https://praxisplatform.org/problems/intelligence/<slug>`).
   - Hosts depending solely on `praxis-metadata-starter` continue returning `RestApiResponse.failure` with `CustomProblemDetail` via `GlobalExceptionHandler.handleIntelligenceExecution`.

### 5.2 Public-Edge Security Hardening for `INTERNAL_AUTH_FAILED`

`IntelligenceErrorCode.INTERNAL_AUTH_FAILED` (`httpStatus = 401`) represents a failed authentication handshake between the Java application host and its internal analytical sidecar (e.g., invalid service HMAC or rotated internal secret) — **not** an expired end-user session.

Emitting `HTTP 401` to a browser or `@praxisui/ai` client causes client auth interceptors to falsely invalidate the user's session or trigger a login loop, and raw `detail` strings may expose internal token/header diagnostic hints.

**Canonical Edge Policy (`GlobalExceptionHandler` & `ResourceCommandHttpResponseAdapter`):**
- When materializing `IntelligenceExecutionException` on a public client-facing HTTP boundary with `errorCode == IntelligenceErrorCode.INTERNAL_AUTH_FAILED`:
  - Map public HTTP status to **`503 Service Unavailable`** (rather than `401`);
  - Emit a fixed safe public message (`"Analytical intelligence service is temporarily unavailable."`);
  - Set `code`/`errorCode = "INTELLIGENCE_ENGINE_UNAVAILABLE"` on the public wire payload (while logging the actual `INTERNAL_AUTH_FAILED` code and `correlationId` server-side at `WARN`/`ERROR` level).
- Coordinated follow-up in `praxis-intelligence-starter` (`IntelligenceProblemDetailMapper`): document matching edge sanitization flag or mapping review so both handlers remain symmetric.

### 5.3 Non-Throwing Programmatic Capture, Outcome Mapping & `ResourceCommandHttpResponseAdapter`

Programmatic callers of `GovernedResourceCommandExecutor` (such as background workers, batch loops, or async command orchestrators in `PLAT-EVO-E`) cannot always rely on Spring MVC `@RestControllerAdvice` and require a non-throwing `ResourceCommandExecutionResult` that preserves intelligence semantics without collapsing to `500 UNEXPECTED_SANITIZED`.

#### Proposed Canonical Additions in `org.praxisplatform.uischema.command` & `org.praxisplatform.uischema.rest.failure`

1. **`GovernedResourceCommandExecutor`:**
   Keep `execute(request)` fail-fast (rethrowing typed exceptions to MVC advice as Mode 1: `RETHROW`), and add an explicit non-throwing programmatic capture path (Mode 2: `MAP_TO_OUTCOME`):
   ```java
   public ResourceCommandExecutionResult executeCapturingTypedFailures(ResourceCommandExecutionRequest request)
   ```
   - **Mode 1 (`RETHROW`, default for `execute(...)`):** `GovernedResourceCommandExecutor` rethrows `IntelligenceExecutionException` inside the same multi-catch block as `ResourceVersionPreconditionException | PraxisRuleViolationException | CustomFieldValidationException`. When `praxis-intelligence-starter` is on the classpath, `IntelligenceExceptionHandler` (`@Order(Ordered.HIGHEST_PRECEDENCE + 100)`) renders RFC 7807 `ProblemDetail` (`application/problem+json`, `type = https://praxisplatform.org/problems/intelligence/<slug>`); otherwise `GlobalExceptionHandler.handleIntelligenceExecution` renders `RestApiResponse<Object>` with `CustomProblemDetail`.
   - **Mode 2 (`MAP_TO_OUTCOME`, programmatic capture via `executeCapturingTypedFailures(...)` or `ResourceCommandExecutionResult.fromIntelligenceFailure(...)`):** deterministically maps all 11 `IntelligenceErrorCode`s into explicit command outcomes and sanitized metadata rendered by `ResourceCommandHttpResponseAdapter`:

2. **Canonical Enum Extensions (`ResourceCommandOutcome` & `ResourceOperationFailureKind`):**
   Commit to clean beta contract alignment (no ad hoc metadata-only HTTP status hacks):
   - Add two explicit failure outcomes to `ResourceCommandOutcome`:
     - `PAYLOAD_TOO_LARGE(ResourceCommandErrorCategory.VALIDATION)`
     - `GATEWAY_TIMEOUT(ResourceCommandErrorCategory.UNAVAILABLE)`
   - Add two matching constants to `ResourceOperationFailureKind`:
     - `PAYLOAD_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, ErrorCategory.VALIDATION, "Payload too large", "payload-too-large")` (`413`)
     - `GATEWAY_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, ErrorCategory.SYSTEM, "Gateway timeout", "gateway-timeout")` (`504`)

| `IntelligenceErrorCode` | Native `httpStatus()` | Effective Public Status | `ResourceCommandOutcome` | `ResourceOperationFailureKind` | Safe Public Detail Policy |
|---|---:|---:|---|---|---|
| `DRIFT_CIRCUIT_OPEN` | `409` | `409` | `CONFLICT_DEPENDENCY` | `CONFLICT_DEPENDENCY` | Sanitized `ex.detail()` |
| `K_ANONYMITY_SUPPRESSED` | `422` | `422` | `INVALID_ENTITY` | `INVALID_ENTITY` | Sanitized `ex.detail()` |
| `INSUFFICIENT_SAMPLE_SIZE` | `422` | `422` | `INVALID_ENTITY` | `INVALID_ENTITY` | Sanitized `ex.detail()` |
| `NON_CONVERGENT_OPTIMIZER` | `422` | `422` | `INVALID_ENTITY` | `INVALID_ENTITY` | Sanitized `ex.detail()` |
| `SINGULAR_MATRIX` | `422` | `422` | `INVALID_ENTITY` | `INVALID_ENTITY` | Sanitized `ex.detail()` |
| `INVALID_REQUEST` | `422` | `422` | `INVALID_ENTITY` | `INVALID_ENTITY` | Sanitized `ex.detail()` |
| `PAYLOAD_TOO_LARGE` | `413` | `413` | `PAYLOAD_TOO_LARGE` | `PAYLOAD_TOO_LARGE` | Sanitized `ex.detail()` |
| `INTELLIGENCE_ENGINE_UNAVAILABLE` | `503` | `503` | `UNAVAILABLE` | `UNAVAILABLE` | Fixed safe public message |
| `CONTRACT_VERSION_MISMATCH` | `503` | `503` | `UNAVAILABLE` | `UNAVAILABLE` | Fixed safe public message (edge) |
| `JOB_TIMEOUT` | `504` | `504` | `GATEWAY_TIMEOUT` | `GATEWAY_TIMEOUT` | Fixed safe timeout message (`504`) |
| `INTERNAL_AUTH_FAILED` | `401` | `503` | `UNAVAILABLE` | `UNAVAILABLE` | Fixed safe public message (never `401`) |

3. **Required Updates to `ResourceCommandExecutionResult`, `ResourceCommandHttpResponseAdapter`, and `ResourceCommandEvidenceSanitizer`:**
   - **Fix `UNAVAILABLE` / `GATEWAY_TIMEOUT` hard-wipe guards:** Currently `ResourceCommandExecutionResult.failure(...)` (line 105) replaces messages on `UNAVAILABLE` unconditionally, and `ResourceCommandHttpResponseAdapter.failure(...)` (lines 48-52) zeroes out `commandMessage = null` whenever `outcome == ResourceCommandOutcome.UNAVAILABLE` (discarding `code` and `metadata`). Both guards MUST be updated so that:
     - For `5xx` server-side infrastructure outcomes (`UNAVAILABLE`, `GATEWAY_TIMEOUT`, `UNEXPECTED_SANITIZED`), raw exception/provider message text is still replaced with fixed safe public copy (`"Command is temporarily unavailable."`, `"Command timed out awaiting downstream analytical processing."`, or `"Command execution failed."`);
     - However, allowlisted public structured metadata on `ResourceCommandMessage.metadata()` (`"intelligenceErrorCode"`, `"correlationId"`, `"retryable"`) is **preserved** (never wiped with `commandMessage = null`) when mapping to `CustomProblemDetail`:
       - Set `problem.setCode(resolvedPublicCode)` (where `INTERNAL_AUTH_FAILED` maps to `"INTELLIGENCE_ENGINE_UNAVAILABLE"`, while other codes retain their stable wire name such as `"DRIFT_CIRCUIT_OPEN"` or `"JOB_TIMEOUT"`);
       - Set `problem.setProperty("intelligenceErrorCode", resolvedPublicCode)`, `problem.setProperty("correlationId", correlationId)` (when non-blank), and `problem.setProperty("retryable", retryable)`;
       - Emit HTTP header `X-Correlation-ID: <correlationId>` on the `ResponseEntity` whenever `correlationId` is present;
   - **Evidence sanitizer safety (`ResourceCommandEvidenceSanitizer`):** Audited `DEFAULT_FORBIDDEN_TOKENS` (`authorization`, `cookie`, `package`, `password`, `procedure`, `rowid`, `secret`, `session`, `sql`, `token`) confirms allowlisted keys `"intelligenceErrorCode"`, `"correlationId"`, `"retryable"`, `"httpStatus"` do **not** match any forbidden substring, while raw exception strings or arbitrary evidence keys continue being scrubbed cleanly (`safe evidence` only). Note: map public `"INTERNAL_AUTH_FAILED"` -> `"INTELLIGENCE_ENGINE_UNAVAILABLE"` **before** placing any code into `ResourceCommandMessage.metadata()` / `evidence` so no key/value reveals internal auth failure hints.

### 5.4 Neutral Domain Example (`workforce` / `payroll`)

Consider a `payroll.simulation-runs` resource (`POST /api/payroll/simulation-runs/{id}/actions/promote-projection`) using `executeVersionedItemCommand`:
1. The host action provider verifies the `If-Match` version, loads eligible cohort rows, and runs `anchorScenarioRevalidator` or `counterfactualRuleValidator` via `praxis-intelligence-starter`.
2. If anchor drift exceeds tolerance, the analytical layer throws `new IntelligenceExecutionException(IntelligenceErrorCode.DRIFT_CIRCUIT_OPEN, "Anchor scenario variance exceeded 2.0% threshold.", correlationId)`.
3. With `PLAT-EVO-A`, `GovernedResourceCommandExecutor` rethrows the exception directly; MVC advice emits `HTTP 409 Conflict` with `code = "DRIFT_CIRCUIT_OPEN"`, `errorCode = "DRIFT_CIRCUIT_OPEN"`, `correlationId`, and header `X-Correlation-ID`.
4. Neither `payroll.simulation-runs` controller nor its service needs any `AtomicReference` or local `try/catch` wrapper.

---

## 6. Public Contract Impact & Backward Compatibility Checklist

| Surface | Impact | Compatibility Strategy |
|---|---|---|
| `OpenAPI` & Public Docs/Examples | None on structural paths; update `@WorkflowAction` docs & `praxis-api-quickstart` reference examples to document canonical `409`/`413`/`422`/`503`/`504` responses without `AtomicReference` wrappers. | Non-breaking; improves conformance with documented HTTP responses. |
| `x-ui` / `@UISchema` / `docs/spec/*.schema.json` | None. | Unchanged. |
| `ResourceCommandOutcome` & `ResourceOperationFailureKind` | Add `PAYLOAD_TOO_LARGE` (`413`) and `GATEWAY_TIMEOUT` (`504`). | Clean beta enum alignment across starter switches (`ResourceCommandHttpResponseAdapter`, `RestApiResponse` mappers). |
| `ResourceCommandExecutionResult` & `ResourceCommandHttpResponseAdapter` | Preserve allowlisted `ResourceCommandMessage.metadata()` (`intelligenceErrorCode`, `correlationId`, `retryable`) and `X-Correlation-ID` header on `UNAVAILABLE`/`GATEWAY_TIMEOUT` while keeping raw provider/infra message text masked. | Eliminates silent `commandMessage = null` metadata loss on `503`/`504`. |
| `GovernedResourceCommandExecutor` | Behavioral fix in `execute(...)` (propagates `IntelligenceExecutionException` in Mode 1 `RETHROW` instead of catching as `RuntimeException`); additive `executeCapturingTypedFailures(...)` / `fromIntelligenceFailure(...)` for Mode 2 `MAP_TO_OUTCOME`. | Backward-compatible for hosts expecting RFC 7807 / `CustomProblemDetail` propagation; removes `AtomicReference` workarounds. Programmatic callers opting into `ResourceCommandExecutionResult` use Mode 2 explicitly. |
| `GlobalExceptionHandler` | Maps `IntelligenceErrorCode.INTERNAL_AUTH_FAILED` -> `503` (`INTELLIGENCE_ENGINE_UNAVAILABLE`) at public HTTP edge. | Security hardening; prevents spurious `401` client logouts. |
| `praxis-intelligence-contracts` | No change required (`0.1.0-beta.2` already sufficient). | Consumed as-is. |

---

## 7. Phased Adoption, Migration & Workaround Removal Plan

1. **Phase 1 — Starter Fix (`praxis-metadata-starter`):**
   - Add `IntelligenceExecutionException` to the typed rethrow catch in `GovernedResourceCommandExecutor.execute(...)`.
   - Harden `GlobalExceptionHandler.handleIntelligenceExecution` against `INTERNAL_AUTH_FAILED` public `401` leakage.
   - Add `PAYLOAD_TOO_LARGE` (`413`) and `GATEWAY_TIMEOUT` (`504`) to `ResourceCommandOutcome` and `ResourceOperationFailureKind`.
   - Update `ResourceCommandExecutionResult.failure(...)` and `ResourceCommandHttpResponseAdapter.failure(...)` so `UNAVAILABLE` and `GATEWAY_TIMEOUT` mask raw provider messages while preserving allowlisted `intelligenceErrorCode`, `correlationId`, `retryable`, and `X-Correlation-ID` header.
   - Add `executeCapturingTypedFailures` + unit tests covering `409`, `413`, `422`, `503`, `504`, `INTERNAL_AUTH_FAILED -> 503`, `ResourceCommandEvidenceSanitizer` conformance, and `JdbcResourceCommandReceiptStore` non-persistence on failure.
2. **Phase 2 — Reference Consumers, Docs & Playgrounds (`praxis-api-quickstart`, `praxis-workforce-showcase`, starter guides):**
   - Demonstrate a neutral `@WorkflowAction` command invoking simulated `DRIFT_CIRCUIT_OPEN` / `K_ANONYMITY_SUPPRESSED` in `praxis-api-quickstart` and update starter command guides without `AtomicReference` wrappers.
   - Remove all `AtomicReference<IntelligenceExecutionException>` controller workarounds in downstream enterprise showcases.
3. **Phase 3 — Alignment Check (`praxis-intelligence-starter`):**
   - Verify matching `INTERNAL_AUTH_FAILED` public-edge behavior in `IntelligenceProblemDetailMapper` / `IntelligenceExceptionHandler` while keeping `ProblemDetail` (`application/problem+json`) envelope semantics intact when starter advice is active.

---

## 8. Neutral Acceptance Criteria & Focused Verification

Reproducible entirely inside `praxis-metadata-starter` (no private host dependencies):
1. A MockMvc test controller using both `executeGovernedCommand` and `executeVersionedItemCommand` whose provider throws `IntelligenceExecutionException(DRIFT_CIRCUIT_OPEN, ..., corrId)` MUST return HTTP `409`, `errorCode = "DRIFT_CIRCUIT_OPEN"`, `correlationId = corrId`, and header `X-Correlation-ID: <corrId>`.
2. Same controller throwing `K_ANONYMITY_SUPPRESSED` MUST return HTTP `422`; throwing `PAYLOAD_TOO_LARGE` MUST return HTTP `413`; throwing `JOB_TIMEOUT` MUST return HTTP `504`; throwing `INTELLIGENCE_ENGINE_UNAVAILABLE` MUST return HTTP `503`.
3. Same controller throwing `INTERNAL_AUTH_FAILED` MUST return HTTP `503` (never `401` and without leaking secret/signature detail).
4. When `Idempotency-Key` is supplied on `executeVersionedItemCommand` and the command fails with `IntelligenceExecutionException`, a subsequent request with the same `Idempotency-Key` and payload MUST execute cleanly rather than replaying a failed receipt.
5. `executeCapturingTypedFailures` MUST capture `IntelligenceExecutionException` into a non-successful `ResourceCommandExecutionResult` that `ResourceCommandHttpResponseAdapter.toResponse(...)` translates to exact status `409`/`413`/`422`/`503`/`504` + `X-Correlation-ID`.
6. **Success Metric:** `0` instances of manual `AtomicReference<IntelligenceExecutionException>` or controller-level intelligence try/catch workarounds across `praxis-api-quickstart` and enterprise consumer hosts.
