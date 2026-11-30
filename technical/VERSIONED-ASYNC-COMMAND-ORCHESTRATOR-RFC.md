# RFC (`PLAT-EVO-E`) — `VersionedAsyncCommandOrchestrator`: Optimistic Concurrency & Recoverable Two-Phase Async Execution

- **ID:** `PLAT-EVO-E`
- **Status:** `proposed`
- **Date:** `2026-11-30`
- **Canonical Owner:** `praxis-metadata-starter` (`org.praxisplatform.uischema.command.async`, `org.praxisplatform.uischema.concurrency`, `org.praxisplatform.uischema.controller.base`)
- **Affected Consumers:** `praxis-api-quickstart`, `praxis-workforce-showcase`, `praxis-intelligence-starter`, `@praxisui/core`, `@praxisui/crud`
- **Outcome Class:** `platform-gap`
- **Change Classification:** `arquitetural` + `contrato-publico` (opt-in Java SPI, JDBC schema migration `db/praxis-async-commands.sql`, and `AbstractResourceQueryController` async command helper)

---

## 1. Objective

Provide a canonical, host-neutral `VersionedAsyncCommandOrchestrator` in `praxis-metadata-starter` for long-running resource commands (`If-Match` validation -> conditional atomic CAS claim clearing stale job pointers -> out-of-transaction remote dispatch -> fenced idempotent job-ID commit with lease/TTL -> race-free reconciliation and explicit cancel/recovery transitions).

Related baseline architecture: [GOVERNED-RESOURCE-COMMAND-EXECUTION-RFC.md](GOVERNED-RESOURCE-COMMAND-EXECUTION-RFC.md).

---

## 2. Observed Evidence, Affected Job & Workaround Cost

### 2.1 Affected Job

Corporate workflows frequently execute expensive computations or external system dispatches behind versioned `@WorkflowAction` endpoints (for instance, executing a multi-thousand-scenario stochastic simulation or submitting an external workflow approval job) that can run either synchronously when below a latency/volume threshold (`200 OK`) or asynchronously (`202 Accepted` with `jobId` + polling/reconciliation on `GET /{id}`).

### 2.2 Concurrency & Failure Gaps Observed in Practice

When hosts hand-roll two-phase orchestration around `VersionedCreateUpdateResourceService` or `executeVersionedItemCommand`, 5 recurring bugs appear:
1. **Lost `If-Match` / synchronous race:** `expectedVersion` validated in a controller read helper is not propagated to the conditional update, or synchronous fast-paths skip the `IN_PROGRESS` claim entirely, letting two concurrent requests overwrite each other.
2. **Stale `jobId` collision on re-execution:** Tx1 transitions the domain row to `IN_PROGRESS` **without clearing the previous `externalJobId`**, allowing a concurrent `GET /{id}` poll to reconcile an obsolete finished job onto the newly started execution!
3. **Permanent `IN_PROGRESS` deadlock when Tx2 fails:** If Tx1 commits `IN_PROGRESS`, the external engine accepts the job, and Tx2 fails before persisting `externalJobId`, the domain row remains locked forever because update/delete guards reject `IN_PROGRESS` and no lease/recovery transition exists.
4. **PostgreSQL `25P02` transaction abort on concurrent `Idempotency-Key`:** Attempting an `INSERT` on `(scope, idempotency_key)` inside the outer business transaction aborts the PostgreSQL transaction on unique conflict (`SQLSTATE 25P02`), breaking recovery readback in the same transaction.
5. **Reconciliation race vs new claim:** A read reconciliation (`GET /{id}`) updates the entity without verifying the claiming `fenceEpoch`, risking late state corruption.

### 2.3 Current Workaround & Its Cost

Each enterprise host reimplements custom conditional JPQL `UPDATE`s, manual `REQUIRES_NEW` idempotency blocks, ad hoc `jobId` clearing, and bespoke recovery `@WorkflowAction`s per entity — duplicating fragile distributed-systems invariants across services.

---

## 3. Native Platform Inventory & Adherence Matrix

