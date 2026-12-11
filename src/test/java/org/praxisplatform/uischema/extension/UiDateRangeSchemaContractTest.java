package org.praxisplatform.uischema.extension;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.core.converter.ResolvedSchema;
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.annotation.DateRangeBuiltInShortcut;
import org.praxisplatform.uischema.annotation.DateRangeOverlayApplyMode;
import org.praxisplatform.uischema.annotation.DateRangePresetPlacement;
import org.praxisplatform.uischema.annotation.DateRangePresetsPosition;
import org.praxisplatform.uischema.annotation.OverlayActionAppearance;
import org.praxisplatform.uischema.annotation.OverlayActionColorRole;
import org.praxisplatform.uischema.annotation.PresentationTone;
import org.praxisplatform.uischema.annotation.UiBoolean;
import org.praxisplatform.uischema.annotation.UiDateRange;
import org.praxisplatform.uischema.annotation.UiDateRangePreset;
import org.praxisplatform.uischema.annotation.UiInlineOverlay;
import org.praxisplatform.uischema.annotation.UiOverlayAction;
import org.praxisplatform.uischema.authoring.XUiFieldSchemaRegistry;
import org.praxisplatform.uischema.extension.annotation.UISchema;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static java.lang.annotation.ElementType.ANNOTATION_TYPE;
import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiDateRangeSchemaContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @UiDateRange(
            builtInShortcuts = {DateRangeBuiltInShortcut.TODAY, DateRangeBuiltInShortcut.THIS_MONTH},
            quickPresetsEnabled = UiBoolean.TRUE,
            quickPresetsMaxVisible = 4,
            quickPresetsPosition = DateRangePresetsPosition.START
    )
    @interface StandardPayrollPeriodPresets {
    }

    private static class DateRangeFixtures {
        @UISchema(label = "Periodo", type = FieldDataType.ARRAY, controlType = FieldControlType.INLINE_DATE_RANGE)
        @UiDateRange(
                builtInShortcuts = {
                        DateRangeBuiltInShortcut.TODAY,
                        DateRangeBuiltInShortcut.THIS_MONTH,
                        DateRangeBuiltInShortcut.TODAY
                },
                presets = {
                        @UiDateRangePreset(
                                id = "fiscal-q1-2026",
                                label = "1o Trimestre Fiscal 2026",
                                startDate = "2026-01-01",
                                endDate = "2026-03-31",
                                timeZone = "America/Sao_Paulo",
                                icon = "event_available",
                                description = "Janela fiscal encerrada do primeiro trimestre.",
                                tone = PresentationTone.INFO,
                                effectiveFrom = "2026-01-01",
                                effectiveTo = "2026-12-31"
                        )
                },
                presetPlacement = DateRangePresetPlacement.BEFORE_BUILT_INS,
                quickPresetsEnabled = UiBoolean.TRUE,
                quickPresetsMaxVisible = 5,
                quickPresetsPosition = DateRangePresetsPosition.FOOTER,
                overlayApplyMode = DateRangeOverlayApplyMode.EXPLICIT,
                applyAction = @UiOverlayAction(
                        label = "Aplicar",
                        ariaLabel = "Aplicar periodo selecionado",
                        icon = "check",
                        visible = UiBoolean.TRUE,
                        appearance = OverlayActionAppearance.FILLED,
                        colorRole = OverlayActionColorRole.PRIMARY
                ),
                cancelAction = @UiOverlayAction(
                        label = "Cancelar",
                        appearance = OverlayActionAppearance.TEXT,
                        colorRole = OverlayActionColorRole.NEUTRAL
                ),
                clearAction = @UiOverlayAction(
                        label = "Limpar",
                        visible = UiBoolean.FALSE,
                        colorRole = OverlayActionColorRole.DANGER
                )
        )
        List<LocalDate> fullPeriod;

        @UiDateRange(
                builtInShortcuts = {DateRangeBuiltInShortcut.LAST_MONTH},
                overlayApplyMode = DateRangeOverlayApplyMode.IMMEDIATE
        )
        List<LocalDate> withoutUiSchema;

        @UISchema(label = "Vazio", controlType = FieldControlType.DATE_RANGE)
        @UiDateRange
        List<LocalDate> emptyAnnotation;

        @UISchema(label = "Folha")
        @StandardPayrollPeriodPresets
        List<LocalDate> stereotypeField;

        @UISchema(
                label = "Sobrescrita Stage 5",
                controlType = FieldControlType.INLINE_DATE_RANGE,
                extraProperties = {
                        @ExtensionProperty(name = "inlineOverlay", value = "{\"applyMode\":\"onDone\"}")
                }
        )
        @UiDateRange(
                builtInShortcuts = {DateRangeBuiltInShortcut.THIS_YEAR},
                overlayApplyMode = DateRangeOverlayApplyMode.EXPLICIT,
                applyAction = @UiOverlayAction(
                        label = "Confirmar",
                        appearance = OverlayActionAppearance.FILLED
                )
        )
        List<LocalDate> stage5Override;

        @UISchema(
                label = "Relativo JSON invalido",
                controlType = FieldControlType.INLINE_RELATIVE_PERIOD,
                extraProperties = {
                        @ExtensionProperty(name = "relativePeriodOptions", value = "invalid")
                }
        )
        String invalidRelativePeriodJson;

        @UISchema(
                label = "Relativo objeto",
                controlType = FieldControlType.INLINE_RELATIVE_PERIOD,
                extraProperties = {
                        @ExtensionProperty(name = "relativePeriodOptions", value = "{}")
                }
        )
        String invalidRelativePeriodObject;

        @UISchema(label = "Data invalida", controlType = FieldControlType.INLINE_DATE_RANGE)
        @UiDateRange(presets = @UiDateRangePreset(
                id = "bad-date", label = "Invalido", startDate = "2026/01/01", endDate = "2026-01-31"))
        List<LocalDate> invalidIsoDate;

        @UISchema(label = "Faixa invertida", controlType = FieldControlType.INLINE_DATE_RANGE)
        @UiDateRange(presets = @UiDateRangePreset(
                id = "inverted", label = "Invertido", startDate = "2026-05-10", endDate = "2026-05-01"))
        List<LocalDate> invertedDates;

        @UISchema(label = "Vigencia invertida", controlType = FieldControlType.INLINE_DATE_RANGE)
        @UiDateRange(presets = @UiDateRangePreset(
                id = "eff-inverted", label = "Vigencia", startDate = "2026-01-01", endDate = "2026-01-31",
                effectiveFrom = "2026-12-31", effectiveTo = "2026-01-01"))
        List<LocalDate> invertedEffectiveWindow;

        @UISchema(label = "Fuso invalido", controlType = FieldControlType.INLINE_DATE_RANGE)
        @UiDateRange(presets = @UiDateRangePreset(
                id = "bad-tz", label = "Fuso", startDate = "2026-01-01", endDate = "2026-01-31",
                timeZone = "Mars/Olympus_Mons"))
        List<LocalDate> invalidTimeZone;

        @UISchema(label = "IDs duplicados", controlType = FieldControlType.INLINE_DATE_RANGE)
        @UiDateRange(presets = {
                @UiDateRangePreset(id = "dup", label = "A", startDate = "2026-01-01", endDate = "2026-01-31"),
                @UiDateRangePreset(id = "dup", label = "B", startDate = "2026-02-01", endDate = "2026-02-28")
        })
        List<LocalDate> duplicatePresetIds;

        @UISchema(label = "ID em branco", controlType = FieldControlType.INLINE_DATE_RANGE)
        @UiDateRange(presets = @UiDateRangePreset(
                id = "  ", label = "Label", startDate = "2026-01-01", endDate = "2026-01-31"))
        List<LocalDate> blankPresetId;

        @UISchema(label = "Label em branco", controlType = FieldControlType.INLINE_DATE_RANGE)
        @UiDateRange(presets = @UiDateRangePreset(
                id = "valid-id", label = " ", startDate = "2026-01-01", endDate = "2026-01-31"))
        List<LocalDate> blankPresetLabel;

        @UISchema(label = "Max visible zero", controlType = FieldControlType.INLINE_DATE_RANGE)
        @UiDateRange(quickPresetsMaxVisible = 0)
        List<LocalDate> invalidMaxVisible;
    }

    @Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @UiInlineOverlay(
            applyMode = DateRangeOverlayApplyMode.CONFIRM,
            applyAction = @UiOverlayAction(
                    label = "Aplicar",
                    icon = "done",
                    colorRole = OverlayActionColorRole.PRIMARY
            )
    )
    @interface ConfirmInlineOverlay {
    }

    private static class InlineOverlayFixtures {
        @UISchema(label = "Departamento", controlType = FieldControlType.INLINE_ENTITY_LOOKUP)
        @ConfirmInlineOverlay
        @UiInlineOverlay(clearAction = @UiOverlayAction(label = "Limpar", icon = "clear_all"))
        Long inlineLookupWithOverlay;

        @UISchema(label = "Competencia", type = FieldDataType.ARRAY, controlType = FieldControlType.INLINE_DATE_RANGE)
        @UiDateRange(
                builtInShortcuts = {DateRangeBuiltInShortcut.TODAY},
                applyAction = @UiOverlayAction(label = "Confirmar periodo", appearance = OverlayActionAppearance.FILLED)
        )
        @UiInlineOverlay(
                applyMode = DateRangeOverlayApplyMode.ON_DONE,
                applyAction = @UiOverlayAction(icon = "check")
        )
        List<LocalDate> inlineDateRangeCombinedOverlay;
    }

    static class DateRangeGetterDto {
        @UISchema(label = "Janela apurada", controlType = FieldControlType.INLINE_DATE_RANGE)
        @UiDateRange(
                builtInShortcuts = {DateRangeBuiltInShortcut.THIS_WEEK},
                quickPresetsPosition = DateRangePresetsPosition.END
        )
        public List<LocalDate> getReferenceWindow() {
            return List.of();
        }
    }

    record DateRangeRecord(
            @UISchema(label = "Competencia", controlType = FieldControlType.INLINE_DATE_RANGE)
            @StandardPayrollPeriodPresets
            List<LocalDate> competencePeriod
    ) {
    }

    @Test
    @SuppressWarnings("unchecked")
    void resolverShouldMaterializeUiDateRangeAndValidateAgainstSpecAndClasspathSchemas() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);
        JsonSchema projectSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(readProjectJson("docs/spec/x-ui-field.schema.json"));
        JsonSchema classpathSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(XUiFieldSchemaRegistry.loadSchema(objectMapper));

        ArraySchema full = new ArraySchema();
        full.setName("fullPeriod");
        resolver.applyBeanValidatorAnnotations(
                full, DateRangeFixtures.class.getDeclaredField("fullPeriod").getAnnotations(), null, false);
        Map<String, Object> fullXui = getXui(full);

        List<Object> shortcuts = (List<Object>) fullXui.get(FieldConfigProperties.SHORTCUTS.getValue());
        assertEquals(3, shortcuts.size());
        assertTrue(shortcuts.get(0) instanceof Map<?, ?>);
        Map<String, Object> preset = (Map<String, Object>) shortcuts.get(0);
        assertEquals("fiscal-q1-2026", preset.get("id"));
        assertEquals("2026-01-01", preset.get("startDate"));
        assertEquals("2026-03-31", preset.get("endDate"));
        assertEquals("America/Sao_Paulo", preset.get("timeZone"));
        assertEquals("info", preset.get("tone"));
        assertEquals("today", shortcuts.get(1));
        assertEquals("thisMonth", shortcuts.get(2));

        Map<String, Object> quickPresets = (Map<String, Object>) fullXui.get(FieldConfigProperties.INLINE_QUICK_PRESETS.getValue());
        assertEquals(Map.of("enabled", true, "maxVisible", 5, "position", "footer"), quickPresets);

        Map<String, Object> overlay = (Map<String, Object>) fullXui.get(FieldConfigProperties.INLINE_OVERLAY.getValue());
        assertEquals("explicit", overlay.get("applyMode"));
        Map<String, Object> actions = (Map<String, Object>) overlay.get("actions");
        assertEquals("Aplicar", ((Map<?, ?>) actions.get("apply")).get("label"));
        assertEquals("filled", ((Map<?, ?>) actions.get("apply")).get("appearance"));
        assertEquals("primary", ((Map<?, ?>) actions.get("apply")).get("colorRole"));
        assertEquals(Boolean.FALSE, ((Map<?, ?>) actions.get("clear")).get("visible"));
        validateAgainstSchemas(fullXui, projectSpec, classpathSpec);

        ArraySchema withoutUiSchema = new ArraySchema();
        withoutUiSchema.setName("withoutUiSchema");
        resolver.applyBeanValidatorAnnotations(
                withoutUiSchema, DateRangeFixtures.class.getDeclaredField("withoutUiSchema").getAnnotations(), null, false);
        Map<String, Object> withoutXui = getXui(withoutUiSchema);
        assertEquals(List.of("lastMonth"), withoutXui.get("shortcuts"));
        assertEquals(Map.of("applyMode", "immediate"), withoutXui.get("inlineOverlay"));
        validateAgainstSchemas(withoutXui, projectSpec, classpathSpec);

        ArraySchema emptyAnnotation = new ArraySchema();
        emptyAnnotation.setName("emptyAnnotation");
        resolver.applyBeanValidatorAnnotations(
                emptyAnnotation, DateRangeFixtures.class.getDeclaredField("emptyAnnotation").getAnnotations(), null, false);
        Map<String, Object> emptyXui = getXui(emptyAnnotation);
        assertFalse(emptyXui.containsKey("shortcuts"));
        assertFalse(emptyXui.containsKey("inlineQuickPresets"));
        assertFalse(emptyXui.containsKey("inlineOverlay"));

        ArraySchema stereotypeField = new ArraySchema();
        stereotypeField.setName("stereotypeField");
        resolver.applyBeanValidatorAnnotations(
                stereotypeField, DateRangeFixtures.class.getDeclaredField("stereotypeField").getAnnotations(), null, false);
        Map<String, Object> stereoXui = getXui(stereotypeField);
        assertEquals(List.of("today", "thisMonth"), stereoXui.get("shortcuts"));
        assertEquals(Map.of("enabled", true, "maxVisible", 4, "position", "start"), stereoXui.get("inlineQuickPresets"));
        validateAgainstSchemas(stereoXui, projectSpec, classpathSpec);

        ArraySchema stage5 = new ArraySchema();
        stage5.setName("stage5Override");
        resolver.applyBeanValidatorAnnotations(
                stage5, DateRangeFixtures.class.getDeclaredField("stage5Override").getAnnotations(), null, false);
        Map<String, Object> stage5Xui = getXui(stage5);
        assertEquals(List.of("thisYear"), stage5Xui.get("shortcuts"));
        Map<String, Object> stage5Overlay = (Map<String, Object>) stage5Xui.get("inlineOverlay");
        assertEquals("onDone", stage5Overlay.get("applyMode"));
        assertTrue(stage5Overlay.get("actions") instanceof Map<?, ?>);
        assertEquals("Confirmar", ((Map<?, ?>) ((Map<?, ?>) stage5Overlay.get("actions")).get("apply")).get("label"));
        validateAgainstSchemas(stage5Xui, projectSpec, classpathSpec);
    }

    @Test
    void resolverShouldFailClosedOnInvalidUiDateRangePresetsOrMaxVisible() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);
        for (String fieldName : List.of(
                "invalidIsoDate",
                "invertedDates",
                "invertedEffectiveWindow",
                "invalidTimeZone",
                "duplicatePresetIds",
                "blankPresetId",
                "blankPresetLabel",
                "invalidMaxVisible",
                "invalidRelativePeriodJson",
                "invalidRelativePeriodObject"
        )) {
            ArraySchema schema = new ArraySchema();
            schema.setName(fieldName);
            assertThrows(
                    IllegalArgumentException.class,
                    () -> resolver.applyBeanValidatorAnnotations(
                            schema,
                            DateRangeFixtures.class.getDeclaredField(fieldName).getAnnotations(),
                            null,
                            false),
                    "Expected IllegalArgumentException for fixture: " + fieldName
            );
        }
    }

    @Test
    void dateRangeEnumsShouldMatchSchemaSpecAndSupportFromWireValue() throws Exception {
        JsonNode root = readProjectJson("docs/spec/x-ui-field.schema.json");
        JsonNode definitions = root.path("definitions");

        assertEquals(
                readEnumSet(definitions.path("dateRangeShortcut").path("oneOf").get(0).path("enum")),
                Arrays.stream(DateRangeBuiltInShortcut.values())
                        .map(DateRangeBuiltInShortcut::wireValue)
                        .collect(Collectors.toSet())
        );
        assertEquals(
                readEnumSet(definitions.path("inlineQuickPresets").path("properties").path("position").path("enum")),
                Arrays.stream(DateRangePresetsPosition.values())
                        .filter(DateRangePresetsPosition::isExplicit)
                        .map(DateRangePresetsPosition::wireValue)
                        .collect(Collectors.toSet())
        );
        assertEquals(
                readEnumSet(definitions.path("inlineOverlay").path("properties").path("applyMode").path("enum")),
                Arrays.stream(DateRangeOverlayApplyMode.values())
                        .filter(DateRangeOverlayApplyMode::isExplicit)
                        .map(DateRangeOverlayApplyMode::wireValue)
                        .collect(Collectors.toSet())
        );
        JsonNode actionProps = definitions.path("inlineOverlayAction").path("properties");
        assertEquals(
                readEnumSet(actionProps.path("appearance").path("enum")),
                Arrays.stream(OverlayActionAppearance.values())
                        .filter(OverlayActionAppearance::isExplicit)
                        .map(OverlayActionAppearance::wireValue)
                        .collect(Collectors.toSet())
        );
        assertEquals(
                readEnumSet(actionProps.path("colorRole").path("enum")),
                Arrays.stream(OverlayActionColorRole.values())
                        .filter(OverlayActionColorRole::isExplicit)
                        .map(OverlayActionColorRole::wireValue)
                        .collect(Collectors.toSet())
        );
        assertEquals(
                readEnumSet(definitions.path("staticDateRangePreset").path("properties").path("tone").path("enum")),
                Arrays.stream(PresentationTone.values())
                        .filter(PresentationTone::isExplicit)
                        .map(PresentationTone::wireValue)
                        .collect(Collectors.toSet())
        );

        assertEquals(Optional.of(DateRangeBuiltInShortcut.THIS_WEEK), DateRangeBuiltInShortcut.fromWireValue(" thisWeek "));
        assertEquals(Optional.empty(), DateRangeBuiltInShortcut.fromWireValue("unknown"));
        assertEquals(Optional.of(DateRangePresetsPosition.START), DateRangePresetsPosition.fromWireValue("START"));
        assertEquals(Optional.empty(), DateRangePresetsPosition.fromWireValue(""));
        assertEquals(Optional.of(DateRangeOverlayApplyMode.ON_DONE), DateRangeOverlayApplyMode.fromWireValue("onDone"));
        assertEquals(Optional.empty(), DateRangeOverlayApplyMode.fromWireValue(null));
        assertEquals(Optional.of(OverlayActionAppearance.ELEVATED), OverlayActionAppearance.fromWireValue("elevated"));
        assertEquals(Optional.of(OverlayActionColorRole.DANGER), OverlayActionColorRole.fromWireValue("Danger"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void modelConvertersShouldResolveUiDateRangeOnGettersAndJavaRecords() throws Exception {
        JsonSchema projectSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(readProjectJson("docs/spec/x-ui-field.schema.json"));

        ModelConverters dtoConverters = new ModelConverters();
        dtoConverters.addConverter(new CustomOpenApiResolver(objectMapper));
        ResolvedSchema dtoResolved = dtoConverters.readAllAsResolvedSchema(DateRangeGetterDto.class);
        Schema<?> dtoSchema = dtoResolved.referencedSchemas.get("DateRangeGetterDto");
        assertNotNull(dtoSchema);
        Schema<?> getterProp = (Schema<?>) dtoSchema.getProperties().get("referenceWindow");
        Map<String, Object> getterXui = getXui(getterProp);
        assertEquals(List.of("thisWeek"), getterXui.get("shortcuts"));
        assertEquals(Map.of("position", "end"), getterXui.get("inlineQuickPresets"));
        assertTrue(projectSpec.validate(objectMapper.valueToTree(getterXui)).isEmpty());

        ModelConverters recordConverters = new ModelConverters();
        recordConverters.addConverter(new CustomOpenApiResolver(objectMapper));
        ResolvedSchema recordResolved = recordConverters.readAllAsResolvedSchema(DateRangeRecord.class);
        Schema<?> recordSchema = recordResolved.referencedSchemas.get("DateRangeRecord");
        assertNotNull(recordSchema);
        Schema<?> recordProp = (Schema<?>) recordSchema.getProperties().get("competencePeriod");
        Map<String, Object> recordXui = getXui(recordProp);
        assertEquals(List.of("today", "thisMonth"), recordXui.get("shortcuts"));
        assertTrue(projectSpec.validate(objectMapper.valueToTree(recordXui)).isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void resolverShouldMaterializeUiInlineOverlayAcrossInlineControlsWithStereotypeMerge() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);
        JsonSchema projectSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(readProjectJson("docs/spec/x-ui-field.schema.json"));
        JsonSchema classpathSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(XUiFieldSchemaRegistry.loadSchema(objectMapper));

        Schema<?> lookup = new Schema<>().type("integer");
        lookup.setName("inlineLookupWithOverlay");
        resolver.applyBeanValidatorAnnotations(
                lookup,
                InlineOverlayFixtures.class.getDeclaredField("inlineLookupWithOverlay").getAnnotations(),
                null,
                false
        );
        Map<String, Object> lookupXui = getXui(lookup);
        Map<String, Object> lookupOverlay = (Map<String, Object>) lookupXui.get(FieldConfigProperties.INLINE_OVERLAY.getValue());
        assertNotNull(lookupOverlay);
        assertEquals("confirm", lookupOverlay.get("applyMode"));
        Map<String, Object> lookupActions = (Map<String, Object>) lookupOverlay.get("actions");
        assertEquals("Aplicar", ((Map<?, ?>) lookupActions.get("apply")).get("label"));
        assertEquals("done", ((Map<?, ?>) lookupActions.get("apply")).get("icon"));
        assertEquals("primary", ((Map<?, ?>) lookupActions.get("apply")).get("colorRole"));
        assertEquals("Limpar", ((Map<?, ?>) lookupActions.get("clear")).get("label"));
        assertEquals("clear_all", ((Map<?, ?>) lookupActions.get("clear")).get("icon"));
        validateAgainstSchemas(lookupXui, projectSpec, classpathSpec);

        ArraySchema dateRange = new ArraySchema();
        dateRange.setName("inlineDateRangeCombinedOverlay");
        resolver.applyBeanValidatorAnnotations(
                dateRange,
                InlineOverlayFixtures.class.getDeclaredField("inlineDateRangeCombinedOverlay").getAnnotations(),
                null,
                false
        );
        Map<String, Object> dateRangeXui = getXui(dateRange);
        Map<String, Object> dateRangeOverlay = (Map<String, Object>) dateRangeXui.get(FieldConfigProperties.INLINE_OVERLAY.getValue());
        assertNotNull(dateRangeOverlay);
        assertEquals("onDone", dateRangeOverlay.get("applyMode"));
        Map<String, Object> dateRangeActions = (Map<String, Object>) dateRangeOverlay.get("actions");
        Map<?, ?> applyAction = (Map<?, ?>) dateRangeActions.get("apply");
        assertEquals("Confirmar periodo", applyAction.get("label"));
        assertEquals("filled", applyAction.get("appearance"));
        assertEquals("check", applyAction.get("icon"));
        validateAgainstSchemas(dateRangeXui, projectSpec, classpathSpec);
    }

    private void validateAgainstSchemas(Map<String, Object> xui, JsonSchema projectSpec, JsonSchema classpathSpec) {
        JsonNode tree = objectMapper.valueToTree(xui);
        Set<ValidationMessage> projectErrors = projectSpec.validate(tree);
        assertTrue(projectErrors.isEmpty(), () -> "Project schema errors: " + projectErrors);
        Set<ValidationMessage> classpathErrors = classpathSpec.validate(tree);
        assertTrue(classpathErrors.isEmpty(), () -> "Classpath schema errors: " + classpathErrors);
    }

    private static Set<String> readEnumSet(JsonNode enumNode) {
        assertTrue(enumNode.isArray());
        Set<String> values = new LinkedHashSet<>();
        enumNode.forEach(item -> values.add(item.asText()));
        return values;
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
