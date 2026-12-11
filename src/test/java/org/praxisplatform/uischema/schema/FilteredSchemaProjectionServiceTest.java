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
import org.praxisplatform.uischema.customfields.ResourceTenantContextResolver;
import org.praxisplatform.uischema.openapi.CachedOpenApiDocumentService;
import org.praxisplatform.uischema.openapi.OpenApiCanonicalOperationResolver;
import org.praxisplatform.uischema.util.OpenApiGroupResolver;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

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
    }
}