| Capability | Current Source in `praxis-metadata-starter` | Adherence |
|---|---|---|
| `If-Match` strong ETag parsing, HMAC binding & `ResourceVersionUpdatePrecondition` | `org.praxisplatform.uischema.concurrency.*` (`ResourceVersionEtagService`, `ResourceVersionPreconditions`, `ResourceVersionPreconditionException`) | `already-supported` |
| Synchronous single-tx `Idempotency-Key` receipt store | `ResourceCommandIdempotencyStore`, `JdbcResourceCommandReceiptStore` (`db/praxis-command-receipts.sql`), `ResourceCommandFingerprint` | `supported-partially` (strictly sync, single `READ COMMITTED` tx; no lease/TTL or async polling) |
| `202 Accepted` HTTP response policy | `ResourceCommandResponsePolicy.ACCEPTED_ASYNC` & `ResourceCommandOutcome.ACCEPTED` in `ResourceCommandHttpResponseAdapter` | `supported-partially` (`executeVersionedItemCore` hardcodes `RETURN_COMMAND_RESULT` + `200 OK`) |
| Durable multi-item worker with owner/epoch fencing | `JdbcBulkDurableExecution` (`org.praxisplatform.uischema.bulk`) | `supported-partially` (couples to `praxis_bulk.*`, `BulkProposal`, `BulkCapacityBinding` — unsuitable as general single-item `@WorkflowAction` coordinator) |
| Generalized single/collection versioned 2-phase async command orchestrator | Not present in `praxis-metadata-starter` | `platform-gap` |

---

## 4. Evaluated Alternatives & Rejected Options

| Option | Description | Decision & Rationale |
|---|---|---|
| **Option 1 (Rejected)** | Force all single-item `@WorkflowAction` commands onto `JdbcBulkDurableExecution`. | **Rejected.** `JdbcBulkDurableExecution` requires `BulkProposal`, `BulkCapacityBinding`, ordinal item queues, and `praxis_bulk` lifecycle fences designed for batch collection updates, imposing prohibitive schema/operational weight on a single resource action. |
| **Option 2 (Rejected)** | Extend `JdbcResourceCommandReceiptStore` with mutable pending rows without an explicit state machine or lease/fencing token. | **Rejected.** Mixing terminal immutable receipts with mutable in-flight job claims blurs `25P02` isolation boundaries and lacks `fenceEpoch` / `claimLeaseTtl` recovery. |
| **Option 3 (Accepted)** | Introduce `VersionedAsyncCommandOrchestrator` composing `ResourceVersionUpdatePrecondition` + `ResourceCommandFingerprint` + `GovernedResourceCommandExecutor` over a dedicated `VersionedAsyncCommandStore` SPI (with opt-in `JdbcVersionedAsyncCommandStore` + `db/praxis-async-commands.sql`). | **Accepted.** Cleanly separates versioned 2-phase command choreography, fencing, lease TTLs, and out-of-transaction external dispatch from multi-item bulk workers. |

---

## 5. Proposed Canonical Architecture & Contracts

### 5.1 Execution Lifecycle State Machine (`AsyncCommandExecutionState`)

```mermaid
stateDiagram-v2
    [*] --> SUBMITTING: "Tx1 (single writable READ COMMITTED tx): If-Match CAS + fenceEpoch++ + clear old jobId"
    SUBMITTING --> SUCCEEDED: "Sync fast-path commits inside Tx1"
    SUBMITTING --> RUNNING: "External submit ok -> Tx2a binds externalJobId & executionTtl"
    SUBMITTING --> FAILED_DISPATCH: "External submit failed -> Tx2b compensation releases lock"
    SUBMITTING --> RECONCILIATION_REQUIRED: "claimLeaseTtl expired before Tx2a/Tx2b commit"
    RUNNING --> SUCCEEDED: "Tx3 fenced reconcile (epoch + jobId match)"
    RUNNING --> FAILED_DISPATCH: "External terminal failure"
    RUNNING --> CANCEL_REQUESTED: "Authorized user/admin cancel"
    CANCEL_REQUESTED --> CANCELLED: "External cancel confirmed"
    RUNNING --> RECONCILIATION_REQUIRED: "executionTtl expired"
    RECONCILIATION_REQUIRED --> SUCCEEDED: "Authorized reconcile"
    RECONCILIATION_REQUIRED --> CANCELLED: "Explicit recovery unlock"
```

### 5.2 Five Mandatory Concurrency & Recovery Invariants

