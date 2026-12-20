package org.praxisplatform.uischema.openapi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.praxisplatform.uischema.controller.docs.OpenApiDocsSupport;
import org.praxisplatform.uischema.hash.SchemaCanonicalizer;
import org.praxisplatform.uischema.hash.SchemaHashUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletConnection;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletMapping;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpUpgradeHandler;
import jakarta.servlet.http.Part;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.OutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;

/**
 * Implementacao padrao de {@link OpenApiDocumentService} com cache em memoria.
 *
 * <p>
 * Mantem cache separado para documentos OpenAPI por grupo e para hashes estruturais por
 * {@code schemaId}. O fetch do documento continua delegando a {@link OpenApiDocsSupport}; esta
 * classe apenas concentra a politica de memoizacao e a traducao de falhas em excecoes estruturais
 * adequadas para os controllers canonicamente expostos.
 * </p>
 *
 * <p>
 * Em termos de plataforma, esta classe e o ponto central de cache para documentos e hashes
 * estruturais. Ela evita que controllers e resolvedores repitam fetch remoto e recalculo de hash
 * com criterios divergentes.
 * </p>
 */
public class CachedOpenApiDocumentService implements OpenApiDocumentService {

    private static final Logger LOGGER = LoggerFactory.getLogger(CachedOpenApiDocumentService.class);
    private static final int MAX_STRICT_GROUP_FETCH_CONCURRENCY = 4;

    @Value("${springdoc.api-docs.path:/v3/api-docs}")
    private String openApiBasePath;

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final OpenApiDocsSupport openApiDocsSupport;
    private final boolean springdocCacheDisabled;
    private final SchemaCanonicalizer schemaCanonicalizer = new SchemaCanonicalizer();
    private final java.util.concurrent.atomic.AtomicLong documentEntrySequence = new java.util.concurrent.atomic.AtomicLong();
    private final Map<String, CachedDocument> documentCache = new ConcurrentHashMap<>();
    private final Map<String, String> schemaHashCache = new ConcurrentHashMap<>();
    private final Map<InFlightLoadKey, InFlightLoad> inFlightLoads = new ConcurrentHashMap<>();
    private final ReentrantReadWriteLock cacheLifecycleLock = new ReentrantReadWriteLock(true);
    private final ReentrantLock compositionPreparationLock = new ReentrantLock(true);
    private final Duration bulkCompositionTimeout;
    private final BulkOpenApiGuardMode bulkOpenApiGuardMode;
    private final ThreadLocal<OpenApiInternalRestTemplate.Deadline> compositionDeadline = new ThreadLocal<>();
    private final ThreadLocal<Boolean> invalidationFence = ThreadLocal.withInitial(() -> false);
    // Local cache invalidation fence only; this is not a revision of the upstream OpenAPI source.
    private volatile long cacheInvalidationEpoch;
    private volatile Runnable bulkLifecycleInvalidationGuard;
    private final ThreadLocal<Map<String, JsonNode>> lifecycleSnapshot = new ThreadLocal<>();
    private final ThreadLocal<Map<String, String>> preparedSchemaHashes = new ThreadLocal<>();
    private final ThreadLocal<java.util.concurrent.atomic.AtomicBoolean> inheritedReadLockActive = new ThreadLocal<>();
    private final OpenApiProducerCaptureAccess producerCaptureAccess = new OpenApiProducerCaptureAccess();
    private volatile String bulkOpenApiServingContext;
    private volatile java.util.function.BiConsumer<Long, String> publicationGuard;
    // Immutable reference also read in an attested operational transaction, without cache locks.
    // Authority always comes from publicationGuard, not presence of this reference.
    private volatile PublishedSnapshot publishedSnapshot;
    private final ThreadLocal<PublishedSnapshot> publishedScope = new ThreadLocal<>();
    private final ThreadLocal<OpenApiPublicationCandidate> preparedCandidateScope = new ThreadLocal<>();
    private record PublishedSnapshot(OpenApiPublicationCandidate candidate, long generation) {}
    private record InFlightLoadKey(long invalidationEpoch, String groupName, boolean strict) {}
    private record InFlightLoad(Thread ownerThread, CompletableFuture<CachedDocument> future) {}

    public CachedOpenApiDocumentService(
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            OpenApiDocsSupport openApiDocsSupport
    ) {
        this(restTemplate, objectMapper, openApiDocsSupport, false);
    }

    public CachedOpenApiDocumentService(
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            OpenApiDocsSupport openApiDocsSupport,
            boolean springdocCacheDisabled
    ) {
        this(restTemplate, objectMapper, openApiDocsSupport, springdocCacheDisabled, Duration.ofSeconds(60));
    }

    public CachedOpenApiDocumentService(RestTemplate restTemplate, ObjectMapper objectMapper,
            OpenApiDocsSupport openApiDocsSupport, boolean springdocCacheDisabled, Duration bulkCompositionTimeout) {
        this(restTemplate, objectMapper, openApiDocsSupport, springdocCacheDisabled,
                bulkCompositionTimeout, BulkOpenApiGuardMode.GLOBAL_STRICT);
    }

    public CachedOpenApiDocumentService(RestTemplate restTemplate, ObjectMapper objectMapper,
            OpenApiDocsSupport openApiDocsSupport, boolean springdocCacheDisabled,
            Duration bulkCompositionTimeout, BulkOpenApiGuardMode bulkOpenApiGuardMode) {
        OpenApiInternalRestTemplate.positiveMillis(bulkCompositionTimeout, "bulkCompositionTimeout");
        this.bulkCompositionTimeout = bulkCompositionTimeout;
        this.bulkOpenApiGuardMode = bulkOpenApiGuardMode == null
                ? BulkOpenApiGuardMode.GLOBAL_STRICT
                : bulkOpenApiGuardMode;
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        this.openApiDocsSupport = openApiDocsSupport;
        this.springdocCacheDisabled = springdocCacheDisabled;
    }

    /** Returns the configured OpenAPI read guard mode when governed bulk lifecycle is active. */
    public BulkOpenApiGuardMode bulkOpenApiGuardMode() {
        return bulkOpenApiGuardMode;
    }

    @Override
    public String resolveGroupFromPath(String path) {
        return openApiDocsSupport.resolveGroupFromPath(path);
    }

    private JsonNode publishedGroupDocument(PublishedSnapshot publication, String groupName) {
        return publishedGroupDocument(publication, groupName, false);
    }

    private JsonNode publishedGroupDocument(PublishedSnapshot publication, String groupName, boolean readOnly) {
        if (!publication.candidate().groups().contains(groupName))
            throw new IllegalStateException("Group is outside the published lifecycle snapshot: " + groupName);
        return readOnly
                ? publication.candidate().readOnlyGroupDocument(groupName)
                : publication.candidate().groupDocument(groupName);
    }

    @Override
    public JsonNode getDocumentForGroup(String groupName) {
        return resolveDocumentForGroup(groupName, false);
    }

    /**
     * Returns an internal read-only {@link JsonNode} view of the cached OpenAPI document for
     * {@code groupName}. Callers MUST NOT mutate the returned tree or any nested node.
     */
    public JsonNode getReadOnlyDocumentForGroup(String groupName) {
        return resolveDocumentForGroup(groupName, true);
    }

    private boolean isInsideLifecycleSnapshot() {
        return lifecycleSnapshot.get() != null || preparedCandidateScope.get() != null;
    }

    private JsonNode resolveDocumentForGroup(String groupName, boolean readOnly) {
        return withCacheReadLock(() -> {
            JsonNode scoped = resolveScopedGroupDocument(groupName, readOnly);
            if (scoped != null) {
                return scoped;
            }
            CachedDocument cached = documentCache.get(groupName);
            if (cached != null) {
                return readOnly ? cached.readOnlyDocument() : cached.document();
            }
            CachedDocument effective = loadCachedDocumentSingleFlight(groupName, false);
            return readOnly ? effective.readOnlyDocument() : effective.document();
        });
    }

    private JsonNode resolveScopedGroupDocument(String groupName, boolean readOnly) {
        PublishedSnapshot publication = publishedScope.get();
        if (publication != null) return publishedGroupDocument(publication, groupName, readOnly);
        OpenApiPublicationCandidate prepared = preparedCandidateScope.get();
        if (prepared != null) {
            if (!prepared.groups().contains(groupName))
                throw new IllegalStateException("Group is outside the fresh lifecycle snapshot: " + groupName);
            OpenApiDocumentCapture capture = prepared.groupCapture(groupName);
            return readOnly ? capture.readOnlyDocument() : capture.document();
        }
        Map<String, JsonNode> snapshot = lifecycleSnapshot.get();
        if (snapshot != null) {
            JsonNode document = snapshot.get(groupName);
            if (document == null)
                throw new IllegalStateException("Group is outside the fresh lifecycle snapshot: " + groupName);
            return readOnly ? document : document.deepCopy();
        }
        return null;
    }

