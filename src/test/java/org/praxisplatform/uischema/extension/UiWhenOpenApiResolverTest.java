package org.praxisplatform.uischema.extension;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.core.converter.ResolvedSchema;
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.ConditionMatch;
import org.praxisplatform.uischema.annotation.ConditionOperator;
import org.praxisplatform.uischema.annotation.UiCondition;
import org.praxisplatform.uischema.annotation.UiConditionEffect;
import org.praxisplatform.uischema.annotation.UiWhen;
import org.praxisplatform.uischema.annotation.UiWhens;
import org.praxisplatform.uischema.authoring.XUiFieldSchemaRegistry;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.hash.SchemaHashUtil;

import java.lang.annotation.Annotation;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static java.lang.annotation.ElementType.ANNOTATION_TYPE;
import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiWhenOpenApiResolverTest {

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @UiWhen(
            effects = {UiConditionEffect.DISPLAY, UiConditionEffect.REQUIRED},
            field = "workerType",
            values = "CONTRACTOR"
    )
    @interface OnlyForContractor {
    }

    @Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @OnlyForContractor
    @UiWhen(
            effects = UiConditionEffect.DISPLAY,
            field = "regionCode",
            values = {"BR", "PT"}
    )
    @interface OnlyForIberianContractor {
    }

    private static class OperatorCoverageFixture {
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "status", values = "ACTIVE")
        String autoSingle;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "status", values = {"ACTIVE", "PENDING"})
        String autoMulti;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "discountAmount", operator = ConditionOperator.GREATER_THAN, valueField = "maxDiscount")
        String peerFieldComparison;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "flag", operator = ConditionOperator.NOT_EQUALS, bool = false)
        String notEqualsBoolFalse;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "code", operator = ConditionOperator.NOT_IN, values = {"X", "Y"})
        String notInSet;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "enabled", operator = ConditionOperator.TRUTHY)
        String truthyOp;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "archived", operator = ConditionOperator.FALSY)
        String falsyOp;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "terminatedAt", operator = ConditionOperator.IS_NULL)
        String isNullOp;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "terminatedAt", operator = ConditionOperator.IS_NOT_NULL)
        String isNotNullOp;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "notes", operator = ConditionOperator.IS_BLANK)
        String isBlankOp;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "notes", operator = ConditionOperator.IS_NOT_BLANK)
        String isNotBlankOp;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "rate", operator = ConditionOperator.GREATER_THAN_OR_EQUALS, decimal = 1000.0)
        String decimalIntegerCoercion;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "rate", operator = ConditionOperator.LESS_THAN, decimal = 12.5)
        String decimalFraction;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "attempts", operator = ConditionOperator.LESS_THAN_OR_EQUALS, number = 3)
        String integerComparison;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "tagIds", operator = ConditionOperator.CONTAINS, number = 42)
        String collectionContainsNumber;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "email", operator = ConditionOperator.NOT_CONTAINS, values = "@test.")
        String stringNotContains;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "costCenter", operator = ConditionOperator.STARTS_WITH, values = "CC-")
        String startsWithOp;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "email", operator = ConditionOperator.ENDS_WITH, values = ".org")
        String endsWithOp;

        @UiWhen(
                effects = {UiConditionEffect.DISPLAY, UiConditionEffect.REQUIRED},
                match = ConditionMatch.ANY,
                negate = true,
                conditions = {
                        @UiCondition(field = "discountPercent", operator = ConditionOperator.GREATER_THAN, decimal = 15.0),
                        @UiCondition(field = "overrideReasonCode", operator = ConditionOperator.IN, values = {"PROMO", "MANUAL"})
                }
        )
        String compoundNegatedOr;
    }

    private static class StereotypeAndOrderFixture {
        @OnlyForContractor
        @UISchema(
                label = "CNPJ da contratada",
                controlType = FieldControlType.CPF_CNPJ_INPUT,
                icon = "business",
                group = "Contratacao",
                order = 40,
                colSpan = 6
        )
        String vendorTaxId;

        @UISchema(
                label = "CNPJ da contratada",
                controlType = FieldControlType.CPF_CNPJ_INPUT,
                icon = "business",
                group = "Contratacao",
                order = 40,
                colSpan = 6,
                conditionalDisplay = "{\"===\":[{\"var\":\"workerType\"},\"CONTRACTOR\"]}",
                conditionalRequired = "{\"===\":[{\"var\":\"workerType\"},\"CONTRACTOR\"]}"
        )
        String vendorTaxIdLegacy;

        @OnlyForIberianContractor
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "approved", operator = ConditionOperator.EQUALS, bool = true)
        @UiWhen(effects = UiConditionEffect.READ_ONLY, field = "contractStatus", values = {"LOCKED", "CANCELLED"})
        String stackedWithStereotype;

        @UiWhen(effects = UiConditionEffect.READ_ONLY, field = "firstGate", operator = ConditionOperator.TRUTHY)
        @UiWhen(effects = UiConditionEffect.READ_ONLY, field = "secondGate", operator = ConditionOperator.FALSY)
        String repeatedForwardOrder;
    }

    record WorkforceRecordDTO(
            @io.swagger.v3.oas.annotations.media.Schema(description = "Tipo de vinculo contratual do colaborador.")
            @UISchema(label = "Tipo de vinculo", controlType = FieldControlType.SELECT)
            String workerType,

            @io.swagger.v3.oas.annotations.media.Schema(description = "Documento fiscal da empresa prestadora.")
            @OnlyForContractor
            @UiWhen(effects = UiConditionEffect.READ_ONLY, field = "workerType", values = "FROZEN")
            @UISchema(label = "Documento da contratada")
            String vendorTaxId,

            @io.swagger.v3.oas.annotations.media.Schema(description = "Observacoes financeiras bloqueadas quando tipo for congelado.")
            @UiWhen(effects = UiConditionEffect.READ_ONLY, field = "workerType", values = "FROZEN")
            @UISchema(label = "Observacoes")
            String billingNotes
    ) {
    }

    public static class PlainNeutralDto {
        @io.swagger.v3.oas.annotations.media.Schema(description = "Nome completo do item de catalogo.")
        @UISchema(label = "Nome", controlType = FieldControlType.INPUT)
        public String name;
    }

    private static class LegacyConflictFixture {
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "status", values = "OPEN")
        @UISchema(conditionalDisplay = "{\"===\":[{\"var\":\"status\"},\"OPEN\"]}")
        String conflictingDisplay;
    }

    private static class ExtraPropertyConflictFixture {
        @UiWhen(effects = UiConditionEffect.REQUIRED, field = "status", values = "OPEN")
        @UISchema(extraProperties = @ExtensionProperty(name = "validation.conditionalRequired", value = "{\"===\":[{\"var\":\"status\"},\"OPEN\"]}"))
        String conflictingDottedRequired;
    }

    private static class OrthogonalCoexistenceFixture {
        @UiWhen(effects = UiConditionEffect.READ_ONLY, field = "status", values = "LOCKED")
        @UISchema(
                label = "Justificativa",
                conditionalDisplay = "{\"==\":[{\"var\":\"mode\"},\"MANUAL\"]}"
        )
        String orthogonalField;
    }

    private static class InvalidExtraReadOnlyFixture {
        @UISchema(extraProperties = @ExtensionProperty(name = "conditionalReadOnly", value = "not-json"))
        String invalidExtraReadOnly;
    }

    private static class NonFiniteDecimalFixture {
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "amount", operator = ConditionOperator.GREATER_THAN, decimal = Double.NaN)
        String nanField;
    }

    private static class MalformedPathFixture {
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "status.", values = "OPEN")
        String trailingDot;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "address..country", values = "BR")
        String doubleDot;

        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "status", valueField = "bad field")
        String whitespaceValueField;
    }

    @Test
    void resolverCompilesAllOperatorsAndNormalizesDecimalsWithoutScientificNotation() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);
        JsonSchema projectSpec = loadProjectSchema();
        JsonSchema classpathSpec = loadClasspathSchema();

        assertEquals(
                Map.of("===", List.of(Map.of("var", "status"), "ACTIVE")),
                resolveDisplay(resolver, "autoSingle", projectSpec, classpathSpec)
        );
        assertEquals(
                Map.of("in", List.of(Map.of("var", "status"), List.of("ACTIVE", "PENDING"))),
                resolveDisplay(resolver, "autoMulti", projectSpec, classpathSpec)
        );
        assertEquals(
                Map.of(">", List.of(Map.of("var", "discountAmount"), Map.of("var", "maxDiscount"))),
                resolveDisplay(resolver, "peerFieldComparison", projectSpec, classpathSpec)
        );
        assertEquals(
                Map.of("!==", List.of(Map.of("var", "flag"), false)),
                resolveDisplay(resolver, "notEqualsBoolFalse", projectSpec, classpathSpec)
        );
        assertEquals(
                Map.of("!", List.of(Map.of("in", List.of(Map.of("var", "code"), List.of("X", "Y"))))),
                resolveDisplay(resolver, "notInSet", projectSpec, classpathSpec)
        );
        assertEquals(
                Map.of("!!", List.of(Map.of("var", "enabled"))),
                resolveDisplay(resolver, "truthyOp", projectSpec, classpathSpec)
        );
        assertEquals(
                Map.of("!", List.of(Map.of("var", "archived"))),
                resolveDisplay(resolver, "falsyOp", projectSpec, classpathSpec)
        );

        Map<?, ?> isNull = (Map<?, ?>) resolveDisplay(resolver, "isNullOp", projectSpec, classpathSpec);
        assertTrue(isNull.containsKey("=="));
        assertNull(((List<?>) isNull.get("==")).get(1));

        Map<?, ?> isNotNull = (Map<?, ?>) resolveDisplay(resolver, "isNotNullOp", projectSpec, classpathSpec);
        assertTrue(isNotNull.containsKey("!="));
        assertNull(((List<?>) isNotNull.get("!=")).get(1));

        assertEquals(
                Map.of("isBlank", List.of(Map.of("var", "notes"))),
                resolveDisplay(resolver, "isBlankOp", projectSpec, classpathSpec)
        );
        assertEquals(
                Map.of("!", List.of(Map.of("isBlank", List.of(Map.of("var", "notes"))))),
                resolveDisplay(resolver, "isNotBlankOp", projectSpec, classpathSpec)
        );

        Map<String, Object> intCoerced = resolveDisplay(resolver, "decimalIntegerCoercion", projectSpec, classpathSpec);
        Object coercedNumber = ((List<?>) intCoerced.get(">=")).get(1);
        assertTrue(coercedNumber instanceof Long);
        assertEquals(1000L, coercedNumber);
        assertEquals("{\"var\":\"rate\"}", objectMapper.writeValueAsString(((List<?>) intCoerced.get(">=")).get(0)));
        assertFalse(objectMapper.writeValueAsString(intCoerced).contains("E"));

        Map<String, Object> frac = resolveDisplay(resolver, "decimalFraction", projectSpec, classpathSpec);
        assertEquals(new BigDecimal("12.5"), ((List<?>) frac.get("<")).get(1));

        assertEquals(
                Map.of("<=", List.of(Map.of("var", "attempts"), 3L)),
                resolveDisplay(resolver, "integerComparison", projectSpec, classpathSpec)
        );
        assertEquals(
                Map.of("contains", List.of(Map.of("var", "tagIds"), 42L)),
                resolveDisplay(resolver, "collectionContainsNumber", projectSpec, classpathSpec)
        );
        assertEquals(
                Map.of("!", List.of(Map.of("contains", List.of(Map.of("var", "email"), "@test.")))),
                resolveDisplay(resolver, "stringNotContains", projectSpec, classpathSpec)
        );
        assertEquals(
                Map.of("startsWith", List.of(Map.of("var", "costCenter"), "CC-")),
                resolveDisplay(resolver, "startsWithOp", projectSpec, classpathSpec)
        );
        assertEquals(
                Map.of("endsWith", List.of(Map.of("var", "email"), ".org")),
                resolveDisplay(resolver, "endsWithOp", projectSpec, classpathSpec)
        );

        Map<String, Object> compound = resolveDisplay(resolver, "compoundNegatedOr", projectSpec, classpathSpec);
        assertEquals(
                Map.of("!", List.of(Map.of("or", List.of(
                        Map.of(">", List.of(Map.of("var", "discountPercent"), 15L)),
                        Map.of("in", List.of(Map.of("var", "overrideReasonCode"), List.of("PROMO", "MANUAL")))
                )))),
                compound
        );
    }

    @Test
    void resolverMatchesLegacyUISchemaWireParityAndPreservesStereotypeOrder() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);

        Schema<?> typedProp = new Schema<>().type("string");
        typedProp.setName("vendorTaxId");
        resolver.applyBeanValidatorAnnotations(
                typedProp,
                StereotypeAndOrderFixture.class.getDeclaredField("vendorTaxId").getAnnotations(),
                null,
                false
        );

        Schema<?> legacyProp = new Schema<>().type("string");
        legacyProp.setName("vendorTaxId");
        resolver.applyBeanValidatorAnnotations(
                legacyProp,
                StereotypeAndOrderFixture.class.getDeclaredField("vendorTaxIdLegacy").getAnnotations(),
                null,
                false
        );

        Map<String, Object> typedUi = getXui(typedProp);
        Map<String, Object> legacyUi = getXui(legacyProp);
        assertEquals(legacyUi, typedUi);
        assertFalse(typedUi.containsKey("validation"));
        assertTrue(typedUi.containsKey(FieldConfigProperties.CONDITIONAL_DISPLAY.getValue()));
        assertTrue(typedUi.containsKey(FieldConfigProperties.CONDITIONAL_REQUIRED.getValue()));

        // Verify ResolverUtils preserves forward order inside @UiWhens and from deepest stereotype to direct.
        List<UiWhen> resolvedOrder = ResolverUtils.getRepeatableAnnotationsInPrecedenceOrder(
                UiWhen.class,
                UiWhens.class,
                UiWhens::value,
                StereotypeAndOrderFixture.class.getDeclaredField("repeatedForwardOrder").getAnnotations()
        );
        assertEquals(2, resolvedOrder.size());
        assertEquals("firstGate", resolvedOrder.get(0).field());
        assertEquals("secondGate", resolvedOrder.get(1).field());

        Schema<?> stackedProp = new Schema<>().type("string");
        stackedProp.setName("stackedWithStereotype");
        resolver.applyBeanValidatorAnnotations(
                stackedProp,
                StereotypeAndOrderFixture.class.getDeclaredField("stackedWithStereotype").getAnnotations(),
                null,
                false
        );
        Map<String, Object> stackedUi = getXui(stackedProp);
        assertEquals(
                Map.of("and", List.of(
                        Map.of("===", List.of(Map.of("var", "workerType"), "CONTRACTOR")),
                        Map.of("in", List.of(Map.of("var", "regionCode"), List.of("BR", "PT"))),
                        Map.of("===", List.of(Map.of("var", "approved"), true))
                )),
                stackedUi.get(FieldConfigProperties.CONDITIONAL_DISPLAY.getValue())
        );
        assertEquals(
                Map.of("===", List.of(Map.of("var", "workerType"), "CONTRACTOR")),
                stackedUi.get(FieldConfigProperties.CONDITIONAL_REQUIRED.getValue())
        );
        assertEquals(
                Map.of("in", List.of(Map.of("var", "contractStatus"), List.of("LOCKED", "CANCELLED"))),
                stackedUi.get(FieldConfigProperties.CONDITIONAL_READ_ONLY.getValue())
        );
    }

    @Test
    void fullModelConvertersOnJavaRecordDeduplicatesPropagatedAnnotations() throws Exception {
        ModelConverters converters = new ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(objectMapper));
        ResolvedSchema resolved = converters.resolveAsResolvedSchema(
                new AnnotatedType(WorkforceRecordDTO.class).resolveAsRef(false));
        assertNotNull(resolved);
        assertNotNull(resolved.schema);

        Schema<?> vendorSchema = (Schema<?>) resolved.schema.getProperties().get("vendorTaxId");
        Map<String, Object> vendorUi = getXui(vendorSchema);
        assertEquals(
                Map.of("===", List.of(Map.of("var", "workerType"), "CONTRACTOR")),
                vendorUi.get(FieldConfigProperties.CONDITIONAL_DISPLAY.getValue())
        );
        assertEquals(
                Map.of("===", List.of(Map.of("var", "workerType"), "CONTRACTOR")),
                vendorUi.get(FieldConfigProperties.CONDITIONAL_REQUIRED.getValue())
        );
        assertEquals(
                Map.of("===", List.of(Map.of("var", "workerType"), "FROZEN")),
                vendorUi.get(FieldConfigProperties.CONDITIONAL_READ_ONLY.getValue())
        );

        Schema<?> notesSchema = (Schema<?>) resolved.schema.getProperties().get("billingNotes");
        Map<String, Object> notesUi = getXui(notesSchema);
        assertEquals(
                Map.of("===", List.of(Map.of("var", "workerType"), "FROZEN")),
                notesUi.get(FieldConfigProperties.CONDITIONAL_READ_ONLY.getValue())
        );

        assertSchemaValid(vendorUi, loadProjectSchema());
        assertSchemaValid(vendorUi, loadClasspathSchema());
    }

    @Test
    void failsClosedOnLegacyExtraPropertyConflictsNanAndMalformedExtraReadOnly() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);

        Schema<?> legacyConflict = new Schema<>().type("string");
        legacyConflict.setName("conflictingDisplay");
        Annotation[] legacyAnns = LegacyConflictFixture.class.getDeclaredField("conflictingDisplay").getAnnotations();
        assertThrows(IllegalArgumentException.class,
                () -> resolver.applyBeanValidatorAnnotations(legacyConflict, legacyAnns, null, false));

        Schema<?> extraConflict = new Schema<>().type("string");
        extraConflict.setName("conflictingDottedRequired");
        Annotation[] extraAnns = ExtraPropertyConflictFixture.class.getDeclaredField("conflictingDottedRequired").getAnnotations();
        assertThrows(IllegalArgumentException.class,
                () -> resolver.applyBeanValidatorAnnotations(extraConflict, extraAnns, null, false));

        Schema<?> badExtraReadOnly = new Schema<>().type("string");
        badExtraReadOnly.setName("invalidExtraReadOnly");
        Annotation[] badReadOnlyAnns = InvalidExtraReadOnlyFixture.class.getDeclaredField("invalidExtraReadOnly").getAnnotations();
        assertThrows(IllegalArgumentException.class,
                () -> resolver.applyBeanValidatorAnnotations(badExtraReadOnly, badReadOnlyAnns, null, false));

        Schema<?> nanDecimal = new Schema<>().type("string");
        nanDecimal.setName("nanField");
        Annotation[] nanAnns = NonFiniteDecimalFixture.class.getDeclaredField("nanField").getAnnotations();
        assertThrows(IllegalArgumentException.class,
                () -> resolver.applyBeanValidatorAnnotations(nanDecimal, nanAnns, null, false));

        for (String badProp : List.of("trailingDot", "doubleDot", "whitespaceValueField")) {
            Schema<?> badPath = new Schema<>().type("string");
            badPath.setName(badProp);
            Annotation[] badPathAnns = MalformedPathFixture.class.getDeclaredField(badProp).getAnnotations();
            assertThrows(IllegalArgumentException.class,
                    () -> resolver.applyBeanValidatorAnnotations(badPath, badPathAnns, null, false),
                    badProp);
        }

        Schema<?> orthogonal = new Schema<>().type("string");
        orthogonal.setName("orthogonalField");
        resolver.applyBeanValidatorAnnotations(
                orthogonal,
                OrthogonalCoexistenceFixture.class.getDeclaredField("orthogonalField").getAnnotations(),
                null,
                false
        );
        Map<String, Object> orthogonalUi = getXui(orthogonal);
        assertEquals(Map.of("==", List.of(Map.of("var", "mode"), "MANUAL")),
                orthogonalUi.get(FieldConfigProperties.CONDITIONAL_DISPLAY.getValue()));
        assertEquals(Map.of("===", List.of(Map.of("var", "status"), "LOCKED")),
                orthogonalUi.get(FieldConfigProperties.CONDITIONAL_READ_ONLY.getValue()));
    }

    @Test
    void nonAdoptingDtosPreserveSchemaHashAndAllowedTopLevelKeys() throws Exception {
        ModelConverters converters = new ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(objectMapper));
        ResolvedSchema resolved = converters.resolveAsResolvedSchema(
                new AnnotatedType(PlainNeutralDto.class).resolveAsRef(false));
        assertNotNull(resolved);
        Map<String, Object> xui = getXui((Schema<?>) resolved.schema.getProperties().get("name"));
        assertTrue(XUiFieldSchemaRegistry.findUnknownTopLevelKeys(xui).isEmpty());
        String hash = SchemaHashUtil.sha256Hex(objectMapper.valueToTree(resolved.schema));
        assertNotNull(hash);
        assertEquals(64, hash.length());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> resolveDisplay(
            CustomOpenApiResolver resolver,
            String fieldName,
            JsonSchema projectSpec,
            JsonSchema classpathSpec
    ) throws Exception {
        Schema<?> property = new Schema<>().type("string");
        property.setName(fieldName);
        resolver.applyBeanValidatorAnnotations(
                property,
                OperatorCoverageFixture.class.getDeclaredField(fieldName).getAnnotations(),
                null,
                false
        );
        Map<String, Object> xui = getXui(property);
        assertTrue(XUiFieldSchemaRegistry.findUnknownTopLevelKeys(xui).isEmpty());
        assertSchemaValid(xui, projectSpec);
        assertSchemaValid(xui, classpathSpec);
        return (Map<String, Object>) xui.get(FieldConfigProperties.CONDITIONAL_DISPLAY.getValue());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> getXui(Schema<?> property) {
        return (Map<String, Object>) property.getExtensions().get("x-ui");
    }

    private JsonSchema loadProjectSchema() throws Exception {
        String content = Files.readString(Path.of("docs/spec/x-ui-field.schema.json"));
        return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(content);
    }

    private JsonSchema loadClasspathSchema() {
        return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(XUiFieldSchemaRegistry.loadSchema(objectMapper));
    }

    private void assertSchemaValid(Map<String, Object> xui, JsonSchema schema) {
        JsonNode node = objectMapper.valueToTree(xui);
        Set<ValidationMessage> errors = schema.validate(node);
        assertTrue(errors.isEmpty(), () -> "Schema errors: " + errors.stream()
                .map(ValidationMessage::getMessage)
                .collect(Collectors.joining("; ")));
    }
}