1. **Invariant 1 — Single Atomic Tx1 Across Host Entity & Execution Ledger (`PROPAGATION_REQUIRED` + `ISOLATION_READ_COMMITTED`):**
   - Mirroring `JdbcResourceCommandReceiptStore`, Tx1 **MUST execute inside ONE single writable `READ COMMITTED` transaction bound to the exact same `DataSource` and `PlatformTransactionManager`** as the host JPA entity mutation — **never** a nested `REQUIRES_NEW` ledger write separated from the host entity's `@Version` update! (A split transaction would cause split-brain corruption if the ledger claims cleanly while the host entity update rolls back, or vice versa.)
   - Before touching state, Tx1 asserts the transaction is writable (`READ COMMITTED`), verifies a clean joined JPA persistence context (`!session.isDirty()`), acquires `pg_advisory_xact_lock(?)` derived from `scopeHash`, validates caller authorization (`authorize.run()`), and validates `If-Match` via `ResourceVersionUpdatePrecondition<ID>` (`428` if missing, `400` if malformed).
   - Inside this same atomic Tx1, the host's `prepareAndClaim` callback loads and locks/CAS-updates the entity (`expectedVersion` match -> `412 STALE_RESOURCE_VERSION` on mismatch, active state -> `409 EXECUTION_ALREADY_IN_PROGRESS`), increments `@Version` and `fenceEpoch`, **clears any prior `externalJobId` to `null`**, transitions the entity to `SUBMITTING`, and inserts the `praxis_versioned_async_commands` ledger row (`state = SUBMITTING`, `claimLeaseExpiresAt = now + claimLeaseTtl`).
   - If the command uses an inline sync fast-path, `prepareAndClaim` can finish inside Tx1 directly (`state = SUCCEEDED`) under the same CAS protection.
2. **Invariant 2 — External Dispatch Strictly Outside DB Transactions:**
   - The remote submit call (`callbacks.dispatchExternal(...)`) executes **only after Tx1 has committed**, holding ZERO JDBC connections or row locks across network I/O.
3. **Invariant 3 — Fenced Tx2a Job Binding & Tx2b Automatic Compensation:**
   - **Tx2a (Dispatch succeeded):** Upon receiving `externalJobId`, Tx2a executes in its own short writable transaction:
     `WHERE execution_id = :execId AND state = 'SUBMITTING' AND fence_epoch = :epoch`,
     binding `externalJobId`, transitioning to `RUNNING`, and setting `executionExpiresAt = now + executionTtl`.
   - **Tx2b (Dispatch threw failure):** A dedicated short writable transaction compensates atomically (`WHERE execution_id = :execId AND state = 'SUBMITTING' AND fence_epoch = :epoch`), setting `state = FAILED_DISPATCH`, releasing the active execution slot on the host entity, and rethrowing preserved `IntelligenceExecutionException` (`PLAT-EVO-A`).
   - **Tx2a retry + Lease Failsafe:** If Tx2a fails transiently after remote dispatch succeeded, bounded retries run; if still unrecoverable, best-effort `callbacks.cancelExternal(ctx)` + Tx2b marks `FAILED_DISPATCH`; if the JVM dies before Tx2a/Tx2b, `claimLeaseExpiresAt` guarantees deterministic recovery via `cancelOrRecover(...)` (`RECONCILIATION_REQUIRED`).
4. **Invariant 4 — `25P02`-Safe Idempotency Deduplication Inside Tx1:**
   - Within the serialized `pg_advisory_xact_lock(?)` critical section inside Tx1 (no conflicting concurrent `INSERT` causing PostgreSQL `25P02` abort!), lookup `(scope_hash, idempotency_key)` first via `SELECT` (using `INSERT ... ON CONFLICT DO NOTHING` as belt-and-suspenders on JDBC):
     - Same `idempotencyKey` + same `fingerprint` -> returns existing `AsyncCommandDispatchResult` (`202 Accepted` while `SUBMITTING`/`RUNNING`/`CANCEL_REQUESTED`, or terminal replay `200 OK` / original version ETag);
     - Same `idempotencyKey` + different `fingerprint` -> throws `ResourceOperationFailureException(CONFLICT_DUPLICATE, "IDEMPOTENCY_KEY_CONFLICT", ...)` (`409 Conflict`) cleanly without corrupting the Postgres transaction.
5. **Invariant 5 — Scope-Authorized & Epoch-Fenced Reconciliation and Cancel/Recovery (No IDOR):**
   - Both `reconcileIfPending(...)` and `cancelOrRecover(...)` MUST require **`ResourceVersionScope scope`, `String resourceKey`, `ID resourceId`, and `Runnable authorize`**, checking tenant/scope authorization AND asserting `(row.scopeKey, row.resourceKey, row.resourceId)` match before polling/cancelling externally or updating DB state (preventing cross-tenant IDOR on `executionId`).
   - External status polling runs outside DB tx, then Tx3 commits terminal state **only if `fenceEpoch` and `externalJobId` match**.

