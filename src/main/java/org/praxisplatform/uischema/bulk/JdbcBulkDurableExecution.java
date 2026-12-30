package org.praxisplatform.uischema.bulk;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.praxisplatform.uischema.action.ActionCollectionAtomicity;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Protected PostgreSQL kernel for durable SYNC/PER_ITEM execution.
 *
 * <p>The callback is invoked only after a durable attempt marker was committed. Domain work,
 * receipt and the pending-ack barrier share one operational transaction. This class performs no
 * authorization, policy evaluation, operation registration, HTTP projection or background work.</p>
 */
public final class JdbcBulkDurableExecution {
    private static final int MAX_TEXT = 200;
    // B0 bounds both the durable-control and target-row lock waits to one second.
    private static final Duration CONTROL_LOCK_BUDGET = Duration.ofSeconds(1);
    private static final Duration UNIT_BUDGET = Duration.ofSeconds(5);
    private final BulkExecutionInfrastructure infrastructure;
    private final BulkOperationLifecycle lifecycle;
    private final BulkCapacityBinding capacityBinding;

    public JdbcBulkDurableExecution(BulkExecutionInfrastructure infrastructure) {
        this(infrastructure, null);
    }

    public JdbcBulkDurableExecution(BulkExecutionInfrastructure infrastructure, BulkOperationLifecycle lifecycle) {
        this(infrastructure, lifecycle, null);
    }

    /** Trusted composition only; ASYNC admission still requires live lifecycle and capacity checks. */
    public JdbcBulkDurableExecution(BulkExecutionInfrastructure infrastructure, BulkOperationLifecycle lifecycle,
            BulkCapacityBinding capacityBinding) {
        this.infrastructure = Objects.requireNonNull(infrastructure, "infrastructure");
        this.lifecycle = lifecycle;
        this.capacityBinding = capacityBinding;
    }

    /** Protected selector position; hints never authorize ownership or mutation. */
    record WorkerQueueHint(UUID executionId, Instant createdAt) { }

    BulkCapacityBinding workerBindingIdentity() {
        return Objects.requireNonNull(capacityBinding, "Explicit capacity binding is required");
    }

    String workerNamespaceId() {
        return infrastructure.namespace();
    }

    String workerDeploymentId() {
        return infrastructure.deploymentId();
    }

    Optional<WorkerQueueHint> workerNextQueued(WorkerQueueHint after) {
        requireNoAmbientTransaction();
        if (capacityBinding == null || !capacityBinding.deploymentId().equals(infrastructure.deploymentId()))
            throw new BulkDurableExecutionException(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        return workerTransaction(connection -> {
            String position = after == null ? "" : " and (created_at,execution_id) > (?,?)";
            WorkerQueueHint hint;
            try (var statement = connection.prepareStatement("""
                    select execution_id,created_at from praxis_bulk.praxis_bulk_execution
                    where namespace_id=? and execution_mode='ASYNC' and status='QUEUED'
                    """ + position + " order by created_at,execution_id limit 1")) {
                statement.setString(1, infrastructure.namespace());
                if (after != null) {
                    statement.setObject(2, OffsetDateTime.ofInstant(after.createdAt(), ZoneOffset.UTC));
                    statement.setObject(3, after.executionId());
                }
                try (var rows = statement.executeQuery()) {
                    if (!rows.next()) return Optional.empty();
                    hint = new WorkerQueueHint(rows.getObject(1, UUID.class),
                            rows.getObject(2, OffsetDateTime.class).toInstant());
                }
            }
            JdbcBulkCapacityOccupancy.requireBinding(connection, infrastructure, capacityBinding, false);
            return Optional.of(hint);
        });
    }

    BulkFingerprintContext workerContext(UUID executionId) {
        requireNoAmbientTransaction();
        return workerTransaction(connection -> {
            JdbcBulkCapacityOccupancy.requireBinding(connection, infrastructure, capacityBinding, false);
            ExecutionRow execution = row(connection, executionId, false);
            if (!infrastructure.namespace().equals(execution.namespaceId())
                    || !"ASYNC".equals(execution.executionMode()))
                throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
            Evaluation evaluation = loadEvaluation(connection, execution, false);
            validateAsynchronousSubset(evaluation);
            return evaluation.proposal().snapshot().context();
        });
    }

    Optional<UUID> workerAvailableActiveToken() {
        requireNoAmbientTransaction();
        return workerTransaction(connection -> {
            JdbcBulkCapacityOccupancy.requireBinding(connection, infrastructure, capacityBinding, true);
            try (var statement = connection.prepareStatement("""
                    select s.token_id from praxis_bulk.praxis_bulk_capacity_slot s
                    join praxis_bulk.praxis_bulk_capacity_installation i on i.token_id=s.token_id
                    where s.capacity_class='ACTIVE' and s.current_execution_id is null
                    order by i.token_ordinal,s.token_id limit 1
                    """); var rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(rows.getObject(1, UUID.class)) : Optional.empty();
            }
        });
    }

    /** Terminalizes only an expired, certified empty QUEUED prefix; no ACTIVE right is needed. */
    boolean workerExpireQueued(BulkFingerprintContext scope, UUID executionId) {
        requireNoAmbientTransaction(); requireScope(scope);
        return workerTransaction(connection -> {
            ExecutionRow execution = lockLifecycle(connection, scope, executionId);
            JdbcBulkCapacityOccupancy.requireBinding(connection, infrastructure, capacityBinding, false);
            if (execution.status() != BulkDurableExecutionStatus.QUEUED
                    || clock(connection).isBefore(execution.deadlineAt())) return false;
            Evaluation evaluation = loadEvaluation(connection, execution, false);
            validateAsynchronousSubset(evaluation);
            if (execution.ownerEpoch() != 1 || execution.nextOrdinal() != 0
                    || execution.activeAttemptId() != null
                    || !durablePrefixConsistent(connection, execution, evaluation))
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            try (var statement = connection.prepareStatement("""
                    with terminal_clock as materialized (select clock_timestamp() as observed_at)
                    update praxis_bulk.praxis_bulk_execution
                    set status='STOPPED',terminal_reason_code='DEADLINE_EXCEEDED',
                        terminal_at=terminal_clock.observed_at,updated_at=terminal_clock.observed_at
                    from terminal_clock
                    where execution_id=? and namespace_id=? and status='QUEUED' and owner_epoch=1
                      and deadline_at<=terminal_clock.observed_at
                    """)) {
                statement.setObject(1, executionId); statement.setString(2, infrastructure.namespace());
                if (statement.executeUpdate() != 1) throw failure(BulkDurableExecutionException.Reason.FENCED);
            }
            return true;
        });
    }

    /** Old workers cannot use conservative recovery to fence a successor. */
    BulkExecutionRecovery workerRecoverOwned(BulkFingerprintContext scope,
            BulkExecutionReservation reservation, String recoveryOwner) {
        requireNoAmbientTransaction(); requireScope(scope); Objects.requireNonNull(reservation, "reservation");
        String owner = text(recoveryOwner, "recoveryOwner");
        return workerTransaction(connection -> {
            ExecutionRow execution = lockLifecycle(connection, scope, reservation.executionId());
            JdbcBulkCapacityOccupancy.requireBinding(connection, infrastructure, capacityBinding, false);
            if (!"ASYNC".equals(execution.executionMode()) || execution.protocolVersion() != 2
                    || execution.atomicity() != ActionCollectionAtomicity.PER_ITEM
                    || execution.activeTokenId() == null || execution.ownerEpoch() < 2
                    || execution.status() == BulkDurableExecutionStatus.QUEUED)
                throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
            if (!execution.proposalId().equals(reservation.proposalId())
                    || !execution.ownerId().equals(reservation.control().ownerId())
                    || execution.ownerEpoch() != reservation.control().epoch())
                throw failure(BulkDurableExecutionException.Reason.FENCED);
            validateReadOccupancy(connection, execution);
            return recover(connection, scope, execution.executionId(), owner);
        });
    }

    private <T> T workerTransaction(SqlWork<T> work) {
        try { return unitTransaction(work); }
        catch (BulkDurableExecutionException error) { throw error; }
        catch (RuntimeException error) { throw failure(BulkDurableExecutionException.Reason.UNAVAILABLE); }
    }

    public BulkExecutionReservation reserve(BulkFingerprintContext scope, UUID proposalId,
            String idempotencyKey, String ownerId, String structuralRevision, Instant deadline) {
        Instant boundedDeadline = micro(Objects.requireNonNull(deadline, "deadline"));
        return reserve(scope, proposalId, idempotencyKey, ownerId, structuralRevision, () -> boundedDeadline);
    }

    public BulkExecutionReservation reserve(BulkFingerprintContext scope, UUID proposalId,
            String idempotencyKey, String ownerId, String structuralRevision,
            java.util.function.Supplier<Instant> deadlineSupplier) {
        requireNoAmbientTransaction();
        requireScope(scope);
        Objects.requireNonNull(proposalId, "proposalId");
        String key = text(idempotencyKey, "idempotencyKey");
        String owner = text(ownerId, "ownerId");
        String revision = text(structuralRevision, "structuralRevision");
        Objects.requireNonNull(deadlineSupplier, "deadlineSupplier");
        String keyDigest = BulkScopeDigests.idempotencyKeyDigest(key);
        try {
            // A committed reservation is authoritative even after publication is suspended.
            QueryProbe probe = transaction(connection -> probeQueryReservation(connection, scope,
                    proposalId, keyDigest, owner, revision, deadlineSupplier));
            if (probe.explicitWrite() != null)
                return new BulkExecutionReservation(probe.explicitWrite().snapshot(),
                        !probe.explicitWrite().created());
            if (probe.existing().isPresent())
                return new BulkExecutionReservation(probe.existing().orElseThrow(), true);
            BulkOperationLifecycle.ReadyAdmission queryAdmission = null;
            if (probe.query()) {
                if (lifecycle == null) throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
                try {
                    queryAdmission = lifecycle.requireReady(new BulkOperationControlIdentity(
                            scope.namespaceId(), scope.operationRef().operationId()),
                            BulkExecutionMode.SYNC, BulkSelectionMode.QUERY);
                } catch (RuntimeException unavailable) {
                    throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
                }
            }
            BulkOperationLifecycle.ReadyAdmission admission = queryAdmission;
            ReservationWrite write = transaction(connection -> reserve(connection, scope, proposalId,
                    keyDigest, owner, revision, deadlineSupplier, admission));
            return new BulkExecutionReservation(write.snapshot(), !write.created());
        } catch (BulkDurableExecutionException error) {
            throw error;
        } catch (RuntimeException error) {
            // The insert commit may have succeeded. Readback by both unique identities is the
            // only safe resolution; no replacement key or execution is manufactured.
            try {
                Optional<BulkExecutionSnapshot> recovered = transaction(connection -> {
                    Evaluation evaluation = loadEvaluation(connection, scope, proposalId, false);
                    requireSynchronous(evaluation);
                    validateExecutionSubset(evaluation);
                    String expectedBinding = reservationFingerprint(evaluation, revision);
                    return findReservation(connection, scope, proposalId, keyDigest, expectedBinding);
                });
                if (recovered.isPresent()) return new BulkExecutionReservation(recovered.orElseThrow(), true);
            } catch (RuntimeException ignored) { /* safe failure below, without protected cause */ }
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        }
    }

    /**
     * Admits an EXPLICIT/UNIFORM_UPDATE/PER_ITEM proposal to the durable ASYNC queue.
     * Scope, supervisor, revision and deadline are trusted host inputs, not request authority.
     * A matching durable replay precedes READY, active-capacity, expiry and free-slot checks.
     */
    public BulkExecutionReservation enqueue(BulkFingerprintContext scope, UUID proposalId, String idempotencyKey,
            String supervisorId, String structuralRevision, Instant deadline) {
        requireNoAmbientTransaction(); requireScope(scope);
        Objects.requireNonNull(proposalId, "proposalId");
        String keyDigest = BulkScopeDigests.idempotencyKeyDigest(text(idempotencyKey, "idempotencyKey"));
        String revision = text(structuralRevision, "structuralRevision");
        text(supervisorId, "supervisorId"); Objects.requireNonNull(deadline, "deadline");
        Optional<BulkExecutionSnapshot> replay;
        try {
            replay = unitTransaction(connection -> {
                if (tombstoneExists(connection, scope, keyDigest) || purgedProposal(connection, scope, proposalId))
                    throw failure(BulkDurableExecutionException.Reason.RESULT_PURGED);
                Evaluation evaluation = loadEvaluation(connection, scope, proposalId, false);
                validateAsynchronousSubset(evaluation);
                if (!evaluation.proposal().snapshot().context().operationRef().equals(scope.operationRef()))
                    throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
                return findReservation(connection, scope, proposalId, keyDigest,
                        reservationFingerprint(evaluation, revision));
            });
        } catch (BulkDurableExecutionException safe) { throw safe; }
        catch (RuntimeException unsafe) { throw capacityFailure(unsafe); }
        if (replay.isPresent()) return new BulkExecutionReservation(replay.orElseThrow(), true);
        if (lifecycle == null || capacityBinding == null)
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        BulkOperationLifecycle.ReadyAdmission admission;
        try {
            admission = lifecycle.requireReady(new BulkOperationControlIdentity(scope.namespaceId(),
                    scope.operationRef().operationId()), BulkExecutionMode.ASYNC, BulkSelectionMode.EXPLICIT);
        } catch (RuntimeException unavailable) { throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE); }
        return enqueue(scope, proposalId, idempotencyKey, supervisorId, structuralRevision, deadline, null, admission);
    }

    /** Protected enqueue; deliberately unavailable through the public SYNC reservation API. */
    BulkExecutionReservation enqueue(BulkFingerprintContext scope, UUID proposalId, String idempotencyKey,
            String supervisorId, String structuralRevision, Instant deadline, UUID queueTokenId) {
        Objects.requireNonNull(queueTokenId, "queueTokenId");
        return enqueue(scope, proposalId, idempotencyKey, supervisorId, structuralRevision, deadline, queueTokenId, null);
    }

    private BulkExecutionReservation enqueue(BulkFingerprintContext scope, UUID proposalId, String idempotencyKey,
            String supervisorId, String structuralRevision, Instant deadline, UUID queueTokenId,
            BulkOperationLifecycle.ReadyAdmission admission) {
        requireNoAmbientTransaction(); requireScope(scope);
        Objects.requireNonNull(proposalId, "proposalId");
        String keyDigest = BulkScopeDigests.idempotencyKeyDigest(text(idempotencyKey, "idempotencyKey"));
        String owner = text(supervisorId, "supervisorId"); String revision = text(structuralRevision, "structuralRevision");
        Instant bounded = micro(Objects.requireNonNull(deadline, "deadline"));
        try {
        ReservationWrite write = unitTransaction(connection -> {
            if (queueTokenId != null) {
                JdbcBulkCapacityOccupancy.lockMarker(connection);
                JdbcBulkCapacityOccupancy.requireBinding(connection, infrastructure, capacityBinding, false);
            }
            if (tombstoneExists(connection, scope, keyDigest) || purgedProposal(connection, scope, proposalId))
                throw failure(BulkDurableExecutionException.Reason.RESULT_PURGED);
            Evaluation evaluation = loadEvaluation(connection, scope, proposalId, false);
            validateAsynchronousSubset(evaluation);
            String fingerprint = reservationFingerprint(evaluation, revision);
            Optional<BulkExecutionSnapshot> replay = findReservation(connection, scope, proposalId, keyDigest, fingerprint);
            if (replay.isPresent()) return new ReservationWrite(replay.orElseThrow(), false);
            if (queueTokenId == null) {
                JdbcBulkCapacityOccupancy.lockMarker(connection);
                JdbcBulkCapacityOccupancy.requireBinding(connection, infrastructure, capacityBinding, false);
            }
            if (queueTokenId == null && (admission == null || !admission.belongsTo(infrastructure)
                    || !admission.matchesScope(scope) || !admission.matchesScope(evaluation.proposal().snapshot().context())
                    || !admission.matchesCodec(evaluation.proposal().snapshot())
                    || admission.executionMode() != BulkExecutionMode.ASYNC
                    || admission.selectionMode() != BulkSelectionMode.EXPLICIT
                    || !admission.capacityBinding().filter(capacityBinding::equals).isPresent()
                    || !admission.expectation().equals(evaluation.proposal().controlExpectation())
                    || evaluation.snapshot().targets().size() > admission.maxTargets()))
                throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
            JdbcBulkCapacityOccupancy.requireBinding(connection, infrastructure, capacityBinding, true);
            BulkQuotaLedger.lockProposal(connection, infrastructure, evaluation.proposal(), true, false);
            replay = findReservation(connection, scope, proposalId, keyDigest, fingerprint);
            if (replay.isPresent()) return new ReservationWrite(replay.orElseThrow(), false);
            BulkOperationControlExpectation expected = evaluation.proposal().controlExpectation();
            Instant now = clock(connection);
            if (!expected.structuralRevision().equals(revision)) throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
            if (!now.isBefore(evaluation.proposal().expiresAt())) throw failure(BulkDurableExecutionException.Reason.EXPIRED);
            if (!bounded.isAfter(now) || bounded.isAfter(now.plus(Duration.ofMinutes(30))))
                throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
            setDeadlineBudget(connection, bounded);
            UUID selectedQueueToken = queueTokenId == null
                    ? JdbcBulkCapacityOccupancy.availableQueueToken(connection) : queueTokenId;
            JdbcBulkCapacityOccupancy.requireInstallation(connection, selectedQueueToken, "QUEUE");
            UUID executionId = UUID.randomUUID();
            try (var statement = connection.prepareStatement("""
                    insert into praxis_bulk.praxis_bulk_execution
                    (execution_id,proposal_id,namespace_id,subject_id,resource_key,operation_id,
                     idempotency_key_digest,reservation_fingerprint,input_fingerprint,evaluation_fingerprint,
                     structural_revision,control_generation,control_descriptor_fingerprint,owner_id,owner_epoch,
                     status,next_ordinal,target_count,deadline_at,created_at,updated_at,atomicity,protocol_version,
                     execution_mode,queue_token_id)
                    values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,1,'QUEUED',0,?,?,clock_timestamp(),clock_timestamp(),
                           'PER_ITEM',2,'ASYNC',?)
                    """)) {
                statement.setObject(1, executionId); statement.setObject(2, proposalId); bindScope(statement, scope, 3);
                statement.setString(7, keyDigest); statement.setString(8, fingerprint);
                statement.setString(9, evaluation.proposal().snapshot().fingerprint());
                statement.setString(10, evaluation.snapshot().fingerprint()); statement.setString(11, revision);
                statement.setLong(12, expected.generation()); statement.setString(13, expected.descriptorFingerprint());
                statement.setString(14, owner); statement.setInt(15, evaluation.snapshot().targets().size());
                statement.setObject(16, bounded.atOffset(ZoneOffset.UTC)); statement.setObject(17, selectedQueueToken);
                statement.executeUpdate();
            }
            return new ReservationWrite(snapshot(row(connection, executionId, false)), true);
        });
        if (write.created()) {
            BulkDurableWorker.notifyQueued(infrastructure.namespace(), infrastructure.deploymentId());
        }
        return new BulkExecutionReservation(write.snapshot(), !write.created());
        } catch (BulkDurableExecutionException safe) { throw safe; }
        catch (RuntimeException unsafe) {
            try {
                Optional<BulkExecutionSnapshot> recovered = unitTransaction(connection -> {
                    Evaluation evaluation = loadEvaluation(connection, scope, proposalId, false);
                    validateAsynchronousSubset(evaluation);
                    return findReservation(connection, scope, proposalId, keyDigest,
                            reservationFingerprint(evaluation, revision));
                });
                if (recovered.isPresent()) return new BulkExecutionReservation(recovered.orElseThrow(), true);
            } catch (RuntimeException ignored) { /* no protected SQL details escape */ }
            throw capacityFailure(unsafe);
        }
    }

