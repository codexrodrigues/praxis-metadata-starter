package org.praxisplatform.uischema.bulk;

import org.springframework.http.HttpStatus;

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

    public BulkAuthorizationDeniedException(
            BulkGuardDecision.State state,
            String reasonCode,
            String phase
    ) {
        this(state, reasonCode, phase, null);
    }

    public BulkAuthorizationDeniedException(
            BulkGuardDecision.State state,
            String reasonCode,
            String phase,
            Throwable cause
    ) {
        super(publicMessageFor(requireFailureState(state)), cause);
        this.state = state;
        this.reasonCode = normalizeReasonCode(state, reasonCode);
        this.phase = normalizePhase(phase);
    }

    public static BulkAuthorizationDeniedException fromDecision(BulkGuardDecision decision, String phase) {
        if (decision == null || decision.state() == BulkGuardDecision.State.UNAVAILABLE) {
            return new BulkAuthorizationDeniedException(
                    BulkGuardDecision.State.UNAVAILABLE,
                    decision != null ? decision.reasonCode() : DEFAULT_UNAVAILABLE_REASON_CODE,
                    phase
            );
        }
        if (decision.state() == BulkGuardDecision.State.DENIED) {
            return new BulkAuthorizationDeniedException(
                    BulkGuardDecision.State.DENIED,
                    decision.reasonCode(),
                    phase
            );
        }
        throw new IllegalArgumentException("Cannot construct BulkAuthorizationDeniedException from ALLOWED decision");
    }

    public static BulkAuthorizationDeniedException unavailable(String phase, Throwable cause) {
        return new BulkAuthorizationDeniedException(
                BulkGuardDecision.State.UNAVAILABLE,
                DEFAULT_UNAVAILABLE_REASON_CODE,
                phase,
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

    private static String publicMessageFor(BulkGuardDecision.State state) {
        return state == BulkGuardDecision.State.DENIED
                ? "Bulk operation is not authorized."
                : "Bulk authorization is temporarily unavailable.";
    }
}
