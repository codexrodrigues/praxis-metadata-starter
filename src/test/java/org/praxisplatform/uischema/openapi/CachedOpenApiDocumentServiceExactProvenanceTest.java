package org.praxisplatform.uischema.openapi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.controller.docs.OpenApiDocsSupport;
import org.praxisplatform.uischema.id.SchemaIdBuilder;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CachedOpenApiDocumentServiceExactProvenanceTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void publicExactGroupFetchPromotesCacheAndEliminatesDoubleFetchOnStrictRead() throws Exception {
        var restTemplate = new RestTemplate();
        var server = MockRestServiceServer.createServer(restTemplate);
        var docsSupport = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(docsSupport, "openApiInternalBaseUrl", "http://localhost");
        var service = new CachedOpenApiDocumentService(restTemplate, JSON, docsSupport);
        ReflectionTestUtils.setField(service, "openApiBasePath", "/v3/api-docs");

        String docJson = """
                {
                  "openapi": "3.0.1",
                  "paths": {
                    "/api/ergon/rubricas/{id}": {
                      "put": {
                        "operationId": "updateErgonRubricaFolha"
                      }
                    }
                  },
                  "components": {
                    "schemas": {
                      "UpdateRubrica": {
                        "type": "object",
                        "properties": {
                          "id": { "type": "integer" }
                        }
                      }
                    }
                  }
                }
                """;
        server.expect(once(), requestTo("http://localhost/v3/api-docs/api-ergon-rubricas"))
                .andRespond(withSuccess(docJson, MediaType.APPLICATION_JSON));

        JsonNode publicDoc = service.getDocumentForGroup("api-ergon-rubricas");
        String schemaId = SchemaIdBuilder.build("/api/ergon/rubricas/{id}", "put", "request", false, "id", true);
        String hash = service.getOrComputeSchemaHash(schemaId,
                () -> publicDoc.at("/components/schemas/UpdateRubrica"));

        JsonNode strictDoc = service.getDocumentForGroupStrict("api-ergon-rubricas");
        var recomputations = new AtomicInteger();
        String hashAfter = service.getOrComputeSchemaHash(schemaId, () -> {
            recomputations.incrementAndGet();
            return strictDoc.at("/components/schemas/UpdateRubrica");
        });

        assertThat(strictDoc).isEqualTo(publicDoc);
        assertThat(hashAfter).isEqualTo(hash);
        assertThat(recomputations).hasValue(0);
        server.verify();
    }

    @Test
    void fallbackToUngroupedDocumentNeverPromotesEntryToExactGroupDocument() {
        var restTemplate = new RestTemplate();
        var server = MockRestServiceServer.createServer(restTemplate);
        var docsSupport = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(docsSupport, "openApiInternalBaseUrl", "http://localhost");
        var service = new CachedOpenApiDocumentService(restTemplate, JSON, docsSupport);
        ReflectionTestUtils.setField(service, "openApiBasePath", "/v3/api-docs");

        String fallbackJson = "{\"openapi\":\"3.0.1\",\"paths\":{}}";
        server.expect(once(), requestTo("http://localhost/v3/api-docs/missing-group"))
                .andRespond(withStatus(NOT_FOUND));
        server.expect(once(), requestTo("http://localhost/v3/api-docs"))
                .andRespond(withSuccess(fallbackJson, MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo("http://localhost/v3/api-docs/missing-group"))
                .andRespond(withStatus(NOT_FOUND));

        JsonNode fallback = service.getDocumentForGroup("missing-group");
        assertThat(fallback.path("paths").isObject()).isTrue();

        assertThrows(IllegalStateException.class, () -> service.getDocumentForGroupStrict("missing-group"));
        server.verify();
    }

    @Test
    void cglibProxiedOpenApiDocsSupportPreservesExactProvenanceAndInterceptorInvocation() {
        var restTemplate = new RestTemplate();
        var server = MockRestServiceServer.createServer(restTemplate);
        var targetSupport = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(targetSupport, "openApiInternalBaseUrl", "http://localhost");

        var interceptedProvenanceCalls = new AtomicInteger();
        var proxyFactory = new ProxyFactory(targetSupport);
        proxyFactory.setProxyTargetClass(true);
        proxyFactory.addAdvice((MethodInterceptor) invocation -> {
            if ("fetchOpenApiDocumentWithProvenance".equals(invocation.getMethod().getName())) {
                interceptedProvenanceCalls.incrementAndGet();
            }
            return invocation.proceed();
        });
        OpenApiDocsSupport proxiedSupport = (OpenApiDocsSupport) proxyFactory.getProxy();

        var service = new CachedOpenApiDocumentService(restTemplate, JSON, proxiedSupport);
        ReflectionTestUtils.setField(service, "openApiBasePath", "/v3/api-docs");

        String docJson = """
                {
                  "openapi": "3.0.1",
                  "paths": {
                    "/api/ergon/rubricas/{id}": {
                      "put": { "operationId": "updateErgonRubricaFolha" }
                    }
                  },
                  "components": {
                    "schemas": {
                      "UpdateRubrica": { "type": "object", "properties": { "id": { "type": "integer" } } }
                    }
                  }
                }
                """;
        server.expect(once(), requestTo("http://localhost/v3/api-docs/api-ergon-rubricas"))
                .andRespond(withSuccess(docJson, MediaType.APPLICATION_JSON));

        JsonNode publicDoc = service.getDocumentForGroup("api-ergon-rubricas");
        String schemaId = SchemaIdBuilder.build("/api/ergon/rubricas/{id}", "put", "request", false, "id", true);
        String hash = service.getOrComputeSchemaHash(schemaId,
                () -> publicDoc.at("/components/schemas/UpdateRubrica"));

        JsonNode strictDoc = service.getDocumentForGroupStrict("api-ergon-rubricas");
        var recomputations = new AtomicInteger();
        String hashAfter = service.getOrComputeSchemaHash(schemaId, () -> {
            recomputations.incrementAndGet();
            return strictDoc.at("/components/schemas/UpdateRubrica");
        });

        assertThat(interceptedProvenanceCalls).hasValue(1);
        assertThat(strictDoc).isEqualTo(publicDoc);
        assertThat(hashAfter).isEqualTo(hash);
        assertThat(recomputations).hasValue(0);
        server.verify();
    }

    @Test
    void nonCanonicalGroupNameOrNonObjectResponseNeverPromotesToExactGroupDocument() {
        var restTemplate = new RestTemplate();
        var server = MockRestServiceServer.createServer(restTemplate);
        var docsSupport = new OpenApiDocsSupport();
        ReflectionTestUtils.setField(docsSupport, "openApiInternalBaseUrl", "http://localhost");
        var service = new CachedOpenApiDocumentService(restTemplate, JSON, docsSupport);
        ReflectionTestUtils.setField(service, "openApiBasePath", "/v3/api-docs");

        String whitespaceGroup = " api-ergon-rubricas ";
        server.expect(once(), requestTo("http://localhost/v3/api-docs/%2520api-ergon-rubricas%2520"))
                .andRespond(withSuccess("{\"openapi\":\"3.0.1\",\"paths\":{}}", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo("http://localhost/v3/api-docs/%2520api-ergon-rubricas%2520"))
                .andRespond(withStatus(NOT_FOUND));
        server.expect(once(), requestTo("http://localhost/v3/api-docs/non-object-group"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo("http://localhost/v3/api-docs/non-object-group"))
                .andRespond(withStatus(NOT_FOUND));

        JsonNode publicWhitespace = service.getDocumentForGroup(whitespaceGroup);
        assertThat(publicWhitespace.isObject()).isTrue();
        assertThrows(IllegalStateException.class, () -> service.getDocumentForGroupStrict(whitespaceGroup));

        JsonNode nonObject = service.getDocumentForGroup("non-object-group");
        assertThat(nonObject.isArray()).isTrue();
        assertThrows(IllegalStateException.class, () -> service.getDocumentForGroupStrict("non-object-group"));
        server.verify();
    }
}