### 5.3 Canonical Java SPI & Storage Contract (`org.praxisplatform.uischema.command.async`)

```java
package org.praxisplatform.uischema.command.async;

public enum AsyncCommandExecutionState {
    SUBMITTING,
    RUNNING,
    SUCCEEDED,
    FAILED_DISPATCH,
    CANCEL_REQUESTED,
    CANCELLED,
    RECONCILIATION_REQUIRED;

    public boolean isTerminal() {
        return this == SUCCEEDED || this == FAILED_DISPATCH || this == CANCELLED;
    }
}

public record VersionedAsyncCommandRequest<ID, P>(
        ResourceVersionScope scope,
        String resourceKey,
        String resourcePath,
        String commandId,
        ID resourceId,
        String ifMatch,
        @Nullable String idempotencyKey,
        P payload,
        Duration claimLeaseTtl,
        Duration executionTtl
) {}

public record AsyncCommandExecutionSnapshot(
        UUID executionId,
        String scopeKey,
        String resourceKey,
        String resourceId,
        String commandId,
        long fenceEpoch,
        long claimedEntityVersion,
        AsyncCommandExecutionState state,
        @Nullable String externalJobId,
        @Nullable String resultPayloadJson,
        @Nullable String failureCode,
        Instant claimLeaseExpiresAt,
        Instant executionExpiresAt
) {}

public record ClaimCommand(
        UUID executionId,
        String scopeKey,
        String scopeHash,
        String resourceKey,
        String resourceId,
        String commandId,
        @Nullable String idempotencyKey,
        String fingerprint,
        long nextFenceEpoch,
        long claimedEntityVersion,
        Instant claimLeaseExpiresAt,
        boolean completedSynchronously,
        @Nullable String syncResultJson
) {}

public sealed interface ClaimOutcome permits ClaimOutcome.Claimed, ClaimOutcome.Replay, ClaimOutcome.Conflict {
    record Claimed(AsyncCommandExecutionSnapshot snapshot) implements ClaimOutcome {}
    record Replay(AsyncCommandExecutionSnapshot existingSnapshot, boolean active) implements ClaimOutcome {}
    record Conflict(String code, String message) implements ClaimOutcome {}
}

public record AsyncCommandDispatchResult<R>(
        AsyncCommandExecutionSnapshot snapshot,
        boolean acceptedAsync,
        boolean replayed,
        @Nullable R syncResult,
        long currentEntityVersion
) {}

public record AsyncCommandReconcileResult<R>(
        AsyncCommandExecutionSnapshot snapshot,
        boolean transitioned,
        @Nullable R result,
        long currentEntityVersion
) {}

public sealed interface ClaimStepResult<R> permits ClaimStepResult.AsyncClaimed, ClaimStepResult.CompletedSync {
    record AsyncClaimed<R>(ClaimCommand claim) implements ClaimStepResult<R> {}
    record CompletedSync<R>(ClaimCommand claim, R result) implements ClaimStepResult<R> {}
}

public interface VersionedAsyncCommandCallbacks<ID, P, R> {
    /**
     * Runs inside Tx1 under advisory lock AFTER authorization and BEFORE commit.
     * Validates If-Match precondition, transitions entity to SUBMITTING (clearing old externalJobId),
     * and returns either an async claim token or inline sync result.
     */
    ClaimStepResult<R> prepareAndClaim(ID resourceId, P payload, ResourceVersionUpdatePrecondition<ID> precondition, UUID executionId, long fenceEpoch);

    /** Runs OUTSIDE any DB transaction after Tx1 commits (async path only). Returns externalJobId. */
    String dispatchExternal(AsyncCommandExecutionSnapshot claim, P payload);

    /** Optional Tx2b host compensation running in a short writable tx when dispatch/bind fails. */
    void compensateHostOnFailure(ID resourceId, long fenceEpoch, String failureCode);

    /** Optional Tx2a host callback recording bound externalJobId on the entity alongside ledger RUNNING state. */
    default void onExternalJobBound(ID resourceId, long fenceEpoch, String externalJobId) {}

    /** Best-effort external cancel outside DB transaction during Tx2a exhaustion or cancelOrRecover. */
    default void cancelExternal(AsyncCommandExecutionSnapshot snapshot) {}
}

@FunctionalInterface
public interface VersionedAsyncCommandReconciler<ID, R> {
    /** Polls external job status OUTSIDE DB transaction, then reconciles host state inside fenced Tx3. */
    AsyncCommandReconcileResult<R> reconcile(AsyncCommandExecutionSnapshot snapshot);
}

@FunctionalInterface
public interface VersionedAsyncCommandCanceller<ID> {
    /** Performs best-effort external cancel (if needed) and transitions entity cleanly inside fenced tx. */
    AsyncCommandExecutionSnapshot cancelAndUnlock(AsyncCommandExecutionSnapshot snapshot, ResourceVersionUpdatePrecondition<ID> precondition);
}

public interface VersionedAsyncCommandStore {
    /**
     * Must join caller's writable READ COMMITTED transaction (PROPAGATION_REQUIRED) using the SAME
     * DataSource and PlatformTransactionManager as host JPA mutations, holding pg_advisory_xact_lock.
     */
    <R> ClaimOutcome claimInJoinedTx(
            String scopeHash,
            @Nullable String idempotencyKey,
            String fingerprint,
            Runnable authorize,
            Supplier<ClaimCommand> hostClaimAndLedgerCommand
    );

    Optional<AsyncCommandExecutionSnapshot> findById(String scopeKey, String resourceKey, String resourceId, UUID executionId);
    boolean bindExternalJobTx2a(UUID executionId, long fenceEpoch, String externalJobId, Instant nextLease);
    boolean compensateDispatchFailureTx2b(UUID executionId, long fenceEpoch, String failureCode);
    boolean transitionFencedTx3(UUID executionId, long fenceEpoch, AsyncCommandExecutionState targetState,
                                @Nullable String resultPayloadJson, @Nullable String failureCode);
}
```

