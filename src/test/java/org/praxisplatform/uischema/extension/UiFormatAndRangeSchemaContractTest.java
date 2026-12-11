package org.praxisplatform.uischema.extension;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.NumericFormat;
import org.praxisplatform.uischema.annotation.CurrencyPosition;
import org.praxisplatform.uischema.annotation.RangeOperatorMode;
import org.praxisplatform.uischema.annotation.RangeSemanticTone;
import org.praxisplatform.uischema.annotation.UiAutoBoolean;
import org.praxisplatform.uischema.annotation.UiBoolean;
import org.praxisplatform.uischema.annotation.UiFormat;
import org.praxisplatform.uischema.annotation.UiRange;
import org.praxisplatform.uischema.annotation.UiRangeBand;
import org.praxisplatform.uischema.annotation.UiRangeMark;
import org.praxisplatform.uischema.annotation.UiRangePreset;
import org.praxisplatform.uischema.authoring.XUiFieldSchemaRegistry;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;

import java.lang.annotation.Annotation;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static java.lang.annotation.ElementType.ANNOTATION_TYPE;
import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiFormatAndRangeSchemaContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @UiFormat(currency = "BRL", locale = "pt-BR", decimalPlaces = 2, currencyPosition = CurrencyPosition.BEFORE)
    @interface BrlCurrency {
    }

    @Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @UiFormat(locale = "pt-BR", displayFormat = "dd/MM/yyyy")
    @interface BrDate {
    }

    @Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @UiRange(panelTitle = "Faixa padrao", panelIcon = "payments", showAnchors = UiAutoBoolean.AUTO, sliderStep = "500")
    @interface SalaryRangeDefaults {
    }

    private static class ScalarAndRangeFixture {
        @UISchema(preset = UISchemaPreset.MONETARY_AMOUNT, label = "Salario base")
        @BrlCurrency
        BigDecimal baseSalary;

        @UiFormat(currency = "USD", locale = "en-US", showCurrencySymbol = UiBoolean.TRUE, allowNegative = UiBoolean.FALSE)
        BigDecimal bonusWithoutUiSchema;

        @UISchema(preset = UISchemaPreset.LOCAL_DATE, label = "Data de admissao")
        @BrDate
        LocalDate admissionDate;

        @UISchema(preset = UISchemaPreset.LOCAL_DATE_TIME, label = "Atualizado em")
        @UiFormat(locale = "pt-BR", displayFormat = "dd/MM/yyyy HH:mm")
        OffsetDateTime updatedAt;

        @UISchema(
                label = "Faixa salarial",
                type = FieldDataType.NUMBER,
                controlType = FieldControlType.PRICE_RANGE,
                numericFormat = NumericFormat.CURRENCY,
                numericMin = "0",
                numericMax = "50000",
                numericStep = "100",
                icon = "payments"
        )
        @BrlCurrency
        @UiRange(
                panelTitle = "Faixa salarial contratada",
                panelIcon = "payments",
                panelIconColor = "#0f766e",
                showAnchors = UiAutoBoolean.AUTO,
                showTicks = UiAutoBoolean.TRUE,
                showInlineInputs = UiBoolean.TRUE,
                discrete = UiBoolean.FALSE,
                sliderStep = "500.00",
                shiftStep = "1000",
                minDistance = "500",
                maxDistance = "45000",
                requireTwoBounds = UiBoolean.FALSE,
                inputMinLabel = "De",
                inputMaxLabel = "Ate",
                inputExactLabel = "Valor exato",
                startLabel = "Minimo",
                endLabel = "Maximo",
                operatorModes = {
                        RangeOperatorMode.BETWEEN,
                        RangeOperatorMode.GTE,
                        RangeOperatorMode.LTE,
                        RangeOperatorMode.EQ
                },
                defaultOperatorMode = RangeOperatorMode.BETWEEN,
                quickPresetsAuto = UiBoolean.FALSE,
                presets = {
                        @UiRangePreset(id = "upto-5k", label = "Ate R$ 5 mil", max = "5000"),
                        @UiRangePreset(id = "5k-15k", label = "R$ 5 mil a 15 mil", min = "5000", max = "15000", icon = "payments"),
                        @UiRangePreset(label = "Acima de R$ 15 mil", min = "15000"),
                        @UiRangePreset(id = "exact-10k", label = "Exatamente R$ 10 mil", value = "10000"),
                        @UiRangePreset(id = "equal-bounds", label = "Exato via limites", min = "12000", max = "12000")
                },
                marks = {
                        @UiRangeMark(value = "5000", label = "Piso", tone = RangeSemanticTone.INFO),
                        @UiRangeMark(value = "30000", label = "Teto", tone = RangeSemanticTone.WARNING, disabled = true)
                },
                semanticBands = {
                        @UiRangeBand(start = "0", end = "5000", label = "Inicial", tone = RangeSemanticTone.INFO),
                        @UiRangeBand(start = "30000", end = "50000", label = "Teto", tone = RangeSemanticTone.WARNING, color = "#f59e0b")
                }
        )
        List<BigDecimal> salaryBetween;

        @UISchema(label = "Faixa fechada", controlType = FieldControlType.INLINE_CURRENCY_RANGE)
        @UiRange(showOperatorModes = UiBoolean.FALSE, showMarks = UiBoolean.FALSE)
        List<BigDecimal> disabledModesAndMarks;

        @UISchema(label = "Faixa com estereotipo", controlType = FieldControlType.INLINE_CURRENCY_RANGE)
        @SalaryRangeDefaults
        List<BigDecimal> stereotypeRange;

        @UISchema(
                label = "Sobrescrita",
                controlType = FieldControlType.CURRENCY_INPUT,
                extraProperties = @ExtensionProperty(name = "currency", value = "EUR")
        )
        @BrlCurrency
        BigDecimal extraOverride;

        @UISchema(label = "Campo legado neutro", preset = UISchemaPreset.MONETARY_AMOUNT)
        BigDecimal untouchedScalar;
    }

    private static class ScalarCurrencyInferenceAndMergeFixture {
        @UISchema(label = "Comissao")
        @UiFormat(currency = "BRL")
        BigDecimal scalarCurrencyWithoutPreset;

        @UISchema(label = "Faixa com moeda", type = FieldDataType.ARRAY, controlType = FieldControlType.INLINE_CURRENCY_RANGE)
        @UiFormat(currency = "BRL")
        List<BigDecimal> rangeWithCurrencyNoValuePresentation;

        @UISchema(label = "Valor unitario", controlType = FieldControlType.CURRENCY_INPUT)
        @BrlCurrency
        @UiFormat(decimalPlaces = 4)
        BigDecimal stereotypeWithPartialFormatOverride;

        @UISchema(label = "Faixa orcamentaria", type = FieldDataType.ARRAY, controlType = FieldControlType.INLINE_CURRENCY_RANGE)
        @BrlCurrency
        @SalaryRangeDefaults
        @UiRange(sliderStep = "1000", maxDistance = "10000")
        List<BigDecimal> stereotypeWithPartialRangeOverride;
    }

    private static class InvalidJsonExtraFixtures {
        @UISchema(controlType = FieldControlType.INLINE_CURRENCY_RANGE,
                extraProperties = @ExtensionProperty(name = "quickPresets", value = "[{broken"))
        List<BigDecimal> brokenQuickPresets;

        @UISchema(controlType = FieldControlType.INLINE_CURRENCY_RANGE,
                extraProperties = @ExtensionProperty(name = "operatorModes", value = "not-json"))
        List<BigDecimal> plainStringOperatorModes;

        @UISchema(controlType = FieldControlType.INLINE_CURRENCY_RANGE,
                extraProperties = @ExtensionProperty(name = "marks", value = "{invalid"))
        List<BigDecimal> brokenMarks;

        @UISchema(controlType = FieldControlType.INLINE_CURRENCY_RANGE,
                extraProperties = @ExtensionProperty(name = "semanticBands", value = "plain-text"))
        List<BigDecimal> plainSemanticBands;

        @UISchema(controlType = FieldControlType.INLINE_CURRENCY_RANGE,
                extraProperties = @ExtensionProperty(name = "inlineDistribution", value = "[10,"))
        List<BigDecimal> brokenDistribution;

        @UISchema(controlType = FieldControlType.INLINE_DATE_RANGE,
                extraProperties = @ExtensionProperty(name = "shortcuts", value = "today"))
        List<LocalDate> plainStringShortcuts;

        @UISchema(controlType = FieldControlType.INLINE_DATE_RANGE,
                extraProperties = @ExtensionProperty(name = "inlineQuickPresets", value = "{bad"))
        List<LocalDate> brokenInlineQuickPresets;

        @UISchema(controlType = FieldControlType.INLINE_DATE_RANGE,
                extraProperties = @ExtensionProperty(name = "inlineOverlay", value = "[\"not-object\"]"))
        List<LocalDate> arrayInsteadOfObjectOverlay;

        @UISchema(controlType = FieldControlType.INLINE_DATE_RANGE,
                extraProperties = @ExtensionProperty(name = "shortcuts", value = "null"))
        List<LocalDate> nullLiteralShortcuts;

        @UISchema(controlType = FieldControlType.INLINE_CURRENCY_RANGE,
                extraProperties = @ExtensionProperty(name = "quickPresets", value = "null"))
        List<BigDecimal> nullLiteralQuickPresets;
    }

    private static class InvalidUiRangeAnnotationFixtures {
        @UISchema(controlType = FieldControlType.INLINE_CURRENCY_RANGE)
        @UiRange(sliderStep = "0")
        List<BigDecimal> zeroSliderStep;

        @UISchema(controlType = FieldControlType.INLINE_CURRENCY_RANGE)
        @UiRange(minDistance = "500", maxDistance = "200")
        List<BigDecimal> minDistanceGreaterThanMaxDistance;

        @UISchema(controlType = FieldControlType.INLINE_CURRENCY_RANGE)
        @UiRange(presets = @UiRangePreset(label = "Sem limites"))
        List<BigDecimal> presetWithoutBounds;

        @UISchema(controlType = FieldControlType.INLINE_CURRENCY_RANGE)
        @UiRange(presets = @UiRangePreset(label = "Invertido", min = "1000", max = "500"))
        List<BigDecimal> presetMinGreaterThanMax;

        @UISchema(controlType = FieldControlType.INLINE_CURRENCY_RANGE)
        @UiRange(semanticBands = @UiRangeBand(start = "1000", end = "1000"))
        List<BigDecimal> bandStartNotLessThanEnd;
    }

    @Test
    void fieldConfigPropertiesShouldExposeAllWave1Constants() {
        assertEquals(FieldConfigProperties.CURRENCY, FieldConfigProperties.fromValue("currency"));
        assertEquals(FieldConfigProperties.LOCALE, FieldConfigProperties.fromValue("locale"));
        assertEquals(FieldConfigProperties.CURRENCY_POSITION, FieldConfigProperties.fromValue("currencyPosition"));
        assertEquals(FieldConfigProperties.SHOW_CURRENCY_SYMBOL, FieldConfigProperties.fromValue("showCurrencySymbol"));
        assertEquals(FieldConfigProperties.DECIMAL_PLACES, FieldConfigProperties.fromValue("decimalPlaces"));
        assertEquals(FieldConfigProperties.ALLOW_NEGATIVE, FieldConfigProperties.fromValue("allowNegative"));
        assertEquals(FieldConfigProperties.DISPLAY_FORMAT, FieldConfigProperties.fromValue("displayFormat"));
        assertEquals(FieldConfigProperties.QUICK_PRESETS, FieldConfigProperties.fromValue("quickPresets"));
        assertEquals(FieldConfigProperties.QUICK_PRESETS_AUTO, FieldConfigProperties.fromValue("quickPresetsAuto"));
        assertEquals(FieldConfigProperties.QUICK_PRESETS_LABELS, FieldConfigProperties.fromValue("quickPresetsLabels"));
        assertEquals(FieldConfigProperties.START_LABEL, FieldConfigProperties.fromValue("startLabel"));
        assertEquals(FieldConfigProperties.END_LABEL, FieldConfigProperties.fromValue("endLabel"));
        assertEquals(FieldConfigProperties.SHOW_TICKS, FieldConfigProperties.fromValue("showTicks"));
        assertEquals(FieldConfigProperties.DISCRETE, FieldConfigProperties.fromValue("discrete"));
    }

    @Test
    void resolverShouldMaterializeScalarAndRangeUiFormatAndUiRangeWithSchemaParity() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);
        JsonSchema projectSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(readProjectJson("docs/spec/x-ui-field.schema.json"));
        JsonSchema classpathSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(XUiFieldSchemaRegistry.loadSchema(objectMapper));

        // 1. Scalar BigDecimal via @BrlCurrency meta-annotation
        Schema<?> baseSalary = new Schema<BigDecimal>().type("number");
        baseSalary.setName("baseSalary");
        resolver.applyBeanValidatorAnnotations(baseSalary, ScalarAndRangeFixture.class.getDeclaredField("baseSalary").getAnnotations(), null, false);
        Map<String, Object> baseSalaryXui = getXui(baseSalary);
        assertEquals("BRL", baseSalaryXui.get("currency"));
        assertEquals("pt-BR", baseSalaryXui.get("locale"));
        assertEquals(2, baseSalaryXui.get("decimalPlaces"));
        assertEquals("before", baseSalaryXui.get("currencyPosition"));
        validateAgainstSchemas(baseSalaryXui, projectSpec, classpathSpec);

        // 2. @UiFormat without @UISchema
        Schema<?> bonus = new Schema<BigDecimal>().type("number");
        bonus.setName("bonusWithoutUiSchema");
        resolver.applyBeanValidatorAnnotations(bonus, ScalarAndRangeFixture.class.getDeclaredField("bonusWithoutUiSchema").getAnnotations(), null, false);
        Map<String, Object> bonusXui = getXui(bonus);
        assertEquals("USD", bonusXui.get("currency"));
        assertEquals("en-US", bonusXui.get("locale"));
        assertEquals(Boolean.TRUE, bonusXui.get("showCurrencySymbol"));
        assertEquals(Boolean.FALSE, bonusXui.get("allowNegative"));
        validateAgainstSchemas(bonusXui, projectSpec, classpathSpec);

        // 3. Scalar LocalDate & OffsetDateTime displayFormat + locale
        Schema<?> admissionDate = new Schema<>().type("string").format("date");
        admissionDate.setName("admissionDate");
        resolver.applyBeanValidatorAnnotations(admissionDate, ScalarAndRangeFixture.class.getDeclaredField("admissionDate").getAnnotations(), null, false);
        Map<String, Object> admissionXui = getXui(admissionDate);
        assertEquals("pt-BR", admissionXui.get("locale"));
        assertEquals("dd/MM/yyyy", admissionXui.get("displayFormat"));
        validateAgainstSchemas(admissionXui, projectSpec, classpathSpec);

        Schema<?> updatedAt = new Schema<>().type("string").format("date-time");
        updatedAt.setName("updatedAt");
        resolver.applyBeanValidatorAnnotations(updatedAt, ScalarAndRangeFixture.class.getDeclaredField("updatedAt").getAnnotations(), null, false);
        Map<String, Object> updatedAtXui = getXui(updatedAt);
        assertEquals("pt-BR", updatedAtXui.get("locale"));
        assertEquals("dd/MM/yyyy HH:mm", updatedAtXui.get("displayFormat"));
        validateAgainstSchemas(updatedAtXui, projectSpec, classpathSpec);

        // 4. Range filter combining @BrlCurrency + @UiRange
        Schema<?> salaryBetween = new Schema<>().type("array");
        salaryBetween.setName("salaryBetween");
        resolver.applyBeanValidatorAnnotations(salaryBetween, ScalarAndRangeFixture.class.getDeclaredField("salaryBetween").getAnnotations(), null, false);
        Map<String, Object> rangeXui = getXui(salaryBetween);
        assertFalse(rangeXui.containsKey("valuePresentation"), "Array range filters must not receive scalar valuePresentation");
        assertEquals("BRL", rangeXui.get("currency"));
        assertEquals("pt-BR", rangeXui.get("locale"));
        assertEquals(2, rangeXui.get("decimalPlaces"));
        assertEquals("Faixa salarial contratada", rangeXui.get("inlinePanelTitle"));
        assertEquals("payments", rangeXui.get("inlinePanelIcon"));
        assertEquals("#0f766e", rangeXui.get("inlinePanelIconColor"));
        assertEquals("auto", rangeXui.get("showAnchors"));
        assertEquals(Boolean.TRUE, rangeXui.get("showTicks"));
        assertEquals(Boolean.TRUE, rangeXui.get("showInlineInputs"));
        assertEquals(Boolean.FALSE, rangeXui.get("discrete"));
        assertEquals(new BigDecimal("500"), rangeXui.get("sliderStep"));
        assertEquals(new BigDecimal("1000"), rangeXui.get("shiftStep"));
        assertEquals(new BigDecimal("500"), rangeXui.get("minDistance"));
        assertEquals(new BigDecimal("45000"), rangeXui.get("maxDistance"));
        assertEquals(Boolean.FALSE, rangeXui.get("requireTwoBounds"));
        assertEquals("De", rangeXui.get("inputMinLabel"));
        assertEquals("Ate", rangeXui.get("inputMaxLabel"));
        assertEquals("Valor exato", rangeXui.get("inputExactLabel"));
        assertEquals("Minimo", rangeXui.get("startLabel"));
        assertEquals("Maximo", rangeXui.get("endLabel"));
        assertEquals(List.of("between", "gte", "lte", "eq"), rangeXui.get("operatorModes"));
        assertEquals("between", rangeXui.get("defaultOperatorMode"));
        assertEquals(Boolean.FALSE, rangeXui.get("quickPresetsAuto"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> presets = (List<Map<String, Object>>) rangeXui.get("quickPresets");
        assertEquals(5, presets.size());
        assertEquals(Map.of("id", "upto-5k", "label", "Ate R$ 5 mil", "max", new BigDecimal("5000"), "mode", "lte"), presets.get(0));
        assertEquals("between", presets.get(1).get("mode"));
        assertEquals("payments", presets.get(1).get("icon"));
        assertFalse(presets.get(2).containsKey("id"), "Blank preset id must be omitted");
        assertEquals("gte", presets.get(2).get("mode"));
        assertEquals("eq", presets.get(3).get("mode"));
        assertEquals(new BigDecimal("10000"), presets.get(3).get("value"));
        assertEquals("eq", presets.get(4).get("mode"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> marks = (List<Map<String, Object>>) rangeXui.get("marks");
        assertEquals(2, marks.size());
        assertFalse(marks.get(0).containsKey("disabled"), "disabled=false must be omitted");
        assertEquals(Boolean.TRUE, marks.get(1).get("disabled"));

        validateAgainstSchemas(rangeXui, projectSpec, classpathSpec);

        // 5. Boolean false toggles for operatorModes & marks
        Schema<?> disabledFlags = new Schema<>().type("array");
        disabledFlags.setName("disabledModesAndMarks");
        resolver.applyBeanValidatorAnnotations(disabledFlags, ScalarAndRangeFixture.class.getDeclaredField("disabledModesAndMarks").getAnnotations(), null, false);
        Map<String, Object> disabledXui = getXui(disabledFlags);
        assertEquals(Boolean.FALSE, disabledXui.get("operatorModes"));
        assertEquals(Boolean.FALSE, disabledXui.get("marks"));
        validateAgainstSchemas(disabledXui, projectSpec, classpathSpec);

        // 6. Meta-annotation @SalaryRangeDefaults
        Schema<?> stereotypeRange = new Schema<>().type("array");
        stereotypeRange.setName("stereotypeRange");
        resolver.applyBeanValidatorAnnotations(stereotypeRange, ScalarAndRangeFixture.class.getDeclaredField("stereotypeRange").getAnnotations(), null, false);
        Map<String, Object> stereotypeXui = getXui(stereotypeRange);
        assertEquals("Faixa padrao", stereotypeXui.get("inlinePanelTitle"));
        assertEquals("auto", stereotypeXui.get("showAnchors"));
        validateAgainstSchemas(stereotypeXui, projectSpec, classpathSpec);

        // 7. extraProperties retains Stage 5 precedence over @UiFormat
        Schema<?> extraOverride = new Schema<BigDecimal>().type("number");
        extraOverride.setName("extraOverride");
        resolver.applyBeanValidatorAnnotations(extraOverride, ScalarAndRangeFixture.class.getDeclaredField("extraOverride").getAnnotations(), null, false);
        assertEquals("EUR", getXui(extraOverride).get("currency"));

        // 8. Neutrality when new annotations are absent
        Schema<?> untouched = new Schema<BigDecimal>().type("number");
        untouched.setName("untouchedScalar");
        resolver.applyBeanValidatorAnnotations(untouched, ScalarAndRangeFixture.class.getDeclaredField("untouchedScalar").getAnnotations(), null, false);
        Map<String, Object> untouchedXui = getXui(untouched);
        assertFalse(untouchedXui.containsKey("currency"));
        assertFalse(untouchedXui.containsKey("locale"));
        assertFalse(untouchedXui.containsKey("displayFormat"));
    }

    @Test
    void fieldSchemaShouldSupportNumericFormatYearPolymorphicDisplayFormatAndPeriodStringPresets() throws Exception {
        JsonSchema projectSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(readProjectJson("docs/spec/x-ui-field.schema.json"));

        ObjectNode yearField = objectMapper.createObjectNode()
                .put("controlType", "year")
                .put("numericFormat", "year");
        yearField.putObject("displayFormat").put("locale", "pt-BR").put("digits", 4);
        assertTrue(projectSpec.validate(yearField).isEmpty());

        ObjectNode periodRange = objectMapper.createObjectNode()
                .put("controlType", "inlinePeriodRange");
        periodRange.putArray("quickPresets")
                .addObject()
                .put("id", "q1-2026")
                .put("label", "1o Trimestre")
                .put("start", "2026-01")
                .put("end", "2026-03");
        assertTrue(projectSpec.validate(periodRange).isEmpty());

        ObjectNode badPreset = objectMapper.createObjectNode()
                .put("controlType", "inlineCurrencyRange");
        badPreset.putArray("quickPresets")
                .addObject()
                .put("label", "Invalido")
                .put("unknownKey", true);
        assertFalse(projectSpec.validate(badPreset).isEmpty(), "Closed rangeQuickPreset must reject unknown keys");
    }

    @Test
    void resolverShouldFailClosedOnMalformedStructuredRangeAndDateExtraProperties() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);
        for (var field : InvalidJsonExtraFixtures.class.getDeclaredFields()) {
            Schema<?> property = new Schema<>().type("array");
            property.setName(field.getName());
            IllegalArgumentException ex = assertThrows(
                    IllegalArgumentException.class,
                    () -> resolver.applyBeanValidatorAnnotations(property, field.getAnnotations(), null, false),
                    "Expected fail-closed rejection for field " + field.getName()
            );
            assertFalse(ex.getMessage().contains("Json Logic"),
                    "Range/date JSON error message must not claim Json Logic validation: " + ex.getMessage());
        }
    }

    @Test
    void resolverShouldFailClosedOnStructurallyInvalidUiRangeBounds() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);
        for (var field : InvalidUiRangeAnnotationFixtures.class.getDeclaredFields()) {
            Schema<?> property = new Schema<>().type("array");
            property.setName(field.getName());
            assertThrows(
                    IllegalArgumentException.class,
                    () -> resolver.applyBeanValidatorAnnotations(property, field.getAnnotations(), null, false),
                    "Expected fail-closed rejection for @UiRange fixture " + field.getName()
            );
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void resolverShouldInferCurrencyValuePresentationAndMergeStereotypeOverrides() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);
        JsonSchema projectSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(readProjectJson("docs/spec/x-ui-field.schema.json"));
        JsonSchema classpathSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(XUiFieldSchemaRegistry.loadSchema(objectMapper));

        Schema<?> scalar = new Schema<BigDecimal>().type("number");
        scalar.setName("scalarCurrencyWithoutPreset");
        resolver.applyBeanValidatorAnnotations(
                scalar,
                ScalarCurrencyInferenceAndMergeFixture.class.getDeclaredField("scalarCurrencyWithoutPreset").getAnnotations(),
                null,
                false
        );
        Map<String, Object> scalarXui = getXui(scalar);
        assertEquals("BRL", scalarXui.get("currency"));
        assertTrue(scalarXui.get("valuePresentation") instanceof Map<?, ?>);
        assertEquals("currency", ((Map<?, ?>) scalarXui.get("valuePresentation")).get("type"));
        validateAgainstSchemas(scalarXui, projectSpec, classpathSpec);

        Schema<?> range = new Schema<>().type("array");
        range.setName("rangeWithCurrencyNoValuePresentation");
        resolver.applyBeanValidatorAnnotations(
                range,
                ScalarCurrencyInferenceAndMergeFixture.class.getDeclaredField("rangeWithCurrencyNoValuePresentation").getAnnotations(),
                null,
                false
        );
        Map<String, Object> rangeXui = getXui(range);
        assertEquals("BRL", rangeXui.get("currency"));
        assertFalse(rangeXui.containsKey("valuePresentation"));
        validateAgainstSchemas(rangeXui, projectSpec, classpathSpec);

        Schema<?> formatMerged = new Schema<BigDecimal>().type("number");
        formatMerged.setName("stereotypeWithPartialFormatOverride");
        resolver.applyBeanValidatorAnnotations(
                formatMerged,
                ScalarCurrencyInferenceAndMergeFixture.class.getDeclaredField("stereotypeWithPartialFormatOverride").getAnnotations(),
                null,
                false
        );
        Map<String, Object> formatMergedXui = getXui(formatMerged);
        assertEquals("BRL", formatMergedXui.get("currency"));
        assertEquals("pt-BR", formatMergedXui.get("locale"));
        assertEquals("before", formatMergedXui.get("currencyPosition"));
        assertEquals(4, formatMergedXui.get("decimalPlaces"));
        validateAgainstSchemas(formatMergedXui, projectSpec, classpathSpec);

        Schema<?> rangeMerged = new Schema<>().type("array");
        rangeMerged.setName("stereotypeWithPartialRangeOverride");
        resolver.applyBeanValidatorAnnotations(
                rangeMerged,
                ScalarCurrencyInferenceAndMergeFixture.class.getDeclaredField("stereotypeWithPartialRangeOverride").getAnnotations(),
                null,
                false
        );
        Map<String, Object> rangeMergedXui = getXui(rangeMerged);
        assertEquals("BRL", rangeMergedXui.get("currency"));
        assertEquals("Faixa padrao", rangeMergedXui.get("inlinePanelTitle"));
        assertEquals("payments", rangeMergedXui.get("inlinePanelIcon"));
        assertEquals("auto", rangeMergedXui.get("showAnchors"));
        assertEquals(1000, ((Number) rangeMergedXui.get("sliderStep")).intValue());
        assertEquals(10000, ((Number) rangeMergedXui.get("maxDistance")).intValue());
        validateAgainstSchemas(rangeMergedXui, projectSpec, classpathSpec);
    }

    private void validateAgainstSchemas(Map<String, Object> xui, JsonSchema projectSpec, JsonSchema classpathSpec) {
        JsonNode tree = objectMapper.valueToTree(xui);
        Set<ValidationMessage> projectErrors = projectSpec.validate(tree);
        assertTrue(projectErrors.isEmpty(), () -> "Project schema errors: " + projectErrors);
        Set<ValidationMessage> classpathErrors = classpathSpec.validate(tree);
        assertTrue(classpathErrors.isEmpty(), () -> "Classpath schema errors: " + classpathErrors);
    }

    private JsonNode readProjectJson(String relativePath) throws Exception {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null) {
            Path direct = current.resolve(relativePath);
            if (Files.exists(direct)) {
                return objectMapper.readTree(Files.readString(direct));
            }
            Path nested = current.resolve("praxis-metadata-starter").resolve(relativePath);
            if (Files.exists(nested)) {
                return objectMapper.readTree(Files.readString(nested));
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate project file: " + relativePath);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> getXui(Schema<?> property) {
        assertNotNull(property.getExtensions());
        return (Map<String, Object>) property.getExtensions().get("x-ui");
    }
}
