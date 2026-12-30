package org.praxisplatform.uischema.bulk;

import java.util.Objects;

/**
 * One bulk creation candidate keyed by a deterministic client item identity (for example
 * {@code row:0}), never relying on implicit array position alone.
 *
 * @param <C> concrete create DTO type
 * @since 8.0.0
 */
public record BulkCreateItem<C>(String clientItemId, C payload) {

    public BulkCreateItem {
        BulkContractChecks.text(clientItemId, "clientItemId");
        if (!clientItemId.equals(clientItemId.strip())
                || clientItemId.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("clientItemId must be canonical nonblank text");
        }
        Objects.requireNonNull(payload, "payload is required");
    }

    /**
     * Creates a candidate keyed by the canonical deterministic synthetic row key
     * {@code row:<ordinal>}.
     */
    public static <C> BulkCreateItem<C> ofRow(int ordinal, C payload) {
        if (ordinal < 0) {
            throw new IllegalArgumentException("ordinal must be non-negative");
        }
        return new BulkCreateItem<>("row:" + ordinal, payload);
    }
}
