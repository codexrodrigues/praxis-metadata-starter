package org.praxisplatform.uischema.options.service;

import java.util.Optional;

/**
 * Thread-scoped holder binding an explicit {@link OptionSourceInvocationContext} during
 * in-process option-source execution, without requiring {@code RequestContextHolder}.
 */
public final class OptionSourceExecutionScope implements AutoCloseable {

    private static final ThreadLocal<OptionSourceInvocationContext> CURRENT = new ThreadLocal<>();

    private final OptionSourceInvocationContext previous;
    private boolean closed;

    private OptionSourceExecutionScope(OptionSourceInvocationContext previous) {
        this.previous = previous;
    }

    /**
     * Binds {@code context} to the current thread until {@link #close()} is called, returning
     * a nesting-safe scope handle.
     */
    public static OptionSourceExecutionScope open(OptionSourceInvocationContext context) {
        OptionSourceInvocationContext prev = CURRENT.get();
        if (context != null && !context.isEmpty()) {
            CURRENT.set(context);
        } else if (prev == null) {
            CURRENT.remove();
        }
        return new OptionSourceExecutionScope(prev);
    }

    /** Returns the explicit invocation context currently bound to the current thread, if any. */
    public static Optional<OptionSourceInvocationContext> current() {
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