    private CachedDocument fetchOrdinaryCachedDocument(String group) {
        try {
            boolean useExactProvenance = isDirectOrSpringProxyOpenApiDocsSupport(openApiDocsSupport);
            if (useExactProvenance) {
                OpenApiDocsSupport.FetchedOpenApiDocument fetched =
                        openApiDocsSupport.fetchOpenApiDocumentWithProvenance(
                                restTemplate, openApiBasePath, group, LOGGER);
                JsonNode groupDoc = fetched != null ? fetched.document() : null;
                if (groupDoc != null) {
                    if (LOGGER.isInfoEnabled()) {
                        long sizeKB = estimateJsonSize(groupDoc) / 1024;
                        LOGGER.info("Documento OpenAPI {} cacheado para grupo '{}' (~{}KB)",
                                fetched.exactGroupDocument() ? "exato" : "especifico", group, sizeKB);
                    }
                    return CachedDocument.owned(
                            documentEntrySequence.incrementAndGet(),
                            groupDoc,
                            fetched.exactGroupDocument());
                }
            } else {
                JsonNode groupDoc = openApiDocsSupport.fetchOpenApiDocument(
                        restTemplate, openApiBasePath, group, LOGGER);
                if (groupDoc != null) {
                    if (LOGGER.isInfoEnabled()) {
                        long sizeKB = estimateJsonSize(groupDoc) / 1024;
                        LOGGER.info("Documento OpenAPI especifico cacheado para grupo '{}' (~{}KB)", group, sizeKB);
                    }
                    return new CachedDocument(documentEntrySequence.incrementAndGet(), groupDoc, false);
                }
            }
            throw new IllegalStateException("OpenAPI document helper returned null for group: " + group);
        } catch (Exception e) {
            LOGGER.error("Falha critica ao buscar documento OpenAPI para grupo '{}': {}", group, e.getMessage());
            throw new IllegalStateException("Failed to retrieve the OpenAPI document for group: " + group, e);
        }
    }

    @Override
    public JsonNode getDocumentForGroupStrict(String groupName) {
        return resolveDocumentForGroupStrict(groupName, false);
    }

    /**
     * Returns an internal read-only {@link JsonNode} view of the exact OpenAPI document for
     * {@code groupName}. Callers MUST NOT mutate the returned tree or any nested node.
     */
    public JsonNode getReadOnlyDocumentForGroupStrict(String groupName) {
        return resolveDocumentForGroupStrict(groupName, true);
    }

    private JsonNode resolveDocumentForGroupStrict(String groupName, boolean readOnly) {
        return withCacheReadLock(() -> {
            JsonNode scoped = resolveScopedGroupDocument(groupName, readOnly);
            if (scoped != null) {
                return scoped;
            }
            CachedDocument cached = documentCache.get(groupName);
            if (cached != null && cached.exactGroupDocument()) {
                return readOnly ? cached.readOnlyDocument() : cached.document();
            }
            CachedDocument stored = loadCachedDocumentSingleFlight(groupName, true);
            return readOnly ? stored.readOnlyDocument() : stored.document();
        });
    }

