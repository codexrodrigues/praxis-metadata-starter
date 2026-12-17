package org.praxisplatform.uischema.controller.docs;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.praxisplatform.uischema.annotation.ApiGroup;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.capability.OpenApiCanonicalCapabilityResolver;
import org.praxisplatform.uischema.capability.ResourceStructuralCapabilities;
import org.praxisplatform.uischema.capability.ResourceStructuralCapabilityResolver;
import org.praxisplatform.uischema.openapi.CachedOpenApiDocumentService;
import org.praxisplatform.uischema.openapi.OpenApiCanonicalOperationResolver;
import org.praxisplatform.uischema.schema.FilteredSchemaReferenceResolver;
import org.praxisplatform.uischema.util.OpenApiGroupResolver;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class DomainCatalogControllerTest {

    private RestTemplate restTemplate;
    private MockRestServiceServer server;
    private DomainCatalogController controller;

    @Mock
    private OpenApiGroupResolver openApiGroupResolver;

    @BeforeEach
    void setup() {
        MockitoAnnotations.openMocks(this);
        restTemplate = new RestTemplate();
        server = MockRestServiceServer.createServer(restTemplate);
        controller = new DomainCatalogController();
        OpenApiDocsSupport openApiDocsSupport = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(openApiDocsSupport, "openApiGroupResolver", openApiGroupResolver);
        ReflectionTestUtils.setField(openApiDocsSupport, "openApiInternalBaseUrl", "http://localhost");
        CachedOpenApiDocumentService openApiDocumentService = new CachedOpenApiDocumentService(restTemplate, new ObjectMapper(), openApiDocsSupport);
        ReflectionTestUtils.setField(openApiDocumentService, "openApiBasePath", "/v3/api-docs");
        ReflectionTestUtils.setField(controller, "objectMapper", new ObjectMapper());
        ReflectionTestUtils.setField(controller, "openApiDocsSupport", openApiDocsSupport);
        ReflectionTestUtils.setField(controller, "openApiDocumentService", openApiDocumentService);
        ReflectionTestUtils.setField(controller, "canonicalOperationResolver", new OpenApiCanonicalOperationResolver(openApiDocumentService, null));
        ReflectionTestUtils.setField(controller, "schemaReferenceResolver", new FilteredSchemaReferenceResolver());
        ReflectionTestUtils.setField(controller, "excludedPathsRaw", "");
        controller.initExcludedPaths();
    }

    @Test
    void getCatalogIncludesOperationExamplesAndSchemaLinks() {
        when(openApiGroupResolver.resolveGroup(anyString())).thenReturn(null);
        String doc = "{\n" +
                "  \"paths\": {\n" +
                "    \"/stats\": {\n" +
                "      \"post\": {\n" +
                "        \"summary\": \"Stats endpoint\",\n" +
                "        \"requestBody\": {\n" +
                "          \"content\": {\n" +
                "            \"application/json\": {\n" +
                "              \"schema\": {\"$ref\": \"#/components/schemas/StatsRequest\"},\n" +
                "              \"examples\": {\n" +
                "                \"requestExample\": {\n" +
                "                  \"summary\": \"Request example\",\n" +
                "                  \"value\": {\"field\": \"status\"}\n" +
                "                }\n" +
                "              }\n" +
                "            }\n" +
                "          }\n" +
                "        },\n" +
                "        \"responses\": {\n" +
                "          \"200\": {\n" +
                "            \"content\": {\n" +
                "              \"application/json\": {\n" +
                "                \"schema\": {\"$ref\": \"#/components/schemas/StatsResponse\"},\n" +
                "                \"examples\": {\n" +
                "                  \"responseExample\": {\n" +
                "                    \"summary\": \"Response example\",\n" +
                "                    \"externalValue\": \"https://example.org/examples/stats-response.json\"\n" +
                "                  }\n" +
                "                }\n" +
                "              }\n" +
                "            }\n" +
                "          }\n" +
                "        }\n" +
                "      }\n" +
                "    }\n" +
                "  },\n" +
                "  \"components\": {\n" +
                "    \"schemas\": {\n" +
                "      \"StatsRequest\": {\n" +
                "        \"type\": \"object\",\n" +
                "        \"properties\": {\"field\": {\"type\": \"string\"}}\n" +
                "      },\n" +
                "      \"StatsResponse\": {\n" +
                "        \"type\": \"object\",\n" +
                "        \"properties\": {\"data\": {\"type\": \"object\"}}\n" +
                "      }\n" +
                "    }\n" +
                "  }\n" +
                "}";

        server.expect(requestTo("http://localhost/v3/api-docs/application"))
                .andRespond(withSuccess(doc, MediaType.APPLICATION_JSON));

        var req = new MockHttpServletRequest();
        req.setScheme("http");
        req.setServerName("localhost");
        req.setServerPort(80);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));

        var response = controller.getCatalog(null, null, null);
        assertEquals(200, response.getStatusCodeValue());
        DomainCatalogController.CatalogResponse body = response.getBody();
        assertNotNull(body);
        assertEquals("application", body.getGroup());
        assertEquals(1, body.getEndpoints().size());

        DomainCatalogController.EndpointSummary endpoint = body.getEndpoints().get(0);
        assertEquals("/stats", endpoint.getPath());
        assertEquals("POST", endpoint.getMethod());

        Map<String, Map<String, Object>> examples = endpoint.getOperationExamples();
        assertTrue(examples.containsKey("request"));
        assertTrue(examples.containsKey("response"));
        assertEquals("Request example", ((Map<?, ?>) examples.get("request").get("requestExample")).get("summary"));
        assertEquals(
                "https://example.org/examples/stats-response.json",
                ((Map<?, ?>) examples.get("response").get("responseExample")).get("externalValue")
        );

        assertEquals("/schemas/filtered?path=%2Fstats&operation=post&schemaType=request", endpoint.getSchemaLinks().getRequest());
        assertEquals("/schemas/filtered?path=%2Fstats&operation=post&schemaType=response", endpoint.getSchemaLinks().getResponse());
    }

    @Test
    void getCatalogFiltersByPathAndOperation() {
        when(openApiGroupResolver.resolveGroup(anyString())).thenReturn(null);
        String doc = "{\n" +
                "  \"paths\": {\n" +
                "    \"/stats\": {\n" +
                "      \"post\": {\n" +
                "        \"summary\": \"Stats endpoint\",\n" +
                "        \"responses\": {\"200\": {\"content\": {\"application/json\": {\"schema\": {\"type\": \"object\"}}}}}\n" +
                "      }\n" +
                "    },\n" +
                "    \"/users\": {\n" +
                "      \"get\": {\n" +
                "        \"summary\": \"Users endpoint\",\n" +
                "        \"responses\": {\"200\": {\"content\": {\"application/json\": {\"schema\": {\"type\": \"object\"}}}}}\n" +
                "      }\n" +
                "    }\n" +
                "  }\n" +
                "}";

        server.expect(requestTo("http://localhost/v3/api-docs/stats"))
                .andRespond(withSuccess(doc, MediaType.APPLICATION_JSON));

        var req = new MockHttpServletRequest();
        req.setScheme("http");
        req.setServerName("localhost");
        req.setServerPort(80);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));

        var response = controller.getCatalog(null, "/stats", "post");
        DomainCatalogController.CatalogResponse body = response.getBody();
        assertNotNull(body);

        List<DomainCatalogController.EndpointSummary> endpoints = body.getEndpoints();
        assertEquals(1, endpoints.size());
        assertEquals("/stats", endpoints.get(0).getPath());
        assertEquals("POST", endpoints.get(0).getMethod());
    }

    @Test
    void getCatalogUsesPathFilterToResolveStatsGroupAndResponseSchema() {
        when(openApiGroupResolver.resolveGroup("/stats/group-by")).thenReturn("stats");
        String doc = "{\n" +
                "  \"paths\": {\n" +
                "    \"/stats/group-by\": {\n" +
                "      \"post\": {\n" +
                "        \"summary\": \"Stats group-by\",\n" +
                "        \"responses\": {\n" +
                "          \"200\": {\n" +
                "            \"content\": {\n" +
                "              \"application/json\": {\n" +
                "                \"schema\": {\"$ref\": \"#/components/schemas/RestApiResponseGroupByStatsResponse\"},\n" +
                "                \"examples\": {\n" +
                "                  \"groupByCountResponse\": {\n" +
                "                    \"summary\": \"Buckets\",\n" +
                "                    \"value\": {\"status\": \"success\", \"data\": {\"field\": \"status\", \"buckets\": []}}\n" +
                "                  }\n" +
                "                }\n" +
                "              }\n" +
                "            }\n" +
                "          }\n" +
                "        }\n" +
                "      }\n" +
                "    }\n" +
                "  },\n" +
                "  \"components\": {\n" +
                "    \"schemas\": {\n" +
                "      \"RestApiResponseGroupByStatsResponse\": {\n" +
                "        \"type\": \"object\",\n" +
                "        \"properties\": {\n" +
                "          \"status\": {\"type\": \"string\"},\n" +
                "          \"data\": {\"$ref\": \"#/components/schemas/GroupByStatsResponse\"}\n" +
                "        }\n" +
                "      },\n" +
                "      \"GroupByStatsResponse\": {\n" +
                "        \"type\": \"object\",\n" +
                "        \"properties\": {\n" +
                "          \"field\": {\"type\": \"string\"},\n" +
                "          \"buckets\": {\"type\": \"array\", \"items\": {\"type\": \"object\"}}\n" +
                "        }\n" +
                "      }\n" +
                "    }\n" +
                "  }\n" +
                "}";

        server.expect(requestTo("http://localhost/v3/api-docs/stats"))
                .andRespond(withSuccess(doc, MediaType.APPLICATION_JSON));

        var req = new MockHttpServletRequest();
        req.setScheme("http");
        req.setServerName("localhost");
        req.setServerPort(80);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));

        var response = controller.getCatalog(null, "/stats/group-by", "post");
        assertEquals(200, response.getStatusCodeValue());
        DomainCatalogController.CatalogResponse body = response.getBody();
        assertNotNull(body);
        assertEquals("stats", body.getGroup());
        assertEquals(1, body.getEndpoints().size());

        DomainCatalogController.EndpointSummary endpoint = body.getEndpoints().get(0);
        assertEquals("RestApiResponseGroupByStatsResponse", endpoint.getResponseSchema().getName());
        assertEquals("application/json", endpoint.getResponseSchema().getMediaType());
        assertEquals(
                List.of("field", "buckets"),
                endpoint.getResponseSchema().getFields().stream()
                        .map(DomainCatalogController.FieldSummary::getName)
                        .toList()
        );
        assertEquals("/schemas/filtered?path=%2Fstats%2Fgroup-by&operation=post&schemaType=response", endpoint.getSchemaLinks().getResponse());
    }

    @Test
    void catalogResponseSchemaLinkRemainsResolvableByFilteredSchema() throws Exception {
        when(openApiGroupResolver.resolveGroup(anyString())).thenAnswer(invocation -> {
            String path = invocation.getArgument(0, String.class);
            return path != null && path.contains("/stats") ? "stats" : null;
        });
        String doc = "{\n" +
                "  \"paths\": {\n" +
                "    \"/stats/group-by\": {\n" +
                "      \"post\": {\n" +
                "        \"responses\": {\n" +
                "          \"200\": {\n" +
                "            \"content\": {\n" +
                "              \"application/json\": {\n" +
                "                \"schema\": {\"$ref\": \"#/components/schemas/RestApiResponseGroupByStatsResponse\"},\n" +
                "                \"examples\": {\n" +
                "                  \"groupByCountResponse\": {\n" +
                "                    \"summary\": \"Buckets\",\n" +
                "                    \"value\": {\"status\": \"success\", \"data\": {\"field\": \"status\", \"buckets\": []}}\n" +
                "                  }\n" +
                "                }\n" +
                "              }\n" +
                "            }\n" +
                "          }\n" +
                "        }\n" +
                "      }\n" +
                "    }\n" +
                "  },\n" +
                "  \"components\": {\n" +
                "    \"schemas\": {\n" +
                "      \"RestApiResponseGroupByStatsResponse\": {\n" +
                "        \"type\": \"object\",\n" +
                "        \"properties\": {\n" +
                "          \"status\": {\"type\": \"string\"},\n" +
                "          \"data\": {\"$ref\": \"#/components/schemas/GroupByStatsResponse\"}\n" +
                "        }\n" +
                "      },\n" +
                "      \"GroupByStatsResponse\": {\n" +
                "        \"type\": \"object\",\n" +
                "        \"properties\": {\n" +
                "          \"field\": {\"type\": \"string\"},\n" +
                "          \"buckets\": {\n" +
                "            \"type\": \"array\",\n" +
                "            \"items\": {\"$ref\": \"#/components/schemas/GroupByStatsBucket\"}\n" +
                "          }\n" +
                "        }\n" +
                "      },\n" +
                "      \"GroupByStatsBucket\": {\n" +
                "        \"type\": \"object\",\n" +
                "        \"properties\": {\n" +
                "          \"label\": {\"type\": \"string\"},\n" +
                "          \"value\": {\"type\": \"number\"}\n" +
                "        }\n" +
                "      }\n" +
                "    }\n" +
                "  }\n" +
                "}";

        server.expect(requestTo("http://localhost/v3/api-docs/stats"))
                .andRespond(withSuccess(doc, MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://localhost/v3/api-docs/stats"))
                .andRespond(withSuccess(doc, MediaType.APPLICATION_JSON));

        var req = new MockHttpServletRequest();
        req.setScheme("http");
        req.setServerName("localhost");
        req.setServerPort(80);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));

        var catalogResponse = controller.getCatalog(null, "/stats/group-by", "post");
        DomainCatalogController.CatalogResponse catalog = catalogResponse.getBody();
        assertNotNull(catalog);
        assertEquals(1, catalog.getEndpoints().size());
        assertEquals(
                "/schemas/filtered?path=%2Fstats%2Fgroup-by&operation=post&schemaType=response",
                catalog.getEndpoints().get(0).getSchemaLinks().getResponse()
        );

        ApiDocsController apiDocsController = new ApiDocsController();
        OpenApiDocsSupport openApiDocsSupport = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(openApiDocsSupport, "openApiGroupResolver", openApiGroupResolver);
        ReflectionTestUtils.setField(openApiDocsSupport, "openApiInternalBaseUrl", "http://localhost");
        CachedOpenApiDocumentService openApiDocumentService =
                new CachedOpenApiDocumentService(restTemplate, new ObjectMapper(), openApiDocsSupport);
        ReflectionTestUtils.setField(openApiDocumentService, "openApiBasePath", "/v3/api-docs");
        ReflectionTestUtils.setField(apiDocsController, "objectMapper", new ObjectMapper());
        ReflectionTestUtils.setField(apiDocsController, "openApiDocsSupport", openApiDocsSupport);
        ReflectionTestUtils.setField(apiDocsController, "openApiDocumentService", openApiDocumentService);
        ReflectionTestUtils.setField(apiDocsController, "canonicalOperationResolver", new OpenApiCanonicalOperationResolver(openApiDocumentService, null));
        ReflectionTestUtils.setField(apiDocsController, "schemaReferenceResolver", new FilteredSchemaReferenceResolver());
        ReflectionTestUtils.setField(apiDocsController, "canonicalCapabilityResolver", new OpenApiCanonicalCapabilityResolver(openApiDocumentService));

        Map<String, Object> filteredSchema = apiDocsController
                .getFilteredSchema("/stats/group-by", "post", false, "response", null, null, java.util.Locale.ENGLISH)
                .getBody();

        assertNotNull(filteredSchema);
        assertTrue(((Map<?, ?>) filteredSchema.get("properties")).containsKey("field"));
        assertTrue(((Map<?, ?>) filteredSchema.get("properties")).containsKey("buckets"));
    }

    @Test
    void getCatalogDoesNotPublishResponseSchemaLinkWhenResponseSchemaIsMissing() {
        when(openApiGroupResolver.resolveGroup("/stats/distribution")).thenReturn("stats");
        String doc = "{\n" +
                "  \"paths\": {\n" +
                "    \"/stats/distribution\": {\n" +
                "      \"post\": {\n" +
                "        \"requestBody\": {\n" +
                "          \"content\": {\n" +
                "            \"application/json\": {\n" +
                "              \"schema\": {\"$ref\": \"#/components/schemas/DistributionRequest\"}\n" +
                "            }\n" +
                "          }\n" +
                "        },\n" +
                "        \"responses\": {\n" +
                "          \"200\": {\n" +
                "            \"description\": \"No schema published\"\n" +
                "          }\n" +
                "        }\n" +
                "      }\n" +
                "    }\n" +
                "  },\n" +
                "  \"components\": {\n" +
                "    \"schemas\": {\n" +
                "      \"DistributionRequest\": {\n" +
                "        \"type\": \"object\",\n" +
                "        \"properties\": {\"field\": {\"type\": \"string\"}}\n" +
                "      }\n" +
                "    }\n" +
                "  }\n" +
                "}";

        server.expect(requestTo("http://localhost/v3/api-docs/stats"))
                .andRespond(withSuccess(doc, MediaType.APPLICATION_JSON));

        var req = new MockHttpServletRequest();
        req.setScheme("http");
        req.setServerName("localhost");
        req.setServerPort(80);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));

        var response = controller.getCatalog(null, "/stats/distribution", "post");
        DomainCatalogController.CatalogResponse body = response.getBody();
        assertNotNull(body);
        assertEquals(1, body.getEndpoints().size());

        DomainCatalogController.EndpointSummary endpoint = body.getEndpoints().get(0);
        assertNotNull(endpoint.getRequestSchema());
        assertNull(endpoint.getResponseSchema());
        assertNotNull(endpoint.getSchemaLinks());
        assertEquals("/schemas/filtered?path=%2Fstats%2Fdistribution&operation=post&schemaType=request", endpoint.getSchemaLinks().getRequest());
        assertNull(endpoint.getSchemaLinks().getResponse());
    }

    @Test
    void getCatalogResolvesBaseResourcePathPrefixAndArrayItemsWithAllOf() {
        when(openApiGroupResolver.resolveGroup("/payroll-view")).thenReturn("payroll");
        String doc = "{\n" +
                "  \"paths\": {\n" +
                "    \"/payroll-view/all\": {\n" +
                "      \"get\": {\n" +
                "        \"responses\": {\n" +
                "          \"200\": {\n" +
                "            \"content\": {\n" +
                "              \"application/json\": {\n" +
                "                \"schema\": {\n" +
                "                  \"type\": \"array\",\n" +
                "                  \"items\": {\"$ref\": \"#/components/schemas/PayrollViewDTO\"}\n" +
                "                }\n" +
                "              }\n" +
                "            }\n" +
                "          }\n" +
                "        }\n" +
                "      }\n" +
                "    },\n" +
                "    \"/other-resource\": {\n" +
                "      \"get\": {\n" +
                "        \"responses\": {\"200\": {\"content\": {\"application/json\": {\"schema\": {\"type\": \"object\"}}}}}\n" +
                "      }\n" +
                "    }\n" +
                "  },\n" +
                "  \"components\": {\n" +
                "    \"schemas\": {\n" +
                "      \"BaseAuditDTO\": {\n" +
                "        \"type\": \"object\",\n" +
                "        \"required\": [\"id\"],\n" +
                "        \"properties\": {\n" +
                "          \"id\": {\"type\": \"integer\"}\n" +
                "        }\n" +
                "      },\n" +
                "      \"PayrollViewDTO\": {\n" +
                "        \"allOf\": [\n" +
                "          {\"$ref\": \"#/components/schemas/BaseAuditDTO\"},\n" +
                "          {\n" +
                "            \"type\": \"object\",\n" +
                "            \"properties\": {\n" +
                "              \"employeeName\": {\"type\": \"string\"},\n" +
                "              \"netAmount\": {\"type\": \"number\"}\n" +
                "            }\n" +
                "          }\n" +
                "        ]\n" +
                "      }\n" +
                "    }\n" +
                "  }\n" +
                "}";

        server.expect(requestTo("http://localhost/v3/api-docs/payroll"))
                .andRespond(withSuccess(doc, MediaType.APPLICATION_JSON));

        var req = new MockHttpServletRequest();
        req.setScheme("http");
        req.setServerName("localhost");
        req.setServerPort(80);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));

        var response = controller.getCatalog(null, "/payroll-view", null);
        assertEquals(200, response.getStatusCodeValue());
        DomainCatalogController.CatalogResponse body = response.getBody();
        assertNotNull(body);
        assertEquals("payroll", body.getGroup());
        assertEquals(1, body.getEndpoints().size());

        DomainCatalogController.EndpointSummary endpoint = body.getEndpoints().get(0);
        assertEquals("/payroll-view/all", endpoint.getPath());
        assertNotNull(endpoint.getResponseSchema());
        assertEquals(
                List.of("id", "employeeName", "netAmount"),
                endpoint.getResponseSchema().getFields().stream()
                        .map(DomainCatalogController.FieldSummary::getName)
                        .toList()
        );
        assertTrue(endpoint.getResponseSchema().getFields().get(0).isRequired());
    }

    @Test
    void getResourceCatalogProjectsResourcesFromHandlerMappingWithoutOpenApiEvenWhenApplicationGroupDisabled()
            throws Exception {
        ReflectionTestUtils.setField(controller, "applicationGroupEnabled", false);
        RequestMappingHandlerMapping handlerMapping = mock(RequestMappingHandlerMapping.class);
        SampleEmployeesController employeesController = new SampleEmployeesController();
        SampleAuditLogsController auditLogsController = new SampleAuditLogsController();

        Map<RequestMappingInfo, HandlerMethod> mappings = new LinkedHashMap<>();
        mappings.put(
                RequestMappingInfo.paths("/api/workforce/employees/capabilities").methods(RequestMethod.GET).build(),
                new HandlerMethod(employeesController, SampleEmployeesController.class.getMethod("capabilities"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/workforce/employees/filter").methods(RequestMethod.POST).build(),
                new HandlerMethod(employeesController, SampleEmployeesController.class.getMethod("filter"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/workforce/employees/all").methods(RequestMethod.GET).build(),
                new HandlerMethod(employeesController, SampleEmployeesController.class.getMethod("all"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/workforce/employees").methods(RequestMethod.POST).build(),
                new HandlerMethod(employeesController, SampleEmployeesController.class.getMethod("create"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/workforce/employees/{id}").methods(RequestMethod.GET).build(),
                new HandlerMethod(employeesController, SampleEmployeesController.class.getMethod("byId"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/workforce/employees/{id}").methods(RequestMethod.PUT).build(),
                new HandlerMethod(employeesController, SampleEmployeesController.class.getMethod("update"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/workforce/employees/{id}").methods(RequestMethod.DELETE).build(),
                new HandlerMethod(employeesController, SampleEmployeesController.class.getMethod("delete"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/workforce/employees/export").methods(RequestMethod.POST).build(),
                new HandlerMethod(employeesController, SampleEmployeesController.class.getMethod("export"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/workforce/employees/stats/group-by").methods(RequestMethod.POST).build(),
                new HandlerMethod(employeesController, SampleEmployeesController.class.getMethod("statsGroupBy"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/workforce/employees/stats/timeseries").methods(RequestMethod.POST).build(),
                new HandlerMethod(employeesController, SampleEmployeesController.class.getMethod("statsTimeSeries"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/workforce/employees/stats/recipes").methods(RequestMethod.GET).build(),
                new HandlerMethod(employeesController, SampleEmployeesController.class.getMethod("statsRecipes"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/workforce/employees/locate").methods(RequestMethod.POST).build(),
                new HandlerMethod(employeesController, SampleEmployeesController.class.getMethod("locate"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/workforce/employees/hidden").methods(RequestMethod.GET).build(),
                new HandlerMethod(employeesController, SampleEmployeesController.class.getMethod("hiddenOp"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/governance/audit-logs/capabilities").methods(RequestMethod.GET).build(),
                new HandlerMethod(auditLogsController, SampleAuditLogsController.class.getMethod("capabilities"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/governance/audit-logs/filter").methods(RequestMethod.POST).build(),
                new HandlerMethod(auditLogsController, SampleAuditLogsController.class.getMethod("filter"))
        );
        mappings.put(
                RequestMappingInfo.paths("/api/governance/audit-logs/all").methods(RequestMethod.GET).build(),
                new HandlerMethod(auditLogsController, SampleAuditLogsController.class.getMethod("all"))
        );
        when(handlerMapping.getHandlerMethods()).thenReturn(mappings);

        ResourceStructuralCapabilityResolver structuralResolver = resourcePath -> {
            if ("/api/workforce/employees".equals(resourcePath)) {
                return new ResourceStructuralCapabilities(
                        true, false, true, false, false, false, true, false, null, null
                );
            }
            return ResourceStructuralCapabilities.unsupported();
        };

        ReflectionTestUtils.setField(controller, "handlerMapping", handlerMapping);
        ReflectionTestUtils.setField(controller, "structuralCapabilityResolver", structuralResolver);

        var response = controller.getResourceCatalog(null);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        DomainCatalogController.CatalogResponse body = response.getBody();
        assertNotNull(body);
        assertEquals("resources", body.getGroup());

        // Zero OpenAPI HTTP calls must have been executed.
        server.verify();

        List<DomainCatalogController.EndpointSummary> endpoints = body.getEndpoints();
        DomainCatalogController.EndpointSummary employeesCap = endpoints.stream()
                .filter(ep -> "/api/workforce/employees/capabilities".equals(ep.getPath()) && "GET".equals(ep.getMethod()))
                .findFirst()
                .orElseThrow();
        assertEquals("workforce.employees", employeesCap.getResourceKey());
        assertEquals("/api/workforce/employees", employeesCap.getResourcePath());
        assertEquals("workforce", employeesCap.getResourceGroup());
        assertEquals("Colaboradores", employeesCap.getResourceVisual().getTitle());
        assertEquals(Boolean.FALSE, employeesCap.getResourceReadOnly());
        assertTrue(Boolean.TRUE.equals(employeesCap.getResourceCapabilities().get("create")));
        assertTrue(Boolean.TRUE.equals(employeesCap.getResourceCapabilities().get("export")));
        assertTrue(Boolean.TRUE.equals(employeesCap.getResourceCapabilities().get("statsGroupBy")));
        assertFalse(Boolean.TRUE.equals(employeesCap.getResourceCapabilities().get("statsTimeSeries")));
        assertTrue(employeesCap.getTags().contains("Workforce"));
        assertTrue(employeesCap.getTags().contains("workforce"));

        DomainCatalogController.EndpointSummary employeesFilter = endpoints.stream()
                .filter(ep -> "/api/workforce/employees/filter".equals(ep.getPath()) && "POST".equals(ep.getMethod()))
                .findFirst()
                .orElseThrow();
        assertNull(employeesFilter.getRequestSchema());
        assertNull(employeesFilter.getResponseSchema());
        assertEquals(
                "/schemas/filtered?path=%2Fapi%2Fworkforce%2Femployees%2Ffilter&operation=post&schemaType=request",
                employeesFilter.getSchemaLinks().getRequest()
        );
        assertEquals(
                "/schemas/filtered?path=%2Fapi%2Fworkforce%2Femployees%2Ffilter&operation=post&schemaType=response",
                employeesFilter.getSchemaLinks().getResponse()
        );

        assertTrue(endpoints.stream().anyMatch(ep -> "/api/workforce/employees/stats/group-by".equals(ep.getPath())));
        assertTrue(endpoints.stream().anyMatch(ep -> "/api/workforce/employees/stats/recipes".equals(ep.getPath())));
        assertTrue(endpoints.stream().anyMatch(ep -> "/api/workforce/employees/export".equals(ep.getPath())));
        assertFalse(endpoints.stream().anyMatch(ep -> "/api/workforce/employees/stats/timeseries".equals(ep.getPath())));
        assertFalse(endpoints.stream().anyMatch(ep -> "/api/workforce/employees/locate".equals(ep.getPath())));
        assertFalse(endpoints.stream().anyMatch(ep -> "/api/workforce/employees/hidden".equals(ep.getPath())));

        DomainCatalogController.EndpointSummary auditCap = endpoints.stream()
                .filter(ep -> "/api/governance/audit-logs/capabilities".equals(ep.getPath()))
                .findFirst()
                .orElseThrow();
        assertEquals("governance", auditCap.getResourceGroup());
        assertEquals(Boolean.TRUE, auditCap.getResourceReadOnly());
        assertFalse(Boolean.TRUE.equals(auditCap.getResourceCapabilities().get("create")));

        var filteredByGroup = controller.getResourceCatalog("workforce");
        assertEquals(HttpStatus.OK, filteredByGroup.getStatusCode());
        assertNotNull(filteredByGroup.getBody());
        assertEquals("workforce", filteredByGroup.getBody().getGroup());
        assertTrue(filteredByGroup.getBody().getEndpoints().stream()
                .allMatch(ep -> "workforce.employees".equals(ep.getResourceKey())));
    }

    @ApiResource(value = "/api/workforce/employees", resourceKey = "workforce.employees", title = "Colaboradores", icon = "badge")
    @ApiGroup("workforce")
    @Tag(name = "Workforce")
    static class SampleEmployeesController {
        @Operation(summary = "Capacidades de colaboradores")
        public void capabilities() {}
        public void filter() {}
        public void all() {}
        public void create() {}
        public void byId() {}
        public void update() {}
        public void delete() {}
        public void export() {}
        public void statsGroupBy() {}
        public void statsTimeSeries() {}
        public void statsRecipes() {}
        public void locate() {}
        @Hidden
        public void hiddenOp() {}
    }

    @ApiResource(value = "/api/governance/audit-logs", resourceKey = "governance.audit-logs", title = "Auditoria")
    @ApiGroup("governance")
    static class SampleAuditLogsController {
        public void capabilities() {}
        public void filter() {}
        public void all() {}
    }
}
