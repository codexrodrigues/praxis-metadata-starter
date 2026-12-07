package org.praxisplatform.uischema.extension;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.NumericFormat;
import org.praxisplatform.uischema.annotation.AiControlledUseMode;
import org.praxisplatform.uischema.annotation.AiTrainingUseMode;
import org.praxisplatform.uischema.annotation.AiUsagePolicy;
import org.praxisplatform.uischema.annotation.AiVisibilityMode;
import org.praxisplatform.uischema.annotation.DomainClassification;
import org.praxisplatform.uischema.annotation.DomainDataCategory;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainGovernanceKind;
import org.praxisplatform.uischema.annotation.MicroVisualization;
import org.praxisplatform.uischema.annotation.MicroVisualizationKind;
import org.praxisplatform.uischema.annotation.Threshold;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;

import java.lang.annotation.Annotation;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CustomOpenApiResolverTest {

    private static class Dummy {
        @UISchema(controlType = org.praxisplatform.uischema.FieldControlType.INPUT)
        String descricao;
    }

    private static class RequiredDummy {
        @jakarta.validation.constraints.NotNull
        @UISchema(label = "Required field")
        String value;
    }

    @Test
    void beanValidationRequiredResultRemainsVisibleToSwaggerAfterUiEnrichment() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> parent = new Schema<>();
        Schema<?> property = new Schema<>().name("value").type("string");
        Annotation[] annotations = RequiredDummy.class.getDeclaredField("value").getAnnotations();

        boolean validatorUpdated = resolver.applyBeanValidatorAnnotations(property, annotations, parent, true);

        assertTrue(validatorUpdated);
        assertEquals(java.util.List.of("value"), parent.getRequired());
        assertEquals("Required field", getXui(property).get(FieldConfigProperties.LABEL.getValue()));
    }

    private static class PercentDummy {
        @UISchema(numericFormat = NumericFormat.PERCENT)
        Double taxaDesconto;
    }

    private static class OverrideDummy {
        @UISchema(extraProperties = {
                @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                        name = "valuePresentation.type",
                        value = "currency"
                )
        })
        String competencia;
    }

    private static class PresentationDummy {
        @UISchema(extraProperties = {
                @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                        name = "presentation.presenter",
                        value = "chip"
                ),
                @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                        name = "presentation.tone",
                        value = "info"
                ),
                @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                        name = "presentation.appearance",
                        value = "soft"
                ),
                @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                        name = "presentation.icon",
                        value = "sell"
                )
        })
        String mnemonico;
    }

    private static class GovernanceDummy {
        @DomainGovernance(
                kind = DomainGovernanceKind.PRIVACY,
                classification = DomainClassification.CONFIDENTIAL,
                dataCategory = DomainDataCategory.PERSONAL,
                complianceTags = {"LGPD", "GDPR"},
                exportable = false,
                aiUsage = @AiUsagePolicy(
                        visibility = AiVisibilityMode.MASK,
                        trainingUse = AiTrainingUseMode.DENY,
                        ruleAuthoring = AiControlledUseMode.REVIEW_REQUIRED,
                        reasoningUse = AiControlledUseMode.REVIEW_REQUIRED
                ),
                reason = "Documento pessoal do colaborador.",
                confidence = 0.99d
        )
        String cpf;
    }

    private static class FieldAccessDummy {
        @UISchema(
                visibleForAuthorities = {"payroll.read", "payroll.admin"},
                editableForAuthorities = {"payroll.admin"},
                fieldAccessReason = "Dados salariais restritos por politica corporativa."
        )
        String salario;
    }

    private enum OperationalState {
        OK,
        ATTENTION
    }

    private static class EnumOptionsDummy {
        @UISchema(
                controlType = FieldControlType.SELECT,
                options = "OK|Disponivel,ATTENTION|Exige atencao,UNKNOWN|Nao deve ser publicado"
        )
        OperationalState state;
    }

    private static class JsonOptionsDummy {
        @UISchema(
                controlType = FieldControlType.SELECT,
                options = "[{\"value\":\"OK\",\"label\":\"Disponivel\"},{\"value\":\"ATTENTION\",\"label\":\"Exige atencao\",\"disabled\":true}]"
        )
        OperationalState state;
    }

    private static class NumericEnumOptionsDummy {
        @UISchema(
                controlType = FieldControlType.SELECT,
                options = "1|Prioridade baixa,2|Prioridade alta"
        )
        Integer prioridade;
    }

    private static class ExplicitDefaultDummy {
        @UISchema(defaultValue = "DRAFT")
        String status;
    }

    private static class TextualNumericDummy {
        @UISchema(type = FieldDataType.TEXT, controlType = FieldControlType.INPUT)
        Integer empresa;
    }

    private static class NumericInputDummy {
        @UISchema(type = FieldDataType.NUMBER, controlType = FieldControlType.INPUT)
        Integer quantidade;
    }

    private static class PresetDummy {
        @UISchema(preset = UISchemaPreset.MONETARY_AMOUNT)
        Double valorMensal;
    }

    private static class PresetOverrideDummy {
        @UISchema(preset = UISchemaPreset.MONETARY_AMOUNT, controlType = FieldControlType.INPUT, width = "20rem")
        Double valorMensal;
    }

    private static class EnterpriseCodePresetDummy {
        @UISchema(preset = UISchemaPreset.ENTERPRISE_CODE)
        String codigo;
    }

    private static class PresentationOverrideDummy {
        @UISchema(
                preset = UISchemaPreset.ENTERPRISE_CODE,
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "presentation.presenter",
                                value = "chip"
                        ),
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "presentation.appearance",
                                value = "outlined"
                        )
                }
        )
        String codigo;
    }

    @Test
    void resolverShouldKeepInputForNomeCompletoWithMax200() {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("string");
        property.setName("nomeCompleto");
        property.setMaxLength(200);

        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals(FieldControlType.INPUT.getValue(), xui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
    }

    @Test
    void openApiExampleShouldNotBecomeUiDefaultValue() {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("string");
        property.setName("nomeCompleto");
        property.setExample("Maria Souza");

        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals("Maria Souza", property.getExample());
        assertFalse(xui.containsKey(FieldConfigProperties.DEFAULT_VALUE.getValue()));
    }

    @Test
    void explicitUiSchemaDefaultValueShouldStillBecomeUiDefaultValue() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("string");
        property.setName("status");
        property.setExample("EXAMPLE_ONLY");

        Annotation uiSchema = ExplicitDefaultDummy.class.getDeclaredField("status").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema, TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals("EXAMPLE_ONLY", property.getExample());
        assertEquals("DRAFT", xui.get(FieldConfigProperties.DEFAULT_VALUE.getValue()));
    }

    @Test
    void resolverShouldUseTextareaForDescricaoWithMax1000() {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("string");
        property.setName("descricao");
        property.setMaxLength(1000);

        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals(FieldControlType.TEXTAREA.getValue(), xui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
    }

    @Test
    void explicitUISchemaControlTypeShouldWin() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("string");
        property.setName("descricao");
        property.setMaxLength(1000);

        Annotation uiSchema = Dummy.class.getDeclaredField("descricao").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema, TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals(FieldControlType.INPUT.getValue(), xui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
    }

    @Test
    void explicitTextualInputShouldWinForNumericTransportType() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("integer").format("int32");
        property.setName("empresa");

        Annotation uiSchema = TextualNumericDummy.class.getDeclaredField("empresa").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema, TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals(FieldControlType.INPUT.getValue(), xui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
        assertEquals(FieldDataType.TEXT.getValue(), xui.get(FieldConfigProperties.TYPE.getValue()));
        assertNull(xui.get(FieldConfigProperties.VALUE_PRESENTATION.getValue()));
    }

    @Test
    void explicitNumericTypeShouldNotBecomeTextOnlyBecauseControlIsInput() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("integer").format("int32");
        property.setName("quantidade");

        Annotation uiSchema = NumericInputDummy.class.getDeclaredField("quantidade").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema, TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals(FieldControlType.INPUT.getValue(), xui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
        assertEquals(FieldDataType.NUMBER.getValue(), xui.get(FieldConfigProperties.TYPE.getValue()));
        assertEquals(Map.of(FieldConfigProperties.TYPE.getValue(), "number"), xui.get(FieldConfigProperties.VALUE_PRESENTATION.getValue()));
    }

    @Test
    void uiSchemaPresetShouldProjectPresentationWithoutDomainDescription() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("number");
        property.setName("valorMensal");

        Annotation uiSchema = PresetDummy.class.getDeclaredField("valorMensal").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals("monetary-amount", xui.get(FieldConfigProperties.PRESENTATION_PRESET.getValue()));
        assertEquals(FieldControlType.CURRENCY_INPUT.getValue(), xui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
        assertEquals(FieldDataType.NUMBER.getValue(), xui.get(FieldConfigProperties.TYPE.getValue()));
        assertEquals(NumericFormat.CURRENCY.getValue(), xui.get(FieldConfigProperties.NUMERIC_FORMAT.getValue()));
        assertNull(property.getDescription());
        assertFalse(xui.containsKey(FieldConfigProperties.DESCRIPTION.getValue()));
    }

    @Test
    void explicitUiSchemaValuesShouldOverridePresetPresentation() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("number");
        property.setName("valorMensal");

        Annotation uiSchema = PresetOverrideDummy.class.getDeclaredField("valorMensal").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals("monetary-amount", xui.get(FieldConfigProperties.PRESENTATION_PRESET.getValue()));
        assertEquals(FieldControlType.INPUT.getValue(), xui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
        assertEquals("20rem", xui.get(FieldConfigProperties.WIDTH.getValue()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void enterpriseCodePresetShouldPublishSemanticCellPresentation() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("string");
        property.setName("codigo");

        Annotation uiSchema = EnterpriseCodePresetDummy.class.getDeclaredField("codigo").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals("enterprise-code", xui.get(FieldConfigProperties.PRESENTATION_PRESET.getValue()));
        assertEquals(FieldDataType.TEXT.getValue(), xui.get(FieldConfigProperties.TYPE.getValue()));

        assertEquals("tag", xui.get(FieldConfigProperties.ICON.getValue()));

        Map<String, Object> presentation = (Map<String, Object>) xui.get(FieldConfigProperties.PRESENTATION.getValue());
        assertEquals("iconValue", presentation.get("presenter"));
        assertFalse(presentation.containsKey("icon"), "ENTERPRISE_CODE must not duplicate '#' via icon 'tag' alongside prefix '#'");
        assertEquals("#", presentation.get("prefix"));
        assertEquals("soft", presentation.get("appearance"));
    }

    private static class ExplicitIconPresetDummy {
        @UISchema(label = "Code", preset = UISchemaPreset.ENTERPRISE_CODE, icon = "badge")
        String codigo;

        @UISchema(label = "Status", preset = UISchemaPreset.ENTERPRISE_STATUS, icon = "verified")
        String status;

        @UISchema(
                label = "Status",
                preset = UISchemaPreset.ENTERPRISE_STATUS,
                icon = "verified",
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "presentation.icon",
                                value = "shield"
                        )
                }
        )
        String statusWithExtra;
    }

    @org.praxisplatform.uischema.annotation.UiFormLayout(
            mode = org.praxisplatform.uischema.annotation.LayoutMode.TABS,
            sections = {
                    @org.praxisplatform.uischema.annotation.UiSection(
                            id = "general",
                            title = "General",
                            icon = "badge",
                            order = 1,
                            groups = {"General"}
                    )
            }
    )
    private abstract static class BaseUiFormLayoutDummy {
        @UISchema(label = "Code", group = "General", order = 1)
        String code;
    }

    private static class ChildUiFormLayoutDummy extends BaseUiFormLayoutDummy {
        @UISchema(label = "Name", group = "General", order = 2)
        String name;
    }

    @Test
    @SuppressWarnings("unchecked")
    void explicitUiSchemaIconOverridesPresetPresentationIconWhileExtraPropertiesStillWin() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());

        Schema<?> codeSchema = new Schema<>().type("string");
        codeSchema.setName("codigo");
        resolver.applyBeanValidatorAnnotations(
                codeSchema,
                new Annotation[] { ExplicitIconPresetDummy.class.getDeclaredField("codigo").getAnnotation(UISchema.class) },
                null,
                false);
        Map<String, Object> codeUi = getXui(codeSchema);
        assertEquals("badge", codeUi.get(FieldConfigProperties.ICON.getValue()));
        Map<String, Object> codePres = (Map<String, Object>) codeUi.get(FieldConfigProperties.PRESENTATION.getValue());
        assertEquals("badge", codePres.get("icon"));
        assertEquals("#", codePres.get("prefix"));

        Schema<?> statusSchema = new Schema<>().type("string");
        statusSchema.setName("status");
        resolver.applyBeanValidatorAnnotations(
                statusSchema,
                new Annotation[] { ExplicitIconPresetDummy.class.getDeclaredField("status").getAnnotation(UISchema.class) },
                null,
                false);
        Map<String, Object> statusUi = getXui(statusSchema);
        assertEquals("verified", statusUi.get(FieldConfigProperties.ICON.getValue()));
        Map<String, Object> statusPres = (Map<String, Object>) statusUi.get(FieldConfigProperties.PRESENTATION.getValue());
        assertEquals("verified", statusPres.get("icon"));

        Schema<?> extraSchema = new Schema<>().type("string");
        extraSchema.setName("statusWithExtra");
        resolver.applyBeanValidatorAnnotations(
                extraSchema,
                new Annotation[] { ExplicitIconPresetDummy.class.getDeclaredField("statusWithExtra").getAnnotation(UISchema.class) },
                null,
                false);
        Map<String, Object> extraPres = (Map<String, Object>) getXui(extraSchema).get(FieldConfigProperties.PRESENTATION.getValue());
        assertEquals("shield", extraPres.get("icon"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void subclassInheritsUiFormLayoutFromAbstractBaseDto() {
        io.swagger.v3.core.converter.ModelConverters converters = new io.swagger.v3.core.converter.ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(new ObjectMapper()));
        Schema<?> schema = converters.resolveAsResolvedSchema(
                new io.swagger.v3.core.converter.AnnotatedType(ChildUiFormLayoutDummy.class).resolveAsRef(false)
        ).schema;

        Map<String, Object> rootUi = getXui(schema);
        Object formLayoutObj = rootUi.get(FieldConfigProperties.FORM_LAYOUT.getValue());
        assertInstanceOf(Map.class, formLayoutObj);
        Map<String, Object> formLayout = (Map<String, Object>) formLayoutObj;
        assertEquals("tabs", formLayout.get("mode"));
        List<Map<String, Object>> sections = (List<Map<String, Object>>) formLayout.get("sections");
        assertEquals(1, sections.size());
        assertEquals("general", sections.get(0).get("id"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void extraPropertiesShouldOverrideNestedPresentationPreset() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("string");
        property.setName("codigo");

        Annotation uiSchema = PresentationOverrideDummy.class.getDeclaredField("codigo").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema }, null, false);

        Map<String, Object> xui = getXui(property);
        Map<String, Object> presentation = (Map<String, Object>) xui.get(FieldConfigProperties.PRESENTATION.getValue());
        assertEquals("chip", presentation.get("presenter"));
        assertEquals("outlined", presentation.get("appearance"));
        assertEquals("#", presentation.get("prefix"));
    }

    @Test
    void resolverShouldPublishDateValuePresentationFromOpenApiFormat() {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("string").format("date");
        property.setName("dataNascimento");

        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals(Map.of(FieldConfigProperties.TYPE.getValue(), "date"), xui.get(FieldConfigProperties.VALUE_PRESENTATION.getValue()));
    }

    @Test
    void resolverShouldPublishPercentageValuePresentationFromNumericFormat() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<Object> property = new Schema<>().type("number");
        property.setName("taxaDesconto");

        Annotation uiSchema = PercentDummy.class.getDeclaredField("taxaDesconto").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema, TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals(Map.of(FieldConfigProperties.TYPE.getValue(), "percentage"), xui.get(FieldConfigProperties.VALUE_PRESENTATION.getValue()));
    }

    @Test
    void extraPropertiesShouldOverrideNestedValuePresentation() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("string").format("date");
        property.setName("competencia");

        Annotation uiSchema = OverrideDummy.class.getDeclaredField("competencia").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema, TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals(Map.of(FieldConfigProperties.TYPE.getValue(), "currency"), xui.get(FieldConfigProperties.VALUE_PRESENTATION.getValue()));
    }

    @Test
    void extraPropertiesShouldPublishCanonicalFieldPresentation() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("string");
        property.setName("mnemonico");

        Annotation uiSchema = PresentationDummy.class.getDeclaredField("mnemonico").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema, TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertTrue(xui.get(FieldConfigProperties.PRESENTATION.getValue()) instanceof Map);

        @SuppressWarnings("unchecked")
        Map<String, Object> presentation = (Map<String, Object>) xui.get(FieldConfigProperties.PRESENTATION.getValue());
        assertEquals("chip", presentation.get("presenter"));
        assertEquals("info", presentation.get("tone"));
        assertEquals("soft", presentation.get("appearance"));
        assertEquals("sell", presentation.get("icon"));
    }

    @Test
    void resolverShouldSkipValuePresentationForRangeControls() {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("array");
        property.setName("periodo");
        property.addExtension(
                "x-ui",
                new java.util.LinkedHashMap<String, Object>(Map.of(
                        FieldConfigProperties.CONTROL_TYPE.getValue(),
                        FieldControlType.DATE_RANGE.getValue()
                ))
        );

        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertNull(xui.get(FieldConfigProperties.VALUE_PRESENTATION.getValue()));
    }

    @Test
    void resolverShouldSkipValuePresentationForSelectionControls() {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<Object> property = new Schema<>().type("number");
        property.setName("statusId");
        java.util.List<Object> options = new java.util.ArrayList<>();
        options.add(1L);
        options.add(2L);
        property.setEnum(options);

        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertEquals(FieldControlType.SELECT.getValue(), xui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
        assertNull(xui.get(FieldConfigProperties.VALUE_PRESENTATION.getValue()));
    }

    @Test
    void resolverShouldSkipValuePresentationForInlineSelectionControls() {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("string");
        property.setName("departamentoId");
        property.addExtension(
                "x-ui",
                new java.util.LinkedHashMap<String, Object>(Map.of(
                        FieldConfigProperties.CONTROL_TYPE.getValue(),
                        FieldControlType.INLINE_SELECT.getValue()
                ))
        );

        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertNull(xui.get(FieldConfigProperties.VALUE_PRESENTATION.getValue()));
    }

    @Test
    void resolverShouldPublishExplicitDomainGovernanceExtension() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("string");
        property.setName("cpf");

        Annotation governance = GovernanceDummy.class.getDeclaredField("cpf").getAnnotation(DomainGovernance.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { governance, TestUISchemaDefaults.instance() }, null, false);

        assertNotNull(property.getExtensions(), "Extensions should not be null");
        Object rawGovernance = property.getExtensions().get("x-domain-governance");
        assertNotNull(rawGovernance, "x-domain-governance extension should be present");
        assertTrue(rawGovernance instanceof Map, "x-domain-governance should be a Map");

        @SuppressWarnings("unchecked")
        Map<String, Object> governanceMap = (Map<String, Object>) rawGovernance;
        assertEquals("privacy", governanceMap.get("annotationType"));
        assertEquals(false, governanceMap.get("exportable"));
        assertEquals("confidential", governanceMap.get("classification"));
        assertEquals("personal", governanceMap.get("dataCategory"));
        assertEquals("java.annotation", governanceMap.get("source"));
        assertEquals(0.99d, governanceMap.get("confidence"));

        @SuppressWarnings("unchecked")
        Map<String, Object> aiUsage = (Map<String, Object>) governanceMap.get("aiUsage");
        assertEquals("mask", aiUsage.get("visibility"));
        assertEquals("deny", aiUsage.get("trainingUse"));
        assertEquals("review_required", aiUsage.get("ruleAuthoring"));
        assertEquals("review_required", aiUsage.get("reasoningUse"));
    }

    @Test
    void resolverShouldPublishFieldAccessPolicyFromUiSchema() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<?> property = new Schema<>().type("string");
        property.setName("salario");

        Annotation uiSchema = FieldAccessDummy.class.getDeclaredField("salario").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema }, null, false);

        Map<String, Object> xui = getXui(property);
        assertTrue(xui.get(FieldConfigProperties.FIELD_ACCESS.getValue()) instanceof Map);

        @SuppressWarnings("unchecked")
        Map<String, Object> fieldAccess = (Map<String, Object>) xui.get(FieldConfigProperties.FIELD_ACCESS.getValue());
        assertEquals(java.util.List.of("payroll.read", "payroll.admin"),
                fieldAccess.get("visibleForAuthorities"));
        assertEquals(java.util.List.of("payroll.admin"),
                fieldAccess.get("editableForAuthorities"));
        assertEquals("Dados salariais restritos por politica corporativa.", fieldAccess.get("reason"));
    }

    @Test
    void resolverShouldPopulateOptionsFromItemsEnumForArrayEnumProperty() {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<Object> property = new Schema<>().type("array");
        property.setName("statusIn");

        Schema<Object> itemsSchema = new Schema<>().type("string");
        java.util.List<Object> options = new java.util.ArrayList<>();
        options.add("PLANEJADA");
        options.add("EM_ANDAMENTO");
        itemsSchema.setEnum(options);
        property.setItems(itemsSchema);

        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { TestUISchemaDefaults.instance() }, null, false);

        Map<String, Object> xui = getXui(property);
        assertNotNull(xui.get(FieldConfigProperties.OPTIONS.getValue()));

        com.fasterxml.jackson.databind.node.ArrayNode uiOptions = (com.fasterxml.jackson.databind.node.ArrayNode) xui.get(FieldConfigProperties.OPTIONS.getValue());
        assertEquals(2, uiOptions.size());
    }

    @Test
    void resolverShouldPropagateChildOptionsToParentArraySchema() {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        io.swagger.v3.oas.models.media.ArraySchema parent = new io.swagger.v3.oas.models.media.ArraySchema();
        parent.setName("statusIn");

        Schema<Object> itemsSchema = new Schema<>().type("string");
        java.util.List<Object> options = new java.util.ArrayList<>();
        options.add("PLANEJADA");
        options.add("EM_ANDAMENTO");
        itemsSchema.setEnum(options);

        // Chamamos applyBeanValidatorAnnotations passando itemsSchema como a propriedade e parent como o pai
        resolver.applyBeanValidatorAnnotations(itemsSchema, new Annotation[] { TestUISchemaDefaults.instance() }, parent, false);

        // O pai ArraySchema deve ter recebido a cópia das opções na sua extensão x-ui
        Map<String, Object> parentXui = getXui(parent);
        assertNotNull(parentXui.get(FieldConfigProperties.OPTIONS.getValue()));

        com.fasterxml.jackson.databind.node.ArrayNode parentUiOptions = (com.fasterxml.jackson.databind.node.ArrayNode) parentXui.get(FieldConfigProperties.OPTIONS.getValue());
        assertEquals(2, parentUiOptions.size());
    }

    @Test
    void resolverShouldMergePipeDelimitedUiSchemaLabelsIntoEnumOptionsWithoutAddingValues() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<Object> property = new Schema<>().type("string");
        property.setName("state");
        property.setEnum(new java.util.ArrayList<>(java.util.List.of("OK", "ATTENTION")));

        Annotation uiSchema = EnumOptionsDummy.class.getDeclaredField("state").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema }, null, false);

        Map<String, Object> xui = getXui(property);
        com.fasterxml.jackson.databind.node.ArrayNode options =
                (com.fasterxml.jackson.databind.node.ArrayNode) xui.get(FieldConfigProperties.OPTIONS.getValue());

        assertEquals(2, options.size());
        assertEquals("OK", options.get(0).path("value").asText());
        assertEquals("Disponivel", options.get(0).path("label").asText());
        assertEquals("ATTENTION", options.get(1).path("value").asText());
        assertEquals("Exige atencao", options.get(1).path("label").asText());
    }

    @Test
    void resolverShouldMergeJsonUiSchemaOptionMetadataIntoEnumOptions() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<Object> property = new Schema<>().type("string");
        property.setName("state");
        property.setEnum(new java.util.ArrayList<>(java.util.List.of("OK", "ATTENTION")));

        Annotation uiSchema = JsonOptionsDummy.class.getDeclaredField("state").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema }, null, false);

        Map<String, Object> xui = getXui(property);
        com.fasterxml.jackson.databind.node.ArrayNode options =
                (com.fasterxml.jackson.databind.node.ArrayNode) xui.get(FieldConfigProperties.OPTIONS.getValue());

        assertEquals(2, options.size());
        assertEquals("Disponivel", options.get(0).path("label").asText());
        assertEquals("Exige atencao", options.get(1).path("label").asText());
        assertTrue(options.get(1).path("disabled").asBoolean());
    }

    @Test
    void resolverShouldPreserveCanonicalEnumValueTypeWhenMergingUiSchemaLabels() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        Schema<Object> property = new Schema<>().type("integer").format("int32");
        property.setName("prioridade");
        property.setEnum(new java.util.ArrayList<>(java.util.List.of(1, 2)));

        Annotation uiSchema = NumericEnumOptionsDummy.class.getDeclaredField("prioridade").getAnnotation(UISchema.class);
        resolver.applyBeanValidatorAnnotations(property, new Annotation[] { uiSchema }, null, false);

        Map<String, Object> xui = getXui(property);
        com.fasterxml.jackson.databind.node.ArrayNode options =
                (com.fasterxml.jackson.databind.node.ArrayNode) xui.get(FieldConfigProperties.OPTIONS.getValue());

        assertEquals(2, options.size());
        assertTrue(options.get(0).path("value").isInt());
        assertEquals(1, options.get(0).path("value").asInt());
        assertEquals("Prioridade baixa", options.get(0).path("label").asText());
        assertTrue(options.get(1).path("value").isInt());
        assertEquals(2, options.get(1).path("value").asInt());
        assertEquals("Prioridade alta", options.get(1).path("label").asText());
    }

    @Test
    void resolverShouldNotCreateXuiForPlainArrayProperty() {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        io.swagger.v3.core.converter.ModelConverters converters = new io.swagger.v3.core.converter.ModelConverters();
        converters.addConverter(resolver);

        io.swagger.v3.core.converter.ResolvedSchema resolved = converters.readAllAsResolvedSchema(PlainArrayDummy.class);

        Schema<?> dummySchema = resolved.referencedSchemas.get("PlainArrayDummy");
        Schema<?> tagsSchema = (Schema<?>) dummySchema.getProperties().get("tags");

        assertTrue(tagsSchema.getExtensions() == null || !tagsSchema.getExtensions().containsKey("x-ui"));
    }

    public static enum TestEnum {
        A, B, C
    }

    public static class ArrayEnumDummy {
        @UISchema(controlType = org.praxisplatform.uischema.FieldControlType.MULTI_SELECT)
        public java.util.List<TestEnum> statuses;
    }

    public static class PlainArrayDummy {
        public java.util.List<String> tags;
    }

    @Test
    void resolverShouldPropagateOptionsInResolveForArrayEnumProperty() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        io.swagger.v3.core.converter.ModelConverters converters = new io.swagger.v3.core.converter.ModelConverters();
        converters.addConverter(resolver);

        io.swagger.v3.core.converter.ResolvedSchema resolved = converters.readAllAsResolvedSchema(ArrayEnumDummy.class);

        assertNotNull(resolved);
        assertNotNull(resolved.referencedSchemas);
        Schema<?> arrayEnumDummySchema = resolved.referencedSchemas.get("ArrayEnumDummy");
        assertNotNull(arrayEnumDummySchema);
        assertNotNull(arrayEnumDummySchema.getProperties());

        Schema<?> statusesSchema = (Schema<?>) arrayEnumDummySchema.getProperties().get("statuses");
        assertNotNull(statusesSchema);

        Map<String, Object> xui = getXui(statusesSchema);
        assertNotNull(xui.get(FieldConfigProperties.OPTIONS.getValue()));
        assertEquals(FieldControlType.MULTI_SELECT.getValue(), xui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
    }

    public static class BooleanPresentationDummy {
        @UISchema(
                label = "Status Operacional",
                icon = "toggle_on",
                iconTrue = "toggle_on",
                iconFalse = "toggle_off",
                tone = "success",
                toneTrue = "success",
                toneFalse = "neutral",
                labelTrue = "Ativo",
                labelFalse = "Inativo"
        )
        public Boolean ativo;

        @UISchema(preset = UISchemaPreset.BOOLEAN_FLAG)
        public Boolean emMissao;
    }

    @Test
    void shouldSerializeDeclarativeBooleanPresentationProperties() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        io.swagger.v3.core.converter.ModelConverters converters = new io.swagger.v3.core.converter.ModelConverters();
        converters.addConverter(resolver);

        io.swagger.v3.core.converter.ResolvedSchema resolved = converters.readAllAsResolvedSchema(BooleanPresentationDummy.class);

        assertNotNull(resolved);
        assertNotNull(resolved.referencedSchemas);
        Schema<?> dummySchema = resolved.referencedSchemas.get("BooleanPresentationDummy");
        assertNotNull(dummySchema);

        Schema<?> ativoSchema = (Schema<?>) dummySchema.getProperties().get("ativo");
        assertNotNull(ativoSchema);
        Map<String, Object> ativoXui = getXui(ativoSchema);

        assertEquals("Status Operacional", ativoXui.get(FieldConfigProperties.LABEL.getValue()));
        assertEquals("toggle_on", ativoXui.get(FieldConfigProperties.ICON.getValue()));
        assertEquals("toggle_on", ativoXui.get(FieldConfigProperties.ICON_TRUE.getValue()));
        assertEquals("toggle_off", ativoXui.get(FieldConfigProperties.ICON_FALSE.getValue()));
        assertEquals("success", ativoXui.get(FieldConfigProperties.TONE.getValue()));
        assertEquals("success", ativoXui.get(FieldConfigProperties.TONE_TRUE.getValue()));
        assertEquals("neutral", ativoXui.get(FieldConfigProperties.TONE_FALSE.getValue()));
        assertEquals("Ativo", ativoXui.get(FieldConfigProperties.LABEL_TRUE.getValue()));
        assertEquals("Inativo", ativoXui.get(FieldConfigProperties.LABEL_FALSE.getValue()));

        Schema<?> emMissaoSchema = (Schema<?>) dummySchema.getProperties().get("emMissao");
        assertNotNull(emMissaoSchema);
        Map<String, Object> emMissaoXui = getXui(emMissaoSchema);
        assertEquals("toggle_on", emMissaoXui.get(FieldConfigProperties.ICON.getValue()));
        assertEquals("toggle_on", emMissaoXui.get(FieldConfigProperties.ICON_TRUE.getValue()));
        assertEquals("toggle_off", emMissaoXui.get(FieldConfigProperties.ICON_FALSE.getValue()));
        assertEquals("success", emMissaoXui.get(FieldConfigProperties.TONE_TRUE.getValue()));
        assertEquals("neutral", emMissaoXui.get(FieldConfigProperties.TONE_FALSE.getValue()));
    }

    private static class MicroVisualizationDummy {
        @MicroVisualization(
                kind = MicroVisualizationKind.BULLET,
                title = "Atingimento de Meta",
                target = 90.0,
                targetLabel = "Meta Anual",
                total = 100.0,
                tone = "success",
                compactValue = true,
                valueSuffix = "%",
                fallbackText = "Meta 90%"
        )
        public Double taxaAtingimento;

        @MicroVisualization(
                kind = MicroVisualizationKind.RADIAL,
                titleExpr = "row.nomeMeta",
                targetExpr = "row.metaScore",
                targetLabelExpr = "row.rotuloMeta",
                valueExpr = "row.scoreAtual",
                tone = "info",
                fallbackText = "Pontuacao atual"
        )
        public Double score;

        @MicroVisualization(
                kind = MicroVisualizationKind.STACKED_BAR,
                legend = true,
                segmentsExpr = "row.composicao",
                fallbackText = "Composicao"
        )
        public String composicaoResumo;

        @MicroVisualization(
                kind = MicroVisualizationKind.PROCESS_FLOW,
                itemsExpr = "row.etapas",
                stepLabelWidth = "72",
                stepLabelLineClamp = 2,
                fallbackText = "Fluxo de aprovacao"
        )
        public String fluxo;

        @MicroVisualization(
                kind = MicroVisualizationKind.PROCESS_FLOW,
                itemsExpr = "row.etapasCss",
                stepLabelWidth = "96px",
                stepLabelLineClamp = 1,
                fallbackText = "Fluxo compacto"
        )
        public String fluxoCompacto;
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldSerializeDeclarativeMicroVisualizationAnnotation() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        io.swagger.v3.core.converter.ModelConverters converters = new io.swagger.v3.core.converter.ModelConverters();
        converters.addConverter(resolver);

        io.swagger.v3.core.converter.ResolvedSchema resolved = converters.readAllAsResolvedSchema(MicroVisualizationDummy.class);

        assertNotNull(resolved);
        assertNotNull(resolved.referencedSchemas);
        Schema<?> dummySchema = resolved.referencedSchemas.get("MicroVisualizationDummy");
        assertNotNull(dummySchema);

        Schema<?> bulletSchema = (Schema<?>) dummySchema.getProperties().get("taxaAtingimento");
        assertNotNull(bulletSchema);
        Map<String, Object> bulletXui = getXui(bulletSchema);
        Map<String, Object> bulletPresentation = (Map<String, Object>) bulletXui.get("presentation");
        assertNotNull(bulletPresentation);
        assertEquals("microVisualization", bulletPresentation.get("presenter"));
        Map<String, Object> bulletViz = (Map<String, Object>) bulletPresentation.get("visualization");
        assertNotNull(bulletViz);
        assertEquals("bullet", bulletViz.get("kind"));
        assertEquals("table-cell", bulletViz.get("surface"));
        assertEquals("Atingimento de Meta", bulletViz.get("title"));
        assertEquals(90.0, (Double) bulletViz.get("target"), 0.001);
        assertEquals("Meta Anual", bulletViz.get("targetLabel"));
        assertEquals(100.0, (Double) bulletViz.get("total"), 0.001);
        assertEquals("success", bulletViz.get("tone"));
        assertEquals(true, bulletViz.get("compactValue"));
        assertEquals("%", bulletViz.get("valueSuffix"));
        assertEquals("Meta 90%", bulletViz.get("fallbackText"));
        assertNull(bulletViz.get("legend"));

        Schema<?> radialSchema = (Schema<?>) dummySchema.getProperties().get("score");
        assertNotNull(radialSchema);
        Map<String, Object> radialXui = getXui(radialSchema);
        Map<String, Object> radialPresentation = (Map<String, Object>) radialXui.get("presentation");
        assertNotNull(radialPresentation);
        assertEquals("microVisualization", radialPresentation.get("presenter"));
        Map<String, Object> radialViz = (Map<String, Object>) radialPresentation.get("visualization");
        assertNotNull(radialViz);
        assertEquals("radial", radialViz.get("kind"));
        assertEquals("row.nomeMeta", radialViz.get("titleExpr"));
        assertEquals("row.metaScore", radialViz.get("targetExpr"));
        assertEquals("row.rotuloMeta", radialViz.get("targetLabelExpr"));
        assertEquals("row.scoreAtual", radialViz.get("valueExpr"));
        assertEquals("info", radialViz.get("tone"));

        Schema<?> stackedSchema = (Schema<?>) dummySchema.getProperties().get("composicaoResumo");
        Map<String, Object> stackedViz = (Map<String, Object>) ((Map<String, Object>) getXui(stackedSchema).get("presentation")).get("visualization");
        assertEquals("stackedBar", stackedViz.get("kind"));
        assertEquals(Boolean.TRUE, stackedViz.get("legend"));

        Schema<?> flowSchema = (Schema<?>) dummySchema.getProperties().get("fluxo");
        Map<String, Object> flowViz = (Map<String, Object>) ((Map<String, Object>) getXui(flowSchema).get("presentation")).get("visualization");
        assertEquals("processFlow", flowViz.get("kind"));
        assertEquals(72, flowViz.get("stepLabelWidth"));
        assertEquals(2, flowViz.get("stepLabelLineClamp"));

        Schema<?> flowCompactSchema = (Schema<?>) dummySchema.getProperties().get("fluxoCompacto");
        Map<String, Object> flowCompactViz = (Map<String, Object>) ((Map<String, Object>) getXui(flowCompactSchema).get("presentation")).get("visualization");
        assertEquals("96px", flowCompactViz.get("stepLabelWidth"));
        assertEquals(1, flowCompactViz.get("stepLabelLineClamp"));
    }

    private static class InvalidMicroVisualizationLineClampDummy {
        @MicroVisualization(
                kind = MicroVisualizationKind.PROCESS_FLOW,
                itemsExpr = "row.etapas",
                stepLabelLineClamp = 3,
                fallbackText = "Fluxo"
        )
        public String fluxo;
    }

    @Test
    void shouldRejectInvalidMicroVisualizationStepLabelLineClamp() {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        io.swagger.v3.core.converter.ModelConverters converters = new io.swagger.v3.core.converter.ModelConverters();
        converters.addConverter(resolver);

        assertThrows(
                IllegalStateException.class,
                () -> converters.readAllAsResolvedSchema(InvalidMicroVisualizationLineClampDummy.class)
        );
    }

    private static class EffectiveMicroVisualizationDummy {
        @MicroVisualization(kind = MicroVisualizationKind.BULLET, target = 90, fallbackText = "Base")
        @UISchema(preset = UISchemaPreset.MONETARY_AMOUNT, label = "Limite", extraProperties = {
                @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "presentation.visualization.tone", value = "warning"),
                @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "presentation.visualization.fallbackText", value = "Limite aprovado"),
                @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "presentation.appearance", value = "soft")
        })
        public Double limite;

        @MicroVisualization(kind = MicroVisualizationKind.RADIAL)
        @UISchema(extraProperties = @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                name = "presentation.visualization.fallbackText", value = "Pontuacao informada"))
        public Double score;

        @MicroVisualization(kind = MicroVisualizationKind.BULLET)
        @UISchema(extraProperties = {
                @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "presentation.presenter", value = "chip"),
                @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "presentation.appearance", value = "outlined")
        })
        public Double alternate;

        @MicroVisualization(kind = MicroVisualizationKind.COMPARISON, fallbackText = "Valores selecionados")
        @UISchema(options = "1|Primeiro,2|Segundo", extraProperties =
                @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "presentation.visualization.tone", value = "info"))
        public java.util.List<Double> valores;
    }

    private static class MissingMicroFallbackDummy {
        @MicroVisualization(kind = MicroVisualizationKind.BULLET)
        public Double missing;
    }

    private static class BlankMicroFallbackDummy {
        @MicroVisualization(kind = MicroVisualizationKind.BULLET, fallbackText = "Base valida")
        @UISchema(extraProperties = @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                name = "presentation.visualization.fallbackText", value = "   "))
        public Double blank;
    }

    private static class WrongTypeMicroFallbackDummy {
        @MicroVisualization(kind = MicroVisualizationKind.BULLET, fallbackText = "Base valida")
        @UISchema(extraProperties = @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                name = "presentation.visualization.fallbackText", value = "true"))
        public Double wrongType;
    }

    private static class WrongShapeMicroVisualizationDummy {
        @MicroVisualization(kind = MicroVisualizationKind.BULLET, fallbackText = "Base valida")
        @UISchema(extraProperties = @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                name = "presentation.visualization", value = "false"))
        public Double wrongShape;
    }

    private static class ThresholdVisualizationDummy {
        @MicroVisualization(
                kind = MicroVisualizationKind.RADIAL,
                total = 100.0,
                toneExpr = "= row.taxaAtingimento >= 80 ? 'success' : 'danger'",
                thresholds = {
                        @Threshold(min = 80.0, tone = "success", label = "Alto Desempenho"),
                        @Threshold(min = 50.0, max = 79.9, tone = "warning", label = "Moderado"),
                        @Threshold(max = 49.9, tone = "danger", label = "Critico")
                },
                fallbackText = "Atingimento"
        )
        public Double taxaAtingimento;

        @MicroVisualization(
                kind = MicroVisualizationKind.BULLET,
                value = 45.0,
                thresholds = {
                        @Threshold(value = 30.0, tone = "danger"),
                        @Threshold(value = 70.0, tone = "warning"),
                        @Threshold(value = 100.0, tone = "success")
                },
                fallbackText = "KPI Bullet"
        )
        public Double kpiBullet;

        @MicroVisualization(
                kind = MicroVisualizationKind.DELTA,
                thresholds = {
                        @Threshold(equalsValue = "CRITICAL", tone = "danger"),
                        @Threshold(equalsValue = "OK", tone = "success")
                },
                fallbackText = "Alerta"
        )
        public String statusAlerta;

        @MicroVisualization(
                kind = MicroVisualizationKind.RADIAL,
                thresholds = {
                        @Threshold(), // Orfao, sem condicao de ativacao -> deve ser descartado
                        @Threshold(min = 60.0, max = 20.0, tone = "warning", label = "Invertido"), // Limites invertidos
                        @Threshold(min = 10.0, tone = "success", label = "Valido")
                },
                fallbackText = "Robustez"
        )
        public Double robustezThresholds;

        @MicroVisualization(
                kind = MicroVisualizationKind.AREA,
                scaleScope = "page",
                min = 0.0,
                minExpr = "row.minLatency",
                max = 500.0,
                maxExpr = "row.maxLatency",
                target = 120.0,
                baseline = 80.0,
                pointsExpr = "row.latencyHistory",
                valueSuffix = " ms",
                valueSuffixExpr = "row.latencyUnit",
                ariaLabel = "Serie de latencia",
                ariaLabelExpr = "row.latencyAria",
                fallbackText = "Historico de latencia"
        )
        public List<Double> historicoLatencia;

        @MicroVisualization(
                kind = MicroVisualizationKind.PROCESS_FLOW,
                itemsExpr = "row.etapasProcesso",
                segmentsExpr = "row.segmentosAlocacao",
                thresholdsExpr = "row.faixasDinamicas",
                fallbackTextExpr = "row.resumoEtapas"
        )
        public List<Object> fluxoEtapas;
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldResolveMicroVisualizationBaseBeforeFinalOverridesAndKeepCoAnnotations() {
        Schema<?> schema = resolveEffectiveMicroSchema(EffectiveMicroVisualizationDummy.class);
        Map<String, Object> limitUi = getXui((Schema<?>) schema.getProperties().get("limite"));
        assertEquals("Limite", limitUi.get("label"));
        assertEquals("monetary-amount", limitUi.get("presentationPreset"));
        Map<String, Object> presentation = (Map<String, Object>) limitUi.get("presentation");
        Map<String, Object> visualization = (Map<String, Object>) presentation.get("visualization");
        assertEquals("microVisualization", presentation.get("presenter"));
        assertEquals("soft", presentation.get("appearance"));
        assertEquals("bullet", visualization.get("kind"));
        assertEquals(90.0, visualization.get("target"));
        assertEquals("warning", visualization.get("tone"));
        assertEquals("Limite aprovado", visualization.get("fallbackText"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldAcceptFinalFallbackFromExtraPropertiesAndExplicitAlternatePresenter() {
        Schema<?> schema = resolveEffectiveMicroSchema(EffectiveMicroVisualizationDummy.class);
        Map<String, Object> score = (Map<String, Object>) getXui((Schema<?>) schema.getProperties().get("score")).get("presentation");
        assertEquals("Pontuacao informada", ((Map<String, Object>) score.get("visualization")).get("fallbackText"));
        Map<String, Object> alternate = (Map<String, Object>) getXui((Schema<?>) schema.getProperties().get("alternate")).get("presentation");
        assertEquals("chip", alternate.get("presenter"));
        assertEquals("outlined", alternate.get("appearance"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldPreserveArrayOptionsAlongsideFinalMicroVisualizationMetadata() {
        Schema<?> schema = resolveEffectiveMicroSchema(EffectiveMicroVisualizationDummy.class);
        Schema<?> array = (Schema<?>) schema.getProperties().get("valores");
        assertTrue(array instanceof io.swagger.v3.oas.models.media.ArraySchema);
        Map<String, Object> ui = getXui(array);
        assertNotNull(ui.get("options"));
        Map<String, Object> presentation = (Map<String, Object>) ui.get("presentation");
        Map<String, Object> visualization = (Map<String, Object>) presentation.get("visualization");
        assertEquals("comparison", visualization.get("kind"));
        assertEquals("info", visualization.get("tone"));
        assertEquals("Valores selecionados", visualization.get("fallbackText"));
    }

    @Test
    void shouldRejectMissingBlankOrNonTextFinalMicroVisualizationFallback() {
        for (Class<?> type : java.util.List.of(MissingMicroFallbackDummy.class, BlankMicroFallbackDummy.class,
                WrongTypeMicroFallbackDummy.class)) {
            RuntimeException failure = assertThrows(RuntimeException.class, () -> resolveEffectiveMicroSchema(type));
            Throwable cause = failure;
            while (cause.getCause() != null) cause = cause.getCause();
            assertInstanceOf(IllegalArgumentException.class, cause);
            assertTrue(cause.getMessage().contains("visualization.fallbackText must be a nonblank string"), type.getName());
        }
    }

    @Test
    void shouldRejectNonObjectFinalMicroVisualizationShape() {
        RuntimeException failure = assertThrows(RuntimeException.class,
                () -> resolveEffectiveMicroSchema(WrongShapeMicroVisualizationDummy.class));
        Throwable cause = failure;
        while (cause.getCause() != null) cause = cause.getCause();
        assertInstanceOf(IllegalArgumentException.class, cause);
        assertTrue(cause.getMessage().contains("visualization must be an object"));
    }

    private static Schema<?> resolveEffectiveMicroSchema(Class<?> type) {
        io.swagger.v3.core.converter.ModelConverters converters = new io.swagger.v3.core.converter.ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(new ObjectMapper()));
        io.swagger.v3.core.converter.ResolvedSchema resolved = converters.readAllAsResolvedSchema(type);
        assertNotNull(resolved);
        Schema<?> schema = resolved.referencedSchemas.get(type.getSimpleName());
        assertNotNull(schema);
        return schema;
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldSerializeDeclarativeThresholdsAndToneExprInMicroVisualization() throws Exception {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(new ObjectMapper());
        io.swagger.v3.core.converter.ModelConverters converters = new io.swagger.v3.core.converter.ModelConverters();
        converters.addConverter(resolver);

        io.swagger.v3.core.converter.ResolvedSchema resolved = converters.readAllAsResolvedSchema(ThresholdVisualizationDummy.class);

        assertNotNull(resolved);
        assertNotNull(resolved.referencedSchemas);
        Schema<?> dummySchema = resolved.referencedSchemas.get("ThresholdVisualizationDummy");
        assertNotNull(dummySchema);

        // 1. Radial com toneExpr e faixas continuas (min/max)
        Schema<?> taxaSchema = (Schema<?>) dummySchema.getProperties().get("taxaAtingimento");
        assertNotNull(taxaSchema);
        Map<String, Object> taxaXui = getXui(taxaSchema);
        Map<String, Object> taxaPres = (Map<String, Object>) taxaXui.get("presentation");
        assertEquals("microVisualization", taxaPres.get("presenter"));
        Map<String, Object> taxaViz = (Map<String, Object>) taxaPres.get("visualization");
        assertEquals("radial", taxaViz.get("kind"));
        assertEquals("= row.taxaAtingimento >= 80 ? 'success' : 'danger'", taxaViz.get("toneExpr"));

        List<Map<String, Object>> taxaThresholds = (List<Map<String, Object>>) taxaViz.get("thresholds");
        assertNotNull(taxaThresholds);
        assertEquals(3, taxaThresholds.size());
        assertEquals(80.0, (Double) taxaThresholds.get(0).get("min"), 0.001);
        assertEquals("success", taxaThresholds.get(0).get("tone"));
        assertEquals("Alto Desempenho", taxaThresholds.get(0).get("label"));
        assertNull(taxaThresholds.get(0).get("max"));

        assertEquals(50.0, (Double) taxaThresholds.get(1).get("min"), 0.001);
        assertEquals(79.9, (Double) taxaThresholds.get(1).get("max"), 0.001);
        assertEquals("warning", taxaThresholds.get(1).get("tone"));
        assertEquals("Moderado", taxaThresholds.get(1).get("label"));

        assertEquals(49.9, (Double) taxaThresholds.get(2).get("max"), 0.001);
        assertEquals("danger", taxaThresholds.get(2).get("tone"));
        assertEquals("Critico", taxaThresholds.get(2).get("label"));
        assertNull(taxaThresholds.get(2).get("min"));

        // 2. Bullet com limiares de valor progressivo (value)
        Schema<?> bulletSchema = (Schema<?>) dummySchema.getProperties().get("kpiBullet");
        assertNotNull(bulletSchema);
        Map<String, Object> bulletViz = (Map<String, Object>) ((Map<String, Object>) getXui(bulletSchema).get("presentation")).get("visualization");
        assertEquals("bullet", bulletViz.get("kind"));

        List<Map<String, Object>> bulletThresholds = (List<Map<String, Object>>) bulletViz.get("thresholds");
        assertEquals(3, bulletThresholds.size());
        assertEquals(30.0, (Double) bulletThresholds.get(0).get("value"), 0.001);
        assertEquals("danger", bulletThresholds.get(0).get("tone"));
        assertEquals(70.0, (Double) bulletThresholds.get(1).get("value"), 0.001);
        assertEquals("warning", bulletThresholds.get(1).get("tone"));
        assertEquals(100.0, (Double) bulletThresholds.get(2).get("value"), 0.001);
        assertEquals("success", bulletThresholds.get(2).get("tone"));

        // 3. Correspondencia exata (equalsValue)
        Schema<?> deltaSchema = (Schema<?>) dummySchema.getProperties().get("statusAlerta");
        assertNotNull(deltaSchema);
        Map<String, Object> deltaViz = (Map<String, Object>) ((Map<String, Object>) getXui(deltaSchema).get("presentation")).get("visualization");
        assertEquals("delta", deltaViz.get("kind"));

        List<Map<String, Object>> deltaThresholds = (List<Map<String, Object>>) deltaViz.get("thresholds");
        assertEquals(2, deltaThresholds.size());
        assertEquals("CRITICAL", deltaThresholds.get(0).get("equals"));
        assertEquals("danger", deltaThresholds.get(0).get("tone"));
        assertEquals("OK", deltaThresholds.get(1).get("equals"));
        assertEquals("success", deltaThresholds.get(1).get("tone"));

        // 4. Robustez: descarte de limiares orfaos e preservacao de faixas validas
        Schema<?> robustezSchema = (Schema<?>) dummySchema.getProperties().get("robustezThresholds");
        assertNotNull(robustezSchema);
        Map<String, Object> robustezViz = (Map<String, Object>) ((Map<String, Object>) getXui(robustezSchema).get("presentation")).get("visualization");
        List<Map<String, Object>> robustezThresholds = (List<Map<String, Object>>) robustezViz.get("thresholds");
        assertNotNull(robustezThresholds);
        // O limiar orfao @Threshold() sem condicao deve ser descartado, restando 2 itens
        assertEquals(2, robustezThresholds.size());
        assertEquals(60.0, (Double) robustezThresholds.get(0).get("min"), 0.001);
        assertEquals(20.0, (Double) robustezThresholds.get(0).get("max"), 0.001);
        assertEquals("warning", robustezThresholds.get(0).get("tone"));
        assertEquals("Invertido", robustezThresholds.get(0).get("label"));

        assertEquals(10.0, (Double) robustezThresholds.get(1).get("min"), 0.001);
        assertEquals("success", robustezThresholds.get(1).get("tone"));
        assertEquals("Valido", robustezThresholds.get(1).get("label"));

        // 5. Series com scaleScope, min/max, pointsExpr, valueSuffixExpr e ariaLabel
        Schema<?> latenciaSchema = (Schema<?>) dummySchema.getProperties().get("historicoLatencia");
        assertNotNull(latenciaSchema);
        Map<String, Object> latenciaViz = (Map<String, Object>) ((Map<String, Object>) getXui(latenciaSchema).get("presentation")).get("visualization");
        assertEquals("area", latenciaViz.get("kind"));
        assertEquals("page", latenciaViz.get("scaleScope"));
        assertEquals(0.0, (Double) latenciaViz.get("min"), 0.001);
        assertEquals("row.minLatency", latenciaViz.get("minExpr"));
        assertEquals(500.0, (Double) latenciaViz.get("max"), 0.001);
        assertEquals("row.maxLatency", latenciaViz.get("maxExpr"));
        assertEquals(120.0, (Double) latenciaViz.get("target"), 0.001);
        assertEquals(80.0, (Double) latenciaViz.get("baseline"), 0.001);
        assertEquals("row.latencyHistory", latenciaViz.get("pointsExpr"));
        assertEquals(" ms", latenciaViz.get("valueSuffix"));
        assertEquals("row.latencyUnit", latenciaViz.get("valueSuffixExpr"));
        assertEquals("Serie de latencia", latenciaViz.get("ariaLabel"));
        assertEquals("row.latencyAria", latenciaViz.get("ariaLabelExpr"));
        assertEquals("Historico de latencia", latenciaViz.get("fallbackText"));

        // 6. Process flow com itemsExpr, segmentsExpr, thresholdsExpr e fallbackTextExpr
        Schema<?> fluxoSchema = (Schema<?>) dummySchema.getProperties().get("fluxoEtapas");
        assertNotNull(fluxoSchema);
        Map<String, Object> fluxoViz = (Map<String, Object>) ((Map<String, Object>) getXui(fluxoSchema).get("presentation")).get("visualization");
        assertEquals("processFlow", fluxoViz.get("kind"));
        assertEquals("row.etapasProcesso", fluxoViz.get("itemsExpr"));
        assertEquals("row.segmentosAlocacao", fluxoViz.get("segmentsExpr"));
        assertEquals("row.faixasDinamicas", fluxoViz.get("thresholdsExpr"));
        assertEquals("row.resumoEtapas", fluxoViz.get("fallbackTextExpr"));
    }

    private static class QuickViewAndResourceReferenceDummy {
        @UISchema(label = "Funcionário", quickViewVisible = true, quickViewOrder = 15)
        @org.praxisplatform.uischema.annotation.ResourceReference(
                resourceKey = "human-resources.funcionarios",
                valueField = "funcionarioId",
                surfaceId = "detail",
                previewSurfaceId = "hero-profile",
                detailPresentation = "drawer"
        )
        public String funcionarioNome;

        @UISchema(label = "Legado", quickViewVisible = true, quickViewOrder = 16)
        @org.praxisplatform.uischema.annotation.ResourceReference(
                resourceKey = "human-resources.funcionarios",
                valueField = "funcionarioId",
                surfaceId = "detail",
                previewSurfaceId = "hero-profile",
                detailPresentation = "fullscreen"
        )
        public String referenciaLegada;
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldSerializeQuickViewFieldCurationAndResourceReference() {
        Schema<?> schema = resolveEffectiveMicroSchema(QuickViewAndResourceReferenceDummy.class);
        Schema<?> propSchema = (Schema<?>) schema.getProperties().get("funcionarioNome");
        assertNotNull(propSchema);
        Map<String, Object> xui = getXui(propSchema);
        assertEquals(true, xui.get("quickViewVisible"));
        assertEquals(15, xui.get("quickViewOrder"));

        Map<String, Object> ref = (Map<String, Object>) xui.get("resourceReference");
        assertNotNull(ref);
        assertEquals("human-resources.funcionarios", ref.get("resourceKey"));
        assertEquals("funcionarioId", ref.get("valueField"));
        assertEquals("detail", ref.get("surfaceId"));
        assertEquals("hero-profile", ref.get("previewSurfaceId"));
        assertEquals("drawer", ref.get("detailPresentation"));

        Schema<?> legacyPropSchema = (Schema<?>) schema.getProperties().get("referenciaLegada");
        assertNotNull(legacyPropSchema);
        Map<String, Object> legacyRef = (Map<String, Object>) getXui(legacyPropSchema).get("resourceReference");
        assertNotNull(legacyRef);
        assertFalse(legacyRef.containsKey("detailPresentation"));
    }

    private static class MonetaryAndPercentPresetRangeDummy {
        @UISchema(preset = UISchemaPreset.MONETARY_AMOUNT)
        @org.praxisplatform.uischema.filter.annotation.Filterable(
                operation = org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation.BETWEEN,
                relation = "salario"
        )
        public java.util.List<java.math.BigDecimal> salarioBetween;

        @UISchema(preset = UISchemaPreset.PERCENTAGE_RATE)
        @org.praxisplatform.uischema.filter.annotation.Filterable(
                operation = org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation.BETWEEN,
                relation = "aliquota"
        )
        public java.util.List<java.math.BigDecimal> aliquotaBetween;
    }

    @Test
    void shouldRecognizeMonetaryAndPercentagePresetOnBetweenFilterRangesWithoutExplicitNumericFormat() {
        Schema<?> schema = resolveEffectiveMicroSchema(MonetaryAndPercentPresetRangeDummy.class);
        Schema<?> salarioSchema = (Schema<?>) schema.getProperties().get("salarioBetween");
        assertNotNull(salarioSchema);
        Map<String, Object> salarioXui = getXui(salarioSchema);
        assertEquals(FieldControlType.PRICE_RANGE.getValue(), salarioXui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
        assertEquals(NumericFormat.CURRENCY.getValue(), salarioXui.get(FieldConfigProperties.NUMERIC_FORMAT.getValue()));

        Schema<?> aliquotaSchema = (Schema<?>) schema.getProperties().get("aliquotaBetween");
        assertNotNull(aliquotaSchema);
        Map<String, Object> aliquotaXui = getXui(aliquotaSchema);
        assertEquals(FieldControlType.RANGE_SLIDER.getValue(), aliquotaXui.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
        assertEquals(NumericFormat.PERCENT.getValue(), aliquotaXui.get(FieldConfigProperties.NUMERIC_FORMAT.getValue()));
    }

    private enum SituacaoTypedEnum {
        @UISchema(label = "Ativo no Órgão", icon = "check_circle", tone = "success", description = "Registro vigente")
        ATIVO("A"),
        DESLIGADO("D");

        private final String code;

        SituacaoTypedEnum(String code) {
            this.code = code;
        }

        @com.fasterxml.jackson.annotation.JsonValue
        public String getCode() {
            return code;
        }
    }

    private enum RegimePrevidenciaComLabel {
        RPPS("Regime Próprio"),
        RGPS("Regime Geral");

        private final String label;

        RegimePrevidenciaComLabel(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private static class TypedOptionsDummy {
        @UISchema(
                label = "Natureza",
                controlType = FieldControlType.SELECT,
                optionItems = {
                        @org.praxisplatform.uischema.annotation.UiOption(
                                value = "VANTAGEM",
                                label = "Vantagem Salarial",
                                icon = "add_circle",
                                tone = org.praxisplatform.uischema.annotation.QuickFilterTone.SUCCESS,
                                description = "Verba de acréscimo remuneratório"
                        ),
                        @org.praxisplatform.uischema.annotation.UiOption(
                                value = "BLOQUEADA",
                                label = "Rubrica Suspensa",
                                disabled = true
                        )
                }
        )
        public String natureza;

        @UISchema(
                label = "Situação",
                controlType = FieldControlType.SELECT,
                optionEnum = SituacaoTypedEnum.class
        )
        public String situacaoCodigo;

        @UISchema(
                label = "Regimes",
                controlType = FieldControlType.MULTI_SELECT,
                optionEnum = RegimePrevidenciaComLabel.class
        )
        public List<String> regimesIn;

        @UISchema(
                label = "Controle de vagas",
                type = FieldDataType.BOOLEAN,
                controlType = FieldControlType.SELECT,
                optionItems = {
                        @org.praxisplatform.uischema.annotation.UiOption(value = "true", label = "Sim"),
                        @org.praxisplatform.uischema.annotation.UiOption(value = "false", label = "Não")
                }
        )
        public Boolean controleVagas;

        @UISchema(
                label = "Nacionalidade",
                type = FieldDataType.NUMBER,
                controlType = FieldControlType.SELECT,
                optionItems = {
                        @org.praxisplatform.uischema.annotation.UiOption(value = "10", label = "Brasileira Nata"),
                        @org.praxisplatform.uischema.annotation.UiOption(value = "20", label = "Brasileira Naturalizada")
                }
        )
        public Integer nacionalidade;
    }

    @Test
    void shouldMaterializeTypedOptionItemsAndOptionEnumIntoCanonicalXUiOptions() {
        io.swagger.v3.core.converter.ModelConverters converters = new io.swagger.v3.core.converter.ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(new ObjectMapper()));
        Schema<?> schema = converters.resolveAsResolvedSchema(
                new io.swagger.v3.core.converter.AnnotatedType(TypedOptionsDummy.class).resolveAsRef(false)
        ).schema;

        Schema<?> naturezaSchema = (Schema<?>) schema.getProperties().get("natureza");
        Map<String, Object> naturezaUi = getXui(naturezaSchema);
        var naturezaOpts = new ObjectMapper().convertValue(
                naturezaUi.get("options"),
                com.fasterxml.jackson.databind.node.ArrayNode.class
        );
        assertEquals(2, naturezaOpts.size());
        assertEquals("VANTAGEM", naturezaOpts.get(0).path("value").asText());
        assertEquals("Vantagem Salarial", naturezaOpts.get(0).path("label").asText());
        assertEquals("add_circle", naturezaOpts.get(0).path("icon").asText());
        assertEquals("success", naturezaOpts.get(0).path("tone").asText());
        assertEquals("Verba de acréscimo remuneratório", naturezaOpts.get(0).path("description").asText());
        assertFalse(naturezaOpts.get(0).has("disabled"));
        assertTrue(naturezaOpts.get(1).path("disabled").asBoolean());

        Schema<?> sitSchema = (Schema<?>) schema.getProperties().get("situacaoCodigo");
        var sitOpts = new ObjectMapper().convertValue(
                getXui(sitSchema).get("options"),
                com.fasterxml.jackson.databind.node.ArrayNode.class
        );
        assertEquals(2, sitOpts.size());
        assertEquals("A", sitOpts.get(0).path("value").asText());
        assertEquals("Ativo no Órgão", sitOpts.get(0).path("label").asText());
        assertEquals("check_circle", sitOpts.get(0).path("icon").asText());
        assertEquals("success", sitOpts.get(0).path("tone").asText());
        assertEquals("D", sitOpts.get(1).path("value").asText());
        assertEquals("Desligado", sitOpts.get(1).path("label").asText());

        Schema<?> regimesSchema = (Schema<?>) schema.getProperties().get("regimesIn");
        var regimesOpts = new ObjectMapper().convertValue(
                getXui(regimesSchema).get("options"),
                com.fasterxml.jackson.databind.node.ArrayNode.class
        );
        assertEquals(2, regimesOpts.size());
        assertEquals("RPPS", regimesOpts.get(0).path("value").asText());
        assertEquals("Regime Próprio", regimesOpts.get(0).path("label").asText());
        assertEquals("RGPS", regimesOpts.get(1).path("value").asText());
        assertEquals("Regime Geral", regimesOpts.get(1).path("label").asText());

        Schema<?> boolSchema = (Schema<?>) schema.getProperties().get("controleVagas");
        var boolOpts = new ObjectMapper().convertValue(
                getXui(boolSchema).get("options"),
                com.fasterxml.jackson.databind.node.ArrayNode.class
        );
        assertTrue(boolOpts.get(0).path("value").isBoolean());
        assertTrue(boolOpts.get(0).path("value").asBoolean());
        assertTrue(boolOpts.get(1).path("value").isBoolean());
        assertFalse(boolOpts.get(1).path("value").asBoolean());

        Schema<?> intSchema = (Schema<?>) schema.getProperties().get("nacionalidade");
        var intOpts = new ObjectMapper().convertValue(
                getXui(intSchema).get("options"),
                com.fasterxml.jackson.databind.node.ArrayNode.class
        );
        assertTrue(intOpts.get(0).path("value").isIntegralNumber());
        assertEquals(10, intOpts.get(0).path("value").asInt());
        assertEquals("Brasileira Nata", intOpts.get(0).path("label").asText());
    }

    private static class AutoPromotedScalarOptionsDummy {
        @UISchema(
                label = "Regime",
                optionItems = {
                        @org.praxisplatform.uischema.annotation.UiOption(value = "STATUTORY", label = "Statutory"),
                        @org.praxisplatform.uischema.annotation.UiOption(value = "CONTRACT", label = "Contract")
                }
        )
        public String employmentRegime;

        @UISchema(
                label = "Grade Code",
                type = FieldDataType.NUMBER,
                optionItems = {
                        @org.praxisplatform.uischema.annotation.UiOption(value = "1", label = "Grade I"),
                        @org.praxisplatform.uischema.annotation.UiOption(value = "2", label = "Grade II")
                }
        )
        public Integer gradeCode;

        @UISchema(
                label = "Explicit Radio",
                controlType = FieldControlType.RADIO,
                optionItems = {
                        @org.praxisplatform.uischema.annotation.UiOption(value = "A", label = "Alpha"),
                        @org.praxisplatform.uischema.annotation.UiOption(value = "B", label = "Beta")
                }
        )
        public String explicitRadio;

        @UISchema(
                label = "Phone Type",
                optionItems = {
                        @org.praxisplatform.uischema.annotation.UiOption(value = "MOBILE", label = "Mobile"),
                        @org.praxisplatform.uischema.annotation.UiOption(value = "LANDLINE", label = "Landline")
                }
        )
        public String phoneType;

        @UISchema(
                label = "Explicit Input",
                controlType = FieldControlType.INPUT,
                optionItems = {
                        @org.praxisplatform.uischema.annotation.UiOption(value = "X", label = "Option X")
                }
        )
        public String explicitInput;
    }

    @Test
    void shouldPromoteScalarWithExplicitStaticOptionsToSelectWhenControlTypeIsAuto() throws Exception {
        io.swagger.v3.core.converter.ModelConverters converters = new io.swagger.v3.core.converter.ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(new ObjectMapper()));
        Schema<?> schema = converters.resolveAsResolvedSchema(
                new io.swagger.v3.core.converter.AnnotatedType(AutoPromotedScalarOptionsDummy.class).resolveAsRef(false)
        ).schema;

        assertEquals(
                FieldControlType.SELECT.getValue(),
                getXui((Schema<?>) schema.getProperties().get("employmentRegime")).get("controlType")
        );
        assertEquals(
                FieldControlType.SELECT.getValue(),
                getXui((Schema<?>) schema.getProperties().get("gradeCode")).get("controlType")
        );
        assertEquals(
                FieldControlType.SELECT.getValue(),
                getXui((Schema<?>) schema.getProperties().get("phoneType")).get("controlType")
        );
        assertEquals(
                FieldControlType.RADIO.getValue(),
                getXui((Schema<?>) schema.getProperties().get("explicitRadio")).get("controlType")
        );
        assertEquals(
                FieldControlType.INPUT.getValue(),
                getXui((Schema<?>) schema.getProperties().get("explicitInput")).get("controlType")
        );

        Schema<?> withOptionSource = new Schema<>().type("string");
        withOptionSource.setName("departmentCode");
        java.util.Map<String, Object> seededXui = new java.util.LinkedHashMap<>();
        seededXui.put("optionSource", Map.of("key", "departments", "type", "RESOURCE_ENTITY"));
        withOptionSource.addExtension("x-ui", seededXui);

        UISchema phoneOptions = AutoPromotedScalarOptionsDummy.class.getDeclaredField("phoneType")
                .getAnnotation(UISchema.class);
        new CustomOpenApiResolver(new ObjectMapper()).applyBeanValidatorAnnotations(
                withOptionSource,
                new Annotation[] { phoneOptions },
                null,
                false
        );
        assertEquals(FieldControlType.INPUT.getValue(), getXui(withOptionSource).get("controlType"));
    }

    static class YearAndFractionContractDummy {
        @UISchema(numericFormat = NumericFormat.YEAR)
        public Integer exercicio;

        @UISchema(numericFormat = NumericFormat.FRACTION)
        public java.math.BigDecimal percentualLimiteMaximoLrf;
    }

    @Test
    void shouldEmitUngroupedYearAndPercentageFractionValuePresentation() {
        io.swagger.v3.core.converter.ModelConverters converters = new io.swagger.v3.core.converter.ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(new ObjectMapper()));
        Schema<?> schema = converters.resolveAsResolvedSchema(
                new io.swagger.v3.core.converter.AnnotatedType(YearAndFractionContractDummy.class).resolveAsRef(false)
        ).schema;

        Map<String, Object> yearXui = getXui((Schema<?>) schema.getProperties().get("exercicio"));
        assertEquals("year", yearXui.get(FieldConfigProperties.NUMERIC_FORMAT.getValue()));
        @SuppressWarnings("unchecked")
        Map<String, Object> yearPresentation =
                (Map<String, Object>) yearXui.get(FieldConfigProperties.VALUE_PRESENTATION.getValue());
        assertNotNull(yearPresentation);
        assertEquals("number", yearPresentation.get("type"));
        @SuppressWarnings("unchecked")
        Map<String, Object> yearNumberConfig = (Map<String, Object>) yearPresentation.get("number");
        assertNotNull(yearNumberConfig);
        assertEquals(Boolean.FALSE, yearNumberConfig.get("useGrouping"));
        assertEquals(0, yearNumberConfig.get("defaultPrecision"));

        Map<String, Object> fractionXui =
                getXui((Schema<?>) schema.getProperties().get("percentualLimiteMaximoLrf"));
        assertEquals("fraction", fractionXui.get(FieldConfigProperties.NUMERIC_FORMAT.getValue()));
        @SuppressWarnings("unchecked")
        Map<String, Object> fractionPresentation =
                (Map<String, Object>) fractionXui.get(FieldConfigProperties.VALUE_PRESENTATION.getValue());
        assertNotNull(fractionPresentation);
        assertEquals("percentage", fractionPresentation.get("type"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> getXui(Schema<?> property) {
        assertNotNull(property.getExtensions(), "Extensions should not be null");
        Object xui = property.getExtensions().get("x-ui");
        assertNotNull(xui, "x-ui extension should be present");
        assertTrue(xui instanceof Map, "x-ui should be a Map");
        return (Map<String, Object>) xui;
    }
}
