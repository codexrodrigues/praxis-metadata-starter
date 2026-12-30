package org.praxisplatform.uischema.bulk;

/**
 * Approval governance policy required to confirm a retained bulk proposal.
 *
 * <ul>
 *   <li>{@link #SINGLE_OWNER}: the proposal creator may confirm and execute the proposal.</li>
 *   <li>{@link #FOUR_EYES}: confirmation requires a distinct authorized approver
 *       within the same tenant scope.</li>
 * </ul>
 *
 * @since 8.0.0
 */
public enum BulkApprovalPolicy {
    SINGLE_OWNER,
    FOUR_EYES
}
