package org.praxisplatform.uischema.bulk;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.praxisplatform.uischema.command.ResourceCommandMessage;

import java.util.List;
import java.util.Objects;

/** Public result for one target, retaining its exact supported wire identity. */
public final class BulkItemResult<WI> {
    private final WI id;
    private final BulkItemStatus status;
    private final List<ResourceCommandMessage> diagnostics;
    private final String createdId;

    public BulkItemResult(
            WI id,
            BulkItemStatus status,
            List<ResourceCommandMessage> diagnostics
    ) {
        this(id, status, diagnostics, null);
    }

    @JsonCreator
    public BulkItemResult(
            @JsonProperty("id") WI id,
            @JsonProperty("status") BulkItemStatus status,
            @JsonProperty("diagnostics") List<ResourceCommandMessage> diagnostics,
            @JsonProperty("createdId") String createdId
    ) {
        validateWireId(id);
        this.id = id;
        this.status = Objects.requireNonNull(status, "status is required");
        this.diagnostics = BulkResponseChecks.diagnostics(diagnostics, status.requiresDiagnostic());
        if (createdId != null) {
            BulkResponseChecks.text(createdId, "createdId");
            if (!createdId.equals(createdId.strip())
                    || createdId.codePoints().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException("createdId must be canonical nonblank text");
            }
            if (status != BulkItemStatus.CONFIRMED) {
                throw new IllegalArgumentException("createdId is allowed only for CONFIRMED items");
            }
        }
        this.createdId = createdId;
    }

    private static void validateWireId(Object id) {
        if (id instanceof String text) {
            if (text.isEmpty()) throw new IllegalArgumentException("id must not be empty");
            return;
        }
        if (!(id instanceof Integer)) {
            throw new IllegalArgumentException("bulk item result id must be a supported wire identity");
        }
    }

    @JsonProperty("id") public WI id() { return id; }
    @JsonProperty("status") public BulkItemStatus status() { return status; }
    @JsonProperty("diagnostics") public List<ResourceCommandMessage> diagnostics() { return diagnostics; }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("createdId") public String createdId() { return createdId; }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof BulkItemResult<?> that)) return false;
        return id.equals(that.id) && status == that.status
                && diagnostics.equals(that.diagnostics)
                && Objects.equals(createdId, that.createdId);
    }

    @Override
    public int hashCode() { return Objects.hash(id, status, diagnostics, createdId); }

    @Override
    public String toString() { return "BulkItemResult[status=" + status + "]"; }
}
