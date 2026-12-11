package org.praxisplatform.uischema.controller.docs;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.capability.CapabilityService;
import org.praxisplatform.uischema.capability.CapabilitySnapshot;
import org.praxisplatform.uischema.e2e.fixture.E2eFixtureApplication;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.openapi.OpenApiDocumentWarmup;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionContext;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionRequest;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionResult;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionService;
import org.praxisplatform.uischema.surface.SurfaceCatalogResponse;
import org.praxisplatform.uischema.surface.SurfaceCatalogService;
import org.slf4j.LoggerFactory;
import org.springdoc.api.OpenApiResourceNotFoundException;
import org.springdoc.webmvc.api.MultipleOpenApiWebMvcResource;
import org.springdoc.webmvc.api.OpenApiWebMvcResource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.server.WebServer;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.ServletContext;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenApiDocsSupportInProcessTest {

    @AfterEach
    void clearContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void resolvesInProcessViaSpringdocWithoutRestTemplateOrRequestContextHolder() throws Exception {
        MultipleOpenApiWebMvcResource multiple = mock(MultipleOpenApiWebMvcResource.class);
        OpenApiWebMvcResource single = mock(OpenApiWebMvcResource.class);
        ApplicationContext ctx = mock(ApplicationContext.class);
        when(ctx.getBeansOfType(MultipleOpenApiWebMvcResource.class))
                .thenReturn(java.util.Map.of("multipleOpenApiResource", multiple));
        when(ctx.getBeansOfType(OpenApiWebMvcResource.class))
                .thenReturn(java.util.Map.of("openApiResource", single));

        byte[] groupJson = "{\"openapi\":\"3.1.0\",\"paths\":{\"/employees\":{}}}".getBytes(StandardCharsets.UTF_8);
        byte[] fallbackJson = "{\"openapi\":\"3.1.0\",\"paths\":{\"/fallback\":{}}}".getBytes(StandardCharsets.UTF_8);
        when(multiple.openapiJson(any(), eq("/v3/api-docs"), eq("employees"), any(Locale.class)))
                .thenReturn(groupJson);
        when(multiple.openapiJson(any(), eq("/v3/api-docs"), eq("missing"), any(Locale.class)))
                .thenThrow(new OpenApiResourceNotFoundException("missing"));
        when(single.openapiJson(any(), eq("/v3/api-docs"), any(Locale.class)))
                .thenReturn(fallbackJson);

        RestTemplate unusedRestTemplate = mock(RestTemplate.class);
        OpenApiDocsSupport support = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(support, "applicationContext", ctx);
        ReflectionTestUtils.setField(support, "openApiInternalBaseUrl", "");

        assertTrue(support.isInProcessResolutionAvailable());
        RequestContextHolder.resetRequestAttributes();

        OpenApiDocsSupport.FetchedOpenApiDocument exact = support.fetchOpenApiDocumentWithProvenance(
                unusedRestTemplate,
                "/v3/api-docs",
                "employees",
                LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class)
        );
        assertTrue(exact.exactGroupDocument());
        assertTrue(exact.document().path("paths").has("/employees"));

        OpenApiDocsSupport.FetchedOpenApiDocument fallback = support.fetchOpenApiDocumentWithProvenance(
                unusedRestTemplate,
                "/v3/api-docs",
                "missing",
                LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class)
        );
        assertFalse(fallback.exactGroupDocument());
        assertTrue(fallback.document().path("paths").has("/fallback"));

        assertThrows(IllegalStateException.class, () -> support.fetchOpenApiGroupDocument(
                unusedRestTemplate,
                "/v3/api-docs",
                "missing",
                LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class)
        ));
        assertThrows(IllegalStateException.class, () -> support.fetchFreshOpenApiGroupDocument(
                unusedRestTemplate,
                "/v3/api-docs",
                "missing",
                LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class)
        ));

        verifyNoInteractions(unusedRestTemplate);
    }

    @Test
    void respectsConfiguredHttpsInternalBaseUrlAndLocalSslSchemeWithoutHttpHardcode() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.createServer(restTemplate);
        OpenApiDocsSupport support = new OpenApiDocsSupport();

        ReflectionTestUtils.setField(support, "openApiInternalBaseUrl", "https://docs.internal.example:8443/");
        assertTrue(support.usesConfiguredInternalBaseUrl());
        assertFalse(support.isInProcessResolutionAvailable());
        server.expect(once(), requestTo("https://docs.internal.example:8443/v3/api-docs/employees"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"paths\":{\"/employees\":{}}}", MediaType.APPLICATION_JSON));
        JsonNode configuredDoc = support.fetchOpenApiDocument(
                restTemplate,
                "/v3/api-docs",
                "employees",
                LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class)
        );
        assertTrue(configuredDoc.path("paths").has("/employees"));
        server.verify();

        // Local SSL configuration must produce https:// and omit default port 443.
        ReflectionTestUtils.setField(support, "openApiInternalBaseUrl", "");
        ServletContext servletContext = mock(ServletContext.class);
        when(servletContext.getContextPath()).thenReturn("/secure");
        WebServer webServer = mock(WebServer.class);
        when(webServer.getPort()).thenReturn(443);
        MockEnvironment sslEnv = new MockEnvironment()
                .withProperty("server.ssl.enabled", "true")
                .withProperty("server.address", "0.0.0.0");
        ServletWebServerApplicationContext webCtx = mock(ServletWebServerApplicationContext.class);
        when(webCtx.getServletContext()).thenReturn(servletContext);
        when(webCtx.getWebServer()).thenReturn(webServer);
        when(webCtx.getEnvironment()).thenReturn(sslEnv);
        ReflectionTestUtils.setField(support, "applicationContext", webCtx);

        MockRestServiceServer sslServer = MockRestServiceServer.createServer(restTemplate);
        sslServer.expect(once(), requestTo("https://127.0.0.1/secure/v3/api-docs/employees"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"paths\":{\"/employees\":{}}}", MediaType.APPLICATION_JSON));
        JsonNode sslDoc = support.fetchOpenApiDocument(
                restTemplate,
                "/v3/api-docs",
                "employees",
                LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class)
        );
        assertTrue(sslDoc.path("paths").has("/employees"));
        sslServer.verify();

        // Direct HTTPS Servlet request without X-Forwarded-Proto keeps https scheme.
        MockHttpServletRequest httpsRequest = new MockHttpServletRequest("GET", "/api/employees");
        httpsRequest.setScheme("https");
        httpsRequest.setLocalAddr("127.0.0.1");
        httpsRequest.setLocalPort(8443);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(httpsRequest));
        MockRestServiceServer directHttpsServer = MockRestServiceServer.createServer(restTemplate);
        directHttpsServer.expect(once(), requestTo("https://127.0.0.1:8443/v3/api-docs/employees"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"paths\":{\"/employees\":{}}}", MediaType.APPLICATION_JSON));
        support.fetchOpenApiDocument(
                restTemplate,
                "/v3/api-docs",
                "employees",
                LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class)
        );
        directHttpsServer.verify();

        // Multi-hop X-Forwarded-Proto indicates reverse proxy TLS termination -> keep local http scheme.
        ReflectionTestUtils.setField(support, "applicationContext", null);
        MockHttpServletRequest proxiedHttpsRequest = new MockHttpServletRequest("GET", "/api/employees");
        proxiedHttpsRequest.setScheme("https");
        proxiedHttpsRequest.addHeader("X-Forwarded-Proto", "https, http");
        proxiedHttpsRequest.setLocalAddr("127.0.0.1");
        proxiedHttpsRequest.setLocalPort(8080);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(proxiedHttpsRequest));
        MockRestServiceServer proxiedServer = MockRestServiceServer.createServer(restTemplate);
        proxiedServer.expect(once(), requestTo("http://127.0.0.1:8080/v3/api-docs/employees"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"paths\":{\"/employees\":{}}}", MediaType.APPLICATION_JSON));
        support.fetchOpenApiDocument(
                restTemplate,
                "/v3/api-docs",
                "employees",
                LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class)
        );
        proxiedServer.verify();
    }

    @Nested
    @SpringBootTest(classes = E2eFixtureApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
    @ActiveProfiles("e2e-h2")
    class MockWebEnvironmentInProcessIntegrationTest {

        @Autowired
        private OpenApiDocsSupport openApiDocsSupport;

        @Autowired
        private OpenApiDocumentService openApiDocumentService;

        @Autowired
        private OpenApiDocumentWarmup openApiDocumentWarmup;

        @Autowired
        private FilteredSchemaProjectionService filteredSchemaProjectionService;

        @Autowired
        private CapabilityService capabilityService;

        @Autowired
        private SurfaceCatalogService surfaceCatalogService;

        @Test
        void warmsAndProjectsSchemasAndDiscoveryInAsyncThreadWithMockWebEnvironment() throws Exception {
            assertTrue(openApiDocsSupport.isInProcessResolutionAvailable());
            openApiDocumentService.clearCaches();

            int warmed = openApiDocumentWarmup.warmAllNow();
            assertTrue(warmed > 0);
            assertTrue(openApiDocumentWarmup.isWarmed());
            assertEquals(warmed, openApiDocumentWarmup.warmupCompletion().getNow(0));

            FilteredSchemaProjectionResult schemaResult = CompletableFuture.supplyAsync(() -> {
                assertNull(RequestContextHolder.getRequestAttributes());
                return filteredSchemaProjectionService.project(
                        FilteredSchemaProjectionRequest.of("/employees/filter", "post", "request"),
                        FilteredSchemaProjectionContext.empty()
                );
            }).get();
            assertNotNull(schemaResult.schema());
            assertNotNull(schemaResult.schemaHash());

            CapabilitySnapshot capabilities = CompletableFuture.supplyAsync(() -> {
                assertNull(RequestContextHolder.getRequestAttributes());
                return capabilityService.collectionCapabilities("human-resources.employees", "/employees");
            }).get();
            assertTrue(Boolean.TRUE.equals(capabilities.canonicalOperations().get("filter")));

            SurfaceCatalogResponse surfaces = CompletableFuture.supplyAsync(() -> {
                assertNull(RequestContextHolder.getRequestAttributes());
                return surfaceCatalogService.findByResourceKey("human-resources.employees");
            }).get();
            assertFalse(surfaces.surfaces().isEmpty());
        }
    }
}
