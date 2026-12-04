package org.praxisplatform.uischema.extension;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.DateGranularity;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.authoring.XUiFieldSchemaRegistry;
import org.praxisplatform.uischema.extension.annotation.UISchema;

import java.lang.annotation.Annotation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DateGranularitySchemaContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void fieldSchemaAndEnumShouldStayAlignedWithDateGranularity() throws Exception {
        JsonNode schemaRoot = readProjectJson("docs/spec/x-ui-field.schema.json");
        JsonNode defaultGranularityNode = schemaRoot.path("properties").path("defaultGranularity");

        assertEquals("string", defaultGranularityNode.path("type").asText());
        assertTrue(defaultGranularityNode.path("enum").isArray());

        Set<String> schemaValues = new LinkedHashSet<>();
        defaultGranularityNode.path("enum").forEach(node -> schemaValues.add(node.asText()));

        Set<String> javaExplicitValues = new LinkedHashSet<>();
        for (DateGranularity value : DateGranularity.values()) {
            if (value.isExplicit()) {
                javaExplicitValues.add(value.getValue());
            }
        }

        assertEquals(javaExplicitValues, schemaValues,
                "docs/spec/x-ui-field.schema.json defaultGranularity enum must stay aligned with DateGranularity");
        assertEquals("defaultGranularity", FieldConfigProperties.DEFAULT_GRANULARITY.getValue());
        assertEquals(FieldConfigProperties.DEFAULT_GRANULARITY, FieldConfigProperties.fromValue("defaultGranularity"));
        assertEquals(java.util.Optional.of(DateGranularity.MONTH), DateGranularity.fromWireValue("month"));
        assertEquals(java.util.Optional.of(DateGranularity.YEAR), DateGranularity.fromWireValue(" YEAR "));
        assertTrue(DateGranularity.fromWireValue("quarter").isEmpty());
    }

    @Test
    void fieldSchemaShouldAcceptValidAndRejectInvalidDateGranularityExamples() throws Exception {
        JsonSchema fieldSchema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(readProjectJson("docs/spec/x-ui-field.schema.json"));

        JsonNode validExample = readProjectJson("docs/spec/examples/x-ui-field-date-granularity.valid.json");
        Set<ValidationMessage> validErrors = fieldSchema.validate(validExample);
        assertTrue(validErrors.isEmpty(), () -> "Expected valid example to pass, got: " + validErrors);

        JsonNode invalidExample = readProjectJson("docs/spec/examples/x-ui-field-date-granularity.invalid.json");
        Set<ValidationMessage> invalidErrors = fieldSchema.validate(invalidExample);
        assertFalse(invalidErrors.isEmpty(), "Expected invalid defaultGranularity='quarter' to fail schema validation");
    }

    @Test
    void resolverShouldMaterializeTypedDefaultGranularityPreserveAutoOmissionAndHonorExtraOverride() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);
        JsonSchema fieldSchema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(XUiFieldSchemaRegistry.loadSchema(objectMapper));

        Schema<?> rangeSchema = new Schema<>().type("array");
        rangeSchema.setName("accountingPeriodBetween");
        Annotation rangeUi = GranularityDummy.class.getDeclaredField("accountingPeriodBetween").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(rangeSchema, new Annotation[]{ rangeUi }, null, false);
        Map<String, Object> rangeXui = getXui(rangeSchema);
        assertEquals("dateRange", rangeXui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
        assertEquals("month", rangeXui.get(FieldConfigProperties.DEFAULT_GRANULARITY.getValue()));
        Set<ValidationMessage> rangeErrors = fieldSchema.validate(objectMapper.valueToTree(rangeXui));
        assertTrue(rangeErrors.isEmpty(), () -> "Resolved x-ui must satisfy schema: " + rangeErrors);

        Schema<?> inlineDateSchema = new Schema<>().type("string").format("date");
        inlineDateSchema.setName("fiscalYear");
        Annotation inlineDateUi = GranularityDummy.class.getDeclaredField("fiscalYear").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(inlineDateSchema, new Annotation[]{ inlineDateUi }, null, false);
        Map<String, Object> inlineDateXui = getXui(inlineDateSchema);
        assertEquals("inlineDate", inlineDateXui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
        assertEquals("year", inlineDateXui.get(FieldConfigProperties.DEFAULT_GRANULARITY.getValue()));
        Set<ValidationMessage> inlineErrors = fieldSchema.validate(objectMapper.valueToTree(inlineDateXui));
        assertTrue(inlineErrors.isEmpty(), () -> "Resolved x-ui must satisfy schema: " + inlineErrors);

        Schema<?> autoSchema = new Schema<>().type("array");
        autoSchema.setName("regularRange");
        Annotation autoUi = GranularityDummy.class.getDeclaredField("regularRange").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(autoSchema, new Annotation[]{ autoUi }, null, false);
        Map<String, Object> autoXui = getXui(autoSchema);
        assertFalse(autoXui.containsKey(FieldConfigProperties.DEFAULT_GRANULARITY.getValue()),
                "AUTO defaultGranularity must not emit x-ui.defaultGranularity");

        Schema<?> overrideSchema = new Schema<>().type("array");
        overrideSchema.setName("overriddenPeriod");
        Annotation overrideUi = GranularityDummy.class.getDeclaredField("overriddenPeriod").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(overrideSchema, new Annotation[]{ overrideUi }, null, false);
        Map<String, Object> overrideXui = getXui(overrideSchema);
        assertEquals("year", overrideXui.get(FieldConfigProperties.DEFAULT_GRANULARITY.getValue()),
                "extraProperties must retain Stage 5 precedence over typed attribute");

        Schema<?> datePickerSchema = new Schema<>().type("string").format("date");
        datePickerSchema.setName("competenceDatePicker");
        Annotation datePickerUi = GranularityDummy.class.getDeclaredField("competenceDatePicker").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(datePickerSchema, new Annotation[]{ datePickerUi }, null, false);
        Map<String, Object> datePickerXui = getXui(datePickerSchema);
        assertEquals("date", datePickerXui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
        assertEquals("month", datePickerXui.get(FieldConfigProperties.DEFAULT_GRANULARITY.getValue()));
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(datePickerXui)).isEmpty());

        Schema<?> inlineRangeSchema = new Schema<>().type("array");
        inlineRangeSchema.setName("inlinePeriodRange");
        Annotation inlineRangeUi = GranularityDummy.class.getDeclaredField("inlinePeriodRange").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(inlineRangeSchema, new Annotation[]{ inlineRangeUi }, null, false);
        Map<String, Object> inlineRangeXui = getXui(inlineRangeSchema);
        assertEquals("inlineDateRange", inlineRangeXui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
        assertEquals("month", inlineRangeXui.get(FieldConfigProperties.DEFAULT_GRANULARITY.getValue()));
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(inlineRangeXui)).isEmpty());

        Schema<?> normalizedExtraSchema = new Schema<>().type("array");
        normalizedExtraSchema.setName("extraWhitespaceCase");
        Annotation extraWhitespaceUi = GranularityDummy.class.getDeclaredField("extraWhitespaceCase").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(normalizedExtraSchema, new Annotation[]{ extraWhitespaceUi }, null, false);
        Map<String, Object> normalizedExtraXui = getXui(normalizedExtraSchema);
        assertEquals("month", normalizedExtraXui.get(FieldConfigProperties.DEFAULT_GRANULARITY.getValue()),
                "extraProperties defaultGranularity must be canonicalized to lowercase trimmed value");
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(normalizedExtraXui)).isEmpty());

        Schema<?> invalidExtraSchema = new Schema<>().type("array");
        invalidExtraSchema.setName("invalidExtraGranularity");
        Annotation invalidExtraUi = GranularityDummy.class.getDeclaredField("invalidExtraGranularity").getAnnotation(UISchema.class);
        assertThrows(IllegalArgumentException.class, () ->
                resolver.applyBeanValidatorAnnotations(invalidExtraSchema, new Annotation[]{ invalidExtraUi }, null, false));
    }

    @Test
    void xuiFieldSchemaRegistryShouldLoadPackagedSpecAndDetectUnknownTopLevelKeys() throws Exception {
        JsonNode diskSchema = readProjectJson("docs/spec/x-ui-field.schema.json");
        JsonNode classpathSchema = XUiFieldSchemaRegistry.loadSchema(objectMapper);

        assertEquals(diskSchema, classpathSchema,
                "Packaged classpath schema must stay identical to docs/spec/x-ui-field.schema.json");
        assertTrue(XUiFieldSchemaRegistry.allowedTopLevelKeys().contains("defaultGranularity"));
        assertTrue(XUiFieldSchemaRegistry.isAllowedTopLevelKey("defaultGranularity"));
        assertTrue(XUiFieldSchemaRegistry.isAllowedTopLevelKey("custom.tenantSection"));
        assertFalse(XUiFieldSchemaRegistry.isAllowedTopLevelKey("custom."));
        assertFalse(XUiFieldSchemaRegistry.isAllowedTopLevelKey("unknownNonContractKey"));

        List<String> unknown = XUiFieldSchemaRegistry.findUnknownTopLevelKeys(Map.of(
                "label", "Periodo",
                "defaultGranularity", "month",
                "custom.badgeTone", "info",
                "fooBarBaz", "x",
                "legacyShortcut", "y"
        ));
        assertEquals(List.of("fooBarBaz", "legacyShortcut"), unknown);
    }

    private static class GranularityDummy {
        @UISchema(
                label = "Periodo contabil",
                type = FieldDataType.DATE,
                controlType = FieldControlType.DATE_RANGE,
                defaultGranularity = DateGranularity.MONTH
        )
        List<LocalDate> accountingPeriodBetween;

        @UISchema(
                label = "Exercicio fiscal",
                type = FieldDataType.DATE,
                controlType = FieldControlType.INLINE_DATE,
                defaultGranularity = DateGranularity.YEAR
        )
        LocalDate fiscalYear;

        @UISchema(
                label = "Intervalo padrao",
                type = FieldDataType.DATE,
                controlType = FieldControlType.DATE_RANGE
        )
        List<LocalDate> regularRange;

        @UISchema(
                label = "Periodo sobrescrito",
                type = FieldDataType.DATE,
                controlType = FieldControlType.DATE_RANGE,
                defaultGranularity = DateGranularity.MONTH,
                extraProperties = @ExtensionProperty(name = "defaultGranularity", value = "year")
        )
        List<LocalDate> overriddenPeriod;

        @UISchema(
                label = "Competencia unica",
                type = FieldDataType.DATE,
                controlType = FieldControlType.DATE_PICKER,
                defaultGranularity = DateGranularity.MONTH
        )
        LocalDate competenceDatePicker;

        @UISchema(
                label = "Faixa inline mensal",
                type = FieldDataType.DATE,
                controlType = FieldControlType.INLINE_DATE_RANGE,
                defaultGranularity = DateGranularity.MONTH
        )
        List<LocalDate> inlinePeriodRange;

        @UISchema(
                label = "Extra nao normalizado",
                type = FieldDataType.DATE,
                controlType = FieldControlType.DATE_RANGE,
                extraProperties = @ExtensionProperty(name = "defaultGranularity", value = " MONTH ")
        )
        List<LocalDate> extraWhitespaceCase;

        @UISchema(
                label = "Extra invalido",
                type = FieldDataType.DATE,
                controlType = FieldControlType.DATE_RANGE,
                extraProperties = @ExtensionProperty(name = "defaultGranularity", value = "quarter")
        )
        List<LocalDate> invalidExtraGranularity;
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
