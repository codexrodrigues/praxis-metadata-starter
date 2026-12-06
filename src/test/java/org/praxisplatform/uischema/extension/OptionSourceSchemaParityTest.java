package org.praxisplatform.uischema.extension;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OptionSourceSchemaParityTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void optionSourceSchemaShouldPublishDependencyFilterMapContract() throws Exception {
        JsonNode schema = readProjectJson("docs/spec/x-ui-field.schema.json");
        JsonNode optionSource = schema.path("definitions").path("optionSource");
        JsonNode properties = optionSource.path("properties");
        JsonNode dependencyFilterMap = properties.path("dependencyFilterMap");

        assertEquals(false, optionSource.path("additionalProperties").asBoolean(true),
                "optionSource schema should stay closed to undocumented keys");
        assertTrue(properties.has("dependsOn"), "optionSource schema should expose dependsOn");
        assertTrue(properties.has("dependencyFilterMap"), "optionSource schema should expose dependencyFilterMap");
        assertTrue(properties.has("filterEndpoint"), "optionSource schema should expose canonical filterEndpoint");
        assertTrue(properties.has("byIdsEndpoint"), "optionSource schema should expose canonical byIdsEndpoint");
        assertTrue(properties.has("selectedReloadPolicy"), "optionSource schema should expose selected reload policy");
        assertTrue(properties.has("invalidSortPolicy"), "optionSource schema should expose invalid sort policy");
        assertFalse(properties.has("attributes"), "optionSource schema must not expose provider execution attributes");
        assertFalse(properties.has("hostContext"), "optionSource schema must not expose provider host context");
        assertFalse(properties.has("providerConfig"), "optionSource schema must not expose provider private config");
        assertFalse(properties.has("sql"), "optionSource schema must not expose SQL or private execution details");
        assertEquals("\\S", properties.path("dependsOn").path("items").path("pattern").asText());
        assertEquals("object", dependencyFilterMap.path("type").asText());
        assertEquals("string", dependencyFilterMap.path("additionalProperties").path("type").asText());
        assertEquals(1, dependencyFilterMap.path("additionalProperties").path("minLength").asInt());
        assertEquals("\\S", dependencyFilterMap.path("additionalProperties").path("pattern").asText());
        assertEquals("required", properties.path("selectedReloadPolicy").path("enum").get(0).asText());
        assertEquals("unsupported-with-waiver", properties.path("selectedReloadPolicy").path("enum").get(2).asText());
        assertEquals("reject", properties.path("invalidSortPolicy").path("enum").get(0).asText());
    }

    @Test
    void optionSourceSchemaShouldPublishRichFilteringContract() throws Exception {
        JsonNode schema = readProjectJson("docs/spec/x-ui-field.schema.json");
        JsonNode optionSource = schema.path("definitions").path("optionSource");
        JsonNode filtering = optionSource.path("properties").path("filtering");
        JsonNode filteringDefinition = schema.path("definitions").path("lookupFiltering");
        JsonNode filterDefinition = schema.path("definitions").path("lookupFilterDefinition");
        JsonNode sortDefinition = schema.path("definitions").path("lookupSortOption");
        JsonNode strategyDefinition = schema.path("definitions").path("lookupSearchStrategy");

        assertTrue(optionSource.path("properties").has("filtering"),
                "optionSource schema should expose filtering for entity lookups");
        assertEquals("#/definitions/lookupFiltering", filtering.path("$ref").asText());
        assertEquals("object", filteringDefinition.path("type").asText());
        assertEquals("#/definitions/lookupFilterDefinition",
                filteringDefinition.path("properties").path("availableFilters").path("items").path("$ref").asText());
        assertEquals("#/definitions/lookupSortOption",
                filteringDefinition.path("properties").path("sortOptions").path("items").path("$ref").asText());
        assertEquals("#/definitions/lookupSearchStrategy",
                filteringDefinition.path("properties").path("searchStrategies").path("items").path("$ref").asText());
        assertEquals("normalized-document",
                strategyDefinition.path("properties").path("kind").path("enum").get(2).asText());
        assertEquals("digits",
                strategyDefinition.path("properties").path("inputFormat").path("enum").get(1).asText());
        assertEquals("array", filterDefinition.path("properties").path("operators").path("type").asText());
        assertEquals("asc", sortDefinition.path("properties").path("direction").path("default").asText());
    }

    @Test
    void optionSourceSchemaShouldPublishAngularEditorPublicLookupContract() throws Exception {
        JsonNode schema = readProjectJson("docs/spec/x-ui-field.schema.json");
        JsonNode optionSourceProperties = schema.path("definitions").path("optionSource").path("properties");
        JsonNode displayProperties = schema.path("definitions").path("lookupDisplay").path("properties");
        JsonNode createProperties = schema.path("definitions").path("lookupCreate").path("properties");
        JsonNode actionProperties = schema.path("definitions").path("lookupDisplayActions").path("properties");

        assertTrue(optionSourceProperties.has("create"), "optionSource schema should expose create metadata");
        assertEquals("#/definitions/lookupCreate", optionSourceProperties.path("create").path("$ref").asText());
        assertTrue(createProperties.has("hrefTemplate"));
        assertTrue(createProperties.has("routeTemplate"));
        assertTrue(createProperties.has("openMode"));

        assertTrue(displayProperties.has("showDisabledReason"));
        assertTrue(displayProperties.has("statusLabelMap"));
        assertTrue(displayProperties.has("statusToneMap"));
        assertTrue(displayProperties.has("badgeKeys"));
        assertTrue(displayProperties.has("detailActionLabel"));
        assertTrue(displayProperties.has("quickViewActionLabel"));
        assertTrue(displayProperties.has("changeActionLabel"));
        assertTrue(displayProperties.has("copyCodeActionLabel"));
        assertTrue(displayProperties.has("copyIdActionLabel"));
        assertTrue(displayProperties.has("createActionLabel"));
        assertTrue(displayProperties.has("clearActionLabel"));
        assertEquals("#/definitions/lookupDisplayActions", displayProperties.path("actions").path("$ref").asText());
        assertTrue(actionProperties.has("showDetail"));
        assertTrue(actionProperties.has("showQuickView"));
        assertTrue(actionProperties.has("showChange"));
        assertTrue(actionProperties.has("showCopyCode"));
        assertTrue(actionProperties.has("showCopyId"));
        assertTrue(actionProperties.has("showCreate"));
        assertTrue(actionProperties.has("showClear"));

        JsonNode fieldProps = schema.path("definitions").path("lookupDisplayField").path("properties");
        assertTrue(fieldProps.path("tone").path("enum").toString().contains("muted"));
        assertTrue(fieldProps.path("toneTrue").path("enum").toString().contains("muted"));
        assertTrue(fieldProps.path("toneFalse").path("enum").toString().contains("muted"));
    }

    @Test
    void resourceEntityOptionSourceExampleShouldOnlyUseDocumentedOptionSourceKeys() throws Exception {
        JsonNode schema = readProjectJson("docs/spec/x-ui-field.schema.json");
        JsonNode example = readProjectJson("docs/spec/examples/x-ui-field-option-source-resource.valid.json");
        JsonNode documentedProperties = schema.path("definitions").path("optionSource").path("properties");
        JsonNode optionSource = example.path("optionSource");

        assertFalse(optionSource.path("dependencyFilterMap").isMissingNode(),
                "resource entity example should include dependencyFilterMap");
        assertEquals("tenant.id", optionSource.path("dependencyFilterMap").path("tenantId").asText());
        assertEquals("contains", optionSource.path("filtering").path("availableFilters").get(1).path("defaultOperator").asText());
        assertEquals("company-status", optionSource.path("filtering").path("availableFilters").get(0).path("optionsSource").asText());
        assertEquals("legalNameAsc", optionSource.path("filtering").path("defaultSort").asText());

        Iterator<String> fieldNames = optionSource.fieldNames();
        while (fieldNames.hasNext()) {
            String fieldName = fieldNames.next();
            assertTrue(documentedProperties.has(fieldName),
                    "example optionSource key should be declared in schema: " + fieldName);
        }
    }

    @Test
    void optionSourceSchemaAndExamplePublishDialogDefaultStrategyAndRichFilterContracts() throws Exception {
        JsonNode schema = readProjectJson("docs/spec/x-ui-field.schema.json");
        JsonNode example = readProjectJson("docs/spec/examples/x-ui-field-option-source-resource.valid.json");
        JsonNode optionSourceProps = schema.path("definitions").path("optionSource").path("properties");
        JsonNode dialogDef = schema.path("definitions").path("lookupDialog");
        JsonNode columnDef = schema.path("definitions").path("lookupResultColumn");
        JsonNode filteringProps = schema.path("definitions").path("lookupFiltering").path("properties");
        JsonNode filterDefProps = schema.path("definitions").path("lookupFilterDefinition").path("properties");

        assertTrue(optionSourceProps.has("dialog"), "optionSource schema should expose dialog");
        assertEquals("#/definitions/lookupDialog", optionSourceProps.path("dialog").path("$ref").asText());
        assertEquals(false, dialogDef.path("additionalProperties").asBoolean(true));
        assertEquals("#/definitions/lookupResultColumn",
                dialogDef.path("properties").path("resultColumns").path("items").path("$ref").asText());
        assertEquals(false, columnDef.path("additionalProperties").asBoolean(true));
        assertTrue(columnDef.path("properties").path("kind").path("enum").toString().contains("disabledReason"));

        assertTrue(filteringProps.has("defaultSearchStrategy"));
        assertTrue(filterDefProps.has("options"));
        assertTrue(filterDefProps.has("optionSource"));
        assertTrue(filterDefProps.has("dependsOn"));
        assertTrue(filterDefProps.has("dependencyFilterMap"));

        JsonNode optionSource = example.path("optionSource");
        assertTrue(optionSource.path("dialog").path("enabled").asBoolean());
        assertEquals("lg", optionSource.path("dialog").path("size").asText());
        assertEquals(3, optionSource.path("dialog").path("resultColumns").size());
        assertEquals("name", optionSource.path("filtering").path("defaultSearchStrategy").asText());
        assertEquals(2, optionSource.path("filtering").path("availableFilters").get(0).path("options").size());
        JsonNode refFilter = optionSource.path("filtering").path("availableFilters").get(2);
        assertEquals("reference", refFilter.path("type").asText());
        assertEquals("holding-companies", refFilter.path("optionSource").path("key").asText());
        assertEquals("tenantId", refFilter.path("dependsOn").get(0).asText());
        assertEquals("tenant.id", refFilter.path("dependencyFilterMap").path("tenantId").asText());
    }

    private JsonNode readProjectJson(String relativePath) throws Exception {
        Path path = resolveProjectFile(relativePath);
        assertTrue(Files.exists(path), relativePath + " should exist");
        return objectMapper.readTree(Files.readString(path));
    }

    private static Path resolveProjectFile(String relativePath) {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null) {
            Path direct = current.resolve(relativePath);
            if (Files.exists(direct)) {
                return direct;
            }

            Path nestedModule = current.resolve("praxis-metadata-starter").resolve(relativePath);
            if (Files.exists(nestedModule)) {
                return nestedModule;
            }

            current = current.getParent();
        }

        throw new IllegalStateException("Unable to locate project file: " + relativePath);
    }
}
