package org.praxisplatform.uischema.schema;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.capability.OpenApiCanonicalCapabilityResolver;
import org.praxisplatform.uischema.controller.docs.ApiDocsController;
import org.praxisplatform.uischema.controller.docs.OpenApiDocsSupport;
import org.praxisplatform.uischema.customfields.CustomFieldDataType;
import org.praxisplatform.uischema.customfields.CustomFieldDescriptor;
import org.praxisplatform.uischema.customfields.CustomFieldSchemaEnricher;
import org.praxisplatform.uischema.customfields.RequestHeaderResourceTenantContextResolver;
import org.praxisplatform.uischema.customfields.ResourceTenantContextResolver;
import org.praxisplatform.uischema.openapi.CachedOpenApiDocumentService;
import org.praxisplatform.uischema.openapi.OpenApiCanonicalOperationResolver;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.openapi.OpenApiInternalRestTemplate;
import org.praxisplatform.uischema.openapi.OpenApiPublicationCandidate;
import org.praxisplatform.uischema.util.OpenApiGroupResolver;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class FilteredSchemaProjectionServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private RestTemplate restTemplate;
    private MockRestServiceServer server;
    private OpenApiGroupResolver groupResolver;
    private CachedOpenApiDocumentService documentService;
    private ApiDocsController controller;
    private FilteredSchemaProjectionService projectionService;

    private static final String OPENAPI_DOC = """
            {
              "openapi": "3.1.0",
              "info": { "title": "Projection Test", "version": "1.0.0" },
              "paths": {
                "/employees": {
                  "post": {
                    "operationId": "createEmployee",
                    "x-ui": {
                      "responseSchema": "EmployeeResponse",
                      "resource": {
                        "resourceKey": "hr.employees"
                      }
                    },
                    "requestBody": {
                      "content": {
                        "application/json": {
                          "schema": { "$ref": "#/components/schemas/EmployeeRequest" }
                        }
                      }
                    },
                    "responses": {
                      "200": {
                        "content": {
                          "application/json": {
                            "schema": { "$ref": "#/components/schemas/EmployeeResponse" },
                            "example": { "id": 1, "name": "Alice" }
                          }
                        }
                      }
                    }
                  }
                }
              },
              "components": {
                "schemas": {
                  "EmployeeRequest": {
                    "type": "object",
                    "properties": {
                      "name": { "type": "string" },
                      "department": { "$ref": "#/components/schemas/DepartmentRef" },
                      "customFields": { "type": "object", "properties": {}, "x-ui": { "customFieldsContainer": true } }
                    }
                  },
                  "EmployeeResponse": {
                    "type": "object",
                    "properties": {
                      "id": { "type": "integer" },
                      "name": { "type": "string" }
                    }
                  },
                  "DepartmentRef": {
                    "type": "object",
                    "properties": {
                      "code": { "type": "string" }
                    }
                  }
                }
              }
            }
            """;

    @BeforeEach
    void setUp() {
        RequestContextHolder.resetRequestAttributes();
        restTemplate = new RestTemplate();
        server = MockRestServiceServer.createServer(restTemplate);
        groupResolver = mock(OpenApiGroupResolver.class);
        when(groupResolver.resolveGroup(anyString())).thenReturn(null);

        OpenApiDocsSupport docsSupport = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(docsSupport, "openApiGroupResolver", groupResolver);
        ReflectionTestUtils.setField(docsSupport, "openApiInternalBaseUrl", "http://localhost");

        documentService = new CachedOpenApiDocumentService(restTemplate, mapper, docsSupport);
        ReflectionTestUtils.setField(documentService, "openApiBasePath", "/v3/api-docs");

        CustomFieldSchemaEnricher enricher = new CustomFieldSchemaEnricher(
                (resourceKey, tenant, role) -> "acme".equals(tenant)
                        ? List.of(new CustomFieldDescriptor("badgeCode", "Badge Code", "Tenant badge code",
                        CustomFieldDataType.STRING, null, null, 0, false, false, false, false, true,
                        null, null, null, null, null, null, null, null, null, null, null, null, Map.of()))
                        : List.of(),
                mapper
        );

        projectionService = new FilteredSchemaProjectionService(
                mapper,
                docsSupport,
                documentService,
                new OpenApiCanonicalOperationResolver(documentService, null),
                new FilteredSchemaReferenceResolver(),
                new OpenApiCanonicalCapabilityResolver(documentService),
                () -> null,
                null,
                enricher,
                null,
                null,
                null
        );

        controller = new ApiDocsController();
        ReflectionTestUtils.setField(controller, "filteredSchemaProjectionService", projectionService);
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void projectsIdenticalSchemaAndEvidenceInAsyncThreadWithoutRequestContextHolder() throws Exception {
        server.expect(requestTo("http://localhost/v3/api-docs/employees"))
                .andRespond(withSuccess(OPENAPI_DOC, MediaType.APPLICATION_JSON));

        MockHttpServletRequest servletRequest = new MockHttpServletRequest("GET", "/schemas/filtered");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(servletRequest));
        ResponseEntity<Map<String, Object>> httpResponse = controller.getFilteredSchema(
                "/employees",
                null,
                "post",
                true,
                "request",
                null,
                null,
                null,
                "acme",
                Locale.ENGLISH
        );
        RequestContextHolder.resetRequestAttributes();

        FilteredSchemaProjectionResult asyncResult = CompletableFuture.supplyAsync(() -> {
            assertNull(RequestContextHolder.getRequestAttributes());
            return projectionService.project(
                    FilteredSchemaProjectionRequest.builder()
                            .path("/host/employees")
                            .operation("post")
                            .includeInternalSchemas(true)
                            .schemaType("request")
                            .build(),
                    FilteredSchemaProjectionContext.builder()
                            .tenant("acme")
                            .locale(Locale.ENGLISH)
                            .basePath("/host")
                            .authorities(Set.of("ROLE_USER"))
                            .build()
            );
        }).get();

        assertEquals(HttpStatus.OK, httpResponse.getStatusCode());
        assertEquals(httpResponse.getHeaders().getETag(), asyncResult.eTag());
        assertEquals(httpResponse.getHeaders().getFirst("X-Schema-Hash"), asyncResult.schemaHash());
        assertEquals(httpResponse.getBody(), asyncResult.schema());
        assertFalse(asyncResult.notModified());
        assertTrue(asyncResult.privateCache());
        assertEquals("acme", asyncResult.resolvedTenant());
        assertEquals("/employees", asyncResult.canonicalPath());
        assertNotNull(asyncResult.schemaId());
        assertNotNull(asyncResult.schemaUrl());
    }

    @Test
    void supportsIfNoneMatchAndConflictingTenantHeaderValidationInProcess() {
        server.expect(requestTo("http://localhost/v3/api-docs/employees"))
                .andRespond(withSuccess(OPENAPI_DOC, MediaType.APPLICATION_JSON));

        FilteredSchemaProjectionRequest baseRequest = FilteredSchemaProjectionRequest.builder()
                .path("/employees")
                .operation("post")
                .schemaType("response")
                .build();

        FilteredSchemaProjectionResult first = projectionService.project(baseRequest, FilteredSchemaProjectionContext.empty());
        assertFalse(first.notModified());
        assertNotNull(first.schema());
        assertFalse(first.privateCache());

        FilteredSchemaProjectionResult conditional = projectionService.project(
                FilteredSchemaProjectionRequest.builder()
                        .path("/employees")
                        .operation("post")
                        .schemaType("response")
                        .ifNoneMatch(first.eTag())
                        .build(),
                FilteredSchemaProjectionContext.empty()
        );
        assertTrue(conditional.notModified());
        assertNull(conditional.schema());
        assertEquals(first.eTag(), conditional.eTag());
        assertEquals(first.schemaHash(), conditional.schemaHash());

        FilteredSchemaProjectionContext conflictingTenant = FilteredSchemaProjectionContext.builder()
                .header("X-Tenant", "alpha")
                .header("X-Tenant-ID", "beta")
                .build();
        assertThrows(IllegalArgumentException.class, () -> projectionService.project(baseRequest, conflictingTenant));
    }

    @Test
    void httpProjectionPreservesAuthoritativeEmptyHostTenantResolverOverHeader() {
        server.expect(requestTo("http://localhost/v3/api-docs/employees"))
                .andRespond(withSuccess(OPENAPI_DOC, MediaType.APPLICATION_JSON));

        ResourceTenantContextResolver authoritativeEmptyResolver = Optional::empty;
        OpenApiDocsSupport docsSupport = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(docsSupport, "openApiGroupResolver", groupResolver);
        ReflectionTestUtils.setField(docsSupport, "openApiInternalBaseUrl", "http://localhost");
        FilteredSchemaProjectionService serviceWithResolver = new FilteredSchemaProjectionService(
                mapper,
                docsSupport,
                documentService,
                new OpenApiCanonicalOperationResolver(documentService, null),
                new FilteredSchemaReferenceResolver(),
                new OpenApiCanonicalCapabilityResolver(documentService),
                () -> null,
                null,
                new CustomFieldSchemaEnricher(
                        (key, tenant, role) -> "acme".equals(tenant)
                                ? List.of(new CustomFieldDescriptor("badgeCode", "Badge Code", "Tenant badge code",
                                CustomFieldDataType.STRING, null, null, 0, false, false, false, false, true,
                                null, null, null, null, null, null, null, null, null, null, null, null, Map.of()))
                                : List.of(),
                        mapper
                ),
                authoritativeEmptyResolver,
                null,
                null
        );

        FilteredSchemaProjectionResult httpResult = serviceWithResolver.projectForHttp(
                FilteredSchemaProjectionRequest.of("/employees", "post", "request"),
                "acme",
                Locale.ENGLISH
        );
        FilteredSchemaProjectionResult explicitResult = serviceWithResolver.project(
                FilteredSchemaProjectionRequest.of("/employees", "post", "request"),
                FilteredSchemaProjectionContext.ofTenant("acme", Locale.ENGLISH)
        );

        assertNull(httpResult.resolvedTenant());
        assertFalse(httpResult.privateCache());
        assertEquals("acme", explicitResult.resolvedTenant());
        assertTrue(explicitResult.privateCache());
        assertNotEquals(httpResult.schemaHash(), explicitResult.schemaHash());

        // Custom ResourceTenantContextResolver takes precedence over raw X-Tenant header in project(req, ctx)
        FilteredSchemaProjectionResult rawHeaderOnlyResult = serviceWithResolver.project(
                FilteredSchemaProjectionRequest.of("/employees", "post", "request"),
                FilteredSchemaProjectionContext.builder().header("X-Tenant", "acme").build()
        );
        assertNull(rawHeaderOnlyResult.resolvedTenant());
        assertFalse(rawHeaderOnlyResult.privateCache());
    }

    @Test
    void projectsLockFreeUnderReadOnlyDocumentProjectionInTxAndPropagatesEnvAndSecurityScope() throws Exception {
        try (OpenApiInternalRestTemplate client = new OpenApiInternalRestTemplate(
                Duration.ofSeconds(1), Duration.ofSeconds(5))) {
            var docTree = mapper.readTree(OPENAPI_DOC);
            OpenApiDocsSupport docsSupport = new OpenApiDocsSupport() {
                @Override
                public com.fasterxml.jackson.databind.JsonNode fetchOpenApiDocument(
                        RestTemplate restTemplate, String openApiBasePath, String group, org.slf4j.Logger logger) {
                    return docTree.deepCopy();
                }

                @Override
                public com.fasterxml.jackson.databind.JsonNode fetchOpenApiGroupDocument(
                        RestTemplate restTemplate, String openApiBasePath, String group, org.slf4j.Logger logger) {
                    return docTree.deepCopy();
                }
            };
            CachedOpenApiDocumentService governedDocs = new CachedOpenApiDocumentService(client, mapper, docsSupport, true);
            ReflectionTestUtils.setField(governedDocs, "openApiBasePath", "/v3/api-docs");

            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
            try {
                ReflectionTestUtils.invokeMethod(governedDocs, "markBulkOpenApiServingInstalled", "");
                governedDocs.installBulkLifecyclePublicationGuard((gen, digest) -> { });
                long transportRevision = ((Number) ReflectionTestUtils.invokeMethod(client, "transportRevision")).longValue();
                byte[] docBytes = OPENAPI_DOC.getBytes(StandardCharsets.UTF_8);
                byte[] swaggerConfigBytes = ("{\"configUrl\":\"/v3/api-docs/swagger-config\",\"url\":\"/v3/api-docs\","
                        + "\"urls\":[{\"name\":\"employees\",\"url\":\"/v3/api-docs/employees\"}]}")
                        .getBytes(StandardCharsets.UTF_8);
                var captureClass = Class.forName("org.praxisplatform.uischema.openapi.OpenApiDocumentCapture");
                var parseMethod = captureClass.getDeclaredMethod("parse", byte[].class, ObjectMapper.class);
                parseMethod.setAccessible(true);
                Object docCapture = parseMethod.invoke(null, docBytes, mapper);
                Object configCapture = parseMethod.invoke(null, swaggerConfigBytes, mapper);
                var candidateCtor = OpenApiPublicationCandidate.class.getDeclaredConstructor(
                        Object.class, long.class, long.class, String.class, String.class, Set.class, Map.class);
                candidateCtor.setAccessible(true);
                OpenApiPublicationCandidate candidate = (OpenApiPublicationCandidate) candidateCtor.newInstance(
                        governedDocs, 0L, transportRevision, "/v3/api-docs", "", Set.of("employees"),
                        Map.of(
                                "/v3/api-docs", docCapture,
                                "/v3/api-docs/swagger-config", configCapture,
                                "/v3/api-docs/employees", docCapture
                        ));
                governedDocs.installBulkOpenApiPublication(candidate, 1L);
            } finally {
                RequestContextHolder.resetRequestAttributes();
            }

            AtomicReference<FilteredSchemaProjectionContext> observedScope = new AtomicReference<>();
            CustomFieldSchemaEnricher scopeObservingEnricher = new CustomFieldSchemaEnricher(
                    (key, tenant, role) -> {
                        observedScope.set(FilteredSchemaProjectionScope.current().orElse(null));
                        return List.of();
                    },
                    mapper
            );
            FilteredSchemaProjectionService scopedProjection = new FilteredSchemaProjectionService(
                    mapper,
                    docsSupport,
                    governedDocs,
                    new OpenApiCanonicalOperationResolver(governedDocs, null),
                    new FilteredSchemaReferenceResolver(),
                    new OpenApiCanonicalCapabilityResolver(governedDocs),
                    () -> null,
                    null,
                    scopeObservingEnricher,
                    new RequestHeaderResourceTenantContextResolver(),
                    null,
                    null
            );

            // Poison RequestContextHolder to prove project(req, ctx) does NOT fall back to RequestContextHolder
            MockHttpServletRequest poisonedServlet = new MockHttpServletRequest("GET", "/employees");
            poisonedServlet.addHeader("X-Tenant", "poisoned-tenant");
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(poisonedServlet));

            var writerEntered = new CountDownLatch(1);
            var releaseWriter = new CountDownLatch(1);
            var executor = Executors.newSingleThreadExecutor();
            try {
                var writer = executor.submit(() -> governedDocs.withBulkLifecycleCompositionLock(() -> {
                    writerEntered.countDown();
                    try {
                        releaseWriter.await(3, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return null;
                }));
                assertTrue(writerEntered.await(2, TimeUnit.SECONDS));

                TransactionSynchronizationManager.setActualTransactionActive(true);
                Principal principal = () -> "agent-1";
                FilteredSchemaProjectionResult result = scopedProjection.project(
                        FilteredSchemaProjectionRequest.of("/employees", "post", "request"),
                        FilteredSchemaProjectionContext.builder()
                                .env("staging")
                                .principal(principal)
                                .authorities(Set.of("ROLE_SCHEMA_READ"))
                                .locale(Locale.CANADA)
                                .build()
                );
                assertNull(result.resolvedTenant());
                assertNotNull(result.schema());
                assertNotNull(observedScope.get());
                assertEquals("staging", observedScope.get().resolveEffectiveEnv());
                assertEquals(principal, observedScope.get().principal());
                assertEquals(Set.of("ROLE_SCHEMA_READ"), observedScope.get().authorities());
                assertTrue(FilteredSchemaProjectionScope.current().isEmpty());

                releaseWriter.countDown();
                writer.get(2, TimeUnit.SECONDS);
            } finally {
                releaseWriter.countDown();
                executor.shutdownNow();
            }
        }
    }

    @Test
    void clearDocumentCacheHandlesPartialWiringSafelyWithoutFilteredSchemaProjectionService() {
        OpenApiDocumentService mockDocService = mock(OpenApiDocumentService.class);
        ApiDocsController partialController = new ApiDocsController();
        ReflectionTestUtils.setField(partialController, "openApiDocumentService", mockDocService);

        partialController.clearDocumentCache();
        org.mockito.Mockito.verify(mockDocService).clearCaches();

        ApiDocsController emptyController = new ApiDocsController();
        emptyController.clearDocumentCache();
    }

    @Test
    void nestedEmptyScopeIsolatesAndEnvPrincipalAuthoritiesPreventSchemaHashCacheCollision() throws Exception {
        // 1. Nested empty/null scope masks outer scope and projectForHttp ignores residual scope
        try (FilteredSchemaProjectionScope outer = FilteredSchemaProjectionScope.open(
                FilteredSchemaProjectionContext.builder().tenant("outer-tenant").env("outer-env").build())) {
            assertEquals("outer-tenant", FilteredSchemaProjectionScope.current().orElseThrow().tenant());
            try (FilteredSchemaProjectionScope innerEmpty = FilteredSchemaProjectionScope.open(
                    FilteredSchemaProjectionContext.empty())) {
                assertTrue(FilteredSchemaProjectionScope.current().isEmpty());
                try (FilteredSchemaProjectionScope innerNull = FilteredSchemaProjectionScope.open(null)) {
                    assertTrue(FilteredSchemaProjectionScope.current().isEmpty());
                }
                assertTrue(FilteredSchemaProjectionScope.current().isEmpty());
            }
            assertEquals("outer-tenant", FilteredSchemaProjectionScope.current().orElseThrow().tenant());

            server.expect(requestTo("http://localhost/v3/api-docs/employees"))
                    .andRespond(withSuccess(OPENAPI_DOC, MediaType.APPLICATION_JSON));
            FilteredSchemaProjectionResult httpResult = projectionService.projectForHttp(
                    FilteredSchemaProjectionRequest.of("/employees", "post", "request"),
                    null,
                    Locale.ENGLISH
            );
            assertNull(httpResult.resolvedTenant());
            assertFalse(httpResult.privateCache());
            assertEquals("outer-tenant", FilteredSchemaProjectionScope.current().orElseThrow().tenant());
        }
        assertTrue(FilteredSchemaProjectionScope.current().isEmpty());

        // 2. buildPathCandidates handles "/", "/api", and contextBasePath without "/api/" or "/api/api"
        assertEquals(List.of("/", "/api"), projectionService.buildPathCandidates("/", null));
        assertEquals(List.of("/api", "/"), projectionService.buildPathCandidates("/api", null));
        assertEquals(
                List.of("/employees", "/ctx/employees", "/api/employees", "/api/ctx/employees"),
                projectionService.buildPathCandidates("/ctx/employees", "/ctx")
        );

        // 3. Env, principal, and authorities isolate schemaHashCache and enforce privateCache=true even when tenant==null
        server.reset();
        server.expect(requestTo("http://localhost/v3/api-docs/employees"))
                .andRespond(withSuccess(OPENAPI_DOC, MediaType.APPLICATION_JSON));
        OpenApiDocsSupport docsSupport = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(docsSupport, "openApiGroupResolver", groupResolver);
        ReflectionTestUtils.setField(docsSupport, "openApiInternalBaseUrl", "http://localhost");
        var scopeDependentCompiler = new org.praxisplatform.uischema.determination.ReactiveDeterminationMetadataCompiler(
                mock(org.praxisplatform.uischema.determination.ReactiveDeterminationDefinitionRegistry.class),
                new OpenApiCanonicalOperationResolver(documentService, null),
                new FilteredSchemaReferenceResolver(),
                documentService
        ) {
            @Override
            public List<Map<String, Object>> compile(
                    org.praxisplatform.uischema.openapi.CanonicalOperationRef operation,
                    String schemaType,
                    com.fasterxml.jackson.databind.JsonNode rootNode,
                    com.fasterxml.jackson.databind.JsonNode schemaNode
            ) {
                var ctx = FilteredSchemaProjectionScope.current().orElse(FilteredSchemaProjectionContext.empty());
                String env = ctx.resolveEffectiveEnv();
                String principalName = ctx.principal() != null ? ctx.principal().getName() : "anon";
                return List.of(Map.of(
                        "id", "rule-" + env + "-" + principalName + "-" + ctx.authorities().stream().sorted().toList()
                ));
            }
        };
        FilteredSchemaProjectionService contextIsolatedProjection = new FilteredSchemaProjectionService(
                mapper,
                docsSupport,
                documentService,
                new OpenApiCanonicalOperationResolver(documentService, null),
                new FilteredSchemaReferenceResolver(),
                new OpenApiCanonicalCapabilityResolver(documentService),
                () -> null,
                scopeDependentCompiler,
                null,
                null,
                null,
                null
        );

        FilteredSchemaProjectionResult devResult = contextIsolatedProjection.project(
                FilteredSchemaProjectionRequest.of("/employees", "post", "request"),
                FilteredSchemaProjectionContext.builder()
                        .env("dev")
                        .principal(() -> "alice")
                        .authorities(Set.of("ROLE_READ"))
                        .build()
        );
        FilteredSchemaProjectionResult prodResult = contextIsolatedProjection.project(
                FilteredSchemaProjectionRequest.of("/employees", "post", "request"),
                FilteredSchemaProjectionContext.builder()
                        .env("prod")
                        .principal(() -> "bob")
                        .authorities(Set.of("ROLE_ADMIN"))
                        .build()
        );
        assertTrue(devResult.privateCache());
        assertTrue(prodResult.privateCache());
        assertNotEquals(devResult.schemaHash(), prodResult.schemaHash());
    }
}
