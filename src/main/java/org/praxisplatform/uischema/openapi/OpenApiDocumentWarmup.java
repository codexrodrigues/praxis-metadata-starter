package org.praxisplatform.uischema.openapi;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Preaquece documentos OpenAPI de grupos publicados sem bloquear o startup nem a primeira
 * requisicao do consumidor. O cache continua sendo propriedade de {@link OpenApiDocumentService}.
 */
public final class OpenApiDocumentWarmup {

    private static final Logger LOGGER = LoggerFactory.getLogger(OpenApiDocumentWarmup.class);

    private final OpenApiDocumentService documentService;
    private final List<GroupedOpenApi> groups;
    private final Executor executor;
    private final boolean enabled;
    private final Object warmupMonitor = new Object();
    private final AtomicBoolean warmed = new AtomicBoolean(false);
    private volatile CompletableFuture<Integer> warmupFuture = new CompletableFuture<>();

    public OpenApiDocumentWarmup(
            OpenApiDocumentService documentService,
            List<GroupedOpenApi> groups,
            Executor executor,
            boolean enabled) {
        this.documentService = documentService;
        this.groups = groups == null ? List.of() : List.copyOf(groups);
        this.executor = executor;
        this.enabled = enabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void warmAfterApplicationReady() {
        if (warmed.get()) {
            return;
        }
        if (!enabled || groups.isEmpty()) {
            warmed.set(true);
            warmupFuture.complete(0);
            return;
        }
        try {
            executor.execute(this::runWarmup);
        } catch (Throwable failure) {
            warmupFuture.completeExceptionally(failure);
            if (failure instanceof Error error) {
                throw error;
            }
            LOGGER.warn("OpenAPI prewarm scheduling failed: {}", failure.getMessage(), failure);
        }
    }

    /**
     * Executes warmup synchronously across all distinct published groups, returning the number of
     * groups successfully warmed. Useful for deterministic startup hooks and tests.
     */
    public int warmAllNow() {
        if (groups.isEmpty()) {
            warmed.set(true);
            if (!warmupFuture.complete(0)) {
                warmupFuture = CompletableFuture.completedFuture(0);
            }
            return 0;
        }
        return runWarmup();
    }

    /** Returns {@code true} after at least one warmup pass has completed. */
    public boolean isWarmed() {
        return warmed.get();
    }

    /** Returns a defensive copy of the future completed when warmup finishes. */
    public CompletableFuture<Integer> warmupCompletion() {
        return warmupFuture.copy();
    }

    private int runWarmup() {
        synchronized (warmupMonitor) {
            try {
                long startedAt = System.nanoTime();
                int count = 0;
                for (String group : groups.stream()
                        .map(GroupedOpenApi::getGroup)
                        .filter(name -> name != null && !name.isBlank())
                        .distinct()
                        .toList()) {
                    try {
                        documentService.getDocumentForGroup(group);
                        count++;
                    } catch (RuntimeException exception) {
                        LOGGER.warn("OpenAPI prewarm skipped group '{}': {}", group, exception.getMessage());
                    }
                }
                warmed.set(true);
                if (!warmupFuture.complete(count)) {
                    warmupFuture = CompletableFuture.completedFuture(count);
                }
                long elapsedMs = (System.nanoTime() - startedAt) / 1_000_000;
                LOGGER.info("OpenAPI document prewarm completed (groups={}, elapsedMs={})", count, elapsedMs);
                return count;
            } catch (Throwable failure) {
                if (!warmupFuture.completeExceptionally(failure)) {
                    warmupFuture = CompletableFuture.failedFuture(failure);
                }
                throw failure;
            }
        }
    }
}
