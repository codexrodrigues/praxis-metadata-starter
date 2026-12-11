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
}