    private CachedDocument loadCachedDocumentSingleFlight(String groupName, boolean strict) {
        long epoch = this.cacheInvalidationEpoch;
        InFlightLoadKey key = new InFlightLoadKey(epoch, groupName, strict);
        Thread currentThread = Thread.currentThread();
        InFlightLoad created = new InFlightLoad(currentThread, new CompletableFuture<>());
        InFlightLoad existing = inFlightLoads.putIfAbsent(key, created);
        if (existing != null) {
            if (existing.ownerThread() == currentThread) {
                // Avoid self-deadlock if a nested callback re-enters on the same thread.
                return loadAndStoreDirect(groupName, strict, epoch);
            }
            try {
                return existing.future().get();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for OpenAPI document for group: " + groupName, interrupted);
            } catch (ExecutionException executionException) {
                Throwable cause = executionException.getCause();
                if (cause instanceof RuntimeException runtimeException) {
                    throw runtimeException;
                }
                if (cause instanceof Error error) {
                    throw error;
                }
                throw new IllegalStateException("Failed to retrieve the OpenAPI document for group: " + groupName, cause);
            }
        }
        try {
            CachedDocument cached = documentCache.get(groupName);
            if (cached != null && (!strict || cached.exactGroupDocument())) {
                created.future().complete(cached);
                return cached;
            }
            CachedDocument effective = loadAndStoreDirect(groupName, strict, epoch);
            created.future().complete(effective);
            return effective;
        } catch (Throwable failure) {
            created.future().completeExceptionally(failure);
            if (failure instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (failure instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Failed to retrieve the OpenAPI document for group: " + groupName, failure);
        } finally {
            inFlightLoads.remove(key, created);
        }
    }

    private CachedDocument loadAndStoreDirect(String groupName, boolean strict, long expectedEpoch) {
        if (strict) {
            JsonNode fetched = fetchStrictGroupDocument(groupName);
            if (this.cacheInvalidationEpoch != expectedEpoch) {
                return createCachedDocument(documentEntrySequence.incrementAndGet(), fetched, true);
            }
            return storeStrictCachedDocument(groupName, fetched);
        }
        CachedDocument loaded = fetchOrdinaryCachedDocument(groupName);
        if (this.cacheInvalidationEpoch != expectedEpoch) {
            return loaded;
        }
        CachedDocument raced = documentCache.putIfAbsent(groupName, loaded);
        return raced != null ? raced : loaded;
    }

    private JsonNode fetchStrictGroupDocument(String group) {
        try {
            JsonNode groupDoc = openApiDocsSupport.fetchOpenApiGroupDocument(
                    restTemplate, openApiBasePath, group, LOGGER);
            if (groupDoc == null) {
                throw new IllegalStateException("OpenAPI strict group helper returned null for: " + group);
            }
            return groupDoc;
        } catch (Exception e) {
            LOGGER.error("Falha ao buscar documento OpenAPI estrito para grupo '{}': {}", group, e.getMessage());
            throw new IllegalStateException("Failed to retrieve the exact OpenAPI document for group: " + group, e);
        }
    }

    private CachedDocument storeStrictCachedDocument(String groupName, JsonNode groupDoc) {
        return documentCache.compute(groupName, (group, cached) -> {
            if (cached != null && cached.exactGroupDocument()) {
                return cached;
            }
            try {
                return promoteStrictCachedDocument(group, cached, groupDoc);
            } catch (Exception e) {
                LOGGER.error("Falha ao buscar documento OpenAPI estrito para grupo '{}': {}", group, e.getMessage());
                throw new IllegalStateException("Failed to retrieve the exact OpenAPI document for group: " + group, e);
            }
        });
    }

    private CachedDocument promoteStrictCachedDocument(String group, CachedDocument cached, JsonNode groupDoc) {
        // A strict read may prove an existing public entry exact, but cannot replace
        // its content under the read lock. Changes require the guarded refresh path.
        if (cached != null && !groupDoc.equals(cached.readOnlyDocument())) {
            throw new IllegalStateException("Strict OpenAPI group differs from the public cache; "
                    + "a guarded refresh is required: " + group);
        }
        if (LOGGER.isInfoEnabled()) {
            long sizeKB = estimateJsonSize(groupDoc) / 1024;
            LOGGER.info("Documento OpenAPI exato cacheado para grupo '{}' (~{}KB)", group, sizeKB);
        }
        return createCachedDocument(documentEntrySequence.incrementAndGet(), groupDoc, true);
    }

    OpenApiCanonicalOperationResolver.GroupOperationSummary inspectGroupOperationSummaryStrict(String groupName) {
        return withCacheReadLock(() -> {
            OpenApiCanonicalOperationResolver.GroupOperationSummary scoped = inspectScopedSummary(groupName);
            if (scoped != null) {
                return scoped;
            }
            CachedDocument cached = documentCache.get(groupName);
            if (cached != null && cached.exactGroupDocument()) {
                return cached.operationSummary();
            }
            return storeStrictCachedDocument(groupName, fetchStrictGroupDocument(groupName)).operationSummary();
        });
    }

    private OpenApiCanonicalOperationResolver.GroupOperationSummary inspectScopedSummary(String groupName) {
        PublishedSnapshot publication = publishedScope.get();
        if (publication != null) {
            return inspectPublishedSummary(publication, groupName);
        }
        OpenApiPublicationCandidate prepared = preparedCandidateScope.get();
        if (prepared != null) {
            return inspectPreparedSummary(prepared, groupName);
        }
        Map<String, JsonNode> snapshot = lifecycleSnapshot.get();
        if (snapshot != null) {
            return inspectSnapshotSummary(snapshot, groupName);
        }
        return null;
    }

    Map<String, OpenApiCanonicalOperationResolver.GroupOperationSummary> inspectGroupOperationSummariesStrict(
            Collection<String> groupNames
    ) {
        if (groupNames == null || groupNames.isEmpty()) {
            return Map.of();
        }
        List<String> orderedGroups = new ArrayList<>(new LinkedHashSet<>(groupNames));
        return withCacheReadLock(() -> {
            Map<String, OpenApiCanonicalOperationResolver.GroupOperationSummary> summaries =
                    new LinkedHashMap<>(orderedGroups.size());
            for (String group : orderedGroups) {
                OpenApiCanonicalOperationResolver.GroupOperationSummary scoped = inspectScopedSummary(group);
                if (scoped != null) {
                    summaries.put(group, scoped);
                }
            }
            if (summaries.size() == orderedGroups.size()) {
                return Collections.unmodifiableMap(summaries);
            }

            List<String> missing = new ArrayList<>();
            for (String group : orderedGroups) {
                CachedDocument cached = documentCache.get(group);
                if (cached != null && cached.exactGroupDocument()) {
                    summaries.put(group, cached.operationSummary());
                } else {
                    missing.add(group);
                }
            }
            if (missing.isEmpty()) {
                return Collections.unmodifiableMap(summaries);
            }
            if (missing.size() == 1
                    || !isDirectOrSpringProxyOpenApiDocsSupport(openApiDocsSupport)
                    || !(restTemplate instanceof OpenApiInternalRestTemplate internalRestTemplate)
                    || !internalRestTemplate.hasOwnedRequestFactory()) {
                for (String group : missing) {
                    CachedDocument stored = storeStrictCachedDocument(group, fetchStrictGroupDocument(group));
                    summaries.put(group, stored.operationSummary());
                }
                return Collections.unmodifiableMap(summaries);
            }

            Map<String, JsonNode> fetched = fetchStrictGroupDocumentsInParallel(missing, internalRestTemplate);
            for (String group : missing) {
                CachedDocument stored = storeStrictCachedDocument(group, fetched.get(group));
                summaries.put(group, stored.operationSummary());
            }
            return Collections.unmodifiableMap(summaries);
        });
    }

    private OpenApiCanonicalOperationResolver.GroupOperationSummary inspectPublishedSummary(
            PublishedSnapshot publication, String groupName) {
        if (!publication.candidate().groups().contains(groupName)) {
            throw new IllegalStateException("Group is outside the published lifecycle snapshot: " + groupName);
        }
        return publication.candidate().groupCapture(groupName).operationSummary();
    }

    private OpenApiCanonicalOperationResolver.GroupOperationSummary inspectPreparedSummary(
            OpenApiPublicationCandidate prepared, String groupName) {
        if (!prepared.groups().contains(groupName)) {
            throw new IllegalStateException("Group is outside the fresh lifecycle snapshot: " + groupName);
        }
        return prepared.groupCapture(groupName).operationSummary();
    }

    private OpenApiCanonicalOperationResolver.GroupOperationSummary inspectSnapshotSummary(
            Map<String, JsonNode> snapshot, String groupName) {
        JsonNode document = snapshot.get(groupName);
        if (document == null) {
            throw new IllegalStateException("Group is outside the fresh lifecycle snapshot: " + groupName);
        }
        return OpenApiCanonicalOperationResolver.extractGroupOperationSummary(document);
    }

    private Map<String, JsonNode> fetchStrictGroupDocumentsInParallel(
            List<String> missingGroups,
            OpenApiInternalRestTemplate internalRestTemplate
    ) {
        OpenApiInternalRestTemplate.Deadline inheritedDeadline = compositionDeadline.get();
        RequestAttributes inheritedRequestAttributes = RequestContextHolder.getRequestAttributes();
        ParallelRequestOriginSnapshot requestSnapshot = inheritedRequestAttributes instanceof ServletRequestAttributes servlet
                ? ParallelRequestOriginSnapshot.capture(servlet.getRequest())
                : null;
        int cpuCount = Math.max(1, Runtime.getRuntime().availableProcessors());
        int workerCount = Math.min(MAX_STRICT_GROUP_FETCH_CONCURRENCY, Math.min(cpuCount, missingGroups.size()));
        AtomicInteger threadCounter = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(workerCount, runnable -> {
            Thread thread = new Thread(
                    runnable,
                    "praxis-openapi-group-fetch-" + threadCounter.incrementAndGet()
            );
            thread.setDaemon(true);
            return thread;
        });

        // Worker threads never acquire cacheLifecycleLock or touch documentCache; this avoids
        // fair-RWLock read-reentry deadlocks when a concurrent writer queues on clearCaches().
        // Each worker also receives an isolated HttpServletRequest snapshot so live Servlet
        // request objects are never shared across threads.
        var readLockHeldByParent = new java.util.concurrent.atomic.AtomicBoolean(
                cacheLifecycleLock.getReadHoldCount() > 0 || cacheLifecycleLock.isWriteLockedByCurrentThread());
        Map<String, JsonNode> fetched = new LinkedHashMap<>(missingGroups.size());
        List<Future<JsonNode>> futures = new ArrayList<>(missingGroups.size());
        try {
            for (String group : missingGroups) {
                futures.add(executor.submit(() -> {
                    inheritedReadLockActive.set(readLockHeldByParent);
                    if (requestSnapshot != null) {
                        RequestContextHolder.setRequestAttributes(
                                new ServletRequestAttributes(requestSnapshot.newIsolatedRequest()));
                    }
                    try {
                        Supplier<JsonNode> fetch = () -> {
                            JsonNode groupDoc = openApiDocsSupport.fetchOpenApiGroupDocument(
                                    restTemplate, openApiBasePath, group, LOGGER);
                            if (groupDoc == null) {
                                throw new IllegalStateException("OpenAPI strict group helper returned null for: " + group);
                            }
                            return groupDoc;
                        };
                        return inheritedDeadline != null
                                ? internalRestTemplate.withDeadline(inheritedDeadline, fetch)
                                : fetch.get();
                    } finally {
                        try {
                            if (requestSnapshot != null) {
                                RequestContextHolder.resetRequestAttributes();
                            }
                        } finally {
                            inheritedReadLockActive.remove();
                        }
                    }
                }));
            }
            for (int i = 0; i < missingGroups.size(); i++) {
                String group = missingGroups.get(i);
                try {
                    fetched.put(group, futures.get(i).get());
                } catch (InterruptedException e) {
                    futures.forEach(future -> future.cancel(true));
                    Thread.currentThread().interrupt();
                    LOGGER.error("Falha ao buscar documento OpenAPI estrito para grupo '{}': {}", group, e.getMessage());
                    throw new IllegalStateException("Failed to retrieve the exact OpenAPI document for group: " + group, e);
                } catch (ExecutionException e) {
                    futures.forEach(future -> future.cancel(true));
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    LOGGER.error("Falha ao buscar documento OpenAPI estrito para grupo '{}': {}", group, cause.getMessage());
                    throw new IllegalStateException("Failed to retrieve the exact OpenAPI document for group: " + group, cause);
                }
            }
        } finally {
            executor.shutdownNow();
            try {
                executor.awaitTermination(2, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                readLockHeldByParent.set(false);
            }
        }
        return fetched;
    }

    @Override
    public JsonNode refreshDocumentForGroupStrict(String groupName) {
        PublishedSnapshot publication = publishedScope.get();
        if (publication != null) return publishedGroupDocument(publication, groupName);
        OpenApiPublicationCandidate prepared = preparedCandidateScope.get();
        if (prepared != null) {
            if (!prepared.groups().contains(groupName))
                throw new IllegalStateException("Group is outside the fresh lifecycle snapshot: " + groupName);
            return prepared.groupDocument(groupName);
        }
        Map<String, JsonNode> snapshot = lifecycleSnapshot.get();
        if (snapshot != null) {
            JsonNode document = snapshot.get(groupName);
            if (document == null) throw new IllegalStateException("Group is outside the fresh lifecycle snapshot: " + groupName);
            return document.deepCopy();
        }
        if (publicationGuard != null) {
            clearCaches();
            throw new IllegalStateException("Governed OpenAPI refresh requires complete republishing");
        }
        return withBulkLifecycleCompositionLock(() -> {
            cacheInvalidationEpoch = Math.incrementExact(cacheInvalidationEpoch);
            runBulkLifecycleInvalidationGuard();
            if (groupName == null || groupName.isBlank())
                throw new IllegalArgumentException("An exact published OpenAPI group is required");
            JsonNode groupDoc;
            try {
                OpenApiInternalRestTemplate.Deadline deadline = compositionDeadline.get();
                Supplier<JsonNode> fetch = () -> openApiDocsSupport.fetchFreshOpenApiGroupDocument(
                        restTemplate, openApiBasePath, groupName, LOGGER);
                groupDoc = (deadline != null
                        && restTemplate instanceof OpenApiInternalRestTemplate internal
                        && internal.hasOwnedRequestFactory()
                        && !internal.hasActiveDeadline())
                        ? internal.withDeadline(deadline, fetch)
                        : fetch.get();
                if (groupDoc == null || !groupDoc.isObject()) {
                    throw new IllegalStateException("OpenAPI strict group helper returned no object for: " + groupName);
                }
            } catch (Exception e) {
                LOGGER.error("Falha ao atualizar documento OpenAPI estrito para grupo '{}': {}", groupName, e.getMessage());
                throw new IllegalStateException("Failed to refresh the exact OpenAPI document for group: " + groupName, e);
            }
            if (LOGGER.isInfoEnabled()) {
                long sizeKB = estimateJsonSize(groupDoc) / 1024;
                LOGGER.info("Documento OpenAPI exato atualizado para grupo '{}' (~{}KB)", groupName, sizeKB);
            }
            CachedDocument stored = createCachedDocument(documentEntrySequence.incrementAndGet(), groupDoc, true);
            documentCache.put(groupName, stored);
            schemaHashCache.clear();
            return stored.document();
        });
    }

    @Override
    public String getOrComputeSchemaHash(String schemaId, Supplier<JsonNode> payloadSupplier) {
        return withCacheReadLock(() -> {
            Map<String, String> isolated = preparedSchemaHashes.get();
            Map<String, String> target = isolated == null ? schemaHashCache : isolated;
            String existing = target.get(schemaId);
            if (existing != null) {
                return existing;
            }
            JsonNode payloadNode = payloadSupplier.get();
            JsonNode canonical = schemaCanonicalizer.canonicalize(payloadNode);
            String computed = SchemaHashUtil.sha256Hex(canonical);
            String raced = target.putIfAbsent(schemaId, computed);
            return raced != null ? raced : computed;
        });
    }

    private <T> T withCacheReadLock(Supplier<T> action) {
        if (publishedScope.get() != null) return action.get();
        if (publicationGuard != null && !isInsideLifecycleSnapshot()) {
            if (bulkOpenApiGuardMode == BulkOpenApiGuardMode.BULK_SCOPED) {
                boolean activeTx = org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive();
                if (activeTx && !cacheLifecycleLock.isWriteLockedByCurrentThread()) {
                    return withPublishedBulkOpenApiPublication((candidate, generation) -> action.get());
                }
                if (publishedSnapshot != null && !cacheLifecycleLock.isWriteLockedByCurrentThread()) {
                    try {
                        return withPublishedBulkOpenApiPublication((candidate, generation) -> action.get());
                    } catch (GovernedOpenApiPublicationUnavailableException unavailableInBulkScopedMode) {
                        // Non-bulk OpenAPI and schema reads fall back to local cache serving when
                        // governed publication is suspended, drifted, or mid-transition.
                    }
                }
            } else {
                return withPublishedBulkOpenApiPublication((candidate, generation) -> action.get());
            }
        }
        if (holdsOrInheritsCacheReadLock()) {
            return action.get();
        }
        cacheLifecycleLock.readLock().lock();
        try {
            return action.get();
        } finally {
            cacheLifecycleLock.readLock().unlock();
        }
    }

    private boolean holdsOrInheritsCacheReadLock() {
        if (cacheLifecycleLock.getReadHoldCount() > 0 || cacheLifecycleLock.isWriteLockedByCurrentThread()) {
            return true;
        }
        java.util.concurrent.atomic.AtomicBoolean inherited = inheritedReadLockActive.get();
        return inherited != null && inherited.get();
    }

    @Override
    public void clearCaches() {
        // Once a caller holds the publication lock, suspension/cleanup is an obligation, not
        // a new admission. In particular known drift must still fence after its budget expires.
        if (cacheLifecycleLock.isWriteLockedByCurrentThread()) {
            invalidateUnderWriteLock();
        } else {
            withBulkLifecycleCompositionLock(() -> { invalidateUnderWriteLock(); return null; });
        }
    }

    private void invalidateUnderWriteLock() {
        cacheInvalidationEpoch = Math.incrementExact(cacheInvalidationEpoch);
        boolean previousFence = invalidationFence.get();
        invalidationFence.set(true);
        try {
            runBulkLifecycleInvalidationGuard();
            int cacheSize = documentCache.size();
            int schemaCacheSize = schemaHashCache.size();
            publishedSnapshot = null;
            documentCache.clear();
            schemaHashCache.clear();
            inFlightLoads.clear();
            LOGGER.info("OpenAPI document and schema-hash caches cleared: {} documents, {} hashes", cacheSize, schemaCacheSize);
        } finally {
            if (previousFence) invalidationFence.set(true);
            else invalidationFence.remove();
        }
    }

    @Override
    public synchronized void installBulkLifecycleInvalidationGuard(Runnable guard) {
        if (guard == null) throw new IllegalArgumentException("guard is required");
        if (bulkLifecycleInvalidationGuard != null && bulkLifecycleInvalidationGuard != guard)
            throw new IllegalStateException("A different bulk lifecycle cache invalidation guard is already installed");
        bulkLifecycleInvalidationGuard = guard;
    }

    @Override
    public <T> T withBulkLifecycleCompositionLock(Supplier<T> action) {
        if (action == null) throw new IllegalArgumentException("action is required");
        if (cacheLifecycleLock.isWriteLockedByCurrentThread() && invalidationFence.get())
            return action.get();
        if (cacheLifecycleLock.getReadHoldCount() > 0 && !cacheLifecycleLock.isWriteLockedByCurrentThread())
            throw new IllegalStateException("A schema read cannot upgrade to the bulk lifecycle write lock");
        return withCompositionDeadline(() -> withTimedLock(cacheLifecycleLock.writeLock(), action));
    }

    @Override
    public <T> T withSchemaCacheReadLock(Supplier<T> action) {
        if (action == null) throw new IllegalArgumentException("action is required");
        return withCacheReadLock(action);
    }

    @Override
    public <T> T withReadOnlyDocumentProjection(Supplier<T> action) {
        if (action == null) throw new IllegalArgumentException("action is required");
        if (publishedScope.get() != null || isInsideLifecycleSnapshot()) {
            return action.get();
        }
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                && isGovernedBulkOpenApiLifecycleInstalled()) {
            return withPublishedBulkOpenApiPublication((candidate, generation) -> action.get());
        }
        return withCacheReadLock(action);
    }

    @Override
    public <T> T withFreshBulkLifecycleDocuments(Set<String> groups, Supplier<T> action) {
        if (publicationGuard != null)
            throw new IllegalStateException("Governed lifecycle must compose its published photograph, not a fresh source");
        if (groups == null || groups.isEmpty() || action == null)
            throw new IllegalArgumentException("groups and action are required");
        if (!supportsFreshBulkLifecycleComposition())
            throw new IllegalStateException("Fresh bulk composition requires a local uncached source and Metadata-owned bounded HTTP transport");
        if (isInsideLifecycleSnapshot() || cacheLifecycleLock.isWriteLockedByCurrentThread()
                || cacheLifecycleLock.getReadHoldCount() > 0)
            throw new IllegalStateException("Fresh lifecycle preparation must start outside cache locks and snapshots");
        for (String group : groups) {
            if (group == null || group.isBlank() || !group.equals(group.strip()))
                throw new IllegalArgumentException("OpenAPI group identities must be canonical");
        }
        var internal = (OpenApiInternalRestTemplate) restTemplate;
        long transportRevision = internal.transportRevision();
        return withCompositionDeadline(() -> withTimedLock(compositionPreparationLock, () -> {
            internal.requireTransportRevision(transportRevision);
            Map<String, JsonNode> publicDocuments = new LinkedHashMap<>();
            long capturedEpoch = withTimedLock(cacheLifecycleLock.readLock(), () -> {
                for (String group : groups) {
                    CachedDocument cached = documentCache.get(group);
                    if (cached != null) publicDocuments.put(group, cached.readOnlyDocument());
                }
                return cacheInvalidationEpoch;
            });
            Map<String, JsonNode> fresh = new LinkedHashMap<>();
            for (String group : groups.stream().sorted().toList()) {
                if (!publicDocuments.containsKey(group)) {
                    JsonNode ordinary = ((OpenApiInternalRestTemplate) restTemplate).withDeadline(compositionDeadline.get(),
                            () -> openApiDocsSupport.fetchOpenApiDocument(restTemplate, openApiBasePath, group, LOGGER));
                    if (ordinary == null || !ordinary.isObject())
                        throw new IllegalStateException("Public OpenAPI group document is unavailable: " + group);
                    publicDocuments.put(group, ordinary.deepCopy());
                }
                JsonNode document = ((OpenApiInternalRestTemplate) restTemplate).withDeadline(compositionDeadline.get(),
                        () -> openApiDocsSupport.fetchFreshOpenApiGroupDocument(
                                restTemplate, openApiBasePath, group, LOGGER));
                if (document == null || !document.isObject())
                    throw new IllegalStateException("Fresh exact OpenAPI group document is unavailable: " + group);
                fresh.put(group, document.deepCopy());
            }
            return withBulkLifecycleCompositionLock(() -> {
                if (cacheInvalidationEpoch != capturedEpoch)
                    throw new IllegalStateException("OpenAPI caches were invalidated during fresh lifecycle preparation");
                for (var entry : fresh.entrySet()) {
                    CachedDocument cached = documentCache.get(entry.getKey());
                    if (!entry.getValue().equals(publicDocuments.get(entry.getKey()))
                            || (cached != null && !entry.getValue().equals(cached.readOnlyDocument()))) {
                        // The durable guard observes the old cache before either cache is cleared.
                        clearCaches();
                        throw new IllegalStateException("Public OpenAPI cache differs from the fresh lifecycle document: " + entry.getKey());
                    }
                }
                internal.requireTransportRevision(transportRevision);
                compositionDeadline.get().remainingNanos();
                // Only publish cold entries after every independent public/fresh comparison passed.
                for (var entry : fresh.entrySet())
                    documentCache.putIfAbsent(entry.getKey(),
                            new CachedDocument(documentEntrySequence.incrementAndGet(), entry.getValue(), true));
                lifecycleSnapshot.set(Map.copyOf(fresh));
                try {
                    return action.get();
                } finally {
                    lifecycleSnapshot.remove();
                }
            });
        }));
    }

    /**
     * Prepares the whole producer response set outside cache locks and transactions.
     * It neither changes the public cache nor publishes a durable generation.
     */
    public OpenApiPublicationCandidate prepareBulkOpenApiPublication(Set<String> groups) {
        if (groups == null || groups.isEmpty()) throw new IllegalArgumentException("groups are required");
        Set<String> capturedGroups = Set.copyOf(groups);
        for (String group : capturedGroups) OpenApiPublicationCandidate.requireGroup(group);
        String basePath = OpenApiPublicationCandidate.requireBasePath(openApiBasePath);
        if (!supportsFreshBulkLifecycleComposition())
            throw new IllegalStateException("Publication preparation requires the Metadata-owned bounded fresh source");
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || isInsideLifecycleSnapshot() || cacheLifecycleLock.isWriteLockedByCurrentThread()
                || cacheLifecycleLock.getReadHoldCount() > 0)
            throw new IllegalStateException("Publication preparation must start outside transactions, cache locks and snapshots");
        String contextPath = openApiDocsSupport.localPublicationContextPath();
        if (!contextPath.isEmpty()) OpenApiPublicationCandidate.requireBasePath(contextPath);
        var internal = (OpenApiInternalRestTemplate) restTemplate;
        long transportRevision = internal.transportRevision();
        try {
          return withCompositionDeadline(() -> withTimedLock(compositionPreparationLock, () -> {
            internal.requireTransportRevision(transportRevision);
            long epoch = withTimedLock(cacheLifecycleLock.readLock(), () -> cacheInvalidationEpoch);
            ObjectMapper parser = objectMapper.copy();
            var paths = new java.util.TreeSet<String>();
            paths.add(basePath);
            paths.add(basePath + "/swagger-config");
            for (String group : capturedGroups) paths.add(OpenApiPublicationCandidate.groupPath(basePath, group));
            Map<String, OpenApiDocumentCapture> captures = new LinkedHashMap<>();
            for (String path : paths) {
                var capture = internal.withProducerCapture(producerCaptureAccess, contextPath, path,
                        compositionDeadline.get(), () ->
                        openApiDocsSupport.fetchFreshOpenApiResponseCapture(restTemplate, path, LOGGER, parser));
                captures.put(path, capture);
            }
            return withTimedLock(cacheLifecycleLock.readLock(), () -> {
                internal.requireTransportRevision(transportRevision);
                compositionDeadline.get().remainingNanos();
                if (cacheInvalidationEpoch != epoch)
                    throw new IllegalStateException("OpenAPI publication was invalidated during preparation");
                return new OpenApiPublicationCandidate(this, epoch, transportRevision, basePath, contextPath, capturedGroups, captures);
            });
          }));
        } catch (RuntimeException unavailablePreparation) {
            throw new GovernedOpenApiPublicationUnavailableException(unavailablePreparation);
        }
    }

    String bulkOpenApiBasePath() { return openApiBasePath; }
    boolean consumeBulkOpenApiProducer(jakarta.servlet.http.HttpServletRequest request) {
        return producerCaptureAccess.consume(request);
    }
    synchronized void markBulkOpenApiServingInstalled(String contextPath) {
        java.util.Objects.requireNonNull(contextPath, "contextPath");
        if (!contextPath.isEmpty()) OpenApiPublicationCandidate.requireBasePath(contextPath);
        if (bulkOpenApiServingContext != null && !bulkOpenApiServingContext.equals(contextPath))
            throw new IllegalStateException("Governed serving is bound to another Servlet context");
        bulkOpenApiServingContext = contextPath;
    }

    /** Register the durable tuple check: a short owned read outside a unit, or its attested bound connection inside. */
    public synchronized void installBulkLifecyclePublicationGuard(java.util.function.BiConsumer<Long, String> guard) {
        java.util.Objects.requireNonNull(guard, "guard");
        if (publicationGuard != null && publicationGuard != guard)
            throw new IllegalStateException("A different durable publication guard is already installed");
        publicationGuard = guard;
    }

    /** Install only after the caller has committed the exact global generation and digest. */
    public void installBulkOpenApiPublication(OpenApiPublicationCandidate candidate, long generation) {
        java.util.Objects.requireNonNull(candidate, "candidate");
        if (generation <= 0) throw new IllegalArgumentException("Published generation must be positive");
        requireOutsidePublicationScope();
        if (bulkOpenApiServingContext == null || publicationGuard == null)
            throw new IllegalStateException("Governed serving and durable publication validation are required");
        withCompositionDeadline(() -> withTimedLock(cacheLifecycleLock.writeLock(), () -> {
            requirePreparedCandidate(candidate);
            if (!candidate.contextPath().equals(bulkOpenApiServingContext))
                throw new IllegalStateException("Prepared publication differs from the registered Servlet context");
            publicationGuard.accept(generation, candidate.digest());
            requirePreparedCandidate(candidate);
            documentCache.clear();
            schemaHashCache.clear();
            // Installation has no durable mutation and cannot promote an operation to READY.
            publishedSnapshot = new PublishedSnapshot(candidate, generation);
            return null;
        }));
    }

    @Override
    public void requireBulkOpenApiServing() {
        if (bulkOpenApiServingContext == null || publicationGuard == null || !supportsFreshBulkLifecycleComposition())
            throw new IllegalStateException("Governed serving and durable validation must be installed");
    }

    @Override
    public <T> T withPreparedBulkOpenApiCommit(OpenApiPublicationCandidate candidate, Supplier<T> commit) {
        java.util.Objects.requireNonNull(candidate, "candidate");
        java.util.Objects.requireNonNull(commit, "commit");
        requireOutsidePublicationScope();
        requireBulkOpenApiServing();
        return withCompositionDeadline(() -> withTimedLock(cacheLifecycleLock.writeLock(), () -> {
            requirePreparedCandidate(candidate);
            if (!candidate.contextPath().equals(bulkOpenApiServingContext))
                throw new IllegalStateException("Prepared publication differs from the registered Servlet context");
            // Signal commit-scope containment without copying all group JsonNodes onto the thread.
            lifecycleSnapshot.set(Map.of());
            preparedCandidateScope.set(candidate);
            preparedSchemaHashes.set(new ConcurrentHashMap<>());
            // Validate before admission. An admitted committed transaction is never timed out afterward.
            try { return commit.get(); }
            finally { preparedSchemaHashes.remove(); preparedCandidateScope.remove(); lifecycleSnapshot.remove(); }
        }));
    }

    @Override
    public String admittedPublicationRevision() {
        PublishedSnapshot publication = publishedScope.get();
        return publication == null ? null : publication.generation() + ":" + publication.candidate().digest();
    }

    @Override
    public boolean hasLocalPublishedBulkOpenApiPublication() {
        cacheLifecycleLock.readLock().lock();
        try { return publishedSnapshot != null; }
        finally { cacheLifecycleLock.readLock().unlock(); }
    }

    @Override
    public boolean isGovernedBulkOpenApiLifecycleInstalled() {
        return bulkOpenApiServingContext != null
                || publicationGuard != null
                || bulkLifecycleInvalidationGuard != null
                || publishedSnapshot != null
                || publishedScope.get() != null
                || preparedCandidateScope.get() != null
                || lifecycleSnapshot.get() != null;
    }

    private static boolean isDirectOrSpringProxyOpenApiDocsSupport(OpenApiDocsSupport support) {
        if (support == null) {
            return false;
        }
        if (support.getClass() == OpenApiDocsSupport.class) {
            return true;
        }
        return AopUtils.isAopProxy(support)
                && AopProxyUtils.ultimateTargetClass(support) == OpenApiDocsSupport.class;
    }

    @Override
    public Object localPublishedBulkOpenApiPublicationToken() {
        OpenApiPublicationCandidate prepared = preparedCandidateScope.get();
        if (prepared != null) return prepared.publicationToken();
        PublishedSnapshot published = publishedScope.get();
        if (published != null) return published.candidate().publicationToken();
        PublishedSnapshot current = publishedSnapshot;
        return current == null ? null : current.candidate().publicationToken();
    }

    @Override
    public Object groupDocumentCacheToken(String groupName) {
        if (groupName == null) {
            return null;
        }
        OpenApiPublicationCandidate prepared = preparedCandidateScope.get();
        if (prepared != null) {
            if (!prepared.groups().contains(groupName)) {
                return null;
            }
            return new GroupDocumentCacheToken(cacheInvalidationEpoch, prepared.identityId(), groupName, 0L);
        }
        if (lifecycleSnapshot.get() != null) {
            return null;
        }
        PublishedSnapshot publication = publishedScope.get();
        if (publication != null) {
            if (!publication.candidate().groups().contains(groupName)) {
                return null;
            }
            return new GroupDocumentCacheToken(cacheInvalidationEpoch, publication.candidate().identityId(), groupName, 0L);
        }
        if (publicationGuard != null) {
            return null;
        }
        CachedDocument cached = documentCache.get(groupName);
        if (cached == null) {
            return null;
        }
        return new GroupDocumentCacheToken(cacheInvalidationEpoch, 0L, groupName, cached.entryId());
    }

    @Override
    public <T> T withPublishedBulkOpenApiPublication(java.util.function.BiFunction<OpenApiPublicationCandidate, Long, T> composition) {
        java.util.Objects.requireNonNull(composition, "composition");
        if (isInsideLifecycleSnapshot() || publishedScope.get() != null
                || cacheLifecycleLock.isWriteLockedByCurrentThread() || cacheLifecycleLock.getReadHoldCount() > 0)
            throw new IllegalStateException("Published reads must start outside cache locks and snapshots");
        // A unit already holds durable namespace/global/operation locks. Taking a cache lock
        // here would invert publication's cache-WRITE -> durable-UPDATE order. The installed
        // reference is immutable; its guard must attest the caller's bound connection instead.
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            return withCompositionDeadline(() -> readPublishedSnapshot(composition));
        return withCompositionDeadline(() -> withTimedLock(cacheLifecycleLock.readLock(),
                () -> readPublishedSnapshot(composition)));
    }

    private <T> T readPublishedSnapshot(java.util.function.BiFunction<OpenApiPublicationCandidate, Long, T> composition) {
        PublishedSnapshot snapshot = publishedSnapshot;
        requirePublishedSnapshot(snapshot);
        publishedScope.set(snapshot);
        try {
            T result = composition.apply(snapshot.candidate(), snapshot.generation());
            requirePublishedSnapshot(snapshot);
            return result;
        } finally { publishedScope.remove(); }
    }

    private void requireOutsidePublicationScope() {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || isInsideLifecycleSnapshot() || cacheLifecycleLock.isWriteLockedByCurrentThread()
                || cacheLifecycleLock.getReadHoldCount() > 0)
            throw new IllegalStateException("Publication must start outside transactions, cache locks and snapshots");
    }

