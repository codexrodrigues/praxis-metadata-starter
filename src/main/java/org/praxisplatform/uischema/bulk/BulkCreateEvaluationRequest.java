package org.praxisplatform.uischema.bulk;

import java.util.List;
import java.util.Objects;

/**
 * Distinct creation candidates keyed by deterministic client item identity.
 *
 * @param <C> concrete create DTO type
 * @since 8.0.0
 */
public record BulkCreateEvaluationRequest<C>(
        BulkExecutionMode executionMode,
        List<BulkCreateItem<C>> items
) {
    public BulkCreateEvaluationRequest {
        Objects.requireNonNull(executionMode, "executionMode is required");
        items = BulkContractChecks.nonEmpty(items);
        BulkContractChecks.unique(items.stream().map(BulkCreateItem::clientItemId).toList());
    }
}
