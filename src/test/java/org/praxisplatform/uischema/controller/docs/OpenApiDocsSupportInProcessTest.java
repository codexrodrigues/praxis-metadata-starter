package org.praxisplatform.uischema.controller.docs;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.capability.CapabilityService;
import org.praxisplatform.uischema.capability.CapabilitySnapshot;
import org.praxisplatform.uischema.e2e.fixture.E2eFixtureApplication;
import org.praxisplatform.uischema.openapi.CachedOpenApiDocumentService;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.openapi.OpenApiDocumentWarmup;
import org.praxisplatform.uischema.openapi.OpenApiInternalRestTemplate;
import org.praxisplatform.uischema.openapi.OpenApiJsonMemberOrder;
import org.praxisplatform.uischema.openapi.OpenApiLoopbackTlsSupport;
import org.praxisplatform.uischema.openapi.OrderedOpenApiJsonResponse;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionContext;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionRequest;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionResult;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionService;
import org.praxisplatform.uischema.surface.SurfaceCatalogResponse;
import org.praxisplatform.uischema.surface.SurfaceCatalogService;
import org.junit.jupiter.api.io.TempDir;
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
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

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

    @Test
    void preservesOrderedOpenApiJsonKeysInProcessWhenOrderByKeysIsEnabledOrAdvicePresent() throws Exception {
        String unsortedJson = "{\"paths\":{\"/z\":{},\"/a\":{}},\"openapi\":\"3.1.0\",\"components\":{\"b\":2,\"a\":1}}";
        byte[] unsortedBytes = unsortedJson.getBytes(StandardCharsets.UTF_8);

        MultipleOpenApiWebMvcResource multiple = mock(MultipleOpenApiWebMvcResource.class);
        when(multiple.openapiJson(any(), eq("/v3/api-docs"), eq("employees"), any(Locale.class)))
                .thenReturn(unsortedBytes);

        // 1. Property springdoc.writer-with-order-by-keys=true orders keys identically to OrderedOpenApiJsonResponse
        ApplicationContext propCtx = mock(ApplicationContext.class);
        when(propCtx.getBeansOfType(MultipleOpenApiWebMvcResource.class))
                .thenReturn(java.util.Map.of("multiple", multiple));
        when(propCtx.getEnvironment()).thenReturn(new MockEnvironment()
                .withProperty("springdoc.writer-with-order-by-keys", "true"));

        OpenApiDocsSupport orderedByProperty = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(orderedByProperty, "applicationContext", propCtx);
        ReflectionTestUtils.setField(orderedByProperty, "openApiInternalBaseUrl", "");

        JsonNode parsedByProperty = orderedByProperty.fetchOpenApiGroupDocument(
                mock(RestTemplate.class),
                "/v3/api-docs",
                "employees",
                LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class)
        );
        List<String> topKeys = new ArrayList<>();
        parsedByProperty.fieldNames().forEachRemaining(topKeys::add);
        assertEquals(List.of("components", "openapi", "paths"), topKeys);
        List<String> componentKeys = new ArrayList<>();
        parsedByProperty.path("components").fieldNames().forEachRemaining(componentKeys::add);
        assertEquals(List.of("a", "b"), componentKeys);

        String expectedHttpOrdered = new String(
                new OrderedOpenApiJsonResponse().beforeBodyWrite(unsortedBytes, null, null, null, null, null),
                StandardCharsets.UTF_8
        );
        assertEquals(expectedHttpOrdered, new ObjectMapper().writeValueAsString(parsedByProperty));

        // 2. Presence of OrderedOpenApiJsonResponse bean triggers the same parity even without property
        ApplicationContext adviceCtx = mock(ApplicationContext.class);
        when(adviceCtx.getBeansOfType(MultipleOpenApiWebMvcResource.class))
                .thenReturn(java.util.Map.of("multiple", multiple));
        when(adviceCtx.getBeansOfType(OrderedOpenApiJsonResponse.class))
                .thenReturn(java.util.Map.of("orderedOpenApiJsonResponse", new OrderedOpenApiJsonResponse()));
        when(adviceCtx.getEnvironment()).thenReturn(new MockEnvironment());

        OpenApiDocsSupport orderedByBean = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(orderedByBean, "applicationContext", adviceCtx);
        ReflectionTestUtils.setField(orderedByBean, "openApiInternalBaseUrl", "");

        JsonNode parsedByBean = orderedByBean.fetchOpenApiDocumentWithProvenance(
                mock(RestTemplate.class),
                "/v3/api-docs",
                "employees",
                LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class)
        ).document();
        assertEquals(expectedHttpOrdered, new ObjectMapper().writeValueAsString(parsedByBean));
    }

    @Test
    void freshBulkLifecycleHonorsHttpTransportAndDeadlinesEvenWhenInProcessIsAvailable() throws Exception {
        MultipleOpenApiWebMvcResource multiple = mock(MultipleOpenApiWebMvcResource.class);
        when(multiple.openapiJson(any(), eq("/v3/api-docs"), eq("employees"), any(Locale.class)))
                .thenReturn("{\"openapi\":\"3.1.0\",\"paths\":{\"/stale-in-process\":{}}}".getBytes(StandardCharsets.UTF_8));
        ApplicationContext ctx = mock(ApplicationContext.class);
        when(ctx.getBeansOfType(MultipleOpenApiWebMvcResource.class))
                .thenReturn(java.util.Map.of("multiple", multiple));

        AtomicInteger httpCalls = new AtomicInteger();
        AtomicInteger delayMs = new AtomicInteger(0);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v3/api-docs/employees", exchange -> {
            httpCalls.incrementAndGet();
            int sleep = delayMs.get();
            if (sleep > 0) {
                try {
                    Thread.sleep(sleep);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] body = "{\"openapi\":\"3.1.0\",\"paths\":{\"/fresh-http\":{}}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        var serverExecutor = Executors.newCachedThreadPool();
        server.setExecutor(serverExecutor);
        server.start();
        try {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/employees");
            request.setLocalAddr("127.0.0.1");
            request.setLocalPort(server.getAddress().getPort());
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

            OpenApiDocsSupport support = new OpenApiDocsSupport();
            ReflectionTestUtils.setField(support, "applicationContext", ctx);
            ReflectionTestUtils.setField(support, "openApiInternalBaseUrl", "");
            assertTrue(support.isInProcessResolutionAvailable());

            try (OpenApiInternalRestTemplate client = new OpenApiInternalRestTemplate(
                    Duration.ofSeconds(1), Duration.ofMillis(150))) {
                CachedOpenApiDocumentService docService = new CachedOpenApiDocumentService(
                        client,
                        new ObjectMapper(),
                        support,
                        true,
                        Duration.ofMillis(250)
                );
                ReflectionTestUtils.setField(docService, "openApiBasePath", "/v3/api-docs");

                // 1. withFreshBulkLifecycleDocuments routes ordinary & fresh fetches through HTTP under deadline
                String outcome = docService.withFreshBulkLifecycleDocuments(Set.of("employees"), () -> {
                    JsonNode snapshotDoc = docService.getDocumentForGroupStrict("employees");
                    assertTrue(snapshotDoc.path("paths").has("/fresh-http"));
                    assertFalse(snapshotDoc.path("paths").has("/stale-in-process"));
                    return "ok";
                });
                assertEquals("ok", outcome);
                assertEquals(2, httpCalls.get());

                // 2. Clearing cache and slowing server response proves deadline is enforced (does not bypass via in-process)
                docService.clearCaches();
                delayMs.set(500);
                assertThrows(IllegalStateException.class,
                        () -> docService.withFreshBulkLifecycleDocuments(Set.of("employees"), () -> "should-timeout"));
            }
        } finally {
            server.stop(0);
            serverExecutor.shutdownNow();
        }
    }

    @Test
    void loopbackTlsPinningTrustsConfiguredSelfSignedServerAndRejectsUntrustedCertificate(@TempDir Path tempDir) throws Exception {
        Path keyStorePath = tempDir.resolve("server.p12");
        Path untrustedKeyStorePath = tempDir.resolve("untrusted.p12");
        generateSelfSignedPkcs12(keyStorePath, "changeit", "CN=localhost");
        generateSelfSignedPkcs12(untrustedKeyStorePath, "changeit", "CN=localhost");

        MockEnvironment sslEnv = new MockEnvironment()
                .withProperty("server.ssl.enabled", "true")
                .withProperty("server.ssl.key-store", keyStorePath.toUri().toString())
                .withProperty("server.ssl.key-store-password", "changeit")
                .withProperty("server.ssl.key-store-type", "PKCS12");
        SSLContext clientSslContext = OpenApiLoopbackTlsSupport.buildLoopbackSslContext(
                sslEnv,
                new org.springframework.core.io.DefaultResourceLoader(),
                (org.springframework.boot.ssl.SslBundles) null
        );
        assertNotNull(clientSslContext);

        HttpsServer trustedServer = startHttpsServer(keyStorePath, "changeit");
        HttpsServer untrustedServer = startHttpsServer(untrustedKeyStorePath, "changeit");
        try (OpenApiInternalRestTemplate client = new OpenApiInternalRestTemplate(
                Duration.ofSeconds(1), Duration.ofSeconds(3), clientSslContext)) {
            OpenApiDocsSupport support = new OpenApiDocsSupport();
            ReflectionTestUtils.setField(support, "openApiInternalBaseUrl", "");

            MockHttpServletRequest trustedReq = new MockHttpServletRequest("GET", "/employees");
            trustedReq.setScheme("https");
            trustedReq.setLocalAddr("127.0.0.1");
            trustedReq.setLocalPort(trustedServer.getAddress().getPort());
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(trustedReq));

            ReflectionTestUtils.setField(support, "applicationContext", new org.springframework.context.support.GenericApplicationContext() {{
                setEnvironment(sslEnv);
                refresh();
            }});

            JsonNode doc = support.fetchFreshOpenApiGroupDocument(
                    client,
                    "/v3/api-docs",
                    "employees",
                    LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class)
            );
            assertTrue(doc.path("paths").has("/https-ok"));

            // Different self-signed certificate on loopback must still fail closed!
            MockHttpServletRequest untrustedReq = new MockHttpServletRequest("GET", "/employees");
            untrustedReq.setScheme("https");
            untrustedReq.setLocalAddr("127.0.0.1");
            untrustedReq.setLocalPort(untrustedServer.getAddress().getPort());
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(untrustedReq));

            assertThrows(IllegalStateException.class, () -> support.fetchFreshOpenApiGroupDocument(
                    client,
                    "/v3/api-docs",
                    "employees",
                    LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class)
            ));
        } finally {
            trustedServer.stop(0);
            untrustedServer.stop(0);
        }
    }

    @Test
    void loopbackHostCheckRejectsSpoofedPrefixesAndRecognizesPemCertificateSslConfig() {
        assertTrue(OpenApiLoopbackTlsSupport.isLoopbackHost("localhost", null));
        assertTrue(OpenApiLoopbackTlsSupport.isLoopbackHost("127.0.0.1", null));
        assertTrue(OpenApiLoopbackTlsSupport.isLoopbackHost("127.0.1.1", null));
        assertTrue(OpenApiLoopbackTlsSupport.isLoopbackHost("127.255.255.254", null));
        assertTrue(OpenApiLoopbackTlsSupport.isLoopbackHost("::1", null));
        assertTrue(OpenApiLoopbackTlsSupport.isLoopbackHost("[::1]", null));
        assertTrue(OpenApiLoopbackTlsSupport.isLoopbackHost("0:0:0:0:0:0:0:1", null));

        assertFalse(OpenApiLoopbackTlsSupport.isLoopbackHost("127.evil.com", null));
        assertFalse(OpenApiLoopbackTlsSupport.isLoopbackHost("127.0.0.1.nip.io", null));
        assertFalse(OpenApiLoopbackTlsSupport.isLoopbackHost("127.999.0.1", null));
        assertFalse(OpenApiLoopbackTlsSupport.isLoopbackHost("127.1", null));
        assertFalse(OpenApiLoopbackTlsSupport.isLoopbackHost("+127.0.0.1", null));
        assertFalse(OpenApiLoopbackTlsSupport.isLoopbackHost("example.com", null));
        assertFalse(OpenApiLoopbackTlsSupport.isLoopbackHost(null, null));

        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer pemServer = MockRestServiceServer.createServer(restTemplate);
        ServletContext servletContext = mock(ServletContext.class);
        when(servletContext.getContextPath()).thenReturn("");
        WebServer webServer = mock(WebServer.class);
        when(webServer.getPort()).thenReturn(8443);
        MockEnvironment pemEnv = new MockEnvironment()
                .withProperty("server.ssl.certificate", "classpath:server.crt");
        ServletWebServerApplicationContext webCtx = mock(ServletWebServerApplicationContext.class);
        when(webCtx.getServletContext()).thenReturn(servletContext);
        when(webCtx.getWebServer()).thenReturn(webServer);
        when(webCtx.getEnvironment()).thenReturn(pemEnv);

        OpenApiDocsSupport support = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(support, "applicationContext", webCtx);
        ReflectionTestUtils.setField(support, "openApiInternalBaseUrl", "");
        pemServer.expect(once(), requestTo("https://127.0.0.1:8443/v3/api-docs/employees"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"paths\":{\"/employees\":{}}}", MediaType.APPLICATION_JSON));
        JsonNode pemDoc = support.fetchOpenApiDocument(
                restTemplate,
                "/v3/api-docs",
                "employees",
                LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class)
        );
        assertTrue(pemDoc.path("paths").has("/employees"));
        pemServer.verify();
    }

    private static void generateSelfSignedPkcs12(Path target, String password, String dname) throws Exception {
        Path keytool = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win") ? "keytool.exe" : "keytool");
        Process process = new ProcessBuilder(
                keytool.toString(),
                "-genkeypair",
                "-alias", "server",
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-validity", "365",
                "-storetype", "PKCS12",
                "-keystore", target.toString(),
                "-storepass", password,
                "-keypass", password,
                "-dname", dname
        ).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int exit = process.waitFor();
        if (exit != 0) {
            throw new IllegalStateException("keytool failed (" + exit + "): " + output);
        }
    }

    private static HttpsServer startHttpsServer(Path keyStorePath, String password) throws Exception {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream is = Files.newInputStream(keyStorePath)) {
            ks.load(is, password.toCharArray());
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, password.toCharArray());
        SSLContext serverSsl = SSLContext.getInstance("TLS");
        serverSsl.init(kmf.getKeyManagers(), null, null);

        HttpsServer server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(serverSsl));
        server.createContext("/v3/api-docs/employees", exchange -> {
            byte[] body = "{\"openapi\":\"3.1.0\",\"paths\":{\"/https-ok\":{}}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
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

    @Test
    void serializesConcurrentInProcessGenerationsAcrossDistinctGroups() throws Exception {
        MultipleOpenApiWebMvcResource multiple = mock(MultipleOpenApiWebMvcResource.class);
        ApplicationContext ctx = mock(ApplicationContext.class);
        when(ctx.getBeansOfType(MultipleOpenApiWebMvcResource.class))
                .thenReturn(java.util.Map.of("multipleOpenApiResource", multiple));

        AtomicInteger inFlight = new AtomicInteger();
        AtomicInteger maxInFlight = new AtomicInteger();
        when(multiple.openapiJson(any(), eq("/v3/api-docs"), any(String.class), any(Locale.class)))
                .thenAnswer(invocation -> {
                    String group = invocation.getArgument(2);
                    int active = inFlight.incrementAndGet();
                    maxInFlight.accumulateAndGet(active, Math::max);
                    try {
                        Thread.sleep(60L);
                    } finally {
                        inFlight.decrementAndGet();
                    }
                    return ("{\"openapi\":\"3.1.0\",\"paths\":{\"/api/" + group + "\":{}}}")
                            .getBytes(StandardCharsets.UTF_8);
                });

        OpenApiDocsSupport support = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(support, "applicationContext", ctx);
        ReflectionTestUtils.setField(support, "openApiInternalBaseUrl", "");
        RestTemplate unusedRestTemplate = mock(RestTemplate.class);
        var logger = LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class);

        try (var pool = Executors.newFixedThreadPool(3)) {
            List<CompletableFuture<JsonNode>> futures = List.of("group-a", "group-b", "group-c").stream()
                    .map(group -> CompletableFuture.supplyAsync(
                            () -> support.fetchOpenApiGroupDocument(unusedRestTemplate, "/v3/api-docs", group, logger),
                            pool))
                    .toList();
            for (CompletableFuture<JsonNode> future : futures) {
                assertNotNull(future.get());
            }
        }

        assertEquals(1, maxInFlight.get());
        verifyNoInteractions(unusedRestTemplate);
    }

    @Test
    void allowsReentrantInProcessGenerationOnSameThreadWithoutDeadlock() throws Exception {
        MultipleOpenApiWebMvcResource multiple = mock(MultipleOpenApiWebMvcResource.class);
        ApplicationContext ctx = mock(ApplicationContext.class);
        when(ctx.getBeansOfType(MultipleOpenApiWebMvcResource.class))
                .thenReturn(java.util.Map.of("multipleOpenApiResource", multiple));

        OpenApiDocsSupport support = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(support, "applicationContext", ctx);
        ReflectionTestUtils.setField(support, "openApiInternalBaseUrl", "");
        RestTemplate unusedRestTemplate = mock(RestTemplate.class);
        var logger = LoggerFactory.getLogger(OpenApiDocsSupportInProcessTest.class);

        when(multiple.openapiJson(any(), eq("/v3/api-docs"), eq("outer"), any(Locale.class)))
                .thenAnswer(invocation -> {
                    JsonNode inner = support.fetchOpenApiGroupDocument(unusedRestTemplate, "/v3/api-docs", "inner", logger);
                    assertNotNull(inner);
                    return "{\"openapi\":\"3.1.0\",\"paths\":{\"/outer\":{}}}".getBytes(StandardCharsets.UTF_8);
                });
        when(multiple.openapiJson(any(), eq("/v3/api-docs"), eq("inner"), any(Locale.class)))
                .thenReturn("{\"openapi\":\"3.1.0\",\"paths\":{\"/inner\":{}}}".getBytes(StandardCharsets.UTF_8));

        JsonNode outer = support.fetchOpenApiGroupDocument(unusedRestTemplate, "/v3/api-docs", "outer", logger);
        assertNotNull(outer);
        assertTrue(outer.path("paths").has("/outer"));
        verifyNoInteractions(unusedRestTemplate);
    }
}
