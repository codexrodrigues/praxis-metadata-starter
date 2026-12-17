package org.praxisplatform.uischema.openapi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.controller.docs.OpenApiDocsSupport;
import org.slf4j.Logger;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class CachedOpenApiDocumentServiceConcurrencyTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @AfterEach
    void cleanup() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void parallelStrictGroupFetchUsesIsolatedRequestSnapshotsPerWorkerThread() throws Exception {
        Set<Integer> requestIdentityHashes = ConcurrentHashMap.newKeySet();
        Set<Integer> attributesIdentityHashes = ConcurrentHashMap.newKeySet();
        Map<String, Object> leakedProbeAttributes = new ConcurrentHashMap<>();

        ProxyFactory pf = new ProxyFactory(new OpenApiDocsSupport());
        pf.setProxyTargetClass(true);
        pf.addAdvice((MethodInterceptor) invocation -> {
            if ("fetchOpenApiGroupDocument".equals(invocation.getMethod().getName())) {
                String group = (String) invocation.getArguments()[2];
                ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
                HttpServletRequest req = attrs.getRequest();
                requestIdentityHashes.add(System.identityHashCode(req));
                attributesIdentityHashes.add(System.identityHashCode(attrs));
                // Mutating an attribute on one worker request must never leak to another worker.
                Object existing = req.getAttribute("workerProbe");
                if (existing != null) {
                    leakedProbeAttributes.put(group, existing);
                }
                req.setAttribute("workerProbe", group);
                return MAPPER.readTree("{\"openapi\":\"3.1.0\",\"paths\":{\"/g/" + group + "\":{\"get\":{}}}}");
            }
            return invocation.proceed();
        });
        OpenApiDocsSupport proxiedSource = (OpenApiDocsSupport) pf.getProxy();

        try (OpenApiInternalRestTemplate client = new OpenApiInternalRestTemplate(
                Duration.ofSeconds(1), Duration.ofSeconds(5))) {
            CachedOpenApiDocumentService service = new CachedOpenApiDocumentService(client, MAPPER, proxiedSource);
            ReflectionTestUtils.setField(service, "openApiBasePath", "/v3/api-docs");

            MockHttpServletRequest parentRequest = new MockHttpServletRequest("GET", "/schemas/domain");
            ServletRequestAttributes parentAttrs = new ServletRequestAttributes(parentRequest);
            RequestContextHolder.setRequestAttributes(parentAttrs);

            List<String> groups = List.of("alpha", "beta", "gamma", "delta");
            var summaries = service.inspectGroupOperationSummariesStrict(groups);

            assertThat(summaries).hasSize(4);
            assertThat(leakedProbeAttributes).isEmpty();
            assertThat(requestIdentityHashes).hasSize(4);
            assertThat(attributesIdentityHashes).hasSize(4);
            for (int hash : requestIdentityHashes) {
                assertNotEquals(System.identityHashCode(parentRequest), hash);
            }
            assertThat(parentRequest.getAttribute("workerProbe")).isNull();
        }
    }

    @Test
    void coldCacheReentrantDocumentGenerationAvoidsRecursiveUpdateAndWriterDeadlock() throws Exception {
        AtomicReference<CachedOpenApiDocumentService> serviceRef = new AtomicReference<>();
        AtomicInteger primaryCalls = new AtomicInteger();
        CountDownLatch primaryEntered = new CountDownLatch(1);
        CountDownLatch proceedPrimary = new CountDownLatch(1);

        OpenApiDocsSupport reentrantSupport = new OpenApiDocsSupport() {
            @Override
            public FetchedOpenApiDocument fetchOpenApiDocumentWithProvenance(
                    RestTemplate restTemplate,
                    String openApiBasePath,
                    String group,
                    Logger logger
            ) {
                try {
                    if ("primary".equals(group) && primaryCalls.incrementAndGet() == 1) {
                        primaryEntered.countDown();
                        proceedPrimary.await(3, TimeUnit.SECONDS);
                        // Re-entrant Springdoc customizer calling getDocumentForGroup for another group
                        // while a concurrent writer is already queued on cacheLifecycleLock.writeLock()!
                        JsonNode nested = serviceRef.get().getDocumentForGroup("secondary");
                        assertThat(nested.path("paths").has("/secondary")).isTrue();
                    }
                    return new FetchedOpenApiDocument(
                            MAPPER.readTree("{\"openapi\":\"3.1.0\",\"paths\":{\"/" + group + "\":{\"get\":{}}}}"),
                            true
                    );
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            }
        };

        try (OpenApiInternalRestTemplate client = new OpenApiInternalRestTemplate(
                Duration.ofSeconds(1), Duration.ofSeconds(5))) {
            CachedOpenApiDocumentService service = new CachedOpenApiDocumentService(client, MAPPER, reentrantSupport);
            ReflectionTestUtils.setField(service, "openApiBasePath", "/v3/api-docs");
            serviceRef.set(service);

            var executor = Executors.newFixedThreadPool(2);
            try {
                var readerFuture = executor.submit(() -> service.getDocumentForGroup("primary"));
                assertThat(primaryEntered.await(2, TimeUnit.SECONDS)).isTrue();

                // Queue writer on cacheLifecycleLock.writeLock() while reader is mid-fill, then release reader.
                var writerFuture = executor.submit(service::clearCaches);
                Thread.sleep(50);
                proceedPrimary.countDown();

                JsonNode primaryDoc = readerFuture.get(2, TimeUnit.SECONDS);
                assertThat(primaryDoc.path("paths").has("/primary")).isTrue();
                writerFuture.get(2, TimeUnit.SECONDS);
            } finally {
                proceedPrimary.countDown();
                executor.shutdownNow();
            }
        }
    }

    @Test
    void parallelStrictGroupFetchWorkerReentrantReadWithQueuedWriterDoesNotDeadlock() throws Exception {
        AtomicReference<CachedOpenApiDocumentService> serviceRef = new AtomicReference<>();
        AtomicInteger alphaCalls = new AtomicInteger();
        CountDownLatch alphaEntered = new CountDownLatch(1);
        CountDownLatch releaseAlpha = new CountDownLatch(1);

        ProxyFactory pf = new ProxyFactory(new OpenApiDocsSupport());
        pf.setProxyTargetClass(true);
        pf.addAdvice((MethodInterceptor) invocation -> {
            String name = invocation.getMethod().getName();
            if ("fetchOpenApiGroupDocument".equals(name)) {
                String group = (String) invocation.getArguments()[2];
                if ("alpha".equals(group) && alphaCalls.incrementAndGet() == 1) {
                    alphaEntered.countDown();
                    releaseAlpha.await(3, TimeUnit.SECONDS);
                    // Worker thread calls back into service while writer is queued on cacheLifecycleLock.writeLock().
                    JsonNode nested = serviceRef.get().getDocumentForGroup("secondary");
                    assertThat(nested.path("paths").has("/secondary")).isTrue();
                }
                return MAPPER.readTree("{\"openapi\":\"3.1.0\",\"paths\":{\"/" + group + "\":{\"get\":{}}}}");
            }
            if ("fetchOpenApiDocumentWithProvenance".equals(name)) {
                String group = (String) invocation.getArguments()[2];
                return new OpenApiDocsSupport.FetchedOpenApiDocument(
                        MAPPER.readTree("{\"openapi\":\"3.1.0\",\"paths\":{\"/" + group + "\":{\"get\":{}}}}"),
                        true
                );
            }
            return invocation.proceed();
        });
        OpenApiDocsSupport proxiedSource = (OpenApiDocsSupport) pf.getProxy();

        try (OpenApiInternalRestTemplate client = new OpenApiInternalRestTemplate(
                Duration.ofSeconds(1), Duration.ofSeconds(5))) {
            CachedOpenApiDocumentService service = new CachedOpenApiDocumentService(client, MAPPER, proxiedSource);
            ReflectionTestUtils.setField(service, "openApiBasePath", "/v3/api-docs");
            serviceRef.set(service);

            var executor = Executors.newFixedThreadPool(2);
            try {
                var parallelFuture = executor.submit(() -> service.inspectGroupOperationSummariesStrict(List.of("alpha", "beta")));
                assertThat(alphaEntered.await(2, TimeUnit.SECONDS)).isTrue();

                // Queue writer on fair RWLock while parent holds readLock waiting on worker future.
                var writerFuture = executor.submit(service::clearCaches);
                Thread.sleep(50);
                releaseAlpha.countDown();

                var summaries = parallelFuture.get(3, TimeUnit.SECONDS);
                assertThat(summaries).containsKeys("alpha", "beta");
                writerFuture.get(3, TimeUnit.SECONDS);
            } finally {
                releaseAlpha.countDown();
                executor.shutdownNow();
            }
        }
    }

    @Test
    void withReadOnlyDocumentProjectionSucceedsInsidePreparedCommitAndBulkScopedTxFailsClosedWithoutLockInversion()
            throws Exception {
        String oasJson = "{\"openapi\":\"3.1.0\",\"info\":{\"title\":\"E\",\"version\":\"1\"},\"paths\":{\"/employees\":{\"get\":{}}}}";
        JsonNode oasNode = MAPPER.readTree(oasJson);
        OpenApiDocsSupport docsSupport = new OpenApiDocsSupport() {
            @Override
            public JsonNode fetchOpenApiDocument(RestTemplate rt, String base, String group, Logger logger) {
                return oasNode.deepCopy();
            }

            @Override
            public JsonNode fetchOpenApiGroupDocument(RestTemplate rt, String base, String group, Logger logger) {
                return oasNode.deepCopy();
            }
        };

        try (OpenApiInternalRestTemplate client = new OpenApiInternalRestTemplate(
                Duration.ofSeconds(1), Duration.ofSeconds(5))) {
            CachedOpenApiDocumentService service = new CachedOpenApiDocumentService(
                    client, MAPPER, docsSupport, true, Duration.ofSeconds(5), BulkOpenApiGuardMode.BULK_SCOPED);
            ReflectionTestUtils.setField(service, "openApiBasePath", "/v3/api-docs");

            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
            OpenApiPublicationCandidate candidate;
            try {
                ReflectionTestUtils.invokeMethod(service, "markBulkOpenApiServingInstalled", "");
                service.installBulkLifecyclePublicationGuard((gen, digest) -> { });
                long transportRevision = ((Number) ReflectionTestUtils.invokeMethod(client, "transportRevision")).longValue();
                byte[] docBytes = oasJson.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                byte[] swaggerBytes = ("{\"configUrl\":\"/v3/api-docs/swagger-config\",\"url\":\"/v3/api-docs\","
                        + "\"urls\":[{\"name\":\"employees\",\"url\":\"/v3/api-docs/employees\"}]}")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                var captureClass = Class.forName("org.praxisplatform.uischema.openapi.OpenApiDocumentCapture");
                var parseMethod = captureClass.getDeclaredMethod("parse", byte[].class, ObjectMapper.class);
                parseMethod.setAccessible(true);
                Object docCapture = parseMethod.invoke(null, docBytes, MAPPER);
                Object configCapture = parseMethod.invoke(null, swaggerBytes, MAPPER);
                var candidateCtor = OpenApiPublicationCandidate.class.getDeclaredConstructor(
                        Object.class, long.class, long.class, String.class, String.class, Set.class, Map.class);
                candidateCtor.setAccessible(true);
                candidate = (OpenApiPublicationCandidate) candidateCtor.newInstance(
                        service, 0L, transportRevision, "/v3/api-docs", "", Set.of("employees"),
                        Map.of(
                                "/v3/api-docs", docCapture,
                                "/v3/api-docs/swagger-config", configCapture,
                                "/v3/api-docs/employees", docCapture
                        ));

                // 1. withReadOnlyDocumentProjection inside withPreparedBulkOpenApiCommit + active TX must use prepared snapshot
                JsonNode projected = service.withPreparedBulkOpenApiCommit(candidate, () -> {
                    org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(true);
                    try {
                        return service.withReadOnlyDocumentProjection(() -> service.getDocumentForGroupStrict("employees"));
                    } finally {
                        org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(false);
                    }
                });
                assertThat(projected.path("paths").has("/employees")).isTrue();
            } finally {
                RequestContextHolder.resetRequestAttributes();
            }

            // 2. withSchemaCacheReadLock under active TX in BULK_SCOPED with NO publication fails closed WITHOUT lock inversion
            var writerEntered = new CountDownLatch(1);
            var releaseWriter = new CountDownLatch(1);
            var executor = Executors.newSingleThreadExecutor();
            try {
                var writer = executor.submit(() -> service.withBulkLifecycleCompositionLock(() -> {
                    writerEntered.countDown();
                    try {
                        releaseWriter.await(3, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return null;
                }));
                assertThat(writerEntered.await(2, TimeUnit.SECONDS)).isTrue();

                org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(true);
                try {
                    org.junit.jupiter.api.Assertions.assertThrows(
                            GovernedOpenApiPublicationUnavailableException.class,
                            () -> service.withSchemaCacheReadLock(() -> "must-fail-lock-free")
                    );
                } finally {
                    org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(false);
                }
                releaseWriter.countDown();
                writer.get(2, TimeUnit.SECONDS);
            } finally {
                releaseWriter.countDown();
                executor.shutdownNow();
            }
        }
    }

    @Test
    void concurrentColdReadsForSameGroupCoalesceIntoSingleUpstreamFetchAndAllowClearCachesWithoutDeadlock()
            throws Exception {
        AtomicInteger fetchCount = new AtomicInteger();
        CountDownLatch firstFetchEntered = new CountDownLatch(1);
        CountDownLatch releaseFirstFetch = new CountDownLatch(1);

        OpenApiDocsSupport slowSupport = new OpenApiDocsSupport() {
            @Override
            public FetchedOpenApiDocument fetchOpenApiDocumentWithProvenance(
                    RestTemplate restTemplate,
                    String openApiBasePath,
                    String group,
                    Logger logger
            ) {
                try {
                    int call = fetchCount.incrementAndGet();
                    if (call == 1) {
                        firstFetchEntered.countDown();
                        releaseFirstFetch.await(3, TimeUnit.SECONDS);
                    }
                    return new FetchedOpenApiDocument(
                            MAPPER.readTree("{\"openapi\":\"3.1.0\",\"paths\":{\"/" + group + "-" + call + "\":{\"get\":{}}}}"),
                            true
                    );
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            }
        };

        try (OpenApiInternalRestTemplate client = new OpenApiInternalRestTemplate(
                Duration.ofSeconds(1), Duration.ofSeconds(5))) {
            CachedOpenApiDocumentService service = new CachedOpenApiDocumentService(client, MAPPER, slowSupport);
            ReflectionTestUtils.setField(service, "openApiBasePath", "/v3/api-docs");

            int readerCount = 6;
            var executor = Executors.newFixedThreadPool(readerCount + 1);
            try {
                List<java.util.concurrent.Future<JsonNode>> readerFutures = new java.util.ArrayList<>();
                for (int i = 0; i < readerCount; i++) {
                    readerFutures.add(executor.submit(() -> service.getDocumentForGroup("shared-group")));
                }

                assertThat(firstFetchEntered.await(2, TimeUnit.SECONDS)).isTrue();
                // Allow peer threads to park on the same in-flight future, then queue clearCaches().
                Thread.sleep(60);
                var writerFuture = executor.submit(service::clearCaches);
                Thread.sleep(40);
                releaseFirstFetch.countDown();

                for (var future : readerFutures) {
                    JsonNode doc = future.get(3, TimeUnit.SECONDS);
                    assertThat(doc.path("paths").has("/shared-group-1")).isTrue();
                }
                writerFuture.get(3, TimeUnit.SECONDS);
                assertThat(fetchCount.get()).isEqualTo(1);

                // After clearCaches() completes, a subsequent read fetches a fresh document (epoch advanced).
                JsonNode refreshed = service.getDocumentForGroup("shared-group");
                assertThat(refreshed.path("paths").has("/shared-group-2")).isTrue();
                assertThat(fetchCount.get()).isEqualTo(2);
            } finally {
                releaseFirstFetch.countDown();
                executor.shutdownNow();
            }
        }
    }
}