#### Orchestrator & Controller Integration

```java
public class VersionedAsyncCommandOrchestrator {
    public <ID, P, R> AsyncCommandDispatchResult<R> execute(
            VersionedAsyncCommandRequest<ID, P> request,
            ResourceVersionUpdatePrecondition<ID> precondition,
            Runnable authorize,
            VersionedAsyncCommandCallbacks<ID, P, R> callbacks);

    public <ID, R> AsyncCommandReconcileResult<R> reconcileIfPending(
            ResourceVersionScope scope,
            String resourceKey,
            ID resourceId,
            UUID executionId,
            Runnable authorize,
            VersionedAsyncCommandReconciler<ID, R> reconciler);

    public <ID> AsyncCommandExecutionSnapshot cancelOrRecover(
            ResourceVersionScope scope,
            String resourceKey,
            ID resourceId,
            UUID executionId,
            ResourceVersionUpdatePrecondition<ID> precondition,
            Runnable authorize,
            VersionedAsyncCommandCanceller<ID> canceller);
}
```

- **Opt-in JDBC Persistence (`OpenApiUiSchemaAutoConfiguration`):**
  - Activated via `praxis.command.async.jdbc.enabled=true` (mirroring `praxis.command.receipts.jdbc.enabled`).
  - Validates same `DataSource` / `PlatformTransactionManager` binding at startup identically to `JdbcResourceCommandReceiptStore`.
  - Ships opt-in DDL `src/main/resources/db/praxis-async-commands.sql` (`praxis_versioned_async_commands`, unique index on `(scope_hash, idempotency_key)` where non-null, partial unique index enforcing at most one active execution in `('SUBMITTING','RUNNING','CANCEL_REQUESTED')` per `(scope_key, resource_key, resource_id, command_id)`).
  - Ships `InMemoryVersionedAsyncCommandStore` for fast unit testing.
- **`AbstractResourceQueryController` Protected Helper:**
  - `protected <P, R> ResponseEntity<?> executeVersionedAsyncItemCommand(...)`
  - Returns `200 OK` (with updated `ETag`) when `callbacks` choose sync fast-path (`SUCCEEDED`), or `202 Accepted` (`RestApiResponse.success(receipt, links)` with `self`, `execution`, and `cancel` HATEOAS links + new `ETag`).
  - Integrates seamlessly with `PLAT-EVO-A` (`IntelligenceExecutionException` preservation).

### 5.4 Neutral Domain Example (`payroll.stochastic-scenarios`)