    /** A claim changes ownership only; this method never invokes a callback. */
    Optional<BulkExecutionReservation> claim(BulkFingerprintContext scope, UUID executionId,
            String workerId, UUID activeTokenId) {
        requireNoAmbientTransaction(); requireScope(scope);
        Objects.requireNonNull(executionId, "executionId"); Objects.requireNonNull(activeTokenId, "activeTokenId");
        String worker = text(workerId, "workerId");
        try {
        return unitTransaction(connection -> {
            JdbcBulkCapacityOccupancy.lockMarker(connection);
            JdbcBulkCapacityOccupancy.requireBinding(connection, infrastructure, capacityBinding, true);
            BulkExecutionSnapshot candidate = findScoped(connection, scope, executionId, false)
                    .orElseThrow(() -> failure(BulkDurableExecutionException.Reason.NOT_FOUND));
            Evaluation evaluation = loadEvaluation(connection, scope, candidate.proposalId(), false);
            validateAsynchronousSubset(evaluation);
            if (candidate.status() != BulkDurableExecutionStatus.QUEUED) return Optional.empty();
            JdbcBulkCapacityOccupancy.requireInstallation(connection, activeTokenId, "ACTIVE");
            try (var statement = connection.prepareStatement("select praxis_bulk.claim_capacity_execution(?,?,?,?,?)")) {
                statement.setObject(1, executionId); statement.setString(2, scope.namespaceId());
                statement.setString(3, worker); statement.setObject(4, activeTokenId);
                statement.setLong(5, candidate.control().epoch());
                try (var rows = statement.executeQuery()) {
                    if (!rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                    boolean won = rows.getBoolean(1);
                    if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                    if (!won) return Optional.empty();
                }
            }
            return Optional.of(new BulkExecutionReservation(snapshot(row(connection, executionId, false)), false));
        });
        } catch (BulkDurableExecutionException safe) { throw safe; }
        catch (RuntimeException unsafe) {
            try {
                Optional<BulkExecutionReservation> recovered = unitTransaction(connection -> {
                    ExecutionRow row = row(connection, executionId, false);
                    if (!scope.namespaceId().equals(row.namespaceId()) || !scope.subjectId().equals(row.subjectId())
                            || !scope.resourceKey().equals(row.resourceKey())
                            || !scope.operationRef().operationId().equals(row.operationId()))
                        throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
                    if (!worker.equals(row.ownerId()) || row.ownerEpoch() != 2
                            || !activeTokenId.equals(row.activeTokenId())) return Optional.empty();
                    validateReadOccupancy(connection, row);
                    return Optional.of(new BulkExecutionReservation(snapshot(row), true));
                });
                if (recovered.isPresent()) return recovered;
            } catch (RuntimeException ignored) { /* readback uncertainty is never a new claim */ }
            throw capacityFailure(unsafe);
        }
    }

    private static BulkDurableExecutionException capacityFailure(RuntimeException unsafe) {
        for (Throwable cause = unsafe; cause != null; cause = cause.getCause())
            if (cause instanceof SQLException sql && "53300".equals(sql.getSQLState()))
                return failure(BulkDurableExecutionException.Reason.CAPACITY);
        return failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
    }

    private static boolean purgedProposal(Connection connection, BulkFingerprintContext scope, UUID proposalId)
            throws SQLException {
        try (var statement = connection.prepareStatement("""
                select 1 from praxis_bulk.praxis_bulk_tombstone where proposal_id=? and namespace_id=?
                  and resource_key=? and operation_id=? and authorization_scope_digest_version=?
                  and authorization_scope_digest=?
                """)) {
            statement.setObject(1, proposalId); statement.setString(2, scope.namespaceId());
            statement.setString(3, scope.resourceKey()); statement.setString(4, scope.operationRef().operationId());
            statement.setInt(5, BulkScopeDigests.VERSION);
            statement.setString(6, BulkScopeDigests.authorizationScopeDigest(scope.namespaceId(), scope.subjectId(),
                    scope.resourceKey(), scope.operationRef().operationId()));
            try (var rows = statement.executeQuery()) { return rows.next(); }
        }
    }

    private static void validateAsynchronousSubset(Evaluation evaluation) {
        JsonNode intent = evaluation.proposal().snapshot().intent();
        JsonNode targets = intent.at("/selection/targets");
        if (!"ASYNC".equals(intent.path("executionMode").asText())
                || evaluation.protocolVersion() != 2 || evaluation.proposal().controlExpectation() == null
                || evaluation.proposal().snapshot().mode() != BulkMode.UNIFORM_UPDATE
                || evaluation.proposal().snapshot().context().atomicity() != ActionCollectionAtomicity.PER_ITEM
                || !"EXPLICIT".equals(intent.at("/selection/mode").asText())
                || !targets.isArray() || targets.isEmpty() || targets.size() > 10000
                || targets.size() != evaluation.snapshot().targets().size()
                || !evaluation.snapshot().hasTypedEligibility()
                || evaluation.snapshot().targets().stream().anyMatch(target ->
                    target.eligibility().isEmpty() || !target.eligibility().orElseThrow().isExecutable()))
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
    }

    private void requireCapacityUnit(Connection connection, ExecutionRow execution, Evaluation evaluation)
            throws SQLException {
        if ("ASYNC".equals(evaluation.proposal().snapshot().intent().path("executionMode").asText())) {
            validateAsynchronousSubset(evaluation);
            JdbcBulkCapacityOccupancy.requireActive(connection, infrastructure, capacityBinding,
                    execution.executionId(), execution.ownerEpoch());
        }
    }

    private QueryProbe probeQueryReservation(Connection connection, BulkFingerprintContext scope,
            UUID proposalId, String keyDigest, String owner, String revision,
            java.util.function.Supplier<Instant> deadlineSupplier) throws SQLException {
        Evaluation evaluation = tombstoneAndEvaluation(connection, scope, proposalId, keyDigest);
        if (!"SYNC".equals(evaluation.proposal().snapshot().intent().path("executionMode").asText()))
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        if (!query(evaluation))
            return new QueryProbe(false, Optional.empty(), reserveLoaded(connection, scope,
                    proposalId, keyDigest, owner, revision, deadlineSupplier, null, evaluation));
        String binding = reservationFingerprint(evaluation, revision);
        return new QueryProbe(true, findReservation(connection, scope, proposalId, keyDigest, binding), null);
    }

    private record QueryProbe(boolean query, Optional<BulkExecutionSnapshot> existing,
            ReservationWrite explicitWrite) { }

    private static boolean query(Evaluation evaluation) {
        return "QUERY".equals(evaluation.proposal().snapshot().intent().at("/selection/mode").asText());
    }

    /**
     * Advances a scoped reservation synchronously through fresh, acknowledged units. The host
     * obtains this protected token from {@link #reserve} after resolving the authenticated scope;
     * it is not a public input or an independent subject-authorization boundary. Durable control
     * is reread before even a terminal no-op, and each unit retains its own transaction and fences.
     * A replay, uncertain outcome or non-running state ends this call without dispatching a suffix.
     * No public result is synthesized; authorized readers remain the source of execution results.
     *
     * @param reservation protected reservation obtained from the scoped reserve operation
     * @param admission current per-unit admission in the kernel-owned operational transaction
     * @param mutation domain mutation in the same transaction as its durable receipt
     */
    public void advance(BulkExecutionReservation reservation, BulkUnitAdmissionCallback admission,
            BulkUnitMutationCallback mutation) {
        requireNoAmbientTransaction();
        Objects.requireNonNull(reservation, "reservation");
        Objects.requireNonNull(admission, "admission");
        Objects.requireNonNull(mutation, "mutation");
        final Preparation firstPreparation;
        var preparing = new java.util.concurrent.atomic.AtomicBoolean();
        try {
            firstPreparation = unitTransaction(connection -> {
                var read = preparationRead(connection, reservation.control(), reservation.nextOrdinal(), reservation);
                ExecutionRow execution = read.execution();
                if (terminal(execution.status()) || reservation.nextOrdinal() >= reservation.targetCount()) return null;
                preparing.set(true);
                return prepare(connection, reservation.control(), reservation.nextOrdinal(), read);
            });
        } catch (BulkDurableExecutionException error) {
            throw error;
        } catch (RuntimeException error) {
            throw failure(preparing.get() ? BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED
                    : BulkDurableExecutionException.Reason.UNAVAILABLE);
        }
        if (firstPreparation == null) return;

        int ordinal = reservation.nextOrdinal();
        while (ordinal < reservation.targetCount()) {
            BulkUnitExecutionResult result = ordinal == reservation.nextOrdinal()
                    ? executePreparedUnit(reservation.control(), ordinal, firstPreparation, admission, mutation)
                    : executeUnit(reservation.control(), ordinal, admission, mutation);
            // Includes ACK readback after a later unit in this call: its suffix requires another
            // explicit request, even when the acknowledged durable state is already RUNNING.
            if (result.replayed() || result.status() != BulkDurableExecutionStatus.RUNNING) return;
            if (!result.durableResultPresent() || result.execution().nextOrdinal() != ordinal + 1)
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            ordinal = result.execution().nextOrdinal();
        }
    }

    public BulkUnitExecutionResult executeUnit(BulkExecutionControl control, int expectedOrdinal,
            BulkUnitAdmissionCallback admission, BulkUnitMutationCallback callback) {
        requireNoAmbientTransaction();
        Objects.requireNonNull(control, "control");
        Objects.requireNonNull(admission, "admission");
        Objects.requireNonNull(callback, "callback");
        if (expectedOrdinal < 0) throw new IllegalArgumentException("expectedOrdinal must be nonnegative");

        Preparation preparation;
        try {
            preparation = unitTransaction(connection ->
                    prepare(connection, control, expectedOrdinal, preparationRead(connection, control, expectedOrdinal)));
        } catch (BulkDurableExecutionException error) {
            throw error;
        } catch (RuntimeException error) {
            // No callback has run. A committed marker remains blocking; a rolled-back marker may
            // be prepared again only by an explicit retry of this same ordinal.
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        }

        return executePreparedUnit(control, expectedOrdinal, preparation, admission, callback);
    }

    private BulkUnitExecutionResult executePreparedUnit(BulkExecutionControl control, int expectedOrdinal,
            Preparation preparation, BulkUnitAdmissionCallback admission, BulkUnitMutationCallback callback) {
        if (preparation.receipt() != null) {
            return acknowledgeReceipt(control, expectedOrdinal, preparation.receipt(), true);
        }
        if (preparation.admission() != null) return acknowledgeAdmission(control, preparation.admission(), true);
        if (preparation.stoppedSnapshot() != null)
            return result(control.executionId(), expectedOrdinal, null, BulkItemStatus.NOT_PROCESSED,
                    preparation.stoppedSnapshot().terminalReasonCode(), false, preparation.stoppedSnapshot());

        UnitWrite write;
        try {
            write = unitTransaction(connection ->
                    applyAndReceipt(connection, control, preparation.attempt(), admission, callback));
        } catch (BulkUnitRejectedException rejected) {
            // Only a known target rejection reaches here, after the domain transaction rolled back.
            // A fresh fenced transaction records the rejection; no success receipt is fabricated.
            try {
                write = unitTransaction(connection -> {
                    ApplyPrefix prefix = applyPrefix(connection, control, preparation.attempt());
                    AdmissionRecord recorded = persistAdmission(connection, prefix.execution(), preparation.attempt(),
                            prefix.evidence(), rejected.admission());
                    return new UnitWrite(null, recorded, null, snapshot(row(connection, control.executionId(), false)));
                });
            } catch (RuntimeException error) {
                BulkDurableExecutionException.Reason knownReason = error instanceof BulkDurableExecutionException durable
                        ? durable.reason() : null;
                return resolveFailedUnit(control, preparation.attempt(), knownReason);
            }
        } catch (RuntimeException error) {
            BulkDurableExecutionException.Reason knownReason = error instanceof BulkDurableExecutionException durable
                    ? durable.reason() : null;
            return resolveFailedUnit(control, preparation.attempt(), knownReason);
        }
        if (write.receipt() != null) return acknowledgeReceipt(control, expectedOrdinal, write.receipt(), false);
        if (write.admission() != null) return acknowledgeAdmission(control, write.admission(), false);
        return result(control.executionId(), expectedOrdinal, null, BulkItemStatus.NOT_PROCESSED,
                write.stopReason(), false, write.snapshot());
    }

    /** One set attempt, with one durable header and all child projections in the domain transaction. */
    public BulkAtomicExecutionResult executeAtomic(BulkExecutionControl control,
            BulkAtomicAdmissionCallback admission, BulkAtomicMutationCallback mutation) {
        requireNoAmbientTransaction();
        Objects.requireNonNull(control, "control");
        Objects.requireNonNull(admission, "admission");
        Objects.requireNonNull(mutation, "mutation");
        AtomicPreparation preparation;
        try {
            preparation = unitTransaction(connection -> prepareAtomic(connection, control));
        } catch (BulkDurableExecutionException error) { throw error; }
        catch (RuntimeException error) {
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        }
        if (preparation.header() != null)
            return acknowledgeAtomic(control, preparation.header(), true);
        if (preparation.stopped() != null)
            return new BulkAtomicExecutionResult(preparation.stopped(), true, false);

        AtomicHeader written;
        try {
            written = unitTransaction(connection -> applyAtomic(connection, control,
                    preparation.attempt(), admission, mutation));
        } catch (AtomicAdmissionRejected rejected) {
            return resolveFailedAtomic(control, preparation.attempt(), rejected.reason());
        } catch (CallbackFailure error) {
            return resolveFailedAtomic(control, preparation.attempt(), BulkUnitReasonCode.UNIT_ROLLED_BACK);
        } catch (BulkDurableExecutionException error) {
            if (error.reason() == BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED)
                return resolveFailedAtomic(control, preparation.attempt(), BulkUnitReasonCode.DEADLINE_EXCEEDED);
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        } catch (RuntimeException error) {
            // A SQL/commit failure may have lost its ACK. The receipt must be read before
            // any retry, and absence is not proof that a domain callback did not commit.
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        }
        return acknowledgeAtomic(control, written, false);
    }

    private AtomicHeader atomicHeader(Connection connection, UUID executionId) throws SQLException {
        try (var statement = connection.prepareStatement("""
                select attempt_id,owner_epoch,set_digest,target_count,effect_count,effect_digest,
                       confirmed_at,unit_deadline_at
                  from praxis_bulk.praxis_bulk_atomic_receipt where execution_id=?
                """)) {
            statement.setObject(1, executionId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) return null;
                AtomicHeader header = new AtomicHeader((UUID) rows.getObject(1), rows.getLong(2),
                        rows.getString(3), rows.getInt(4), rows.getInt(5), rows.getString(6),
                        rows.getObject(7, OffsetDateTime.class).toInstant(),
                        rows.getObject(8, OffsetDateTime.class).toInstant());
                if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return header;
            }
        }
    }

    private String atomicSetDigest(Evaluation evaluation) {
        var targets = evaluation.snapshot().targets();
        var digests = new ArrayList<String>(targets.size());
        for (int ordinal = 0; ordinal < targets.size(); ordinal++)
            digests.add(targetDigest(evaluation, ordinal, targets.get(ordinal)));
        return BulkTargetDigest.setOf(evaluation.snapshot().fingerprint(), digests);
    }

