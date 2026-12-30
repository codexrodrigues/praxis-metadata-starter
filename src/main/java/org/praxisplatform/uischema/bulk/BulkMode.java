package org.praxisplatform.uischema.bulk;

/** Business intent family, independent of sync/async transport and atomicity. */
public enum BulkMode {
    DOMAIN_COMMAND,
    UNIFORM_UPDATE,
    PER_ITEM_UPDATE,
    BULK_CREATE;

    /**
     * Returns {@code true} only for field-update modes that require a unit {@code PUT}
     * {@link BulkResourceOperation.Role#UPDATE_SOURCE} and compiled {@link BulkEditableFields}.
     */
    public boolean requiresUpdateSource() {
        return this == UNIFORM_UPDATE || this == PER_ITEM_UPDATE;
    }
}