    private void requirePublishedSnapshot(PublishedSnapshot snapshot) {
        try {
            if (bulkOpenApiServingContext == null || publicationGuard == null || snapshot == null
                    || publishedSnapshot != snapshot)
                throw new IllegalStateException("No governed OpenAPI publication is installed locally");
            if (!snapshot.candidate().contextPath().equals(bulkOpenApiServingContext))
                throw new IllegalStateException("Published context differs from its registered Servlet context");
            requireCandidateSourceFence(snapshot.candidate());
            publicationGuard.accept(snapshot.generation(), snapshot.candidate().digest());
            if (publishedSnapshot != snapshot)
                throw new IllegalStateException("Published photograph changed during its durable guard");
            requireCandidateSourceFence(snapshot.candidate());

        } catch (GovernedOpenApiPublicationUnavailableException alreadyClassified) {
            throw alreadyClassified;
        } catch (IllegalStateException | org.springframework.transaction.TransactionException
                | org.springframework.dao.DataAccessException unavailablePublication) {
            // Only this publication guard is a known availability boundary. Callback and
            // programming failures elsewhere retain their existing error classification.
            throw new GovernedOpenApiPublicationUnavailableException(unavailablePublication);
        }
    }

    OpenApiDocumentCapture publishedBulkOpenApiResponse(String contextPath, String exactPath) {
        requireOutsidePublicationScope();
        if (bulkOpenApiGuardMode == BulkOpenApiGuardMode.BULK_SCOPED) {
            if (publishedSnapshot == null) {
                return null;
            }
            return withCompositionDeadline(() -> {
                if (!cacheLifecycleLock.readLock().tryLock()) {
                    return null;
                }
                try {
                    compositionDeadline.get().remainingNanos();
                    PublishedSnapshot snapshot = publishedSnapshot;
                    if (snapshot == null) {
                        return null;
                    }
                    requirePublishedSnapshot(snapshot);
                    if (!snapshot.candidate().contextPath().equals(contextPath)) {
                        return null;
                    }
                    OpenApiDocumentCapture capture = snapshot.candidate().response(exactPath);
                    requirePublishedSnapshot(snapshot);
                    return capture;
                } catch (GovernedOpenApiPublicationUnavailableException unavailableInBulkScopedMode) {
                    return null;
                } finally {
                    cacheLifecycleLock.readLock().unlock();
                }
            });
        }
        return withCompositionDeadline(() -> withTimedLock(cacheLifecycleLock.readLock(), () -> {
            PublishedSnapshot snapshot = publishedSnapshot;
            requirePublishedSnapshot(snapshot);
            if (!snapshot.candidate().contextPath().equals(contextPath))
                throw new IllegalStateException("Published context differs from the current serving context");
            OpenApiDocumentCapture capture = snapshot.candidate().response(exactPath);
            requirePublishedSnapshot(snapshot);
            return capture;
        }));
    }

