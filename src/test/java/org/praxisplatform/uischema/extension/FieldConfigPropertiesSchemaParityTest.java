package org.praxisplatform.uischema.extension;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.models.media.Schema;
import jakarta.persistence.Embeddable;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.ValidationProperties;
import org.praxisplatform.uischema.authoring.XUiFieldSchemaRegistry;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;

import java.lang.annotation.Annotation;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FieldConfigPropertiesSchemaParityTest {

    /**
     * Chaves emitidas exclusivamente no nivel raiz do schema de objeto (DTO/operacao),
     * nao em {@code properties.<campo>.x-ui}.
     */
    private static final Set<String> SCHEMA_LEVEL_KEYS = Set.of(
            FieldConfigProperties.FORM_LAYOUT.getValue(),
            FieldConfigProperties.PROGRESSION.getValue(),
            FieldConfigProperties.RELATIONSHIP_GRAPH.getValue(),
            FieldConfigProperties.SCHEDULE.getValue(),
            FieldConfigProperties.TIMELINE.getValue(),
            FieldConfigProperties.TIMELINE_LANES.getValue()
    );

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void everyFieldLevelConstantShouldExistInCanonicalSpecAndRegistry() throws Exception {
        JsonNode diskSchema = readProjectJson("docs/spec/x-ui-field.schema.json");
        JsonNode propertiesNode = diskSchema.path("properties");
        assertTrue(propertiesNode.isObject());

        Set<String> diskKeys = new LinkedHashSet<>();
        propertiesNode.fieldNames().forEachRemaining(diskKeys::add);
        Set<String> registryKeys = XUiFieldSchemaRegistry.allowedTopLevelKeys();

        assertEquals(diskKeys, registryKeys,
                "Packaged XUiFieldSchemaRegistry keys must stay identical to docs/spec/x-ui-field.schema.json");

        Set<String> missingInSpec = new LinkedHashSet<>();
        for (FieldConfigProperties prop : FieldConfigProperties.values()) {
            String key = prop.getValue();
            if (!SCHEMA_LEVEL_KEYS.contains(key) && !diskKeys.contains(key)) {
                missingInSpec.add(key);
            }
        }
        assertTrue(missingInSpec.isEmpty(),
                "Field-level FieldConfigProperties missing from x-ui-field.schema.json: " + missingInSpec);
    }

    @Test
    void resolverOutputsForTextAreaSliderAndRootBooleanToneAttributesShouldPassStrictFieldSchema() throws Exception {
        JsonSchema fieldSchema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(XUiFieldSchemaRegistry.loadSchema(objectMapper));
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);

        Schema<?> markdownTextSchema = new Schema<>().type("string");
        markdownTextSchema.setName("notesMarkdown");
        Annotation markdownUi = SampleFields.class.getDeclaredField("notesMarkdown").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(markdownTextSchema, new Annotation[]{ markdownUi }, null, false);
        Map<String, Object> markdownXui = getXui(markdownTextSchema);
        assertEquals("markdown", markdownXui.get(FieldConfigProperties.TEXT_AREA_MODE.getValue()));
        assertEquals("markdown", markdownXui.get(FieldConfigProperties.CONTENT_FORMAT.getValue()));
        assertTrue(XUiFieldSchemaRegistry.findUnknownTopLevelKeys(markdownXui).isEmpty());
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(markdownXui)).isEmpty(),
                "TEXTAREA with textAreaMode/contentFormat must pass x-ui-field.schema.json");

        Schema<?> sliderSchema = new Schema<>().type("array");
        sliderSchema.setName("percentageRange");
        Annotation sliderUi = SampleFields.class.getDeclaredField("percentageRange").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(sliderSchema, new Annotation[]{ sliderUi }, null, false);
        Map<String, Object> sliderXui = getXui(sliderSchema);
        assertEquals("on", sliderXui.get(FieldConfigProperties.VALUE_LABEL_DISPLAY.getValue()));
        assertEquals("percent", sliderXui.get(FieldConfigProperties.VALUE_LABEL_FORMAT.getValue()));
        assertTrue(XUiFieldSchemaRegistry.findUnknownTopLevelKeys(sliderXui).isEmpty());
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(sliderXui)).isEmpty(),
                "RANGE_SLIDER with valueLabelDisplay/valueLabelFormat must pass x-ui-field.schema.json");

        Schema<?> flagSchema = new Schema<>().type("boolean");
        flagSchema.setName("activeFlag");
        Annotation flagUi = SampleFields.class.getDeclaredField("activeFlag").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(flagSchema, new Annotation[]{ flagUi }, null, false);
        Map<String, Object> flagXui = getXui(flagSchema);
        assertEquals("info", flagXui.get(FieldConfigProperties.TONE.getValue()));
        assertEquals("Ativo", flagXui.get(FieldConfigProperties.LABEL_TRUE.getValue()));
        assertEquals("Inativo", flagXui.get(FieldConfigProperties.LABEL_FALSE.getValue()));
        assertEquals("success", flagXui.get(FieldConfigProperties.TONE_TRUE.getValue()));
        assertEquals("neutral", flagXui.get(FieldConfigProperties.TONE_FALSE.getValue()));
        assertEquals("check_circle", flagXui.get(FieldConfigProperties.ICON_TRUE.getValue()));
        assertEquals("cancel", flagXui.get(FieldConfigProperties.ICON_FALSE.getValue()));
        assertEquals("false", flagXui.get(FieldConfigProperties.HIDDEN_CONDITION.getValue()));
        assertEquals("badge", flagXui.get(FieldConfigProperties.VIEW_ONLY_STYLE.getValue()));
        assertTrue(XUiFieldSchemaRegistry.findUnknownTopLevelKeys(flagXui).isEmpty());
        Set<ValidationMessage> flagErrors = fieldSchema.validate(objectMapper.valueToTree(flagXui));
        assertTrue(flagErrors.isEmpty(), "Root boolean/tone x-ui attributes must validate cleanly: " + flagErrors);
    }

    @Test
    void invalidEnumValuesForNewFieldSchemaPropertiesShouldBeRejected() throws Exception {
        JsonSchema fieldSchema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(XUiFieldSchemaRegistry.loadSchema(objectMapper));

        for (Map.Entry<String, Object> invalid : List.<Map.Entry<String, Object>>of(
                Map.entry("textAreaMode", "rtf"),
                Map.entry("contentFormat", "docx"),
                Map.entry("valueLabelDisplay", "always"),
                Map.entry("tone", "rainbow"),
                Map.entry("toneTrue", "rainbow"),
                Map.entry("toneFalse", "rainbow"),
                Map.entry("order", "abc"),
                Map.entry("maxLength", "-5"),
                Map.entry("debounceTime", "fast"),
                Map.entry("mode", "invalid"),
                Map.entry("compositeIdComponents", List.of())
        )) {
            Set<ValidationMessage> errors = fieldSchema.validate(
                    objectMapper.valueToTree(Map.of("label", "Exemplo", invalid.getKey(), invalid.getValue()))
            );
            assertFalse(errors.isEmpty(),
                    () -> invalid.getKey() + "=" + invalid.getValue() + " must be rejected by x-ui-field.schema.json");
        }
    }

    @Test
    void numericStringPropertiesRangeModeAndCompositeIdOutputsPassStrictFieldSchema() {
        JsonSchema fieldSchema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(XUiFieldSchemaRegistry.loadSchema(objectMapper));

        ModelConverters converters = new ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(objectMapper));
        Schema<?> dtoSchema = converters.resolveAsResolvedSchema(
                new AnnotatedType(SampleResourceFilterDTO.class).resolveAsRef(false)
        ).schema;
        assertNotNull(dtoSchema);
        assertNotNull(dtoSchema.getProperties());

        Map<String, Object> codeXui = getXui(dtoSchema.getProperties().get("entryCode"));
        assertEquals("10", codeXui.get(FieldConfigProperties.ORDER.getValue()));
        assertEquals("300", codeXui.get(FieldConfigProperties.DEBOUNCE_TIME.getValue()));
        assertEquals("2", codeXui.get(ValidationProperties.MIN_LENGTH.getValue()));
        assertEquals("80", codeXui.get(ValidationProperties.MAX_LENGTH.getValue()));
        assertEquals("3", codeXui.get(ValidationProperties.MIN_WORDS.getValue()));
        assertEquals("10", codeXui.get(FieldConfigProperties.NUMERIC_MAX_LENGTH.getValue()));
        assertTrue(XUiFieldSchemaRegistry.findUnknownTopLevelKeys(codeXui).isEmpty());
        Set<ValidationMessage> codeErrors = fieldSchema.validate(objectMapper.valueToTree(codeXui));
        assertTrue(codeErrors.isEmpty(), "String-serialized numeric properties must pass x-ui-field.schema.json: " + codeErrors);

        Map<String, Object> rangeXui = getXui(dtoSchema.getProperties().get("scoreBetween"));
        assertEquals("range", rangeXui.get(FieldConfigProperties.MODE.getValue()));
        assertTrue(XUiFieldSchemaRegistry.findUnknownTopLevelKeys(rangeXui).isEmpty());
        Set<ValidationMessage> rangeErrors = fieldSchema.validate(objectMapper.valueToTree(rangeXui));
        assertTrue(rangeErrors.isEmpty(), "Numeric BETWEEN filter with mode=range must pass x-ui-field.schema.json: " + rangeErrors);

        Map<String, Object> compositeXui = getXui(dtoSchema.getProperties().get("entryId"));
        assertEquals(List.of("tenantId", "entrySequence"),
                compositeXui.get(FieldConfigProperties.COMPOSITE_ID_COMPONENTS.getValue()));
        assertEquals(":", compositeXui.get(FieldConfigProperties.COMPOSITE_ID_SEPARATOR.getValue()));
        assertTrue(XUiFieldSchemaRegistry.findUnknownTopLevelKeys(compositeXui).isEmpty());
        Set<ValidationMessage> compositeErrors = fieldSchema.validate(objectMapper.valueToTree(compositeXui));
        assertTrue(compositeErrors.isEmpty(), "Composite ID metadata must pass x-ui-field.schema.json: " + compositeErrors);
    }

    @Embeddable
    private static class SampleEntryId {
        private Long tenantId;
        private Long entrySequence;

        public Long getTenantId() {
            return tenantId;
        }

        public Long getEntrySequence() {
            return entrySequence;
        }
    }

    private static class SampleResourceFilterDTO {
        @UISchema(
                label = "Codigo",
                type = FieldDataType.TEXT,
                order = 10,
                debounceTime = 300,
                minLength = 2,
                maxLength = 80,
                minWords = 3,
                numericMaxLength = "10"
        )
        String entryCode;

        @UISchema(
                label = "Pontuacao",
                type = FieldDataType.NUMBER,
                controlType = FieldControlType.RANGE_SLIDER
        )
        @Filterable(operation = Filterable.FilterOperation.BETWEEN, relation = "score")
        List<Integer> scoreBetween;

        @UISchema(
                label = "Registro",
                type = FieldDataType.TEXT,
                controlType = FieldControlType.INPUT
        )
        SampleEntryId entryId;

        public String getEntryCode() {
            return entryCode;
        }

        public List<Integer> getScoreBetween() {
            return scoreBetween;
        }

        public SampleEntryId getEntryId() {
            return entryId;
        }
    }

    private static class SampleFields {
        @UISchema(
                label = "Minuta",
                type = FieldDataType.TEXT,
                controlType = FieldControlType.TEXTAREA,
                extraProperties = {
                        @ExtensionProperty(name = "textAreaMode", value = "markdown"),
                        @ExtensionProperty(name = "contentFormat", value = "markdown")
                }
        )
        String notesMarkdown;

        @UISchema(
                label = "Percentual",
                type = FieldDataType.NUMBER,
                controlType = FieldControlType.RANGE_SLIDER,
                extraProperties = {
                        @ExtensionProperty(name = "valueLabelDisplay", value = "on"),
                        @ExtensionProperty(name = "valueLabelFormat", value = "percent")
                }
        )
        List<BigDecimal> percentageRange;

        @UISchema(
                label = "Situacao",
                type = FieldDataType.BOOLEAN,
                controlType = FieldControlType.TOGGLE,
                tone = "info",
                labelTrue = "Ativo",
                labelFalse = "Inativo",
                toneTrue = "success",
                toneFalse = "neutral",
                iconTrue = "check_circle",
                iconFalse = "cancel",
                hiddenCondition = "false",
                viewOnlyStyle = "badge"
        )
        Boolean activeFlag;
    }

    private JsonNode readProjectJson(String relativePath) throws Exception {
        Path path = resolveProjectFile(relativePath);
        assertTrue(Files.exists(path), relativePath + " should exist");
        return objectMapper.readTree(Files.readString(path));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> getXui(Schema<?> property) {
        assertNotNull(property.getExtensions(), "Extensions should not be null");
        Object xui = property.getExtensions().get("x-ui");
        assertNotNull(xui, "x-ui extension should be present");
        assertTrue(xui instanceof Map, "x-ui should be a Map");
        return (Map<String, Object>) xui;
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
