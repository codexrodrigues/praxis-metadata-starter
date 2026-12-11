package org.praxisplatform.uischema.capability;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.action.ActionCatalogService;
import org.praxisplatform.uischema.action.ActionDefinitionRegistry;
import org.praxisplatform.uischema.action.DefaultActionAvailabilityContextResolver;
import org.praxisplatform.uischema.action.DefaultActionAvailabilityEvaluator;
import org.praxisplatform.uischema.controller.docs.OpenApiDocsSupport;
import org.praxisplatform.uischema.openapi.BulkOpenApiGuardMode;
import org.praxisplatform.uischema.openapi.CanonicalOperationRef;
import org.praxisplatform.uischema.openapi.CachedOpenApiDocumentService;
import org.praxisplatform.uischema.openapi.GovernedOpenApiPublicationUnavailableException;
import org.praxisplatform.uischema.openapi.OpenApiInternalRestTemplate;
import org.praxisplatform.uischema.openapi.OpenApiPublicationCandidate;
import org.praxisplatform.uischema.schema.CanonicalSchemaRef;
import org.praxisplatform.uischema.surface.DefaultSurfaceAvailabilityContextResolver;
import org.praxisplatform.uischema.surface.DefaultSurfaceAvailabilityEvaluator;
import org.praxisplatform.uischema.surface.RelatedResourceChildOperation;
import org.praxisplatform.uischema.surface.RelatedResourceSurface;
import org.praxisplatform.uischema.surface.SurfaceCatalogService;
import org.praxisplatform.uischema.surface.SurfaceDefinition;
import org.praxisplatform.uischema.surface.SurfaceDefinitionRegistry;
import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceResponseCardinality;
import org.praxisplatform.uischema.surface.SurfaceScope;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DiscoveryNonTransactionalAndAsyncTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String OAS = """
            {
              "openapi": "3.1.0",
              "info": { "title": "Discovery Fixture", "version": "1.0.0" },
              "paths": {
                "/orders": { "get": { "operationId": "listOrders" } },
                "/orders/filter": { "post": { "operationId": "filterOrders" } },
                "/orders/{id}": { "get": { "operationId": "getOrder" } },
                "/order-items/all": { "get": { "operationId": "listItems" } },
                "/order-items/filter": { "post": { "operationId": "filterItems" } }
              }
            }
            """;

    @AfterEach
    void cleanup() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void discoveryAndStructuralReadsWorkInAsyncThreadAndFailClosedWithoutLockInversionInTx() throws Exception {
        try (var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(1), Duration.ofSeconds(5))) {
            JsonNode docNode = JSON.readTree(OAS);
            OpenApiDocsSupport source = new OpenApiDocsSupport() {
                @Override
                public JsonNode fetchOpenApiDocument(org.springframework.web.client.RestTemplate c, String base, String group, org.slf4j.Logger logger) {
                    return docNode.deepCopy();
                }

                @Override
                public JsonNode fetchOpenApiGroupDocument(org.springframework.web.client.RestTemplate c, String base, String group, org.slf4j.Logger logger) {
                    return docNode.deepCopy();
                }

                @Override
                public JsonNode fetchFreshOpenApiGroupDocument(org.springframework.web.client.RestTemplate c, String base, String group, org.slf4j.Logger logger) {
                    return docNode.deepCopy();
                }
            };
            CachedOpenApiDocumentService documents = new CachedOpenApiDocumentService(client, JSON, source, true);
            ReflectionTestUtils.setField(documents, "openApiBasePath", "/v3/api-docs");

            // Install an immutable governed photograph using a temporary producer Servlet request context,
            // then clear RequestContextHolder before exercising async & transactional reads.
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
            try {
                ReflectionTestUtils.invokeMethod(documents, "markBulkOpenApiServingInstalled", "");
                documents.installBulkLifecyclePublicationGuard((generation, digest) -> { });
                long transportRevision = ((Number) ReflectionTestUtils.invokeMethod(client, "transportRevision")).longValue();
                OpenApiPublicationCandidate candidate = prepareStaticCandidate(documents, transportRevision);
                documents.installBulkOpenApiPublication(candidate, 1L);
            } finally {
                RequestContextHolder.resetRequestAttributes();
            }

            OpenApiCanonicalCapabilityResolver capabilityResolver = new OpenApiCanonicalCapabilityResolver(documents);
            SurfaceDefinitionRegistry surfaceRegistry = new SurfaceDefinitionRegistry() {
                @Override
                public List<SurfaceDefinition> findByResourceKey(String resourceKey) {
                    return "sales.orders".equals(resourceKey) ? List.of(relatedSurface()) : List.of();
                }

                @Override
                public List<SurfaceDefinition> findByGroup(String group) {
                    return "orders".equals(group) ? List.of(relatedSurface()) : List.of();
                }
            };
            SurfaceCatalogService surfaceService = new SurfaceCatalogService(
                    surfaceRegistry,
                    new DefaultSurfaceAvailabilityEvaluator(List.of()),
                    new DefaultSurfaceAvailabilityContextResolver(),
                    capabilityResolver,
                    documents
            );
            ActionCatalogService actionService = new ActionCatalogService(
                    new ActionDefinitionRegistry() {
                        @Override public List<org.praxisplatform.uischema.action.ActionDefinition> findByResourceKey(String k) { return List.of(); }
                        @Override public List<org.praxisplatform.uischema.action.ActionDefinition> findByGroup(String g) { return List.of(); }
                    },
                    new DefaultActionAvailabilityEvaluator(List.of()),
                    new DefaultActionAvailabilityContextResolver()
            );
            DefaultCapabilityService capabilityService = new DefaultCapabilityService(
                    capabilityResolver,
                    surfaceService,
                    actionService,
                    documents
            );

            // 1. Async thread without RequestContextHolder succeeds cleanly for both collection and item capabilities.
            CapabilitySnapshot asyncCollectionCapabilities = CompletableFuture.supplyAsync(() -> {
                assertNull(RequestContextHolder.getRequestAttributes());
                return capabilityService.collectionCapabilities("sales.orders", "/orders");
            }).get();
            assertThat(asyncCollectionCapabilities.canonicalOperations().get("filter")).isTrue();

            CapabilitySnapshot asyncItemCapabilities = CompletableFuture.supplyAsync(() -> {
                assertNull(RequestContextHolder.getRequestAttributes());
                return capabilityService.itemCapabilities("sales.orders", "/orders", 10L);
            }).get();
            assertThat(asyncItemCapabilities.surfaces()).hasSize(1);
            assertThat(asyncItemCapabilities.surfaces().getFirst().relatedResource().childOperations())
                    .containsExactly(RelatedResourceChildOperation.LIST, RelatedResourceChildOperation.FILTER);

            // 2. Active operational transaction fails closed on full discovery WITHOUT acquiring cache readLock.
            ReentrantReadWriteLock lock = (ReentrantReadWriteLock) ReflectionTestUtils.getField(documents, "cacheLifecycleLock");
            var writerEntered = new CountDownLatch(1);
            var releaseWriter = new CountDownLatch(1);
            var executor = Executors.newSingleThreadExecutor();
            try {
                var writer = executor.submit(() -> documents.withBulkLifecycleCompositionLock(() -> {
                    writerEntered.countDown();
                    try {
                        releaseWriter.await(3, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return null;
                }));
                assertThat(writerEntered.await(2, TimeUnit.SECONDS)).isTrue();
                assertThat(lock.isWriteLocked()).isTrue();

                TransactionSynchronizationManager.setActualTransactionActive(true);
                // Must throw immediately without deadlocking on cacheLifecycleLock.readLock()!
                IllegalStateException capEx = assertThrows(IllegalStateException.class,
                        () -> capabilityService.collectionCapabilities("sales.orders", "/orders"));
                assertThat(capEx.getMessage()).contains("outside operational transactions");

                IllegalStateException itemCapEx = assertThrows(IllegalStateException.class,
                        () -> capabilityService.itemCapabilities("sales.orders", "/orders", 10L));
                assertThat(itemCapEx.getMessage()).contains("outside operational transactions");

                IllegalStateException availEx = assertThrows(IllegalStateException.class,
                        () -> capabilityService.collectionOperationAvailability("sales.orders", "/orders", "filter"));
                assertThat(availEx.getMessage()).contains("outside operational transactions");

                IllegalStateException surfEx = assertThrows(IllegalStateException.class,
                        () -> surfaceService.findByResourceKey("sales.orders"));
                assertThat(surfEx.getMessage()).contains("outside operational transactions");

                // 3. Explicit structural-only reads succeed inside active transaction over immutable photograph
                //    WITHOUT acquiring cacheLifecycleLock!
                Map<String, CapabilityOperation> ops = capabilityService.structuralOperations("/orders");
                assertThat(ops.get("filter").supported()).isTrue();

                Map<String, RelatedResourceSurface> related = surfaceService.resolveStructuralRelatedResources("sales.orders");
                assertThat(related.get("items").childOperations())
                        .containsExactly(RelatedResourceChildOperation.LIST, RelatedResourceChildOperation.FILTER);

                releaseWriter.countDown();
                writer.get(2, TimeUnit.SECONDS);
            } finally {
                releaseWriter.countDown();
                executor.shutdownNow();
            }
        }
    }

    @Test
    void structuralAndFullDiscoveryFailClosedWithoutLockInversionWhenPublicationIsAbsentInBothModes() throws Exception {
        for (BulkOpenApiGuardMode mode : List.of(BulkOpenApiGuardMode.GLOBAL_STRICT, BulkOpenApiGuardMode.BULK_SCOPED)) {
            try (var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(1), Duration.ofSeconds(5))) {
                JsonNode docNode = JSON.readTree(OAS);
                OpenApiDocsSupport source = new OpenApiDocsSupport() {
                    @Override
                    public JsonNode fetchOpenApiDocument(org.springframework.web.client.RestTemplate c, String base, String group, org.slf4j.Logger logger) {
                        return docNode.deepCopy();
                    }

                    @Override
                    public JsonNode fetchOpenApiGroupDocument(org.springframework.web.client.RestTemplate c, String base, String group, org.slf4j.Logger logger) {
                        return docNode.deepCopy();
                    }
                };
                CachedOpenApiDocumentService documents = new CachedOpenApiDocumentService(
                        client, JSON, source, true, Duration.ofSeconds(5), mode);
                ReflectionTestUtils.setField(documents, "openApiBasePath", "/v3/api-docs");
                RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
                try {
                    ReflectionTestUtils.invokeMethod(documents, "markBulkOpenApiServingInstalled", "");
                    documents.installBulkLifecyclePublicationGuard((generation, digest) -> { });
                } finally {
                    RequestContextHolder.resetRequestAttributes();
                }

                OpenApiCanonicalCapabilityResolver capabilityResolver = new OpenApiCanonicalCapabilityResolver(documents);
                SurfaceDefinitionRegistry surfaceRegistry = new SurfaceDefinitionRegistry() {
                    @Override
                    public List<SurfaceDefinition> findByResourceKey(String resourceKey) {
                        return "sales.orders".equals(resourceKey) ? List.of(relatedSurface()) : List.of();
                    }

                    @Override
                    public List<SurfaceDefinition> findByGroup(String group) {
                        return "orders".equals(group) ? List.of(relatedSurface()) : List.of();
                    }
                };
                SurfaceCatalogService surfaceService = new SurfaceCatalogService(
                        surfaceRegistry,
                        new DefaultSurfaceAvailabilityEvaluator(List.of()),
                        new DefaultSurfaceAvailabilityContextResolver(),
                        capabilityResolver,
                        documents
                );
                DefaultCapabilityService capabilityService = new DefaultCapabilityService(
                        capabilityResolver,
                        surfaceService,
                        new ActionCatalogService(
                                new ActionDefinitionRegistry() {
                                    @Override public List<org.praxisplatform.uischema.action.ActionDefinition> findByResourceKey(String k) { return List.of(); }
                                    @Override public List<org.praxisplatform.uischema.action.ActionDefinition> findByGroup(String g) { return List.of(); }
                                },
                                new DefaultActionAvailabilityEvaluator(List.of()),
                                new DefaultActionAvailabilityContextResolver()
                        ),
                        documents
                );

                ReentrantReadWriteLock lock = (ReentrantReadWriteLock) ReflectionTestUtils.getField(documents, "cacheLifecycleLock");
                var writerEntered = new CountDownLatch(1);
                var releaseWriter = new CountDownLatch(1);
                var executor = Executors.newSingleThreadExecutor();
                try {
                    var writer = executor.submit(() -> documents.withBulkLifecycleCompositionLock(() -> {
                        writerEntered.countDown();
                        try {
                            releaseWriter.await(3, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        return null;
                    }));
                    assertThat(writerEntered.await(2, TimeUnit.SECONDS)).isTrue();
                    assertThat(lock.isWriteLocked()).isTrue();

                    TransactionSynchronizationManager.setActualTransactionActive(true);
                    try {
                        // Must fail closed immediately without acquiring cacheLifecycleLock.readLock() in BOTH modes!
                        assertThrows(IllegalStateException.class,
                                () -> capabilityService.collectionCapabilities("sales.orders", "/orders"));
                        assertThrows(IllegalStateException.class,
                                () -> capabilityService.itemCapabilities("sales.orders", "/orders", 10L));
                        assertThrows(IllegalStateException.class,
                                () -> capabilityService.collectionOperationAvailability("sales.orders", "/orders", "filter"));
                        assertThrows(IllegalStateException.class,
                                () -> surfaceService.findByResourceKey("sales.orders"));

                        assertThrows(GovernedOpenApiPublicationUnavailableException.class,
                                () -> capabilityService.structuralOperations("/orders"));
                        assertThrows(GovernedOpenApiPublicationUnavailableException.class,
                                () -> surfaceService.resolveStructuralRelatedResources("sales.orders"));
                    } finally {
                        TransactionSynchronizationManager.setActualTransactionActive(false);
                    }

                    releaseWriter.countDown();
                    writer.get(2, TimeUnit.SECONDS);
                } finally {
                    releaseWriter.countDown();
                    executor.shutdownNow();
                }
            }
        }
    }

    @Test
    void bulkScopedModeWithInstalledPublicationAvoidsLockInversionAndHasLocalCheck() throws Exception {
        try (var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(1), Duration.ofSeconds(5))) {
            JsonNode docNode = JSON.readTree(OAS);
            OpenApiDocsSupport source = new OpenApiDocsSupport() {
                @Override
                public JsonNode fetchOpenApiDocument(org.springframework.web.client.RestTemplate c, String base, String group, org.slf4j.Logger logger) {
                    return docNode.deepCopy();
                }

                @Override
                public JsonNode fetchOpenApiGroupDocument(org.springframework.web.client.RestTemplate c, String base, String group, org.slf4j.Logger logger) {
                    return docNode.deepCopy();
                }

                @Override
                public JsonNode fetchFreshOpenApiGroupDocument(org.springframework.web.client.RestTemplate c, String base, String group, org.slf4j.Logger logger) {
                    return docNode.deepCopy();
                }
            };
            CachedOpenApiDocumentService documents = new CachedOpenApiDocumentService(
                    client, JSON, source, true, Duration.ofSeconds(5), BulkOpenApiGuardMode.BULK_SCOPED) {
                @Override
                public boolean hasLocalPublishedBulkOpenApiPublication() {
                    throw new AssertionError("Discovery must use isGovernedBulkOpenApiLifecycleInstalled / admittedPublicationRevision");
                }
            };
            ReflectionTestUtils.setField(documents, "openApiBasePath", "/v3/api-docs");

            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
            try {
                ReflectionTestUtils.invokeMethod(documents, "markBulkOpenApiServingInstalled", "");
                documents.installBulkLifecyclePublicationGuard((generation, digest) -> { });
                long transportRevision = ((Number) ReflectionTestUtils.invokeMethod(client, "transportRevision")).longValue();
                OpenApiPublicationCandidate candidate = prepareStaticCandidate(documents, transportRevision);
                documents.installBulkOpenApiPublication(candidate, 1L);
            } finally {
                RequestContextHolder.resetRequestAttributes();
            }

            OpenApiCanonicalCapabilityResolver capabilityResolver = new OpenApiCanonicalCapabilityResolver(documents);
            SurfaceDefinitionRegistry surfaceRegistry = new SurfaceDefinitionRegistry() {
                @Override
                public List<SurfaceDefinition> findByResourceKey(String resourceKey) {
                    return "sales.orders".equals(resourceKey) ? List.of(relatedSurface()) : List.of();
                }

                @Override
                public List<SurfaceDefinition> findByGroup(String group) {
                    return "orders".equals(group) ? List.of(relatedSurface()) : List.of();
                }
            };
            SurfaceCatalogService surfaceService = new SurfaceCatalogService(
                    surfaceRegistry,
                    new DefaultSurfaceAvailabilityEvaluator(List.of()),
                    new DefaultSurfaceAvailabilityContextResolver(),
                    capabilityResolver,
                    documents
            );
            DefaultCapabilityService capabilityService = new DefaultCapabilityService(
                    capabilityResolver,
                    surfaceService,
                    new ActionCatalogService(
                            new ActionDefinitionRegistry() {
                                @Override public List<org.praxisplatform.uischema.action.ActionDefinition> findByResourceKey(String k) { return List.of(); }
                                @Override public List<org.praxisplatform.uischema.action.ActionDefinition> findByGroup(String g) { return List.of(); }
                            },
                            new DefaultActionAvailabilityEvaluator(List.of()),
                            new DefaultActionAvailabilityContextResolver()
                    ),
                    documents
            );

            // Outside TX: full discovery uses admittedPublicationRevision() without calling hasLocalPublishedBulkOpenApiPublication()
            assertThat(capabilityService.collectionCapabilities("sales.orders", "/orders").canonicalOperations().get("filter"))
                    .isTrue();
            assertThat(capabilityService.itemCapabilities("sales.orders", "/orders", 10L).surfaces()).hasSize(1);
            assertThat(capabilityService.collectionOperationAvailability("sales.orders", "/orders", "filter").allowed())
                    .isTrue();
            assertThat(surfaceService.findByResourceKey("sales.orders").surfaces()).hasSize(1);

            // Concurrent writer + active TX: full discovery fails closed without readLock; structural reads succeed
            ReentrantReadWriteLock lock = (ReentrantReadWriteLock) ReflectionTestUtils.getField(documents, "cacheLifecycleLock");
            var writerEntered = new CountDownLatch(1);
            var releaseWriter = new CountDownLatch(1);
            var executor = Executors.newSingleThreadExecutor();
            try {
                var writer = executor.submit(() -> documents.withBulkLifecycleCompositionLock(() -> {
                    writerEntered.countDown();
                    try {
                        releaseWriter.await(3, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return null;
                }));
                assertThat(writerEntered.await(2, TimeUnit.SECONDS)).isTrue();
                assertThat(lock.isWriteLocked()).isTrue();

                TransactionSynchronizationManager.setActualTransactionActive(true);
                try {
                    assertThrows(IllegalStateException.class,
                            () -> capabilityService.collectionCapabilities("sales.orders", "/orders"));
                    assertThrows(IllegalStateException.class,
                            () -> capabilityService.collectionOperationAvailability("sales.orders", "/orders", "filter"));
                    assertThrows(IllegalStateException.class,
                            () -> surfaceService.findByResourceKey("sales.orders"));
                    assertThat(capabilityService.structuralOperations("/orders").get("filter").supported()).isTrue();
                    assertThat(surfaceService.resolveStructuralRelatedResources("sales.orders").get("items").childOperations())
                            .containsExactly(RelatedResourceChildOperation.LIST, RelatedResourceChildOperation.FILTER);
                } finally {
                    TransactionSynchronizationManager.setActualTransactionActive(false);
                }

                releaseWriter.countDown();
                writer.get(2, TimeUnit.SECONDS);
            } finally {
                releaseWriter.countDown();
                executor.shutdownNow();
            }
        }
    }

    private static SurfaceDefinition relatedSurface() {
        return new SurfaceDefinition(
                "items",
                "sales.orders",
                "/orders",
                "orders",
                SurfaceKind.READ_PROJECTION,
                SurfaceScope.ITEM,
                "Items",
                "",
                "related",
                "items",
                "response",
                SurfaceResponseCardinality.COLLECTION,
                new CanonicalOperationRef("orders", "listItems", "/orders/{id}/items", "GET"),
                new CanonicalSchemaRef("order-items", "response", "/schemas/filtered?path=/orders/{id}/items"),
                10,
                List.of(),
                List.of(),
                List.of("related"),
                new RelatedResourceSurface(
                        "sales.orders",
                        "id",
                        "sales.order-items",
                        "/order-items",
                        "orderId",
                        true,
                        "id",
                        List.of(RelatedResourceChildOperation.LIST, RelatedResourceChildOperation.FILTER, RelatedResourceChildOperation.CREATE)
                )
        );
    }

    private static OpenApiPublicationCandidate prepareStaticCandidate(
            CachedOpenApiDocumentService documents,
            long transportRevision
    ) throws Exception {
        byte[] docBytes = OAS.getBytes(StandardCharsets.UTF_8);
        byte[] swaggerConfigBytes = """
                {
                  "configUrl": "/v3/api-docs/swagger-config",
                  "url": "/v3/api-docs",
                  "urls": [
                    { "name": "orders", "url": "/v3/api-docs/orders" },
                    { "name": "order-items", "url": "/v3/api-docs/order-items" }
                  ]
                }
                """.getBytes(StandardCharsets.UTF_8);

        var captureClass = Class.forName("org.praxisplatform.uischema.openapi.OpenApiDocumentCapture");
        var parseMethod = captureClass.getDeclaredMethod("parse", byte[].class, ObjectMapper.class);
        parseMethod.setAccessible(true);
        Object docCapture = parseMethod.invoke(null, docBytes, JSON);
        Object configCapture = parseMethod.invoke(null, swaggerConfigBytes, JSON);

        var candidateCtor = OpenApiPublicationCandidate.class.getDeclaredConstructor(
                Object.class, long.class, long.class, String.class, String.class, Set.class, Map.class
        );
        candidateCtor.setAccessible(true);
        return (OpenApiPublicationCandidate) candidateCtor.newInstance(
                documents,
                0L,
                transportRevision,
                "/v3/api-docs",
                "",
                Set.of("orders", "order-items"),
                Map.of(
                        "/v3/api-docs", docCapture,
                        "/v3/api-docs/swagger-config", configCapture,
                        "/v3/api-docs/orders", docCapture,
                        "/v3/api-docs/order-items", docCapture
                )
        );
    }
}
