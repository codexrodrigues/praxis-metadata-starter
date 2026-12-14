package org.praxisplatform.uischema.extension;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.media.DateSchema;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.ValidationProperties;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DateFieldUISchemaTest {

    private CustomOpenApiResolver resolver;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        resolver = new CustomOpenApiResolver(objectMapper);
    }

    @Test
    void testDateFieldWithCorrectControlType() {
        // Criar um schema de data similar ao FuncionarioDTO.dataAdmissao
        Schema<String> dateSchema = new Schema<>();
        dateSchema.setType("string");
        dateSchema.setFormat("date");
        dateSchema.setDescription("Data de admissão do funcionário");

        // Simular anotação UISchema
        UISchema uiSchemaAnnotation = new UISchema() {
            @Override
            public Class<? extends java.lang.annotation.Annotation> annotationType() {
                return UISchema.class;
            }
            // Implementar outros métodos com valores padrão
            @Override public UISchemaPreset preset() { return UISchemaPreset.NONE; }
            @Override public String description() { return ""; }
            @Override public String example() { return ""; }
            @Override public String name() { return ""; }
            @Override public String label() { return ""; }
            @Override public FieldDataType type() { return FieldDataType.TEXT; }
            @Override public FieldControlType controlType() { return FieldControlType.AUTO; }
            @Override public String placeholder() { return ""; }
            @Override public String defaultValue() { return ""; }
            @Override public String group() { return ""; }
            @Override public int order() { return 0; }
            @Override public String width() { return ""; }
            @Override public boolean isFlex() { return false; }
            @Override public String displayOrientation() { return ""; }
            @Override public boolean disabled() { return false; }
            @Override public boolean readOnly() { return false; }
            @Override public boolean multiple() { return false; }
            @Override public boolean editable() { return true; }
            @Override public String validationMode() { return ""; }
            @Override public boolean unique() { return false; }
            @Override public String mask() { return ""; }
            @Override public boolean sortable() { return true; }
            @Override public String sortPath() { return ""; }
            @Override public String conditionalRequired() { return ""; }
            @Override public String viewOnlyStyle() { return ""; }
            @Override public String validationTriggers() { return ""; }
            @Override public boolean hidden() { return false; }
            @Override public boolean tableHidden() { return false; }
            @Override public boolean formHidden() { return false; }
            @Override public boolean quickViewVisible() { return false; }
            @Override public int quickViewOrder() { return 0; }
            @Override public boolean filterable() { return false; }
            @Override public String[] visibleForAuthorities() { return new String[0]; }
            @Override public String[] editableForAuthorities() { return new String[0]; }
            @Override public String fieldAccessReason() { return ""; }
            @Override public String conditionalDisplay() { return ""; }
            @Override public String conditionalReadOnly() { return ""; }
            @Override public String dependsOn() { return ""; }
            @Override public String dependentField() { return ""; }
            @Override public boolean resetOnDependentChange() { return false; }
            @Override public boolean inlineEditing() { return false; }
            @Override public String transformValueFunction() { return ""; }
            @Override public int debounceTime() { return 0; }
            @Override public String helpText() { return ""; }
            @Override public String hint() { return ""; }
            @Override public String hiddenCondition() { return ""; }
            @Override public String tooltipOnHover() { return ""; }
            @Override public String icon() { return ""; }
            @Override public org.praxisplatform.uischema.IconPosition iconPosition() { return org.praxisplatform.uischema.IconPosition.LEFT; }
            @Override public String iconSize() { return ""; }
            @Override public String iconColor() { return ""; }
            @Override public String iconClass() { return ""; }
            @Override public String iconStyle() { return ""; }
            @Override public String iconFontSize() { return ""; }
            @Override public String iconTrue() { return ""; }
            @Override public String iconFalse() { return ""; }
            @Override public String tone() { return ""; }
            @Override public String toneTrue() { return ""; }
            @Override public String toneFalse() { return ""; }
            @Override public String labelTrue() { return ""; }
            @Override public String labelFalse() { return ""; }
            @Override public String valueField() { return ""; }
            @Override public String displayField() { return ""; }
            @Override public String endpoint() { return ""; }
            @Override public String emptyOptionText() { return ""; }
            @Override public org.praxisplatform.uischema.annotation.UiOption[] optionItems() { return new org.praxisplatform.uischema.annotation.UiOption[0]; }
            @Override public Class<?> optionEnum() { return Void.class; }
            @Override public String options() { return ""; }
            @Override public String filter() { return ""; }
            @Override public String filterOptions() { return ""; }
            @Override public org.praxisplatform.uischema.NumericFormat numericFormat() { return org.praxisplatform.uischema.NumericFormat.AUTO; }
            @Override public org.praxisplatform.uischema.DateGranularity defaultGranularity() { return org.praxisplatform.uischema.DateGranularity.AUTO; }
            @Override public int colSpan() { return 0; }
            @Override public String numericStep() { return ""; }
            @Override public String numericMin() { return ""; }
            @Override public String numericMax() { return ""; }
            @Override public String numericMaxLength() { return ""; }
            @Override public boolean required() { return false; }
            @Override public int minLength() { return 0; }
            @Override public int maxLength() { return 0; }
            @Override public String min() { return ""; }
            @Override public String max() { return ""; }
            @Override public org.praxisplatform.uischema.ValidationPattern pattern() { return org.praxisplatform.uischema.ValidationPattern.CUSTOM; }
            @Override public String requiredMessage() { return ""; }
            @Override public String minLengthMessage() { return ""; }
            @Override public String maxLengthMessage() { return ""; }
            @Override public String patternMessage() { return ""; }
            @Override public String rangeMessage() { return ""; }
            @Override public String customValidator() { return ""; }
            @Override public String asyncValidator() { return ""; }
            @Override public int minWords() { return 0; }
            @Override public org.praxisplatform.uischema.AllowedFileTypes allowedFileTypes() { return org.praxisplatform.uischema.AllowedFileTypes.ALL; }
            @Override public String maxFileSize() { return ""; }
            @Override public io.swagger.v3.oas.annotations.extensions.ExtensionProperty[] extraProperties() { return new io.swagger.v3.oas.annotations.extensions.ExtensionProperty[0]; }
        };

        // Aplicar anotações ao schema
        resolver.applyBeanValidatorAnnotations(dateSchema, new java.lang.annotation.Annotation[]{uiSchemaAnnotation}, null, true);

        // Verificar se o x-ui foi criado corretamente
        assertNotNull(dateSchema.getExtensions());
        assertTrue(dateSchema.getExtensions().containsKey("x-ui"));

        @SuppressWarnings("unchecked")
        Map<String, Object> xUi = (Map<String, Object>) dateSchema.getExtensions().get("x-ui");

        // Verificar se controlType foi definido corretamente como date-picker
        assertEquals(FieldControlType.DATE_PICKER.getValue(), xUi.get(FieldConfigProperties.CONTROL_TYPE.getValue()));

        // Verificar se o type foi definido corretamente como date
        assertEquals(FieldDataType.DATE.getValue(), xUi.get(FieldConfigProperties.TYPE.getValue()));

        // Verificar se o pattern de email NÃO está presente
        assertFalse(xUi.containsKey(ValidationProperties.PATTERN.getValue()));

        // Verificar se a mensagem de pattern inválido NÃO está presente
        assertFalse(xUi.containsKey(ValidationProperties.PATTERN_MESSAGE.getValue()));

        // Ou se está presente, não deve conter o pattern de email
        if (xUi.containsKey(ValidationProperties.PATTERN.getValue())) {
            String pattern = (String) xUi.get(ValidationProperties.PATTERN.getValue());
            assertNotEquals("^[\\w\\.-]+@[\\w\\.-]+\\.[a-zA-Z]{2,}$", pattern);
        }
    }
}
