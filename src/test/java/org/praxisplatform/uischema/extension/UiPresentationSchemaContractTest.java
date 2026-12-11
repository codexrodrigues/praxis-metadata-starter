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
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.MicroVisualization;
import org.praxisplatform.uischema.annotation.MicroVisualizationKind;
import org.praxisplatform.uischema.annotation.PresentationAppearance;
import org.praxisplatform.uischema.annotation.PresentationPresenter;
import org.praxisplatform.uischema.annotation.PresentationTone;
import org.praxisplatform.uischema.annotation.UiBoolean;
import org.praxisplatform.uischema.annotation.UiPresentation;
import org.praxisplatform.uischema.authoring.XUiFieldSchemaRegistry;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashSet;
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

class UiPresentationSchemaContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @UiPresentation(
            presenter = PresentationPresenter.STATUS,
            appearance = PresentationAppearance.SOFT,
            tone = PresentationTone.SUCCESS
    )
    @interface SoftSuccessStatusBadge {
    }

    private static class PresentationFixtures {
        @UISchema(label = "Status completo", controlType = FieldControlType.SELECT)
        @UiPresentation(
                presenter = PresentationPresenter.BADGE,
                appearance = PresentationAppearance.SOFT,
                tone = PresentationTone.WARNING,
                icon = "shield",
                label = "Em conferencia",
                prefix = "R$ ",
                suffix = " dias",
                badge = "SLA",
                tooltip = "Situacao operacional consolidada",
                iconTrue = "check_circle",
                iconFalse = "cancel",
                labelTrue = "Ativo",
                labelFalse = "Inativo",
                toneTrue = PresentationTone.POSITIVE,
                toneFalse = PresentationTone.MUTED,
                copyable = UiBoolean.TRUE,
                details = UiBoolean.TRUE,
                expandable = UiBoolean.FALSE,
                linkable = UiBoolean.TRUE
        )
        String fullPresentation;

        @UiPresentation(
                presenter = PresentationPresenter.CHIP,
                appearance = PresentationAppearance.OUTLINED,
                tone = PresentationTone.INFO,
                icon = "category"
        )
        String presentationWithoutUiSchema;

        @UISchema(label = "Vazio")
        @UiPresentation
        String emptyUiPresentation;

        @UISchema(
                preset = UISchemaPreset.ENTERPRISE_STATUS,
                label = "Estado",
                icon = "toggle_on"
        )
        @UiPresentation(
                presenter = PresentationPresenter.BADGE,
                appearance = PresentationAppearance.SOFT,
                tone = PresentationTone.WARNING,
                icon = "shield"
        )
        String presetWithDistinctPresentationIcon;

        @UISchema(label = "Progresso")
        @MicroVisualization(
                kind = MicroVisualizationKind.BULLET,
                valueExpr = "= row.actual",
                targetExpr = "= row.target",
                fallbackText = "Sem meta"
        )
        @UiPresentation(
                appearance = PresentationAppearance.SOFT,
                tooltip = "Progresso sobre meta mensal",
                details = UiBoolean.TRUE
        )
        Integer microVizMerged;

        @UISchema(label = "Conflito microviz")
        @MicroVisualization(
                kind = MicroVisualizationKind.RADIAL,
                valueExpr = "= row.percent",
                fallbackText = "0%"
        )
        @UiPresentation(presenter = PresentationPresenter.BADGE)
        Integer microVizConflict;

        @UISchema(
                label = "Precedencia extraProperties",
                extraProperties = {
                        @ExtensionProperty(name = "presentation.tone", value = "danger"),
                        @ExtensionProperty(
                                name = "presentation.interactions.quickView",
                                value = "{\"resourceKey\":\"workforce.employees\",\"surfaceId\":\"detail\"}"
                        )
                }
        )
        @UiPresentation(
                presenter = PresentationPresenter.CHIP,
                tone = PresentationTone.INFO,
                copyable = UiBoolean.TRUE
        )
        String extraPropertiesPrecedenceAndMerge;

        @UISchema(label = "Estereotipo")
        @SoftSuccessStatusBadge
        String stereotypeStatus;

        @UISchema(label = "Neutro", controlType = FieldControlType.INPUT)
        String untouched;

        @UISchema(label = "Microviz ausente")
        @UiPresentation(presenter = PresentationPresenter.MICRO_VISUALIZATION)
        Integer missingMicroViz;

        @UISchema(
                label = "Merge objeto JSON",
                extraProperties = {
                        @ExtensionProperty(name = "presentation", value = "{\"tone\":\"danger\"}"),
                        @ExtensionProperty(
                                name = "presentation.interactions",
                                value = "{\"quickView\":{\"resourceKey\":\"hr.people\",\"surfaceId\":\"detail\"}}"
                        )
                }
        )
        @UiPresentation(
                presenter = PresentationPresenter.BADGE,
                appearance = PresentationAppearance.SOFT,
                tone = PresentationTone.INFO,
                copyable = UiBoolean.TRUE
        )
        String objectExtraPropertiesMerge;

        @UISchema(label = "Afixos em branco")
        @UiPresentation(prefix = "   ", suffix = "   ")
        String blankOnlyAffixes;
    }

    static class PresentationGetterDto {
        private String rawName;

        @UISchema(label = "Nome")
        public String getRawName() {
            return rawName;
        }

        @UISchema(label = "Etiqueta calculada", readOnly = true)
        @UiPresentation(
                presenter = PresentationPresenter.CHIP,
                appearance = PresentationAppearance.OUTLINED,
                tone = PresentationTone.PRIMARY,
                icon = "verified",
                copyable = UiBoolean.TRUE
        )
        public String getComputedTag() {
            return rawName;
        }
    }

    record PresentationRecord(
            @UISchema(label = "Status do registro")
            @SoftSuccessStatusBadge
            @UiPresentation(presenter = PresentationPresenter.BADGE, tooltip = "Ativo no ciclo")
            String status
    ) {
    }

    @Test
    @SuppressWarnings("unchecked")
    void resolverShouldMaterializeUiPresentationWithSchemaParityAndWhitespaceAffixes() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);
        JsonSchema projectSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(readProjectJson("docs/spec/x-ui-field.schema.json"));
        JsonSchema classpathSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(XUiFieldSchemaRegistry.loadSchema(objectMapper));

        Schema<?> full = new Schema<>().type("string");
        full.setName("fullPresentation");
        resolver.applyBeanValidatorAnnotations(
                full, PresentationFixtures.class.getDeclaredField("fullPresentation").getAnnotations(), null, false);
        Map<String, Object> fullXui = getXui(full);
        Map<String, Object> fullPres = (Map<String, Object>) fullXui.get(FieldConfigProperties.PRESENTATION.getValue());
        assertEquals("badge", fullPres.get("presenter"));
        assertEquals("soft", fullPres.get("appearance"));
        assertEquals("warning", fullPres.get("tone"));
        assertEquals("shield", fullPres.get("icon"));
        assertEquals("Em conferencia", fullPres.get("label"));
        assertEquals("R$ ", fullPres.get("prefix"));
        assertEquals(" dias", fullPres.get("suffix"));
        assertEquals("SLA", fullPres.get("badge"));
        assertEquals("Situacao operacional consolidada", fullPres.get("tooltip"));
        assertEquals("check_circle", fullPres.get("iconTrue"));
        assertEquals("cancel", fullPres.get("iconFalse"));
        assertEquals("Ativo", fullPres.get("labelTrue"));
        assertEquals("Inativo", fullPres.get("labelFalse"));
        assertEquals("positive", fullPres.get("toneTrue"));
        assertEquals("muted", fullPres.get("toneFalse"));

        Map<String, Object> interactions = (Map<String, Object>) fullPres.get("interactions");
        assertEquals(Map.of("copy", true, "details", true, "expand", false, "link", true), interactions);
        validateAgainstSchemas(fullXui, projectSpec, classpathSpec);

        Schema<?> withoutUiSchema = new Schema<>().type("string");
        withoutUiSchema.setName("presentationWithoutUiSchema");
        resolver.applyBeanValidatorAnnotations(
                withoutUiSchema,
                PresentationFixtures.class.getDeclaredField("presentationWithoutUiSchema").getAnnotations(),
                null,
                false);
        Map<String, Object> withoutUiXui = getXui(withoutUiSchema);
        Map<String, Object> withoutUiPres = (Map<String, Object>) withoutUiXui.get("presentation");
        assertEquals("chip", withoutUiPres.get("presenter"));
        assertEquals("outlined", withoutUiPres.get("appearance"));
        assertEquals("info", withoutUiPres.get("tone"));
        assertEquals("category", withoutUiPres.get("icon"));
        validateAgainstSchemas(withoutUiXui, projectSpec, classpathSpec);

        Schema<?> emptyPres = new Schema<>().type("string");
        emptyPres.setName("emptyUiPresentation");
        resolver.applyBeanValidatorAnnotations(
                emptyPres, PresentationFixtures.class.getDeclaredField("emptyUiPresentation").getAnnotations(), null, false);
        assertFalse(getXui(emptyPres).containsKey("presentation"), "Empty @UiPresentation must not emit presentation map");

        Schema<?> untouched = new Schema<>().type("string");
        untouched.setName("untouched");
        resolver.applyBeanValidatorAnnotations(
                untouched, PresentationFixtures.class.getDeclaredField("untouched").getAnnotations(), null, false);
        assertFalse(getXui(untouched).containsKey("presentation"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void resolverShouldPreserveMergePrecedenceWithPresetsMicroVisualizationStereotypesAndExtraProperties() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);
        JsonSchema projectSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(readProjectJson("docs/spec/x-ui-field.schema.json"));

        // 1. Preset icon on @UISchema must not clobber @UiPresentation.icon
        Schema<?> presetField = new Schema<>().type("string");
        presetField.setName("presetWithDistinctPresentationIcon");
        resolver.applyBeanValidatorAnnotations(
                presetField,
                PresentationFixtures.class.getDeclaredField("presetWithDistinctPresentationIcon").getAnnotations(),
                null,
                false);
        Map<String, Object> presetXui = getXui(presetField);
        assertEquals("toggle_on", presetXui.get("icon"));
        Map<String, Object> presetPres = (Map<String, Object>) presetXui.get("presentation");
        assertEquals("badge", presetPres.get("presenter"));
        assertEquals("shield", presetPres.get("icon"));
        assertEquals("warning", presetPres.get("tone"));
        assertTrue(projectSpec.validate(objectMapper.valueToTree(presetXui)).isEmpty());

        // 2. @MicroVisualization + @UiPresentation merges without overwriting visualization
        Schema<?> microVizField = new Schema<Integer>().type("integer");
        microVizField.setName("microVizMerged");
        resolver.applyBeanValidatorAnnotations(
                microVizField,
                PresentationFixtures.class.getDeclaredField("microVizMerged").getAnnotations(),
                null,
                false);
        Map<String, Object> microVizXui = getXui(microVizField);
        Map<String, Object> microVizPres = (Map<String, Object>) microVizXui.get("presentation");
        assertEquals("microVisualization", microVizPres.get("presenter"));
        assertTrue(microVizPres.get("visualization") instanceof Map<?, ?>);
        assertEquals("soft", microVizPres.get("appearance"));
        assertEquals("Progresso sobre meta mensal", microVizPres.get("tooltip"));
        assertEquals(Map.of("details", true), microVizPres.get("interactions"));
        assertTrue(projectSpec.validate(objectMapper.valueToTree(microVizXui)).isEmpty());

        // 3. @MicroVisualization + incompatible @UiPresentation.presenter fails closed
        Schema<?> conflictField = new Schema<Integer>().type("integer");
        conflictField.setName("microVizConflict");
        assertThrows(
                IllegalArgumentException.class,
                () -> resolver.applyBeanValidatorAnnotations(
                        conflictField,
                        PresentationFixtures.class.getDeclaredField("microVizConflict").getAnnotations(),
                        null,
                        false)
        );

        // 4. Stage 5 extraProperties overrides tone and merges interactions.quickView
        Schema<?> extraField = new Schema<>().type("string");
        extraField.setName("extraPropertiesPrecedenceAndMerge");
        resolver.applyBeanValidatorAnnotations(
                extraField,
                PresentationFixtures.class.getDeclaredField("extraPropertiesPrecedenceAndMerge").getAnnotations(),
                null,
                false);
        Map<String, Object> extraXui = getXui(extraField);
        Map<String, Object> extraPres = (Map<String, Object>) extraXui.get("presentation");
        assertEquals("chip", extraPres.get("presenter"));
        assertEquals("danger", extraPres.get("tone"));
        Map<String, Object> extraInter = (Map<String, Object>) extraPres.get("interactions");
        assertEquals(Boolean.TRUE, extraInter.get("copy"));
        assertTrue(extraInter.get("quickView") instanceof Map<?, ?>);
        assertTrue(projectSpec.validate(objectMapper.valueToTree(extraXui)).isEmpty());

        // 5. Stereotype meta-annotation
        Schema<?> stereotypeField = new Schema<>().type("string");
        stereotypeField.setName("stereotypeStatus");
        resolver.applyBeanValidatorAnnotations(
                stereotypeField,
                PresentationFixtures.class.getDeclaredField("stereotypeStatus").getAnnotations(),
                null,
                false);
        Map<String, Object> stereotypePres = (Map<String, Object>) getXui(stereotypeField).get("presentation");
        assertEquals("status", stereotypePres.get("presenter"));
        assertEquals("soft", stereotypePres.get("appearance"));
        assertEquals("success", stereotypePres.get("tone"));

        // 6. @UiPresentation(presenter = MICRO_VISUALIZATION) without @MicroVisualization fails closed
        Schema<?> missingMicroViz = new Schema<Integer>().type("integer");
        missingMicroViz.setName("missingMicroViz");
        assertThrows(
                IllegalArgumentException.class,
                () -> resolver.applyBeanValidatorAnnotations(
                        missingMicroViz,
                        PresentationFixtures.class.getDeclaredField("missingMicroViz").getAnnotations(),
                        null,
                        false)
        );

        // 7. Non-destructive deep merge when extraProperties defines JSON object presentation/interactions
        Schema<?> objectMergeField = new Schema<>().type("string");
        objectMergeField.setName("objectExtraPropertiesMerge");
        resolver.applyBeanValidatorAnnotations(
                objectMergeField,
                PresentationFixtures.class.getDeclaredField("objectExtraPropertiesMerge").getAnnotations(),
                null,
                false);
        Map<String, Object> objectMergeXui = getXui(objectMergeField);
        Map<String, Object> objectMergePres = (Map<String, Object>) objectMergeXui.get("presentation");
        assertEquals("badge", objectMergePres.get("presenter"));
        assertEquals("soft", objectMergePres.get("appearance"));
        assertEquals("danger", objectMergePres.get("tone"));
        Map<String, Object> objectMergeInter = (Map<String, Object>) objectMergePres.get("interactions");
        assertEquals(Boolean.TRUE, objectMergeInter.get("copy"));
        assertTrue(objectMergeInter.get("quickView") instanceof Map<?, ?>);
        assertTrue(projectSpec.validate(objectMapper.valueToTree(objectMergeXui)).isEmpty());

        // 8. Blank-only prefix/suffix are omitted
        Schema<?> blankAffixes = new Schema<>().type("string");
        blankAffixes.setName("blankOnlyAffixes");
        resolver.applyBeanValidatorAnnotations(
                blankAffixes,
                PresentationFixtures.class.getDeclaredField("blankOnlyAffixes").getAnnotations(),
                null,
                false);
        assertFalse(getXui(blankAffixes).containsKey("presentation"));
    }

    @Test
    void presentationEnumsShouldMatchSchemaSpecAndSupportFromWireValue() throws Exception {
        JsonNode presProps = readProjectJson("docs/spec/x-ui-field.schema.json")
                .path("properties")
                .path("presentation")
                .path("properties");

        assertEquals(
                readEnumSet(presProps.path("presenter").path("enum")),
                Arrays.stream(PresentationPresenter.values())
                        .filter(PresentationPresenter::isExplicit)
                        .map(PresentationPresenter::wireValue)
                        .collect(Collectors.toSet())
        );
        assertEquals(
                readEnumSet(presProps.path("appearance").path("enum")),
                Arrays.stream(PresentationAppearance.values())
                        .filter(PresentationAppearance::isExplicit)
                        .map(PresentationAppearance::wireValue)
                        .collect(Collectors.toSet())
        );
        Set<String> schemaTones = readEnumSet(presProps.path("tone").path("enum"));
        assertEquals(schemaTones, readEnumSet(presProps.path("toneTrue").path("enum")));
        assertEquals(schemaTones, readEnumSet(presProps.path("toneFalse").path("enum")));
        assertEquals(
                schemaTones,
                Arrays.stream(PresentationTone.values())
                        .filter(PresentationTone::isExplicit)
                        .map(PresentationTone::wireValue)
                        .collect(Collectors.toSet())
        );

        assertFalse(PresentationPresenter.AUTO.isExplicit());
        assertFalse(PresentationAppearance.AUTO.isExplicit());
        assertFalse(PresentationTone.UNSPECIFIED.isExplicit());

        assertEquals(Optional.of(PresentationPresenter.ICON_VALUE), PresentationPresenter.fromWireValue("iconValue"));
        assertEquals(Optional.of(PresentationPresenter.MICRO_VISUALIZATION), PresentationPresenter.fromWireValue(" MICROVISUALIZATION "));
        assertEquals(Optional.empty(), PresentationPresenter.fromWireValue(null));
        assertEquals(Optional.empty(), PresentationPresenter.fromWireValue("  "));
        assertEquals(Optional.empty(), PresentationPresenter.fromWireValue("unknown"));

        assertEquals(Optional.of(PresentationAppearance.OUTLINED), PresentationAppearance.fromWireValue(" OUTLINED "));
        assertEquals(Optional.empty(), PresentationAppearance.fromWireValue(""));
        assertEquals(Optional.empty(), PresentationAppearance.fromWireValue("unknown"));

        assertEquals(Optional.of(PresentationTone.CRITICAL), PresentationTone.fromWireValue(" Critical "));
        assertEquals(Optional.empty(), PresentationTone.fromWireValue(null));
        assertEquals(Optional.empty(), PresentationTone.fromWireValue("invalid"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void modelConvertersShouldResolveUiPresentationOnDtoGettersAndJavaRecords() throws Exception {
        JsonSchema projectSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(readProjectJson("docs/spec/x-ui-field.schema.json"));

        ModelConverters dtoConverters = new ModelConverters();
        dtoConverters.addConverter(new CustomOpenApiResolver(objectMapper));
        ResolvedSchema dtoResolved = dtoConverters.readAllAsResolvedSchema(PresentationGetterDto.class);
        Schema<?> dtoSchema = dtoResolved.referencedSchemas.get("PresentationGetterDto");
        assertNotNull(dtoSchema);
        Schema<?> computedProp = (Schema<?>) dtoSchema.getProperties().get("computedTag");
        Map<String, Object> computedXui = getXui(computedProp);
        Map<String, Object> computedPres = (Map<String, Object>) computedXui.get("presentation");
        assertEquals("chip", computedPres.get("presenter"));
        assertEquals("outlined", computedPres.get("appearance"));
        assertEquals("primary", computedPres.get("tone"));
        assertEquals("verified", computedPres.get("icon"));
        assertEquals(Map.of("copy", true), computedPres.get("interactions"));
        assertTrue(projectSpec.validate(objectMapper.valueToTree(computedXui)).isEmpty());

        ModelConverters recordConverters = new ModelConverters();
        recordConverters.addConverter(new CustomOpenApiResolver(objectMapper));
        ResolvedSchema recordResolved = recordConverters.readAllAsResolvedSchema(PresentationRecord.class);
        Schema<?> recordSchema = recordResolved.referencedSchemas.get("PresentationRecord");
        assertNotNull(recordSchema);
        Schema<?> statusProp = (Schema<?>) recordSchema.getProperties().get("status");
        Map<String, Object> statusXui = getXui(statusProp);
        Map<String, Object> statusPres = (Map<String, Object>) statusXui.get("presentation");
        assertEquals("badge", statusPres.get("presenter"));
        assertEquals("soft", statusPres.get("appearance"));
        assertEquals("success", statusPres.get("tone"));
        assertEquals("Ativo no ciclo", statusPres.get("tooltip"));
        assertTrue(projectSpec.validate(objectMapper.valueToTree(statusXui)).isEmpty());
    }

    private static Set<String> readEnumSet(JsonNode enumNode) {
        assertTrue(enumNode.isArray());
        Set<String> values = new LinkedHashSet<>();
        enumNode.forEach(item -> values.add(item.asText()));
        return values;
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
