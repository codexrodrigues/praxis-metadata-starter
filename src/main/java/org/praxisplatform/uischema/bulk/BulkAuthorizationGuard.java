package org.praxisplatform.uischema.bulk;

/**
 * Server-side authorization SPI for governed two-phase bulk operations ({@code proposal admission},
 * {@code cohort selection}, {@code confirmation}, and {@code item execution}).
 *
 * <p>By default, {@link #NOOP} allows operations when no external authorization provider is active.
 * Whenever one or more {@code BulkAuthorizationGuard} beans are registered, the bulk runtime
 * enforces their decisions fail-closed: any {@link BulkGuardDecision.State#DENIED},
 * {@link BulkGuardDecision.State#UNAVAILABLE}, {@code null} decision, or exception aborts the phase
 * before proposal persistence or entity mutation.</p>
 */
public interface BulkAuthorizationGuard {

    /**
     * Explicit no-op guard for standalone/test compositions without external authorization.
     */
    BulkAuthorizationGuard NOOP = new BulkAuthorizationGuard() {
        @Override
        public String toString() {
            return "BulkAuthorizationGuard[NOOP]";
        }
    };

    /**
     * Authorizes admission of a bulk evaluation request before creating or capturing a proposal.
     */
    default BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
        return BulkGuardDecision.allowed();
    }

    /**
     * Authorizes the resolved bulk cohort before evaluating individual targets.
     */
    default BulkGuardDecision authorizeCohortSelection(BulkGuardContext context) {
        return BulkGuardDecision.allowed();
    }

    /**
     * Authorizes confirmation of a retained bulk proposal before reserving execution or mutating
     * target records.
     */
    default BulkGuardDecision authorizeConfirmation(BulkGuardContext context) {
        return BulkGuardDecision.allowed();
    }

    /**
     * Authorizes execution of a single admitted target immediately before persisting its mutation
     * during confirmation.
     */
    default BulkGuardDecision authorizeItemExecution(BulkGuardContext context, Object targetIdentity) {
        return BulkGuardDecision.allowed();
    }
}
