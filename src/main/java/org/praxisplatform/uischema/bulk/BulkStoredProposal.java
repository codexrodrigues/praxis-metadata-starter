package org.praxisplatform.uischema.bulk;

import com.fasterxml.jackson.annotation.JsonIgnoreType;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/** Protected durable input, not a public READY evaluation, execution or authorization decision. */
@JsonIgnoreType
public final class BulkStoredProposal {
    private final UUID id;
    private final Instant createdAt;
    private final Instant expiresAt;
    private final BulkIntentSnapshot snapshot;
    private final BulkOperationControlExpectation controlExpectation;

    public BulkStoredProposal(UUID id, Instant createdAt, Instant expiresAt, BulkIntentSnapshot snapshot) {
        this(id, createdAt, expiresAt, snapshot, null);
    }

    public BulkStoredProposal(UUID id, Instant createdAt, Instant expiresAt, BulkIntentSnapshot snapshot,
            BulkOperationControlExpectation controlExpectation) {
        this(id, createdAt, expiresAt, snapshot, controlExpectation, false);
    }

    /**
     * Builds an ASYNC input from a lifecycle-minted admission. Capture must still verify this
     * admission on its exact infrastructure and recheck live control/capacity in the caller transaction.
     */
    public static BulkStoredProposal asynchronous(BulkOperationLifecycle.ReadyAdmission admission,
            UUID id, Instant createdAt, Instant expiresAt, BulkIntentSnapshot snapshot) {
        Objects.requireNonNull(admission, "admission");
        Objects.requireNonNull(snapshot, "snapshot");
        if (admission.executionMode() != BulkExecutionMode.ASYNC
                || admission.selectionMode() != BulkSelectionMode.EXPLICIT
                || admission.mode() != BulkMode.UNIFORM_UPDATE
                || admission.capacityBinding().isEmpty()
                || !admission.matchesScope(snapshot.context()) || !admission.matchesCodec(snapshot)
                || snapshot.intent().at("/selection/targets").size() > admission.maxTargets()
                || java.time.Duration.between(createdAt, expiresAt).compareTo(admission.profile().proposalLifetime()) > 0)
            throw new IllegalArgumentException("Proposal does not match its ASYNC admission");
        return asynchronous(id, createdAt, expiresAt, snapshot, admission.expectation());
    }

    /** Protected representation only; this factory grants no capture or execution authority. */
    static BulkStoredProposal asynchronous(UUID id, Instant createdAt, Instant expiresAt,
            BulkIntentSnapshot snapshot, BulkOperationControlExpectation controlExpectation) {
        Objects.requireNonNull(controlExpectation, "controlExpectation");
        return new BulkStoredProposal(id, createdAt, expiresAt, snapshot, controlExpectation, true);
    }

    static BulkStoredProposal decoded(UUID id, Instant createdAt, Instant expiresAt,
            BulkIntentSnapshot snapshot, BulkOperationControlExpectation expectation) {
        return "ASYNC".equals(snapshot.intent().path("executionMode").asText())
                ? asynchronous(id, createdAt, expiresAt, snapshot, expectation)
                : new BulkStoredProposal(id, createdAt, expiresAt, snapshot, expectation);
    }

    private BulkStoredProposal(UUID id, Instant createdAt, Instant expiresAt, BulkIntentSnapshot snapshot,
            BulkOperationControlExpectation controlExpectation, boolean asynchronous) {
        this.id = Objects.requireNonNull(id, "id");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt").truncatedTo(ChronoUnit.MICROS);
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt").truncatedTo(ChronoUnit.MICROS);
        if (!this.expiresAt.isAfter(this.createdAt)
                || this.createdAt.isBefore(Instant.parse("0001-01-01T00:00:00Z"))
                || this.expiresAt.isAfter(Instant.parse("9999-12-31T23:59:59.999999Z"))) {
            throw new IllegalArgumentException("Invalid protected proposal validity window");
        }
        this.snapshot = Objects.requireNonNull(snapshot, "snapshot");
        this.controlExpectation = controlExpectation;
        var intent = snapshot.intent();
        boolean query = "QUERY".equals(intent.path("selection").path("mode").asText());
        if (asynchronous && (snapshot.mode() != BulkMode.UNIFORM_UPDATE
                || snapshot.context().atomicity() != org.praxisplatform.uischema.action.ActionCollectionAtomicity.PER_ITEM
                || !"EXPLICIT".equals(intent.path("selection").path("mode").asText())
                || !intent.path("selection").path("targets").isArray()
                || intent.path("selection").path("targets").isEmpty()
                || intent.path("selection").path("targets").size() > 10000))
            throw new IllegalArgumentException("Unsupported protected ASYNC selection");
        if (!(asynchronous ? "ASYNC" : "SYNC").equals(intent.path("executionMode").asText())
                || query && (snapshot.mode() != BulkMode.UNIFORM_UPDATE
                    || snapshot.context().atomicity() != org.praxisplatform.uischema.action.ActionCollectionAtomicity.PER_ITEM)
                || snapshot.mode() != BulkMode.PER_ITEM_UPDATE && snapshot.mode() != BulkMode.BULK_CREATE && !query
                    && !"EXPLICIT".equals(intent.path("selection").path("mode").asText())) {
            throw new IllegalArgumentException("Protected storage requires a supported SYNC selection");
        }
        if (query) {
            if (!intent.path("selection").path("filter").isObject()
                    || !intent.path("selection").path("excludedIds").isArray()
                    || intent.path("selection").has("targets"))
                throw new IllegalArgumentException("QUERY requires canonical filter and exclusions");
            var excluded = new java.util.HashSet<Object>();
            var queryCodec = BulkSnapshotStorageCodec.codec(snapshot.codecId());
            for (JsonNode excludedId : intent.path("selection").path("excludedIds"))
                if (!excluded.add(queryCodec.readWire(excludedId)))
                    throw new IllegalArgumentException("QUERY exclusions must be unique");
            return;
        }
        var canonicalCodec = BulkSnapshotStorageCodec.codec(snapshot.codecId());
        boolean createMode = snapshot.mode() == BulkMode.BULK_CREATE;
        var itemCodec = createMode ? BulkIdentityCodecs.strings() : canonicalCodec;
        JsonNode targets = (snapshot.mode() == BulkMode.PER_ITEM_UPDATE || createMode)
                ? intent.path("items") : intent.path("selection").path("targets");
        if (!targets.isArray()) throw new IllegalArgumentException("Protected storage requires canonical wire identities");
        for (JsonNode target : targets) {
            try {
                itemCodec.readWire(target.get(createMode ? "clientItemId" : "id"));
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("Protected storage requires canonical wire identities");
            }
        }
    }
    public UUID id() { return id; }
    public Instant createdAt() { return createdAt; }
    public Instant expiresAt() { return expiresAt; }
    public BulkIntentSnapshot snapshot() { return snapshot; }
    /** Null only for legacy/read-only inputs; new storage writes require a complete expectation. */
    public BulkOperationControlExpectation controlExpectation() { return controlExpectation; }
    @Override public String toString() { return "BulkStoredProposal[protected]"; }
}
