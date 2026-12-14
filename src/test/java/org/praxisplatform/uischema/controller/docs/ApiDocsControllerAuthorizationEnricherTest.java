package org.praxisplatform.uischema.controller.docs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.capability.OpenApiCanonicalCapabilityResolver;
import org.praxisplatform.uischema.openapi.OpenApiCanonicalOperationResolver;
import org.praxisplatform.uischema.schema.FilteredSchemaAuthorizationEnricher;
import org.praxisplatform.uischema.schema.FilteredSchemaReferenceResolver;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

class ApiDocsControllerAuthorizationEnricherTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private ApiDocsController controller;
    private TestOpenApiDocumentService openApiDocumentService;
    private AtomicReference<String> policyDigestRef;
    private AtomicReference<String> callerRoleRef;

    @BeforeEach
    void setUp() {
        controller = new ApiDocsController();
        OpenApiDocsSupport openApiDocsSupport = new OpenApiDocsSupport();
        openApiDocumentService = new TestOpenApiDocumentService(openApiDocsSupport);
        policyDigestRef = new AtomicReference<>("sha256:policy-v1");
        callerRoleRef = new AtomicReference<>("ROLE_READER");

        ReflectionTestUtils.setField(controller, "objectMapper", mapper);
        ReflectionTestUtils.setField(controller, "openApiDocsSupport", openApiDocsSupport);
        ReflectionTestUtils.setField(controller, "openApiDocumentService", openApiDocumentService);
        ReflectionTestUtils.setField(
                controller,
                "canonicalOperationResolver",
                new OpenApiCanonicalOperationResolver(openApiDocumentService, null)
        );
        ReflectionTestUtils.setField(
                controller,
                "schemaReferenceResolver",
                new FilteredSchemaReferenceResolver()
        );
        ReflectionTestUtils.setField(
                controller,
                "canonicalCapabilityResolver",
                new OpenApiCanonicalCapabilityResolver(openApiDocumentService)
        );

        openApiDocumentService.putDocument("api-human-resources-funcionarios", buildDocument());
    }

    @SuppressWarnings("unchecked")
    private FilteredSchemaAuthorizationEnricher testEnricher() {
        return (schemaMap, resourceKey, canonicalPath, operation, schemaType) -> {
            Map<String, Object> properties = (Map<String, Object>) schemaMap.get("properties");
            if (properties != null && properties.get("taxId") instanceof Map<?, ?> rawTaxId) {
                Map<String, Object> taxId = (Map<String, Object>) rawTaxId;
                Map<String, Object> xUi = taxId.get("x-ui") instanceof Map<?, ?> existing
                        ? new LinkedHashMap<>((Map<String, Object>) existing)
                        : new LinkedHashMap<>();
                Map<String, Object> fieldAccess = new LinkedHashMap<>();
                fieldAccess.put("visible", true);
                fieldAccess.put("writable", false);
                fieldAccess.put("masked", false);
                fieldAccess.put("forbiddenFieldUses", List.of("FILTER", "SORT"));
                xUi.put("fieldAccess", fieldAccess);
                taxId.put("x-ui", xUi);
            }
            return policyDigestRef.get() + "|" + callerRoleRef.get();
        };
    }

    private JsonNode buildDocument() {
        ObjectNode root = mapper.createObjectNode();
        ObjectNode paths = root.putObject("paths");
        ObjectNode op = paths
                .putObject("/api/human-resources/funcionarios/all")
                .putObject("get");
        op.putObject("x-ui").put("responseSchema", "EmployeeDTO");
        op.putObject("responses")
                .putObject("200")
                .putObject("content")
                .putObject("application/json")
                .putObject("schema");

        ObjectNode schemas = root.putObject("components").putObject("schemas");
        ObjectNode emp = schemas.putObject("EmployeeDTO");
        emp.put("type", "object");
        ObjectNode props = emp.putObject("properties");
        props.putObject("taxId").put("type", "string");
        return root;
    }

    @Test
    @SuppressWarnings("unchecked")
    void projectsResourceLevelFieldAccessAndRotatesEtagAndSchemaHashOnPolicyOrCallerChange() {
        String path = "/api/human-resources/funcionarios/all";
        ResponseEntity<Map<String, Object>> baseline = controller.getFilteredSchema(
                path, "get", false, "response", null, null, Locale.ENGLISH);
        String baselineEtag = baseline.getHeaders().getETag();
        String baselineHash = baseline.getHeaders().getFirst("X-Schema-Hash");
        assertNotNull(baselineEtag);
        assertNotNull(baselineHash);

        ReflectionTestUtils.setField(controller, "filteredSchemaAuthorizationEnricher", testEnricher());

        ResponseEntity<Map<String, Object>> r1 = controller.getFilteredSchema(
                path, "get", false, "response", null, null, Locale.ENGLISH);
        assertEquals(200, r1.getStatusCode().value());
        String etag1 = r1.getHeaders().getETag();
        String hash1 = r1.getHeaders().getFirst("X-Schema-Hash");
        assertNotNull(etag1);
        assertNotNull(hash1);
        assertNotEquals(baselineEtag, etag1);
        assertNotEquals(baselineHash, hash1);
        assertTrue(r1.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL).contains("private"));
        assertTrue(r1.getHeaders().getVary().contains("Authorization"));
        assertTrue(r1.getHeaders().getVary().contains("Cookie"));
        assertTrue(r1.getHeaders().getVary().contains("Accept-Language"));

        Map<String, Object> props = (Map<String, Object>) r1.getBody().get("properties");
        Map<String, Object> taxId = (Map<String, Object>) props.get("taxId");
        Map<String, Object> xUi = (Map<String, Object>) taxId.get("x-ui");
        Map<String, Object> fieldAccess = (Map<String, Object>) xUi.get("fieldAccess");
        assertEquals(List.of("FILTER", "SORT"), fieldAccess.get("forbiddenFieldUses"));
        assertEquals(Boolean.FALSE, fieldAccess.get("writable"));

        // Matching If-None-Match yields 304 with private cache and Vary: Authorization
        ResponseEntity<Map<String, Object>> notModified = controller.getFilteredSchema(
                path, "get", false, "response", etag1, null, Locale.ENGLISH);
        assertEquals(304, notModified.getStatusCode().value());
        assertEquals(etag1, notModified.getHeaders().getETag());
        assertEquals(hash1, notModified.getHeaders().getFirst("X-Schema-Hash"));
        assertTrue(notModified.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL).contains("private"));
        assertTrue(notModified.getHeaders().getVary().contains("Authorization"));
        assertTrue(notModified.getHeaders().getVary().contains("Cookie"));
        assertTrue(notModified.getHeaders().getVary().contains("Accept-Language"));

        // Rotating policySetDigest invalidates ETag & X-Schema-Hash (no stale 304)
        policyDigestRef.set("sha256:policy-v2");
        ResponseEntity<Map<String, Object>> rotatedPolicy = controller.getFilteredSchema(
                path, "get", false, "response", etag1, null, Locale.ENGLISH);
        assertEquals(200, rotatedPolicy.getStatusCode().value());
        String etag2 = rotatedPolicy.getHeaders().getETag();
        assertNotEquals(etag1, etag2);
        assertNotEquals(hash1, rotatedPolicy.getHeaders().getFirst("X-Schema-Hash"));

        // Changing caller context also invalidates ETag & X-Schema-Hash
        callerRoleRef.set("ROLE_AUDITOR");
        ResponseEntity<Map<String, Object>> rotatedCaller = controller.getFilteredSchema(
                path, "get", false, "response", etag2, null, Locale.ENGLISH);
        assertEquals(200, rotatedCaller.getStatusCode().value());
        assertNotEquals(etag2, rotatedCaller.getHeaders().getETag());

        // Even when an enricher returns an empty fingerprint for a caller, Vary keeps Authorization and Cookie consistent
        ReflectionTestUtils.setField(controller, "filteredSchemaAuthorizationEnricher",
                (FilteredSchemaAuthorizationEnricher) (schemaMap, resourceKey, canonicalPath, operation, schemaType) -> "");
        ResponseEntity<Map<String, Object>> emptyFp = controller.getFilteredSchema(
                path, "get", false, "response", null, null, Locale.ENGLISH);
        assertEquals(200, emptyFp.getStatusCode().value());
        assertTrue(emptyFp.getHeaders().getVary().contains("Authorization"));
        assertTrue(emptyFp.getHeaders().getVary().contains("Cookie"));
    }
}
