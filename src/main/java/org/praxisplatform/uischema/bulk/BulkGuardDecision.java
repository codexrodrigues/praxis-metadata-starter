package org.praxisplatform.uischema.bulk;

import com.fasterxml.jackson.annotation.JsonIgnoreType;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable server-side authorization decision returned by {@link BulkAuthorizationGuard}.
 *
 * <p>Annotated with {@link JsonIgnoreType} and provides a redacted {@link #toString()} so internal
 * metadata cannot leak through logs or HTTP payloads.</p>
 */
@JsonIgnoreType
public record BulkGuardDecision(
        State state,
        String reasonCode,
        Map<String, Object> metadata
) {
    private static final BulkGuardDecision ALLOWED = new BulkGuardDecision(State.ALLOWED, null, Map.of());

    public enum State {
        ALLOWED,
        DENIED,
        UNAVAILABLE
    }

    public BulkGuardDecision {
        Objects.requireNonNull(state, "state is required");
        reasonCode = normalizeReasonCode(reasonCode);
        if (state != State.ALLOWED && reasonCode == null) {
            throw new IllegalArgumentException("reasonCode is required when state is " + state);
        }
        metadata = normalizeMetadata(metadata);
    }

    public static BulkGuardDecision allowed() {
        return ALLOWED;
    }

    public static BulkGuardDecision allowed(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return ALLOWED;
        }
        return new BulkGuardDecision(State.ALLOWED, null, metadata);
    }

    public static BulkGuardDecision denied(String reasonCode) {
        return new BulkGuardDecision(State.DENIED, reasonCode, Map.of());
    }

    public static BulkGuardDecision denied(String reasonCode, Map<String, Object> metadata) {
        return new BulkGuardDecision(State.DENIED, reasonCode, metadata);
    }

    public static BulkGuardDecision unavailable(String reasonCode) {
        return new BulkGuardDecision(State.UNAVAILABLE, reasonCode, Map.of());
    }

    public static BulkGuardDecision unavailable(String reasonCode, Map<String, Object> metadata) {
        return new BulkGuardDecision(State.UNAVAILABLE, reasonCode, metadata);
    }

    public boolean isAllowed() {
        return state == State.ALLOWED;
    }

    private static String normalizeReasonCode(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static Map<String, Object> normalizeMetadata(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> copy = new LinkedHashMap<>(raw.size());
        for (Map.Entry<String, Object> entry : raw.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (key != null && !key.isBlank() && value != null) {
                copy.put(key.trim(), value);
            }
        }
        return copy.isEmpty() ? Map.of() : Collections.unmodifiableMap(copy);
    }

    @Override
    public String toString() {
        return "BulkGuardDecision[state=" + state
                + (reasonCode != null ? ", reasonCode=" + reasonCode : "")
                + "]";
    }
}
