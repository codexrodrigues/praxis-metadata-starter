package org.praxisplatform.uischema.rest.response;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.surface.ContextualSurfaceRead;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.Links;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RestApiResponseFieldAccessTest {

    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Test
    void omitsFieldAccessWhenNullOrEmptyAcrossAllConstructorsHelpersAndSetters() throws Exception {
        Map<String, Object> payload = Map.of("id", 101L, "fullName", "Ana Silva");

        RestApiResponse<Map<String, Object>> plainSuccess = RestApiResponse.success(payload, null);
        assertThat(plainSuccess.getFieldAccess()).isNull();
        JsonNode plainNode = objectMapper.readTree(objectMapper.writeValueAsString(plainSuccess));
        assertThat(plainNode.has("_fieldAccess")).isFalse();

        RestApiResponse<Void> failure = RestApiResponse.failure("Denied", List.of());
        assertThat(failure.getFieldAccess()).isNull();
        JsonNode failureNode = objectMapper.readTree(objectMapper.writeValueAsString(failure));
        assertThat(failureNode.has("_fieldAccess")).isFalse();

        RestApiResponse<Map<String, Object>> nullFieldAccess = RestApiResponse.success(payload, null, null);
        assertThat(nullFieldAccess.getFieldAccess()).isNull();
        assertThat(objectMapper.writeValueAsString(nullFieldAccess)).doesNotContain("_fieldAccess");

        RestApiResponse<Map<String, Object>> emptyFieldAccess = RestApiResponse.success(payload, null, Map.of());
        assertThat(emptyFieldAccess.getFieldAccess()).isNull();
        assertThat(objectMapper.writeValueAsString(emptyFieldAccess)).doesNotContain("_fieldAccess");

        RestApiResponse<Map<String, Object>> builtEmpty = RestApiResponse.<Map<String, Object>>builder()
                .status(RestApiResponseStatus.SUCCESS)
                .message("ok")
                .data(payload)
                .fieldAccess(Map.of())
                .build();
        assertThat(builtEmpty.getFieldAccess()).isNull();
        assertThat(objectMapper.writeValueAsString(builtEmpty)).doesNotContain("_fieldAccess");

        Map<String, Object> onlyNullEntries = new LinkedHashMap<>();
        onlyNullEntries.put("taxId", null);
        onlyNullEntries.put("   ", FieldAccessProjection.readOnly("ignored"));
        RestApiResponse<Map<String, Object>> blankEntries = plainSuccess.withFieldAccess(onlyNullEntries);
        assertThat(blankEntries.getFieldAccess()).isNull();
        assertThat(objectMapper.writeValueAsString(blankEntries)).doesNotContain("_fieldAccess");

        plainSuccess.setFieldAccess(new LinkedHashMap<>());
        assertThat(plainSuccess.getFieldAccess()).isNull();
        assertThat(objectMapper.writeValueAsString(plainSuccess)).doesNotContain("_fieldAccess");

        // Even if an empty mutable map bypasses setters via reflection, @JsonInclude(NON_EMPTY) must omit "_fieldAccess".
        ReflectionTestUtils.setField(plainSuccess, "fieldAccess", new LinkedHashMap<>());
        assertThat(objectMapper.writeValueAsString(plainSuccess)).doesNotContain("_fieldAccess");
    }

    @Test
    void serializesMc1RowLevelFieldAccessProjectionAndSupportsWithFieldAccessWithoutMutatingOriginal() throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", 101L);
        payload.put("fullName", "Ana Silva");
        payload.put("taxId", "***.290.510-**");

        FieldAccessProjection taxIdProjection = FieldAccessProjection.masked(
                "CPF_CNPJ_PARTIAL",
                false,
                "Personal data masked for current profile"
        );
        FieldAccessProjection salaryProjection = FieldAccessProjection.builder()
                .visible(true)
                .writable(false)
                .updatable(false)
                .masked(false)
                .forbiddenFieldUses(List.of("FILTER", "SORT"))
                .reason("Conditional read-only field")
                .build();

        Map<String, Object> fieldAccess = new LinkedHashMap<>();
        fieldAccess.put("taxId", taxIdProjection);
        fieldAccess.put("salary", salaryProjection);

        RestApiResponse<Map<String, Object>> base = RestApiResponse.success(
                payload,
                Links.of(Link.of("/api/employees/101", "self"))
        );
        RestApiResponse<Map<String, Object>> enriched = base.withFieldAccess(fieldAccess);

        assertThat(base.getFieldAccess()).isNull();
        assertThat(enriched.getFieldAccess()).containsKeys("taxId", "salary");
        assertThat(enriched.getData()).isEqualTo(payload);
        assertThat(enriched.getLinks()).isNotNull();

        String json = objectMapper.writeValueAsString(enriched);
        JsonNode root = objectMapper.readTree(json);
        assertThat(root.path("status").asText()).isEqualTo("success");
        assertThat(root.path("data").path("taxId").asText()).isEqualTo("***.290.510-**");
        assertThat(root.path("_links").path("self").path("href").asText()).isEqualTo("/api/employees/101");

        JsonNode taxIdNode = root.path("_fieldAccess").path("taxId");
        assertThat(taxIdNode.path("visible").asBoolean()).isTrue();
        assertThat(taxIdNode.path("writable").asBoolean()).isFalse();
        assertThat(taxIdNode.path("masked").asBoolean()).isTrue();
        assertThat(taxIdNode.path("maskStrategy").asText()).isEqualTo("CPF_CNPJ_PARTIAL");
        assertThat(taxIdNode.path("revealable").asBoolean()).isFalse();
        assertThat(taxIdNode.path("reason").asText()).isEqualTo("Personal data masked for current profile");
        assertThat(taxIdNode.has("creatable")).isFalse();
        assertThat(taxIdNode.has("updatable")).isFalse();
        assertThat(taxIdNode.has("forbiddenFieldUses")).isFalse();

        JsonNode salaryNode = root.path("_fieldAccess").path("salary");
        assertThat(salaryNode.path("visible").asBoolean()).isTrue();
        assertThat(salaryNode.path("writable").asBoolean()).isFalse();
        assertThat(salaryNode.path("updatable").asBoolean()).isFalse();
        assertThat(salaryNode.path("forbiddenFieldUses")).hasSize(2);
        assertThat(salaryNode.path("forbiddenFieldUses").get(0).asText()).isEqualTo("FILTER");
        assertThat(salaryNode.path("forbiddenFieldUses").get(1).asText()).isEqualTo("SORT");

        FieldAccessProjection roundTrippedTaxId = objectMapper.treeToValue(taxIdNode, FieldAccessProjection.class);
        assertThat(roundTrippedTaxId).isEqualTo(taxIdProjection);
        FieldAccessProjection roundTrippedSalary = objectMapper.treeToValue(salaryNode, FieldAccessProjection.class);
        assertThat(roundTrippedSalary).isEqualTo(salaryProjection);
    }

    @Test
    void supportsSuccessFactoryWithFieldAccessAndPreservesExistingResponseSubclasses() throws Exception {
        Map<String, Object> fieldAccess = Map.of("email", FieldAccessProjection.hidden("Hidden by policy"));
        RestApiResponse<String> response = RestApiResponse.success("ok", null, fieldAccess);
        JsonNode root = objectMapper.readTree(objectMapper.writeValueAsString(response));
        assertThat(root.path("_fieldAccess").path("email").path("visible").asBoolean()).isFalse();
        assertThat(root.path("_fieldAccess").path("email").path("writable").asBoolean()).isFalse();
        assertThat(root.path("_fieldAccess").path("email").path("reason").asText()).isEqualTo("Hidden by policy");

        RestApiErrorResponse errorSubclass = new RestApiErrorResponse();
        assertThat(errorSubclass.getFieldAccess()).isNull();
        assertThat(objectMapper.writeValueAsString(errorSubclass)).doesNotContain("_fieldAccess");

        RestApiResponseGroupByStatsResponse statsSubclass = new RestApiResponseGroupByStatsResponse();
        assertThat(statsSubclass.getFieldAccess()).isNull();
        assertThat(objectMapper.writeValueAsString(statsSubclass)).doesNotContain("_fieldAccess");
    }

    @Test
    void enforcesDefensiveCopyImmutabilityBlankProjectionNormalizationAndSixArgConstructorCompatibility() throws Exception {
        Map<String, Object> callerMap = new LinkedHashMap<>();
        callerMap.put("taxId", FieldAccessProjection.readOnly("Read-only by policy"));

        RestApiResponse<String> response = RestApiResponse.success("ok", null, callerMap);
        callerMap.put("extra", FieldAccessProjection.hidden("Mutated after construction"));
        assertThat(response.getFieldAccess()).containsOnlyKeys("taxId");
        assertThatThrownBy(() -> response.getFieldAccess().put("other", "value"))
                .isInstanceOf(UnsupportedOperationException.class);

        RestApiResponse<String> viaWith = RestApiResponse.success("ok", null).withFieldAccess(callerMap);
        callerMap.clear();
        assertThat(viaWith.getFieldAccess()).containsKeys("taxId", "extra");

        FieldAccessProjection normalizedBlank = FieldAccessProjection.builder()
                .visible(true)
                .maskStrategy("   ")
                .reason("  ")
                .forbiddenFieldUses(List.of(" ", ""))
                .build();
        assertThat(normalizedBlank.maskStrategy()).isNull();
        assertThat(normalizedBlank.reason()).isNull();
        assertThat(normalizedBlank.forbiddenFieldUses()).isNull();
        JsonNode projectionJson = objectMapper.readTree(objectMapper.writeValueAsString(normalizedBlank));
        assertThat(projectionJson.has("visible")).isTrue();
        assertThat(projectionJson.has("maskStrategy")).isFalse();
        assertThat(projectionJson.has("reason")).isFalse();
        assertThat(projectionJson.has("forbiddenFieldUses")).isFalse();

        RestApiResponse<String> legacySixArg = new RestApiResponse<>(
                RestApiResponseStatus.SUCCESS,
                "ok",
                "payload",
                null,
                null,
                LocalDateTime.of(2026, 12, 9, 10, 0, 0)
        );
        assertThat(legacySixArg.getFieldAccess()).isNull();
        assertThat(objectMapper.writeValueAsString(legacySixArg)).doesNotContain("_fieldAccess");
    }

    @Test
    void deserializesRestApiResponseWithAndWithoutFieldAccessAndPreservesBuilderDefaultTimestamp() throws Exception {
        Map<String, Object> fieldAccess = Map.of(
                "taxId", FieldAccessProjection.masked("CPF_CNPJ_PARTIAL", false, "Masked")
        );
        RestApiResponse<Map<String, Object>> original = RestApiResponse.success(
                Map.of("id", 101, "taxId", "***.290.510-**"),
                null,
                fieldAccess
        );
        assertThat(original.getTimestamp()).isNotNull();

        String withFieldAccessJson = objectMapper.writeValueAsString(original);
        RestApiResponse<?> decodedWithFieldAccess = objectMapper.readValue(withFieldAccessJson, RestApiResponse.class);
        assertThat(decodedWithFieldAccess.getStatus()).isEqualTo(RestApiResponseStatus.SUCCESS);
        assertThat(decodedWithFieldAccess.getFieldAccess()).containsKey("taxId");

        String withoutFieldAccessJson = objectMapper.writeValueAsString(RestApiResponse.success(Map.of("id", 101), null));
        RestApiResponse<?> decodedWithoutFieldAccess = objectMapper.readValue(withoutFieldAccessJson, RestApiResponse.class);
        assertThat(decodedWithoutFieldAccess.getStatus()).isEqualTo(RestApiResponseStatus.SUCCESS);
        assertThat(decodedWithoutFieldAccess.getFieldAccess()).isNull();
    }

    @Test
    void contextualSurfaceReadSupportsTopLevelMc1FieldAccessWithoutPollutingData() throws Exception {
        Map<String, Object> summaryData = new LinkedHashMap<>();
        summaryData.put("id", 101L);
        summaryData.put("fullName", "Ana Silva");
        summaryData.put("taxId", "***.290.510-**");

        ContextualSurfaceRead base = new ContextualSurfaceRead("detail", "pub-1", summaryData, null);
        assertThat(base.fieldAccess()).isNull();
        assertThat(objectMapper.writeValueAsString(base)).doesNotContain("_fieldAccess");

        ContextualSurfaceRead empty = base.withFieldAccess(Map.of());
        assertThat(empty.fieldAccess()).isNull();
        assertThat(objectMapper.writeValueAsString(empty)).doesNotContain("_fieldAccess");

        Map<String, Object> onlyInvalidEntries = new LinkedHashMap<>();
        onlyInvalidEntries.put(" ", FieldAccessProjection.readOnly("ignored"));
        onlyInvalidEntries.put("taxId", null);
        assertThat(base.withFieldAccess(onlyInvalidEntries).fieldAccess()).isNull();

        Map<String, Object> callerMap = new LinkedHashMap<>();
        callerMap.put("taxId", FieldAccessProjection.masked("CPF_CNPJ_PARTIAL", false, "Masked"));
        ContextualSurfaceRead enriched = base.withFieldAccess(callerMap);
        callerMap.put("extra", FieldAccessProjection.hidden("Mutated after call"));

        assertThat(enriched.fieldAccess()).containsOnlyKeys("taxId");
        assertThatThrownBy(() -> enriched.fieldAccess().put("other", "value"))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(enriched.data()).doesNotContainKey("_fieldAccess");

        String json = objectMapper.writeValueAsString(enriched);
        JsonNode root = objectMapper.readTree(json);
        assertThat(root.path("data").has("_fieldAccess")).isFalse();
        assertThat(root.path("_fieldAccess").path("taxId").path("masked").asBoolean()).isTrue();
        assertThat(root.path("_fieldAccess").path("taxId").path("maskStrategy").asText()).isEqualTo("CPF_CNPJ_PARTIAL");

        ContextualSurfaceRead decoded = objectMapper.readValue(json, ContextualSurfaceRead.class);
        assertThat(decoded.surfaceId()).isEqualTo("detail");
        assertThat(decoded.data()).doesNotContainKey("_fieldAccess");
        assertThat(decoded.fieldAccess()).containsOnlyKeys("taxId");
    }
}
