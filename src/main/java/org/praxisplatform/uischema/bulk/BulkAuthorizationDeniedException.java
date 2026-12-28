package org.praxisplatform.uischema.bulk;

import org.springframework.http.HttpStatus;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Typed fail-closed refusal raised when a {@link BulkAuthorizationGuard} denies or cannot
 * evaluate a bulk operation phase.
 */
public class BulkAuthorizationDeniedException extends RuntimeException {

    public static final String DEFAULT_DENIED_REASON_CODE = "BULK_AUTHORIZATION_DENIED";
    public static final String DEFAULT_UNAVAILABLE_REASON_CODE = "BULK_AUTHORIZATION_UNAVAILABLE";

    private final BulkGuardDecision.State state;
    private final String reasonCode;
    private final String phase;
    private final Map<String, Object> metadata;

    public BulkAuthorizationDeniedException(
            BulkGuardDecision.State state,
            String reasonCode,
            String phase
    ) {
        this(state, reasonCode, phase, null, null);
    }

    public BulkAuthorizationDeniedException(
            BulkGuardDecision.State state,
            String reasonCode,
            String phase,
            Throwable cause
    ) {
        this(state, reasonCode, phase, null, cause);
    }

    public BulkAuthorizationDeniedException(
            BulkGuardDecision.State state,
            String reasonCode,
            String phase,
            Map<String, Object> metadata,
            Throwable cause
    ) {
        super(publicMessageFor(requireFailureState(state)), cause);
        this.state = state;
        this.reasonCode = normalizeReasonCode(state, reasonCode);
        this.phase = normalizePhase(phase);
        this.metadata = normalizeMetadata(metadata);
    }

    public static BulkAuthorizationDeniedException fromDecision(BulkGuardDecision decision, String phase) {
        Map<String, Object> decisionMetadata =
                decision != null && decision.metadata() != null ? decision.metadata() : Map.of();
        if (decision == null || decision.state() == BulkGuardDecision.State.UNAVAILABLE) {
            return new BulkAuthorizationDeniedException(
                    BulkGuardDecision.State.UNAVAILABLE,
                    decision != null ? decision.reasonCode() : DEFAULT_UNAVAILABLE_REASON_CODE,
                    phase,
                    decisionMetadata,
                    null
            );
        }
        if (decision.state() == BulkGuardDecision.State.DENIED) {
            return new BulkAuthorizationDeniedException(
                    BulkGuardDecision.State.DENIED,
                    decision.reasonCode(),
                    phase,
                    decisionMetadata,
                    null
            );
        }
        throw new IllegalArgumentException("Cannot construct BulkAuthorizationDeniedException from ALLOWED decision");
    }

    public static BulkAuthorizationDeniedException unavailable(String phase, Throwable cause) {
        return new BulkAuthorizationDeniedException(
                BulkGuardDecision.State.UNAVAILABLE,
                DEFAULT_UNAVAILABLE_REASON_CODE,
                phase,
                null,
                cause
        );
    }

    public BulkGuardDecision.State state() {
        return state;
    }

    public String reasonCode() {
        return reasonCode;
    }

    public String phase() {
        return phase;
    }

    public Map<String, Object> metadata() {
        return metadata;
    }

    public HttpStatus httpStatus() {
        return state == BulkGuardDecision.State.DENIED
                ? HttpStatus.FORBIDDEN
                : HttpStatus.SERVICE_UNAVAILABLE;
    }

    private static BulkGuardDecision.State requireFailureState(BulkGuardDecision.State state) {
        Objects.requireNonNull(state, "state is required");
        if (state == BulkGuardDecision.State.ALLOWED) {
            throw new IllegalArgumentException("Failure state must be DENIED or UNAVAILABLE");
        }
        return state;
    }

    private static String normalizeReasonCode(BulkGuardDecision.State state, String reasonCode) {
        if (reasonCode != null && !reasonCode.isBlank()) {
            return reasonCode.trim();
        }
        return state == BulkGuardDecision.State.DENIED
                ? DEFAULT_DENIED_REASON_CODE
                : DEFAULT_UNAVAILABLE_REASON_CODE;
    }

    private static String normalizePhase(String phase) {
        if (phase == null || phase.isBlank()) {
            return "UNKNOWN";
        }
        return phase.trim();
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
                copy.put(key.trim(), freezeValue(value));
            }
        }
        return copy.isEmpty() ? Map.of() : Collections.unmodifiableMap(copy);
    }

    private static Object freezeValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                return Map.of();
            }
            Map<Object, Object> copy = new LinkedHashMap<>(map.size());
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    copy.put(entry.getKey(), freezeValue(entry.getValue()));
                }
            }
            return copy.isEmpty() ? Map.of() : Collections.unmodifiableMap(copy);
        }
        if (value instanceof Collection<?> collection) {
            if (collection.isEmpty()) {
                return List.of();
            }
            return collection.stream()
                    .filter(Objects::nonNull)
                    .map(BulkAuthorizationDeniedException::freezeValue)
                    .toList();
        }
        return value;
    }

    private static String publicMessageFor(BulkGuardDecision.State state) {
        return state == BulkGuardDecision.State.DENIED
                ? "Bulk operation is not authorized."
                : "Bulk authorization is temporarily unavailable.";
    }
}