    @Override
    public <T> T withPreparedBulkOpenApiPublication(OpenApiPublicationCandidate candidate, Supplier<T> composition) {
        java.util.Objects.requireNonNull(candidate, "candidate");
        java.util.Objects.requireNonNull(composition, "composition");
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || isInsideLifecycleSnapshot() || cacheLifecycleLock.isWriteLockedByCurrentThread()
                || cacheLifecycleLock.getReadHoldCount() > 0)
            throw new IllegalStateException("Prepared composition must start outside transactions, cache locks and snapshots");
        return withCompositionDeadline(() -> withTimedLock(cacheLifecycleLock.readLock(), () -> {
            requirePreparedCandidate(candidate);
            preparedCandidateScope.set(candidate);
            preparedSchemaHashes.set(new ConcurrentHashMap<>());
            try {
                T result = composition.get();
                requirePreparedCandidate(candidate);
                return result;
            } finally {
                preparedSchemaHashes.remove();
                preparedCandidateScope.remove();
            }
        }));
    }

    private void requirePreparedCandidate(OpenApiPublicationCandidate candidate) {
        requireCandidateSourceFence(candidate);
        if (!candidate.contextPath().equals(openApiDocsSupport.localPublicationContextPath()))
            throw new IllegalStateException("Prepared publication context differs from its local producer");
    }

    private void requireCandidateSourceFence(OpenApiPublicationCandidate candidate) {
        if (!supportsFreshBulkLifecycleComposition())
            throw new IllegalStateException("Prepared publication source is no longer supported");
        var internal = (OpenApiInternalRestTemplate) restTemplate;
        long transportRevision = internal.transportRevision();
        if (!candidate.belongsTo(this, cacheInvalidationEpoch, transportRevision)
                || !candidate.basePath().equals(openApiBasePath))
            throw new IllegalStateException("Prepared publication is foreign or its local source fence changed");
        internal.requireTransportRevision(transportRevision);
        if (compositionDeadline.get() != null) compositionDeadline.get().remainingNanos();
    }

    @Override
    public BulkLifecycleDocumentFence admitContextualReadPublication() {
        if (publicationGuard == null) return null;
        requireOutsidePublicationScope();
        if (publishedScope.get() != null) {
            throw new IllegalStateException("Contextual read admission requires an independent publication scope");
        }
        if (bulkOpenApiGuardMode == BulkOpenApiGuardMode.BULK_SCOPED) {
            if (publishedSnapshot == null) {
                return null;
            }
            try {
                return capturePublishedDocumentFence();
            } catch (GovernedOpenApiPublicationUnavailableException unavailableInBulkScopedMode) {
                return null;
            }
        }
        return capturePublishedDocumentFence();
    }

    private BulkLifecycleDocumentFence capturePublishedDocumentFence() {
        return withCompositionDeadline(() -> withTimedLock(cacheLifecycleLock.readLock(), () -> {
            PublishedSnapshot snapshot = publishedSnapshot;
            requirePublishedSnapshot(snapshot);
            return newDocumentFence(snapshot);
        }));
    }

    @Override
    public BulkLifecycleDocumentFence captureBulkLifecycleDocumentFence() {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || (!isInsideLifecycleSnapshot() && publishedScope.get() == null)
                || (!cacheLifecycleLock.isWriteLockedByCurrentThread() && publishedScope.get() == null))
            throw new IllegalStateException(
                    "A document fence must be captured inside its prepared or published lifecycle photograph outside transactions "
                            + "(run discovery outside @Transactional / Propagation.NOT_SUPPORTED, or use withReadOnlyDocumentProjection / withPublishedBulkOpenApiPublication for immutable structural reads)");
        return newDocumentFence(publishedScope.get());
    }

    private BulkLifecycleDocumentFence newDocumentFence(PublishedSnapshot capturedPublication) {
        var owner = Thread.currentThread();
        var deadline = compositionDeadline.get();
        long epoch = cacheInvalidationEpoch;
        var internal = (OpenApiInternalRestTemplate) restTemplate;
        long transportRevision = internal.transportRevision();
        internal.requireTransportRevision(transportRevision);
        deadline.remainingNanos();
        return new BulkLifecycleDocumentFence() {
            private volatile boolean closed;

            private void validate() {
                if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
                    throw new IllegalStateException(
                            "Response document fences must be read outside operational transactions "
                                    + "(use withReadOnlyDocumentProjection / withPublishedBulkOpenApiPublication for immutable structural reads inside transactions)");
                if (closed || Thread.currentThread() != owner)
                    throw new IllegalStateException("The lifecycle document fence is closed or belongs to another thread");
                deadline.remainingNanos();
                try {
                    if (cacheInvalidationEpoch != epoch)
                        throw new IllegalStateException("OpenAPI caches changed after lifecycle descriptor capture");
                    internal.requireTransportRevision(transportRevision);
                    if (capturedPublication != null && publishedSnapshot != capturedPublication)
                        throw new IllegalStateException("Published photograph changed after descriptor capture");
                } catch (IllegalStateException drift) {
                    if (capturedPublication == null) throw drift;
                    throw new GovernedOpenApiPublicationUnavailableException(drift);
                }
                if (capturedPublication != null) requirePublishedSnapshot(capturedPublication);
            }

            private <T> T withReadLock(Supplier<T> verification) {
                if (closed || Thread.currentThread() != owner)
                    throw new IllegalStateException("The lifecycle document fence is closed or belongs to another thread");
                if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
                    throw new IllegalStateException(
                            "Response document fences must be read outside operational transactions "
                                    + "(use withReadOnlyDocumentProjection / withPublishedBulkOpenApiPublication for immutable structural reads inside transactions)");
                return withTimedLock(cacheLifecycleLock.readLock(), deadline, verification);
            }

            @Override public String publicationRevision() {
                return capturedPublication == null ? null
                        : capturedPublication.generation() + ":" + capturedPublication.candidate().digest();
            }

            @Override public void verify() {
                withReadLock(() -> {
                    validate();
                    deadline.remainingNanos();
                    return null;
                });
            }

            @Override public <T> T read(Supplier<T> verification) {
                java.util.Objects.requireNonNull(verification, "verification");
                return withReadLock(() -> {
                    validate();
                    T result = verification.get();
                    validate();
                    return result;
                });
            }

            @Override public void close() { closed = true; }
        };
    }

    private <T> T withCompositionDeadline(Supplier<T> action) {
        boolean owner = compositionDeadline.get() == null;
        if (owner) compositionDeadline.set(new OpenApiInternalRestTemplate.Deadline(bulkCompositionTimeout));
        try {
            compositionDeadline.get().remainingNanos();
            return action.get();
        } finally {
            if (owner) compositionDeadline.remove();
        }
    }

    private <T> T withTimedLock(Lock lock, Supplier<T> action) {
        return withTimedLock(lock, compositionDeadline.get(), action);
    }

    private <T> T withTimedLock(Lock lock, OpenApiInternalRestTemplate.Deadline deadline, Supplier<T> action) {
        try {
            if (!lock.tryLock(deadline.remainingNanos(), TimeUnit.NANOSECONDS))
                throw new IllegalStateException("Bulk OpenAPI composition admission budget exhausted waiting for a lock");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the bulk OpenAPI composition lock", interrupted);
        }
        try {
            deadline.remainingNanos();
            return action.get();
        } finally {
            lock.unlock();
        }
    }

    @Override
    public boolean supportsFreshBulkLifecycleComposition() {
        return springdocCacheDisabled && !openApiDocsSupport.usesConfiguredInternalBaseUrl()
                && restTemplate instanceof OpenApiInternalRestTemplate internal && internal.hasUnmodifiedProducerTransport();
    }

    @Override
    public boolean supportsFreshBulkLifecyclePublicCacheCoherence() {
        return supportsFreshBulkLifecycleComposition();
    }

    private void runBulkLifecycleInvalidationGuard() {
        Runnable guard = bulkLifecycleInvalidationGuard;
        if (guard != null) guard.run();
    }

    private CachedDocument createCachedDocument(long entryId, JsonNode groupDoc, boolean exactGroupDocument) {
        return isDirectOrSpringProxyOpenApiDocsSupport(openApiDocsSupport)
                ? CachedDocument.owned(entryId, groupDoc, exactGroupDocument)
                : new CachedDocument(entryId, groupDoc, exactGroupDocument);
    }

    private long estimateJsonSize(JsonNode jsonNode) {
        CountingOutputStream counter = new CountingOutputStream();
        try {
            objectMapper.writeValue(counter, jsonNode);
            return counter.count;
        } catch (IOException e) {
            return 0;
        }
    }

    private static final class CountingOutputStream extends OutputStream {
        private long count;

        @Override
        public void write(int b) {
            count++;
        }

        @Override
        public void write(byte[] b, int off, int len) {
            count += len;
        }
    }

    private static final class CachedDocument {
        private final long entryId;
        private final JsonNode document;
        private final boolean exactGroupDocument;
        private volatile OpenApiCanonicalOperationResolver.GroupOperationSummary operationSummary;

        private CachedDocument(long entryId, JsonNode document, boolean exactGroupDocument) {
            this(entryId, document, exactGroupDocument, true);
        }

        private CachedDocument(long entryId, JsonNode document, boolean exactGroupDocument, boolean copy) {
            if (document == null) throw new IllegalArgumentException("document is required");
            this.entryId = entryId;
            this.document = copy ? document.deepCopy() : document;
            this.exactGroupDocument = exactGroupDocument;
        }

        static CachedDocument owned(long entryId, JsonNode document, boolean exactGroupDocument) {
            return new CachedDocument(entryId, document, exactGroupDocument, false);
        }

        long entryId() {
            return entryId;
        }

        boolean exactGroupDocument() {
            return exactGroupDocument;
        }

        JsonNode document() {
            return document.deepCopy();
        }

        JsonNode readOnlyDocument() {
            return document;
        }

        OpenApiCanonicalOperationResolver.GroupOperationSummary operationSummary() {
            OpenApiCanonicalOperationResolver.GroupOperationSummary summary = operationSummary;
            if (summary != null) {
                return summary;
            }
            synchronized (this) {
                summary = operationSummary;
                if (summary == null) {
                    summary = OpenApiCanonicalOperationResolver.extractGroupOperationSummary(document);
                    operationSummary = summary;
                }
                return summary;
            }
        }
    }

    private record ParallelRequestOriginSnapshot(
            String scheme,
            String serverName,
            int serverPort,
            String localAddr,
            String localName,
            int localPort,
            String remoteAddr,
            String remoteHost,
            int remotePort,
            String contextPath,
            String servletPath,
            String pathInfo,
            String requestUri,
            String requestUrl,
            String queryString,
            String method,
            String protocol,
            Locale locale,
            Map<String, List<String>> headers
    ) {
        static ParallelRequestOriginSnapshot capture(HttpServletRequest request) {
            if (request == null) {
                return null;
            }
            Map<String, List<String>> headerSnapshot = new LinkedHashMap<>();
            Enumeration<String> names = request.getHeaderNames();
            if (names != null) {
                while (names.hasMoreElements()) {
                    String name = names.nextElement();
                    if (name == null) {
                        continue;
                    }
                    List<String> values = new ArrayList<>();
                    Enumeration<String> rawValues = request.getHeaders(name);
                    if (rawValues != null) {
                        while (rawValues.hasMoreElements()) {
                            values.add(rawValues.nextElement());
                        }
                    }
                    headerSnapshot.put(name.toLowerCase(Locale.ROOT), Collections.unmodifiableList(values));
                }
            }
            StringBuffer url = request.getRequestURL();
            return new ParallelRequestOriginSnapshot(
                    request.getScheme(),
                    request.getServerName(),
                    request.getServerPort(),
                    request.getLocalAddr(),
                    request.getLocalName(),
                    request.getLocalPort(),
                    request.getRemoteAddr(),
                    request.getRemoteHost(),
                    request.getRemotePort(),
                    request.getContextPath() != null ? request.getContextPath() : "",
                    request.getServletPath() != null ? request.getServletPath() : "",
                    request.getPathInfo(),
                    request.getRequestURI() != null ? request.getRequestURI() : "",
                    url != null ? url.toString() : "",
                    request.getQueryString(),
                    request.getMethod() != null ? request.getMethod() : "GET",
                    request.getProtocol() != null ? request.getProtocol() : "HTTP/1.1",
                    request.getLocale() != null ? request.getLocale() : Locale.ROOT,
                    Collections.unmodifiableMap(headerSnapshot)
            );
        }

        HttpServletRequest newIsolatedRequest() {
            return new IsolatedHttpServletRequest(this);
        }
    }

    private static final class IsolatedHttpServletRequest implements HttpServletRequest {
        private final ParallelRequestOriginSnapshot snapshot;
        private final Map<String, Object> attributes = new HashMap<>();

        private IsolatedHttpServletRequest(ParallelRequestOriginSnapshot snapshot) {
            this.snapshot = snapshot;
        }

        @Override public String getAuthType() { return null; }
        @Override public Cookie[] getCookies() { return new Cookie[0]; }
        @Override public long getDateHeader(String name) { return -1L; }
        @Override public String getHeader(String name) {
            if (name == null) return null;
            List<String> values = snapshot.headers().get(name.toLowerCase(Locale.ROOT));
            return values == null || values.isEmpty() ? null : values.getFirst();
        }
        @Override public Enumeration<String> getHeaders(String name) {
            if (name == null) return Collections.emptyEnumeration();
            List<String> values = snapshot.headers().get(name.toLowerCase(Locale.ROOT));
            return values == null ? Collections.emptyEnumeration() : Collections.enumeration(values);
        }
        @Override public Enumeration<String> getHeaderNames() { return Collections.enumeration(snapshot.headers().keySet()); }
        @Override public int getIntHeader(String name) {
            String value = getHeader(name);
            return value == null ? -1 : Integer.parseInt(value);
        }
        @Override public String getMethod() { return snapshot.method(); }
        @Override public String getPathInfo() { return snapshot.pathInfo(); }
        @Override public String getPathTranslated() { return null; }
        @Override public String getContextPath() { return snapshot.contextPath(); }
        @Override public String getQueryString() { return snapshot.queryString(); }
        @Override public String getRemoteUser() { return null; }
        @Override public boolean isUserInRole(String role) { return false; }
        @Override public Principal getUserPrincipal() { return null; }
        @Override public String getRequestedSessionId() { return null; }
        @Override public String getRequestURI() { return snapshot.requestUri(); }
        @Override public StringBuffer getRequestURL() { return new StringBuffer(snapshot.requestUrl()); }
        @Override public String getServletPath() { return snapshot.servletPath(); }
        @Override public HttpSession getSession(boolean create) { return null; }
        @Override public HttpSession getSession() { return null; }
        @Override public String changeSessionId() { return null; }
        @Override public boolean isRequestedSessionIdValid() { return false; }
        @Override public boolean isRequestedSessionIdFromCookie() { return false; }
        @Override public boolean isRequestedSessionIdFromURL() { return false; }
        @Override public boolean authenticate(HttpServletResponse response) { return false; }
        @Override public void login(String username, String password) { }
        @Override public void logout() { }
        @Override public Collection<Part> getParts() { return List.of(); }
        @Override public Part getPart(String name) { return null; }
        @Override public <T extends HttpUpgradeHandler> T upgrade(Class<T> handlerClass) { return null; }
        @Override public Object getAttribute(String name) { return attributes.get(name); }
        @Override public Enumeration<String> getAttributeNames() { return Collections.enumeration(attributes.keySet()); }
        @Override public String getCharacterEncoding() { return StandardCharsets.UTF_8.name(); }
        @Override public void setCharacterEncoding(String env) { }
        @Override public int getContentLength() { return 0; }
        @Override public long getContentLengthLong() { return 0L; }
        @Override public String getContentType() { return null; }
        @Override public ServletInputStream getInputStream() { throw new UnsupportedOperationException(); }
        @Override public String getParameter(String name) { return null; }
        @Override public Enumeration<String> getParameterNames() { return Collections.emptyEnumeration(); }
        @Override public String[] getParameterValues(String name) { return null; }
        @Override public Map<String, String[]> getParameterMap() { return Map.of(); }
        @Override public String getProtocol() { return snapshot.protocol(); }
        @Override public String getScheme() { return snapshot.scheme(); }
        @Override public String getServerName() { return snapshot.serverName(); }
        @Override public int getServerPort() { return snapshot.serverPort(); }
        @Override public BufferedReader getReader() { return new BufferedReader(new StringReader("")); }
        @Override public String getRemoteAddr() { return snapshot.remoteAddr(); }
        @Override public String getRemoteHost() { return snapshot.remoteHost(); }
        @Override public void setAttribute(String name, Object o) { attributes.put(name, o); }
        @Override public void removeAttribute(String name) { attributes.remove(name); }
        @Override public Locale getLocale() { return snapshot.locale(); }
        @Override public Enumeration<Locale> getLocales() { return Collections.enumeration(List.of(snapshot.locale())); }
        @Override public boolean isSecure() { return "https".equalsIgnoreCase(snapshot.scheme()); }
        @Override public RequestDispatcher getRequestDispatcher(String path) { return null; }
        @Override public int getRemotePort() { return snapshot.remotePort(); }
        @Override public String getLocalName() { return snapshot.localName(); }
        @Override public String getLocalAddr() { return snapshot.localAddr(); }
        @Override public int getLocalPort() { return snapshot.localPort(); }
        @Override public ServletContext getServletContext() { return null; }
        @Override public jakarta.servlet.AsyncContext startAsync() { throw new UnsupportedOperationException(); }
        @Override public jakarta.servlet.AsyncContext startAsync(jakarta.servlet.ServletRequest servletRequest, jakarta.servlet.ServletResponse servletResponse) { throw new UnsupportedOperationException(); }
        @Override public boolean isAsyncStarted() { return false; }
        @Override public boolean isAsyncSupported() { return false; }
        @Override public jakarta.servlet.AsyncContext getAsyncContext() { return null; }
        @Override public jakarta.servlet.DispatcherType getDispatcherType() { return jakarta.servlet.DispatcherType.REQUEST; }
        @Override public String getRequestId() { return "parallel-openapi-snapshot"; }
        @Override public String getProtocolRequestId() { return "parallel-openapi-snapshot"; }
        @Override public ServletConnection getServletConnection() { return null; }
        @Override public HttpServletMapping getHttpServletMapping() { return null; }
    }

    private record GroupDocumentCacheToken(
            long invalidationEpoch,
            long publicationId,
            String groupName,
            long entryId
    ) {}
}