A `payroll.stochastic-scenarios` resource exposes `POST /api/payroll/stochastic-scenarios/{id}/actions/run-simulation` and `POST .../actions/cancel-simulation` plus read-time reconciliation on `GET /{id}`:
- Scenarios with `<= 10_000` iterations complete synchronously under atomic Tx1 claim + inline commit (`200 OK`, updated `ETag`).
- Scenarios with `> 10_000` iterations run atomic Tx1 (transitioning entity to `SUBMITTING`, clearing previous `externalJobId`, bumping `fenceEpoch`), submit the simulation job outside DB tx, bind `externalJobId` in fenced Tx2a (`RUNNING`), and return `202 Accepted`.
- `GET /{id}` calls `orchestrator.reconcileIfPending(scope, resourceKey, id, executionId, authorize, ...)` safely: an unauthorized tenant is blocked by `authorize` + scope match, an obsolete job ID cannot pass the `fenceEpoch` check, and a stuck `SUBMITTING` record past `claimLeaseExpiresAt` can be recovered via `cancelOrRecover(...)`.

---

## 6. Public Contract Impact & Backward Compatibility Checklist

| Surface | Impact | Compatibility Strategy |
|---|---|---|
| Existing `AbstractResourceQueryController` command helpers | None; new `executeVersionedAsyncItemCommand(...)` helper is purely additive. | 100% backward compatible. |
| `JdbcResourceCommandReceiptStore` & `db/praxis-command-receipts.sql` | Unchanged; remains canonical for single-tx sync idempotency. | Non-breaking. |
| Opt-in JDBC DDL `db/praxis-async-commands.sql` | New opt-in table (`praxis.command.async.jdbc.enabled=true`). | Opt-in host migration, matching existing starter policy (never auto-executed without opt-in). |
| OpenAPI / `x-ui` | Controllers declaring `@WorkflowAction` on `run` and `cancel`/`recover` publish standard `200`/`202`/`409`/`412`/`428` + HATEOAS `execution`/`cancel` links. | Compatible with `@praxisui/crud` and `ResourceCommandHttpResponseAdapter`. |

---

## 7. Phased Adoption, Migration & Workaround Removal Plan

1. **Phase 1 — Core Orchestrator & In-Memory/JDBC Stores (`praxis-metadata-starter`):**
   - Implement `org.praxisplatform.uischema.command.async.*`, `db/praxis-async-commands.sql`, auto-configuration (`praxis.command.async.*`), and `AbstractResourceQueryController.executeVersionedAsyncItemCommand`.
2. **Phase 2 — Reference Host Proofs (`praxis-api-quickstart` & `praxis-workforce-showcase`):**
   - Add an async-capable `@WorkflowAction` simulation/batch-computation resource in `praxis-api-quickstart` proving `If-Match`, concurrent claim rejection, `externalJobId` clearing, and lease recovery.
   - Replace bespoke host orchestrator services (`Tx1/Tx2`, manual `25P02` savepoints, manual recovery endpoints) in enterprise showcases.

---

## 8. Neutral Acceptance Criteria & Focused Verification

Reproducible inside `praxis-metadata-starter` (unit + Testcontainers/EmbeddedPostgres):
1. **Concurrent `If-Match` / Sync Race:** Two threads invoking `execute` simultaneously with identical `If-Match` result in 1 success (`200` or `202`) and 1 `412 STALE_RESOURCE_VERSION` / `409 EXECUTION_ALREADY_IN_PROGRESS`.
2. **Obsolete `jobId` Isolation:** Re-executing an item clears prior `externalJobId` in Tx1; invoking `reconcileIfPending` with the old `fenceEpoch` / old `externalJobId` is rejected as a fenced no-op.
3. **Tx2a Failure Compensation, Lease Recovery & Scope Authorization:** Fault injection failing Tx2a after `dispatchExternal()` returns either runs Tx2b (`FAILED_DISPATCH` after `cancelExternal`) or recovers after `claimLeaseTtl` via `cancelOrRecover(...)` — never stranding the resource permanently. Cross-tenant `reconcileIfPending` / `cancelOrRecover` calls with mismatched `scope` or `resourceId` fail closed (`403`/`404`) before external polling.
4. **PostgreSQL `25P02` & Single-Tx Safety:** Concurrent identical `Idempotency-Key` submissions under advisory lock replay cleanly; conflicting `Idempotency-Key` + different payload returns `409 Conflict` without leaving the Postgres transaction aborted (`25P02`), and host entity rollback rolls back the ledger claim in the exact same Tx1. Also update starter async command guides & `praxis-api-quickstart` reference actions.
5. **Success Metric:** `0` custom host-written `If-Match` + `jobId` + lease-recovery orchestrator state machines in new or migrated async `@WorkflowAction` resources.