    private boolean validAtomicHeader(Connection connection, ExecutionRow execution,
            Evaluation evaluation, AtomicHeader header) throws SQLException {
        if (execution.atomicity() != ActionCollectionAtomicity.ATOMIC || execution.protocolVersion() != 2
                || header.targetCount() != execution.targetCount() || header.ownerEpoch() > execution.ownerEpoch()
                || !header.setDigest().equals(atomicSetDigest(evaluation))
                || !header.confirmedAt().isBefore(header.unitDeadline())
                || !header.confirmedAt().isBefore(execution.deadlineAt())) return false;
        try (var statement = connection.prepareStatement("""
                select exists(select 1 from praxis_bulk.praxis_bulk_item_receipt r
                               where r.execution_id=?)
                    or exists(select 1 from praxis_bulk.praxis_bulk_admission a
                               where a.execution_id=?)
                    or exists(select 1 from praxis_bulk.praxis_bulk_atomic_rejection j
                               where j.execution_id=?)
                    or exists(select 1 from praxis_bulk.praxis_bulk_atomic_effect_ref f
                               join praxis_bulk.praxis_bulk_atomic_item_result i
                                 on i.execution_id=f.execution_id and i.unit_ordinal=f.unit_ordinal
                              where f.execution_id=? and i.outcome='UNCHANGED')
                    or exists(select 1 from praxis_bulk.praxis_bulk_atomic_effect_ref f
                               where f.execution_id=? group by f.unit_ordinal having count(*)>8)
                """)) {
            for (int index = 1; index <= 5; index++) statement.setObject(index, execution.executionId());
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next() || rows.getBoolean(1) || rows.next()) return false;
            }
        }
        int ordinal = 0;
        try (var statement = connection.prepareStatement("""
                select unit_ordinal,target_digest,expected_version,outcome
                  from praxis_bulk.praxis_bulk_atomic_item_result
                 where execution_id=? order by unit_ordinal
                """)) {
            statement.setObject(1, execution.executionId());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    if (ordinal >= execution.targetCount() || rows.getInt(1) != ordinal) return false;
                    var evidence = evaluation.snapshot().targets().get(ordinal);
                    if (!targetDigest(evaluation, ordinal, evidence).equals(rows.getString(2))
                            || !evidence.target().expectedVersion().equals(rows.getString(3))) return false;
                    try { BulkUnitOutcome.valueOf(rows.getString(4)); }
                    catch (RuntimeException invalid) { return false; }
                    ordinal++;
                }
            }
        }
        if (ordinal != execution.targetCount()) return false;
        List<BulkTargetDigest.EffectReference> effects = atomicEffects(connection, execution.executionId());
        if (header.effectCount() != effects.size()
                || !header.effectDigest().equals(BulkTargetDigest.effectsOf(effects))) return false;
        if (execution.status() == BulkDurableExecutionStatus.UNIT_COMMITTED_PENDING_ACK)
            return execution.nextOrdinal() == 0
                    && header.attemptId().equals(execution.activeAttemptId())
                    && header.setDigest().equals(execution.activeSetDigest())
                    && Objects.equals(header.ownerEpoch(), execution.activeAttemptEpoch())
                    && header.unitDeadline().equals(execution.activeUnitDeadline());
        return execution.status() == BulkDurableExecutionStatus.COMPLETED
                && execution.nextOrdinal() == execution.targetCount()
                || execution.status() == BulkDurableExecutionStatus.RECONCILIATION_REQUIRED
                && execution.nextOrdinal() == 0;
    }

    private static List<BulkTargetDigest.EffectReference> atomicEffects(Connection connection,
            UUID executionId) throws SQLException {
        var effects = new ArrayList<BulkTargetDigest.EffectReference>();
        try (var statement = connection.prepareStatement("""
                select unit_ordinal,effect_ref from praxis_bulk.praxis_bulk_atomic_effect_ref
                 where execution_id=? order by unit_ordinal,effect_ref collate "C"
                """)) {
            statement.setObject(1, executionId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    if (effects.size() >= 400)
                        throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                    effects.add(new BulkTargetDigest.EffectReference(rows.getInt(1), rows.getString(2)));
                }
            }
        }
        return effects;
    }

    private BulkAtomicExecutionResult acknowledgeAtomic(BulkExecutionControl control,
            AtomicHeader expected, boolean replayed) {
        try {
            BulkExecutionSnapshot state = unitTransaction(connection -> {
                ExecutionRow execution = lockControl(connection, control);
                Evaluation evaluation = loadEvaluation(connection, execution, false);
                AtomicHeader actual = atomicHeader(connection, execution.executionId());
                if (!Objects.equals(expected, actual) || !validAtomicHeader(connection, execution, evaluation, actual))
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                if (execution.status() == BulkDurableExecutionStatus.UNIT_COMMITTED_PENDING_ACK) {
                    try (var statement = connection.prepareStatement("""
                            update praxis_bulk.praxis_bulk_execution
                               set status='COMPLETED',next_ordinal=target_count,
                                   active_attempt_id=null,active_attempt_ordinal=null,
                                   active_target_digest=null,active_set_digest=null,
                                   active_attempt_epoch=null,active_unit_deadline_at=null,
                                   updated_at=clock_timestamp(),terminal_at=clock_timestamp()
                             where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?
                               and status='UNIT_COMMITTED_PENDING_ACK' and active_attempt_id=?
                            """)) {
                        statement.setObject(1, control.executionId());
                        statement.setString(2, infrastructure.namespace());
                        statement.setString(3, control.ownerId()); statement.setLong(4, control.epoch());
                        statement.setObject(5, expected.attemptId());
                        if (statement.executeUpdate() != 1)
                            throw failure(BulkDurableExecutionException.Reason.FENCED);
                    }
                    execution = row(connection, control.executionId(), false);
                }
                return snapshot(execution);
            });
            return new BulkAtomicExecutionResult(state, replayed, true);
        } catch (RuntimeException uncertain) {
            try {
                return unitTransaction(connection -> {
                    ExecutionRow execution = row(connection, control.executionId(), false);
                    Evaluation evaluation = loadEvaluation(connection, execution, false);
                    AtomicHeader actual = atomicHeader(connection, execution.executionId());
                    if (!Objects.equals(expected, actual)
                            || !validAtomicHeader(connection, execution, evaluation, actual))
                        throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
                    return new BulkAtomicExecutionResult(snapshot(execution), true, true);
                });
            } catch (RuntimeException unreadable) {
                throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
            }
        }
    }

    private BulkAtomicExecutionResult resolveFailedAtomic(BulkExecutionControl control,
            AtomicAttempt attempt, BulkUnitReasonCode reason) {
        try {
            return unitTransaction(connection -> {
                ExecutionRow execution = lockControl(connection, control);
                if (atomicHeader(connection, execution.executionId()) != null)
                    throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
                if (execution.status() != BulkDurableExecutionStatus.UNIT_IN_FLIGHT
                        || !attempt.attemptId().equals(execution.activeAttemptId())
                        || !attempt.setDigest().equals(execution.activeSetDigest())
                        || attempt.epoch() != execution.ownerEpoch())
                    throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
                BulkUnitReasonCode stop = reason == BulkUnitReasonCode.DEADLINE_EXCEEDED
                        ? reason : BulkUnitReasonCode.UNIT_ROLLED_BACK;
                try (var statement = connection.prepareStatement("""
                        insert into praxis_bulk.praxis_bulk_atomic_rejection
                          (execution_id,attempt_id,set_digest,reason_code,recorded_at)
                        values (?,?,?,?,clock_timestamp())
                        """)) {
                    statement.setObject(1, execution.executionId()); statement.setObject(2, attempt.attemptId());
                    statement.setString(3, attempt.setDigest()); statement.setString(4, reason.name());
                    if (statement.executeUpdate() != 1)
                        throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                }
                try (var statement = connection.prepareStatement("""
                        update praxis_bulk.praxis_bulk_execution
                           set status='STOPPED',terminal_reason_code=?,
                               active_attempt_id=null,active_attempt_ordinal=null,
                               active_target_digest=null,active_set_digest=null,
                               active_attempt_epoch=null,active_unit_deadline_at=null,
                               updated_at=clock_timestamp(),terminal_at=clock_timestamp()
                         where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?
                           and status='UNIT_IN_FLIGHT' and active_attempt_id=?
                        """)) {
                    statement.setString(1, stop.name()); statement.setObject(2, execution.executionId());
                    statement.setString(3, infrastructure.namespace()); statement.setString(4, control.ownerId());
                    statement.setLong(5, control.epoch()); statement.setObject(6, attempt.attemptId());
                    if (statement.executeUpdate() != 1)
                        throw failure(BulkDurableExecutionException.Reason.FENCED);
                }
                return new BulkAtomicExecutionResult(snapshot(row(connection, execution.executionId(), false)),
                        false, false);
            });
        } catch (RuntimeException uncertain) {
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        }
    }

    private BulkConsistentExecutionRead inspectAtomic(Connection connection, BulkFingerprintContext scope,
            ExecutionRow execution, Evaluation evaluation) throws SQLException {
        AtomicHeader header = atomicHeader(connection, execution.executionId());
        boolean committed = execution.status() == BulkDurableExecutionStatus.COMPLETED;
        boolean pending = execution.status() == BulkDurableExecutionStatus.UNIT_COMMITTED_PENDING_ACK;
        if ((committed || pending) != (header != null)
                && execution.status() != BulkDurableExecutionStatus.RECONCILIATION_REQUIRED)
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        if (header != null && !validAtomicHeader(connection, execution, evaluation, header))
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        if (header == null && atomicItemCount(connection, execution.executionId()) != 0)
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        if (header == null && !validAtomicAbsence(connection, execution, evaluation))
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        if (committed && execution.nextOrdinal() != execution.targetCount()
                || !committed && execution.nextOrdinal() != 0)
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        validateReadAllocations(connection, scope, execution);
        Instant[] times = executionTimes(connection, execution);
        int confirmed = 0, unchanged = 0;
        if (committed) {
            try (var statement = connection.prepareStatement("""
                    select outcome,count(*) from praxis_bulk.praxis_bulk_atomic_item_result
                     where execution_id=? group by outcome
                    """)) {
                statement.setObject(1, execution.executionId());
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        if ("CONFIRMED".equals(rows.getString(1))) confirmed = rows.getInt(2);
                        else if ("UNCHANGED".equals(rows.getString(1))) unchanged = rows.getInt(2);
                        else throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                    }
                }
            }
            if (confirmed + unchanged != execution.targetCount())
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        }
        int visible = committed ? execution.targetCount() : 0;
        BulkExecutionSnapshot certified = new BulkExecutionSnapshot(execution.executionId(),
                execution.proposalId(), execution.status(), visible, execution.targetCount(),
                visible, 0, execution.deadlineAt(), new BulkExecutionControl(execution.executionId(),
                execution.ownerId(), execution.ownerEpoch()), execution.terminalReasonCode(),
                execution.cancelRequestedAt());
        return new BulkConsistentExecutionRead(BulkConsistentExecutionRead.Kind.LIVE,
                certified, times[0], times[1], times[2], confirmed, unchanged, 0, 0, 0,
                execution.status() == BulkDurableExecutionStatus.RECONCILIATION_REQUIRED
                        ? execution.targetCount() : 0, null);
    }

    private static int atomicItemCount(Connection connection, UUID executionId) throws SQLException {
        try (var statement = connection.prepareStatement("""
                select count(*) from praxis_bulk.praxis_bulk_atomic_item_result where execution_id=?
                """)) {
            statement.setObject(1, executionId);
            try (ResultSet rows = statement.executeQuery()) { rows.next(); return rows.getInt(1); }
        }
    }

    private BulkExecutionSnapshot requestAtomicCancel(Connection connection, ExecutionRow execution,
            Evaluation evaluation) throws SQLException {
        AtomicHeader header = atomicHeader(connection, execution.executionId());
        if (header != null && !validAtomicHeader(connection, execution, evaluation, header))
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        if (execution.status() == BulkDurableExecutionStatus.RUNNING && header == null) {
            try (var statement = connection.prepareStatement("""
                    update praxis_bulk.praxis_bulk_execution
                       set status='STOPPED',terminal_reason_code='CANCELLED_BY_USER',
                           cancel_requested_at=clock_timestamp(),terminal_at=clock_timestamp(),
                           updated_at=clock_timestamp()
                     where execution_id=? and namespace_id=? and owner_epoch=? and status='RUNNING'
                    """)) {
                statement.setObject(1, execution.executionId());
                statement.setString(2, infrastructure.namespace());
                statement.setLong(3, execution.ownerEpoch());
                if (statement.executeUpdate() != 1)
                    throw failure(BulkDurableExecutionException.Reason.FENCED);
            }
        } else {
            try (var statement = connection.prepareStatement("""
                    update praxis_bulk.praxis_bulk_execution
                       set status='RECONCILIATION_REQUIRED',cancel_requested_at=clock_timestamp(),
                           updated_at=clock_timestamp()
                     where execution_id=? and namespace_id=? and owner_epoch=?
                       and status in ('UNIT_IN_FLIGHT','UNIT_COMMITTED_PENDING_ACK','RECONCILIATION_REQUIRED')
                       and cancel_requested_at is null
                    """)) {
                statement.setObject(1, execution.executionId());
                statement.setString(2, infrastructure.namespace());
                statement.setLong(3, execution.ownerEpoch());
                if (statement.executeUpdate() != 1)
                    throw failure(BulkDurableExecutionException.Reason.FENCED);
            }
        }
        return snapshot(row(connection, execution.executionId(), false));
    }

    private BulkExecutionRecovery recoverAtomic(Connection connection, ExecutionRow execution,
            Evaluation evaluation, String owner) throws SQLException {
        AtomicHeader header = atomicHeader(connection, execution.executionId());
        if (header != null && !validAtomicHeader(connection, execution, evaluation, header))
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        if (header == null && atomicItemCount(connection, execution.executionId()) != 0)
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        if (header == null && !validAtomicAbsence(connection, execution, evaluation))
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        if (terminal(execution.status())) return new BulkExecutionRecovery(snapshot(execution));
        if (execution.status() == BulkDurableExecutionStatus.UNIT_IN_FLIGHT
                && execution.activeUnitDeadline() != null
                && clock(connection).isBefore(execution.activeUnitDeadline()))
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        if (execution.status() == BulkDurableExecutionStatus.UNIT_COMMITTED_PENDING_ACK && header == null)
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        long epoch = Math.addExact(execution.ownerEpoch(), 1);
        boolean committed = header != null;
        String status = committed ? "COMPLETED" : "STOPPED";
        String reason = committed ? null : execution.cancelRequestedAt() != null
                ? "CANCELLED_BY_USER" : "RECOVERY_STOPPED";
        try (var statement = connection.prepareStatement("""
                update praxis_bulk.praxis_bulk_execution
                   set owner_id=?,owner_epoch=?,status=?,next_ordinal=?,terminal_reason_code=?,
                       active_attempt_id=null,active_attempt_ordinal=null,
                       active_target_digest=null,active_set_digest=null,
                       active_attempt_epoch=null,active_unit_deadline_at=null,
                       updated_at=clock_timestamp(),terminal_at=clock_timestamp()
                 where execution_id=? and namespace_id=? and owner_epoch=?
                """)) {
            statement.setString(1, owner); statement.setLong(2, epoch); statement.setString(3, status);
            statement.setInt(4, committed ? execution.targetCount() : 0);
            statement.setString(5, reason); statement.setObject(6, execution.executionId());
            statement.setString(7, infrastructure.namespace()); statement.setLong(8, execution.ownerEpoch());
            if (statement.executeUpdate() != 1)
                throw failure(BulkDurableExecutionException.Reason.FENCED);
        }
        return new BulkExecutionRecovery(snapshot(row(connection, execution.executionId(), false)));
    }

    private boolean validAtomicAbsence(Connection connection, ExecutionRow execution,
            Evaluation evaluation) throws SQLException {
        try (var statement = connection.prepareStatement("""
                select attempt_id,set_digest,reason_code
                  from praxis_bulk.praxis_bulk_atomic_rejection where execution_id=?
                """)) {
            statement.setObject(1, execution.executionId());
            try (ResultSet rows = statement.executeQuery()) {
                if (execution.status() != BulkDurableExecutionStatus.STOPPED)
                    return !rows.next();
                if (rows.next()) {
                    if (rows.getObject(1, UUID.class) == null
                            || !atomicSetDigest(evaluation).equals(rows.getString(2))) return false;
                    String reason = rows.getString(3);
                    if (execution.terminalReasonCode() == BulkUnitReasonCode.DEADLINE_EXCEEDED) {
                        if (!"DEADLINE_EXCEEDED".equals(reason)) return false;
                    } else if (execution.terminalReasonCode() != BulkUnitReasonCode.UNIT_ROLLED_BACK
                            || "DEADLINE_EXCEEDED".equals(reason)) return false;
                    if (rows.next()) return false;
                } else if (execution.terminalReasonCode() == BulkUnitReasonCode.UNIT_ROLLED_BACK)
                    return false;
            }
        }
        try (var statement = connection.prepareStatement("""
                select praxis_bulk.atomic_evidence_complete(?,0)
                """)) {
            statement.setObject(1, execution.executionId());
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() && rows.getBoolean(1) && !rows.next();
            }
        }
    }

    private AtomicPreparation prepareAtomic(Connection connection, BulkExecutionControl control)
            throws SQLException {
        ControlLock locked = lockControlSnapshot(connection, control);
        ExecutionRow execution = locked.execution();
        if (execution.atomicity() != ActionCollectionAtomicity.ATOMIC || execution.protocolVersion() != 2)
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        var operation = new org.praxisplatform.uischema.openapi.CanonicalOperationRef(null,
                execution.operationId(), "/protected", "POST");
        BulkFingerprintContext queryScope = new BulkFingerprintContext(execution.namespaceId(), execution.subjectId(),
                execution.resourceKey(), operation, execution.structuralRevision(), execution.atomicity());
        AtomicHeader header;
        Evaluation evaluation;
        Instant preAttemptClock;
        RuntimeException manifestError;
        String prepareSql = String.join(";\n",
                """
                select attempt_id,owner_epoch,set_digest,target_count,effect_count,effect_digest,
                       confirmed_at,unit_deadline_at
                  from praxis_bulk.praxis_bulk_atomic_receipt where execution_id=?
                """,
                """
                select p.created_at, p.expires_at, p.fingerprint, p.payload,
                       p.control_generation, p.control_descriptor_fingerprint, p.control_structural_revision,
                       e.evaluation_fingerprint, e.payload, p.atomicity, p.protocol_version, p.execution_mode
                from praxis_bulk.praxis_bulk_proposal p
                join praxis_bulk.praxis_bulk_evaluation e on e.proposal_id=p.proposal_id
                  and e.input_fingerprint=p.fingerprint
                where p.proposal_id=? and p.namespace_id=? and p.subject_id=?
                  and p.resource_key=? and p.operation_id=?
                """,
                """
                select ordinal, evaluation_fingerprint, wire_identity, wire_identity_digest,
                       expected_version, target_count, target_digest
                  from praxis_bulk.praxis_bulk_target_manifest
                 where proposal_id=? order by ordinal
                """,
                "select clock_timestamp()");
        try (var statement = connection.prepareStatement(prepareSql)) {
            statement.setObject(1, execution.executionId());
            statement.setObject(2, execution.proposalId());
            bindScope(statement, queryScope, 3);
            statement.setObject(7, execution.proposalId());
            var batch = new JdbcBulkUnitBatch(statement);
            header = batch.rows(rows -> {
                if (!rows.next()) return null;
                AtomicHeader h = new AtomicHeader((UUID) rows.getObject(1), rows.getLong(2),
                        rows.getString(3), rows.getInt(4), rows.getInt(5), rows.getString(6),
                        rows.getObject(7, OffsetDateTime.class).toInstant(),
                        rows.getObject(8, OffsetDateTime.class).toInstant());
                if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return h;
            });
            evaluation = requireEvaluation(execution,
                    batch.rows(rows -> evaluation(rows, queryScope, execution.proposalId())));
            RuntimeException[] capturedManifestError = new RuntimeException[1];
            batch.rows(rows -> {
                try {
                    BulkOrdinalManifest.validateRows(rows, evaluation.snapshot());
                } catch (RuntimeException err) {
                    capturedManifestError[0] = err;
                }
                return null;
            });
            manifestError = capturedManifestError[0];
            preAttemptClock = batch.rows(JdbcBulkDurableExecution::singleClock);
            batch.end();
        }
        if (header != null) {
            if (!validAtomicHeader(connection, execution, evaluation, header))
                throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
            return new AtomicPreparation(null, header, null);
        }
        if (execution.status() == BulkDurableExecutionStatus.STOPPED
                && execution.nextOrdinal() == 0) {
            if (atomicItemCount(connection, execution.executionId()) != 0
                    || !validAtomicAbsence(connection, execution, evaluation))
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            return new AtomicPreparation(null, null, snapshot(execution));
        }
        if (execution.status() != BulkDurableExecutionStatus.RUNNING
                || execution.nextOrdinal() != 0 || execution.activeAttemptId() != null)
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        if (execution.cancelRequestedAt() != null)
            return new AtomicPreparation(null, null, finishCancelled(connection, execution));
        validateExecutionSubset(evaluation);
        if (manifestError != null) throw manifestError;
        requireReadyControlFence(locked.control(), execution, evaluation);
        requireCapacityUnit(connection, execution, evaluation);
        if (!preAttemptClock.isBefore(execution.deadlineAt())) {
            try (var statement = connection.prepareStatement("""
                    update praxis_bulk.praxis_bulk_execution
                       set status='STOPPED',terminal_reason_code='DEADLINE_EXCEEDED',
                           terminal_at=clock_timestamp(),updated_at=clock_timestamp()
                     where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?
                       and status='RUNNING' and next_ordinal=0 and atomicity='ATOMIC'
                    """)) {
                statement.setObject(1, execution.executionId());
                statement.setString(2, infrastructure.namespace());
                statement.setString(3, control.ownerId()); statement.setLong(4, control.epoch());
                if (statement.executeUpdate() != 1)
                    throw failure(BulkDurableExecutionException.Reason.FENCED);
            }
            return new AtomicPreparation(null, null,
                    snapshot(row(connection, execution.executionId(), false)));
        }
        String setDigest = atomicSetDigest(evaluation);
        UUID attemptId = UUID.randomUUID();
        AttemptTiming timing;
        try (var statement = connection.prepareStatement("""
                with attempt_clock as (select clock_timestamp() as started_at)
                update praxis_bulk.praxis_bulk_execution e
                set status='UNIT_IN_FLIGHT',active_attempt_id=?,active_set_digest=?,
                    active_attempt_epoch=owner_epoch,
                    active_unit_deadline_at=least(e.deadline_at,
                        attempt_clock.started_at + (? * interval '1 millisecond')),
                    updated_at=attempt_clock.started_at
                from attempt_clock
                where e.execution_id=? and e.namespace_id=? and e.owner_id=? and e.owner_epoch=?
                  and e.atomicity='ATOMIC' and e.protocol_version=2 and e.status='RUNNING'
                  and e.next_ordinal=0 and attempt_clock.started_at<e.deadline_at
                returning e.active_unit_deadline_at, clock_timestamp() as observed_at
                """)) {
            statement.setObject(1, attemptId); statement.setString(2, setDigest);
            statement.setLong(3, UNIT_BUDGET.toMillis()); statement.setObject(4, control.executionId());
            statement.setString(5, infrastructure.namespace()); statement.setString(6, control.ownerId());
            statement.setLong(7, control.epoch());
            timing = readAttemptTiming(statement, execution.deadlineAt(), System::nanoTime);
        }
        return new AtomicPreparation(new AtomicAttempt(attemptId, setDigest, control.epoch(),
                timing.unitDeadline(), timing.monotonicDeadlineNanos()), null, null);
    }

    private AtomicHeader applyAtomic(Connection connection, BulkExecutionControl control,
            AtomicAttempt attempt, BulkAtomicAdmissionCallback admissionCallback,
            BulkAtomicMutationCallback mutationCallback) throws SQLException {
        ControlLock locked = lockControlSnapshot(connection, control);
        ExecutionRow execution = locked.execution();
        if (execution.atomicity() != ActionCollectionAtomicity.ATOMIC
                || execution.status() != BulkDurableExecutionStatus.UNIT_IN_FLIGHT
                || !attempt.attemptId().equals(execution.activeAttemptId())
                || !attempt.setDigest().equals(execution.activeSetDigest())
                || attempt.epoch() != execution.ownerEpoch()
                || !attempt.unitDeadline().equals(execution.activeUnitDeadline()))
            throw failure(BulkDurableExecutionException.Reason.FENCED);
        Evaluation evaluation = loadAtomicApplyPrefix(connection, locked, attempt);
        var units = new ArrayList<BulkExecutionUnit>(execution.targetCount());
        for (int ordinal = 0; ordinal < execution.targetCount(); ordinal++)
            units.add(new BulkExecutionUnit(execution.executionId(), attempt.attemptId(), ordinal,
                    evaluation.snapshot().targets().get(ordinal), evaluation.proposal().snapshot(),
                    evaluation.snapshot().governance(), execution.deadlineAt(), attempt.unitDeadline(),
                    attempt.monotonicDeadlineNanos(), control));
        BulkAtomicExecutionSet set = new BulkAtomicExecutionSet(execution.executionId(),
                attempt.attemptId(), attempt.setDigest(), units, attempt.unitDeadline(),
                attempt.monotonicDeadlineNanos());
        BulkAtomicAdmission admission;
        try { admission = Objects.requireNonNull(admissionCallback.admit(set), "atomic admission"); }
        catch (RuntimeException error) { throw new CallbackFailure(); }
        setDeadlineBudget(connection, min(execution.deadlineAt(), attempt.unitDeadline()));
        if (!admission.admitted()) {
            // Even an admission callback can have dirtied the operational transaction.
            // Abort it first; a separate fenced transaction records only the rejection.
            throw new AtomicAdmissionRejected(admission.rejection());
        }
        BulkAtomicMutationResult result;
        try { result = Objects.requireNonNull(mutationCallback.apply(set), "atomic mutation"); }
        catch (RuntimeException error) { throw new CallbackFailure(); }
        if (result.items().size() != execution.targetCount()) throw new CallbackFailure();
        var declaredEffects = new ArrayList<BulkTargetDigest.EffectReference>();
        for (BulkAtomicMutationResult.Item outcome : result.items())
            for (String reference : outcome.effectReferences())
                declaredEffects.add(new BulkTargetDigest.EffectReference(outcome.ordinal(), reference));
        String effectDigest = BulkTargetDigest.effectsOf(declaredEffects);
        requireAtomicMonotonicBudget(attempt);
        Instant atomicDeadline = min(execution.deadlineAt(), attempt.unitDeadline());
        Instant confirmedAt;
        try (var statement = connection.prepareStatement(DEADLINE_BUDGET_SQL + ";\n" + """
                insert into praxis_bulk.praxis_bulk_atomic_receipt
                  (execution_id,attempt_id,owner_epoch,set_digest,target_count,effect_count,
                   effect_digest,confirmed_at,unit_deadline_at)
                select execution_id,active_attempt_id,owner_epoch,active_set_digest,target_count,?,?,
                       clock_timestamp(),active_unit_deadline_at
                  from praxis_bulk.praxis_bulk_execution
                 where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?
                   and atomicity='ATOMIC' and status='UNIT_IN_FLIGHT' and active_attempt_id=?
                   and clock_timestamp()<deadline_at and clock_timestamp()<active_unit_deadline_at
                returning confirmed_at
                """)) {
            statement.setObject(1, atomicDeadline.atOffset(ZoneOffset.UTC));
            statement.setLong(2, CONTROL_LOCK_BUDGET.toMillis());
            statement.setInt(3, declaredEffects.size()); statement.setString(4, effectDigest);
            statement.setObject(5, execution.executionId()); statement.setString(6, infrastructure.namespace());
            statement.setString(7, control.ownerId()); statement.setLong(8, control.epoch());
            statement.setObject(9, attempt.attemptId());
            var batch = new JdbcBulkUnitBatch(statement);
            batch.rows(rows -> {
                requireRemaining(rows);
                return null;
            });
            confirmedAt = batch.rows(rows -> {
                if (!rows.next()) throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
                Instant value = rows.getObject(1, OffsetDateTime.class).toInstant();
                if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return value;
            });
            batch.end();
        }
        try (var item = connection.prepareStatement("""
                insert into praxis_bulk.praxis_bulk_atomic_item_result
                  (execution_id,unit_ordinal,target_digest,expected_version,outcome)
                values (?,?,?,?,?)
                """); var effect = connection.prepareStatement("""
                insert into praxis_bulk.praxis_bulk_atomic_effect_ref
                  (execution_id,unit_ordinal,effect_ref) values (?,?,?)
                """)) {
            boolean hasEffects = false;
            for (int ordinal = 0; ordinal < execution.targetCount(); ordinal++) {
                requireAtomicMonotonicBudget(attempt);
                BulkAtomicMutationResult.Item outcome = result.items().get(ordinal);
                var target = evaluation.snapshot().targets().get(ordinal).target();
                item.setObject(1, execution.executionId()); item.setInt(2, ordinal);
                item.setString(3, targetDigest(evaluation, ordinal,
                        evaluation.snapshot().targets().get(ordinal)));
                item.setString(4, target.expectedVersion()); item.setString(5, outcome.outcome().name());
                item.addBatch();
                for (String reference : outcome.effectReferences()) {
                    requireAtomicMonotonicBudget(attempt);
                    effect.setObject(1, execution.executionId()); effect.setInt(2, ordinal);
                    effect.setString(3, reference);
                    effect.addBatch();
                    hasEffects = true;
                }
            }
            for (int count : item.executeBatch()) {
                if (count != 1) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            }
            if (hasEffects) {
                for (int count : effect.executeBatch()) {
                    if (count != 1) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                }
            }
        }
        requireAtomicMonotonicBudget(attempt);
        Instant postTransitionClock;
        try (var statement = connection.prepareStatement(DEADLINE_BUDGET_SQL + ";\n" + """
                update praxis_bulk.praxis_bulk_execution
                   set status='UNIT_COMMITTED_PENDING_ACK',updated_at=clock_timestamp()
                 where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?
                   and status='UNIT_IN_FLIGHT' and active_attempt_id=?
                   and clock_timestamp()<deadline_at and clock_timestamp()<active_unit_deadline_at;
                select clock_timestamp()
                """)) {
            statement.setObject(1, atomicDeadline.atOffset(ZoneOffset.UTC));
            statement.setLong(2, CONTROL_LOCK_BUDGET.toMillis());
            statement.setObject(3, execution.executionId()); statement.setString(4, infrastructure.namespace());
            statement.setString(5, control.ownerId()); statement.setLong(6, control.epoch());
            statement.setObject(7, attempt.attemptId());
            var batch = new JdbcBulkUnitBatch(statement);
            batch.rows(rows -> {
                requireRemaining(rows);
                return null;
            });
            if (batch.updated() != 1) throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
            postTransitionClock = batch.rows(rows -> {
                if (!rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                var observed = rows.getObject(1, OffsetDateTime.class);
                if (observed == null || rows.wasNull() || rows.next())
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return observed.toInstant();
            });
            batch.end();
        }
        // A slow transition trigger cannot make an over-budget set appear committed.
        requireAtomicMonotonicBudget(attempt);
        if (!postTransitionClock.isBefore(atomicDeadline))
            throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
        return new AtomicHeader(attempt.attemptId(), attempt.epoch(), attempt.setDigest(),
                execution.targetCount(), declaredEffects.size(), effectDigest,
                confirmedAt, attempt.unitDeadline());
    }

    /**
     * Finds an existing reservation without admitting a new execution. The host must resolve
     * and authorize the scope before calling, and authorize any subsequent result projection.
     * This preserves proposal-or-key replay identity and the stored execution mode even when
     * current publication or capacity no longer permits new admission. It does not renew a
     * deadline, acquire capacity, or validate current executability. An evaluated proposal with
     * no reservation returns empty; an unknown proposal remains NOT_FOUND.
     *
     * <p>The existing reservation query takes row locks in a kernel-owned transaction; this
     * method is not a SQL READ ONLY API. No reservation or operational state is written.</p>
     */
    public Optional<BulkExecutionSnapshot> findReservation(BulkFingerprintContext scope, UUID proposalId,
            String idempotencyKey, String structuralRevision) {
        requireNoAmbientTransaction();
        requireScope(scope);
        Objects.requireNonNull(proposalId, "proposalId");
        String keyDigest = BulkScopeDigests.idempotencyKeyDigest(text(idempotencyKey, "idempotencyKey"));
        String revision = text(structuralRevision, "structuralRevision");
        try {
            return transaction(connection -> {
                if (tombstoneExists(connection, scope, keyDigest) || purgedProposal(connection, scope, proposalId))
                    throw failure(BulkDurableExecutionException.Reason.RESULT_PURGED);
                Evaluation evaluation = loadEvaluation(connection, scope, proposalId, false);
                return findReservation(connection, scope, proposalId, keyDigest,
                        reservationFingerprint(evaluation, revision));
            });
        } catch (BulkDurableExecutionException error) {
            throw error;
        } catch (RuntimeException error) {
            throw failure(BulkDurableExecutionException.Reason.UNAVAILABLE);
        }
    }

    public Optional<BulkExecutionSnapshot> find(BulkFingerprintContext scope, UUID executionId) {
        requireNoAmbientTransaction();
        requireScope(scope);
        Objects.requireNonNull(executionId, "executionId");
        try {
            return transaction(connection -> findScoped(connection, scope, executionId, false));
        } catch (BulkDurableExecutionException error) {
            throw error;
        } catch (RuntimeException error) {
            throw failure(BulkDurableExecutionException.Reason.UNAVAILABLE);
        }
    }

    /** Internal RS3 foundation; the host must authorize before any future public projection. */
    BulkConsistentExecutionRead inspectConsistent(BulkFingerprintContext scope, UUID executionId) {
        requireNoAmbientTransaction();
        requireScope(scope);
        Objects.requireNonNull(executionId, "executionId");
        try {
            return infrastructure.withConsistentRead(connection -> inspectConsistent(connection, scope, executionId));
        } catch (BulkDurableExecutionException error) {
            throw error;
        } catch (RuntimeException error) {
            throw failure(BulkDurableExecutionException.Reason.UNAVAILABLE);
        }
    }

    /** Internal summary only; the host must authorize before deriving a response. */
    BulkExecutionSummary summarizeConsistent(BulkFingerprintContext scope, UUID executionId) {
        return BulkExecutionSummary.from(inspectConsistent(scope, executionId));
    }

    BulkConsistentExecutionRead inspectConsistent(Connection connection, BulkFingerprintContext scope,
            UUID executionId) throws SQLException {
        return inspectConsistent(connection, scope, executionId, null);
    }

    BulkConsistentExecutionRead inspectConsistent(Connection connection, BulkFingerprintContext scope,
            UUID executionId, BulkEvaluationSnapshot verifiedEvaluation) throws SQLException {
        Optional<ExecutionRow> scoped = findScopedRow(connection, scope, executionId, false);
        if (scoped.isEmpty()) {
            String tombstone = scopedTombstone(connection, scope, executionId);
            return tombstone == null
                    ? BulkConsistentExecutionRead.absent() : BulkConsistentExecutionRead.tombstone(tombstone);
        }
        String tombstone = verifiedEvaluation != null ? null : scopedTombstone(connection, scope, executionId);
        if (tombstone != null) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        ExecutionRow execution = scoped.orElseThrow();
        if (!scope.namespaceId().equals(execution.namespaceId())
                || !scope.subjectId().equals(execution.subjectId())
                || !scope.resourceKey().equals(execution.resourceKey())
                || !scope.operationRef().operationId().equals(execution.operationId()))
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        Evaluation evaluation = verifiedEvaluation != null
                ? requireEvaluation(execution, new Evaluation(
                        verifiedEvaluation.proposal(), verifiedEvaluation, execution.protocolVersion()))
                : loadEvaluation(connection, execution, false);
        if (evaluation.snapshot().targets().size() != execution.targetCount())
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        try {
            validateExecutionSubset(evaluation);
        } catch (RuntimeException invalid) {
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        }
        if (execution.atomicity() == ActionCollectionAtomicity.ATOMIC) {
            try {
                BulkOrdinalManifest.validateOne(connection, evaluation.snapshot());
            } catch (RuntimeException invalid) {
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            }
            return inspectAtomic(connection, scope, execution, evaluation);
        }
        List<Receipt> receipts;
        List<AdmissionRecord> admissions;
        if (verifiedEvaluation != null) {
            ReadInspectionBatch batched = readInspectionBatch(connection, scope, execution, evaluation);
            receipts = batched.receipts();
            admissions = batched.admissions();
        } else {
            try {
                BulkOrdinalManifest.validateOne(connection, evaluation.snapshot());
            } catch (RuntimeException invalid) {
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            }
            receipts = receipts(connection, executionId);
            admissions = admissions(connection, executionId);
        }
        if (receipts.size() != execution.receiptCount()
                || admissions.size() != execution.admissionCount()
                || !readEvidenceConsistent(receipts, admissions, execution, evaluation))
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        validateReadState(execution, evaluation, receipts, admissions);
        if (verifiedEvaluation == null) validateReadAllocations(connection, scope, execution);
        Instant[] times = executionTimes(connection, execution);
        int confirmed = 0, unchanged = 0, denied = 0, invalid = 0, conflict = 0;
        boolean reconciling = execution.status() == BulkDurableExecutionStatus.RECONCILIATION_REQUIRED;
        int certifiedReceipts = 0, certifiedAdmissions = 0;
        for (Receipt receipt : receipts) {
            // A durable receipt awaiting ACK is not yet part of the certified prefix either.
            if (receipt.ordinal() >= execution.nextOrdinal()) continue;
            certifiedReceipts++;
            if (receipt.outcome() == BulkUnitOutcome.CONFIRMED) confirmed++;
            else unchanged++;
        }
        for (AdmissionRecord admission : admissions) {
            if (admission.ordinal() >= execution.nextOrdinal()) continue;
            certifiedAdmissions++;
            switch (admission.status()) {
                case DENIED -> denied++;
                case INVALID -> invalid++;
                case CONFLICT -> conflict++;
                default -> throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            }
        }
        BulkExecutionSnapshot certified = new BulkExecutionSnapshot(execution.executionId(),
                execution.proposalId(), execution.status(), execution.nextOrdinal(), execution.targetCount(),
                certifiedReceipts, certifiedAdmissions, execution.deadlineAt(),
                new BulkExecutionControl(execution.executionId(), execution.ownerId(), execution.ownerEpoch()),
                execution.terminalReasonCode(), execution.cancelRequestedAt());
        return new BulkConsistentExecutionRead(BulkConsistentExecutionRead.Kind.LIVE,
                certified, times[0], times[1], times[2],
                confirmed, unchanged, denied, invalid, conflict,
                reconciling ? execution.targetCount() - execution.nextOrdinal() : 0, null);
    }

    /** Same-snapshot RS3 projection for an authorized compositor that owns the connection boundary. */
    BulkExecutionSummary summarizeConsistent(Connection connection, BulkFingerprintContext scope,
            UUID executionId) throws SQLException {
        return summarizeConsistent(connection, scope, executionId, null);
    }

    /** Same-snapshot RS3 projection reusing already-verified protected evaluation evidence. */
    BulkExecutionSummary summarizeConsistent(Connection connection, BulkFingerprintContext scope,
            UUID executionId, BulkEvaluationSnapshot verifiedEvaluation) throws SQLException {
        requireScope(scope);
        Objects.requireNonNull(executionId, "executionId");
        return BulkExecutionSummary.from(inspectConsistent(connection, scope, executionId, verifiedEvaluation));
    }

    /**
     * Admits one durable, idempotent cancellation request after host authorization.
     * It never invokes a domain callback or treats a lock timeout as evidence of rollback.
     */
    public BulkExecutionSnapshot requestCancel(BulkFingerprintContext scope, UUID executionId) {
        requireNoAmbientTransaction();
        requireScope(scope);
        Objects.requireNonNull(executionId, "executionId");
        try {
            return unitTransaction(connection -> requestCancel(connection, scope, executionId));
        } catch (BulkDurableExecutionException error) {
            throw error;
        } catch (RuntimeException error) {
            // The request commit may have succeeded. A later scoped retry resolves it without
            // manufacturing a successful acknowledgement from an uncertain transaction.
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        }
    }

    public BulkExecutionRecovery recover(BulkFingerprintContext scope, UUID executionId,
            String recoveryOwner) {
        requireNoAmbientTransaction();
        requireScope(scope);
        Objects.requireNonNull(executionId, "executionId");
        String owner = text(recoveryOwner, "recoveryOwner");
        try {
            return unitTransaction(connection -> recover(connection, scope, executionId, owner));
        } catch (BulkDurableExecutionException error) {
            throw error;
        } catch (RuntimeException error) {
            throw failure(BulkDurableExecutionException.Reason.UNAVAILABLE);
        }
    }

    private BulkExecutionSnapshot requestCancel(Connection connection, BulkFingerprintContext scope,
            UUID executionId) throws SQLException {
        ExecutionRow execution = lockLifecycle(connection, scope, executionId);
        if (terminal(execution.status()) || execution.cancelRequestedAt() != null)
            return snapshot(execution);
        Evaluation evaluation = loadEvaluation(connection, execution, false);
        if (execution.atomicity() == ActionCollectionAtomicity.ATOMIC)
            return requestAtomicCancel(connection, execution, evaluation);
        boolean prefixConsistent = durablePrefixConsistent(connection, execution, evaluation);
        if ((execution.status() == BulkDurableExecutionStatus.RUNNING
                || execution.status() == BulkDurableExecutionStatus.QUEUED)
                && prefixConsistent) {
            try (var statement = connection.prepareStatement("""
                    with terminal_clock as materialized (select clock_timestamp() as observed_at)
                    update praxis_bulk.praxis_bulk_execution
                    set cancel_requested_at=terminal_clock.observed_at, status='STOPPED',
                        terminal_reason_code='CANCELLED_BY_USER', terminal_at=terminal_clock.observed_at,
                        updated_at=terminal_clock.observed_at
                    from terminal_clock
                    where execution_id=? and namespace_id=? and status in ('RUNNING','QUEUED')
                      and cancel_requested_at is null and owner_epoch=?
                    """)) {
                statement.setObject(1, executionId);
                statement.setString(2, infrastructure.namespace());
                statement.setLong(3, execution.ownerEpoch());
                if (statement.executeUpdate() != 1)
                    throw failure(BulkDurableExecutionException.Reason.FENCED);
            }
        } else {
            try (var statement = connection.prepareStatement("""
                    update praxis_bulk.praxis_bulk_execution
                    set cancel_requested_at=clock_timestamp(),
                        status=case when ? then status else 'RECONCILIATION_REQUIRED' end,
                        updated_at=clock_timestamp()
                    where execution_id=? and namespace_id=? and cancel_requested_at is null
                      and owner_epoch=?
                    """)) {
                statement.setBoolean(1, prefixConsistent);
                statement.setObject(2, executionId);
                statement.setString(3, infrastructure.namespace());
                statement.setLong(4, execution.ownerEpoch());
                if (statement.executeUpdate() != 1)
                    throw failure(BulkDurableExecutionException.Reason.FENCED);
            }
        }
        return snapshot(row(connection, executionId, false));
    }

    private static boolean terminal(BulkDurableExecutionStatus status) {
        return status == BulkDurableExecutionStatus.COMPLETED
                || status == BulkDurableExecutionStatus.COMPLETED_WITH_ERRORS
                || status == BulkDurableExecutionStatus.STOPPED;
    }

    private ReservationWrite reserve(Connection connection, BulkFingerprintContext scope, UUID proposalId,
            String keyDigest, String owner, String revision,
            java.util.function.Supplier<Instant> deadlineSupplier,
            BulkOperationLifecycle.ReadyAdmission queryAdmission) throws SQLException {
        Evaluation evaluation = tombstoneAndEvaluation(connection, scope, proposalId, keyDigest);
        return reserveLoaded(connection, scope, proposalId, keyDigest, owner, revision, deadlineSupplier,
                queryAdmission, evaluation);
    }

    private Evaluation tombstoneAndEvaluation(Connection connection, BulkFingerprintContext scope,
            UUID proposalId, String keyDigest) throws SQLException {
        String authorizationDigest = BulkScopeDigests.authorizationScopeDigest(scope.namespaceId(),
                scope.subjectId(), scope.resourceKey(), scope.operationRef().operationId());
        try (var statement = connection.prepareStatement("""
                select 1 from praxis_bulk.praxis_bulk_tombstone
                 where namespace_id=? and authorization_scope_digest_version=?
                   and authorization_scope_digest=? and resource_key=? and operation_id=?
                   and idempotency_key_digest=?;
                select p.created_at, p.expires_at, p.fingerprint, p.payload,
                       p.control_generation, p.control_descriptor_fingerprint, p.control_structural_revision,
                       e.evaluation_fingerprint, e.payload, p.atomicity, p.protocol_version, p.execution_mode
                from praxis_bulk.praxis_bulk_proposal p
                join praxis_bulk.praxis_bulk_evaluation e on e.proposal_id=p.proposal_id
                  and e.input_fingerprint=p.fingerprint
                where p.proposal_id=? and p.namespace_id=? and p.subject_id=?
                  and p.resource_key=? and p.operation_id=?
                """)) {
            statement.setString(1, scope.namespaceId());
            statement.setInt(2, BulkScopeDigests.VERSION);
            statement.setString(3, authorizationDigest);
            statement.setString(4, scope.resourceKey());
            statement.setString(5, scope.operationRef().operationId());
            statement.setString(6, keyDigest);
            statement.setObject(7, proposalId);
            bindScope(statement, scope, 8);
            var batch = new JdbcBulkUnitBatch(statement);
            if (batch.rows(ResultSet::next))
                throw failure(BulkDurableExecutionException.Reason.RESULT_PURGED);
            Evaluation evaluation = batch.rows(rows -> evaluation(rows, scope, proposalId));
            batch.end();
            return evaluation;
        }
    }

    private static boolean tombstoneExists(Connection connection, BulkFingerprintContext scope,
            String keyDigest) throws SQLException {
        String authorizationDigest = BulkScopeDigests.authorizationScopeDigest(scope.namespaceId(),
                scope.subjectId(), scope.resourceKey(), scope.operationRef().operationId());
        return BulkQuotaLedger.tombstoneExists(connection, scope, authorizationDigest, keyDigest);
    }

    private ReservationWrite reserveLoaded(Connection connection, BulkFingerprintContext scope, UUID proposalId,
            String keyDigest, String owner, String revision,
            java.util.function.Supplier<Instant> deadlineSupplier,
            BulkOperationLifecycle.ReadyAdmission queryAdmission, Evaluation evaluation) throws SQLException {
        requireSynchronous(evaluation);
        boolean reservationPresent = lockAndProbeReservation(connection, scope, proposalId, keyDigest);
        BulkOperationControlExpectation expectation = evaluation.proposal().controlExpectation();
        String reservationFingerprint = reservationFingerprint(evaluation, revision);
        if (reservationPresent) {
            Optional<BulkExecutionSnapshot> existing = findReservation(connection, scope, proposalId,
                    keyDigest, reservationFingerprint);
            if (existing.isEmpty()) throw failure(BulkDurableExecutionException.Reason.CONFLICT);
            return new ReservationWrite(existing.orElseThrow(), false);
        }
        if (query(evaluation) && !matchesQueryAdmission(queryAdmission, evaluation))
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        if (!query(evaluation) && queryAdmission != null)
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        BulkQuotaLedger.Scope quota;
        try {
            quota = BulkQuotaLedger.lockProposal(connection, infrastructure, evaluation.proposal(), true, false);
        } catch (BulkProposalStorageException error) {
            if (error.reason() == BulkProposalStorageException.Reason.CAPACITY)
                throw failure(BulkDurableExecutionException.Reason.CAPACITY);
            throw failure(error.reason() == BulkProposalStorageException.Reason.CORRUPT
                    ? BulkDurableExecutionException.Reason.CORRUPT
                    : BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        }
        // A reservation which committed while this transaction waited for the deployment
        // bucket wins before quota checks; idempotent replay is never blocked by saturation.
        Optional<BulkExecutionSnapshot> existing;
        BulkQuotaLedger.ExecutionCapacity capacity;
        try (var statement = connection.prepareStatement(RESERVATION_ROW_SQL + ";\n" + """
                select clock_timestamp(),(select count(*) from praxis_bulk.praxis_bulk_allocation
                  where deployment_id=? and kind='EXECUTION_ACTIVE' and state='ACTIVE')
                """)) {
            bindScope(statement, scope, 1);
            statement.setObject(5, proposalId);
            statement.setString(6, keyDigest);
            statement.setString(7, quota.deploymentId());
            var batch = new JdbcBulkUnitBatch(statement);
            existing = batch.rows(rows -> {
                if (!rows.next()) return Optional.empty();
                ExecutionRow row = row(rows);
                if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CONFLICT);
                if (reservationFingerprint != null && !reservationFingerprint.equals(row.reservationFingerprint()))
                    throw failure(BulkDurableExecutionException.Reason.CONFLICT);
                return Optional.of(snapshot(row));
            });
            capacity = batch.rows(rows -> {
                if (!rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                var observed = rows.getObject(1, OffsetDateTime.class);
                long active = rows.getLong(2);
                if (observed == null || rows.wasNull() || active < 0 || rows.next())
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return new BulkQuotaLedger.ExecutionCapacity(observed.toInstant(), active);
            });
            batch.end();
        }
        if (existing.isPresent()) return new ReservationWrite(existing.orElseThrow(), false);
        // Historical protocol-1 proposals remain readable/replayable, but cannot create
        // a new protocol-2 execution or enter its callback path.
        if (evaluation.protocolVersion() != 2)
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        if (expectation == null || !expectation.structuralRevision().equals(revision))
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        if (!"SYNC".equals(evaluation.proposal().snapshot().intent().path("executionMode").asText()))
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        validateExecutionSubset(evaluation);
        Instant deadline = micro(Objects.requireNonNull(deadlineSupplier.get(), "deadline"));
        Instant databaseNow = capacity.observedAt();
        if (!databaseNow.isBefore(evaluation.proposal().expiresAt()))
            throw failure(BulkDurableExecutionException.Reason.EXPIRED);
        if (!deadline.isAfter(databaseNow)) throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
        if (capacity.active() >= BulkQuotaLedger.MAX_ACTIVE_DEPLOYMENT)
            throw failure(BulkDurableExecutionException.Reason.CAPACITY);
        UUID executionId = UUID.randomUUID();
        try (var statement = connection.prepareStatement("""
                insert into praxis_bulk.praxis_bulk_execution
                (execution_id, proposal_id, namespace_id, subject_id, resource_key, operation_id,
                 idempotency_key_digest, reservation_fingerprint, input_fingerprint,
                 evaluation_fingerprint, structural_revision, control_generation,
                 control_descriptor_fingerprint, owner_id, owner_epoch, status,
                 next_ordinal, target_count, deadline_at, created_at, updated_at,
                 atomicity, protocol_version, execution_mode)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, 'RUNNING', 0, ?, ?, clock_timestamp(), clock_timestamp(), ?, 2, 'SYNC')
                on conflict do nothing;
                """ + BulkQuotaLedger.ACTIVATE_EXECUTION_SQL + ";\n" + RESERVATION_ROW_SQL)) {
            statement.setObject(1, executionId); statement.setObject(2, proposalId);
            statement.setString(3, scope.namespaceId()); statement.setString(4, scope.subjectId());
            statement.setString(5, scope.resourceKey()); statement.setString(6, scope.operationRef().operationId());
            statement.setString(7, keyDigest); statement.setString(8, reservationFingerprint);
            statement.setString(9, evaluation.proposal().snapshot().fingerprint());
            statement.setString(10, evaluation.snapshot().fingerprint()); statement.setString(11, revision);
            if (expectation == null) {
                statement.setNull(12, java.sql.Types.BIGINT);
                statement.setNull(13, java.sql.Types.VARCHAR);
            } else {
                statement.setLong(12, expectation.generation());
                statement.setString(13, expectation.descriptorFingerprint());
            }
            statement.setString(14, owner); statement.setInt(15, evaluation.snapshot().targets().size());
            statement.setObject(16, deadline.atOffset(ZoneOffset.UTC));
            statement.setString(17, evaluation.proposal().snapshot().context().atomicity().name());
            int index = BulkQuotaLedger.bindActivation(statement, 18, scope, proposalId, executionId, quota);
            bindScope(statement, scope, index);
            statement.setObject(index + 4, proposalId);
            statement.setString(index + 5, keyDigest);
            var batch = new JdbcBulkUnitBatch(statement);
            int inserted = batch.updated();
            if (inserted > 1) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            batch.rows(rows -> {
                if (inserted == 1) BulkQuotaLedger.requireActivation(rows);
                else while (rows.next()) { }
                return null;
            });
            BulkExecutionSnapshot selected = batch.rows(rows -> {
                single(rows, BulkDurableExecutionException.Reason.CONFLICT);
                ExecutionRow row = row(rows);
                if (rows.next() || (reservationFingerprint != null && !reservationFingerprint.equals(row.reservationFingerprint())))
                    throw failure(BulkDurableExecutionException.Reason.CONFLICT);
                return snapshot(row);
            });
            batch.end();
            return new ReservationWrite(selected, inserted == 1);
        }
    }

    private static boolean matchesQueryAdmission(BulkOperationLifecycle.ReadyAdmission admission,
            Evaluation evaluation) {
        if (admission == null) return false;
        var proposal = evaluation.proposal();
        var scope = proposal.snapshot().context();
        return admission.mode() == BulkMode.UNIFORM_UPDATE
                && proposal.snapshot().mode() == BulkMode.UNIFORM_UPDATE
                && admission.atomicity() == ActionCollectionAtomicity.PER_ITEM
                && scope.atomicity() == admission.atomicity()
                && admission.executionMode() == BulkExecutionMode.SYNC
                && admission.selectionMode() == BulkSelectionMode.QUERY
                && admission.identity().namespaceId().equals(scope.namespaceId())
                && admission.identity().confirmationOperationId().equals(scope.operationRef().operationId())
                && admission.expectation().equals(proposal.controlExpectation())
                && evaluation.snapshot().targets().size() <= admission.maxTargets();
    }

    private boolean lockAndProbeReservation(Connection connection, BulkFingerprintContext scope,
            UUID proposalId, String keyDigest) throws SQLException {
        try (var statement = connection.prepareStatement("""
                select praxis_bulk.lock_capacity_marker();
                select exists (select 1 from praxis_bulk.praxis_bulk_execution e
                  where e.namespace_id=? and e.subject_id=? and e.resource_key=? and e.operation_id=?
                    and (e.proposal_id=? or e.idempotency_key_digest=?))
                """)) {
            bindScope(statement, scope, 1); statement.setObject(5, proposalId); statement.setString(6, keyDigest);
            var batch = new JdbcBulkUnitBatch(statement);
            batch.rows(rows -> { single(rows, BulkDurableExecutionException.Reason.CORRUPT); rows.getString(1); noMore(rows); return null; });
            boolean exists = batch.rows(rows -> { single(rows, BulkDurableExecutionException.Reason.CORRUPT); boolean value=rows.getBoolean(1); if(rows.wasNull()) throw failure(BulkDurableExecutionException.Reason.CORRUPT); noMore(rows); return value; });
            batch.end(); return exists;
        }
    }

    private boolean reservationExists(Connection connection, BulkFingerprintContext scope, UUID proposalId,
            String keyDigest) throws SQLException {
        try (var statement = connection.prepareStatement("""
                select exists (
                    select 1 from praxis_bulk.praxis_bulk_execution e
                     where e.namespace_id=? and e.subject_id=? and e.resource_key=? and e.operation_id=?
                       and (e.proposal_id=? or e.idempotency_key_digest=?)
                )
                """)) {
            bindScope(statement, scope, 1);
            statement.setObject(5, proposalId);
            statement.setString(6, keyDigest);
            try (ResultSet rows = statement.executeQuery()) { return rows.next() && rows.getBoolean(1); }
        }
    }

    private static final String RESERVATION_ROW_SQL = """
                select e.*, (case when e.atomicity='ATOMIC' then
                            (select count(*) from praxis_bulk.praxis_bulk_atomic_item_result r
                             where r.execution_id=e.execution_id)
                        else (select count(*) from praxis_bulk.praxis_bulk_item_receipt r
                             where r.execution_id=e.execution_id) end) receipt_count,
                       (select count(*) from praxis_bulk.praxis_bulk_admission a where a.execution_id=e.execution_id) admission_count
                from praxis_bulk.praxis_bulk_execution e
                where e.namespace_id=? and e.subject_id=? and e.resource_key=? and e.operation_id=?
                  and (e.proposal_id=? or e.idempotency_key_digest=?)
                order by e.execution_id
                for update
                """;

    private Optional<BulkExecutionSnapshot> findReservation(Connection connection, BulkFingerprintContext scope,
            UUID proposalId, String keyDigest, String expectedBinding) throws SQLException {
        try (var statement = connection.prepareStatement(RESERVATION_ROW_SQL)) {
            bindScope(statement, scope, 1);
            statement.setObject(5, proposalId); statement.setString(6, keyDigest);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) return Optional.empty();
                ExecutionRow row = row(rows);
                if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CONFLICT);
                if (expectedBinding != null && !expectedBinding.equals(row.reservationFingerprint()))
                    throw failure(BulkDurableExecutionException.Reason.CONFLICT);
                return Optional.of(snapshot(row));
            }
        }
    }

    /** Fresh protected reads share one submission; all locks survive until preparation commits. */
    private PreparationRead preparationRead(Connection connection, BulkExecutionControl control, int ordinal)
            throws SQLException {
        return preparationRead(connection, control, ordinal, null);
    }

    private PreparationRead preparationRead(Connection connection, BulkExecutionControl control, int ordinal,
            BulkExecutionReservation reservation) throws SQLException {
        String scoped = "with scoped as materialized (select * from praxis_bulk.praxis_bulk_execution where execution_id=? and namespace_id=?) ";
        String permitted = "with permitted as materialized (select * from praxis_bulk.praxis_bulk_execution where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?) ";
        String sql = String.join(";\n",
                "select praxis_bulk.lock_capacity_marker()",
                "select operation_id from praxis_bulk.praxis_bulk_execution where execution_id=? and namespace_id=?",
                scoped + "select e.operation_id,c.state,c.generation,c.descriptor_fingerprint,c.structural_revision from scoped e left join lateral praxis_bulk.lock_operation_control(e.namespace_id,e.operation_id) c on true",
                EXECUTION_ROW_SQL + " for update",
                permitted + "select r.unit_ordinal,r.target_digest,r.expected_version,r.attempt_id,r.owner_epoch,r.outcome,r.confirmed_at,r.unit_deadline_at from praxis_bulk.praxis_bulk_item_receipt r join permitted e on e.execution_id=r.execution_id where r.unit_ordinal=?",
                permitted + "select a.unit_ordinal,a.target_digest,a.expected_version,a.attempt_id,a.owner_epoch,a.outcome,a.reason_code,a.recorded_at from praxis_bulk.praxis_bulk_admission a join permitted e on e.execution_id=a.execution_id where a.unit_ordinal=?",
                permitted + "select p.created_at,p.expires_at,p.fingerprint,p.payload,p.control_generation,p.control_descriptor_fingerprint,p.control_structural_revision,v.evaluation_fingerprint,v.payload,p.atomicity,p.protocol_version,p.execution_mode from permitted x join praxis_bulk.praxis_bulk_proposal p on p.proposal_id=x.proposal_id and p.namespace_id=x.namespace_id and p.subject_id=x.subject_id and p.resource_key=x.resource_key and p.operation_id=x.operation_id join praxis_bulk.praxis_bulk_evaluation v on v.proposal_id=p.proposal_id and v.input_fingerprint=p.fingerprint",
                permitted + "select r.unit_ordinal,r.target_digest,r.expected_version,r.attempt_id,r.owner_epoch,r.outcome,r.confirmed_at,r.unit_deadline_at from praxis_bulk.praxis_bulk_item_receipt r join permitted e on e.execution_id=r.execution_id order by r.unit_ordinal",
                permitted + "select a.unit_ordinal,a.target_digest,a.expected_version,a.attempt_id,a.owner_epoch,a.outcome,a.reason_code,a.recorded_at from praxis_bulk.praxis_bulk_admission a join permitted e on e.execution_id=a.execution_id order by a.unit_ordinal",
                permitted + "select clock_timestamp() from permitted");
        try (var statement = connection.prepareStatement(sql)) {
            int index=1;
            for(int query=1;query<=9;query++) {
                statement.setObject(index++,control.executionId());statement.setString(index++,infrastructure.namespace());
                if(query>=4) {statement.setString(index++,control.ownerId());statement.setLong(index++,control.epoch());}
                if(query==4 || query==5) statement.setInt(index++,ordinal);
            }
            var batch=new JdbcBulkUnitBatch(statement);
            batch.rows(rows->{single(rows,BulkDurableExecutionException.Reason.CORRUPT);rows.getString(1);noMore(rows);return null;});
            String operation=batch.rows(rows->{single(rows,BulkDurableExecutionException.Reason.NOT_FOUND);String v=rows.getString(1);noMore(rows);return v;});
            var current=batch.rows(rows -> preparationControl(rows, operation));
            ExecutionRow execution=batch.rows(rows->{single(rows,BulkDurableExecutionException.Reason.NOT_FOUND);var v=row(rows);noMore(rows);return v;});
            if(!infrastructure.namespace().equals(execution.namespaceId())) throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
            if(!Objects.equals(operation,execution.operationId())) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            if(!control.ownerId().equals(execution.ownerId()) || control.epoch()!=execution.ownerEpoch()) throw failure(BulkDurableExecutionException.Reason.FENCED);
            if (reservation != null) {
                if (!execution.executionId().equals(reservation.executionId())
                        || !execution.proposalId().equals(reservation.proposalId())
                        || execution.targetCount() != reservation.targetCount()
                        || reservation.nextOrdinal() < 0 || reservation.nextOrdinal() > execution.nextOrdinal())
                    throw failure(BulkDurableExecutionException.Reason.CONFLICT);
                if (terminal(execution.status()) || reservation.nextOrdinal() >= reservation.targetCount()) {
                    // Terminal no-op requires the locked header and fencing, not payload decoding.
                    for (int i=0;i<6;i++) batch.rows(rows->{while(rows.next()) { } return null;});
                    batch.end();
                    return new PreparationRead(execution,current,Optional.empty(),Optional.empty(),null,List.of(),List.of(),null);
                }
            }
            Optional<Receipt> receipt=batch.rows(JdbcBulkDurableExecution::optionalReceipt);
            Optional<AdmissionRecord> admission=batch.rows(JdbcBulkDurableExecution::optionalAdmission);
            var ref=new org.praxisplatform.uischema.openapi.CanonicalOperationRef(null,execution.operationId(),"/protected","POST");
            var scope=new BulkFingerprintContext(execution.namespaceId(),execution.subjectId(),execution.resourceKey(),ref,execution.structuralRevision(),execution.atomicity());
            Evaluation evaluation=requireEvaluation(execution,batch.rows(rows->evaluation(rows,scope,execution.proposalId())));
            List<Receipt> receipts=batch.rows(rows->{var values=new ArrayList<Receipt>();while(rows.next())values.add(receipt(rows));return List.copyOf(values);});
            List<AdmissionRecord> admissions=batch.rows(rows->{var values=new ArrayList<AdmissionRecord>();while(rows.next())values.add(admission(rows));return List.copyOf(values);});
            Instant observed=batch.rows(JdbcBulkDurableExecution::singleClock);batch.end();
            return new PreparationRead(execution,current,receipt,admission,evaluation,receipts,admissions,observed);
        }
    }

    private record PreparationRead(ExecutionRow execution, JdbcBulkOperationControl.Snapshot control,
            Optional<Receipt> receipt, Optional<AdmissionRecord> admission, Evaluation evaluation,
            List<Receipt> receipts, List<AdmissionRecord> admissions, Instant observedAt) { }

    static JdbcBulkOperationControl.Snapshot preparationControl(ResultSet rows, String operation)
            throws SQLException {
        single(rows, BulkDurableExecutionException.Reason.NOT_FOUND);
        if (operation == null || !operation.equals(rows.getString(1)))
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        Long generation = rows.getObject(3, Long.class);
        var control = generation == null ? null : new JdbcBulkOperationControl.Snapshot(
                rows.getString(2), generation, rows.getString(4), rows.getString(5));
        noMore(rows);
        return control;
    }

    private Preparation prepare(Connection connection, BulkExecutionControl control, int ordinal) throws SQLException {
        JdbcBulkCapacityOccupancy.lockMarker(connection);
        String operationId;
        try (var statement = connection.prepareStatement("""
                select operation_id from praxis_bulk.praxis_bulk_execution
                where execution_id=? and namespace_id=?
                """)) {
            statement.setObject(1, control.executionId());
            statement.setString(2, infrastructure.namespace());
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
                operationId = rows.getString(1);
                if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            }
        }
        JdbcBulkOperationControl.lockForAdmission(connection, infrastructure.namespace(), operationId);
        ExecutionRow execution = row(connection, control.executionId(), true);
        if (!infrastructure.namespace().equals(execution.namespaceId()))
            throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
        if (!operationId.equals(execution.operationId()))
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        if (!control.ownerId().equals(execution.ownerId()) || control.epoch() != execution.ownerEpoch())
            throw failure(BulkDurableExecutionException.Reason.FENCED);
        Optional<Receipt> receipt = findReceipt(connection, control.executionId(), ordinal);
        Optional<AdmissionRecord> admission = findAdmission(connection, control.executionId(), ordinal);
        Evaluation evaluation = loadEvaluation(connection, execution, false);
        List<Receipt> receipts = receipts(connection, execution.executionId());
        List<AdmissionRecord> admissions = admissions(connection, execution.executionId());
        JdbcBulkOperationControl.Snapshot current = JdbcBulkOperationControl.lockForAdmission(connection,
                execution.namespaceId(), execution.operationId());
        Instant observed = clock(connection);
        return prepare(connection, control, ordinal,
                new PreparationRead(execution, current, receipt, admission, evaluation, receipts, admissions, observed));
    }

    private Preparation prepare(Connection connection, BulkExecutionControl control, int ordinal, PreparationRead read)
            throws SQLException {
        ExecutionRow execution = read.execution();
        if (execution.atomicity() != ActionCollectionAtomicity.PER_ITEM)
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        Optional<Receipt> existing = read.receipt();
        Optional<AdmissionRecord> existingAdmission = read.admission();
        if (existing.isPresent() && existingAdmission.isPresent())
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        Evaluation evaluation = read.evaluation();
        if (existing.isPresent()) {
            if (!receiptReplayable(execution, existing.orElseThrow())
                    || !validReceipt(execution, evaluation, existing.orElseThrow()))
                throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
            return new Preparation(null, existing.orElseThrow(), null, null);
        }
        if (existingAdmission.isPresent()) {
            if (!admissionReplayable(execution, existingAdmission.orElseThrow())
                    || !validAdmission(execution, evaluation, existingAdmission.orElseThrow()))
                throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
            return new Preparation(null, null, existingAdmission.orElseThrow(), null);
        }
        // Historical protocol-one receipts remain replayable, but no protocol-one
        // execution may enter a fresh callback after the non-rolling V16 cutover.
        if (execution.protocolVersion() != 2)
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        if (!durablePrefixConsistent(read.receipts(), read.admissions(), execution, evaluation))
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        if (execution.cancelRequestedAt() != null) {
            if (execution.status() == BulkDurableExecutionStatus.RUNNING)
                return new Preparation(null, null, null, finishCancelled(connection, execution));
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        }
        if (execution.status() == BulkDurableExecutionStatus.UNIT_COMMITTED_PENDING_ACK
                || execution.status() == BulkDurableExecutionStatus.UNIT_IN_FLIGHT
                || execution.status() == BulkDurableExecutionStatus.RECONCILIATION_REQUIRED) {
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        }
        if (execution.status() != BulkDurableExecutionStatus.RUNNING || ordinal != execution.nextOrdinal())
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        requireReadyControlFence(read.control(), execution, evaluation);
        requireCapacityUnit(connection, execution, evaluation);
        if (!read.observedAt().isBefore(execution.deadlineAt())) {
            try (var statement = connection.prepareStatement("""
                    with terminal_clock as materialized (select clock_timestamp() as observed_at)
                    update praxis_bulk.praxis_bulk_execution
                    set status='STOPPED', terminal_reason_code='DEADLINE_EXCEEDED',
                        terminal_at=terminal_clock.observed_at, updated_at=terminal_clock.observed_at
                    from terminal_clock
                    where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?
                      and status='RUNNING' and next_ordinal=?
                    """)) {
                statement.setObject(1, execution.executionId()); statement.setString(2, infrastructure.namespace());
                statement.setString(3, control.ownerId()); statement.setLong(4, control.epoch());
                statement.setInt(5, ordinal);
                if (statement.executeUpdate() != 1) throw failure(BulkDurableExecutionException.Reason.FENCED);
            }
            return new Preparation(null, null, null, snapshot(row(connection, execution.executionId(), false)));
        }
        if (!evaluation.snapshot().hasTypedEligibility())
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        BulkTargetEvidence<?> evidence = evaluation.snapshot().targets().get(ordinal);
        String targetDigest = targetDigest(evaluation, ordinal, evidence);
        UUID attemptId = UUID.randomUUID();
        AttemptTiming timing;
        try (var statement = connection.prepareStatement("""
                with attempt_clock as (select clock_timestamp() as started_at)
                update praxis_bulk.praxis_bulk_execution e
                set status='UNIT_IN_FLIGHT', active_attempt_id=?, active_attempt_ordinal=?,
                    active_target_digest=?, active_attempt_epoch=owner_epoch,
                    active_unit_deadline_at=least(e.deadline_at, attempt_clock.started_at + (? * interval '1 millisecond')),
                    updated_at=attempt_clock.started_at
                from attempt_clock
                where e.execution_id=? and e.namespace_id=? and e.owner_id=? and e.owner_epoch=?
                  and e.status='RUNNING' and e.next_ordinal=? and attempt_clock.started_at < e.deadline_at
                returning e.active_unit_deadline_at, clock_timestamp() as observed_at
                """)) {
            statement.setObject(1, attemptId); statement.setInt(2, ordinal); statement.setString(3, targetDigest);
            statement.setLong(4, UNIT_BUDGET.toMillis()); statement.setObject(5, control.executionId());
            statement.setString(6, infrastructure.namespace()); statement.setString(7, control.ownerId());
            statement.setLong(8, control.epoch()); statement.setInt(9, ordinal);
            timing = readAttemptTiming(statement, execution.deadlineAt(), System::nanoTime);
        }
        return new Preparation(new Attempt(attemptId, ordinal, targetDigest, control.epoch(), timing.unitDeadline(),
                timing.monotonicDeadlineNanos()), null, null, null);
    }

    /** The returned database clock and all execute/decoding time share one nonrenewing anchor. */
    static AttemptTiming readAttemptTiming(java.sql.PreparedStatement statement, Instant executionDeadline,
            java.util.function.LongSupplier nanoTime) throws SQLException {
        long began = nanoTime.getAsLong();
        Instant deadline;
        Instant observed;
        try (ResultSet rows = statement.executeQuery()) {
            if (!rows.next()) throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
            OffsetDateTime returnedDeadline = rows.getObject(1, OffsetDateTime.class);
            OffsetDateTime returnedClock = rows.getObject(2, OffsetDateTime.class);
            if (returnedDeadline == null || returnedClock == null || rows.next())
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            deadline = returnedDeadline.toInstant();
            observed = returnedClock.toInstant();
        }
        long completed = nanoTime.getAsLong();
        if (deadline.isAfter(executionDeadline)) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        if (!observed.isBefore(deadline)) throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
        long available;
        try { available = Duration.between(observed, deadline).toNanos(); }
        catch (ArithmeticException invalid) { throw failure(BulkDurableExecutionException.Reason.CORRUPT); }
        long remaining = available - Math.max(0, completed - began);
        if (remaining <= 0) throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
        return new AttemptTiming(deadline, completed + remaining);
    }

    record AttemptTiming(Instant unitDeadline, long monotonicDeadlineNanos) { }

    private UnitWrite applyAndReceipt(Connection connection, BulkExecutionControl control, Attempt attempt,
            BulkUnitAdmissionCallback admissionCallback, BulkUnitMutationCallback callback) throws SQLException {
        ApplyPrefix prefix = applyPrefix(connection, control, attempt);
        ExecutionRow execution = prefix.execution();
        Evaluation evaluation = prefix.evaluation();
        BulkTargetEvidence<?> evidence = prefix.evidence();
        BulkExecutionUnit unit = new BulkExecutionUnit(execution.executionId(), attempt.attemptId(), attempt.ordinal(),
                evidence, evaluation.proposal().snapshot(), evaluation.snapshot().governance(), execution.deadlineAt(),
                attempt.unitDeadline(), attempt.monotonicDeadlineNanos(), control);
        requireUnitMonotonicBudget(unit);
        BulkUnitAdmission admission;
        try {
            admission = Objects.requireNonNull(admissionCallback.admit(unit), "admission result");
        } catch (RuntimeException error) {
            throw new CallbackFailure();
        }
        // The policy/grant callbacks may consult independent databases. Reapply the same absolute
        // unit deadline before any domain write; an exhausted budget rolls this transaction back.
        if (admission.decision() == BulkUnitAdmission.Decision.ADMIT) {
            afterAdmission(connection, min(execution.deadlineAt(), attempt.unitDeadline()), attempt.unitDeadline());
        } else {
            setDeadlineBudget(connection, min(execution.deadlineAt(), attempt.unitDeadline()));
            if (!clock(connection).isBefore(attempt.unitDeadline()))
                throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
        }
        if (admission.decision() != BulkUnitAdmission.Decision.ADMIT) {
            if (admission.decision() == BulkUnitAdmission.Decision.STOP) {
                stop(connection, execution, attempt, admission.reason());
                return new UnitWrite(null, null, admission.reason(), snapshot(row(connection, execution.executionId(), false)));
            }
            AdmissionRecord persisted = persistAdmission(connection, execution, attempt, evidence, admission);
            return new UnitWrite(null, persisted, null, snapshot(row(connection, execution.executionId(), false)));
        }
        requireUnitMonotonicBudget(unit);
        BulkUnitMutationResult result;
        try {
            result = Objects.requireNonNull(callback.apply(unit), "callback result");
        } catch (BulkUnitRejectedException rejected) {
            throw rejected;
        } catch (RuntimeException error) {
            throw new CallbackFailure();
        }
        String expectedVersion = evidence.target().expectedVersion();
        return writeReceipt(connection, control, attempt, execution, expectedVersion, result);
    }


    /** A receipt-gated pending transition cannot promote an attempt when INSERT returned no row. */
    private UnitWrite writeReceipt(Connection connection, BulkExecutionControl control, Attempt attempt,
            ExecutionRow execution, String expectedVersion, BulkUnitMutationResult result) throws SQLException {
        String sql = String.join(";\n", """
                with receipt_clock as (select clock_timestamp() as confirmed_at)
                insert into praxis_bulk.praxis_bulk_item_receipt
                (execution_id, unit_ordinal, target_digest, expected_version, attempt_id,
                 owner_epoch, outcome, confirmed_at, unit_deadline_at)
                select execution_id, ?, ?, ?, ?, owner_epoch, ?, receipt_clock.confirmed_at, active_unit_deadline_at
                from praxis_bulk.praxis_bulk_execution
                cross join receipt_clock
                where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?
                  and status='UNIT_IN_FLIGHT' and active_attempt_id=?
                  and active_attempt_ordinal=? and active_target_digest=?
                  and receipt_clock.confirmed_at < deadline_at
                  and receipt_clock.confirmed_at < active_unit_deadline_at
                returning confirmed_at, unit_deadline_at
                ""","""
                update praxis_bulk.praxis_bulk_execution
                set status='UNIT_COMMITTED_PENDING_ACK', updated_at=clock_timestamp()
                where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?
                  and status='UNIT_IN_FLIGHT' and active_attempt_id=?
                  and active_attempt_ordinal=? and active_target_digest=? and active_attempt_epoch=?
                  and active_unit_deadline_at=?
                  and exists (select 1 from praxis_bulk.praxis_bulk_item_receipt r
                    where r.execution_id=praxis_bulk_execution.execution_id and r.unit_ordinal=?
                      and r.target_digest=? and r.expected_version=? and r.attempt_id=?
                      and r.owner_epoch=? and r.outcome=?
                      and r.unit_deadline_at=praxis_bulk_execution.active_unit_deadline_at
                      and r.confirmed_at < praxis_bulk_execution.deadline_at
                      and r.confirmed_at < r.unit_deadline_at)
                ""","""
                select e.*, (select count(*) from praxis_bulk.praxis_bulk_item_receipt r where r.execution_id=e.execution_id) receipt_count,
                    (select count(*) from praxis_bulk.praxis_bulk_admission a where a.execution_id=e.execution_id) admission_count
                from praxis_bulk.praxis_bulk_execution e where e.execution_id=? and e.namespace_id=?
                """);
        try (var statement = connection.prepareStatement(sql)) {
            statement.setInt(1, attempt.ordinal()); statement.setString(2, attempt.targetDigest());
            statement.setString(3, expectedVersion); statement.setObject(4, attempt.attemptId());
            statement.setString(5, result.outcome().name()); statement.setObject(6, execution.executionId());
            statement.setString(7, infrastructure.namespace()); statement.setString(8, control.ownerId());
            statement.setLong(9, control.epoch()); statement.setObject(10, attempt.attemptId());
            statement.setInt(11, attempt.ordinal()); statement.setString(12, attempt.targetDigest());
            int index = 13;
            statement.setObject(index++, execution.executionId()); statement.setString(index++, infrastructure.namespace());
            statement.setString(index++, control.ownerId()); statement.setLong(index++, control.epoch());
            statement.setObject(index++, attempt.attemptId()); statement.setInt(index++, attempt.ordinal());
            statement.setString(index++, attempt.targetDigest()); statement.setLong(index++, attempt.epoch());
            statement.setObject(index++, attempt.unitDeadline().atOffset(ZoneOffset.UTC));
            statement.setInt(index++, attempt.ordinal()); statement.setString(index++, attempt.targetDigest());
            statement.setString(index++, expectedVersion); statement.setObject(index++, attempt.attemptId());
            statement.setLong(index++, attempt.epoch()); statement.setString(index++, result.outcome().name());
            statement.setObject(index++, execution.executionId()); statement.setString(index, infrastructure.namespace());
            {
                var batch = new JdbcBulkUnitBatch(statement);
                Instant confirmedAt = batch.rows(rows -> {
                    single(rows, BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
                    Instant value = rows.getObject(1, OffsetDateTime.class).toInstant();
                    Instant deadline = rows.getObject(2, OffsetDateTime.class).toInstant();
                    if (!deadline.equals(attempt.unitDeadline())) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                    noMore(rows); return value;
                });
                if (batch.updated()!=1) throw failure(BulkDurableExecutionException.Reason.FENCED);
                ExecutionRow current = batch.rows(rows -> { single(rows,BulkDurableExecutionException.Reason.NOT_FOUND); ExecutionRow value=row(rows); noMore(rows); return value; });
                batch.end();
                return new UnitWrite(new Receipt(attempt.ordinal(), attempt.targetDigest(), expectedVersion,
                        attempt.attemptId(), attempt.epoch(), result.outcome(), confirmedAt, attempt.unitDeadline()),
                        null, null, snapshot(current));
            }
        }
    }

    /** The three commands each observe a fresh clock while retaining the same absolute deadline. */
    static void afterAdmission(Connection connection, Instant deadline, Instant unitDeadline) throws SQLException {
        try (var statement = connection.prepareStatement(String.join(";\n", DEADLINE_BUDGET_SQL,
                "select clock_timestamp()", "select clock_timestamp()"))) {
            statement.setObject(1, deadline.atOffset(ZoneOffset.UTC)); statement.setLong(2, CONTROL_LOCK_BUDGET.toMillis());
            {
                var batch = new JdbcBulkUnitBatch(statement);
                batch.rows(rows -> { requireRemaining(rows); return null; });
                for(int i=0;i<2;i++) {
                    if(!batch.rows(JdbcBulkDurableExecution::singleClock).isBefore(unitDeadline))
                        throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
                }
                batch.end();
            }
        }
    }

    /** Sequential commands preserve lock acquisition order; Java validates every result before the host. */
    private ApplyPrefix applyPrefix(Connection connection, BulkExecutionControl control, Attempt attempt) throws SQLException {
        String identity = "select operation_id from praxis_bulk.praxis_bulk_execution where execution_id=? and namespace_id=?";
        String scoped = "with scoped as materialized (select * from praxis_bulk.praxis_bulk_execution where execution_id=? and namespace_id=?) ";
        String permitted = scoped.substring(0, scoped.length() - 1) + " , permitted as materialized (select * from scoped where owner_id=? and owner_epoch=?"
                + " and status='UNIT_IN_FLIGHT' and active_attempt_id=? and active_attempt_ordinal=? and active_target_digest=?"
                + " and active_attempt_epoch=? and active_unit_deadline_at=? and cancel_requested_at is null) ";
        String fresh = permitted.substring(0, permitted.length() - 1)
                + ", fresh as materialized (select * from permitted e where not exists"
                + " (select 1 from praxis_bulk.praxis_bulk_item_receipt r where r.execution_id=e.execution_id and r.unit_ordinal=e.active_attempt_ordinal)"
                + " and not exists (select 1 from praxis_bulk.praxis_bulk_admission a where a.execution_id=e.execution_id and a.unit_ordinal=e.active_attempt_ordinal)) ";
        String receiptColumns = "r.unit_ordinal,r.target_digest,r.expected_version,r.attempt_id,r.owner_epoch,r.outcome,r.confirmed_at,r.unit_deadline_at";
        String admissionColumns = "a.unit_ordinal,a.target_digest,a.expected_version,a.attempt_id,a.owner_epoch,a.outcome,a.reason_code,a.recorded_at";
        String controlSql = "select c.state,c.generation,c.descriptor_fingerprint,c.structural_revision from scoped e"
                + " cross join lateral praxis_bulk.lock_operation_control(e.namespace_id,e.operation_id) c";
        String sql = String.join(";\n",
                "select praxis_bulk.lock_capacity_marker()",
                identity,
                scoped + controlSql,
                "select e.*, (case when e.atomicity='ATOMIC' then (select count(*) from praxis_bulk.praxis_bulk_atomic_item_result r where r.execution_id=e.execution_id)"
                        + " else (select count(*) from praxis_bulk.praxis_bulk_item_receipt r where r.execution_id=e.execution_id) end) receipt_count,"
                        + " (select count(*) from praxis_bulk.praxis_bulk_admission a where a.execution_id=e.execution_id) admission_count"
                        + " from praxis_bulk.praxis_bulk_execution e where e.execution_id=? and e.namespace_id=? for update of e",
                permitted + "select " + receiptColumns + " from praxis_bulk.praxis_bulk_item_receipt r join permitted e on e.execution_id=r.execution_id where r.unit_ordinal=?",
                permitted + "select " + admissionColumns + " from praxis_bulk.praxis_bulk_admission a join permitted e on e.execution_id=a.execution_id where a.unit_ordinal=?",
                fresh + "select clock_timestamp() from fresh",
                fresh + "select p.created_at,p.expires_at,p.fingerprint,p.payload,p.control_generation,p.control_descriptor_fingerprint,p.control_structural_revision,"
                        + "v.evaluation_fingerprint,v.payload,p.atomicity,p.protocol_version,p.execution_mode from fresh x"
                        + " join praxis_bulk.praxis_bulk_proposal p on p.proposal_id=x.proposal_id and p.namespace_id=x.namespace_id and p.subject_id=x.subject_id and p.resource_key=x.resource_key and p.operation_id=x.operation_id"
                        + " join praxis_bulk.praxis_bulk_evaluation v on v.proposal_id=p.proposal_id and v.input_fingerprint=p.fingerprint",
                fresh + "select " + receiptColumns + " from praxis_bulk.praxis_bulk_item_receipt r join fresh e on e.execution_id=r.execution_id order by r.unit_ordinal",
                fresh + "select " + admissionColumns + " from praxis_bulk.praxis_bulk_admission a join fresh e on e.execution_id=a.execution_id order by a.unit_ordinal",
                fresh + controlSql.replace("from scoped", "from fresh"),
                fresh + "select clock_timestamp() from fresh",
                fresh + ", remaining as materialized (select floor(extract(epoch from (least(deadline_at,active_unit_deadline_at)-clock_timestamp()))*1000)::bigint millis from fresh where execution_mode='SYNC')"
                        + " select millis,case when millis>0 then set_config('statement_timeout',millis::text||'ms',true) end,"
                        + "case when millis>0 then set_config('lock_timeout',least(millis,1000)::text||'ms',true) end,"
                        + "case when millis>0 then set_config('idle_in_transaction_session_timeout',millis::text||'ms',true) end from remaining");
        try (var statement = connection.prepareStatement(sql)) {
            int index = 1;
            for (int query = 1; query < 13; query++) {
                statement.setObject(index++, control.executionId());
                statement.setString(index++, infrastructure.namespace());
                if (query >= 4) {
                    statement.setString(index++, control.ownerId()); statement.setLong(index++, control.epoch());
                    statement.setObject(index++, attempt.attemptId()); statement.setInt(index++, attempt.ordinal());
                    statement.setString(index++, attempt.targetDigest()); statement.setLong(index++, attempt.epoch());
                    statement.setObject(index++, attempt.unitDeadline().atOffset(ZoneOffset.UTC));
                    if (query == 4 || query == 5) statement.setInt(index++, attempt.ordinal());
                }
            }
            {
                var batch = new JdbcBulkUnitBatch(statement);
                batch.rows(rows -> { single(rows, BulkDurableExecutionException.Reason.CORRUPT); rows.getString(1); noMore(rows); return null; });
                String operation = batch.rows(rows -> { single(rows, BulkDurableExecutionException.Reason.NOT_FOUND); String value=rows.getString(1); noMore(rows); return value; });
                batch.rows(JdbcBulkDurableExecution::controlSnapshot);
                ExecutionRow execution = batch.rows(rows -> { single(rows, BulkDurableExecutionException.Reason.NOT_FOUND); ExecutionRow value=row(rows); noMore(rows); return value; });
                if (!infrastructure.namespace().equals(execution.namespaceId())) throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
                if (!operation.equals(execution.operationId())) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                if (!control.ownerId().equals(execution.ownerId()) || control.epoch()!=execution.ownerEpoch()) throw failure(BulkDurableExecutionException.Reason.FENCED);
                requireAttempt(execution, attempt, BulkDurableExecutionStatus.UNIT_IN_FLIGHT);
                if (execution.cancelRequestedAt()!=null) throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
                if (batch.rows(JdbcBulkDurableExecution::optionalReceipt).isPresent())
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                if (batch.rows(JdbcBulkDurableExecution::optionalAdmission).isPresent())
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                Instant now = batch.rows(JdbcBulkDurableExecution::singleClock);
                if (!now.isBefore(execution.deadlineAt())) throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
                var ref = new org.praxisplatform.uischema.openapi.CanonicalOperationRef(null, execution.operationId(), "/protected", "POST");
                var scope = new BulkFingerprintContext(execution.namespaceId(),execution.subjectId(),execution.resourceKey(),ref,execution.structuralRevision(),execution.atomicity());
                Evaluation evaluation = requireEvaluation(execution, batch.rows(rows -> evaluation(rows, scope, execution.proposalId())));
                List<Receipt> receipts = batch.rows(rows -> { var values=new ArrayList<Receipt>(); while(rows.next()) values.add(receipt(rows)); return List.copyOf(values); });
                List<AdmissionRecord> admissions = batch.rows(rows -> { var values=new ArrayList<AdmissionRecord>(); while(rows.next()) values.add(admission(rows)); return List.copyOf(values); });
                if (!durablePrefixConsistent(receipts,admissions,execution,evaluation)) throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
                requireReadyControlFence(batch.rows(JdbcBulkDurableExecution::controlSnapshot),execution,evaluation);
                requireCapacityUnit(connection,execution,evaluation);
                if (!evaluation.snapshot().hasTypedEligibility()) throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
                BulkTargetEvidence<?> evidence=evaluation.snapshot().targets().get(attempt.ordinal());
                if (!attempt.targetDigest().equals(targetDigest(evaluation,attempt.ordinal(),evidence))) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                if (!batch.rows(JdbcBulkDurableExecution::singleClock).isBefore(attempt.unitDeadline())) throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
                boolean synchronous = "SYNC".equals(execution.executionMode());
                batch.rows(rows -> {
                    if (synchronous) requireRemaining(rows);
                    else if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                    return null;
                });
                batch.end();
                // ASYNC capacity reads retain the control-acquisition limits until their existing
                // verification finishes. Only the SYNC path installs its clamp in the prefix batch.
                if (!synchronous) setDeadlineBudget(connection, min(execution.deadlineAt(), attempt.unitDeadline()));
                return new ApplyPrefix(execution,evaluation,evidence);
            }
        }
    }

    private static void single(ResultSet rows, BulkDurableExecutionException.Reason missing) throws SQLException {
        if (!rows.next()) throw failure(missing);
    }
    private static void noMore(ResultSet rows) throws SQLException {
        if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
    }
    private static Instant singleClock(ResultSet rows) throws SQLException {
        single(rows,BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
        OffsetDateTime value=rows.getObject(1,OffsetDateTime.class);
        if(value==null) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        noMore(rows); return value.toInstant();
    }
    private static JdbcBulkOperationControl.Snapshot controlSnapshot(ResultSet rows) throws SQLException {
        if(!rows.next()) return null;
        var value=new JdbcBulkOperationControl.Snapshot(rows.getString(1),rows.getLong(2),rows.getString(3),rows.getString(4));
        noMore(rows); return value;
    }
    private static AdmissionRecord admission(ResultSet rows) throws SQLException {
        return new AdmissionRecord(rows.getInt(1),rows.getString(2),rows.getString(3),rows.getObject(4,UUID.class),rows.getLong(5),BulkItemStatus.valueOf(rows.getString(6)),BulkUnitReasonCode.valueOf(rows.getString(7)),rows.getObject(8,OffsetDateTime.class).toInstant());
    }
    private static void requireRemaining(ResultSet rows) throws SQLException {
        if(!rows.next() || rows.getLong(1)<=0 || rows.wasNull() || rows.next()) throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
    }
    private record ApplyPrefix(ExecutionRow execution, Evaluation evaluation, BulkTargetEvidence<?> evidence) { }

    private BulkUnitExecutionResult acknowledgeReceipt(BulkExecutionControl control, int ordinal,
            Receipt receipt, boolean replayed) {
        try {
            BulkExecutionSnapshot acknowledged = unitTransaction(connection -> acknowledge(connection, control, ordinal, receipt));
            return result(control.executionId(), ordinal, receipt.outcome(), receipt.outcome() == BulkUnitOutcome.CONFIRMED
                    ? BulkItemStatus.CONFIRMED : BulkItemStatus.UNCHANGED, null, replayed, acknowledged);
        } catch (RuntimeException error) {
            // C only runs after B was confirmed or a durable receipt was read. Resolve an ACK-lost
            // commit by readback; never dispatch the next ordinal from this call. Recovery may
            // have fenced this owner meanwhile, in which case the receipt remains readable but
            // the returned control stays stale and cannot mutate the recovered execution.
            try {
                BulkExecutionSnapshot readback = unitTransaction(connection -> {
                    ExecutionRow row = row(connection, control.executionId(), true);
                    Receipt durable = requireReceipt(connection, control.executionId(), ordinal);
                    if (!sameReceipt(receipt, durable)) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                    Evaluation evaluation = loadEvaluation(connection, row, false);
                    if (!receiptReplayable(row, durable) || !validReceipt(row, evaluation, durable))
                        throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                    BulkExecutionSnapshot current = snapshot(row(connection, control.executionId(), false));
                    return new BulkExecutionSnapshot(current.executionId(), current.proposalId(), current.status(),
                            current.nextOrdinal(), current.targetCount(), current.receiptCount(), current.admissionCount(), current.deadlineAt(), control, current.terminalReasonCode(), current.cancelRequestedAt());
                });
                return result(control.executionId(), ordinal, receipt.outcome(), receipt.outcome() == BulkUnitOutcome.CONFIRMED
                        ? BulkItemStatus.CONFIRMED : BulkItemStatus.UNCHANGED, null, true, readback);
            } catch (RuntimeException ignored) {
                throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
            }
        }
    }

    private BulkUnitExecutionResult acknowledgeAdmission(BulkExecutionControl control, AdmissionRecord admission,
            boolean replayed) {
        try {
            BulkExecutionSnapshot state = unitTransaction(connection -> {
                ExecutionRow row = row(connection, control.executionId(), true);
                AdmissionRecord durable = findAdmission(connection, control.executionId(), admission.ordinal())
                        .orElseThrow(() -> failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED));
                Evaluation evaluation = loadEvaluation(connection, row, false);
                if (!sameAdmission(admission, durable) || !admissionReplayable(row, durable)
                        || !validAdmission(row, evaluation, durable))
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return snapshot(row);
            });
            return result(control.executionId(), admission.ordinal(), null, admission.status(),
                    admission.reasonCode(), replayed, state);
        } catch (RuntimeException error) {
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        }
    }

    private AdmissionRecord persistAdmission(Connection connection, ExecutionRow execution, Attempt attempt,
            BulkTargetEvidence<?> evidence, BulkUnitAdmission admission) throws SQLException {
        if (findReceipt(connection, execution.executionId(), attempt.ordinal()).isPresent()
                || findAdmission(connection, execution.executionId(), attempt.ordinal()).isPresent())
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        BulkItemStatus status = switch (admission.decision()) {
            case DENIED -> BulkItemStatus.DENIED;
            case INVALID -> BulkItemStatus.INVALID;
            case CONFLICT -> BulkItemStatus.CONFLICT;
            default -> throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        };
        Instant recordedAt;
        try (var statement = connection.prepareStatement("""
                insert into praxis_bulk.praxis_bulk_admission
                (execution_id, unit_ordinal, target_digest, expected_version, attempt_id, owner_epoch,
                 outcome, reason_code, recorded_at)
                select execution_id, ?, ?, ?, ?, owner_epoch, ?, ?, clock_timestamp()
                from praxis_bulk.praxis_bulk_execution
                where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?
                  and status='UNIT_IN_FLIGHT' and active_attempt_id=?
                  and active_attempt_ordinal=? and active_target_digest=? and active_attempt_epoch=?
                  and clock_timestamp() < deadline_at
                  and clock_timestamp() < active_unit_deadline_at
                returning recorded_at
                """)) {
            statement.setInt(1, attempt.ordinal()); statement.setString(2, attempt.targetDigest());
            statement.setString(3, evidence.target().expectedVersion()); statement.setObject(4, attempt.attemptId());
            statement.setString(5, status.name()); statement.setString(6, admission.reason().name());
            statement.setObject(7, execution.executionId()); statement.setString(8, infrastructure.namespace());
            statement.setString(9, execution.ownerId()); statement.setLong(10, attempt.epoch());
            statement.setObject(11, attempt.attemptId()); statement.setInt(12, attempt.ordinal());
            statement.setString(13, attempt.targetDigest()); statement.setLong(14, attempt.epoch());
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) throw failure(BulkDurableExecutionException.Reason.FENCED);
                recordedAt = rows.getObject(1, OffsetDateTime.class).toInstant();
                if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            }
        }
        boolean completed = attempt.ordinal() + 1 == execution.targetCount();
        boolean cancelled = !completed && execution.cancelRequestedAt() != null;
        try (var statement = connection.prepareStatement("""
                with terminal_clock as materialized (select clock_timestamp() as observed_at)
                update praxis_bulk.praxis_bulk_execution
                set next_ordinal=?, status=?, active_attempt_id=null, active_attempt_ordinal=null,
                    active_target_digest=null, active_attempt_epoch=null, active_unit_deadline_at=null,
                    terminal_reason_code=?, updated_at=terminal_clock.observed_at,
                    terminal_at=case when ? then terminal_clock.observed_at else null end
                from terminal_clock
                where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?
                  and status='UNIT_IN_FLIGHT' and active_attempt_id=? and next_ordinal=?
                """)) {
            statement.setInt(1, attempt.ordinal() + 1);
            statement.setString(2, completed ? "COMPLETED_WITH_ERRORS" : cancelled ? "STOPPED" : "RUNNING");
            statement.setString(3, cancelled ? "CANCELLED_BY_USER" : null);
            statement.setBoolean(4, completed || cancelled); statement.setObject(5, execution.executionId());
            statement.setString(6, infrastructure.namespace()); statement.setString(7, execution.ownerId());
            statement.setLong(8, attempt.epoch()); statement.setObject(9, attempt.attemptId());
            statement.setInt(10, attempt.ordinal());
            if (statement.executeUpdate() != 1) throw failure(BulkDurableExecutionException.Reason.FENCED);
        }
        return new AdmissionRecord(attempt.ordinal(), attempt.targetDigest(), evidence.target().expectedVersion(),
                attempt.attemptId(), attempt.epoch(), status, admission.reason(), recordedAt);
    }

    private void stop(Connection connection, ExecutionRow execution, Attempt attempt, BulkUnitReasonCode reason) throws SQLException {
        try (var statement = connection.prepareStatement("""
                with terminal_clock as materialized (select clock_timestamp() as observed_at)
                update praxis_bulk.praxis_bulk_execution
                set status='STOPPED', terminal_reason_code=?, updated_at=terminal_clock.observed_at, terminal_at=terminal_clock.observed_at,
                    active_attempt_id=null, active_attempt_ordinal=null, active_target_digest=null,
                    active_attempt_epoch=null, active_unit_deadline_at=null
                from terminal_clock
                where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?
                  and status='UNIT_IN_FLIGHT' and active_attempt_id=? and next_ordinal=?
                """)) {
            statement.setString(1, reason.name()); statement.setObject(2, execution.executionId());
            statement.setString(3, infrastructure.namespace()); statement.setString(4, execution.ownerId());
            statement.setLong(5, attempt.epoch()); statement.setObject(6, attempt.attemptId());
            statement.setInt(7, attempt.ordinal());
            if (statement.executeUpdate() != 1) throw failure(BulkDurableExecutionException.Reason.FENCED);
        }
    }

    private BulkExecutionSnapshot finishCancelled(Connection connection, ExecutionRow execution) throws SQLException {
        if (execution.cancelRequestedAt() == null || execution.status() != BulkDurableExecutionStatus.RUNNING
                || execution.nextOrdinal() >= execution.targetCount())
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        try (var statement = connection.prepareStatement("""
                with terminal_clock as materialized (select clock_timestamp() as observed_at)
                update praxis_bulk.praxis_bulk_execution
                set status='STOPPED', terminal_reason_code='CANCELLED_BY_USER',
                    terminal_at=terminal_clock.observed_at, updated_at=terminal_clock.observed_at
                from terminal_clock
                where execution_id=? and namespace_id=? and owner_epoch=? and status='RUNNING'
                  and cancel_requested_at is not null and next_ordinal=?
                """)) {
            statement.setObject(1, execution.executionId());
            statement.setString(2, infrastructure.namespace());
            statement.setLong(3, execution.ownerEpoch());
            statement.setInt(4, execution.nextOrdinal());
            if (statement.executeUpdate() != 1)
                throw failure(BulkDurableExecutionException.Reason.FENCED);
        }
        return snapshot(row(connection, execution.executionId(), false));
    }

    private static BulkUnitExecutionResult result(UUID executionId, int ordinal, BulkUnitOutcome outcome,
            BulkItemStatus itemStatus, BulkUnitReasonCode reason, boolean replayed, BulkExecutionSnapshot snapshot) {
        return new BulkUnitExecutionResult(executionId, ordinal, outcome, itemStatus, reason, replayed, snapshot);
    }

    private BulkExecutionSnapshot acknowledge(Connection connection, BulkExecutionControl control,
            int ordinal, Receipt receipt) throws SQLException {
        ExecutionRow execution = lockControl(connection, control);
        Receipt durable = requireReceipt(connection, execution.executionId(), ordinal);
        if (!sameReceipt(receipt, durable)) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        Evaluation evaluation = loadEvaluation(connection, execution, false);
        if (!validReceipt(execution, evaluation, durable))
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        if (execution.status() == BulkDurableExecutionStatus.RECONCILIATION_REQUIRED) {
            if (!receiptReplayable(execution, durable))
                throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
            return snapshot(execution);
        }
        if (execution.nextOrdinal() > ordinal) return snapshot(execution);
        if (execution.nextOrdinal() != ordinal
                || execution.status() != BulkDurableExecutionStatus.UNIT_COMMITTED_PENDING_ACK
                || !Objects.equals(execution.activeAttemptId(), receipt.attemptId())
                || !Objects.equals(execution.activeTargetDigest(), receipt.targetDigest())
                || !Objects.equals(execution.activeAttemptEpoch(), receipt.epoch())
                || !Objects.equals(execution.activeUnitDeadline(), receipt.unitDeadline()))
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        boolean completed = ordinal + 1 == execution.targetCount();
        boolean cancelled = !completed && execution.cancelRequestedAt() != null;
        try (var statement = connection.prepareStatement("""
                with terminal_clock as materialized (select clock_timestamp() as observed_at)
                update praxis_bulk.praxis_bulk_execution
                set next_ordinal=?, status=?, active_attempt_id=null, active_attempt_ordinal=null,
                    active_target_digest=null, active_attempt_epoch=null, active_unit_deadline_at=null,
                    terminal_reason_code=?, updated_at=terminal_clock.observed_at,
                    terminal_at=case when ? then terminal_clock.observed_at else null end
                from terminal_clock
                where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?
                  and status='UNIT_COMMITTED_PENDING_ACK' and active_attempt_id=?
                """)) {
            statement.setInt(1, ordinal + 1);
            statement.setString(2, completed ? (execution.admissionCount() > 0 ? "COMPLETED_WITH_ERRORS" : "COMPLETED")
                    : cancelled ? "STOPPED" : "RUNNING");
            statement.setString(3, cancelled ? "CANCELLED_BY_USER" : null);
            statement.setBoolean(4, completed || cancelled); statement.setObject(5, execution.executionId());
            statement.setString(6, infrastructure.namespace()); statement.setString(7, control.ownerId());
            statement.setLong(8, control.epoch()); statement.setObject(9, receipt.attemptId());
            if (statement.executeUpdate() != 1) throw failure(BulkDurableExecutionException.Reason.FENCED);
        }
        return snapshot(row(connection, execution.executionId(), false));
    }

    private BulkUnitExecutionResult resolveFailedUnit(BulkExecutionControl control, Attempt attempt,
            BulkDurableExecutionException.Reason observedReason) {
        try {
            return unitTransaction(connection -> {
                ExecutionRow execution = lockControl(connection, control);
                Optional<Receipt> receipt = findReceipt(connection, execution.executionId(), attempt.ordinal());
                Optional<AdmissionRecord> admission = findAdmission(connection, execution.executionId(), attempt.ordinal());
                if (receipt.isPresent() && admission.isPresent())
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                if (receipt.isPresent() || admission.isPresent()) {
                    // The domain transaction may have committed and only its acknowledgement was
                    // lost. Keep the pending barrier; this call must not acknowledge or continue.
                    throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
                }
                requireAttempt(execution, attempt, BulkDurableExecutionStatus.UNIT_IN_FLIGHT);
                Instant observedAt = clock(connection);
                BulkUnitReasonCode stopReason = execution.cancelRequestedAt() != null
                        ? BulkUnitReasonCode.CANCELLED_BY_USER
                        : observedReason == BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED
                        || !observedAt.isBefore(execution.deadlineAt())
                        || !observedAt.isBefore(attempt.unitDeadline())
                        ? BulkUnitReasonCode.DEADLINE_EXCEEDED : BulkUnitReasonCode.UNIT_ROLLED_BACK;
                try (var statement = connection.prepareStatement("""
                        with terminal_clock as materialized (select clock_timestamp() as observed_at)
                        update praxis_bulk.praxis_bulk_execution
                        set status='STOPPED', terminal_reason_code=?,
                            active_attempt_id=null, active_attempt_ordinal=null,
                            active_target_digest=null, active_attempt_epoch=null, active_unit_deadline_at=null,
                            updated_at=terminal_clock.observed_at, terminal_at=terminal_clock.observed_at
                        from terminal_clock
                        where execution_id=? and namespace_id=? and owner_id=? and owner_epoch=?
                          and status='UNIT_IN_FLIGHT' and active_attempt_id=?
                        """)) {
                    statement.setString(1, stopReason.name()); statement.setObject(2, execution.executionId());
                    statement.setString(3, infrastructure.namespace()); statement.setString(4, control.ownerId());
                    statement.setLong(5, control.epoch()); statement.setObject(6, attempt.attemptId());
                    if (statement.executeUpdate() != 1) throw failure(BulkDurableExecutionException.Reason.FENCED);
                }
                return result(control.executionId(), attempt.ordinal(), null, BulkItemStatus.NOT_PROCESSED,
                        stopReason, false, snapshot(row(connection, execution.executionId(), false)));
            });
        } catch (BulkDurableExecutionException error) {
            if (error.reason() == BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED) throw error;
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        } catch (RuntimeException error) {
            throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
        }
    }

    private BulkExecutionRecovery recover(Connection connection, BulkFingerprintContext scope,
            UUID executionId, String owner) throws SQLException {
        ExecutionRow execution = lockLifecycle(connection, scope, executionId);
        Evaluation evaluation = loadEvaluation(connection, execution, false);
        if (execution.atomicity() == ActionCollectionAtomicity.ATOMIC)
            return recoverAtomic(connection, execution, evaluation, owner);
        List<Receipt> receipts = receipts(connection, executionId);
        List<AdmissionRecord> admissions = admissions(connection, executionId);
        var byOrdinal = new java.util.HashMap<Integer, Object>();
        boolean receiptRowsValid = durablePrefixConsistent(receipts, admissions, execution, evaluation);
        for (Receipt receipt : receipts) {
            receiptRowsValid &= validReceipt(execution, evaluation, receipt)
                    && byOrdinal.putIfAbsent(receipt.ordinal(), receipt) == null;
        }
        for (AdmissionRecord admission : admissions) {
            receiptRowsValid &= validAdmission(execution, evaluation, admission)
                    && byOrdinal.putIfAbsent(admission.ordinal(), admission) == null;
        }
        int verifiedPrefix = 0;
        while (verifiedPrefix < execution.targetCount() && byOrdinal.containsKey(verifiedPrefix)) verifiedPrefix++;
        boolean contiguous = verifiedPrefix == byOrdinal.size();
        int durableResults = receipts.size() + admissions.size();
        int expectedReceipts = switch (execution.status()) {
            case QUEUED, RUNNING, UNIT_IN_FLIGHT, RECONCILIATION_REQUIRED, STOPPED -> execution.nextOrdinal();
            case UNIT_COMMITTED_PENDING_ACK -> execution.nextOrdinal() + 1;
            case COMPLETED, COMPLETED_WITH_ERRORS -> execution.targetCount();
        };
        boolean progressValid = durableResults == expectedReceipts && contiguous;
        if (receiptRowsValid && execution.status() == BulkDurableExecutionStatus.UNIT_COMMITTED_PENDING_ACK) {
            Receipt pending = receipts.stream().filter(value -> value.ordinal() == execution.nextOrdinal())
                    .findFirst().orElse(null);
            boolean pendingAttemptValid = pending != null
                    && Objects.equals(execution.activeAttemptId(), pending.attemptId())
                    && Objects.equals(execution.activeAttemptOrdinal(), pending.ordinal())
                    && Objects.equals(execution.activeTargetDigest(), pending.targetDigest())
                    && Objects.equals(execution.activeAttemptEpoch(), pending.epoch())
                    && Objects.equals(execution.activeUnitDeadline(), pending.unitDeadline());
            progressValid &= pendingAttemptValid;
            if (!pendingAttemptValid) verifiedPrefix = Math.min(verifiedPrefix, execution.nextOrdinal());
        }
        boolean valid = receiptRowsValid && progressValid && verifiedPrefix == durableResults;
        if ((execution.status() == BulkDurableExecutionStatus.COMPLETED
                || execution.status() == BulkDurableExecutionStatus.COMPLETED_WITH_ERRORS)
                || execution.status() == BulkDurableExecutionStatus.STOPPED) {
            if (valid) return new BulkExecutionRecovery(snapshot(execution));
        }
        long epoch = Math.addExact(execution.ownerEpoch(), 1);
        BulkDurableExecutionStatus status;
        int safePrefix = Math.min(verifiedPrefix, expectedReceipts);
        int next;
        if (execution.status() == BulkDurableExecutionStatus.RECONCILIATION_REQUIRED || !valid)
            { status = BulkDurableExecutionStatus.RECONCILIATION_REQUIRED; next = safePrefix; }
        else if (durableResults == execution.targetCount())
            { status = admissions.isEmpty() ? BulkDurableExecutionStatus.COMPLETED : BulkDurableExecutionStatus.COMPLETED_WITH_ERRORS; next = durableResults; }
        else { status = BulkDurableExecutionStatus.STOPPED; next = durableResults; }
        try (var statement = connection.prepareStatement("""
                with terminal_clock as materialized (select clock_timestamp() as observed_at)
                update praxis_bulk.praxis_bulk_execution
                set owner_id=?, owner_epoch=?, status=?, next_ordinal=?,
                    terminal_reason_code=case when ?='STOPPED' then ? else null end,
                    active_attempt_id=null, active_attempt_ordinal=null,
                    active_target_digest=null, active_attempt_epoch=null, active_unit_deadline_at=null,
                    updated_at=terminal_clock.observed_at,
                    terminal_at=case when ? in ('COMPLETED','COMPLETED_WITH_ERRORS','STOPPED') then terminal_clock.observed_at else null end
                from terminal_clock
                where execution_id=? and namespace_id=? and owner_epoch=?
                """)) {
            statement.setString(1, owner); statement.setLong(2, epoch); statement.setString(3, status.name());
            statement.setInt(4, next); statement.setString(5, status.name());
            statement.setString(6, execution.cancelRequestedAt() != null ? "CANCELLED_BY_USER" : "RECOVERY_STOPPED");
            statement.setString(7, status.name()); statement.setObject(8, executionId);
            statement.setString(9, infrastructure.namespace()); statement.setLong(10, execution.ownerEpoch());
            if (statement.executeUpdate() != 1) throw failure(BulkDurableExecutionException.Reason.FENCED);
        }
        return new BulkExecutionRecovery(snapshot(row(connection, executionId, false)));
    }

    private Evaluation loadEvaluation(Connection connection, BulkFingerprintContext scope, UUID proposalId,
            boolean lockProposal) throws SQLException {
        String lock = lockProposal ? " for share of p, e" : "";
        try (var statement = connection.prepareStatement("""
                select p.created_at, p.expires_at, p.fingerprint, p.payload,
                       p.control_generation, p.control_descriptor_fingerprint, p.control_structural_revision,
                       e.evaluation_fingerprint, e.payload, p.atomicity, p.protocol_version, p.execution_mode
                from praxis_bulk.praxis_bulk_proposal p
                join praxis_bulk.praxis_bulk_evaluation e on e.proposal_id=p.proposal_id
                  and e.input_fingerprint=p.fingerprint
                where p.proposal_id=? and p.namespace_id=? and p.subject_id=?
                  and p.resource_key=? and p.operation_id=?
                """ + lock)) {
            statement.setObject(1, proposalId); bindScope(statement, scope, 2);
            try (ResultSet rows = statement.executeQuery()) {
                return evaluation(rows, scope, proposalId);
            } catch (BulkDurableExecutionException error) { throw error; }
            catch (RuntimeException error) { throw failure(BulkDurableExecutionException.Reason.CORRUPT); }
        }
    }

    private static Evaluation evaluation(ResultSet rows, BulkFingerprintContext scope, UUID proposalId) throws SQLException {
        try {
                if (!rows.next()) throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
                BulkIntentSnapshot intent = BulkSnapshotStorageCodec.decode(rows.getBytes(4), rows.getString(3));
                if (!intent.context().atomicity().name().equals(rows.getString(10)))
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                short protocolVersion = rows.getShort(11);
                if (protocolVersion != 1 && protocolVersion != 2)
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                if (!intent.intent().path("executionMode").asText().equals(rows.getString(12))
                        || "ASYNC".equals(rows.getString(12)) && protocolVersion != 2)
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                BulkStoredProposal proposal = BulkStoredProposal.decoded(proposalId,
                        rows.getObject(1, OffsetDateTime.class).toInstant(),
                        rows.getObject(2, OffsetDateTime.class).toInstant(), intent,
                        JdbcBulkProposalStore.expectation(rows.getObject(5, Long.class), rows.getString(6), rows.getString(7)));
                BulkFingerprintContext storedScope = intent.context();
                if (!storedScope.namespaceId().equals(scope.namespaceId())
                        || !storedScope.subjectId().equals(scope.subjectId())
                        || !storedScope.resourceKey().equals(scope.resourceKey())
                        || !storedScope.operationRef().operationId().equals(scope.operationRef().operationId()))
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                BulkEvaluationSnapshot evaluation = BulkEvaluationStorageCodec.decode(proposal,
                        rows.getBytes(9), rows.getString(8));
                if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return new Evaluation(proposal, evaluation, protocolVersion);
        } catch (BulkDurableExecutionException error) { throw error; }
        catch (RuntimeException error) { throw failure(BulkDurableExecutionException.Reason.CORRUPT); }
    }

    private Evaluation loadEvaluation(Connection connection, ExecutionRow execution, boolean lock) throws SQLException {
        var operation = new org.praxisplatform.uischema.openapi.CanonicalOperationRef(null,
                execution.operationId(), "/protected", "POST");
        // Only namespace/subject/resource/operation participate in the SQL scope. The exact
        // operation path/group/schema are reloaded and verified from the protected payload below.
        BulkFingerprintContext queryScope = new BulkFingerprintContext(execution.namespaceId(), execution.subjectId(),
                execution.resourceKey(), operation, execution.structuralRevision(), execution.atomicity());
        Evaluation evaluation = loadEvaluation(connection, queryScope, execution.proposalId(), lock);
        return requireEvaluation(execution, evaluation);
    }

    private static Evaluation requireEvaluation(ExecutionRow execution, Evaluation evaluation) {
        if (!evaluation.proposal().snapshot().fingerprint().equals(execution.inputFingerprint())
                || !evaluation.snapshot().fingerprint().equals(execution.evaluationFingerprint())
                || evaluation.proposal().snapshot().context().atomicity() != execution.atomicity()
                || evaluation.protocolVersion() != execution.protocolVersion()
                || !execution.executionMode().equals(evaluation.proposal().snapshot().intent().path("executionMode").asText()))
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        return evaluation;
    }

    private void validateExecutionSubset(Evaluation evaluation) {
        JsonNode intent = evaluation.proposal().snapshot().intent();
        ActionCollectionAtomicity atomicity = evaluation.proposal().snapshot().context().atomicity();
        if ("ASYNC".equals(intent.path("executionMode").asText())) {
            validateAsynchronousSubset(evaluation);
            return;
        }
        if (!"SYNC".equals(intent.path("executionMode").asText())
                || (atomicity != ActionCollectionAtomicity.PER_ITEM && atomicity != ActionCollectionAtomicity.ATOMIC)
                || (atomicity == ActionCollectionAtomicity.ATOMIC && evaluation.protocolVersion() != 2))
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        BulkMode mode = evaluation.proposal().snapshot().mode();
        boolean itemListMode = mode == BulkMode.PER_ITEM_UPDATE || mode == BulkMode.BULK_CREATE;
        JsonNode targets = itemListMode ? intent.get("items") : intent.at("/selection/targets");
        boolean query = query(evaluation);
        if (query && (mode != BulkMode.UNIFORM_UPDATE
                || atomicity != ActionCollectionAtomicity.PER_ITEM))
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        if (!query && !itemListMode
                && !"EXPLICIT".equals(intent.at("/selection/mode").asText()))
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        if (query) {
            if (evaluation.snapshot().targets().isEmpty() || evaluation.snapshot().targets().size() > 200)
                throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        } else if (targets == null || !targets.isArray() || targets.isEmpty()
                || targets.size() != evaluation.snapshot().targets().size())
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        if (atomicity == ActionCollectionAtomicity.ATOMIC && targets.size() > 50)
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
        if (!evaluation.snapshot().hasTypedEligibility() || evaluation.snapshot().targets().stream()
                .anyMatch(target -> target.eligibility().isEmpty() || !target.eligibility().orElseThrow().isExecutable()))
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
    }

    private record ControlLock(ExecutionRow execution, JdbcBulkOperationControl.Snapshot control) { }

    private ExecutionRow lockControl(Connection connection, BulkExecutionControl control) throws SQLException {
        return lockControlSnapshot(connection, control).execution();
    }

    private ControlLock lockControlSnapshot(Connection connection, BulkExecutionControl control) throws SQLException {
        // Fixed submissions preserve capacity marker SHARE -> identity-read ->
        // namespace/global/control SHARE -> execution UPDATE order. The locked operation identity is checked independently.
        String sql = """
                select praxis_bulk.lock_capacity_marker();
                select operation_id from praxis_bulk.praxis_bulk_execution where execution_id=? and namespace_id=?;
                select e.operation_id,c.state,c.generation,c.descriptor_fingerprint,c.structural_revision
                from praxis_bulk.praxis_bulk_execution e
                left join lateral praxis_bulk.lock_operation_control(e.namespace_id,e.operation_id) c on true
                where e.execution_id=? and e.namespace_id=?;
                """ + EXECUTION_ROW_SQL + " for update";
        try (var statement = connection.prepareStatement(sql)) {
            for (int i = 1; i <= 5; i += 2) {
                statement.setObject(i, control.executionId()); statement.setString(i + 1, infrastructure.namespace());
            }
            if (!statement.execute()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            try (var rows = statement.getResultSet()) {
                if (rows == null || !rows.next())
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                rows.getString(1);
                if (rows.next())
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            }
            if (!statement.getMoreResults(java.sql.Statement.CLOSE_CURRENT_RESULT))
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            String operationId;
            try (var rows = statement.getResultSet()) {
                if (rows == null || !rows.next()) throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
                operationId = rows.getString(1);
                if (operationId == null || rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            }
            if (!statement.getMoreResults(java.sql.Statement.CLOSE_CURRENT_RESULT))
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            JdbcBulkOperationControl.Snapshot snapshot;
            try (var rows = statement.getResultSet()) {
                if (rows == null) throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
                snapshot = preparationControl(rows, operationId);
            }
            if (!statement.getMoreResults(java.sql.Statement.CLOSE_CURRENT_RESULT))
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            ExecutionRow execution;
            try (var rows = statement.getResultSet()) {
                if (rows == null || !rows.next()) throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
                execution = row(rows);
                if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            }
            if (statement.getMoreResults(java.sql.Statement.CLOSE_CURRENT_RESULT) || statement.getUpdateCount() != -1)
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            if (!infrastructure.namespace().equals(execution.namespaceId()))
                throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
            if (!operationId.equals(execution.operationId())) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            if (!control.ownerId().equals(execution.ownerId()) || control.epoch() != execution.ownerEpoch())
                throw failure(BulkDurableExecutionException.Reason.FENCED);
            return new ControlLock(execution, snapshot);
        }
    }

    private Evaluation loadAtomicApplyPrefix(Connection connection, ControlLock locked, AtomicAttempt attempt)
            throws SQLException {
        ExecutionRow execution = locked.execution();
        Instant deadline = min(execution.deadlineAt(), attempt.unitDeadline());
        var operation = new org.praxisplatform.uischema.openapi.CanonicalOperationRef(null,
                execution.operationId(), "/protected", "POST");
        BulkFingerprintContext queryScope = new BulkFingerprintContext(execution.namespaceId(), execution.subjectId(),
                execution.resourceKey(), operation, execution.structuralRevision(), execution.atomicity());
        String sql = String.join(";\n",
                """
                select attempt_id,owner_epoch,set_digest,target_count,effect_count,effect_digest,
                       confirmed_at,unit_deadline_at
                  from praxis_bulk.praxis_bulk_atomic_receipt where execution_id=?
                """,
                """
                select p.created_at, p.expires_at, p.fingerprint, p.payload,
                       p.control_generation, p.control_descriptor_fingerprint, p.control_structural_revision,
                       e.evaluation_fingerprint, e.payload, p.atomicity, p.protocol_version, p.execution_mode
                from praxis_bulk.praxis_bulk_proposal p
                join praxis_bulk.praxis_bulk_evaluation e on e.proposal_id=p.proposal_id
                  and e.input_fingerprint=p.fingerprint
                where p.proposal_id=? and p.namespace_id=? and p.subject_id=?
                  and p.resource_key=? and p.operation_id=?
                """,
                """
                select ordinal, evaluation_fingerprint, wire_identity, wire_identity_digest,
                       expected_version, target_count, target_digest
                  from praxis_bulk.praxis_bulk_target_manifest
                 where proposal_id=? order by ordinal
                """,
                DEADLINE_BUDGET_SQL);
        try (var statement = connection.prepareStatement(sql)) {
            statement.setObject(1, execution.executionId());
            statement.setObject(2, execution.proposalId());
            bindScope(statement, queryScope, 3);
            statement.setObject(7, execution.proposalId());
            statement.setObject(8, deadline.atOffset(ZoneOffset.UTC));
            statement.setLong(9, CONTROL_LOCK_BUDGET.toMillis());
            var batch = new JdbcBulkUnitBatch(statement);
            AtomicHeader existingHeader = batch.rows(rows -> {
                if (!rows.next()) return null;
                AtomicHeader header = new AtomicHeader((UUID) rows.getObject(1), rows.getLong(2),
                        rows.getString(3), rows.getInt(4), rows.getInt(5), rows.getString(6),
                        rows.getObject(7, OffsetDateTime.class).toInstant(),
                        rows.getObject(8, OffsetDateTime.class).toInstant());
                if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return header;
            });
            if (existingHeader != null)
                throw failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED);
            if (execution.cancelRequestedAt() != null)
                throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
            Evaluation evaluation = requireEvaluation(execution,
                    batch.rows(rows -> evaluation(rows, queryScope, execution.proposalId())));
            validateExecutionSubset(evaluation);
            batch.rows(rows -> {
                BulkOrdinalManifest.validateRows(rows, evaluation.snapshot());
                return null;
            });
            if (!attempt.setDigest().equals(atomicSetDigest(evaluation)))
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            requireReadyControlFence(locked.control(), execution, evaluation);
            batch.rows(rows -> {
                requireRemaining(rows);
                return null;
            });
            batch.end();
            return evaluation;
        }
    }

    /** Same lifecycle lock order as V9 retention, without requiring a READY descriptor. */
    private ExecutionRow lockLifecycle(Connection connection, BulkFingerprintContext scope,
            UUID executionId) throws SQLException {
        JdbcBulkCapacityOccupancy.lockMarker(connection);
        BulkExecutionSnapshot candidate = findScoped(connection, scope, executionId, false)
                .orElseThrow(() -> failure(BulkDurableExecutionException.Reason.NOT_FOUND));
        String subjectDigest = BulkScopeDigests.subjectQuotaDigest(
                infrastructure.deploymentId(), scope.subjectId());
        try (var statement = connection.prepareStatement("""
                select 1 from praxis_bulk.praxis_bulk_namespace_binding
                where namespace_id=? and deployment_id=? for share
                """)) {
            statement.setString(1, scope.namespaceId());
            statement.setString(2, infrastructure.deploymentId());
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next() || rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            }
        }
        if (JdbcBulkOperationControl.lockForAdmission(connection, scope.namespaceId(),
                scope.operationRef().operationId()) == null)
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        try (var statement = connection.prepareStatement("""
                select 1 from praxis_bulk.praxis_bulk_deployment_bucket
                where deployment_id=? for update
                """)) {
            statement.setString(1, infrastructure.deploymentId());
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next() || rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            }
        }
        try (var statement = connection.prepareStatement("""
                select 1 from praxis_bulk.praxis_bulk_subject_bucket
                where deployment_id=? and subject_scope_digest_version=?
                  and subject_scope_digest=? for update
                """)) {
            statement.setString(1, infrastructure.deploymentId());
            statement.setInt(2, BulkScopeDigests.VERSION);
            statement.setString(3, subjectDigest);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next() || rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            }
        }
        try (var statement = connection.prepareStatement("""
                select 1 from praxis_bulk.praxis_bulk_proposal
                where proposal_id=? and namespace_id=? and subject_id=?
                  and resource_key=? and operation_id=? for update
                """)) {
            statement.setObject(1, candidate.proposalId());
            bindScope(statement, scope, 2);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next() || rows.next()) throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
            }
        }
        ExecutionRow execution = row(connection, executionId, true);
        if (!candidate.proposalId().equals(execution.proposalId())
                || !scope.namespaceId().equals(execution.namespaceId())
                || !scope.subjectId().equals(execution.subjectId())
                || !scope.resourceKey().equals(execution.resourceKey())
                || !scope.operationRef().operationId().equals(execution.operationId()))
            throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
        try (var statement = connection.prepareStatement("""
                select 1 from praxis_bulk.praxis_bulk_allocation
                where execution_id=? and namespace_id=? and deployment_id=?
                  and subject_scope_digest_version=? and subject_scope_digest=?
                  and kind in ('EXECUTION_ACTIVE','EXECUTION_ASYNC')
                """)) {
            statement.setObject(1, executionId);
            statement.setString(2, scope.namespaceId());
            statement.setString(3, infrastructure.deploymentId());
            statement.setInt(4, BulkScopeDigests.VERSION);
            statement.setString(5, subjectDigest);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next() || rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            }
        }
        validateReadAllocations(connection, scope, execution);
        return execution;
    }

    private void requireReadyControlFence(Connection connection, ExecutionRow execution, Evaluation evaluation)
            throws SQLException {
        JdbcBulkOperationControl.Snapshot current = JdbcBulkOperationControl.lockForAdmission(connection,
                execution.namespaceId(), execution.operationId());
        requireReadyControlFence(current, execution, evaluation);
    }

    private static void requireReadyControlFence(JdbcBulkOperationControl.Snapshot current, ExecutionRow execution, Evaluation evaluation) {
        BulkOperationControlExpectation proposal = evaluation.proposal().controlExpectation();
        if (current == null || !current.ready() || proposal == null
                || execution.controlGeneration() == null || execution.controlDescriptorFingerprint() == null
                || current.generation() != proposal.generation()
                || current.generation() != execution.controlGeneration()
                || !proposal.descriptorFingerprint().equals(current.descriptorFingerprint())
                || !proposal.descriptorFingerprint().equals(execution.controlDescriptorFingerprint())
                || !proposal.structuralRevision().equals(current.structuralRevision())
                || !proposal.structuralRevision().equals(execution.structuralRevision()))
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
    }

    private Optional<BulkExecutionSnapshot> findScoped(Connection connection, BulkFingerprintContext scope,
            UUID executionId, boolean lock) throws SQLException {
        return findScopedRow(connection, scope, executionId, lock).map(JdbcBulkDurableExecution::snapshot);
    }

    private Optional<ExecutionRow> findScopedRow(Connection connection, BulkFingerprintContext scope,
            UUID executionId, boolean lock) throws SQLException {
        String suffix = lock ? " for update" : "";
        try (var statement = connection.prepareStatement("""
                select e.*, (case when e.atomicity='ATOMIC' then
                            (select count(*) from praxis_bulk.praxis_bulk_atomic_item_result r
                             where r.execution_id=e.execution_id)
                        else (select count(*) from praxis_bulk.praxis_bulk_item_receipt r
                             where r.execution_id=e.execution_id) end) receipt_count,
                       (select count(*) from praxis_bulk.praxis_bulk_admission a where a.execution_id=e.execution_id) admission_count
                from praxis_bulk.praxis_bulk_execution e
                where e.execution_id=? and e.namespace_id=? and e.subject_id=?
                  and e.resource_key=? and e.operation_id=?
                """ + suffix)) {
            statement.setObject(1, executionId); bindScope(statement, scope, 2);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) return Optional.empty();
                ExecutionRow value = row(rows);
                if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return Optional.of(value);
            }
        }
    }

    static String scopedTombstone(Connection connection, BulkFingerprintContext scope,
            UUID executionId) throws SQLException {
        return scopedTombstone(connection, scope.namespaceId(), scope.subjectId(), scope.resourceKey(),
                scope.operationRef().operationId(), executionId);
    }

    static String scopedTombstone(Connection connection, String namespaceId, String subjectId,
            String resourceKey, String operationId, UUID executionId) throws SQLException {
        String digest = BulkScopeDigests.authorizationScopeDigest(namespaceId, subjectId,
                resourceKey, operationId);
        try (var statement = connection.prepareStatement("""
                select terminal_status from praxis_bulk.praxis_bulk_tombstone
                where execution_id=? and namespace_id=?
                  and authorization_scope_digest_version=? and authorization_scope_digest=?
                  and resource_key=? and operation_id=?
                """)) {
            statement.setObject(1, executionId);
            statement.setString(2, namespaceId);
            statement.setInt(3, BulkScopeDigests.VERSION);
            statement.setString(4, digest);
            statement.setString(5, resourceKey);
            statement.setString(6, operationId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) return null;
                String terminal = rows.getString(1);
                if (!List.of("COMPLETED", "COMPLETED_WITH_ERRORS", "STOPPED", "CANCELLED").contains(terminal)
                        || rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return terminal;
            }
        }
    }

    static String scopedProposalTombstone(Connection connection, String namespaceId, String subjectId,
            String resourceKey, String operationId, UUID proposalId) throws SQLException {
        String digest = BulkScopeDigests.authorizationScopeDigest(namespaceId, subjectId,
                resourceKey, operationId);
        try (var statement = connection.prepareStatement("""
                select terminal_status from praxis_bulk.praxis_bulk_tombstone
                where proposal_id=? and namespace_id=?
                  and authorization_scope_digest_version=? and authorization_scope_digest=?
                  and resource_key=? and operation_id=?
                """)) {
            statement.setObject(1, proposalId);
            statement.setString(2, namespaceId);
            statement.setInt(3, BulkScopeDigests.VERSION);
            statement.setString(4, digest);
            statement.setString(5, resourceKey);
            statement.setString(6, operationId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) return null;
                String terminalStatus = rows.getString(1);
                if (!List.of("COMPLETED", "COMPLETED_WITH_ERRORS", "STOPPED", "CANCELLED")
                        .contains(terminalStatus) || rows.next())
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return terminalStatus;
            }
        }
    }

    private static void validateReadState(ExecutionRow execution, Evaluation evaluation,
            List<Receipt> receipts, List<AdmissionRecord> admissions) {
        if (execution.status() == BulkDurableExecutionStatus.QUEUED
                && (!"ASYNC".equals(execution.executionMode()) || execution.nextOrdinal() != 0
                    || execution.ownerEpoch() != 1 || !receipts.isEmpty() || !admissions.isEmpty()))
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        boolean active = execution.status() == BulkDurableExecutionStatus.UNIT_IN_FLIGHT
                || execution.status() == BulkDurableExecutionStatus.UNIT_COMMITTED_PENDING_ACK;
        if (active) {
            if (execution.activeAttemptId() == null || execution.activeAttemptOrdinal() == null
                    || execution.activeAttemptOrdinal() != execution.nextOrdinal()
                    || execution.nextOrdinal() < 0
                    || execution.nextOrdinal() >= evaluation.snapshot().targets().size()
                    || execution.activeUnitDeadline() == null
                    || execution.activeUnitDeadline().isAfter(execution.deadlineAt()))
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            var evidence = evaluation.snapshot().targets().get(execution.nextOrdinal());
            if (!targetDigest(evaluation, execution.nextOrdinal(), evidence)
                    .equals(execution.activeTargetDigest()))
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        } else if (execution.status() != BulkDurableExecutionStatus.RECONCILIATION_REQUIRED
                && execution.activeAttemptId() != null) {
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        }
        if (execution.status() == BulkDurableExecutionStatus.STOPPED
                && (execution.nextOrdinal() >= execution.targetCount()
                    || execution.terminalReasonCode() == null))
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        if (execution.status() == BulkDurableExecutionStatus.COMPLETED && !admissions.isEmpty())
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        if (execution.status() == BulkDurableExecutionStatus.COMPLETED_WITH_ERRORS && admissions.isEmpty())
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        if (receipts.size() + admissions.size() > execution.targetCount())
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
    }

    /** Reconciliation may retain a structurally valid but unacknowledged suffix. */
    private static boolean readEvidenceConsistent(List<Receipt> receipts, List<AdmissionRecord> admissions,
            ExecutionRow execution, Evaluation evaluation) {
        if (execution.status() != BulkDurableExecutionStatus.RECONCILIATION_REQUIRED)
            return durablePrefixConsistent(receipts, admissions, execution, evaluation);
        if (receipts.size() + admissions.size() > execution.targetCount()) return false;
        var byOrdinal = new java.util.HashMap<Integer, Object>();
        for (Receipt receipt : receipts) {
            if (!validReceipt(execution, evaluation, receipt)
                    || byOrdinal.putIfAbsent(receipt.ordinal(), receipt) != null) return false;
        }
        for (AdmissionRecord admission : admissions) {
            if (!validAdmission(execution, evaluation, admission)
                    || byOrdinal.putIfAbsent(admission.ordinal(), admission) != null) return false;
        }
        for (int ordinal = 0; ordinal < execution.nextOrdinal(); ordinal++) {
            Object certified = byOrdinal.get(ordinal);
            if (certified instanceof Receipt receipt) {
                if (!receiptReplayable(execution, receipt)) return false;
            } else if (certified instanceof AdmissionRecord admission) {
                if (!admissionReplayable(execution, admission)) return false;
            } else return false;
        }
        return true;
    }

    private record ReadInspectionBatch(List<Receipt> receipts, List<AdmissionRecord> admissions) { }

    private ReadInspectionBatch readInspectionBatch(Connection connection, BulkFingerprintContext scope,
            ExecutionRow execution, Evaluation evaluation) throws SQLException {
        String digest = BulkScopeDigests.authorizationScopeDigest(scope.namespaceId(), scope.subjectId(),
                scope.resourceKey(), scope.operationRef().operationId());
        String sql = String.join(";\n",
                """
                select terminal_status from praxis_bulk.praxis_bulk_tombstone
                where execution_id=? and namespace_id=?
                  and authorization_scope_digest_version=? and authorization_scope_digest=?
                  and resource_key=? and operation_id=?
                """,
                """
                select ordinal, evaluation_fingerprint, wire_identity, wire_identity_digest,
                       expected_version, target_count, target_digest
                  from praxis_bulk.praxis_bulk_target_manifest
                 where proposal_id=? order by ordinal
                """,
                """
                select unit_ordinal, target_digest, expected_version, attempt_id, owner_epoch,
                       outcome, confirmed_at, unit_deadline_at
                  from praxis_bulk.praxis_bulk_item_receipt where execution_id=? order by unit_ordinal
                """,
                """
                select unit_ordinal, target_digest, expected_version, attempt_id, owner_epoch,
                       outcome, reason_code, recorded_at
                  from praxis_bulk.praxis_bulk_admission where execution_id=? order by unit_ordinal
                """,
                """
                select kind, state, namespace_id, deployment_id,
                       subject_scope_digest_version, subject_scope_digest,
                       authorization_scope_digest_version, authorization_scope_digest,
                       proposal_id, execution_id
                  from praxis_bulk.praxis_bulk_allocation
                 where proposal_id=? or execution_id=?
                """,
                """
                select s.token_id,s.capacity_class,s.current_owner_epoch,s.occupancy_sequence,
                       h.execution_id,h.owner_epoch
                  from praxis_bulk.praxis_bulk_capacity_slot s
                  left join praxis_bulk.praxis_bulk_capacity_occupation h
                    on h.token_id=s.token_id and h.occupancy_sequence=s.occupancy_sequence
                 where s.current_execution_id=?
                """);
        try (var statement = connection.prepareStatement(sql)) {
            statement.setObject(1, execution.executionId());
            statement.setString(2, scope.namespaceId());
            statement.setInt(3, BulkScopeDigests.VERSION);
            statement.setString(4, digest);
            statement.setString(5, scope.resourceKey());
            statement.setString(6, scope.operationRef().operationId());
            statement.setObject(7, evaluation.snapshot().proposal().id());
            statement.setObject(8, execution.executionId());
            statement.setObject(9, execution.executionId());
            statement.setObject(10, execution.proposalId());
            statement.setObject(11, execution.executionId());
            statement.setObject(12, execution.executionId());
            var batch = new JdbcBulkUnitBatch(statement);
            batch.rows(rows -> {
                if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return null;
            });
            batch.rows(rows -> {
                try {
                    BulkOrdinalManifest.validateRows(rows, evaluation.snapshot());
                } catch (RuntimeException invalid) {
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                }
                return null;
            });
            List<Receipt> receipts = batch.rows(rows -> {
                var values = new ArrayList<Receipt>();
                while (rows.next()) values.add(receipt(rows));
                return List.copyOf(values);
            });
            List<AdmissionRecord> admissions = batch.rows(rows -> {
                var values = new ArrayList<AdmissionRecord>();
                while (rows.next()) values.add(admission(rows));
                return List.copyOf(values);
            });
            batch.rows(rows -> {
                validateReadAllocationRows(rows, scope, execution);
                return null;
            });
            batch.rows(rows -> {
                validateReadOccupancyRows(rows, execution);
                return null;
            });
            batch.end();
            return new ReadInspectionBatch(receipts, admissions);
        }
    }

    private void validateReadAllocations(Connection connection, BulkFingerprintContext scope,
            ExecutionRow execution) throws SQLException {
        try (var statement = connection.prepareStatement("""
                select kind, state, namespace_id, deployment_id,
                       subject_scope_digest_version, subject_scope_digest,
                       authorization_scope_digest_version, authorization_scope_digest,
                       proposal_id, execution_id
                from praxis_bulk.praxis_bulk_allocation
                where proposal_id=? or execution_id=?
                """)) {
            statement.setObject(1, execution.proposalId());
            statement.setObject(2, execution.executionId());
            try (ResultSet rows = statement.executeQuery()) {
                validateReadAllocationRows(rows, scope, execution);
            }
        }
        validateReadOccupancy(connection, execution);
    }

    private void validateReadAllocationRows(ResultSet rows, BulkFingerprintContext scope,
            ExecutionRow execution) throws SQLException {
        String subjectDigest = BulkScopeDigests.subjectQuotaDigest(infrastructure.deploymentId(), scope.subjectId());
        String authorizationDigest = BulkScopeDigests.authorizationScopeDigest(scope.namespaceId(),
                scope.subjectId(), scope.resourceKey(), scope.operationRef().operationId());
        boolean proposal = false, active = false;
        int count = 0;
        while (rows.next()) {
            count++;
            if (count > 2 || !scope.namespaceId().equals(rows.getString(3))
                    || !infrastructure.deploymentId().equals(rows.getString(4))
                    || rows.getInt(5) != BulkScopeDigests.VERSION
                    || !subjectDigest.equals(rows.getString(6))
                    || rows.getInt(7) != BulkScopeDigests.VERSION
                    || !authorizationDigest.equals(rows.getString(8)))
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            if ("PROPOSAL_PENDING".equals(rows.getString(1))
                    && "CONSUMED".equals(rows.getString(2))
                    && execution.proposalId().equals(rows.getObject(9, UUID.class))
                    && rows.getObject(10, UUID.class) == null) proposal = true;
            else if (("ASYNC".equals(execution.executionMode()) ? "EXECUTION_ASYNC" : "EXECUTION_ACTIVE").equals(rows.getString(1))
                    && execution.executionId().equals(rows.getObject(10, UUID.class))
                    && rows.getObject(9, UUID.class) == null
                    && (terminal(execution.status()) ? "RELEASED"
                        : execution.status() == BulkDurableExecutionStatus.QUEUED ? "QUEUED" : "ACTIVE").equals(rows.getString(2))) active = true;
            else throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        }
        if (count != 2 || !proposal || !active)
            throw failure(BulkDurableExecutionException.Reason.CORRUPT);
    }

    private static void requireSynchronous(Evaluation evaluation) {
        if (!"SYNC".equals(evaluation.proposal().snapshot().intent().path("executionMode").asText()))
            throw failure(BulkDurableExecutionException.Reason.NOT_EXECUTABLE);
    }

    private static void validateReadOccupancy(Connection connection, ExecutionRow execution) throws SQLException {
        try (var statement = connection.prepareStatement("""
                select s.token_id,s.capacity_class,s.current_owner_epoch,s.occupancy_sequence,
                    h.execution_id,h.owner_epoch
                from praxis_bulk.praxis_bulk_capacity_slot s
                left join praxis_bulk.praxis_bulk_capacity_occupation h
                    on h.token_id=s.token_id and h.occupancy_sequence=s.occupancy_sequence
                where s.current_execution_id=?
                """)) {
            statement.setObject(1, execution.executionId());
            try (var rows = statement.executeQuery()) {
                validateReadOccupancyRows(rows, execution);
            }
        }
    }

    private static void validateReadOccupancyRows(ResultSet rows, ExecutionRow execution) throws SQLException {
        int count = 0;
        while (rows.next()) {
            count++;
            boolean queued = execution.status() == BulkDurableExecutionStatus.QUEUED;
            if (!"ASYNC".equals(execution.executionMode()) || terminal(execution.status()) || count > 1
                    || !(queued ? execution.queueTokenId() : execution.activeTokenId()).equals(rows.getObject(1, UUID.class))
                    || !(queued ? "QUEUE" : "ACTIVE").equals(rows.getString(2))
                    || execution.ownerEpoch() != rows.getLong(3) || rows.getLong(4) < 1
                    || !execution.executionId().equals(rows.getObject(5, UUID.class))
                    || rows.getLong(6) < 1 || rows.getLong(6) > execution.ownerEpoch())
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
        }
        int expected = "ASYNC".equals(execution.executionMode()) && !terminal(execution.status()) ? 1 : 0;
        if (count != expected) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
    }

    private static Instant[] executionTimes(Connection connection, ExecutionRow execution) throws SQLException {
        if (execution.createdAt() != null && execution.updatedAt() != null) {
            if (execution.updatedAt().isBefore(execution.createdAt()))
                throw failure(BulkDurableExecutionException.Reason.CORRUPT);
            return new Instant[]{execution.createdAt(), execution.updatedAt(), execution.terminalAt()};
        }
        return readExecutionTimes(connection, execution.executionId());
    }

    private static Instant[] readExecutionTimes(Connection connection, UUID executionId) throws SQLException {
        try (var statement = connection.prepareStatement("""
                select created_at, updated_at, terminal_at from praxis_bulk.praxis_bulk_execution
                where execution_id=?
                """)) {
            statement.setObject(1, executionId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                Instant created = rows.getObject(1, OffsetDateTime.class).toInstant();
                Instant updated = rows.getObject(2, OffsetDateTime.class).toInstant();
                OffsetDateTime terminal = rows.getObject(3, OffsetDateTime.class);
                if (rows.next() || updated.isBefore(created))
                    throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return new Instant[]{created, updated, terminal == null ? null : terminal.toInstant()};
            }
        }
    }

    private static final String EXECUTION_ROW_SQL = """
                select e.*, (case when e.atomicity='ATOMIC' then
                            (select count(*) from praxis_bulk.praxis_bulk_atomic_item_result r
                             where r.execution_id=e.execution_id)
                        else (select count(*) from praxis_bulk.praxis_bulk_item_receipt r
                             where r.execution_id=e.execution_id) end) receipt_count,
                       (select count(*) from praxis_bulk.praxis_bulk_admission a where a.execution_id=e.execution_id) admission_count
                from praxis_bulk.praxis_bulk_execution e where e.execution_id=? and e.namespace_id=?
                """;

    private ExecutionRow row(Connection connection, UUID executionId, boolean lock) throws SQLException {
        String suffix = lock ? " for update" : "";
        try (var statement = connection.prepareStatement(EXECUTION_ROW_SQL + suffix)) {
            statement.setObject(1, executionId); statement.setString(2, infrastructure.namespace());
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) throw failure(BulkDurableExecutionException.Reason.NOT_FOUND);
                ExecutionRow value = row(rows);
                if (rows.next()) throw failure(BulkDurableExecutionException.Reason.CORRUPT);
                return value;
            }
        }
    }

    private static ExecutionRow row(ResultSet rows) throws SQLException {
        OffsetDateTime created = rows.getObject("created_at", OffsetDateTime.class);
        OffsetDateTime updated = rows.getObject("updated_at", OffsetDateTime.class);
        OffsetDateTime terminal = rows.getObject("terminal_at", OffsetDateTime.class);
        return new ExecutionRow(rows.getObject("execution_id", UUID.class), rows.getObject("proposal_id", UUID.class),
                rows.getString("namespace_id"), rows.getString("subject_id"), rows.getString("resource_key"),
                rows.getString("operation_id"), rows.getString("reservation_fingerprint"),
                rows.getString("input_fingerprint"), rows.getString("evaluation_fingerprint"),
                rows.getString("structural_revision"), rows.getObject("control_generation", Long.class),
                rows.getString("control_descriptor_fingerprint"), rows.getString("owner_id"), rows.getLong("owner_epoch"),
                BulkDurableExecutionStatus.valueOf(rows.getString("status")), rows.getInt("next_ordinal"),
                rows.getInt("target_count"), rows.getObject("deadline_at", OffsetDateTime.class).toInstant(),
                rows.getObject("active_attempt_id", UUID.class), rows.getObject("active_attempt_ordinal", Integer.class),
                rows.getString("active_target_digest"), rows.getObject("active_attempt_epoch", Long.class),
                rows.getObject("active_unit_deadline_at", OffsetDateTime.class) == null ? null
                        : rows.getObject("active_unit_deadline_at", OffsetDateTime.class).toInstant(),
                rows.getInt("receipt_count"), rows.getInt("admission_count"),
                rows.getString("terminal_reason_code") == null ? null : BulkUnitReasonCode.valueOf(rows.getString("terminal_reason_code")),
                rows.getObject("cancel_requested_at", OffsetDateTime.class) == null ? null
                        : rows.getObject("cancel_requested_at", OffsetDateTime.class).toInstant(),
                ActionCollectionAtomicity.valueOf(rows.getString("atomicity")), rows.getShort("protocol_version"),
                rows.getString("active_set_digest"), rows.getString("execution_mode"),
                rows.getObject("queue_token_id", UUID.class), rows.getObject("active_token_id", UUID.class),
                created == null ? null : created.toInstant(),
                updated == null ? null : updated.toInstant(),
                terminal == null ? null : terminal.toInstant());
    }

    private static BulkExecutionSnapshot snapshot(ExecutionRow row) {
        return new BulkExecutionSnapshot(row.executionId(), row.proposalId(), row.status(), row.nextOrdinal(),
                row.targetCount(), row.receiptCount(), row.admissionCount(), row.deadlineAt(),
                new BulkExecutionControl(row.executionId(), row.ownerId(), row.ownerEpoch()),
                row.terminalReasonCode(), row.cancelRequestedAt());
    }

    private Optional<Receipt> findReceipt(Connection connection, UUID executionId, int ordinal) throws SQLException {
        try (var statement = connection.prepareStatement("""
                select unit_ordinal, target_digest, expected_version, attempt_id, owner_epoch,
                       outcome, confirmed_at, unit_deadline_at
                from praxis_bulk.praxis_bulk_item_receipt
                where execution_id=? and unit_ordinal=?
                """)) {
            statement.setObject(1, executionId); statement.setInt(2, ordinal);
            try (ResultSet rows = statement.executeQuery()) {
                return optionalReceipt(rows);
            }
        }
    }

    private Optional<AdmissionRecord> findAdmission(Connection connection, UUID executionId, int ordinal) throws SQLException {
        try (var statement = connection.prepareStatement("""
                select unit_ordinal, target_digest, expected_version, attempt_id, owner_epoch,
                       outcome, reason_code, recorded_at
                from praxis_bulk.praxis_bulk_admission where execution_id=? and unit_ordinal=?
                """)) {
            statement.setObject(1, executionId); statement.setInt(2, ordinal);
            try (ResultSet rows = statement.executeQuery()) {
                return optionalAdmission(rows);
            }
        }
    }

    private static Optional<Receipt> optionalReceipt(ResultSet rows) throws SQLException {
        if (!rows.next()) return Optional.empty();
        Receipt value = receipt(rows); noMore(rows); return Optional.of(value);
    }

    private static Optional<AdmissionRecord> optionalAdmission(ResultSet rows) throws SQLException {
        if (!rows.next()) return Optional.empty();
        AdmissionRecord value = admission(rows); noMore(rows); return Optional.of(value);
    }

    private Receipt requireReceipt(Connection connection, UUID executionId, int ordinal) throws SQLException {
        return findReceipt(connection, executionId, ordinal)
                .orElseThrow(() -> failure(BulkDurableExecutionException.Reason.RECONCILIATION_REQUIRED));
    }

    private List<Receipt> receipts(Connection connection, UUID executionId) throws SQLException {
        var values = new java.util.ArrayList<Receipt>();
        try (var statement = connection.prepareStatement("""
                select unit_ordinal, target_digest, expected_version, attempt_id, owner_epoch,
                       outcome, confirmed_at, unit_deadline_at
                from praxis_bulk.praxis_bulk_item_receipt where execution_id=? order by unit_ordinal
                """)) {
            statement.setObject(1, executionId);
            try (ResultSet rows = statement.executeQuery()) { while (rows.next()) values.add(receipt(rows)); }
        }
        return List.copyOf(values);
    }

    private List<AdmissionRecord> admissions(Connection connection, UUID executionId) throws SQLException {
        var values = new ArrayList<AdmissionRecord>();
        try (var statement = connection.prepareStatement("""
                select unit_ordinal, target_digest, expected_version, attempt_id, owner_epoch,
                       outcome, reason_code, recorded_at
                from praxis_bulk.praxis_bulk_admission where execution_id=? order by unit_ordinal
                """)) {
            statement.setObject(1, executionId);
            try (ResultSet rows = statement.executeQuery()) { while (rows.next()) values.add(new AdmissionRecord(
                    rows.getInt(1), rows.getString(2), rows.getString(3), rows.getObject(4, UUID.class), rows.getLong(5),
                    BulkItemStatus.valueOf(rows.getString(6)), BulkUnitReasonCode.valueOf(rows.getString(7)),
                    rows.getObject(8, OffsetDateTime.class).toInstant())); }
        }
        return List.copyOf(values);
    }

    private boolean durablePrefixConsistent(Connection connection, ExecutionRow execution, Evaluation evaluation)
            throws SQLException {
        return durablePrefixConsistent(receipts(connection, execution.executionId()),
                admissions(connection, execution.executionId()), execution, evaluation);
    }

    private static boolean durablePrefixConsistent(List<Receipt> receipts, List<AdmissionRecord> admissions,
            ExecutionRow execution, Evaluation evaluation) {
        if (receipts.size() + admissions.size() > execution.targetCount()) return false;
        var byOrdinal = new java.util.HashMap<Integer, Object>();
        for (Receipt receipt : receipts) {
            if (!validReceipt(execution, evaluation, receipt)
                    || !receiptReplayable(execution, receipt)
                    || byOrdinal.putIfAbsent(receipt.ordinal(), receipt) != null) return false;
        }
        for (AdmissionRecord admission : admissions) {
            if (!validAdmission(execution, evaluation, admission)
                    || !admissionReplayable(execution, admission)
                    || byOrdinal.putIfAbsent(admission.ordinal(), admission) != null) return false;
        }
        int prefix = 0;
        while (prefix < execution.targetCount() && byOrdinal.containsKey(prefix)) prefix++;
        if (prefix != byOrdinal.size()) return false;
        int expected = switch (execution.status()) {
            case UNIT_COMMITTED_PENDING_ACK -> execution.nextOrdinal() + 1;
            case COMPLETED, COMPLETED_WITH_ERRORS -> execution.targetCount();
            case QUEUED, RUNNING, UNIT_IN_FLIGHT, RECONCILIATION_REQUIRED, STOPPED -> execution.nextOrdinal();
        };
        if (byOrdinal.size() != expected) return false;
        if (execution.status() == BulkDurableExecutionStatus.UNIT_COMMITTED_PENDING_ACK) {
            Object pending = byOrdinal.get(execution.nextOrdinal());
            if (!(pending instanceof Receipt receipt)
                    || !Objects.equals(execution.activeAttemptId(), receipt.attemptId())
                    || !Objects.equals(execution.activeAttemptOrdinal(), receipt.ordinal())
                    || !Objects.equals(execution.activeTargetDigest(), receipt.targetDigest())
                    || !Objects.equals(execution.activeAttemptEpoch(), receipt.epoch())
                    || !Objects.equals(execution.activeUnitDeadline(), receipt.unitDeadline())) return false;
        }
        if (execution.status() == BulkDurableExecutionStatus.COMPLETED && !admissions.isEmpty()) return false;
        if (execution.status() == BulkDurableExecutionStatus.COMPLETED_WITH_ERRORS && admissions.isEmpty()) return false;
        return true;
    }

    private static Receipt receipt(ResultSet rows) throws SQLException {
        return new Receipt(rows.getInt(1), rows.getString(2), rows.getString(3),
                rows.getObject(4, UUID.class), rows.getLong(5), BulkUnitOutcome.valueOf(rows.getString(6)),
                rows.getObject(7, OffsetDateTime.class).toInstant(),
                rows.getObject(8, OffsetDateTime.class) == null ? null
                        : rows.getObject(8, OffsetDateTime.class).toInstant());
    }

    private static boolean sameReceipt(Receipt first, Receipt second) {
        return first.ordinal() == second.ordinal() && first.epoch() == second.epoch()
                && first.targetDigest().equals(second.targetDigest())
                && first.expectedVersion().equals(second.expectedVersion())
                && first.attemptId().equals(second.attemptId()) && first.outcome() == second.outcome()
                && first.confirmedAt().equals(second.confirmedAt())
                && Objects.equals(first.unitDeadline(), second.unitDeadline());
    }

    private static boolean sameAdmission(AdmissionRecord first, AdmissionRecord second) {
        return first.ordinal() == second.ordinal() && first.epoch() == second.epoch()
                && first.targetDigest().equals(second.targetDigest())
                && first.expectedVersion().equals(second.expectedVersion())
                && first.attemptId().equals(second.attemptId()) && first.status() == second.status()
                && first.reasonCode() == second.reasonCode() && first.recordedAt().equals(second.recordedAt());
    }

    private static boolean admissionReplayable(ExecutionRow execution, AdmissionRecord admission) {
        return admission.ordinal() >= 0 && admission.ordinal() < execution.nextOrdinal()
                && admission.epoch() > 0 && admission.epoch() <= execution.ownerEpoch()
                && (execution.status() == BulkDurableExecutionStatus.RUNNING
                    || execution.status() == BulkDurableExecutionStatus.UNIT_IN_FLIGHT
                    || execution.status() == BulkDurableExecutionStatus.UNIT_COMMITTED_PENDING_ACK
                    || execution.status() == BulkDurableExecutionStatus.COMPLETED_WITH_ERRORS
                    || execution.status() == BulkDurableExecutionStatus.STOPPED
                    || execution.status() == BulkDurableExecutionStatus.RECONCILIATION_REQUIRED);
    }

    private static boolean validReceipt(ExecutionRow execution, Evaluation evaluation, Receipt receipt) {
        if (receipt.ordinal() < 0 || receipt.ordinal() >= evaluation.snapshot().targets().size()
                || receipt.epoch() < 1 || receipt.epoch() > execution.ownerEpoch()
                || !receipt.confirmedAt().isBefore(execution.deadlineAt())) return false;
        if (receipt.unitDeadline() != null && (!receipt.confirmedAt().isBefore(receipt.unitDeadline())
                || receipt.unitDeadline().isAfter(execution.deadlineAt()))) return false;
        BulkTargetEvidence<?> evidence = evaluation.snapshot().targets().get(receipt.ordinal());
        return receipt.expectedVersion().equals(evidence.target().expectedVersion())
                && receipt.targetDigest().equals(targetDigest(evaluation, receipt.ordinal(), evidence));
    }

    private static boolean validAdmission(ExecutionRow execution, Evaluation evaluation, AdmissionRecord admission) {
        if (admission.ordinal() < 0 || admission.ordinal() >= evaluation.snapshot().targets().size()
                || admission.epoch() < 1 || admission.epoch() > execution.ownerEpoch()
                || !admission.recordedAt().isBefore(execution.deadlineAt())) return false;
        BulkTargetEvidence<?> evidence = evaluation.snapshot().targets().get(admission.ordinal());
        if (!admission.expectedVersion().equals(evidence.target().expectedVersion())
                || !admission.targetDigest().equals(targetDigest(evaluation, admission.ordinal(), evidence))) return false;
        return switch (admission.status()) {
            case DENIED -> admission.reasonCode() == BulkUnitReasonCode.TARGET_DENIED;
            case INVALID -> admission.reasonCode() == BulkUnitReasonCode.TARGET_NOT_FOUND
                    || admission.reasonCode() == BulkUnitReasonCode.TARGET_INVALID;
            case CONFLICT -> admission.reasonCode() == BulkUnitReasonCode.TARGET_VERSION_CONFLICT
                    || admission.reasonCode() == BulkUnitReasonCode.TARGET_STATE_CONFLICT
                    || admission.reasonCode() == BulkUnitReasonCode.TARGET_DEPENDENCY_CHANGED;
            default -> false;
        };
    }

    /** In reconciliation, nextOrdinal is the verified contiguous receipt prefix. */
    private static boolean receiptReplayable(ExecutionRow execution, Receipt receipt) {
        int ordinal = receipt.ordinal();
        if (execution.status() == BulkDurableExecutionStatus.RECONCILIATION_REQUIRED)
            return ordinal < execution.nextOrdinal();
        return ordinal < execution.nextOrdinal()
                || (execution.status() == BulkDurableExecutionStatus.UNIT_COMMITTED_PENDING_ACK
                    && ordinal == execution.nextOrdinal()
                    && Objects.equals(execution.activeAttemptId(), receipt.attemptId())
                    && Objects.equals(execution.activeAttemptOrdinal(), receipt.ordinal())
                    && Objects.equals(execution.activeTargetDigest(), receipt.targetDigest())
                    && Objects.equals(execution.activeAttemptEpoch(), receipt.epoch())
                    && Objects.equals(execution.activeUnitDeadline(), receipt.unitDeadline()));
    }

    private static void requireAttempt(ExecutionRow execution, Attempt attempt,
            BulkDurableExecutionStatus status) {
        if (execution.status() != status || !attempt.attemptId().equals(execution.activeAttemptId())
                || execution.activeAttemptOrdinal() == null || execution.activeAttemptOrdinal() != attempt.ordinal()
                || !attempt.targetDigest().equals(execution.activeTargetDigest())
                || execution.activeAttemptEpoch() == null || execution.activeAttemptEpoch() != attempt.epoch()
                || !Objects.equals(execution.activeUnitDeadline(), attempt.unitDeadline()))
            throw failure(BulkDurableExecutionException.Reason.FENCED);
    }

    private static String targetDigest(Evaluation evaluation, int ordinal, BulkTargetEvidence<?> evidence) {
        return BulkTargetDigest.of(evaluation.snapshot().fingerprint(), ordinal,
                evidence.target().id(), evidence.target().expectedVersion());
    }

    private static String reservationFingerprint(Evaluation evaluation, String structuralRevision) {
        BulkFingerprintContext context = evaluation.proposal().snapshot().context();
        BulkOperationControlExpectation expectation = evaluation.proposal().controlExpectation();
        if (expectation == null) {
            // Retain the original binding for safe receipt/result replay of pre-fence executions.
            return digest("praxis.bulk.reservation/1", evaluation.proposal().id().toString(),
                    evaluation.proposal().snapshot().fingerprint(), evaluation.snapshot().fingerprint(),
                    context.namespaceId(), context.subjectId(), context.resourceKey(),
                    context.operationRef().operationId(), structuralRevision);
        }
        return digest("praxis.bulk.reservation/2", evaluation.proposal().id().toString(),
                evaluation.proposal().snapshot().fingerprint(), evaluation.snapshot().fingerprint(),
                context.namespaceId(), context.subjectId(), context.resourceKey(),
                context.operationRef().operationId(), Long.toString(expectation.generation()),
                expectation.descriptorFingerprint(), expectation.structuralRevision(), structuralRevision);
    }

    private static String digest(String framing, String... values) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            update(digest, framing);
            for (String value : values) update(digest, value);
            return "sha256:" + HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException error) { throw new IllegalStateException("SHA-256 unavailable"); }
    }

    private static void update(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array()); digest.update(bytes);
    }

    private static Instant clock(Connection connection) throws SQLException {
        try (var statement = connection.prepareStatement("select clock_timestamp()")) {
            try (ResultSet rows = statement.executeQuery()) { rows.next(); return rows.getObject(1, OffsetDateTime.class).toInstant(); }
        }
    }

    private <T> T transaction(SqlWork<T> work) {
        TransactionTemplate template = new TransactionTemplate(infrastructure.transactionManager());
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template.execute(status -> infrastructure.withConnection(connection -> work.apply(connection)));
    }

    /** Unit-control acquisition has a bounded wait even when the execution deadline is distant. */
    private <T> T unitTransaction(SqlWork<T> work) {
        return transaction(connection -> {
            setControlLockBudget(connection);
            return work.apply(connection);
        });
    }

    /** Installs both control limits on the existing unit connection in one round trip. */
    static void setControlLockBudget(Connection connection) throws SQLException {
        try (var statement = connection.prepareStatement("""
                select set_config('statement_timeout', ?, true),
                       set_config('lock_timeout', ?, true)
                """)) {
            String limit = CONTROL_LOCK_BUDGET.toMillis() + "ms";
            statement.setString(1, limit); statement.setString(2, limit);
            statement.execute();
        }
    }

    private static final String DEADLINE_BUDGET_SQL = """
                with remaining as materialized (
                    select floor(extract(epoch from (?::timestamptz - clock_timestamp())) * 1000)::bigint as millis
                )
                select millis,
                       case when millis > 0 then set_config('statement_timeout', millis::text || 'ms', true) end,
                       case when millis > 0 then set_config('lock_timeout', least(millis, ?)::text || 'ms', true) end,
                       case when millis > 0 then set_config('idle_in_transaction_session_timeout', millis::text || 'ms', true) end
                from remaining
                """;

    /** After the control row is locked and replay checked, remaining deadline bounds DB work and target locks. */
    static void setDeadlineBudget(Connection connection, Instant deadline) throws SQLException {
        // One database clock sample feeds all three limits. CASE also prevents an expired or
        // sub-millisecond remainder from disabling a timeout with PostgreSQL's special 0 value.
        try (var statement = connection.prepareStatement(DEADLINE_BUDGET_SQL)) {
            statement.setObject(1, Objects.requireNonNull(deadline, "deadline").atOffset(ZoneOffset.UTC));
            statement.setLong(2, CONTROL_LOCK_BUDGET.toMillis());
            try (var rows = statement.executeQuery()) {
                if (!rows.next() || rows.getLong(1) <= 0 || rows.wasNull() || rows.next())
                    throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
            }
        }
    }

    /** Batch clocks precede transport/decoding; the original local anchor also fences callbacks. */
    static void requireUnitMonotonicBudget(BulkExecutionUnit unit) {
        if (unit.remainingBudget().isZero())
            throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
    }

    private static void requireAtomicMonotonicBudget(AtomicAttempt attempt) {
        if (System.nanoTime() - attempt.monotonicDeadlineNanos() >= 0)
            throw failure(BulkDurableExecutionException.Reason.DEADLINE_EXCEEDED);
    }

    private static void requireAtomicAppendBudget(Connection connection, ExecutionRow execution,
            AtomicAttempt attempt) throws SQLException {
        requireAtomicMonotonicBudget(attempt);
        setDeadlineBudget(connection, min(execution.deadlineAt(), attempt.unitDeadline()));
    }

    private static Instant min(Instant first, Instant second) {
        return first.isBefore(second) ? first : second;
    }

    private void requireScope(BulkFingerprintContext scope) {
        Objects.requireNonNull(scope, "scope");
        if (!infrastructure.namespace().equals(scope.namespaceId()))
            throw new IllegalArgumentException("Operational namespace mismatch");
    }

    private static void requireNoAmbientTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isSynchronizationActive())
            throw new IllegalStateException("Durable execution owns its transaction boundaries");
    }

    private static String text(String value, String name) {
        if (value == null || value.isBlank() || value.length() > MAX_TEXT || !value.equals(value.strip())
                || value.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException(name + " must contain 1 to 200 safe characters");
        return value;
    }

    private static Instant micro(Instant value) { return value.truncatedTo(ChronoUnit.MICROS); }

    private static void bindScope(java.sql.PreparedStatement statement, BulkFingerprintContext scope,
            int index) throws SQLException {
        statement.setString(index, scope.namespaceId()); statement.setString(index + 1, scope.subjectId());
        statement.setString(index + 2, scope.resourceKey());
        statement.setString(index + 3, scope.operationRef().operationId());
    }

    private static BulkDurableExecutionException failure(BulkDurableExecutionException.Reason reason) {
        return new BulkDurableExecutionException(reason);
    }

    @FunctionalInterface private interface SqlWork<T> { T apply(Connection connection) throws SQLException; }
    private static final class CallbackFailure extends RuntimeException { private CallbackFailure() { super("Domain callback failed"); } }
    private static final class AtomicAdmissionRejected extends RuntimeException {
        private final BulkUnitReasonCode reason;
        private AtomicAdmissionRejected(BulkUnitReasonCode reason) {
            super("Atomic admission rejected");
            this.reason = reason;
        }
        private BulkUnitReasonCode reason() { return reason; }
    }
    private record Evaluation(BulkStoredProposal proposal, BulkEvaluationSnapshot snapshot,
            short protocolVersion) { }
    private record ReservationWrite(BulkExecutionSnapshot snapshot, boolean created) { }
    private record Attempt(UUID attemptId, int ordinal, String targetDigest, long epoch, Instant unitDeadline,
            long monotonicDeadlineNanos) { }
    private record AtomicAttempt(UUID attemptId, String setDigest, long epoch, Instant unitDeadline,
            long monotonicDeadlineNanos) { }
    private record AtomicHeader(UUID attemptId, long ownerEpoch, String setDigest, int targetCount,
            int effectCount, String effectDigest, Instant confirmedAt, Instant unitDeadline) { }
    private record AtomicPreparation(AtomicAttempt attempt, AtomicHeader header,
            BulkExecutionSnapshot stopped) { }
    private record Receipt(int ordinal, String targetDigest, String expectedVersion, UUID attemptId,
            long epoch, BulkUnitOutcome outcome, Instant confirmedAt, Instant unitDeadline) { }
    private record Preparation(Attempt attempt, Receipt receipt, AdmissionRecord admission, BulkExecutionSnapshot stoppedSnapshot) { }
    private record AdmissionRecord(int ordinal, String targetDigest, String expectedVersion, UUID attemptId,
            long epoch, BulkItemStatus status, BulkUnitReasonCode reasonCode, Instant recordedAt) { }
    private record UnitWrite(Receipt receipt, AdmissionRecord admission, BulkUnitReasonCode stopReason,
            BulkExecutionSnapshot snapshot) { }
    private record ExecutionRow(UUID executionId, UUID proposalId, String namespaceId, String subjectId,
            String resourceKey, String operationId, String reservationFingerprint, String inputFingerprint,
            String evaluationFingerprint, String structuralRevision, Long controlGeneration,
            String controlDescriptorFingerprint, String ownerId, long ownerEpoch,
            BulkDurableExecutionStatus status, int nextOrdinal, int targetCount, Instant deadlineAt,
            UUID activeAttemptId, Integer activeAttemptOrdinal, String activeTargetDigest,
            Long activeAttemptEpoch, Instant activeUnitDeadline, int receiptCount, int admissionCount,
            BulkUnitReasonCode terminalReasonCode, Instant cancelRequestedAt,
            ActionCollectionAtomicity atomicity, short protocolVersion, String activeSetDigest, String executionMode,
            UUID queueTokenId, UUID activeTokenId, Instant createdAt, Instant updatedAt, Instant terminalAt) { }
}
