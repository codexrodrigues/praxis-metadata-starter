package org.praxisplatform.uischema.schema;

import java.util.Optional;

/**
 * Thread-scoped holder binding an explicit {@link FilteredSchemaProjectionContext} during
 * in-process schema projection, without requiring {@code RequestContextHolder}.
 */
public final class FilteredSchemaProjectionScope implements AutoCloseable {

    private static final ThreadLocal<FilteredSchemaProjectionContext> CURRENT = new ThreadLocal<>();

    private final FilteredSchemaProjectionContext previous;
    private boolean closed;

    private FilteredSchemaProjectionScope(FilteredSchemaProjectionContext previous) {
        this.previous = previous;
    }

    /**
     * Binds {@code context} to the current thread until {@link #close()} is called, returning
     * a nesting-safe scope handle.
     */
    public static FilteredSchemaProjectionScope open(FilteredSchemaProjectionContext context) {
        FilteredSchemaProjectionContext prev = CURRENT.get();
        if (context != null && !context.isEmpty()) {
            CURRENT.set(context);
        } else if (prev == null) {
            CURRENT.remove();
        }
        return new FilteredSchemaProjectionScope(prev);
    }

    /** Returns the explicit projection context currently bound to the current thread, if any. */
    public static Optional<FilteredSchemaProjectionContext> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }
}
