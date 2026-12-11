package org.praxisplatform.uischema.authoring;

import io.swagger.v3.oas.annotations.media.Schema;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.AiTrainingUseMode;
import org.praxisplatform.uischema.annotation.AiUsagePolicy;
import org.praxisplatform.uischema.annotation.AiVisibilityMode;
import org.praxisplatform.uischema.annotation.DomainClassification;
import org.praxisplatform.uischema.annotation.DomainDataCategory;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainGovernanceKind;
import org.praxisplatform.uischema.annotation.DomainGovernancePreset;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;
import org.praxisplatform.uischema.fact.ResourceFact;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SemanticMetadataReviewerTest {

    @Test
    void excludesInternalStateOnlyWhenBothWireAndSchemaExplicitlyIgnoreIt() {
        var issues = new SemanticMetadataReviewer().review(InternalStateDTO.class).issues();
        assertTrue(issues.stream().noneMatch(i -> i.fieldName().equals("internal")));
        assertTrue(issues.stream().anyMatch(i -> i.fieldName().equals("hiddenOnly")));
        assertTrue(issues.stream().anyMatch(i -> i.fieldName().equals("publicWire")));
    }

    private static class InternalStateDTO {
        @Schema(hidden=true) @com.fasterxml.jackson.annotation.JsonIgnore private String internal;
        @Schema(hidden=true) private String hiddenOnly;
        @Schema(hidden=true) @com.fasterxml.jackson.annotation.JsonIgnore(false) private String publicWire;
    }

    @Test
    void acceptsDeliberateDescriptionsAndGovernedContextFields() {
        SemanticMetadataReviewReport report = new SemanticMetadataReviewer().review(GoodMetadataDTO.class);

        assertFalse(report.hasErrors());
        assertTrue(report.issues().isEmpty(), report.issues().toString());
    }

    @Test
    void flagsGeneratedLookingDescriptionsAndPrivateContextLeakage() {
        SemanticMetadataReviewReport report = new SemanticMetadataReviewer().review(BadMetadataDTO.class);
        Set<String> codes = report.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());

        assertTrue(report.hasErrors());
        assertTrue(codes.contains("schema-description-copies-ui-label"));
        assertTrue(codes.contains("schema-description-derived-from-field-name"));
        assertTrue(codes.contains("schema-description-missing"));
        assertTrue(codes.contains("preset-without-domain-description"));
        assertTrue(codes.contains("public-private-context-field-without-governance"));
    }

    @Test
    void reviewsInheritedDtoFields() {
        SemanticMetadataReviewReport report = new SemanticMetadataReviewer().review(ChildBadMetadataDTO.class);
        Set<String> inheritedIssueFields = report.issues().stream()
                .filter(issue -> issue.code().equals("public-private-context-field-without-governance"))
                .map(SemanticMetadataReviewIssue::fieldName)
                .collect(Collectors.toSet());

        assertTrue(inheritedIssueFields.contains("userId"));
    }

    @Test
    void reviewsJavaRecordDtosAndEditorialLabels() {
        SemanticMetadataReviewReport goodReport = new SemanticMetadataReviewer().review(GoodRecordDTO.class);
        assertFalse(goodReport.hasErrors(), goodReport.issues().toString());
        assertTrue(goodReport.issues().isEmpty(), goodReport.issues().toString());

        SemanticMetadataReviewReport badReport = new SemanticMetadataReviewer().review(BadEditorialRecordDTO.class);
        assertTrue(badReport.hasErrors());
        Set<String> codes = badReport.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(codes.contains("ui-label-looks-like-sentence"));
        assertTrue(codes.contains("sensitive-field-without-governance"));

        SemanticMetadataReviewIssue cpfWarning = badReport.issues().stream()
                .filter(i -> i.code().equals("sensitive-field-without-governance"))
                .findFirst()
                .orElseThrow();
        assertEquals(SemanticMetadataIssueSeverity.WARNING, cpfWarning.severity());
    }

    @Test
    void reviewsResourceFactEditorialQuality() {
        SemanticMetadataReviewReport goodFacts = new SemanticMetadataReviewer().reviewResourceFacts(GoodResourceFactHost.class);
        assertFalse(goodFacts.hasErrors(), goodFacts.issues().toString());

        SemanticMetadataReviewReport badFacts = new SemanticMetadataReviewer().reviewResourceFacts(BadResourceFactHost.class);
        assertTrue(badFacts.hasErrors());
        Set<String> codes = badFacts.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(codes.contains("resource-fact-description-missing"));
        assertTrue(codes.contains("resource-fact-label-missing"));
        assertTrue(codes.contains("resource-fact-label-looks-like-sentence"));
        assertTrue(codes.contains("resource-fact-threshold-range-inverted"));
        assertTrue(codes.contains("resource-fact-threshold-bounds-missing"));
        assertTrue(codes.contains("resource-fact-threshold-tone-missing"));
    }

    @Test
    void reviewsComputedGetterProperties() {
        SemanticMetadataReviewReport report = new SemanticMetadataReviewer().review(ComputedGetterDTO.class);
        assertTrue(report.hasErrors());
        Set<String> codes = report.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(codes.contains("schema-description-missing"));
        assertTrue(codes.contains("ui-label-looks-like-sentence"));
        assertTrue(codes.contains("sensitive-field-without-governance"));
        assertTrue(report.issues().stream().noneMatch(i -> i.fieldName().equals("taxaOcupacaoPct")));
    }

    @Test
    void reviewsStrictGovernanceAndLgpdArt11Tokens() {
        SemanticMetadataReviewReport strictReport =
                new SemanticMetadataReviewer().reviewStrictGovernance(LgpdSensitiveUnannotatedDTO.class);
        assertTrue(strictReport.hasErrors());
        Set<String> errorFields = strictReport.issues().stream()
                .filter(i -> i.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "sensitive-field-without-governance".equals(i.code()))
                .map(SemanticMetadataReviewIssue::fieldName)
                .collect(Collectors.toSet());
        assertTrue(errorFields.containsAll(Set.of("raca", "grupoSanguineo", "obsDeficiencia", "remuneracao")));
    }

    private record LgpdSensitiveUnannotatedDTO(
            @Schema(description = "Autodeclaracao etnico-racial do servidor para fins censitarios e de cotas.")
            @UISchema(label = "Raça/Cor")
            Integer raca,

            @Schema(description = "Tipagem sanguinea e fator Rh registrados no prontuario medico funcional.")
            @UISchema(label = "Grupo Sanguíneo")
            String grupoSanguineo,

            @Schema(description = "Laudo descritivo de restricoes e adaptacoes de acessibilidade da pessoa com deficiencia.")
            @UISchema(label = "Observação de Deficiência")
            String obsDeficiencia,

            @Schema(description = "Valor bruto da remuneracao mensal permanente do vinculo.")
            @UISchema(label = "Remuneração")
            Double remuneracao
    ) {}

    private static class ComputedGetterDTO {
        @Schema(description = "Percentual calculado de vagas ocupadas em relacao ao total de vagas autorizadas.")
        @UISchema(label = "Taxa de ocupação", readOnly = true)
        public Double getTaxaOcupacaoPct() {
            return 85.0;
        }

        @UISchema(label = "Este rotulo calculado tem mais de trinta e seis caracteres e ponto final.")
        public String getIndicadorSemDescricao() {
            return "ALERTA";
        }

        @Schema(description = "Grupo sanguineo retornado por getter calculado sem anotacao de governanca.")
        @UISchema(label = "Grupo Sanguíneo", readOnly = true)
        public String getGrupoSanguineo() {
            return "O+";
        }
    }

    private record GoodRecordDTO(
            @Schema(description = "Identificador funcional unico do cargo no quadro de pessoal.")
            @UISchema(label = "ID do cargo", controlType = FieldControlType.NUMERIC_TEXT_BOX)
            Long id,

            @DomainGovernance(
                    kind = DomainGovernanceKind.PRIVACY,
                    classification = DomainClassification.CONFIDENTIAL,
                    dataCategory = DomainDataCategory.PERSONAL,
                    aiUsage = @AiUsagePolicy(visibility = AiVisibilityMode.MASK, trainingUse = AiTrainingUseMode.DENY)
            )
            @Schema(description = "Cadastro de Pessoa Fisica do servidor titular usado na qualificacao cadastral.")
            @UISchema(label = "CPF", controlType = FieldControlType.CPF_CNPJ_INPUT)
            String cpf
    ) {}

    private record BadEditorialRecordDTO(
            @Schema(description = "Descricao detalhada do motivo de afastamento funcional do servidor.")
            @UISchema(label = "Descricao detalhada do motivo de afastamento funcional.")
            String motivoAfastamento,

            @Schema(description = "Cadastro de Pessoa Fisica do servidor titular sem anotacao de governanca.")
            @UISchema(label = "CPF")
            String cpf
    ) {}

    @ResourceFact(
            key = "deficit-vagas",
            resourceKey = "administracao-pessoal.cargos",
            label = "Déficit de vagas",
            description = "Quantidade de vagas ocupadas acima do limite legal autorizado para o cargo."
    )
    private static class GoodResourceFactHost {
        @ResourceFact(
                key = "ocupacao-percentual",
                resourceKey = "administracao-pessoal.cargos",
                label = "Taxa de ocupação",
                description = "Percentual de vagas preenchidas em relacao ao quadro autorizado."
        )
        public void computeFacts() {}
    }

    @ResourceFact(
            key = "sem-descricao",
            resourceKey = "administracao-pessoal.cargos",
            label = "Fato curto",
            description = ""
    )
    private static class BadResourceFactHost {
        @ResourceFact(
                key = "rotulo-longo",
                resourceKey = "administracao-pessoal.cargos",
                label = "Este rotulo tem mais de trinta e seis caracteres e ponto.",
                description = "Descricao valida do fato deterministico."
        )
        @ResourceFact(
                key = "sem-rotulo",
                resourceKey = "administracao-pessoal.cargos",
                label = "",
                description = "Descricao valida do segundo fato deterministico.",
                thresholds = {
                        @org.praxisplatform.uischema.annotation.Threshold(min = 90.0, max = 50.0, tone = ""),
                        @org.praxisplatform.uischema.annotation.Threshold(tone = "danger")
                }
        )
        public void computeFacts() {}
    }

    private static class GoodMetadataDTO {
        @Schema(description = "Codigo operacional usado pela folha para vincular a rubrica ao catalogo corporativo de pagamento.")
        @UISchema(label = "Codigo", preset = UISchemaPreset.ENTERPRISE_CODE)
        String codigo;

        @Schema(description = "Valor mensal previsto para calculo financeiro, apresentado como moeda sem alterar a regra de negocio.")
        @UISchema(label = "Valor", preset = UISchemaPreset.MONETARY_AMOUNT)
        Double valorMensal;

        @DomainGovernance(
                kind = DomainGovernanceKind.SECURITY,
                classification = DomainClassification.INTERNAL,
                dataCategory = DomainDataCategory.OPERATIONAL,
                aiUsage = @AiUsagePolicy(visibility = AiVisibilityMode.MASK, trainingUse = AiTrainingUseMode.DENY)
        )
        @Schema(description = "Identificador interno do tenant usado apenas para segregacao operacional e auditoria.")
        @UISchema(label = "Tenant", controlType = FieldControlType.INPUT)
        String tenantId;
    }

    private static class BadMetadataDTO {
        @Schema(description = "Codigo")
        @UISchema(label = "Codigo", preset = UISchemaPreset.ENTERPRISE_CODE)
        String codigo;

        @Schema(description = "Valor mensal")
        @UISchema(label = "Valor", preset = UISchemaPreset.MONETARY_AMOUNT)
        Double valorMensal;

        @UISchema(label = "Status", preset = UISchemaPreset.ENTERPRISE_STATUS)
        String status;

        @Schema(description = "User")
        String userId;
    }

    private static class BaseBadMetadataDTO {
        @Schema(description = "User")
        String userId;
    }

    private static class ChildBadMetadataDTO extends BaseBadMetadataDTO {
        @Schema(description = "Codigo operacional usado pela folha para vincular a rubrica ao catalogo corporativo de pagamento.")
        @UISchema(label = "Codigo", preset = UISchemaPreset.ENTERPRISE_CODE)
        String codigo;
    }

    @Test
    void flagsResourceIdentityOverlapMissingIdentityFieldsAndMissingReferenceValueFields() {
        SemanticMetadataReviewReport report = new SemanticMetadataReviewer().review(BadQuickViewIdentityDTO.class);
        assertTrue(report.hasErrors());
        Set<String> codes = report.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(codes.contains("quick-view-repeats-identity-field"));
        assertTrue(codes.contains("resource-identity-metadata-repeats-header-field"));
        assertTrue(codes.contains("resource-identity-field-missing"));
        assertTrue(codes.contains("resource-reference-value-field-missing"));
        assertTrue(codes.contains("uischema-group-case-divergence"));
        assertTrue(codes.contains("uischema-group-prefix-collision"));
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "nome",
            subtitleField = "subtituloInexistente",
            metadataFields = {"id", "situacao"}
    )
    private static class BadQuickViewIdentityDTO {
        @Schema(description = "Identificador unico do registro cadastral.")
        @UISchema(label = "ID", group = "endereco")
        Long id;

        @Schema(description = "Nome completo do registro para exibicao principal.")
        @UISchema(label = "Nome", group = "Endereço")
        String nome;

        @Schema(description = "Situacao operacional do registro no ciclo de vida.")
        @UISchema(label = "Situação", group = "Identificação", quickViewVisible = true, quickViewOrder = 1)
        String situacao;

        @Schema(description = "Nome do departamento de lotacao do registro.")
        @UISchema(label = "Departamento", group = "Identificação civil", quickViewVisible = true, quickViewOrder = 2)
        @org.praxisplatform.uischema.annotation.ResourceReference(
                resourceKey = "human-resources.departamentos",
                valueField = "departamentoIdInexistente",
                surfaceId = "detail",
                previewSurfaceId = "detail"
        )
        String departamentoNome;
    }

    @Test
    void honorsSubclassGetterOverridesForQuickViewAndResourceReference() {
        SemanticMetadataReviewReport report = new SemanticMetadataReviewer().review(SubclassOverrideQuickViewDTO.class);
        assertFalse(report.hasErrors(), report.issues().toString());
        assertTrue(report.issues().isEmpty(), report.issues().toString());
    }

    private static class BaseQuickViewDatosDTO {
        @Schema(description = "Descricao funcional completa do assentamento no historico do servidor.")
        @UISchema(label = "Descrição")
        String descricao;

        @Schema(description = "Nome civil ou social da pessoa vinculada ao assentamento funcional.")
        @UISchema(label = "Pessoa")
        String pessoaNome;

        @Schema(description = "Situacao cadastral vigente do assentamento funcional.")
        @UISchema(label = "Situação", quickViewVisible = true, quickViewOrder = 1)
        String situacao;

        public String getDescricao() {
            return descricao;
        }

        public String getSituacao() {
            return situacao;
        }
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "descricao",
            subtitleField = "pessoaNome",
            metadataFields = {"situacao"}
    )
    private static class SubclassOverrideQuickViewDTO extends BaseQuickViewDatosDTO {
        @Schema(description = "Identificador unico imutavel do assentamento funcional.")
        @UISchema(label = "ID")
        Long id;

        @Override
        @org.praxisplatform.uischema.annotation.ResourceReference(
                resourceKey = "administracao-pessoal.averbacoes",
                valueField = "id",
                surfaceId = "detail",
                previewSurfaceId = "detail"
        )
        public String getDescricao() {
            return super.getDescricao();
        }

        @Override
        @UISchema(label = "Situação", quickViewVisible = false)
        public String getSituacao() {
            return super.getSituacao();
        }
    }

    @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
    @java.lang.annotation.Target({java.lang.annotation.ElementType.FIELD, java.lang.annotation.ElementType.RECORD_COMPONENT})
    @DomainGovernance(
            preset = org.praxisplatform.uischema.annotation.DomainGovernancePreset.LGPD_PERSONAL_ID,
            reason = "Documento civil protegido pela LGPD."
    )
    @UISchema(label = "CPF", preset = UISchemaPreset.CPF_CNPJ)
    private @interface ComposedCpfMetadata {
    }

    private record ConcisePresetAndMetaAnnotatedDTO(
            @Schema(description = "Cadastro de Pessoa Fisica do servidor titular usado na qualificacao cadastral.")
            @ComposedCpfMetadata
            String cpf,

            @DomainGovernance(
                    preset = org.praxisplatform.uischema.annotation.DomainGovernancePreset.CONFIDENTIAL_FINANCIAL,
                    reason = "Remuneracao bruta protegida por sigilo salarial."
            )
            @Schema(description = "Valor bruto da remuneracao mensal permanente do vinculo funcional.")
            @UISchema(label = "Remuneração", preset = UISchemaPreset.MONETARY_AMOUNT)
            Double remuneracao
    ) {}

    @Test
    void acceptsDomainGovernancePresetsAndComposedMetaAnnotations() {
        SemanticMetadataReviewReport report =
                new SemanticMetadataReviewer().reviewStrictGovernance(ConcisePresetAndMetaAnnotatedDTO.class);
        assertFalse(report.hasErrors(), report.issues().toString());
        assertTrue(report.issues().isEmpty(), report.issues().toString());
    }

    private record MisconfiguredSensitiveGovernanceDTO(
            @DomainGovernance(
                    classification = org.praxisplatform.uischema.annotation.DomainClassification.PUBLIC,
                    dataCategory = org.praxisplatform.uischema.annotation.DomainDataCategory.PERSONAL
            )
            @Schema(description = "Cadastro de Pessoa Fisica do servidor titular para qualificacao cadastral.")
            @UISchema(label = "CPF")
            String cpf,

            @DomainGovernance(
                    classification = org.praxisplatform.uischema.annotation.DomainClassification.RESTRICTED,
                    dataCategory = org.praxisplatform.uischema.annotation.DomainDataCategory.SENSITIVE_PERSONAL,
                    aiUsage = @org.praxisplatform.uischema.annotation.AiUsagePolicy(
                            trainingUse = org.praxisplatform.uischema.annotation.AiTrainingUseMode.ALLOW
                    )
            )
            @Schema(description = "Codigo internacional da molestia clinica registrada na pericia medica.")
            @UISchema(label = "CID")
            String cid
    ) {}

    @Test
    void rejectsSensitiveFieldWithPublicClassificationOrAllowedAiTraining() {
        SemanticMetadataReviewReport report =
                new SemanticMetadataReviewer().reviewStrictGovernance(MisconfiguredSensitiveGovernanceDTO.class);
        assertTrue(report.hasErrors());
        assertTrue(report.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "sensitive-field-public-classification".equals(i.code())
                        && "cpf".equals(i.fieldName())));
        assertTrue(report.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "sensitive-field-allows-ai-training".equals(i.code())
                        && "cid".equals(i.fieldName())));
    }

    private record AllNewPresetsOpenApiDTO(
            @Schema(description = "Cadastro de Pessoa Fisica do colaborador titular.")
            @ComposedCpfMetadata
            String cpf,

            @Schema(description = "Endereco de e-mail corporativo para notificacoes oficiais.")
            @UISchema(label = "E-mail", preset = UISchemaPreset.EMAIL_CONTACT)
            String email,

            @Schema(description = "Telefone celular corporativo para contato de plantao.")
            @UISchema(label = "Telefone", preset = UISchemaPreset.PHONE_CONTACT)
            String telefone,

            @Schema(description = "Quantidade inteira de dependentes habilitados no vinculo.")
            @UISchema(label = "Dependentes", preset = UISchemaPreset.INTEGER_COUNTER)
            Integer totalDependentes,

            @Schema(description = "Percentual de gratificacao de desempenho aplicado sobre o vencimento.")
            @UISchema(label = "Percentual", preset = UISchemaPreset.PERCENTAGE_RATE)
            Double percentualGratificacao
    ) {}

    @Test
    @SuppressWarnings("unchecked")
    void customOpenApiResolverMaterializesNewUISchemaPresetsDomainGovernancePresetsAndMetaAnnotations() {
        var converter = new org.praxisplatform.uischema.extension.CustomOpenApiResolver(new com.fasterxml.jackson.databind.ObjectMapper());
        var context = new io.swagger.v3.core.converter.ModelConverterContextImpl(List.of(converter));
        io.swagger.v3.oas.models.media.Schema<?> schema =
                context.resolve(new io.swagger.v3.core.converter.AnnotatedType(AllNewPresetsOpenApiDTO.class));
        assertNotNull(schema);
        java.util.Map<String, io.swagger.v3.oas.models.media.Schema> props = schema.getProperties();
        assertNotNull(props);

        var cpfSchema = props.get("cpf");
        var cpfUi = (java.util.Map<String, Object>) cpfSchema.getExtensions().get("x-ui");
        assertEquals("cpfCnpjInput", cpfUi.get("controlType"));
        assertEquals("cpf-cnpj", cpfUi.get("presentationPreset"));
        var cpfGov = (java.util.Map<String, Object>) cpfSchema.getExtensions().get("x-domain-governance");
        assertNotNull(cpfGov);
        assertEquals("confidential", cpfGov.get("classification"));
        assertEquals("personal", cpfGov.get("dataCategory"));
        assertEquals(List.of("LGPD", "PII"), cpfGov.get("complianceTags"));

        var emailUi = (java.util.Map<String, Object>) props.get("email").getExtensions().get("x-ui");
        assertEquals("email", emailUi.get("type"));
        assertEquals("email", emailUi.get("controlType"));
        assertEquals("email-contact", emailUi.get("presentationPreset"));

        var phoneUi = (java.util.Map<String, Object>) props.get("telefone").getExtensions().get("x-ui");
        assertEquals("phone", phoneUi.get("controlType"));
        assertEquals("phone-contact", phoneUi.get("presentationPreset"));

        var counterUi = (java.util.Map<String, Object>) props.get("totalDependentes").getExtensions().get("x-ui");
        assertEquals("numericTextBox", counterUi.get("controlType"));
        assertEquals("integer", counterUi.get("numericFormat"));
        assertEquals("integer-counter", counterUi.get("presentationPreset"));

        var rateUi = (java.util.Map<String, Object>) props.get("percentualGratificacao").getExtensions().get("x-ui");
        assertEquals("numericTextBox", rateUi.get("controlType"));
        assertEquals("percent", rateUi.get("numericFormat"));
        assertEquals("percentage-rate", rateUi.get("presentationPreset"));
    }

    private static final class AuthoritativeHealthEntity {
        @DomainGovernance(
                preset = org.praxisplatform.uischema.annotation.DomainGovernancePreset.LGPD_SENSITIVE_DATA,
                complianceTags = {"LGPD", "LGPD_ART_11"},
                reason = "Codigo CID de afastamento clinico protegido pelo Art. 11 da LGPD."
        )
        private String cidAfastamento;
    }

    private record RestrictedAnalyticsExposureDTO(
            @Schema(description = "Codigo CID de afastamento clinico herdado por linhagem para pericia.")
            @UISchema(label = "CID")
            @org.praxisplatform.uischema.annotation.DomainLineage(
                    sourceClass = AuthoritativeHealthEntity.class,
                    sourcePaths = {"cidAfastamento"},
                    attributeId = "workforce.absence.medicalCode",
                    transformation = org.praxisplatform.uischema.annotation.DomainLineageTransformation.DIRECT
            )
            String cidAfastamento,

            @Schema(description = "Cadastro de Pessoa Fisica restrito do servidor.")
            @UISchema(label = "CPF")
            @DomainGovernance(
                    preset = org.praxisplatform.uischema.annotation.DomainGovernancePreset.LGPD_PERSONAL_ID,
                    reason = "CPF restrito bloqueado para agregacao categorica e exportacao."
            )
            String cpf,

            @Schema(description = "Situacao funcional publica/interna elegivel para agregacao.")
            @UISchema(label = "Situacao")
            @DomainGovernance(preset = org.praxisplatform.uischema.annotation.DomainGovernancePreset.INTERNAL_OPERATIONAL)
            String situacao
    ) {}

    @Test
    void rejectsRestrictedOrSensitiveFieldsInCategoricalAnalyticsAndOptionSources() {
        var statsFields = org.praxisplatform.uischema.stats.StatsFieldRegistry.builder()
                .categoricalGroupByBucket("cidAfastamento", "cidAfastamento")
                .categoricalGroupByBucket("situacao", "situacao")
                .build();
        var optionSources = List.of(
                new org.praxisplatform.uischema.options.OptionSourceDescriptor(
                        "cpf",
                        org.praxisplatform.uischema.options.OptionSourceType.DISTINCT_DIMENSION,
                        "/api/workforce/absences",
                        "cpf",
                        "cpf",
                        "cpf",
                        "cpf",
                        List.of(),
                        java.util.Map.of(),
                        null
                )
        );

        SemanticMetadataReviewReport report = new SemanticMetadataReviewer()
                .review(RestrictedAnalyticsExposureDTO.class, optionSources, statsFields);

        assertTrue(report.hasErrors());
        assertTrue(report.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "restricted-field-in-analytics-or-option-source".equals(i.code())
                        && "cidAfastamento".equals(i.fieldName())));
        assertTrue(report.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "restricted-field-in-analytics-or-option-source".equals(i.code())
                        && "cpf".equals(i.fieldName())));
        assertTrue(report.issues().stream().noneMatch(i ->
                "restricted-field-in-analytics-or-option-source".equals(i.code())
                        && "situacao".equals(i.fieldName())));
    }

    private record RenamedLineageAndFilterRestrictedDTO(
            @Schema(description = "Projeção renomeada do código CID clínico do afastamento protegido pelo Art. 11 da LGPD.")
            @UISchema(label = "Código CID")
            @org.praxisplatform.uischema.annotation.DomainLineage(
                    sourceClass = AuthoritativeHealthEntity.class,
                    sourcePaths = {"cidAfastamento"},
                    attributeId = "workforce.absence.medicalCode",
                    transformation = org.praxisplatform.uischema.annotation.DomainLineageTransformation.ALIAS
            )
            String codigoCidClinico,

            @Schema(description = "Filtro por CPF do titular via relação JPA com bloqueio de agregação categórica.")
            @UISchema(label = "CPF do titular")
            @org.praxisplatform.uischema.filter.annotation.Filterable(relation = "pessoa.cpf")
            @DomainGovernance(
                    preset = org.praxisplatform.uischema.annotation.DomainGovernancePreset.LGPD_PERSONAL_ID,
                    reason = "CPF restrito bloqueado para agregacao categorica."
            )
            String cpfTitular
    ) {}

    private static final class MisconfiguredLegalPurposeController {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "ficha-sem-finalidade",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Ficha",
                description = "Surface com base legal sem finalidade.",
                legalBasisRef = "LGPD Art. 11, II, 'a'"
        )
        public void surfaceWithBasisWithoutPurpose() {
        }

        @org.praxisplatform.uischema.annotation.WorkflowAction(
                id = "homologar-sem-base",
                title = "Homologar",
                description = "Action com finalidade sem base legal normativa.",
                legalPurpose = org.praxisplatform.uischema.annotation.LegalTreatmentPurpose.OFFICIAL_HEALTH_EXPERTISE
        )
        public void actionWithPurposeWithoutBasis() {
        }
    }

    @Test
    void detectsRenamedLineageRestrictedAliasesAndMisconfiguredLegalTreatmentBindings() {
        var statsFields = org.praxisplatform.uischema.stats.StatsFieldRegistry.builder()
                .categoricalGroupByBucket("cid", "afastamento.cidAfastamento")
                .build();
        var optionSources = List.of(
                new org.praxisplatform.uischema.options.OptionSourceDescriptor(
                        "cpfBucket",
                        org.praxisplatform.uischema.options.OptionSourceType.CATEGORICAL_BUCKET,
                        "/api/workforce/absences",
                        "cpfTitular",
                        "pessoa.cpf",
                        "pessoa.cpf",
                        "pessoa.cpf",
                        List.of(),
                        java.util.Map.of(),
                        null
                )
        );

        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();
        SemanticMetadataReviewReport aliasReport =
                reviewer.review(RenamedLineageAndFilterRestrictedDTO.class, optionSources, statsFields);
        assertTrue(aliasReport.hasErrors());
        assertTrue(aliasReport.issues().stream().anyMatch(i ->
                "restricted-field-in-analytics-or-option-source".equals(i.code())
                        && "codigoCidClinico".equals(i.fieldName())));
        assertTrue(aliasReport.issues().stream().anyMatch(i ->
                "restricted-field-in-analytics-or-option-source".equals(i.code())
                        && "cpfTitular".equals(i.fieldName())));

        SemanticMetadataReviewReport controllerReport =
                reviewer.reviewResourceFacts(MisconfiguredLegalPurposeController.class);
        assertTrue(controllerReport.hasErrors());
        assertTrue(controllerReport.issues().stream().anyMatch(i ->
                "legal-basis-without-legal-purpose".equals(i.code())
                        && "surfaceWithBasisWithoutPurpose@UiSurface(ficha-sem-finalidade)".equals(i.fieldName())));
        assertTrue(controllerReport.issues().stream().anyMatch(i ->
                "legal-purpose-without-legal-basis-ref".equals(i.code())
                        && "actionWithPurposeWithoutBasis@WorkflowAction(homologar-sem-base)".equals(i.fieldName())));
    }

    private static final class AuthoritativePersonEntity {
        @DomainGovernance(
                preset = org.praxisplatform.uischema.annotation.DomainGovernancePreset.LGPD_PERSONAL_ID,
                exportable = false,
                reason = "Nome civil do titular restrito para agregacao categorica."
        )
        private String nome;
    }

    @DomainGovernance(
            classification = org.praxisplatform.uischema.annotation.DomainClassification.RESTRICTED,
            exportable = false,
            reason = "Interface base restrita para todos os atributos herdados."
    )
    private interface RestrictedBaseContract {
    }

    private record HomonymAndInheritedTypeGovernanceDTO(
            @Schema(description = "Nome civil do servidor titular vinculado por linhagem com bloqueio de exportacao.")
            @UISchema(label = "Nome do Servidor")
            @org.praxisplatform.uischema.annotation.DomainLineage(
                    sourceClass = AuthoritativePersonEntity.class,
                    sourcePaths = {"nome"},
                    attributeId = "workforce.employee_person.name",
                    transformation = org.praxisplatform.uischema.annotation.DomainLineageTransformation.ALIAS
            )
            String pessoaNome,

            @Schema(description = "Parecer reservado cujo tipo base ja exige classificacao RESTRICTED.")
            @UISchema(label = "Parecer")
            @DomainGovernance(
                    classification = org.praxisplatform.uischema.annotation.DomainClassification.INTERNAL,
                    aiUsage = @org.praxisplatform.uischema.annotation.AiUsagePolicy(
                            trainingUse = org.praxisplatform.uischema.annotation.AiTrainingUseMode.ALLOW
                    )
            )
            String parecerInterno
    ) implements RestrictedBaseContract {}

    @Test
    void avoidsGenericLeafHomonymFalsePositivesAndComposesTypeLevelGovernanceWithMemberGovernance() {
        var safeOrganizationalStats = org.praxisplatform.uischema.stats.StatsFieldRegistry.builder()
                .categoricalGroupByBucket("lotacaoNome", "lotacao.nome")
                .build();
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        SemanticMetadataReviewReport reportWithSafeOrgDimension =
                reviewer.review(HomonymAndInheritedTypeGovernanceDTO.class, List.of(), safeOrganizationalStats);
        assertTrue(reportWithSafeOrgDimension.issues().stream().noneMatch(i ->
                "restricted-field-in-analytics-or-option-source".equals(i.code())
                        && "pessoaNome".equals(i.fieldName())),
                "Generic leaf 'nome' on ServidorPessoa must not falsely block organizational 'lotacao.nome': "
                        + reportWithSafeOrgDimension.issues());
        assertTrue(reportWithSafeOrgDimension.issues().stream().anyMatch(i ->
                "sensitive-field-allows-ai-training".equals(i.code())
                        && "parecerInterno".equals(i.fieldName())),
                "Member governance with trainingUse=ALLOW on a RESTRICTED type must be flagged: "
                        + reportWithSafeOrgDimension.issues());

        var statsExposingInheritedRestrictedMember = org.praxisplatform.uischema.stats.StatsFieldRegistry.builder()
                .categoricalGroupByBucket("parecerInterno", "parecerInterno")
                .build();
        SemanticMetadataReviewReport reportExposingRestrictedMember =
                reviewer.review(HomonymAndInheritedTypeGovernanceDTO.class, List.of(), statsExposingInheritedRestrictedMember);
        assertTrue(reportExposingRestrictedMember.issues().stream().anyMatch(i ->
                "restricted-field-in-analytics-or-option-source".equals(i.code())
                        && "parecerInterno".equals(i.fieldName())),
                "Type-level RESTRICTED governance must be preserved when merged with member INTERNAL governance: "
                        + reportExposingRestrictedMember.issues());
    }

    private enum SampleFilterStatus {
        ATIVO,
        SUSPENSO
    }

    private static class SampleControllerFilterDTO implements org.praxisplatform.uischema.filter.dto.GenericFilterDTO {
        @org.praxisplatform.uischema.filter.annotation.Filterable
        private SampleFilterStatus status;

        @org.praxisplatform.uischema.filter.annotation.Filterable
        private List<SampleFilterStatus> statuses;

        @org.praxisplatform.uischema.filter.annotation.Filterable
        private Boolean prioritario;

        @org.praxisplatform.uischema.filter.annotation.Filterable
        private Integer diasAtraso;

        @org.praxisplatform.uischema.filter.annotation.Filterable
        @DomainGovernance(preset = DomainGovernancePreset.SECURITY_CREDENTIAL, reason = "Token técnico secreto")
        private String apiSecretToken;

        private String semFilterable;
    }

    private static abstract class GenericBaseController<D, ID, F extends org.praxisplatform.uischema.filter.dto.GenericFilterDTO> {
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/items",
            resourceKey = "sample.items",
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos",
                            label = "Ativos",
                            filter = "status=ATIVO"
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "prioritarios",
                            label = "Prioritários",
                            filter = "status=ATIVO&prioritario=true&diasAtraso=15"
                    )
            }
    )
    private static class ValidResourceController extends GenericBaseController<GoodRecordDTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/broken",
            resourceKey = "sample.broken",
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "enum-invalido",
                            label = "Enum inválido",
                            filter = "status=INEXISTENTE"
                    )
            }
    )
    private static class InvalidQuickFilterAndSurfaceController extends GenericBaseController<GoodRecordDTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "child-only",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                relatedChildResourceKey = "sample.children",
                title = "Filhos",
                description = "Aba 1:N filha que não substitui a ficha 360° do próprio item."
        )
        public void listChildren() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/malformed",
            resourceKey = "sample.malformed",
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "campo-inexistente",
                            label = "Campo inexistente",
                            filter = "naoExiste=123"
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "campo-inexistente",
                            label = "Este rótulo de quick filter é longo demais e termina com ponto.",
                            filter = "semFilterable=abc&prioritario=talvez&diasAtraso=abc&status="
                    )
            }
    )
    private static class MalformedQuickFilterController extends GenericBaseController<GoodRecordDTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.READ_PROJECTION,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Projeção 360° do item."
        )
        public void getById() {
        }
    }

    @Test
    void reviewsResourceControllerQuickFiltersAndItemDetailSurfaces() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        SemanticMetadataReviewReport validReport = reviewer.reviewResourceController(ValidResourceController.class);
        assertFalse(validReport.hasErrors(), validReport.issues().toString());
        assertTrue(validReport.issues().isEmpty(), validReport.issues().toString());

        SemanticMetadataReviewReport invalidReport = reviewer.reviewResourceController(InvalidQuickFilterAndSurfaceController.class);
        assertTrue(invalidReport.hasErrors());
        Set<String> invalidCodes = invalidReport.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(invalidCodes.contains("quick-filter-count-insufficient"));
        assertTrue(invalidCodes.contains("quick-filter-enum-value-invalid"));
        assertTrue(invalidCodes.contains("item-detail-surface-missing"));

        SemanticMetadataReviewReport malformedReport = reviewer.reviewResourceController(MalformedQuickFilterController.class);
        assertTrue(malformedReport.hasErrors());
        Set<String> malformedCodes = malformedReport.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(malformedCodes.contains("quick-filter-id-duplicate"));
        assertTrue(malformedCodes.contains("quick-filter-label-sentence-like"));
        assertTrue(malformedCodes.contains("quick-filter-target-field-missing"));
        assertTrue(malformedCodes.contains("quick-filter-target-field-not-filterable"));
        assertTrue(malformedCodes.contains("quick-filter-boolean-value-invalid"));
        assertTrue(malformedCodes.contains("quick-filter-numeric-value-invalid"));
        assertTrue(malformedCodes.contains("quick-filter-expression-malformed"));
        assertFalse(malformedCodes.contains("item-detail-surface-missing"));
    }

    @Test
    void reviewsOptionSourceRegistryAndEnforcesRichResourceEntityAndSurfaceDetailContract() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        var validLookup = org.praxisplatform.uischema.options.EntityLookupDescriptor.directoryBuilder("sample.departments", "code", "name")
                .status("status")
                .detailSurface("sample.departments", "detail", "detail")
                .build();
        var validEntitySource = new org.praxisplatform.uischema.options.OptionSourceDescriptor(
                "departmentLookup",
                org.praxisplatform.uischema.options.OptionSourceType.RESOURCE_ENTITY,
                "/api/sample/departments",
                "departmentId",
                null,
                "name",
                "id",
                List.of(),
                java.util.Map.of(),
                org.praxisplatform.uischema.options.OptionSourcePolicy.defaults(),
                validLookup
        );
        var validDimensionSource = new org.praxisplatform.uischema.options.OptionSourceDescriptor(
                "status",
                org.praxisplatform.uischema.options.OptionSourceType.DISTINCT_DIMENSION,
                "/api/sample/departments",
                "status",
                "status",
                "status",
                "status",
                List.of(),
                java.util.Map.of(),
                org.praxisplatform.uischema.options.OptionSourcePolicy.defaults()
        );
        var validRegistry = org.praxisplatform.uischema.options.OptionSourceRegistry.builder()
                .add(GoodRecordDTO.class, validEntitySource)
                .add(GoodRecordDTO.class, validDimensionSource)
                .build();

        SemanticMetadataReviewReport validReport = reviewer.reviewOptionSourceRegistry(validRegistry);
        assertFalse(validReport.hasErrors(), validReport.issues().toString());
        assertTrue(validReport.issues().isEmpty(), validReport.issues().toString());

        var missingEntityLookupSource = new org.praxisplatform.uischema.options.OptionSourceDescriptor(
                "missingLookup",
                org.praxisplatform.uischema.options.OptionSourceType.RESOURCE_ENTITY,
                "/api/sample/departments",
                "departmentId",
                null,
                "name",
                "id",
                List.of(),
                java.util.Map.of(),
                org.praxisplatform.uischema.options.OptionSourcePolicy.defaults(),
                null
        );
        SemanticMetadataReviewReport missingLookupReport = reviewer.reviewOptionSourceDescriptor(missingEntityLookupSource);
        assertTrue(missingLookupReport.hasErrors());
        assertTrue(missingLookupReport.issues().stream().anyMatch(i ->
                "option-source-entity-lookup-missing".equals(i.code())));

        var legacyRouteLookup = new org.praxisplatform.uischema.options.EntityLookupDescriptor(
                "departments",
                "",
                List.of(),
                "status",
                null,
                null,
                List.of(),
                java.util.Map.of(),
                null,
                null,
                new org.praxisplatform.uischema.options.LookupDetailDescriptor(
                        "/api/sample/departments/{id}",
                        "/sample/departments/{id}",
                        "route"
                ),
                null,
                null
        );
        var invalidEntitySource = new org.praxisplatform.uischema.options.OptionSourceDescriptor(
                "legacyLookup",
                org.praxisplatform.uischema.options.OptionSourceType.RESOURCE_ENTITY,
                "/api/sample/departments",
                "departmentId",
                null,
                "name",
                "id",
                List.of(),
                java.util.Map.of(),
                org.praxisplatform.uischema.options.OptionSourcePolicy.defaults(),
                legacyRouteLookup
        );
        var invalidRegistry = org.praxisplatform.uischema.options.OptionSourceRegistry.builder()
                .add(GoodRecordDTO.class, invalidEntitySource)
                .build();

        SemanticMetadataReviewReport invalidReport = reviewer.reviewOptionSourceRegistry(invalidRegistry);
        assertTrue(invalidReport.hasErrors());
        Set<String> invalidCodes = invalidReport.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(invalidCodes.contains("option-source-lookup-identity-paths-missing"));
        assertTrue(invalidCodes.contains("option-source-lookup-search-paths-empty"));
        assertTrue(invalidCodes.contains("option-source-lookup-subcontract-missing"));
        assertTrue(invalidCodes.contains("option-source-lookup-detail-legacy-route"));
        assertTrue(invalidCodes.contains("option-source-lookup-detail-surface-incomplete"));
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "nomeCompleto",
            metadataFields = {"cargoNome", "cargoNome"}
    )
    private static class ShallowAndDuplicateIdentityDTO {
        @Schema(description = "Identificador unico imutavel do registro funcional.")
        @UISchema(label = "ID")
        Long id;

        @Schema(description = "Nome civil completo do colaborador registrado no cadastro.")
        @UISchema(label = "Nome")
        @org.praxisplatform.uischema.annotation.ResourceReference(
                resourceKey = "sample.employees",
                valueField = "id",
                surfaceId = "detail"
        )
        String nomeCompleto;

        @Schema(description = "Cargo contratual ocupado pelo colaborador na estrutura.")
        @UISchema(label = "Cargo")
        String cargoNome;

        @Schema(description = "Departamento de lotacao operacional do colaborador.")
        @UISchema(label = "Departamento")
        String departamentoNome;

        @Schema(description = "Situacao cadastral vigente do vinculo funcional.")
        @UISchema(label = "Situação", quickViewVisible = true, quickViewOrder = 1)
        String situacao;

        @Schema(description = "Modalidade de regime de trabalho do colaborador.")
        @UISchema(label = "Regime")
        String regime;

        @Schema(description = "Unidade fisica de alocacao principal do colaborador.")
        @UISchema(label = "Unidade")
        String unidade;

        @Schema(description = "Endereco de correio eletronico corporativo do colaborador.")
        @UISchema(label = "E-mail")
        String email;
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "nomeCompleto",
            subtitleField = "email",
            metadataFields = {"cargoNome"}
    )
    private static class InsufficientMetadataCountDTO {
        @Schema(description = "Identificador unico imutavel do registro funcional.")
        @UISchema(label = "ID")
        Long id;

        @Schema(description = "Nome civil completo do colaborador registrado no cadastro.")
        @UISchema(label = "Nome")
        String nomeCompleto;

        @Schema(description = "Endereco de correio eletronico corporativo do colaborador.")
        @UISchema(label = "E-mail")
        String email;

        @Schema(description = "Cargo contratual ocupado pelo colaborador na estrutura.")
        @UISchema(label = "Cargo")
        String cargoNome;

        @Schema(description = "Departamento de lotacao operacional do colaborador.")
        @UISchema(label = "Departamento")
        String departamentoNome;

        @Schema(description = "Situacao cadastral vigente do vinculo funcional.")
        @UISchema(label = "Situação", quickViewVisible = true, quickViewOrder = 1)
        String situacao;

        @Schema(description = "Modalidade de regime de trabalho do colaborador.")
        @UISchema(label = "Regime", quickViewVisible = true, quickViewOrder = 2)
        String regime;

        @Schema(description = "Unidade fisica de alocacao principal do colaborador.")
        @UISchema(label = "Unidade", quickViewVisible = true, quickViewOrder = 3)
        String unidade;

        @Schema(description = "Turno operacional atribuido ao colaborador.")
        @UISchema(label = "Turno", quickViewVisible = true, quickViewOrder = 4)
        String turno;
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "nomeCompleto",
            subtitleField = "email",
            metadataFields = {"cargoNome", "departamentoNome"}
    )
    private static class ValidQuickView360DTO {
        @Schema(description = "Identificador unico imutavel do registro funcional.")
        @UISchema(label = "ID")
        Long id;

        @Schema(description = "Nome civil completo do colaborador registrado no cadastro.")
        @UISchema(label = "Nome")
        @org.praxisplatform.uischema.annotation.ResourceReference(
                resourceKey = "sample.items",
                valueField = "id",
                surfaceId = "detail",
                previewSurfaceId = "detail"
        )
        String nomeCompleto;

        @Schema(description = "Endereco de correio eletronico corporativo do colaborador.")
        @UISchema(label = "E-mail")
        String email;

        @Schema(description = "Cargo contratual ocupado pelo colaborador na estrutura.")
        @UISchema(label = "Cargo")
        String cargoNome;

        @Schema(description = "Departamento de lotacao operacional do colaborador.")
        @UISchema(label = "Departamento")
        String departamentoNome;

        @Schema(description = "Situacao cadastral vigente do vinculo funcional.")
        @UISchema(label = "Situação", quickViewVisible = true, quickViewOrder = 1)
        String situacao;

        @Schema(description = "Modalidade de regime de trabalho do colaborador.")
        @UISchema(label = "Regime", quickViewVisible = true, quickViewOrder = 2)
        String regime;

        @Schema(description = "Unidade fisica de alocacao principal do colaborador.")
        @UISchema(label = "Unidade", quickViewVisible = true, quickViewOrder = 3)
        String unidade;

        @Schema(description = "Turno operacional atribuido ao colaborador.")
        @UISchema(label = "Turno", quickViewVisible = true, quickViewOrder = 4)
        String turno;
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/items",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos",
                            label = "Ativos",
                            filter = "status=ATIVO"
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "prioritarios",
                            label = "Prioritários",
                            filter = "prioritario=true"
                    )
            }
    )
    private static class ValidQuickView360Controller
            extends GenericBaseController<ValidQuickView360DTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/mismatch",
            resourceKey = "sample.mismatch",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "cargoNome",
                    metadataFields = {"departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos",
                            label = "Ativos",
                            filter = "status=ATIVO"
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "prioritarios",
                            label = "Prioritários",
                            filter = "prioritario=true"
                    )
            }
    )
    private static class MismatchedIdentityAndTitleRefController
            extends GenericBaseController<ValidQuickView360DTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/items",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos",
                            label = "Ativos",
                            filter = "status=ATIVO"
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "prioritarios",
                            label = "Prioritários",
                            filter = "prioritario=true"
                    )
            }
    )
    private static class UnresolvedTitleSurfaceController
            extends GenericBaseController<ValidQuickView360DTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "view-only",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° com ID diferente do referenciado."
        )
        public void getById() {
        }
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "nomeCompleto",
            subtitleField = "email",
            metadataFields = {"cargoNome", "departamentoNome"}
    )
    private static class InvalidDetailPresentationDTO {
        @Schema(description = "Identificador unico imutavel do registro funcional.")
        @UISchema(label = "ID")
        Long id;

        @Schema(description = "Nome civil completo do colaborador registrado no cadastro.")
        @UISchema(label = "Nome")
        @org.praxisplatform.uischema.annotation.ResourceReference(
                resourceKey = "sample.items",
                valueField = "id",
                surfaceId = "detail",
                previewSurfaceId = "detail",
                detailPresentation = "fullscreen"
        )
        String nomeCompleto;

        @Schema(description = "Endereco de correio eletronico corporativo do colaborador.")
        @UISchema(label = "E-mail")
        String email;

        @Schema(description = "Cargo contratual ocupado pelo colaborador na estrutura.")
        @UISchema(label = "Cargo")
        String cargoNome;

        @Schema(description = "Departamento de lotacao operacional do colaborador.")
        @UISchema(label = "Departamento")
        String departamentoNome;

        @Schema(description = "Situacao cadastral vigente do vinculo funcional.")
        @UISchema(label = "Situação", quickViewVisible = true, quickViewOrder = 1)
        String situacao;

        @Schema(description = "Modalidade de regime de trabalho do colaborador.")
        @UISchema(label = "Regime", quickViewVisible = true, quickViewOrder = 2)
        String regime;

        @Schema(description = "Unidade fisica de alocacao principal do colaborador.")
        @UISchema(label = "Unidade", quickViewVisible = true, quickViewOrder = 3)
        String unidade;

        @Schema(description = "Turno operacional atribuido ao colaborador.")
        @UISchema(label = "Turno", quickViewVisible = true, quickViewOrder = 4)
        String turno;
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "nomeCompleto",
            subtitleField = "email",
            metadataFields = {"cargoNome", "departamentoNome"}
    )
    private static class ValidModalDetailPresentationDTO {
        @Schema(description = "Identificador unico imutavel do registro funcional.")
        @UISchema(label = "ID")
        Long id;

        @Schema(description = "Nome civil completo do colaborador registrado no cadastro.")
        @UISchema(label = "Nome")
        @org.praxisplatform.uischema.annotation.ResourceReference(
                resourceKey = "sample.items",
                valueField = "id",
                surfaceId = "detail",
                previewSurfaceId = "detail",
                detailPresentation = "modal"
        )
        String nomeCompleto;

        @Schema(description = "Endereco de correio eletronico corporativo do colaborador.")
        @UISchema(label = "E-mail")
        String email;

        @Schema(description = "Cargo contratual ocupado pelo colaborador na estrutura.")
        @UISchema(label = "Cargo")
        String cargoNome;

        @Schema(description = "Departamento de lotacao operacional do colaborador.")
        @UISchema(label = "Departamento")
        String departamentoNome;

        @Schema(description = "Situacao cadastral vigente do vinculo funcional.")
        @UISchema(label = "Situação", quickViewVisible = true, quickViewOrder = 1)
        String situacao;

        @Schema(description = "Modalidade de regime de trabalho do colaborador.")
        @UISchema(label = "Regime", quickViewVisible = true, quickViewOrder = 2)
        String regime;

        @Schema(description = "Unidade fisica de alocacao principal do colaborador.")
        @UISchema(label = "Unidade", quickViewVisible = true, quickViewOrder = 3)
        String unidade;

        @Schema(description = "Turno operacional atribuido ao colaborador.")
        @UISchema(label = "Turno", quickViewVisible = true, quickViewOrder = 4)
        String turno;
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/items",
            resourceKey = "sample.items",
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos",
                            label = "Ativos",
                            criteria = {@org.praxisplatform.uischema.annotation.FilterCriterion(field = "status", values = {"ATIVO"})}
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "prioritarios",
                            label = "Prioritários",
                            criteria = {@org.praxisplatform.uischema.annotation.FilterCriterion(field = "prioritario", bool = {true})}
                    )
            }
    )
    private static class DtoOnlyIdentityController
            extends org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController<
                    ValidQuickView360DTO, Long, SampleControllerFilterDTO> {
        @Override
        protected org.praxisplatform.uischema.service.base.BaseResourceQueryService<
                ValidQuickView360DTO, Long, SampleControllerFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(ValidQuickView360DTO dto) {
            return dto == null ? null : dto.id;
        }

        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @Test
    void enforcesQuickView360AndResourceIdentityParityAcrossDtoAndController() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        SemanticMetadataReviewReport shallowReport = reviewer.review(ShallowAndDuplicateIdentityDTO.class);
        assertTrue(shallowReport.hasErrors());
        Set<String> shallowCodes = shallowReport.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(shallowCodes.contains("resource-reference-preview-surface-missing"));
        assertTrue(shallowCodes.contains("resource-identity-subtitle-missing"));
        assertTrue(shallowCodes.contains("resource-identity-metadata-duplicate"));
        assertTrue(shallowCodes.contains("quick-view-field-count-out-of-range"));

        SemanticMetadataReviewReport metaCountReport = reviewer.review(InsufficientMetadataCountDTO.class);
        assertTrue(metaCountReport.hasErrors());
        assertTrue(metaCountReport.issues().stream()
                .anyMatch(i -> "resource-identity-metadata-count-out-of-range".equals(i.code())));

        SemanticMetadataReviewReport validDtoReport = reviewer.review(ValidQuickView360DTO.class);
        assertFalse(validDtoReport.hasErrors(), validDtoReport.issues().toString());

        SemanticMetadataReviewReport validCtrlReport = reviewer.reviewResourceController(
                ValidQuickView360Controller.class,
                ValidQuickView360DTO.class,
                SampleControllerFilterDTO.class
        );
        assertFalse(validCtrlReport.hasErrors(), validCtrlReport.issues().toString());

        SemanticMetadataReviewReport mismatchCtrlReport = reviewer.reviewResourceController(
                MismatchedIdentityAndTitleRefController.class,
                ValidQuickView360DTO.class,
                SampleControllerFilterDTO.class
        );
        assertTrue(mismatchCtrlReport.hasErrors());
        Set<String> mismatchCodes = mismatchCtrlReport.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(mismatchCodes.contains("resource-identity-controller-dto-mismatch"));
        assertTrue(mismatchCodes.contains("title-field-self-reference-missing"));

        SemanticMetadataReviewReport unresolvedSurfReport = reviewer.reviewResourceController(
                UnresolvedTitleSurfaceController.class,
                ValidQuickView360DTO.class,
                SampleControllerFilterDTO.class
        );
        assertTrue(unresolvedSurfReport.hasErrors());
        assertTrue(unresolvedSurfReport.issues().stream()
                .anyMatch(i -> "resource-reference-surface-unresolved".equals(i.code())));

        SemanticMetadataReviewReport missingIdentityReport = reviewer.reviewResourceController(
                ValidResourceController.class,
                GoodRecordDTO.class,
                SampleControllerFilterDTO.class
        );
        assertTrue(missingIdentityReport.hasErrors());
        assertTrue(missingIdentityReport.issues().stream()
                .anyMatch(i -> "resource-identity-missing".equals(i.code())));

        SemanticMetadataReviewReport dtoOnlyIdentityReport = reviewer.reviewResourceController(
                DtoOnlyIdentityController.class
        );
        assertFalse(dtoOnlyIdentityReport.hasErrors(), dtoOnlyIdentityReport.issues().toString());
        assertTrue(dtoOnlyIdentityReport.issues().isEmpty(), dtoOnlyIdentityReport.issues().toString());

        SemanticMetadataReviewReport invalidDetailPresentationReport = reviewer.review(InvalidDetailPresentationDTO.class);
        assertTrue(invalidDetailPresentationReport.hasErrors());
        assertTrue(invalidDetailPresentationReport.issues().stream()
                .anyMatch(i -> "resource-reference-detail-presentation-invalid".equals(i.code())));

        SemanticMetadataReviewReport validModalReport = reviewer.review(ValidModalDetailPresentationDTO.class);
        assertFalse(validModalReport.hasErrors(), validModalReport.issues().toString());

        SemanticMetadataReviewReport validJsonQfReport = reviewer.reviewResourceController(
                ValidJsonQuickFilterController.class
        );
        assertFalse(validJsonQfReport.hasErrors(), validJsonQfReport.issues().toString());

        SemanticMetadataReviewReport invalidJsonQfReport = reviewer.reviewResourceController(
                InvalidJsonQuickFilterController.class
        );
        assertTrue(invalidJsonQfReport.hasErrors());
        Set<String> invalidJsonCodes = invalidJsonQfReport.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(invalidJsonCodes.contains("quick-filter-target-field-missing"));
        assertTrue(invalidJsonCodes.contains("quick-filter-target-field-not-filterable"));
        assertTrue(invalidJsonCodes.contains("quick-filter-enum-value-invalid"));
        assertTrue(invalidJsonCodes.contains("quick-filter-numeric-value-invalid"));
        assertTrue(invalidJsonCodes.contains("quick-filter-expression-malformed"));

        SemanticMetadataReviewReport validCriteriaReport = reviewer.reviewResourceController(
                ValidCriteriaQuickFilterController.class
        );
        assertFalse(validCriteriaReport.hasErrors(), validCriteriaReport.issues().toString());

        SemanticMetadataReviewReport invalidCriteriaReport = reviewer.reviewResourceController(
                InvalidCriteriaQuickFilterController.class
        );
        assertTrue(invalidCriteriaReport.hasErrors());
        Set<String> invalidCriteriaCodes = invalidCriteriaReport.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(invalidCriteriaCodes.contains("quick-filter-criteria-and-filter-conflict"));
        assertTrue(invalidCriteriaCodes.contains("quick-filter-multiple-defaults"));
        assertTrue(invalidCriteriaCodes.contains("quick-filter-icon-not-snake-case"));
        assertTrue(invalidCriteriaCodes.contains("quick-filter-criterion-multiple-value-types"));
        assertTrue(invalidCriteriaCodes.contains("quick-filter-criterion-cardinality-mismatch"));
        assertTrue(invalidCriteriaCodes.contains("quick-filter-target-field-governance-denied"));
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/items",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos",
                            label = "Ativos",
                            filter = "{\"statuses\":[\"ATIVO\"],\"prioritario\":true}"
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "atrasados",
                            label = "Em atraso",
                            filter = "{\"diasAtraso\":10}"
                    )
            }
    )
    private static class ValidJsonQuickFilterController
            extends GenericBaseController<ValidQuickView360DTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/items",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "broken-fields",
                            label = "Campos inválidos",
                            filter = "{\"naoExiste\":true,\"semFilterable\":\"abc\",\"statuses\":[\"INEXISTENTE\"],\"diasAtraso\":12.5}"
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "scalar-on-collection",
                            label = "Escalar em coleção",
                            filter = "{\"statuses\":\"ATIVO\"}"
                    )
            }
    )
    private static class InvalidJsonQuickFilterController
            extends GenericBaseController<ValidQuickView360DTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/items",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos-prioritarios",
                            label = "Ativos prioritários",
                            icon = "check_circle",
                            tone = org.praxisplatform.uischema.annotation.QuickFilterTone.SUCCESS,
                            defaultActive = true,
                            description = "Itens ativos com prioridade operacional.",
                            criteria = {
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(field = "statuses", values = {"ATIVO", "SUSPENSO"}),
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(field = "prioritario", bool = true)
                            }
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "em-atraso",
                            label = "Em atraso",
                            icon = "schedule",
                            tone = org.praxisplatform.uischema.annotation.QuickFilterTone.DANGER,
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "diasAtraso", number = 15)
                    )
            }
    )
    private static class ValidCriteriaQuickFilterController
            extends GenericBaseController<ValidQuickView360DTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/criteria-invalid",
            resourceKey = "sample.criteria.invalid",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "conflito",
                            label = "Conflito",
                            icon = "Check_Circle",
                            defaultActive = true,
                            filter = "status=ATIVO",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "status", values = "ATIVO")
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "erros-criterios",
                            label = "Erros de critérios",
                            defaultActive = true,
                            criteria = {
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(field = "prioritario", values = "true", bool = true),
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(field = "status", values = {"ATIVO", "SUSPENSO"}),
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(field = "apiSecretToken", values = "abc")
                            }
                    )
            }
    )
    private static class InvalidCriteriaQuickFilterController
            extends GenericBaseController<ValidQuickView360DTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @Test
    void validatesShorthandLocalDateTokensRelativePeriodPresetsFiniteDecimalsAndProgrammaticQuickFilters() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        SemanticMetadataReviewReport validReport = reviewer.reviewResourceController(
                ValidTemporalQuickFilterController.class,
                ValidQuickView360DTO.class,
                TemporalAndProgrammaticFilterDTO.class
        );
        assertFalse(validReport.hasErrors(), validReport.issues().toString());

        SemanticMetadataReviewReport invalidAnnotationReport = reviewer.reviewResourceController(
                InvalidTemporalAndNaNQuickFilterController.class,
                ValidQuickView360DTO.class,
                TemporalAndProgrammaticFilterDTO.class
        );
        assertTrue(invalidAnnotationReport.hasErrors());
        Set<String> annotationCodes = invalidAnnotationReport.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(annotationCodes.contains("quick-filter-temporal-value-invalid"), annotationCodes.toString());
        assertTrue(annotationCodes.contains("quick-filter-numeric-value-invalid"), annotationCodes.toString());

        SemanticMetadataReviewReport invalidProgrammaticReport = reviewer.reviewResourceController(
                InvalidProgrammaticQuickFilterController.class,
                ValidQuickView360DTO.class,
                TemporalAndProgrammaticFilterDTO.class
        );
        assertTrue(invalidProgrammaticReport.hasErrors());
        Set<String> programmaticCodes = invalidProgrammaticReport.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(programmaticCodes.contains("quick-filter-temporal-value-invalid"), programmaticCodes.toString());
        assertTrue(programmaticCodes.contains("quick-filter-criterion-cardinality-mismatch"), programmaticCodes.toString());
        assertTrue(programmaticCodes.contains("quick-filter-numeric-value-invalid"), programmaticCodes.toString());

        SemanticMetadataReviewReport rangeArityReport = reviewer.reviewResourceController(
                InvalidRangeArityAndPreCoercionQuickFilterController.class,
                ValidQuickView360DTO.class,
                TemporalAndProgrammaticFilterDTO.class
        );
        assertTrue(rangeArityReport.hasErrors());
        List<SemanticMetadataReviewIssue> rangeCardinalityIssues = rangeArityReport.issues().stream()
                .filter(issue -> "quick-filter-criterion-cardinality-mismatch".equals(issue.code()))
                .toList();
        assertEquals(3, rangeCardinalityIssues.size(), rangeArityReport.issues().toString());

        SemanticMetadataReviewReport scalarBetweenReport = reviewer.reviewResourceController(
                ScalarBetweenQuickFilterController.class,
                ValidQuickView360DTO.class,
                ScalarBetweenFilterDTO.class
        );
        assertTrue(scalarBetweenReport.hasErrors(), scalarBetweenReport.issues().toString());
        assertTrue(
                scalarBetweenReport.issues().stream()
                        .anyMatch(issue -> "quick-filter-criterion-cardinality-mismatch".equals(issue.code())
                                && issue.message().contains("BETWEEN")),
                scalarBetweenReport.issues().toString()
        );
    }

    private static class TemporalAndProgrammaticFilterDTO
            implements org.praxisplatform.uischema.filter.dto.GenericFilterDTO {
        @Schema(description = "Data de referência da folha para enquadramento temporal do servidor.")
        @UISchema(label = "Data de referência", controlType = FieldControlType.DATE_PICKER)
        @org.praxisplatform.uischema.filter.annotation.Filterable(
                operation = org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation.EQUAL
        )
        private java.time.LocalDate dataReferencia;

        @Schema(description = "Faixa de competência analisada entre data inicial e final de referência.")
        @UISchema(label = "Período de competência", controlType = FieldControlType.DATE_RANGE)
        @org.praxisplatform.uischema.filter.annotation.Filterable(
                operation = org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation.BETWEEN
        )
        private List<java.time.LocalDate> competenciaPeriodo;

        @Schema(description = "Faixa estrita de pontuação funcional avaliada entre limite inferior e superior.")
        @UISchema(label = "Faixa estrita", controlType = FieldControlType.NUMERIC_TEXT_BOX)
        @org.praxisplatform.uischema.filter.annotation.Filterable(
                operation = org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation.BETWEEN_EXCLUSIVE
        )
        private List<Integer> pontuacaoExclusiva;

        @Schema(description = "Preset relativo de período selecionado pelo usuário na barra de pesquisa.")
        @UISchema(label = "Período relativo", controlType = FieldControlType.INLINE_RELATIVE_PERIOD)
        private String periodoRelativo;

        @Schema(description = "Percentual mínimo apurado no indicador funcional de elegibilidade.")
        @UISchema(label = "Percentual mínimo", controlType = FieldControlType.NUMERIC_TEXT_BOX)
        @org.praxisplatform.uischema.filter.annotation.Filterable(
                operation = org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation.GREATER_OR_EQUAL
        )
        private Double percentualMinimo;

        public java.time.LocalDate getDataReferencia() { return dataReferencia; }
        public void setDataReferencia(java.time.LocalDate dataReferencia) { this.dataReferencia = dataReferencia; }
        public List<java.time.LocalDate> getCompetenciaPeriodo() { return competenciaPeriodo; }
        public void setCompetenciaPeriodo(List<java.time.LocalDate> competenciaPeriodo) { this.competenciaPeriodo = competenciaPeriodo; }
        public List<Integer> getPontuacaoExclusiva() { return pontuacaoExclusiva; }
        public void setPontuacaoExclusiva(List<Integer> pontuacaoExclusiva) { this.pontuacaoExclusiva = pontuacaoExclusiva; }
        public String getPeriodoRelativo() { return periodoRelativo; }
        public void setPeriodoRelativo(String periodoRelativo) { this.periodoRelativo = periodoRelativo; }
        public Double getPercentualMinimo() { return percentualMinimo; }
        public void setPercentualMinimo(Double percentualMinimo) { this.percentualMinimo = percentualMinimo; }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/temporal-valid",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "competencia-mes",
                            label = "Competência março",
                            filter = "dataReferencia=2026-03"
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "trimestre-e-preset",
                            label = "Trimestre e janela",
                            criteria = {
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(field = "dataReferencia", values = "2026-Q1"),
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(field = "periodoRelativo", values = "last30")
                            }
                    )
            }
    )
    private static class ValidTemporalQuickFilterController
            extends org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController<
                    ValidQuickView360DTO, Long, TemporalAndProgrammaticFilterDTO> {
        @Override
        protected org.praxisplatform.uischema.service.base.BaseResourceQueryService<
                ValidQuickView360DTO, Long, TemporalAndProgrammaticFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(ValidQuickView360DTO dto) {
            return null;
        }

        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/temporal-invalid",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "preset-invalido",
                            label = "Preset inválido",
                            criteria = {
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(field = "periodoRelativo", values = "invalidPreset")
                            }
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "decimal-nan",
                            label = "Decimal não finito",
                            criteria = {
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(field = "percentualMinimo", decimal = Double.NaN)
                            }
                    )
            }
    )
    private static class InvalidTemporalAndNaNQuickFilterController
            extends org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController<
                    ValidQuickView360DTO, Long, TemporalAndProgrammaticFilterDTO> {
        @Override
        protected org.praxisplatform.uischema.service.base.BaseResourceQueryService<
                ValidQuickView360DTO, Long, TemporalAndProgrammaticFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(ValidQuickView360DTO dto) {
            return null;
        }

        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/programmatic-invalid",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            )
    )
    private static class InvalidProgrammaticQuickFilterController
            extends org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController<
                    ValidQuickView360DTO, Long, TemporalAndProgrammaticFilterDTO> {
        @Override
        protected org.praxisplatform.uischema.service.base.BaseResourceQueryService<
                ValidQuickView360DTO, Long, TemporalAndProgrammaticFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(ValidQuickView360DTO dto) {
            return null;
        }

        @Override
        protected List<org.praxisplatform.uischema.schema.QuickFilterDescriptor<TemporalAndProgrammaticFilterDTO>> defineQuickFilters() {
            return List.of(
                    org.praxisplatform.uischema.schema.QuickFilterDescriptor.<TemporalAndProgrammaticFilterDTO>builder(
                                    "preset-invalido-prog", "Preset programático")
                            .where(f -> {
                                f.setPeriodoRelativo("invalidPreset");
                                f.setPercentualMinimo(Double.NaN);
                            })
                            .build(),
                    org.praxisplatform.uischema.schema.QuickFilterDescriptor.<TemporalAndProgrammaticFilterDTO>builder(
                                    "cardinalidade-incompativel-prog", "Cardinalidade incompatível")
                            .criterion("dataReferencia", java.util.List.of(
                                    java.time.LocalDate.of(2026, 3, 1),
                                    java.time.LocalDate.of(2026, 3, 31)
                            ))
                            .build()
            );
        }

        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/range-arity-invalid",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "between-tres-valores",
                            label = "Between com três valores",
                            criteria = {
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(
                                            field = "competenciaPeriodo",
                                            values = {"2026-01-01", "2026-02-01", "2026-03-01"}
                                    )
                            }
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "between-exclusive-um-valor",
                            label = "Between exclusivo incompleto",
                            criteria = {
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(
                                            field = "pontuacaoExclusiva",
                                            number = {50}
                                    )
                            }
                    )
            }
    )
    private static class InvalidRangeArityAndPreCoercionQuickFilterController
            extends org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController<
                    ValidQuickView360DTO, Long, TemporalAndProgrammaticFilterDTO> {
        @Override
        protected org.praxisplatform.uischema.service.base.BaseResourceQueryService<
                ValidQuickView360DTO, Long, TemporalAndProgrammaticFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(ValidQuickView360DTO dto) {
            return null;
        }

        @Override
        protected List<org.praxisplatform.uischema.schema.QuickFilterDescriptor<TemporalAndProgrammaticFilterDTO>> defineQuickFilters() {
            return List.of(
                    org.praxisplatform.uischema.schema.QuickFilterDescriptor.<TemporalAndProgrammaticFilterDTO>builder(
                                    "escalar-em-colecao-prog", "Escalar em coleção")
                            .criterion("competenciaPeriodo", java.time.LocalDate.of(2026, 3, 1))
                            .build()
            );
        }

        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    private static class ScalarBetweenFilterDTO
            implements org.praxisplatform.uischema.filter.dto.GenericFilterDTO {
        @Schema(description = "Campo escalar anotado incorretamente com operação BETWEEN para validar cardinality check.")
        @UISchema(label = "Competência escalar", controlType = FieldControlType.DATE_PICKER)
        @org.praxisplatform.uischema.filter.annotation.Filterable(
                operation = org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation.BETWEEN
        )
        private java.time.LocalDate competenciaEscalar;

        public java.time.LocalDate getCompetenciaEscalar() { return competenciaEscalar; }
        public void setCompetenciaEscalar(java.time.LocalDate competenciaEscalar) { this.competenciaEscalar = competenciaEscalar; }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/scalar-between-invalid",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "between-em-escalar",
                            label = "Between em escalar",
                            criteria = {
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(
                                            field = "competenciaEscalar",
                                            values = {"2026-01-01"}
                                    )
                            }
                    )
            }
    )
    private static class ScalarBetweenQuickFilterController
            extends org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController<
                    ValidQuickView360DTO, Long, ScalarBetweenFilterDTO> {
        @Override
        protected org.praxisplatform.uischema.service.base.BaseResourceQueryService<
                ValidQuickView360DTO, Long, ScalarBetweenFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(ValidQuickView360DTO dto) {
            return null;
        }

        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    private enum SampleStaticOptionEnum {
        VIGENTE,
        ENCERRADA
    }

    private static class ValidTypedOptionsDTO {
        @Schema(description = "Situação funcional consolidada da vantagem no vínculo.")
        @UISchema(
                label = "Situação",
                controlType = FieldControlType.SELECT,
                optionItems = {
                        @org.praxisplatform.uischema.annotation.UiOption(
                                value = "ATIVA",
                                label = "Ativa",
                                icon = "check_circle",
                                tone = org.praxisplatform.uischema.annotation.QuickFilterTone.SUCCESS
                        ),
                        @org.praxisplatform.uischema.annotation.UiOption(
                                value = "SUSPENSA",
                                label = "Suspensa",
                                icon = "pause_circle",
                                tone = org.praxisplatform.uischema.annotation.QuickFilterTone.WARNING
                        )
                }
        )
        private String situacao;

        @Schema(description = "Situação de vigência resolvida a partir do enum de domínio.")
        @UISchema(
                label = "Vigência",
                controlType = FieldControlType.SELECT,
                optionEnum = SampleStaticOptionEnum.class
        )
        private String vigencia;
    }

    private static class InvalidTypedOptionsDTO {
        @Schema(description = "Campo com múltiplas fontes de opções estáticas em conflito.")
        @UISchema(
                label = "Conflito",
                controlType = FieldControlType.SELECT,
                optionItems = { @org.praxisplatform.uischema.annotation.UiOption(value = "A", label = "Item A") },
                optionEnum = SampleStaticOptionEnum.class
        )
        private String conflito;

        @Schema(description = "Campo referenciando classe não enum em optionEnum.")
        @UISchema(label = "Enum inválido", controlType = FieldControlType.SELECT, optionEnum = String.class)
        private String enumInvalido;

        @Schema(description = "Campo com itens duplicados, ícone não snake_case e rótulos em branco.")
        @UISchema(
                label = "Itens inválidos",
                controlType = FieldControlType.SELECT,
                optionItems = {
                        @org.praxisplatform.uischema.annotation.UiOption(value = "", label = "Valor vazio"),
                        @org.praxisplatform.uischema.annotation.UiOption(value = "DUP", label = "Duplicado um", icon = "InvalidIcon"),
                        @org.praxisplatform.uischema.annotation.UiOption(value = "DUP", label = "")
                }
        )
        private String itensInvalidos;

        @Schema(description = "Campo com JSON legado usando id sem value e sem valueField.")
        @UISchema(
                label = "Legado sem value",
                controlType = FieldControlType.SELECT,
                options = "[{\"id\":\"FOLHA\",\"label\":\"Folha\"}]"
        )
        private String legadoSemValue;
    }

    private static class OptionBackedFilterDTO
            implements org.praxisplatform.uischema.filter.dto.GenericFilterDTO {
        @Schema(description = "Situação filtrável com opções estáticas fechadas.")
        @UISchema(
                label = "Situação",
                controlType = FieldControlType.SELECT,
                optionItems = {
                        @org.praxisplatform.uischema.annotation.UiOption(value = "ATIVA", label = "Ativa"),
                        @org.praxisplatform.uischema.annotation.UiOption(value = "ENCERRADA", label = "Encerrada")
                }
        )
        @org.praxisplatform.uischema.filter.annotation.Filterable(
                operation = org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation.EQUAL
        )
        private String situacao;

        public String getSituacao() { return situacao; }
        public void setSituacao(String situacao) { this.situacao = situacao; }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/option-backed-invalid",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "situacao-valida",
                            label = "Ativas",
                            criteria = {
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(field = "situacao", values = {"ATIVA"})
                            }
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "situacao-inexistente",
                            label = "Canceladas",
                            criteria = {
                                    @org.praxisplatform.uischema.annotation.FilterCriterion(field = "situacao", values = {"CANCELADA"})
                            }
                    )
            }
    )
    private static class InvalidOptionQuickFilterController
            extends org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController<
                    ValidQuickView360DTO, Long, OptionBackedFilterDTO> {
        @Override
        protected org.praxisplatform.uischema.service.base.BaseResourceQueryService<
                ValidQuickView360DTO, Long, OptionBackedFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(ValidQuickView360DTO dto) {
            return null;
        }

        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @Test
    void validatesTypedUiOptionsAndCrossChecksQuickFilterValues() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        assertTrue(reviewer.review(ValidTypedOptionsDTO.class).issues().stream()
                .noneMatch(i -> i.severity() == SemanticMetadataIssueSeverity.ERROR));

        List<String> invalidCodes = reviewer.review(InvalidTypedOptionsDTO.class).issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .toList();
        assertTrue(invalidCodes.contains("uischema-options-source-conflict"));
        assertTrue(invalidCodes.contains("uischema-option-enum-invalid"));
        assertTrue(invalidCodes.contains("uischema-option-value-blank"));
        assertTrue(invalidCodes.contains("uischema-option-duplicate-value"));
        assertTrue(invalidCodes.contains("uischema-option-label-blank"));
        assertTrue(invalidCodes.contains("uischema-option-icon-invalid"));
        assertTrue(invalidCodes.contains("uischema-options-missing-value-key"));

        List<SemanticMetadataReviewIssue> qfIssues = reviewer.reviewResourceController(InvalidOptionQuickFilterController.class).issues();
        assertEquals(1, qfIssues.stream().filter(i -> "quick-filter-option-value-invalid".equals(i.code())).count());
        assertTrue(qfIssues.stream()
                .filter(i -> "quick-filter-option-value-invalid".equals(i.code()))
                .allMatch(i -> i.message().contains("CANCELADA")));
    }

    @Test
    void validatesCanonicalResourceFactVocabulariesDuplicatesAndInheritance() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        SemanticMetadataReviewReport validControllerFacts = reviewer.reviewResourceFacts(ValidInheritedFactController.class);
        assertFalse(validControllerFacts.hasErrors(), validControllerFacts.issues().toString());
        SemanticMetadataReviewReport validControllerReport = reviewer.reviewResourceController(ValidInheritedFactController.class);
        assertFalse(validControllerReport.hasErrors(), validControllerReport.issues().toString());

        Set<String> invalidControllerFactCodes = reviewer.reviewResourceFacts(InvalidResourceFactController.class).issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(invalidControllerFactCodes.containsAll(Set.of(
                "resource-fact-key-invalid",
                "resource-fact-duplicate-key",
                "resource-fact-resource-key-mismatch",
                "resource-fact-data-type-invalid",
                "resource-fact-source-kind-invalid",
                "resource-fact-authority-invalid",
                "resource-fact-evaluation-phase-invalid",
                "resource-fact-missing-value-policy-invalid",
                "resource-fact-scope-invalid",
                "resource-fact-tone-invalid",
                "resource-fact-icon-not-snake-case",
                "resource-fact-source-field-unknown",
                "resource-fact-threshold-tone-invalid"
        )));

        Set<String> unscopedFactCodes = reviewer.reviewResourceFacts(UnscopedBlankResourceKeyFactHost.class).issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(unscopedFactCodes.contains("resource-fact-resource-key-missing"));
    }

    @Test
    void validatesReactiveDeterminationsAndBulkGovernance() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        SemanticMetadataReviewReport validReport = reviewer.reviewResourceController(ValidDeterminationAndBulkController.class);
        assertFalse(validReport.hasErrors(), validReport.issues().toString());

        Set<String> invalidDtoCodes = reviewer.review(InvalidBulkEditableDTO.class).issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(invalidDtoCodes.containsAll(Set.of(
                "bulk-editable-invalid-mode",
                "bulk-editable-clear-requires-nullable-schema"
        )));

        Set<String> invalidControllerCodes = reviewer.reviewResourceController(InvalidDeterminationAndBulkController.class).issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(invalidControllerCodes.containsAll(Set.of(
                "reactive-determination-operation-id-missing",
                "reactive-determination-id-invalid",
                "reactive-determination-duplicate-id",
                "reactive-determination-scope-conflict",
                "reactive-determination-target-operation-unknown",
                "reactive-determination-input-mapping-invalid",
                "reactive-determination-output-mapping-invalid",
                "reactive-determination-input-field-unknown",
                "reactive-determination-input-request-field-unknown",
                "reactive-determination-output-field-unknown",
                "reactive-determination-output-response-field-unknown",
                "reactive-determination-json-pointer-invalid",
                "reactive-determination-source-field-unknown",
                "bulk-resource-operations-operation-id-missing",
                "bulk-protected-field-blank",
                "bulk-protected-field-duplicate",
                "bulk-protected-field-unknown",
                "bulk-protected-field-conflicts-with-bulk-editable"
        )));
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "nomeCompleto"
    )
    private static final class FactBackedResponseDTO {
        @Schema(description = "Identificador unico do item de amostra no catalogo.")
        @UISchema(label = "ID", controlType = FieldControlType.INPUT, group = "Geral")
        private Long id;

        @Schema(description = "Titulo principal exibido nos cartoes executivos.")
        @UISchema(label = "Titulo", controlType = FieldControlType.INPUT, group = "Geral")
        @org.praxisplatform.uischema.annotation.ResourceReference(resourceKey = "sample.facts", valueField = "id", surfaceId = "detail")
        private String nomeCompleto;

        @Schema(description = "Saldo de dias disponiveis apurados no backend.")
        @UISchema(label = "Saldo Dias", controlType = FieldControlType.INPUT, group = "Geral")
        private Integer saldoDias;

        public Long getId() { return id; }
        public String getNomeCompleto() { return nomeCompleto; }
        public Integer getSaldoDias() { return saldoDias; }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/facts-inherited",
            resourceKey = "sample.facts",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto"
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos",
                            label = "Ativos",
                            criteria = {@org.praxisplatform.uischema.annotation.FilterCriterion(field = "status", values = {"ATIVO"})}
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "com-atraso",
                            label = "Com Atraso",
                            criteria = {@org.praxisplatform.uischema.annotation.FilterCriterion(field = "diasAtraso", values = {"15"})}
                    )
            }
    )
    @org.praxisplatform.uischema.fact.ResourceFact(
            key = "saldoDias",
            label = "Saldo de Dias",
            description = "Saldo apurado direto do campo do DTO herdando resourceKey do controller.",
            dataType = "integer",
            sourceKind = "field",
            icon = "event_available",
            tone = "positive",
            thresholds = {
                    @org.praxisplatform.uischema.annotation.Threshold(equalsValue = "0", tone = "neutral"),
                    @org.praxisplatform.uischema.annotation.Threshold(min = 1, max = 5, tone = "secondary"),
                    @org.praxisplatform.uischema.annotation.Threshold(min = 6, max = 10, tone = "critical"),
                    @org.praxisplatform.uischema.annotation.Threshold(min = 11, tone = "negative")
            }
    )
    private static class ValidInheritedFactController
            extends org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController<
                    FactBackedResponseDTO, Long, SampleControllerFilterDTO> {
        @Override
        protected org.praxisplatform.uischema.service.base.BaseResourceQueryService<
                FactBackedResponseDTO, Long, SampleControllerFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(FactBackedResponseDTO dto) {
            return dto == null ? null : dto.getId();
        }

        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Detalhe 360."
        )
        public void detail() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(value = "/api/sample/facts-invalid", resourceKey = "sample.facts")
    @org.praxisplatform.uischema.fact.ResourceFact(
            key = "1bad key!",
            resourceKey = "other.resource",
            label = "Invalid Key",
            description = "Invalid fact key and conflicting resourceKey.",
            dataType = "bogus_type",
            sourceKind = "bogus_kind",
            authority = "client_side",
            evaluationPhase = "after_dinner",
            missingValuePolicy = "ignore",
            scope = "planet",
            tone = "rainbow",
            icon = "InvalidIcon",
            thresholds = {@org.praxisplatform.uischema.annotation.Threshold(min = 0, max = 10, tone = "neon")}
    )
    @org.praxisplatform.uischema.fact.ResourceFact(
            key = "missingFieldKey",
            label = "Missing DTO Field",
            description = "References field absent from backing DTO.",
            sourceKind = "field"
    )
    @org.praxisplatform.uischema.fact.ResourceFact(
            key = "missingFieldKey",
            label = "Duplicate Key",
            description = "Duplicate fact key on controller.",
            sourceKind = "computed"
    )
    private static class InvalidResourceFactController
            extends org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController<
                    FactBackedResponseDTO, Long, SampleControllerFilterDTO> {
        @Override
        protected org.praxisplatform.uischema.service.base.BaseResourceQueryService<
                FactBackedResponseDTO, Long, SampleControllerFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(FactBackedResponseDTO dto) {
            return null;
        }
    }

    @org.praxisplatform.uischema.fact.ResourceFact(
            key = "unscoped_fact",
            label = "Unscoped Fact",
            description = "Fails because host is not @ApiResource and resourceKey is blank."
    )
    private static class UnscopedBlankResourceKeyFactHost {
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "nomeCompleto"
    )
    private static class ValidDeterminationDTO {
        @Schema(description = "Identificador unico do calculo.")
        @UISchema(label = "ID", controlType = FieldControlType.INPUT, group = "Geral")
        private Long id;

        @Schema(description = "Titulo principal exibido nos cartoes.")
        @UISchema(label = "Titulo", controlType = FieldControlType.INPUT, group = "Geral")
        @org.praxisplatform.uischema.annotation.ResourceReference(resourceKey = "sample.det", valueField = "id", surfaceId = "detail")
        private String nomeCompleto;

        @Schema(description = "Salario base para previa reativa.")
        @UISchema(label = "Salario Base", controlType = FieldControlType.CURRENCY_INPUT, group = "Geral")
        private java.math.BigDecimal salarioBase;

        @Schema(description = "Gratificacao ajustavel em lote.", nullable = true)
        @UISchema(label = "Gratificacao", controlType = FieldControlType.CURRENCY_INPUT, group = "Geral")
        @org.praxisplatform.uischema.annotation.BulkEditable(allowClear = true)
        private java.math.BigDecimal gratificacao;

        @Schema(description = "Valor liquido previsto calculado pela previa reativa.")
        @UISchema(label = "Liquido Previsto", controlType = FieldControlType.CURRENCY_INPUT, group = "Geral")
        private java.math.BigDecimal valorLiquido;

        public Long getId() { return id; }
        public String getNomeCompleto() { return nomeCompleto; }
        public java.math.BigDecimal getSalarioBase() { return salarioBase; }
        public java.math.BigDecimal getGratificacao() { return gratificacao; }
        public java.math.BigDecimal getValorLiquido() { return valorLiquido; }
    }

    record DeterminationRequestPayload(java.math.BigDecimal baseInformada) {}
    record DeterminationResponsePayload(java.math.BigDecimal valorLiquido) {}

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/det-valid",
            resourceKey = "sample.det",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto"
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos",
                            label = "Ativos",
                            criteria = {@org.praxisplatform.uischema.annotation.FilterCriterion(field = "status", values = {"ATIVO"})}
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "com-atraso",
                            label = "Com Atraso",
                            criteria = {@org.praxisplatform.uischema.annotation.FilterCriterion(field = "diasAtraso", values = {"15"})}
                    )
            }
    )
    @org.praxisplatform.uischema.bulk.BulkResourceOperations(
            proposalOperationId = "sample.bulk.proposal",
            proposalResultsOperationId = "sample.bulk.proposal-results",
            executionOperationId = "sample.bulk.execution",
            executionResultsOperationId = "sample.bulk.results",
            cancelOperationId = "sample.bulk.cancel",
            protectedUpdateFields = {"salarioBase"}
    )
    private static class ValidDeterminationAndBulkController
            extends org.praxisplatform.uischema.controller.base.AbstractResourceController<
                    ValidDeterminationDTO, Long, SampleControllerFilterDTO, ValidDeterminationDTO, ValidDeterminationDTO> {
        @Override
        protected org.praxisplatform.uischema.service.base.BaseResourceService<
                ValidDeterminationDTO, Long, SampleControllerFilterDTO, ValidDeterminationDTO, ValidDeterminationDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(ValidDeterminationDTO dto) {
            return dto == null ? null : dto.getId();
        }

        @io.swagger.v3.oas.annotations.Operation(operationId = "createDetValid", summary = "Criar")
        @Override
        public org.springframework.http.ResponseEntity<org.praxisplatform.uischema.rest.response.RestApiResponse<ValidDeterminationDTO>> create(
                ValidDeterminationDTO dto
        ) {
            return null;
        }

        @io.swagger.v3.oas.annotations.Operation(operationId = "updateDetValid", summary = "Atualizar")
        @Override
        public org.springframework.http.ResponseEntity<org.praxisplatform.uischema.rest.response.RestApiResponse<ValidDeterminationDTO>> update(
                Long id,
                ValidDeterminationDTO dto
        ) {
            return null;
        }

        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Detalhe 360."
        )
        public void detail() {
        }

        @io.swagger.v3.oas.annotations.Operation(operationId = "previewDetValid", summary = "Preview")
        @org.praxisplatform.uischema.annotation.ReactiveDetermination(
                id = "sample.preview.valid",
                createOperationId = "createDetValid",
                updateOperationId = "updateDetValid",
                sourceFields = {"salarioBase"},
                inputs = {@org.praxisplatform.uischema.annotation.DeterminationInput(field = "salarioBase", request = "baseInformada")},
                outputs = {@org.praxisplatform.uischema.annotation.DeterminationOutput("valorLiquido")}
        )
        public org.springframework.http.ResponseEntity<org.praxisplatform.uischema.rest.response.RestApiResponse<DeterminationResponsePayload>> preview(
                @org.springframework.web.bind.annotation.RequestBody DeterminationRequestPayload body
        ) {
            return null;
        }
    }

    private static class InvalidBulkEditableDTO {
        @Schema(description = "Campo com modo invalido de edicao em lote e limpeza sem nullability.")
        @UISchema(label = "Campo Invalido", controlType = FieldControlType.INPUT, group = "Geral")
        @org.praxisplatform.uischema.annotation.BulkEditable(
                modes = {org.praxisplatform.uischema.bulk.BulkMode.DOMAIN_COMMAND},
                allowClear = true
        )
        private String campoInvalido;

        public String getCampoInvalido() { return campoInvalido; }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/det-invalid",
            resourceKey = "sample.det.invalid",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto"
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(id = "all", label = "Todos"),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "por-nome",
                            label = "Por Nome",
                            criteria = {@org.praxisplatform.uischema.annotation.FilterCriterion(field = "nome", values = {"a"})}
                    )
            }
    )
    @org.praxisplatform.uischema.bulk.BulkResourceOperations(
            proposalOperationId = "   ",
            proposalResultsOperationId = "r",
            executionOperationId = "e",
            executionResultsOperationId = "er",
            cancelOperationId = "c",
            protectedUpdateFields = {" ", "salarioBase", "salarioBase", "gratificacao", "campoFantasma"}
    )
    private static class InvalidDeterminationAndBulkController
            extends org.praxisplatform.uischema.controller.base.AbstractResourceController<
                    ValidDeterminationDTO, Long, SampleControllerFilterDTO, ValidDeterminationDTO, ValidDeterminationDTO> {
        @Override
        protected org.praxisplatform.uischema.service.base.BaseResourceService<
                ValidDeterminationDTO, Long, SampleControllerFilterDTO, ValidDeterminationDTO, ValidDeterminationDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(ValidDeterminationDTO dto) {
            return null;
        }

        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Detalhe 360."
        )
        public void detail() {
        }

        @org.praxisplatform.uischema.annotation.ReactiveDetermination(
                id = "bad id with spaces",
                createOperationId = "missingCreateOp",
                scopes = {@org.praxisplatform.uischema.annotation.DeterminationScope(
                        schemaOperationId = "missingScopeOp",
                        formMode = org.praxisplatform.uischema.determination.ReactiveDeterminationFormMode.CREATE
                )},
                sourceFields = {"fonteInexistente"},
                inputs = {
                        @org.praxisplatform.uischema.annotation.DeterminationInput(value = "x", field = "y"),
                        @org.praxisplatform.uischema.annotation.DeterminationInput(field = "campoFormInexistente", request = "reqFantasma")
                },
                outputs = {
                        @org.praxisplatform.uischema.annotation.DeterminationOutput(value = "a", response = "b"),
                        @org.praxisplatform.uischema.annotation.DeterminationOutput(response = "respFantasma", field = "outFormInexistente"),
                        @org.praxisplatform.uischema.annotation.DeterminationOutput("bad//pointer/")
                }
        )
        public DeterminationResponsePayload brokenOne(@org.springframework.web.bind.annotation.RequestBody DeterminationRequestPayload body) {
            return null;
        }

        @io.swagger.v3.oas.annotations.Operation(operationId = "detOpOne", summary = "Op 1")
        @org.praxisplatform.uischema.annotation.ReactiveDetermination(
                id = "dup.id",
                createOperationId = "unknownOp",
                inputs = {@org.praxisplatform.uischema.annotation.DeterminationInput("salarioBase")},
                outputs = {@org.praxisplatform.uischema.annotation.DeterminationOutput("valorLiquido")}
        )
        public DeterminationResponsePayload dupOne(@org.springframework.web.bind.annotation.RequestBody DeterminationRequestPayload body) {
            return null;
        }

        @io.swagger.v3.oas.annotations.Operation(operationId = "detOpTwo", summary = "Op 2")
        @org.praxisplatform.uischema.annotation.ReactiveDetermination(
                id = "dup.id",
                createOperationId = "unknownOpTwo",
                inputs = {@org.praxisplatform.uischema.annotation.DeterminationInput("salarioBase")},
                outputs = {@org.praxisplatform.uischema.annotation.DeterminationOutput("valorLiquido")}
        )
        public DeterminationResponsePayload dupTwo(@org.springframework.web.bind.annotation.RequestBody DeterminationRequestPayload body) {
            return null;
        }
    }

    private record ResourceEntityP50ExposureDTO(
            @Schema(description = "Identificador unico do colaborador.")
            @UISchema(label = "Codigo")
            @DomainGovernance(preset = DomainGovernancePreset.INTERNAL_OPERATIONAL)
            String code,

            @Schema(description = "Nome completo civil do colaborador.")
            @UISchema(label = "Nome")
            @DomainGovernance(preset = DomainGovernancePreset.LGPD_PERSONAL_DATA)
            String fullName,

            @Schema(description = "Numero de documento fiscal restrito do titular.")
            @UISchema(label = "Documento")
            @DomainGovernance(preset = DomainGovernancePreset.LGPD_PERSONAL_ID)
            String taxId,

            @Schema(description = "Token tecnico secreto de integracao.")
            @UISchema(label = "Token")
            @DomainGovernance(preset = DomainGovernancePreset.SECURITY_CREDENTIAL)
            String secretToken,

            @Schema(description = "Nome do departamento de lotacao.")
            @UISchema(label = "Departamento")
            @DomainGovernance(preset = DomainGovernancePreset.INTERNAL_OPERATIONAL)
            String departmentName
    ) {}

    private static class ResourceEntityBoundFilterDTO implements org.praxisplatform.uischema.filter.dto.GenericFilterDTO {
        @org.praxisplatform.uischema.filter.annotation.Filterable(operation = org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation.EQUAL, relation = "department.id")
        @UISchema(label = "Departamento", controlType = org.praxisplatform.uischema.FieldControlType.ENTITY_LOOKUP, endpoint = "/api/departments/option-sources/department/options/filter")
        private Long departmentId;

        @org.praxisplatform.uischema.filter.annotation.Filterable(operation = org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation.LIKE, relation = "fullName")
        @UISchema(label = "Nome")
        private String fullNameFilter;

        private String nonFilterableField;
    }

    @Test
    void extendsP50RestrictedFieldChecksToResourceEntityAndValidatesFiltersAgainstFilterDto() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        var leakyLookup = new org.praxisplatform.uischema.options.EntityLookupDescriptor(
                "employees",
                "code",
                List.of("fullName", "taxId"),
                "status",
                null,
                null,
                List.of("code", "fullName", "taxId"),
                java.util.Map.of(),
                new org.praxisplatform.uischema.options.LookupSelectionPolicy(null, "status", List.of("ACTIVE"), List.of(), true, null, null),
                org.praxisplatform.uischema.options.LookupCapabilities.standardDirectory(),
                org.praxisplatform.uischema.options.LookupDetailDescriptor.forSurface("workforce.employees", "detail", "detail"),
                new org.praxisplatform.uischema.options.LookupDisplayDescriptor(
                        "directory", "form", "comfortable", "inline", "list", "fullName",
                        List.of(new org.praxisplatform.uischema.options.LookupDisplayFieldDescriptor(
                                "secretToken", "secretToken", "Token", "lock", "text", "neutral", null)),
                        List.of("fullName"), List.of(), null, false, true, true, false, false, true, java.util.Map.of(), 0),
                new org.praxisplatform.uischema.options.LookupFilteringDescriptor(
                        List.of(new org.praxisplatform.uischema.options.LookupFilterDefinition(
                                "taxId", "Documento", "text", List.of("equals"), "equals", null, false, false)),
                        java.util.Map.of(), List.of(), null, List.of(), null, List.of()),
                new org.praxisplatform.uischema.options.LookupDialogDescriptor(
                        true, "Employees", "lg", true,
                        List.of(new org.praxisplatform.uischema.options.LookupResultColumnDescriptor("taxId", "Documento", "custom")))
        );
        var leakySource = new org.praxisplatform.uischema.options.OptionSourceDescriptor(
                "employees",
                org.praxisplatform.uischema.options.OptionSourceType.RESOURCE_ENTITY,
                "/api/employees",
                "employeeId",
                "id",
                "fullName",
                "id",
                List.of(),
                java.util.Map.of(),
                org.praxisplatform.uischema.options.OptionSourcePolicy.defaults(),
                leakyLookup
        );

        SemanticMetadataReviewReport p50Report = reviewer.review(ResourceEntityP50ExposureDTO.class, List.of(leakySource), null);
        assertTrue(p50Report.hasErrors());
        assertTrue(p50Report.issues().stream().anyMatch(i ->
                "restricted-field-in-analytics-or-option-source".equals(i.code()) && "taxId".equals(i.fieldName())));
        assertTrue(p50Report.issues().stream().anyMatch(i ->
                "restricted-field-in-analytics-or-option-source".equals(i.code()) && "secretToken".equals(i.fieldName())));
        assertTrue(p50Report.issues().stream().noneMatch(i ->
                "restricted-field-in-analytics-or-option-source".equals(i.code()) && "fullName".equals(i.fieldName())),
                "Exportable LGPD_PERSONAL_DATA directory label/display must pass P50");

        var validDerivedFiltering = org.praxisplatform.uischema.options.LookupFilteringDescriptor
                .builderFromFilterDto(ResourceEntityBoundFilterDTO.class)
                .sortOptions(List.of(new org.praxisplatform.uischema.options.LookupSortOption("code", "code", "asc", "Code")))
                .defaultSort("code")
                .searchStrategies(List.of(new org.praxisplatform.uischema.options.LookupSearchStrategyDefinition("text", "descriptive-text", 2)))
                .build();
        var validLookup = org.praxisplatform.uischema.options.EntityLookupDescriptor.directoryBuilder("employees", "code", "fullName")
                .filtering(validDerivedFiltering)
                .detailSurface("workforce.employees", "detail", "detail")
                .build();
        var validSource = new org.praxisplatform.uischema.options.OptionSourceDescriptor(
                "employees",
                org.praxisplatform.uischema.options.OptionSourceType.RESOURCE_ENTITY,
                "/api/employees",
                "employeeId",
                "id",
                "fullName",
                "id",
                List.of(),
                java.util.Map.of(),
                org.praxisplatform.uischema.options.OptionSourcePolicy.defaults(),
                validLookup
        );
        SemanticMetadataReviewReport validFilterReport = reviewer.reviewOptionSourceDescriptor(validSource, ResourceEntityBoundFilterDTO.class);
        assertFalse(validFilterReport.hasErrors(), validFilterReport.issues().toString());

        var badFiltering = new org.praxisplatform.uischema.options.LookupFilteringDescriptor(
                List.of(
                        new org.praxisplatform.uischema.options.LookupFilterDefinition(
                                "unknownField", "Unknown", "text", List.of("equals"), "equals", null, false, false),
                        new org.praxisplatform.uischema.options.LookupFilterDefinition(
                                "nonFilterableField", "NonFilterable", "text", List.of("equals"), "equals", null, false, false),
                        new org.praxisplatform.uischema.options.LookupFilterDefinition(
                                "departmentId", "Dept", "reference", List.of("equals"), "equals", "department",
                                List.of(), java.util.Map.of(), List.of("missingDep"), java.util.Map.of("missingDep", "x"),
                                false, false, "wrong.relation")
                ),
                java.util.Map.of(), List.of(), null, List.of(), null, List.of());
        var badLookup = org.praxisplatform.uischema.options.EntityLookupDescriptor.directoryBuilder("employees", "code", "fullName")
                .filtering(badFiltering)
                .detailSurface("workforce.employees", "detail", "detail")
                .build();
        var badSource = new org.praxisplatform.uischema.options.OptionSourceDescriptor(
                "employees",
                org.praxisplatform.uischema.options.OptionSourceType.RESOURCE_ENTITY,
                "/api/employees",
                "employeeId",
                "id",
                "fullName",
                "id",
                List.of(),
                java.util.Map.of(),
                org.praxisplatform.uischema.options.OptionSourcePolicy.defaults(),
                badLookup
        );
        var registry = org.praxisplatform.uischema.options.OptionSourceRegistry.builder()
                .add(ResourceEntityP50ExposureDTO.class, badSource)
                .build();
        SemanticMetadataReviewReport badFilterReport = reviewer.reviewOptionSourceRegistry(
                registry, java.util.Map.of("employees", ResourceEntityBoundFilterDTO.class));
        Set<String> codes = badFilterReport.issues().stream().map(SemanticMetadataReviewIssue::code).collect(Collectors.toSet());
        assertTrue(codes.contains("option-source-filter-field-unknown"));
        assertTrue(codes.contains("option-source-filter-field-not-filterable"));
        assertTrue(codes.contains("option-source-filter-relation-mismatch"));
        assertTrue(codes.contains("option-source-filter-dependency-unknown"));
    }

    private static class LayoutAndAffixWarningDTO {
        @Schema(description = "Identificador operacional do registro no catalogo corporativo.")
        @UISchema(label = "Codigo", preset = UISchemaPreset.ENTERPRISE_CODE, icon = "tag", group = "Identificacao", order = 10, colSpan = 4)
        String code;

        @Schema(description = "Codigo externo usado na integracao com outros sistemas.")
        @UISchema(label = "Codigo externo", group = "Identificacao", order = 20)
        String externalCode;

        @Schema(description = "Percentual de alocacao aplicado ao contrato de trabalho.")
        @UISchema(
                label = "Percentual",
                group = "Parametros",
                order = 30,
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "presentation.icon", value = "percent"),
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "presentation.suffix", value = "%")
                }
        )
        Double allocationPercent;
    }

    @Test
    void warnsOnPartialColSpanRowPackingAndRedundantPresentationIconAffixes() {
        SemanticMetadataReviewReport report = new SemanticMetadataReviewer().review(LayoutAndAffixWarningDTO.class);
        assertFalse(report.hasErrors(), report.issues().toString());
        List<SemanticMetadataReviewIssue> warnings = report.issues().stream()
                .filter(i -> i.severity() == SemanticMetadataIssueSeverity.WARNING)
                .toList();
        assertTrue(warnings.stream().anyMatch(i ->
                "uischema-group-colspan-partial-row".equals(i.code()) && "code".equals(i.fieldName())),
                warnings.toString());
        assertTrue(warnings.stream().anyMatch(i ->
                "presentation-icon-affix-redundant".equals(i.code()) && "code".equals(i.fieldName())),
                warnings.toString());
        assertTrue(warnings.stream().anyMatch(i ->
                "presentation-icon-affix-redundant".equals(i.code()) && "allocationPercent".equals(i.fieldName())),
                warnings.toString());
    }

    private static class ExtendedAffixWarningDTO {
        @Schema(description = "Codigo textual sem preset com prefixo cerquilha redundante.")
        @UISchema(
                label = "Codigo custom",
                group = "Geral",
                icon = "tag",
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "presentation.prefix", value = "#")
                }
        )
        String nonPresetCode;

        @Schema(description = "Taxa percentual com icone percent redundante.")
        @UISchema(
                label = "Aliquota",
                group = "Geral",
                numericFormat = org.praxisplatform.uischema.NumericFormat.PERCENT,
                icon = "percent"
        )
        Double taxPercent;

        @Schema(description = "Valor monetario com icone attach_money redundante.")
        @UISchema(
                label = "Teto",
                group = "Geral",
                numericFormat = org.praxisplatform.uischema.NumericFormat.CURRENCY,
                icon = "attach_money"
        )
        java.math.BigDecimal currencyCap;

        @Schema(description = "Taxa percentual usando preset sem icone explicito.")
        @UISchema(
                label = "Indice",
                group = "Geral",
                preset = UISchemaPreset.PERCENTAGE_RATE
        )
        Double cleanRate;
    }

    @Test
    void presentationIconAffixRedundancyCoversNonPresetAndNumericFormatsWithoutFalsePositives() {
        SemanticMetadataReviewReport report = new SemanticMetadataReviewer().review(ExtendedAffixWarningDTO.class);
        assertFalse(report.hasErrors(), report.issues().toString());
        List<String> redundantFields = report.issues().stream()
                .filter(i -> "presentation-icon-affix-redundant".equals(i.code()))
                .map(SemanticMetadataReviewIssue::fieldName)
                .toList();
        assertTrue(redundantFields.contains("nonPresetCode"), redundantFields.toString());
        assertTrue(redundantFields.contains("taxPercent"), redundantFields.toString());
        assertTrue(redundantFields.contains("currencyCap"), redundantFields.toString());
        assertFalse(redundantFields.contains("cleanRate"), redundantFields.toString());
    }

    private static class ValidDefaultGranularityDTO {
        @Schema(description = "Faixa de competencia contabil selecionada no calendario mensal.")
        @UISchema(
                label = "Competencia contabil",
                controlType = FieldControlType.DATE_RANGE,
                defaultGranularity = org.praxisplatform.uischema.DateGranularity.MONTH
        )
        List<java.time.LocalDate> accountingPeriodBetween;

        @Schema(description = "Intervalo inline exibido em escala anual.")
        @UISchema(
                label = "Exercicio fiscal",
                controlType = FieldControlType.INLINE_DATE_RANGE,
                defaultGranularity = org.praxisplatform.uischema.DateGranularity.YEAR
        )
        List<java.time.LocalDate> fiscalYearsBetween;

        @Schema(description = "Data de referencia mensal utilizando seletor inline unico.")
        @UISchema(
                label = "Mes de referencia",
                controlType = FieldControlType.INLINE_DATE,
                defaultGranularity = org.praxisplatform.uischema.DateGranularity.MONTH
        )
        java.time.LocalDate referenceMonth;

        @Schema(description = "Periodo selecionado automaticamente via preset de intervalo.")
        @UISchema(
                label = "Periodo por preset",
                preset = UISchemaPreset.DATE_RANGE,
                defaultGranularity = org.praxisplatform.uischema.DateGranularity.MONTH
        )
        List<java.time.LocalDate> presetPeriodBetween;

        @Schema(description = "Periodo inferido pelo tipo Java List de datas.")
        @UISchema(
                label = "Periodo inferido",
                defaultGranularity = org.praxisplatform.uischema.DateGranularity.MONTH
        )
        List<java.time.LocalDate> inferredTemporalList;

        @Schema(description = "Intervalo de datas diario sem granularidade explicita.")
        @UISchema(label = "Data evento", controlType = FieldControlType.DATE_PICKER)
        java.time.LocalDate eventDate;
    }

    private static class InvalidDefaultGranularityDTO {
        @Schema(description = "Campo com valor invalido em extraProperties para defaultGranularity.")
        @UISchema(
                label = "Trimestre invalido",
                controlType = FieldControlType.DATE_RANGE,
                extraProperties = @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                        name = "defaultGranularity",
                        value = "quarter"
                )
        )
        List<java.time.LocalDate> invalidWireValue;

        @Schema(description = "Campo com conflito entre atributo tipado e extraProperties.")
        @UISchema(
                label = "Conflito granularidade",
                controlType = FieldControlType.DATE_RANGE,
                defaultGranularity = org.praxisplatform.uischema.DateGranularity.MONTH,
                extraProperties = @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                        name = "defaultGranularity",
                        value = "year"
                )
        )
        List<java.time.LocalDate> conflictingValues;

        @Schema(description = "Campo legado usando extraProperties quando deveria usar DateGranularity.")
        @UISchema(
                label = "Legado extra",
                controlType = FieldControlType.DATE_RANGE,
                extraProperties = @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                        name = "defaultGranularity",
                        value = "month"
                )
        )
        List<java.time.LocalDate> legacyExtraOnly;

        @Schema(description = "Controle inlineMonthRange nao aceita defaultGranularity.")
        @UISchema(
                label = "Slider mensal",
                controlType = FieldControlType.INLINE_MONTH_RANGE,
                defaultGranularity = org.praxisplatform.uischema.DateGranularity.MONTH
        )
        List<Integer> incompatibleControl;

        @Schema(description = "Preset monetario incompativel com defaultGranularity.")
        @UISchema(
                label = "Valor monetario",
                preset = UISchemaPreset.MONETARY_AMOUNT,
                defaultGranularity = org.praxisplatform.uischema.DateGranularity.MONTH
        )
        java.math.BigDecimal incompatiblePreset;

        @Schema(description = "Campo textual simples incompativel com defaultGranularity.")
        @UISchema(
                label = "Codigo textual",
                defaultGranularity = org.praxisplatform.uischema.DateGranularity.MONTH
        )
        String incompatibleTextField;

        @Schema(description = "Carimbo de data e hora incompatível no modo AUTO por resolver dateTime.")
        @UISchema(
                label = "Instante padrao",
                defaultGranularity = org.praxisplatform.uischema.DateGranularity.MONTH
        )
        java.time.LocalDateTime incompatibleDateTimeDefault;

        @Schema(description = "Carimbo de data e hora com type DATE ainda resolve dateTime no modo AUTO.")
        @UISchema(
                label = "Instante com type DATE",
                type = org.praxisplatform.uischema.FieldDataType.DATE,
                defaultGranularity = org.praxisplatform.uischema.DateGranularity.MONTH
        )
        java.time.LocalDateTime incompatibleDateTimeWithDateType;

        @Schema(description = "Duplicacao redundante do mesmo valor entre atributo tipado e extraProperties.")
        @UISchema(
                label = "Duplicidade mes",
                controlType = FieldControlType.DATE_RANGE,
                defaultGranularity = org.praxisplatform.uischema.DateGranularity.MONTH,
                extraProperties = @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                        name = "defaultGranularity",
                        value = "month"
                )
        )
        List<java.time.LocalDate> redundantTypedAndExtra;
    }

    @Test
    void validatesDefaultGranularityContractsWithoutFalsePositives() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        SemanticMetadataReviewReport validReport = reviewer.review(ValidDefaultGranularityDTO.class);
        assertTrue(validReport.issues().isEmpty(), validReport.issues().toString());

        SemanticMetadataReviewReport invalidReport = reviewer.review(InvalidDefaultGranularityDTO.class);
        assertTrue(invalidReport.hasErrors(), invalidReport.issues().toString());

        assertTrue(invalidReport.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "uischema-default-granularity-invalid".equals(i.code())
                        && "invalidWireValue".equals(i.fieldName())),
                invalidReport.issues().toString());
        assertTrue(invalidReport.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "uischema-default-granularity-conflict".equals(i.code())
                        && "conflictingValues".equals(i.fieldName())),
                invalidReport.issues().toString());
        assertTrue(invalidReport.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.WARNING
                        && "uischema-default-granularity-prefer-typed-attribute".equals(i.code())
                        && "legacyExtraOnly".equals(i.fieldName())),
                invalidReport.issues().toString());
        assertTrue(invalidReport.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.WARNING
                        && "uischema-default-granularity-prefer-typed-attribute".equals(i.code())
                        && "redundantTypedAndExtra".equals(i.fieldName())),
                invalidReport.issues().toString());
        assertTrue(invalidReport.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "uischema-default-granularity-control-type-incompatible".equals(i.code())
                        && "incompatibleControl".equals(i.fieldName())),
                invalidReport.issues().toString());
        assertTrue(invalidReport.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "uischema-default-granularity-control-type-incompatible".equals(i.code())
                        && "incompatiblePreset".equals(i.fieldName())),
                invalidReport.issues().toString());
        assertTrue(invalidReport.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "uischema-default-granularity-control-type-incompatible".equals(i.code())
                        && "incompatibleTextField".equals(i.fieldName())),
                invalidReport.issues().toString());
        assertTrue(invalidReport.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "uischema-default-granularity-control-type-incompatible".equals(i.code())
                        && "incompatibleDateTimeDefault".equals(i.fieldName())),
                invalidReport.issues().toString());
        assertTrue(invalidReport.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "uischema-default-granularity-control-type-incompatible".equals(i.code())
                        && "incompatibleDateTimeWithDateType".equals(i.fieldName())),
                invalidReport.issues().toString());
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/items",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos",
                            label = "Ativos",
                            icon = "check_circle",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "statuses", values = "ATIVO")
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "suspensos",
                            label = "Suspensos",
                            icon = "pause_circle",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "statuses", values = "SUSPENSO")
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "todos-estados",
                            label = "Todos os estados",
                            icon = "list",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "statuses", values = {"ATIVO", "SUSPENSO"})
                    )
            }
    )
    private static class ConcentratedQuickFilterController
            extends GenericBaseController<ValidQuickView360DTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/items",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos",
                            label = "Ativos",
                            icon = "check_circle",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "statuses", values = "ATIVO")
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "suspensos",
                            label = "Suspensos",
                            icon = "pause_circle",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "statuses", values = "SUSPENSO")
                    )
            }
    )
    private static class TwoMonoFieldQuickFilterController
            extends GenericBaseController<ValidQuickView360DTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/items",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos",
                            label = "Ativos",
                            icon = "check_circle",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "statuses", values = "ATIVO")
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "suspensos",
                            label = "Suspensos",
                            icon = "pause_circle",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "statuses", values = "SUSPENSO")
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "prioritarios",
                            label = "Prioritarios",
                            icon = "priority_high",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "prioritario", bool = true)
                    )
            }
    )
    private static class DiversifiedQuickFilterController
            extends GenericBaseController<ValidQuickView360DTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    private static class TwoEligiblePlusCredentialFilterDTO implements org.praxisplatform.uischema.filter.dto.GenericFilterDTO {
        @org.praxisplatform.uischema.filter.annotation.Filterable
        private List<SampleFilterStatus> statuses;

        @org.praxisplatform.uischema.filter.annotation.Filterable
        private Boolean prioritario;

        @org.praxisplatform.uischema.filter.annotation.Filterable
        @DomainGovernance(preset = DomainGovernancePreset.SECURITY_CREDENTIAL, reason = "Token tecnico secreto")
        private String apiSecretToken;
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/items",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos",
                            label = "Ativos",
                            icon = "check_circle",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "statuses", values = "ATIVO")
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "suspensos",
                            label = "Suspensos",
                            icon = "pause_circle",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "statuses", values = "SUSPENSO")
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "quebrado",
                            label = "Campo ausente",
                            icon = "error",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "campoInexistente", values = "X")
                    )
            }
    )
    private static class TwoValidPlusBrokenQuickFilterController
            extends GenericBaseController<ValidQuickView360DTO, Long, SampleControllerFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @org.praxisplatform.uischema.annotation.ApiResource(
            value = "/api/sample/items",
            resourceKey = "sample.items",
            identity = @org.praxisplatform.uischema.annotation.ResourceIdentity(
                    keyField = "id",
                    titleField = "nomeCompleto",
                    subtitleField = "email",
                    metadataFields = {"cargoNome", "departamentoNome"}
            ),
            quickFilters = {
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "ativos",
                            label = "Ativos",
                            icon = "check_circle",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "statuses", values = "ATIVO")
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "suspensos",
                            label = "Suspensos",
                            icon = "pause_circle",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "statuses", values = "SUSPENSO")
                    ),
                    @org.praxisplatform.uischema.annotation.QuickFilter(
                            id = "todos-estados",
                            label = "Todos os estados",
                            icon = "list",
                            criteria = @org.praxisplatform.uischema.annotation.FilterCriterion(field = "statuses", values = {"ATIVO", "SUSPENSO"})
                    )
            }
    )
    private static class LimitedEligibleFilterDtoController
            extends GenericBaseController<ValidQuickView360DTO, Long, TwoEligiblePlusCredentialFilterDTO> {
        @org.praxisplatform.uischema.annotation.UiSurface(
                id = "detail",
                kind = org.praxisplatform.uischema.surface.SurfaceKind.VIEW,
                scope = org.praxisplatform.uischema.surface.SurfaceScope.ITEM,
                title = "Detalhe",
                description = "Ficha 360° do item."
        )
        public void getById() {
        }
    }

    @Test
    void warnsWhenThreeOrMoreQuickFiltersTargetASingleFieldDespiteMultipleFilterDimensions() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        SemanticMetadataReviewReport concentrated = reviewer.reviewResourceController(
                ConcentratedQuickFilterController.class
        );
        assertFalse(concentrated.hasErrors(), concentrated.issues().toString());
        assertTrue(concentrated.issues().stream().anyMatch(i ->
                i.severity() == SemanticMetadataIssueSeverity.WARNING
                        && "quick-filter-single-field-concentration".equals(i.code())),
                concentrated.issues().toString());

        SemanticMetadataReviewReport diversified = reviewer.reviewResourceController(
                DiversifiedQuickFilterController.class
        );
        assertFalse(diversified.hasErrors(), diversified.issues().toString());
        assertFalse(diversified.issues().stream().anyMatch(i ->
                "quick-filter-single-field-concentration".equals(i.code())),
                diversified.issues().toString());

        SemanticMetadataReviewReport twoMonoField = reviewer.reviewResourceController(
                TwoMonoFieldQuickFilterController.class
        );
        assertFalse(twoMonoField.hasErrors(), twoMonoField.issues().toString());
        assertFalse(twoMonoField.issues().stream().anyMatch(i ->
                "quick-filter-single-field-concentration".equals(i.code())),
                twoMonoField.issues().toString());

        SemanticMetadataReviewReport twoPlusBroken = reviewer.reviewResourceController(
                TwoValidPlusBrokenQuickFilterController.class
        );
        assertTrue(twoPlusBroken.hasErrors());
        assertTrue(twoPlusBroken.issues().stream().anyMatch(i ->
                "quick-filter-target-field-missing".equals(i.code())));
        assertFalse(twoPlusBroken.issues().stream().anyMatch(i ->
                "quick-filter-single-field-concentration".equals(i.code())),
                twoPlusBroken.issues().toString());

        SemanticMetadataReviewReport onlyTwoEligible = reviewer.reviewResourceController(
                LimitedEligibleFilterDtoController.class
        );
        assertFalse(onlyTwoEligible.hasErrors(), onlyTwoEligible.issues().toString());
        assertFalse(onlyTwoEligible.issues().stream().anyMatch(i ->
                "quick-filter-single-field-concentration".equals(i.code())),
                onlyTwoEligible.issues().toString());
    }

    @Test
    void emitsNonBlockingWarningsForRestrictedTitleFieldAndStatusWithoutOptionTone() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();
        SemanticMetadataReviewReport report = reviewer.review(QuickViewWarningProbeDTO.class);

        assertFalse(report.hasErrors(), report.issues().toString());
        List<SemanticMetadataReviewIssue> warnings = report.issues().stream()
                .filter(i -> i.severity() == SemanticMetadataIssueSeverity.WARNING)
                .toList();
        Set<String> warningCodes = warnings.stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(warningCodes.contains("resource-identity-title-restricted"));
        assertTrue(warningCodes.contains("quick-view-status-missing-tone"));
    }

    @Test
    void detectsRestrictedDomainGovernanceOnTitleFieldAndIgnoresBaselineReadAuthorities() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        SemanticMetadataReviewReport governedReport = reviewer.review(GovernedSensitiveTitleProbeDTO.class);
        assertFalse(governedReport.hasErrors(), governedReport.issues().toString());
        assertTrue(
                governedReport.issues().stream()
                        .anyMatch(i -> i.severity() == SemanticMetadataIssueSeverity.WARNING
                                && "resource-identity-title-restricted".equals(i.code())
                                && "sensitiveDiagnosis".equals(i.fieldName())),
                governedReport.issues().toString()
        );

        SemanticMetadataReviewReport baselineReport = reviewer.review(BaselineReadAuthorityTitleProbeDTO.class);
        assertFalse(baselineReport.hasErrors(), baselineReport.issues().toString());
        assertFalse(
                baselineReport.issues().stream()
                        .anyMatch(i -> "resource-identity-title-restricted".equals(i.code())),
                baselineReport.issues().toString()
        );

        SemanticMetadataReviewReport orAuthorityReport = reviewer.review(OrAuthorityTitleProbeDTO.class);
        assertFalse(orAuthorityReport.hasErrors(), orAuthorityReport.issues().toString());
        assertFalse(
                orAuthorityReport.issues().stream()
                        .anyMatch(i -> "resource-identity-title-restricted".equals(i.code())),
                orAuthorityReport.issues().toString()
        );

        SemanticMetadataReviewReport credentialReport = reviewer.review(CredentialTitleProbeDTO.class);
        assertFalse(credentialReport.hasErrors(), credentialReport.issues().toString());
        assertTrue(
                credentialReport.issues().stream()
                        .anyMatch(i -> i.severity() == SemanticMetadataIssueSeverity.WARNING
                                && "resource-identity-title-restricted".equals(i.code())
                                && "credentialCode".equals(i.fieldName())),
                credentialReport.issues().toString()
        );
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "restrictedMotivo",
            subtitleField = "personName",
            metadataFields = {"orgName", "status"}
    )
    static final class QuickViewWarningProbeDTO {
        @Schema(description = "Identificador do registro.")
        @UISchema(label = "ID")
        private Long id;

        @Schema(description = "Motivo clínico ou funcional do afastamento.")
        @UISchema(
                label = "Motivo",
                visibleForAuthorities = {"ROLE_CLINICAL_READ"}
        )
        private String restrictedMotivo;

        @Schema(description = "Nome do servidor vinculado ao registro.")
        @UISchema(label = "Servidor")
        private String personName;

        @Schema(description = "Órgão de lotação do servidor.")
        @UISchema(label = "Órgão", icon = "business")
        private String orgName;

        @Schema(description = "Situação operacional atual do registro.")
        @UISchema(
                label = "Situação",
                preset = org.praxisplatform.uischema.extension.annotation.UISchemaPreset.ENTERPRISE_STATUS,
                optionItems = {
                        @org.praxisplatform.uischema.annotation.UiOption(value = "ATIVO", label = "Ativo"),
                        @org.praxisplatform.uischema.annotation.UiOption(value = "INATIVO", label = "Inativo")
                }
        )
        private String status;

        @Schema(description = "Primeiro campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 1", quickViewVisible = true, quickViewOrder = 1)
        private String f1;

        @Schema(description = "Segundo campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 2", quickViewVisible = true, quickViewOrder = 2)
        private String f2;

        @Schema(description = "Terceiro campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 3", quickViewVisible = true, quickViewOrder = 3)
        private String f3;

        @Schema(description = "Quarto campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 4", quickViewVisible = true, quickViewOrder = 4)
        private String f4;
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "sensitiveDiagnosis",
            subtitleField = "personName",
            metadataFields = {"orgName"}
    )
    static final class GovernedSensitiveTitleProbeDTO {
        @Schema(description = "Identificador do registro.")
        @UISchema(label = "ID")
        private Long id;

        @Schema(description = "Diagnóstico clínico protegido sob sigilo legal.")
        @UISchema(label = "Diagnóstico")
        @org.praxisplatform.uischema.annotation.DomainGovernance(
                preset = org.praxisplatform.uischema.annotation.DomainGovernancePreset.LGPD_SENSITIVE_DATA,
                reason = "Dado clínico protegido pelo Art. 11 da LGPD."
        )
        private String sensitiveDiagnosis;

        @Schema(description = "Nome do servidor vinculado ao registro.")
        @UISchema(label = "Servidor")
        private String personName;

        @Schema(description = "Órgão de lotação do servidor.")
        @UISchema(label = "Órgão")
        private String orgName;

        @Schema(description = "Primeiro campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 1", quickViewVisible = true, quickViewOrder = 1)
        private String f1;

        @Schema(description = "Segundo campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 2", quickViewVisible = true, quickViewOrder = 2)
        private String f2;

        @Schema(description = "Terceiro campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 3", quickViewVisible = true, quickViewOrder = 3)
        private String f3;

        @Schema(description = "Quarto campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 4", quickViewVisible = true, quickViewOrder = 4)
        private String f4;
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "publicTitle",
            subtitleField = "personName",
            metadataFields = {"orgName"}
    )
    static final class BaselineReadAuthorityTitleProbeDTO {
        @Schema(description = "Identificador do registro.")
        @UISchema(label = "ID", visibleForAuthorities = {"APP_READ"})
        private Long id;

        @Schema(description = "Nome ou descrição principal acessível por leitura padrão.")
        @UISchema(label = "Título Público", visibleForAuthorities = {"APP_READ"})
        private String publicTitle;

        @Schema(description = "Nome do servidor vinculado ao registro.")
        @UISchema(label = "Servidor")
        private String personName;

        @Schema(description = "Órgão de lotação do servidor.")
        @UISchema(label = "Órgão")
        private String orgName;

        @Schema(description = "Primeiro campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 1", quickViewVisible = true, quickViewOrder = 1)
        private String f1;

        @Schema(description = "Segundo campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 2", quickViewVisible = true, quickViewOrder = 2)
        private String f2;

        @Schema(description = "Terceiro campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 3", quickViewVisible = true, quickViewOrder = 3)
        private String f3;

        @Schema(description = "Quarto campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 4", quickViewVisible = true, quickViewOrder = 4)
        private String f4;
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "sharedTitle",
            subtitleField = "personName",
            metadataFields = {"orgName"}
    )
    static final class OrAuthorityTitleProbeDTO {
        @Schema(description = "Identificador do registro.")
        @UISchema(label = "ID")
        private Long id;

        @Schema(description = "Título visível por qualquer usuário padrão ou administrador.")
        @UISchema(label = "Título Compartilhado", visibleForAuthorities = {"ROLE_USER", "ROLE_ADMIN"})
        private String sharedTitle;

        @Schema(description = "Nome do servidor vinculado ao registro.")
        @UISchema(label = "Servidor")
        private String personName;

        @Schema(description = "Órgão de lotação do servidor.")
        @UISchema(label = "Órgão")
        private String orgName;

        @Schema(description = "Primeiro campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 1", quickViewVisible = true, quickViewOrder = 1)
        private String f1;

        @Schema(description = "Segundo campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 2", quickViewVisible = true, quickViewOrder = 2)
        private String f2;

        @Schema(description = "Terceiro campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 3", quickViewVisible = true, quickViewOrder = 3)
        private String f3;

        @Schema(description = "Quarto campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 4", quickViewVisible = true, quickViewOrder = 4)
        private String f4;
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(
            keyField = "id",
            titleField = "credentialCode",
            subtitleField = "personName",
            metadataFields = {"orgName"}
    )
    static final class CredentialTitleProbeDTO {
        @Schema(description = "Identificador do registro.")
        @UISchema(label = "ID")
        private Long id;

        @Schema(description = "Identificador ou token protegido por segredo de segurança.")
        @UISchema(label = "Credencial")
        @org.praxisplatform.uischema.annotation.DomainGovernance(
                preset = org.praxisplatform.uischema.annotation.DomainGovernancePreset.SECURITY_CREDENTIAL,
                reason = "Credencial de acesso restrito."
        )
        private String credentialCode;

        @Schema(description = "Nome do servidor vinculado ao registro.")
        @UISchema(label = "Servidor")
        private String personName;

        @Schema(description = "Órgão de lotação do servidor.")
        @UISchema(label = "Órgão")
        private String orgName;

        @Schema(description = "Primeiro campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 1", quickViewVisible = true, quickViewOrder = 1)
        private String f1;

        @Schema(description = "Segundo campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 2", quickViewVisible = true, quickViewOrder = 2)
        private String f2;

        @Schema(description = "Terceiro campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 3", quickViewVisible = true, quickViewOrder = 3)
        private String f3;

        @Schema(description = "Quarto campo resumido exibido no Quick View.")
        @UISchema(label = "Campo 4", quickViewVisible = true, quickViewOrder = 4)
        private String f4;
    }

    @java.lang.annotation.Target({
            java.lang.annotation.ElementType.FIELD,
            java.lang.annotation.ElementType.METHOD,
            java.lang.annotation.ElementType.RECORD_COMPONENT,
            java.lang.annotation.ElementType.ANNOTATION_TYPE
    })
    @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
    @org.praxisplatform.uischema.annotation.UiFormat(currency = "BRL", locale = "pt-BR", decimalPlaces = 2)
    @interface BrlFormatStereotype {
    }

    static final class ValidUiFormatAndRangeDTO {
        @Schema(description = "Salario base contratual do colaborador.")
        @UISchema(preset = UISchemaPreset.MONETARY_AMOUNT, label = "Salario base")
        @BrlFormatStereotype
        private java.math.BigDecimal baseSalary;

        @Schema(description = "Data de admissao civil do colaborador.")
        @UISchema(preset = UISchemaPreset.LOCAL_DATE, label = "Admissao")
        @org.praxisplatform.uischema.annotation.UiFormat(locale = "pt-BR", displayFormat = "dd/MM/yyyy")
        private java.time.LocalDate admissionDate;

        @Schema(description = "Faixa salarial utilizada para filtragem operacional.")
        @UISchema(
                label = "Faixa salarial",
                controlType = FieldControlType.INLINE_CURRENCY_RANGE,
                numericMin = "0",
                numericMax = "50000"
        )
        @BrlFormatStereotype
        @org.praxisplatform.uischema.annotation.UiRange(
                panelTitle = "Faixa salarial",
                panelIcon = "payments",
                sliderStep = "500",
                shiftStep = "1000",
                minDistance = "500",
                maxDistance = "40000",
                operatorModes = {
                        org.praxisplatform.uischema.annotation.RangeOperatorMode.BETWEEN,
                        org.praxisplatform.uischema.annotation.RangeOperatorMode.LTE
                },
                defaultOperatorMode = org.praxisplatform.uischema.annotation.RangeOperatorMode.BETWEEN,
                presets = {
                        @org.praxisplatform.uischema.annotation.UiRangePreset(
                                id = "upto-5k",
                                label = "Ate 5 mil",
                                max = "5000",
                                icon = "payments",
                                mode = org.praxisplatform.uischema.annotation.RangeOperatorMode.LTE
                        )
                },
                marks = {
                        @org.praxisplatform.uischema.annotation.UiRangeMark(value = "5000", label = "Piso")
                },
                semanticBands = {
                        @org.praxisplatform.uischema.annotation.UiRangeBand(start = "0", end = "5000", label = "Base")
                }
        )
        private List<java.math.BigDecimal> salaryBetween;

        @Schema(description = "Instante de auditoria formatado pelo preset audit-timestamp.")
        @UISchema(preset = UISchemaPreset.AUDIT_TIMESTAMP, label = "Auditado em")
        @org.praxisplatform.uischema.annotation.UiFormat(locale = "pt-BR", displayFormat = "dd/MM/yyyy HH:mm")
        private String auditTimestampText;

        @Schema(description = "Faixa com array UNSPECIFIED de operatorModes nao gera falso conflito.")
        @UISchema(
                label = "Faixa neutra",
                controlType = FieldControlType.INLINE_CURRENCY_RANGE,
                extraProperties = @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                        name = "operatorModes",
                        value = "[\"between\"]"
                )
        )
        @org.praxisplatform.uischema.annotation.UiRange(
                operatorModes = org.praxisplatform.uischema.annotation.RangeOperatorMode.UNSPECIFIED
        )
        private List<java.math.BigDecimal> unspecifiedOperatorModesOnly;
    }

    static final class GetterOnlyUiFormatAndRangeDTO {
        @Schema(description = "Valor monetario calculado exposto somente por getter.")
        @org.praxisplatform.uischema.annotation.UiFormat(currency = "BLR")
        public java.math.BigDecimal getComputedAmount() {
            return java.math.BigDecimal.ZERO;
        }

        @Schema(description = "Lista textual anotada incorretamente com @UiRange somente no getter.")
        @org.praxisplatform.uischema.annotation.UiRange(panelTitle = "Invalido no getter")
        public List<String> getComputedLabels() {
            return List.of();
        }
    }

    static final class InvalidUiFormatAndRangeDTO {
        @Schema(description = "Identificador tecnico com anotacao monetaria indevida.")
        @UISchema(preset = UISchemaPreset.ENTERPRISE_ID, label = "ID")
        @org.praxisplatform.uischema.annotation.UiFormat(currency = "BRL")
        private Long enterpriseIdWithCurrency;

        @Schema(description = "Lista de strings com @UiRange e controlType AUTO.")
        @UISchema(label = "Tags com range")
        @org.praxisplatform.uischema.annotation.UiRange(panelTitle = "Invalido")
        private List<String> stringListWithRange;

        @Schema(description = "Lista de datas com @UiRange e controlType AUTO.")
        @UISchema(label = "Datas com range")
        @org.praxisplatform.uischema.annotation.UiRange(panelTitle = "Invalido")
        private List<java.time.LocalDate> dateListWithRange;

        @Schema(description = "Campo com moeda invalida e locale malformado.")
        @UISchema(label = "Moeda invalida", controlType = FieldControlType.CURRENCY_INPUT)
        @org.praxisplatform.uischema.annotation.UiFormat(
                currency = "real",
                locale = "pt_BR_invalid",
                decimalPlaces = -2,
                displayFormat = "dd/MM/yyyy"
        )
        private java.math.BigDecimal badFormat;

        @Schema(description = "Campo de data com configuracao de moeda indevida.")
        @UISchema(label = "Data com moeda", controlType = FieldControlType.DATE_PICKER)
        @org.praxisplatform.uischema.annotation.UiFormat(currency = "BRL")
        private java.time.LocalDate currencyOnDate;

        @Schema(description = "Campo legado e conflitante com @UiFormat.")
        @UISchema(
                label = "Conflito formatacao",
                controlType = FieldControlType.CURRENCY_INPUT,
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "currency", value = "USD"),
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "locale", value = "pt-BR")
                }
        )
        @org.praxisplatform.uischema.annotation.UiFormat(currency = "BRL")
        private java.math.BigDecimal conflictAndPreferFormat;

        @Schema(description = "Campo escalar anotado indevidamente com @UiRange.")
        @UISchema(label = "Escalar com range", controlType = FieldControlType.CURRENCY_INPUT)
        @org.praxisplatform.uischema.annotation.UiRange(panelTitle = "Invalido")
        private java.math.BigDecimal scalarWithRange;

        @Schema(description = "Slider simples usando operatorModes nao suportados.")
        @UISchema(label = "Slider operador", controlType = FieldControlType.RANGE_SLIDER)
        @org.praxisplatform.uischema.annotation.UiRange(
                operatorModes = org.praxisplatform.uischema.annotation.RangeOperatorMode.BETWEEN
        )
        private List<Integer> sliderWithOperators;

        @Schema(description = "Faixa com limites, passos, icones, conflitos e Bean Validation invalidos.")
        @jakarta.validation.constraints.Min(100)
        @jakarta.validation.constraints.Max(1000)
        @UISchema(
                label = "Faixa invalida",
                controlType = FieldControlType.INLINE_CURRENCY_RANGE,
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "sliderStep", value = "50"),
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "shiftStep", value = "100")
                }
        )
        @org.praxisplatform.uischema.annotation.UiRange(
                panelIcon = "Payments",
                sliderStep = "0",
                minDistance = "500",
                maxDistance = "200",
                showOperatorModes = org.praxisplatform.uischema.annotation.UiBoolean.FALSE,
                operatorModes = org.praxisplatform.uischema.annotation.RangeOperatorMode.BETWEEN,
                defaultOperatorMode = org.praxisplatform.uischema.annotation.RangeOperatorMode.GTE,
                showMarks = org.praxisplatform.uischema.annotation.UiBoolean.FALSE,
                marks = {
                        @org.praxisplatform.uischema.annotation.UiRangeMark(value = "2000", label = "Fora do max")
                },
                presets = {
                        @org.praxisplatform.uischema.annotation.UiRangePreset(id = "dup", label = "", min = "600", max = "400", icon = "BadIcon"),
                        @org.praxisplatform.uischema.annotation.UiRangePreset(id = "dup", label = "Conflito value", min = "200", value = "300"),
                        @org.praxisplatform.uischema.annotation.UiRangePreset(id = "out", label = "Abaixo min", min = "10", mode = org.praxisplatform.uischema.annotation.RangeOperatorMode.GTE)
                },
                semanticBands = {
                        @org.praxisplatform.uischema.annotation.UiRangeBand(start = "500", end = "300")
                }
        )
        private List<java.math.BigDecimal> invalidRange;
    }

    @Test
    void validatesUiFormatAndUiRangeContractsAndStereotypes() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        SemanticMetadataReviewReport validReport = reviewer.review(ValidUiFormatAndRangeDTO.class);
        assertTrue(validReport.issues().stream()
                        .filter(i -> !"unspecifiedOperatorModesOnly".equals(i.fieldName()))
                        .toList().isEmpty(),
                validReport.issues().toString());
        assertTrue(validReport.issues().stream().noneMatch(i -> i.severity() == SemanticMetadataIssueSeverity.ERROR),
                validReport.issues().toString());
        assertFalse(hasIssue(validReport, SemanticMetadataIssueSeverity.ERROR,
                "uirange-extra-property-conflict", "unspecifiedOperatorModesOnly"),
                validReport.issues().toString());

        SemanticMetadataReviewReport getterReport = reviewer.review(GetterOnlyUiFormatAndRangeDTO.class);
        assertTrue(hasIssue(getterReport, SemanticMetadataIssueSeverity.ERROR,
                "uiformat-currency-invalid-iso4217", "computedAmount"), getterReport.issues().toString());
        assertTrue(hasIssue(getterReport, SemanticMetadataIssueSeverity.ERROR,
                "uirange-control-type-incompatible", "computedLabels"), getterReport.issues().toString());

        SemanticMetadataReviewReport invalidReport = reviewer.review(InvalidUiFormatAndRangeDTO.class);
        assertTrue(invalidReport.hasErrors(), invalidReport.issues().toString());

        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR,
                "uiformat-currency-on-non-numeric-control", "enterpriseIdWithCurrency"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR,
                "uirange-control-type-incompatible", "stringListWithRange"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR,
                "uirange-control-type-incompatible", "dateListWithRange"));

        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uiformat-currency-invalid-iso4217", "badFormat"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uiformat-locale-invalid", "badFormat"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uiformat-decimal-places-invalid", "badFormat"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uiformat-display-format-incompatible", "badFormat"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uiformat-currency-on-non-numeric-control", "currencyOnDate"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uiformat-extra-property-conflict", "conflictAndPreferFormat"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.WARNING, "uiformat-prefer-typed-annotation", "conflictAndPreferFormat"));

        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uirange-control-type-incompatible", "scalarWithRange"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uirange-operator-modes-unsupported", "sliderWithOperators"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uirange-panel-icon-invalid", "invalidRange"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uirange-operator-modes-conflict", "invalidRange"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uirange-default-operator-not-enabled", "invalidRange"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uirange-marks-conflict", "invalidRange"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uirange-preset-label-blank", "invalidRange"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uirange-preset-duplicate-id", "invalidRange"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uirange-preset-icon-invalid", "invalidRange"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uirange-bounds-invalid", "invalidRange"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR, "uirange-extra-property-conflict", "invalidRange"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.WARNING, "uirange-prefer-typed-annotation", "invalidRange"));
    }

    @java.lang.annotation.Target({
            java.lang.annotation.ElementType.FIELD,
            java.lang.annotation.ElementType.METHOD,
            java.lang.annotation.ElementType.RECORD_COMPONENT,
            java.lang.annotation.ElementType.ANNOTATION_TYPE
    })
    @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
    @org.praxisplatform.uischema.annotation.UiPresentation(
            presenter = org.praxisplatform.uischema.annotation.PresentationPresenter.STATUS,
            appearance = org.praxisplatform.uischema.annotation.PresentationAppearance.SOFT,
            tone = org.praxisplatform.uischema.annotation.PresentationTone.SUCCESS
    )
    @interface SoftStatusPresentationStereotype {
    }

    static final class ValidUiPresentationDTO {
        @Schema(description = "Situacao operacional consolidada no ciclo de vida do contrato.")
        @UISchema(label = "Situacao", controlType = FieldControlType.SELECT)
        @SoftStatusPresentationStereotype
        private String statusCode;

        @Schema(description = "Progresso percentual da meta operacional com apresentacao suave.")
        @UISchema(label = "Progresso")
        @org.praxisplatform.uischema.annotation.MicroVisualization(
                kind = org.praxisplatform.uischema.annotation.MicroVisualizationKind.BULLET,
                valueExpr = "= row.actual",
                targetExpr = "= row.target",
                fallbackText = "Sem dados"
        )
        @org.praxisplatform.uischema.annotation.UiPresentation(
                appearance = org.praxisplatform.uischema.annotation.PresentationAppearance.SOFT,
                tooltip = "Comparativo mensal",
                details = org.praxisplatform.uischema.annotation.UiBoolean.TRUE
        )
        private Integer targetProgress;

        @Schema(description = "Identificador com binding de Quick View e regras condicionais sem aviso.")
        @UISchema(
                label = "Departamento",
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "presentation.interactions.quickView",
                                value = "{\"resourceKey\":\"human-resources.departments\",\"surfaceId\":\"detail\"}"
                        ),
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "presentationRules",
                                value = "[{\"when\":{\"==\":[{\"var\":\"row.active\"},true]},\"set\":{\"tone\":\"success\"}}]"
                        )
                }
        )
        private String departmentName;
    }

    static final class InvalidUiPresentationDTO {
        @Schema(description = "Indicador com conflito direto entre micro-visualizacao e badge.")
        @UISchema(label = "Indicador")
        @org.praxisplatform.uischema.annotation.MicroVisualization(
                kind = org.praxisplatform.uischema.annotation.MicroVisualizationKind.RADIAL,
                valueExpr = "= row.score",
                fallbackText = "0%"
        )
        @org.praxisplatform.uischema.annotation.UiPresentation(
                presenter = org.praxisplatform.uischema.annotation.PresentationPresenter.BADGE
        )
        private Integer microVizConflict;

        @Schema(description = "Campo com icones fora do padrao snake_case em @UiPresentation.")
        @UISchema(label = "Icones invalidos")
        @org.praxisplatform.uischema.annotation.UiPresentation(
                icon = "ShieldCheck",
                iconTrue = "CheckCircle",
                iconFalse = "CancelIcon"
        )
        private Boolean invalidIcons;

        @Schema(description = "Campo com conflito entre @UiPresentation e presentation.variant + migracao.")
        @UISchema(
                label = "Conflito apresentacao",
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "presentation.variant", value = "chip"),
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(name = "presentation.tone", value = "info")
                }
        )
        @org.praxisplatform.uischema.annotation.UiPresentation(
                presenter = org.praxisplatform.uischema.annotation.PresentationPresenter.BADGE
        )
        private String variantConflictAndPrefer;

        @Schema(description = "Codigo interno com redundancia entre icon tag e prefixo # via @UiPresentation.")
        @UISchema(label = "Codigo")
        @org.praxisplatform.uischema.annotation.UiPresentation(
                presenter = org.praxisplatform.uischema.annotation.PresentationPresenter.ICON_VALUE,
                icon = "tag",
                prefix = "#"
        )
        private Long redundantHashAffix;

        @Schema(description = "Taxa com redundancia entre icon percent e sufixo % via @UiPresentation.")
        @UISchema(label = "Taxa")
        @org.praxisplatform.uischema.annotation.UiPresentation(
                icon = "percent",
                suffix = "%"
        )
        private java.math.BigDecimal redundantPercentAffix;

        @Schema(description = "Campo com presenter microVisualization sem @MicroVisualization.")
        @UISchema(label = "Orfao")
        @org.praxisplatform.uischema.annotation.UiPresentation(
                presenter = org.praxisplatform.uischema.annotation.PresentationPresenter.MICRO_VISUALIZATION
        )
        private Integer orphanMicroVizPresenter;

        @Schema(description = "Campo com objeto JSON em extraProperties de presentation conflitando e sugerindo migracao.")
        @UISchema(
                label = "Objeto presentation",
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "presentation",
                                value = "{\"presenter\":\"badge\",\"tone\":\"info\",\"interactions\":{\"link\":true,\"quickView\":{\"resourceKey\":\"hr.people\",\"surfaceId\":\"detail\"}}}"
                        ),
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "presentation.interactions",
                                value = "{\"copy\":true}"
                        )
                }
        )
        @org.praxisplatform.uischema.annotation.UiPresentation(
                presenter = org.praxisplatform.uischema.annotation.PresentationPresenter.CHIP,
                copyable = org.praxisplatform.uischema.annotation.UiBoolean.FALSE
        )
        private String objectExtraPropertyConflict;

        @Schema(description = "Salario com icone attach_money redundante com @UiFormat(currency).")
        @UISchema(label = "Salario")
        @org.praxisplatform.uischema.annotation.UiFormat(currency = "BRL")
        @org.praxisplatform.uischema.annotation.UiPresentation(icon = "attach_money")
        private java.math.BigDecimal redundantCurrencyViaUiFormat;

        @Schema(description = "Desconto com icone attach_money redundante com prefixo monetario.")
        @UISchema(label = "Desconto")
        @org.praxisplatform.uischema.annotation.UiPresentation(icon = "attach_money", prefix = "R$ ")
        private java.math.BigDecimal redundantCurrencyViaPrefix;
    }

    static final class GetterOnlyUiPresentationDTO {
        @Schema(description = "Marcador calculado com icone invalido somente no getter.")
        @org.praxisplatform.uischema.annotation.UiPresentation(icon = "BadIcon")
        public String getComputedBadge() {
            return "";
        }
    }

    @Test
    void validatesUiPresentationContractsMergeRulesAndAffixRedundancy() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        SemanticMetadataReviewReport validReport = reviewer.review(ValidUiPresentationDTO.class);
        assertTrue(validReport.issues().isEmpty(), validReport.issues().toString());

        SemanticMetadataReviewReport getterReport = reviewer.review(GetterOnlyUiPresentationDTO.class);
        assertTrue(hasIssue(getterReport, SemanticMetadataIssueSeverity.ERROR,
                "uipresentation-icon-invalid", "computedBadge"), getterReport.issues().toString());

        SemanticMetadataReviewReport invalidReport = reviewer.review(InvalidUiPresentationDTO.class);
        assertTrue(invalidReport.hasErrors(), invalidReport.issues().toString());

        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR,
                "uipresentation-conflict-with-microvisualization", "microVizConflict"));
        assertEquals(3, invalidReport.issues().stream()
                        .filter(i -> "uipresentation-icon-invalid".equals(i.code())
                                && "invalidIcons".equals(i.fieldName()))
                        .count(),
                invalidReport.issues().toString());
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR,
                "uipresentation-extra-property-conflict", "variantConflictAndPrefer"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.WARNING,
                "uipresentation-prefer-typed-annotation", "variantConflictAndPrefer"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.WARNING,
                "presentation-icon-affix-redundant", "redundantHashAffix"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.WARNING,
                "presentation-icon-affix-redundant", "redundantPercentAffix"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR,
                "uipresentation-microvisualization-missing", "orphanMicroVizPresenter"));
        assertEquals(2, invalidReport.issues().stream()
                        .filter(i -> "uipresentation-extra-property-conflict".equals(i.code())
                                && "objectExtraPropertyConflict".equals(i.fieldName()))
                        .count(),
                invalidReport.issues().toString());
        assertEquals(2, invalidReport.issues().stream()
                        .filter(i -> "uipresentation-prefer-typed-annotation".equals(i.code())
                                && "objectExtraPropertyConflict".equals(i.fieldName()))
                        .count(),
                invalidReport.issues().toString());
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.WARNING,
                "presentation-icon-affix-redundant", "redundantCurrencyViaUiFormat"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.WARNING,
                "presentation-icon-affix-redundant", "redundantCurrencyViaPrefix"));
    }

    @java.lang.annotation.Target({
            java.lang.annotation.ElementType.FIELD,
            java.lang.annotation.ElementType.METHOD,
            java.lang.annotation.ElementType.RECORD_COMPONENT,
            java.lang.annotation.ElementType.ANNOTATION_TYPE
    })
    @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
    @org.praxisplatform.uischema.annotation.UiDateRange(
            builtInShortcuts = {
                    org.praxisplatform.uischema.annotation.DateRangeBuiltInShortcut.TODAY,
                    org.praxisplatform.uischema.annotation.DateRangeBuiltInShortcut.THIS_MONTH
            },
            quickPresetsEnabled = org.praxisplatform.uischema.annotation.UiBoolean.TRUE,
            quickPresetsMaxVisible = 4
    )
    @interface StandardCompetencePeriodStereotype {
    }

    static final class ValidUiDateRangeDTO {
        @Schema(description = "Janela de competencia operacional para filtragem temporal.")
        @UISchema(label = "Competencia", controlType = FieldControlType.INLINE_DATE_RANGE)
        @org.praxisplatform.uischema.annotation.UiDateRange(
                builtInShortcuts = {org.praxisplatform.uischema.annotation.DateRangeBuiltInShortcut.TODAY},
                presets = @org.praxisplatform.uischema.annotation.UiDateRangePreset(
                        id = "q1-2026",
                        label = "1o Trimestre 2026",
                        startDate = "2026-01-01",
                        endDate = "2026-03-31",
                        timeZone = "America/Sao_Paulo",
                        icon = "event_available",
                        tone = org.praxisplatform.uischema.annotation.PresentationTone.INFO
                ),
                quickPresetsMaxVisible = 4,
                applyAction = @org.praxisplatform.uischema.annotation.UiOverlayAction(
                        label = "Aplicar",
                        icon = "check"
                )
        )
        private java.util.List<java.time.LocalDate> competencePeriod;

        @Schema(description = "Janela herdada de estereotipo composto para filtros de periodo.")
        @UISchema(label = "Periodo estereotipo")
        @StandardCompetencePeriodStereotype
        private java.util.List<java.time.LocalDate> stereotypePeriod;

        @Schema(description = "Filtro de periodo relativo usando opcoes tipadas em vez de relativePeriodOptions.")
        @UISchema(
                label = "Periodo relativo",
                controlType = FieldControlType.INLINE_RELATIVE_PERIOD,
                optionItems = {
                        @org.praxisplatform.uischema.annotation.UiOption(value = "last7", label = "Ultimos 7 dias")
                }
        )
        private String relativePeriod;
    }

    static final class InvalidUiDateRangeDTO {
        @Schema(description = "Campo textual incompativel anotado com @UiDateRange.")
        @UISchema(label = "Nome", controlType = FieldControlType.INPUT)
        @org.praxisplatform.uischema.annotation.UiDateRange(
                builtInShortcuts = {org.praxisplatform.uischema.annotation.DateRangeBuiltInShortcut.TODAY}
        )
        private String incompatibleControl;

        @Schema(description = "Presets invalidos com data incorreta, intervalo invertido, fuso invalido e id duplicado.")
        @UISchema(label = "Periodo invalido", controlType = FieldControlType.INLINE_DATE_RANGE)
        @org.praxisplatform.uischema.annotation.UiDateRange(
                presets = {
                        @org.praxisplatform.uischema.annotation.UiDateRangePreset(
                                id = "dup",
                                label = "Primeiro",
                                startDate = "2026-05-10",
                                endDate = "2026-05-01",
                                timeZone = "Invalid/Zone",
                                icon = "BadPresetIcon"
                        ),
                        @org.praxisplatform.uischema.annotation.UiDateRangePreset(
                                id = "dup",
                                label = "Segundo",
                                startDate = "2026/01/01",
                                endDate = "2026-01-31"
                        )
                },
                quickPresetsMaxVisible = 0,
                applyAction = @org.praxisplatform.uischema.annotation.UiOverlayAction(
                        label = "Aplicar",
                        icon = "BadActionIcon"
                )
        )
        private java.util.List<java.time.LocalDate> invalidPresetsAndIcons;

        @Schema(description = "Conflito com shortcuts e recomendacao para inlineOverlay.")
        @UISchema(
                label = "Conflito extra",
                controlType = FieldControlType.INLINE_DATE_RANGE,
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "shortcuts",
                                value = "[\"today\"]"
                        ),
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "inlineOverlay",
                                value = "{\"applyMode\":\"explicit\"}"
                        )
                }
        )
        @org.praxisplatform.uischema.annotation.UiDateRange(
                builtInShortcuts = {org.praxisplatform.uischema.annotation.DateRangeBuiltInShortcut.THIS_MONTH}
        )
        private java.util.List<java.time.LocalDate> conflictAndPrefer;

        @Schema(description = "Campo usando relativePeriodOptions legado em extraProperties.")
        @UISchema(
                label = "Relativo legado",
                controlType = FieldControlType.INLINE_RELATIVE_PERIOD,
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "relativePeriodOptions",
                                value = "[{\"value\":\"last7\",\"label\":\"7 dias\"}]"
                        )
                }
        )
        private String legacyRelativePeriod;

        @Schema(description = "Chaves pontilhadas de quick presets e overlay em extraProperties.")
        @UISchema(
                label = "Chaves pontilhadas",
                controlType = FieldControlType.INLINE_DATE_RANGE,
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "inlineQuickPresets.position",
                                value = "start"
                        ),
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "inlineOverlay.actions.apply.label",
                                value = "Aplicar"
                        )
                }
        )
        @org.praxisplatform.uischema.annotation.UiDateRange(
                quickPresetsPosition = org.praxisplatform.uischema.annotation.DateRangePresetsPosition.FOOTER
        )
        private java.util.List<java.time.LocalDate> dottedExtraKeys;
    }

    static final class GetterOnlyUiDateRangeDTO {
        @Schema(description = "Janela calculada com maxVisible invalido no getter.")
        @UISchema(label = "Janela calculada", controlType = FieldControlType.DATE_RANGE)
        @org.praxisplatform.uischema.annotation.UiDateRange(quickPresetsMaxVisible = 0)
        public java.util.List<java.time.LocalDate> getCalculatedWindow() {
            return java.util.List.of();
        }
    }

    @Test
    void validatesUiDateRangeContractsAndRelativePeriodMigrationGuidance() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        SemanticMetadataReviewReport validReport = reviewer.review(ValidUiDateRangeDTO.class);
        assertTrue(validReport.issues().isEmpty(), validReport.issues().toString());

        SemanticMetadataReviewReport getterReport = reviewer.review(GetterOnlyUiDateRangeDTO.class);
        assertTrue(hasIssue(getterReport, SemanticMetadataIssueSeverity.ERROR,
                "uidaterange-max-visible-invalid", "calculatedWindow"), getterReport.issues().toString());

        SemanticMetadataReviewReport invalidReport = reviewer.review(InvalidUiDateRangeDTO.class);
        assertTrue(invalidReport.hasErrors(), invalidReport.issues().toString());

        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR,
                "uidaterange-incompatible-control", "incompatibleControl"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR,
                "uidaterange-max-visible-invalid", "invalidPresetsAndIcons"));
        assertEquals(4, invalidReport.issues().stream()
                        .filter(i -> "uidaterange-preset-invalid".equals(i.code())
                                && "invalidPresetsAndIcons".equals(i.fieldName()))
                        .count(),
                invalidReport.issues().toString());
        assertEquals(2, invalidReport.issues().stream()
                        .filter(i -> "uidaterange-icon-invalid".equals(i.code())
                                && "invalidPresetsAndIcons".equals(i.fieldName()))
                        .count(),
                invalidReport.issues().toString());
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR,
                "uidaterange-extra-property-conflict", "conflictAndPrefer"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.WARNING,
                "uiinlineoverlay-prefer-typed-annotation", "conflictAndPrefer"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.WARNING,
                "relative-period-prefer-static-options", "legacyRelativePeriod"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.ERROR,
                "uidaterange-extra-property-conflict", "dottedExtraKeys"));
        assertTrue(hasIssue(invalidReport, SemanticMetadataIssueSeverity.WARNING,
                "uiinlineoverlay-prefer-typed-annotation", "dottedExtraKeys"));
    }

    @java.lang.annotation.Target({
            java.lang.annotation.ElementType.FIELD,
            java.lang.annotation.ElementType.METHOD,
            java.lang.annotation.ElementType.RECORD_COMPONENT,
            java.lang.annotation.ElementType.ANNOTATION_TYPE
    })
    @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
    @org.praxisplatform.uischema.annotation.UiFormat(currency = "BRL", locale = "pt-BR", decimalPlaces = 2)
    @interface BrlCurrencyForReviewTest {
    }

    static final class UiInlineOverlayAndStereotypeMergeReviewDTO {
        @Schema(description = "Lookup inline com configuracao de overlay por anotacao dedicada.")
        @UISchema(label = "Departamento", controlType = FieldControlType.INLINE_ENTITY_LOOKUP)
        @org.praxisplatform.uischema.annotation.UiInlineOverlay(
                applyMode = org.praxisplatform.uischema.annotation.DateRangeOverlayApplyMode.CONFIRM,
                applyAction = @org.praxisplatform.uischema.annotation.UiOverlayAction(label = "Aplicar", icon = "done")
        )
        private Long validInlineLookup;

        @Schema(description = "Faixa monetaria inline com preferencia legada em extraProperties.")
        @UISchema(
                label = "Faixa monetaria",
                controlType = FieldControlType.INLINE_CURRENCY_RANGE,
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "inlineOverlay.applyMode",
                                value = "explicit"
                        )
                }
        )
        private java.util.List<java.math.BigDecimal> currencyRangeExtraOverlay;

        @Schema(description = "Overlay aplicado em controle nao inline.")
        @UISchema(label = "Nome", controlType = FieldControlType.INPUT)
        @org.praxisplatform.uischema.annotation.UiInlineOverlay(
                applyMode = org.praxisplatform.uischema.annotation.DateRangeOverlayApplyMode.EXPLICIT
        )
        private String incompatibleNonInline;

        @Schema(description = "Overlay inline com icone invalido e conflito em extraProperties.")
        @UISchema(
                label = "Selecao multipla",
                controlType = FieldControlType.INLINE_MULTISELECT,
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "inlineOverlay.applyMode",
                                value = "confirm"
                        )
                }
        )
        @org.praxisplatform.uischema.annotation.UiInlineOverlay(
                applyMode = org.praxisplatform.uischema.annotation.DateRangeOverlayApplyMode.EXPLICIT,
                applyAction = @org.praxisplatform.uischema.annotation.UiOverlayAction(icon = "InvalidCamelIcon")
        )
        private java.util.List<String> invalidAndConflictOverlay;

        @Schema(description = "DateRange nao-inline usando opcoes exclusivas de componente inline.")
        @UISchema(label = "Periodo padrao", controlType = FieldControlType.DATE_RANGE)
        @org.praxisplatform.uischema.annotation.UiDateRange(
                quickPresetsEnabled = org.praxisplatform.uischema.annotation.UiBoolean.TRUE
        )
        private java.util.List<java.time.LocalDate> nonInlineDateRangeWithInlineOptions;

        @Schema(description = "Estereotipo @UiFormat parcial combinado com override direto e extraProperties conflitante.")
        @UISchema(
                label = "Valor unitario",
                controlType = FieldControlType.CURRENCY_INPUT,
                extraProperties = {
                        @io.swagger.v3.oas.annotations.extensions.ExtensionProperty(
                                name = "currency",
                                value = "USD"
                        )
                }
        )
        @BrlCurrencyForReviewTest
        @org.praxisplatform.uischema.annotation.UiFormat(decimalPlaces = 4)
        private java.math.BigDecimal mergedCurrencyStereotypeConflict;
    }

    @Test
    void validatesUiInlineOverlayStereotypeMergeAndNonInlineDateRangeWarnings() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();
        SemanticMetadataReviewReport report = reviewer.review(UiInlineOverlayAndStereotypeMergeReviewDTO.class);

        assertTrue(report.issues().stream().noneMatch(i -> "validInlineLookup".equals(i.fieldName())),
                report.issues().toString());

        assertTrue(hasIssue(report, SemanticMetadataIssueSeverity.WARNING,
                "uiinlineoverlay-prefer-typed-annotation", "currencyRangeExtraOverlay"));
        assertFalse(hasIssue(report, SemanticMetadataIssueSeverity.WARNING,
                "uidaterange-prefer-typed-annotation", "currencyRangeExtraOverlay"));

        assertTrue(hasIssue(report, SemanticMetadataIssueSeverity.ERROR,
                "uiinlineoverlay-incompatible-control", "incompatibleNonInline"));

        assertTrue(hasIssue(report, SemanticMetadataIssueSeverity.ERROR,
                "uiinlineoverlay-icon-invalid", "invalidAndConflictOverlay"));
        assertTrue(hasIssue(report, SemanticMetadataIssueSeverity.ERROR,
                "uiinlineoverlay-extra-property-conflict", "invalidAndConflictOverlay"));

        assertTrue(hasIssue(report, SemanticMetadataIssueSeverity.WARNING,
                "uidaterange-inline-options-on-non-inline-control", "nonInlineDateRangeWithInlineOptions"));

        assertTrue(hasIssue(report, SemanticMetadataIssueSeverity.ERROR,
                "uiformat-extra-property-conflict", "mergedCurrencyStereotypeConflict"));
    }

    private static boolean hasIssue(
            SemanticMetadataReviewReport report,
            SemanticMetadataIssueSeverity severity,
            String code,
            String fieldName
    ) {
        return report.issues().stream().anyMatch(i ->
                i.severity() == severity && code.equals(i.code()) && fieldName.equals(i.fieldName()));
    }
}
