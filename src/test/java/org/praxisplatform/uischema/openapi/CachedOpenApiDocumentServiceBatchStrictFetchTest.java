package org.praxisplatform.uischema.openapi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.swagger.v3.oas.annotations.Operation;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.bulk.BulkResourceOperation;
import org.praxisplatform.uischema.bulk.BulkResourceOperationBindings;
import org.praxisplatform.uischema.bulk.BulkResourceOperations;
import org.praxisplatform.uischema.controller.docs.OpenApiDocsSupport;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CachedOpenApiDocumentServiceBatchStrictFetchTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String BASE_PATH = "/v3/api-docs";

    @Test
    void inspectsMissingStrictGroupsInParallelPreservingOrderCacheAndGlobalCollisionDetection() throws Exception {
        int expectedParallel = Math.min(2, Runtime.getRuntime().availableProcessors());
        var activeRequests = new AtomicInteger();
        var maxConcurrent = new AtomicInteger();
        var requestCounts = new ConcurrentHashMap<String, AtomicInteger>();
        var barrier = new CountDownLatch(expectedParallel);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var serverExecutor = Executors.newFixedThreadPool(4);
        server.setExecutor(serverExecutor);
        try {
            server.createContext(BASE_PATH, exchange -> {
                String path = exchange.getRequestURI().getPath();
                String group = path.substring((BASE_PATH + "/").length());
                requestCounts.computeIfAbsent(group, ignored -> new AtomicInteger()).incrementAndGet();
                int inFlight = activeRequests.incrementAndGet();
                maxConcurrent.accumulateAndGet(inFlight, Math::max);
                try {
                    barrier.countDown();
                    barrier.await(3, TimeUnit.SECONDS);
                    String body = switch (group) {
                        case "inventory" -> validBulkGroupDocument("items.bulk.proposal");
                        case "alpha" -> simpleGroupDocument("/alpha", "alpha.list");
                        case "beta" -> simpleGroupDocument("/beta", "beta.list");
                        case "gamma" -> simpleGroupDocument("/gamma", "gamma.list");
                        default -> simpleGroupDocument("/" + group, group + ".list");
                    };
                    writeJson(exchange, 200, body);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    writeJson(exchange, 500, "{\"error\":\"interrupted\"}");
                } finally {
                    activeRequests.decrementAndGet();
                }
            });
            server.start();

            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            OpenApiDocsSupport docsSupport = new OpenApiDocsSupport();
            ReflectionTestUtils.setField(docsSupport, "openApiInternalBaseUrl", baseUrl);

            try (var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(2), Duration.ofSeconds(5))) {
                var service = new CachedOpenApiDocumentService(client, MAPPER, docsSupport, true, Duration.ofSeconds(5));
                ReflectionTestUtils.setField(service, "openApiBasePath", BASE_PATH);

                List<String> groups = List.of("alpha", "beta", "gamma", "delta");
                Map<String, OpenApiCanonicalOperationResolver.GroupOperationSummary> summaries =
                        service.inspectGroupOperationSummariesStrict(groups);

                assertThat(summaries.keySet()).containsExactly("alpha", "beta", "gamma", "delta");
                assertThat(maxConcurrent.get()).isGreaterThanOrEqualTo(expectedParallel);
                assertThat(summaries.get("gamma").locations()).containsKey("gamma.list");

                // All fetched documents must now be served as exact cache entries without HTTP round-trips.
                for (String group : groups) {
                    assertThat(service.getDocumentForGroupStrict(group)).isNotNull();
                    assertThat(requestCounts.get(group)).hasValue(1);
                }
            }

            // Now prove OpenApiCanonicalOperationResolver detects a cross-group collision fetched in parallel.
            HttpServer collisionServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            var collisionExecutor = Executors.newFixedThreadPool(4);
            collisionServer.setExecutor(collisionExecutor);
            try {
                collisionServer.createContext(BASE_PATH, exchange -> {
                    String path = exchange.getRequestURI().getPath();
                    String group = path.substring((BASE_PATH + "/").length());
                    String body = switch (group) {
                        case "api-items-bulk" -> validBulkGroupDocument("items.bulk.proposal");
                        case "alpha" -> simpleGroupDocument("/alpha", "alpha.list");
                        case "colliding" -> simpleGroupDocument("/colliding", "items.bulk.proposal");
                        default -> simpleGroupDocument("/" + group, group + ".list");
                    };
                    writeJson(exchange, 200, body);
                });
                collisionServer.start();

                String collisionBaseUrl = "http://127.0.0.1:" + collisionServer.getAddress().getPort();
                OpenApiDocsSupport collisionDocs = new OpenApiDocsSupport();
                ReflectionTestUtils.setField(collisionDocs, "openApiInternalBaseUrl", collisionBaseUrl);

                try (var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(2), Duration.ofSeconds(5));
                     var mvcContext = context(InventoryBulkController.class)) {
                    var service = new CachedOpenApiDocumentService(client, MAPPER, collisionDocs, true, Duration.ofSeconds(5));
                    ReflectionTestUtils.setField(service, "openApiBasePath", BASE_PATH);
                    RequestMappingHandlerMapping mvc = mvcContext.getBean(RequestMappingHandlerMapping.class);
                    var resolver = new OpenApiCanonicalOperationResolver(
                            service,
                            mvc,
                            BulkResourceOperationBindings.from(mvc),
                            List.of("api-items-bulk", "alpha", "colliding", "delta")
                    );

                    IllegalStateException failure = assertThrows(
                            IllegalStateException.class,
                            () -> resolver.requireResourceOperation("inventory.items", "items.bulk.proposal", "GET")
                    );
                    assertThat(failure.getMessage()).contains("globally unique");
                }
            } finally {
                collisionServer.stop(0);
                collisionExecutor.shutdownNow();
            }
        } finally {
            server.stop(0);
            serverExecutor.shutdownNow();
        }
    }

    @Test
    void concurrentWriterOnFairLifecycleLockDoesNotDeadlockParallelGroupFetch() throws Exception {
        var inFlightEntered = new CountDownLatch(1);
        var allowHttpCompletion = new CountDownLatch(1);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var serverExecutor = Executors.newFixedThreadPool(4);
        server.setExecutor(serverExecutor);
        try {
            server.createContext(BASE_PATH, exchange -> {
                String path = exchange.getRequestURI().getPath();
                String group = path.substring((BASE_PATH + "/").length());
                inFlightEntered.countDown();
                try {
                    assertTrue(allowHttpCompletion.await(5, TimeUnit.SECONDS));
                    writeJson(exchange, 200, simpleGroupDocument("/" + group, group + ".op"));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    writeJson(exchange, 500, "{}");
                }
            });
            server.start();

            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            OpenApiDocsSupport docsSupport = new OpenApiDocsSupport();
            ReflectionTestUtils.setField(docsSupport, "openApiInternalBaseUrl", baseUrl);

            try (var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(2), Duration.ofSeconds(5))) {
                var service = new CachedOpenApiDocumentService(client, MAPPER, docsSupport, true, Duration.ofSeconds(5));
                ReflectionTestUtils.setField(service, "openApiBasePath", BASE_PATH);
                ReentrantReadWriteLock rwLock = (ReentrantReadWriteLock) ReflectionTestUtils.getField(service, "cacheLifecycleLock");
                assertThat(rwLock).isNotNull();

                var callerExecutor = Executors.newFixedThreadPool(2);
                try {
                    Future<Map<String, OpenApiCanonicalOperationResolver.GroupOperationSummary>> batchFuture =
                            callerExecutor.submit(() -> service.inspectGroupOperationSummariesStrict(
                                    List.of("alpha", "beta", "gamma", "delta")));
                    assertThat(inFlightEntered.await(3, TimeUnit.SECONDS)).isTrue();

                    Future<Void> clearFuture = callerExecutor.submit(() -> {
                        service.clearCaches();
                        return null;
                    });
                    long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                    while (!rwLock.hasQueuedThreads() && System.nanoTime() < deadlineNanos) {
                        Thread.sleep(10);
                    }
                    assertThat(rwLock.hasQueuedThreads()).isTrue();

                    allowHttpCompletion.countDown();
                    Map<String, OpenApiCanonicalOperationResolver.GroupOperationSummary> result =
                            batchFuture.get(5, TimeUnit.SECONDS);
                    clearFuture.get(5, TimeUnit.SECONDS);

                    assertThat(result.keySet()).containsExactly("alpha", "beta", "gamma", "delta");
                    @SuppressWarnings("unchecked")
                    Map<String, ?> internalCache = (Map<String, ?>) ReflectionTestUtils.getField(service, "documentCache");
                    assertThat(internalCache).isEmpty();
                } finally {
                    allowHttpCompletion.countDown();
                    callerExecutor.shutdownNow();
                    assertThat(callerExecutor.awaitTermination(3, TimeUnit.SECONDS)).isTrue();
                }
            }
        } finally {
            server.stop(0);
            serverExecutor.shutdownNow();
        }
    }

    @Test
    void batchFetchFailsClosedAndPreservesExistingPublicCacheOnErrorOrDrift() throws Exception {
        var failBeta = new java.util.concurrent.atomic.AtomicBoolean(true);
        var betaFallbackMode = new java.util.concurrent.atomic.AtomicBoolean(false);
        var betaDoc = new java.util.concurrent.atomic.AtomicReference<>(simpleGroupDocument("/beta", "beta.v1"));

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var serverExecutor = Executors.newFixedThreadPool(4);
        server.setExecutor(serverExecutor);
        try {
            server.createContext(BASE_PATH, exchange -> {
                String path = exchange.getRequestURI().getPath();
                if (BASE_PATH.equals(path)) {
                    writeJson(exchange, 200, simpleGroupDocument("/beta", "beta.v1"));
                    return;
                }
                String group = path.startsWith(BASE_PATH + "/")
                        ? path.substring((BASE_PATH + "/").length())
                        : "";
                if ("beta".equals(group) && failBeta.get()) {
                    writeJson(exchange, 500, "{\"error\":\"boom\"}");
                    return;
                }
                if ("beta".equals(group) && betaFallbackMode.get()) {
                    writeJson(exchange, 404, "{\"error\":\"not-found\"}");
                    return;
                }
                if ("beta".equals(group)) {
                    writeJson(exchange, 200, betaDoc.get());
                    return;
                }
                writeJson(exchange, 200, simpleGroupDocument("/" + group, group + ".op"));
            });
            server.start();

            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            OpenApiDocsSupport docsSupport = new OpenApiDocsSupport();
            ReflectionTestUtils.setField(docsSupport, "openApiInternalBaseUrl", baseUrl);

            try (var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(2), Duration.ofSeconds(5))) {
                var service = new CachedOpenApiDocumentService(client, MAPPER, docsSupport, true, Duration.ofSeconds(5));
                ReflectionTestUtils.setField(service, "openApiBasePath", BASE_PATH);

                // 1. Failure on HTTP 500 fails closed with exact group error
                IllegalStateException httpFailure = assertThrows(
                        IllegalStateException.class,
                        () -> service.inspectGroupOperationSummariesStrict(List.of("alpha", "beta", "gamma"))
                );
                assertThat(httpFailure.getMessage()).contains("beta");

                // 2. Fallback read warms a non-exact public entry on beta as v1, then strict upstream drifts to v2
                failBeta.set(false);
                betaFallbackMode.set(true);
                JsonNode publicBetaBefore = service.getDocumentForGroup("beta");
                assertThat(publicBetaBefore.at("/paths/~1beta/get/operationId").asText()).isEqualTo("beta.v1");

                betaFallbackMode.set(false);
                betaDoc.set(simpleGroupDocument("/beta", "beta.v2"));
                IllegalStateException driftFailure = assertThrows(
                        IllegalStateException.class,
                        () -> service.inspectGroupOperationSummariesStrict(List.of("alpha", "beta", "gamma"))
                );
                assertThat(driftFailure.getMessage()).contains("beta");
                assertThat(driftFailure.getCause()).hasMessageContaining("guarded refresh");
                assertThat(service.getDocumentForGroup("beta")).isEqualTo(publicBetaBefore);
            }
        } finally {
            server.stop(0);
            serverExecutor.shutdownNow();
        }
    }

    private static void writeJson(com.sun.net.httpserver.HttpExchange exchange, int status, String json)
            throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String simpleGroupDocument(String path, String operationId) {
        return """
                {
                  "openapi": "3.1.0",
                  "info": {"title": "Group", "version": "1"},
                  "paths": {
                    "%s": {
                      "get": {
                        "operationId": "%s",
                        "responses": {"200": {"description": "OK"}}
                      }
                    }
                  }
                }
                """.formatted(path, operationId);
    }

    private static String validBulkGroupDocument(String proposalOperationId) {
        return """
                {
                  "openapi": "3.1.0",
                  "info": {"title": "Inventory", "version": "1"},
                  "paths": {
                    "/api/items/bulk/proposals/{proposalId}": {
                      "get": {
                        "operationId": "%s",
                        "responses": {"200": {"description": "OK"}}
                      }
                    }
                  }
                }
                """.formatted(proposalOperationId);
    }

    private static AnnotationConfigWebApplicationContext context(Class<?> controller) {
        AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(MvcConfig.class, controller);
        context.refresh();
        return context;
    }

    @Configuration
    @EnableWebMvc
    static class MvcConfig { }

    @ApiResource(value = "/api/items", resourceKey = "inventory.items")
    @BulkResourceOperations(
            proposalOperationId = "items.bulk.proposal",
            proposalResultsOperationId = "items.bulk.proposal-results",
            executionOperationId = "items.bulk.execution",
            executionResultsOperationId = "items.bulk.execution-results",
            cancelOperationId = "items.bulk.cancel")
    static class InventoryBulkController {
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
        @GetMapping("/bulk/proposals/{proposalId}")
        @Operation(summary = "Read proposal")
        public void readProposal() { }

        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
        @GetMapping("/bulk/proposals/{proposalId}/results")
        public void readProposalResults() { }

        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
        @GetMapping("/bulk/executions/{executionId}")
        public void readExecution() { }

        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
        @GetMapping("/bulk/executions/{executionId}/results")
        public void readExecutionResults() { }

        @BulkResourceOperation(BulkResourceOperation.Role.CANCEL)
        @PostMapping("/bulk/executions/{executionId}/cancel")
        public void cancelExecution() { }
    }
}
