package org.praxisplatform.uischema.service.base;

/**
 * Policy applied when a collection query ({@code /filter}, {@code /filter/cursor},
 * {@code /locate}, or {@code /export}) requests sorting on a property that is not
 * registered as sortable in {@link ResourceSortRegistry}.
 *
 * <p>Parallels {@link org.praxisplatform.uischema.options.OptionSourceInvalidSortPolicy}
 * for resource collections.</p>
 */
public enum CollectionInvalidSortPolicy {
    /**
     * Reject unsupported sort properties deterministically with
     * {@link org.praxisplatform.uischema.rest.exceptionhandler.exception.InvalidSortParameterException}
     * (HTTP {@code 400 Bad Request}, {@code INVALID_SORT_FIELD}).
     */
    REJECT,

    /**
     * Log a structured warning, drop the unsupported sort clause, and fall back to
     * {@link BaseResourceQueryService#getDefaultSort()} when no valid clauses remain.
     */
    IGNORE
}
