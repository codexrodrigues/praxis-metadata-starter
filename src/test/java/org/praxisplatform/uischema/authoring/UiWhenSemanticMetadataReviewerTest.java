package org.praxisplatform.uischema.authoring;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonValue;
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.ConditionMatch;
import org.praxisplatform.uischema.annotation.ConditionOperator;
import org.praxisplatform.uischema.annotation.QuickFilterTone;
import org.praxisplatform.uischema.annotation.UiCondition;
import org.praxisplatform.uischema.annotation.UiConditionEffect;
import org.praxisplatform.uischema.annotation.UiOption;
import org.praxisplatform.uischema.annotation.UiWhen;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.option.PraxisUiOptionEnum;
import org.praxisplatform.uischema.validation.InvalidDomainExpressionException;
import org.praxisplatform.uischema.validation.PraxisExpressionStaticValidator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiWhenSemanticMetadataReviewerTest {

    private final SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

    enum WorkerKind implements PraxisUiOptionEnum {
        EMPLOYEE("EMPLOYEE", "Empregado"),
        CONTRACTOR("CONTRACTOR", "Contratado");

        private final String value;
        private final String label;

        WorkerKind(String value, String label) {
            this.value = value;
            this.label = label;
        }

        @Override
        public String value() {
            return value;
        }

        @Override
        public String label() {
            return label;
        }
    }

    enum NumericPriority {
        LOW(1),
        HIGH(2);

        private final int code;

        NumericPriority(int code) {
            this.code = code;
        }

        @JsonValue
        public int getCode() {
            return code;
        }
    }

    enum FieldAnnotatedNumericPriority {
        STANDARD(10),
        URGENT(20);

        @JsonValue
        private final int code;

        FieldAnnotatedNumericPriority(int code) {
            this.code = code;
        }
    }

    static class BaseInheritanceDTO {
        @Schema(description = "Status base herdado pela subclasse.")
        @UISchema(label = "Status", readOnly = true)
        private String status;

        public String getStatus() {
            return status;
        }
    }

    static class SubclassOverrideDTO extends BaseInheritanceDTO {
        private String internalGetterHidden;
        private String rawGetterCode;
        public Long targetTagId;
        public List<Long> tagIds;
        public FieldAnnotatedNumericPriority fieldPriority;

        @Override
        @UiWhen(effects = UiConditionEffect.READ_ONLY, field = "getterWireCode", operator = ConditionOperator.IS_BLANK)
        @UISchema(label = "Status editavel", readOnly = false)
        public String getStatus() {
            return super.getStatus();
        }

        @JsonIgnore
        public String getInternalGetterHidden() {
            return internalGetterHidden;
        }

        @JsonProperty("getterWireCode")
        @Schema(description = "Codigo serializado via getter.")
        @UISchema(label = "Codigo getter")
        public String getRawGetterCode() {
            return rawGetterCode;
        }

        @Schema(description = "Detalhe valido com CONTAINS usando valueField em colecao e @JsonValue em field.")
        @UiWhen(
                effects = UiConditionEffect.DISPLAY,
                conditions = {
                        @UiCondition(field = "tagIds", operator = ConditionOperator.CONTAINS, valueField = "targetTagId"),
                        @UiCondition(field = "fieldPriority", number = 20)
                }
        )
        @UISchema(label = "Detalhe")
        public String detail;
    }

    static class SubclassErrorFixturesDTO extends SubclassOverrideDTO {
        @Schema(description = "Referencia getter ignorado via @JsonIgnore.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "internalGetterHidden", values = "X")
        @UISchema(label = "Ref ignorada")
        public String refsIgnoredGetter;

        @Schema(description = "Referencia nome Java antigo substituido no getter.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "rawGetterCode", values = "X")
        @UISchema(label = "Ref nome antigo")
        public String refsStaleGetterJavaName;

        @Schema(description = "Referencia numeric field com values() string.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "targetTagId", values = "100")
        @UISchema(label = "String em Long")
        public String stringOnLongField;

        @Schema(description = "Scalar EQUALS em Collection.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "tagIds", number = 1)
        @UISchema(label = "Equals em List")
        public String scalarEqualsOnCollection;
    }
    public static class AddressDTO {
        @Schema(description = "Codigo ISO do pais de residencia fiscal do contratado.")
        @UISchema(label = "Pais")
        public String countryCode;
    }

    public static class ValidWorkforceContractDTO {
        @Schema(description = "Identificador unico do contrato de trabalho na plataforma.")
        @UISchema(label = "ID")
        public Long id;

        @Schema(description = "Tipo de vinculo operacional adotado para o colaborador.")
        @UISchema(label = "Tipo de vinculo", controlType = FieldControlType.SELECT, optionEnum = WorkerKind.class)
        public WorkerKind workerKind;

        @Schema(description = "Prioridade numerica da solicitacao contratual.")
        @UISchema(label = "Prioridade")
        public NumericPriority priority;

        @Schema(description = "Canal de contato preferencial configurado para notificacoes.")
        @UISchema(
                label = "Canal",
                controlType = FieldControlType.SELECT,
                optionItems = {
                        @UiOption(value = "EMAIL", label = "E-mail", tone = QuickFilterTone.INFO),
                        @UiOption(value = "SMS", label = "SMS", tone = QuickFilterTone.NEUTRAL)
                }
        )
        public String contactChannel;

        @Schema(description = "Lista de identificadores de etiquetas aplicadas ao contrato.")
        @UISchema(label = "Etiquetas")
        public List<Long> tagIds;

        @Schema(description = "Data de inicio prevista para vigencia do contrato.")
        @UISchema(label = "Inicio previsto")
        public LocalDate startDate;

        @JsonProperty("wireRegionCode")
        @Schema(description = "Codigo regional publicado no payload JSON do contrato.")
        @UISchema(label = "Regiao")
        public String javaRegionCode;

        @Schema(description = "Endereco fiscal vinculado ao contrato.")
        @UISchema(label = "Endereco")
        public AddressDTO address;

        @Schema(description = "Numero fiscal da empresa contratada exigido para prestadores externos.")
        @UiWhen(effects = {UiConditionEffect.DISPLAY, UiConditionEffect.REQUIRED}, field = "workerKind", values = "CONTRACTOR")
        @UiWhen(effects = UiConditionEffect.READ_ONLY, field = "id", operator = ConditionOperator.IS_NOT_NULL)
        @UISchema(label = "CNPJ da contratada")
        public String vendorTaxId;

        @Schema(description = "Resumo de escalacao habilitado para prioridade alta e etiqueta 42 no Brasil.")
        @UiWhen(
                effects = UiConditionEffect.DISPLAY,
                match = ConditionMatch.ALL,
                conditions = {
                        @UiCondition(field = "priority", number = 2),
                        @UiCondition(field = "tagIds", operator = ConditionOperator.CONTAINS, number = 42),
                        @UiCondition(field = "address.countryCode", values = "BR"),
                        @UiCondition(field = "wireRegionCode", operator = ConditionOperator.STARTS_WITH, values = "SUL"),
                        @UiCondition(field = "startDate", operator = ConditionOperator.GREATER_THAN_OR_EQUALS, values = "2026-01-01")
                }
        )
        @UISchema(label = "Resumo de escalacao")
        public String escalationSummary;

        @Schema(description = "Regra complexa de tempo de servico mantida em JSON Logic sem alerta de simplificacao.")
        @UISchema(
                label = "Elegibilidade senior",
                conditionalDisplay = "{\">=\":[{\"yearsSince\":[{\"var\":\"startDate\"}]},5]}"
        )
        public String seniorEligibility;
    }

    record ValidWorkforceRecordDTO(
            @Schema(description = "Situacao operacional do contrato.")
            @UISchema(label = "Situacao")
            String status,

            @Schema(description = "Motivo de encerramento bloqueado quando encerrado.")
            @UiWhen(effects = UiConditionEffect.READ_ONLY, field = "status", values = "CLOSED")
            @UISchema(label = "Motivo")
            String closureReason
    ) {
    }

    static class StructuralErrorFixturesDTO {
        @Schema(description = "Tipo de pessoa.")
        @UISchema(label = "Tipo")
        WorkerKind workerKind;

        @Schema(description = "Numero de documento.")
        @UISchema(label = "Documento")
        String documentNumber;

        @Schema(description = "Indicador ativo.")
        @UISchema(label = "Ativo")
        Boolean active;

        @Schema(description = "Valor monetario.")
        @UISchema(label = "Valor")
        BigDecimal amount;

        @Schema(description = "Prioridade.")
        @UISchema(label = "Prioridade")
        NumericPriority priority;

        @JsonProperty("wireCode")
        @Schema(description = "Codigo serializado.")
        @UISchema(label = "Codigo")
        String javaCode;

        @Schema(description = "Campo com efeitos vazios.")
        @UiWhen(effects = {}, field = "documentNumber", operator = ConditionOperator.IS_NOT_BLANK)
        @UISchema(label = "A")
        String emptyEffects;

        @Schema(description = "Campo com efeitos duplicados.")
        @UiWhen(effects = {UiConditionEffect.DISPLAY, UiConditionEffect.DISPLAY}, field = "documentNumber", operator = ConditionOperator.IS_NOT_BLANK)
        @UISchema(label = "B")
        String duplicateEffects;

        @Schema(description = "Campo sem predicado.")
        @UiWhen(effects = UiConditionEffect.DISPLAY)
        @UISchema(label = "C")
        String missingPredicate;

        @Schema(description = "Campo com predicado ambiguo.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "documentNumber", conditions = @UiCondition(field = "documentNumber", values = "1"))
        @UISchema(label = "D")
        String ambiguousPredicate;

        @Schema(description = "Campo com field em branco no @UiCondition.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, conditions = @UiCondition(field = " ", values = "1"))
        @UISchema(label = "E")
        String blankConditionField;

        @Schema(description = "Campo referenciando nome Java substituido por @JsonProperty.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "javaCode", values = "X")
        @UISchema(label = "F")
        String supersededJavaNameRef;

        @Schema(description = "Campo com auto-referencia em READ_ONLY.")
        @UiWhen(effects = UiConditionEffect.READ_ONLY, field = "selfReadOnly", operator = ConditionOperator.IS_NOT_BLANK)
        @UISchema(label = "G")
        String selfReadOnly;

        @Schema(description = "Ciclo A -> B.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "cycleB", operator = ConditionOperator.TRUTHY)
        @UISchema(label = "Ciclo A")
        String cycleA;

        @Schema(description = "Ciclo B -> A.")
        @UiWhen(effects = UiConditionEffect.REQUIRED, field = "cycleA", operator = ConditionOperator.TRUTHY)
        @UISchema(label = "Ciclo B")
        String cycleB;

        @Schema(description = "Operador unario com literal.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "active", operator = ConditionOperator.TRUTHY, bool = true)
        @UISchema(label = "H")
        String unaryWithLiteral;

        @Schema(description = "Operador string em booleano.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "active", operator = ConditionOperator.STARTS_WITH, values = "t")
        @UISchema(label = "I")
        String stringOpOnBoolean;

        @Schema(description = "Literal bool em BigDecimal.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "amount", bool = true)
        @UISchema(label = "J")
        String boolOnDecimal;

        @Schema(description = "Enum string desconhecido.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "workerKind", values = "UNKNOWN_KIND")
        @UISchema(label = "K")
        String unknownStringEnum;

        @Schema(description = "Enum numerico desconhecido.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "priority", number = 99)
        @UISchema(label = "L")
        String unknownNumericEnum;

        @Schema(description = "Conflito com @UISchema legado e extraProperties.")
        @UiWhen(effects = {UiConditionEffect.DISPLAY, UiConditionEffect.READ_ONLY}, field = "documentNumber", operator = ConditionOperator.IS_NOT_BLANK)
        @UISchema(
                label = "M",
                conditionalDisplay = "{\"===\":[{\"var\":\"documentNumber\"},\"1\"]}",
                extraProperties = @ExtensionProperty(name = "conditionalReadOnly", value = "{\"===\":[{\"var\":\"documentNumber\"},\"1\"]}")
        )
        String conflictsWithLegacyAndExtra;

        @Schema(description = "JSON invalido nos atributos legados do @UISchema.")
        @UISchema(
                label = "N",
                conditionalDisplay = "{not-json",
                conditionalRequired = "{\"unknownOp\":[{\"var\":\"documentNumber\"},\"1\"]}"
        )
        String invalidLegacyStrings;

        @Schema(description = "Operador IN em booleano deve falhar.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "active", operator = ConditionOperator.IN, bool = {true, false})
        @UISchema(label = "O")
        String inOnBoolean;
    }

    static class WarningFixturesDTO implements GenericFilterDTO {
        @Schema(description = "Canal fechado.")
        @UISchema(
                label = "Canal",
                controlType = FieldControlType.SELECT,
                optionItems = @UiOption(value = "EMAIL", label = "E-mail")
        )
        String channel;

        @Schema(description = "Instante com offset.")
        @UISchema(label = "Atualizado em")
        OffsetDateTime updatedAt;

        @Schema(description = "Campo condicional com multiplos avisos de coerencia.")
        @NotNull
        @UiWhen(effects = UiConditionEffect.REQUIRED, field = "channel", values = "PAGER")
        @UiWhen(effects = UiConditionEffect.READ_ONLY, field = "channel", operator = ConditionOperator.IS_NOT_BLANK)
        @UiWhen(effects = UiConditionEffect.READ_ONLY, field = "updatedAt", operator = ConditionOperator.GREATER_THAN, values = "2026-01-01T00:00:00Z")
        @UiWhen(effects = UiConditionEffect.DISPLAY, match = ConditionMatch.ANY, conditions = @UiCondition(field = "channel", values = "EMAIL"))
        @UISchema(label = "Campo avisos", readOnly = true, hidden = true)
        String warningTarget;

        @Schema(description = "Expressao simples com prefixo legado form.")
        @UISchema(
                label = "Legado simples",
                conditionalDisplay = "{\"===\":[{\"var\":\"form.channel\"},\"EMAIL\"]}",
                conditionalRequired = "{\"===\":[{\"var\":\"form.channel\"},\"SMS\"]}"
        )
        String simpleLegacyPrefix;

        @Schema(description = "Conflito com @UiWhen nao deve duplicar prefer-typed-annotation.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "channel", values = "EMAIL")
        @UISchema(
                label = "Conflito sem prefer",
                conditionalDisplay = "{\"===\":[{\"var\":\"channel\"},\"EMAIL\"]}"
        )
        String conflictWithoutPreferWarning;

        @Schema(description = "Array IN misto nao representavel por @UiWhen nao deve disparar prefer-typed.")
        @UISchema(
                label = "Mixed IN",
                conditionalDisplay = "{\"in\":[{\"var\":\"channel\"},[\"A\",1]]}"
        )
        String mixedTypeInExpression;

        @Schema(description = "Expressao complexa com aritmetica e nested mix nao deve gerar prefer-typed-annotation.")
        @UISchema(
                label = "Complexa",
                conditionalDisplay = "{\"and\":[{\"or\":[{\"===\":[{\"var\":\"channel\"},\"EMAIL\"]},{\"===\":[{\"var\":\"channel\"},\"SMS\"]}]},{\">\":[{\"+\":[1,2]},2]}]}"
        )
        String complexExpression;
    }

    public static class BrokenExpressionValidatorDTO {
        @Schema(description = "Campo valido.")
        @UISchema(label = "Status")
        public String status;

        @Schema(description = "Campo com @UiWhen apontando para variavel inexistente.")
        @UiWhen(effects = UiConditionEffect.DISPLAY, field = "nonExistentField", values = "OK")
        @UISchema(label = "Detalhe", conditionalReadOnly = "{\"===\":[{\"var\":\"missingReadOnlyVar\"},\"LOCKED\"]}")
        public String detail;
    }

    @Test
    void acceptsValidNeutralDtoAndJavaRecordWithZeroUiWhenIssues() {
        SemanticMetadataReviewReport dtoReport = reviewer.review(ValidWorkforceContractDTO.class);
        List<SemanticMetadataReviewIssue> dtoUiWhenIssues = dtoReport.issues().stream()
                .filter(i -> i.code().startsWith("uiwhen-") || i.code().startsWith("uischema-conditional-"))
                .toList();
        assertTrue(dtoUiWhenIssues.isEmpty(), dtoUiWhenIssues.toString());

        SemanticMetadataReviewReport recordReport = reviewer.review(ValidWorkforceRecordDTO.class);
        List<SemanticMetadataReviewIssue> recordUiWhenIssues = recordReport.issues().stream()
                .filter(i -> i.code().startsWith("uiwhen-") || i.code().startsWith("uischema-conditional-"))
                .toList();
        assertTrue(recordUiWhenIssues.isEmpty(), recordUiWhenIssues.toString());

        new PraxisExpressionStaticValidator().validateDtoClass(ValidWorkforceContractDTO.class, true);
        new PraxisExpressionStaticValidator().validateDtoClass(ValidWorkforceRecordDTO.class, true);

        SemanticMetadataReviewReport subReport = reviewer.review(SubclassOverrideDTO.class);
        List<SemanticMetadataReviewIssue> subUiWhenIssues = subReport.issues().stream()
                .filter(i -> i.code().startsWith("uiwhen-") || i.code().startsWith("uischema-conditional-"))
                .toList();
        assertTrue(subUiWhenIssues.isEmpty(), subUiWhenIssues.toString());
    }

    @Test
    void reportsAllExpectedErrorCodesOnInvalidConditionalFixtures() {
        SemanticMetadataReviewReport report = reviewer.review(StructuralErrorFixturesDTO.class);
        Set<String> codes = report.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());

        assertTrue(report.hasErrors());
        assertTrue(codes.contains("uiwhen-effects-empty"), codes.toString());
        assertTrue(codes.contains("uiwhen-effects-duplicate"), codes.toString());
        assertTrue(codes.contains("uiwhen-predicate-missing"), codes.toString());
        assertTrue(codes.contains("uiwhen-predicate-ambiguous"), codes.toString());
        assertTrue(codes.contains("uiwhen-field-blank"), codes.toString());
        assertTrue(codes.contains("uiwhen-field-unknown"), codes.toString());
        assertTrue(codes.contains("uiwhen-self-reference"), codes.toString());
        assertTrue(codes.contains("uiwhen-dependency-cycle"), codes.toString());
        assertTrue(codes.contains("uiwhen-operator-value-mismatch"), codes.toString());
        assertTrue(codes.contains("uiwhen-operator-type-incompatible"), codes.toString());
        assertTrue(codes.contains("uiwhen-value-type-incompatible"), codes.toString());
        assertTrue(codes.contains("uiwhen-enum-value-unknown"), codes.toString());
        assertTrue(codes.contains("uiwhen-legacy-conflict"), codes.toString());
        assertTrue(codes.contains("uiwhen-extra-property-conflict"), codes.toString());
        assertTrue(codes.contains("uischema-conditional-display-invalid"), codes.toString());
        assertTrue(codes.contains("uischema-conditional-required-invalid"), codes.toString());

        // Verify @JsonProperty superseded Java field hint appears cleanly.
        assertTrue(report.issues().stream()
                .anyMatch(i -> "uiwhen-field-unknown".equals(i.code())
                        && "supersededJavaNameRef".equals(i.fieldName())
                        && i.message().contains("wireCode")),
                report.issues().toString());

        SemanticMetadataReviewReport subErrorReport = reviewer.review(SubclassErrorFixturesDTO.class);
        assertTrue(subErrorReport.issues().stream()
                .anyMatch(i -> "uiwhen-field-unknown".equals(i.code()) && "refsIgnoredGetter".equals(i.fieldName())),
                subErrorReport.issues().toString());
        assertTrue(subErrorReport.issues().stream()
                .anyMatch(i -> "uiwhen-field-unknown".equals(i.code())
                        && "refsStaleGetterJavaName".equals(i.fieldName())
                        && i.message().contains("getterWireCode")),
                subErrorReport.issues().toString());
        assertTrue(subErrorReport.issues().stream()
                .anyMatch(i -> "uiwhen-value-type-incompatible".equals(i.code()) && "stringOnLongField".equals(i.fieldName())),
                subErrorReport.issues().toString());
        assertTrue(subErrorReport.issues().stream()
                .anyMatch(i -> "uiwhen-operator-type-incompatible".equals(i.code()) && "scalarEqualsOnCollection".equals(i.fieldName())),
                subErrorReport.issues().toString());
    }

    @Test
    void reportsCoherenceAndPreferTypedWarningsWithoutFalsePositivesOnComplexJsonLogic() {
        SemanticMetadataReviewReport report = reviewer.review(WarningFixturesDTO.class);
        Set<String> codes = report.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());

        assertTrue(codes.contains("uiwhen-option-value-unknown"), codes.toString());
        assertTrue(codes.contains("uiwhen-temporal-offset-comparison"), codes.toString());
        assertTrue(codes.contains("uiwhen-required-redundant-with-unconditional"), codes.toString());
        assertTrue(codes.contains("uiwhen-readonly-redundant-with-unconditional"), codes.toString());
        assertTrue(codes.contains("uiwhen-display-conflicts-with-unconditional-hidden"), codes.toString());
        assertTrue(codes.contains("uiwhen-redundant-match-on-single-clause"), codes.toString());
        assertTrue(codes.contains("uiwhen-stacked-readonly-implicit-and"), codes.toString());
        assertTrue(codes.contains("uiwhen-effect-unusual-on-filter-dto"), codes.toString());
        assertTrue(codes.contains("uischema-conditional-legacy-form-prefix"), codes.toString());
        assertTrue(codes.contains("uiwhen-prefer-typed-annotation"), codes.toString());

        // Complex expression with nested mixed tree + arithmetic must NOT emit uiwhen-prefer-typed-annotation.
        assertFalse(report.issues().stream()
                .anyMatch(i -> "complexExpression".equals(i.fieldName())
                        && "uiwhen-prefer-typed-annotation".equals(i.code())));

        // Mixed-type array in IN and already-conflicting effect must NOT emit uiwhen-prefer-typed-annotation.
        assertFalse(report.issues().stream()
                .anyMatch(i -> "mixedTypeInExpression".equals(i.fieldName())
                        && "uiwhen-prefer-typed-annotation".equals(i.code())));
        assertFalse(report.issues().stream()
                .anyMatch(i -> "conflictWithoutPreferWarning".equals(i.fieldName())
                        && "uiwhen-prefer-typed-annotation".equals(i.code())));
        assertTrue(report.issues().stream()
                .anyMatch(i -> "conflictWithoutPreferWarning".equals(i.fieldName())
                        && "uiwhen-legacy-conflict".equals(i.code())));
        assertTrue(report.issues().stream()
                .filter(i -> "simpleLegacyPrefix".equals(i.fieldName())
                        && "uischema-conditional-legacy-form-prefix".equals(i.code()))
                .count() == 2);
    }

    @Test
    void expressionStaticValidatorCatchesUnknownVariablesInTopLevelConditionals() {
        PraxisExpressionStaticValidator validator = new PraxisExpressionStaticValidator();
        InvalidDomainExpressionException ex = assertThrows(
                InvalidDomainExpressionException.class,
                () -> validator.validateDtoClass(BrokenExpressionValidatorDTO.class, true)
        );
        assertTrue(ex.getMessage().contains("nonExistentField"), ex.getMessage());
        assertTrue(ex.getMessage().contains("missingReadOnlyVar"), ex.getMessage());
    }
}
