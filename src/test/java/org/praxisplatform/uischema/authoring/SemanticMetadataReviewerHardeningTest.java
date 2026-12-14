package org.praxisplatform.uischema.authoring;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Transient;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainGovernancePreset;
import org.praxisplatform.uischema.annotation.FilterCriterion;
import org.praxisplatform.uischema.annotation.QuickFilter;
import org.praxisplatform.uischema.annotation.QuickFilterTone;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.annotation.ResourceReference;
import org.praxisplatform.uischema.annotation.UiSurface;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.options.EntityLookupDescriptor;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.OptionSourcePolicy;
import org.praxisplatform.uischema.options.OptionSourceType;
import org.praxisplatform.uischema.stats.StatsFieldDescriptor;
import org.praxisplatform.uischema.stats.StatsFieldRegistry;
import org.praxisplatform.uischema.stats.StatsMetric;
import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceScope;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SemanticMetadataReviewerHardeningTest {

    private final SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

    @Test
    void reviewExportContractDetectsUnknownNonExportableAndOutOfAllowlistDefaultFields() {
        SemanticMetadataReviewReport validPojo = reviewer.reviewExportContract(
                SampleEmployeeResponseDTO.class,
                List.of("code", "publicCode", "fullName", "departmentName"),
                List.of("publicCode", "fullName")
        );
        assertFalse(validPojo.hasErrors(), validPojo.issues().toString());

        SemanticMetadataReviewReport validRecord = reviewer.reviewExportContract(
                SampleExportRecord.class,
                List.of("code", "fullName"),
                List.of("code")
        );
        assertFalse(validRecord.hasErrors(), validRecord.issues().toString());

        SemanticMetadataReviewReport invalidPojo = reviewer.reviewExportContract(
                SampleEmployeeResponseDTO.class,
                List.of("code", "healthNotes", "taxId", "presetPersonalId", "internalAuditFlag", "unknownColumn"),
                List.of("code", "fullName", "healthNotes")
        );
        Set<String> codes = invalidPojo.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(invalidPojo.hasErrors());
        assertTrue(codes.contains("export-field-unknown"));
        assertTrue(codes.contains("export-field-not-exportable"));
        assertTrue(codes.contains("export-default-field-not-in-allowlist"));
        List<String> nonExportableFields = invalidPojo.issues().stream()
                .filter(i -> "export-field-not-exportable".equals(i.code()))
                .map(SemanticMetadataReviewIssue::fieldName)
                .toList();
        assertTrue(nonExportableFields.contains("healthNotes"));
        assertTrue(nonExportableFields.contains("taxId"));
        assertTrue(nonExportableFields.contains("presetPersonalId"));
        assertTrue(nonExportableFields.contains("internalAuditFlag"));

        SemanticMetadataReviewReport invalidRecord = reviewer.reviewExportContract(
                SampleExportRecord.class,
                List.of("code", "secretToken"),
                List.of("secretToken")
        );
        assertTrue(invalidRecord.issues().stream().anyMatch(i -> "export-field-not-exportable".equals(i.code())));

        SemanticMetadataReviewReport restrictedClass = reviewer.reviewExportContract(
                RestrictedTypeDTO.class,
                List.of("computedLabel")
        );
        assertTrue(restrictedClass.issues().stream().anyMatch(i ->
                "export-field-not-exportable".equals(i.code()) && "computedLabel".equals(i.fieldName())));
    }

    @Test
    void reviewStatsFieldRegistryValidatesPathsDuplicatesAndRestrictedExposure() {
        StatsFieldRegistry validRegistry = StatsFieldRegistry.builder()
                .categoricalGroupByBucket("departmentName", "department.name")
                .temporalIntervalTimeSeriesField("validity", "startDate", "endDate", Set.of(StatsMetric.COUNT))
                .build();
        SemanticMetadataReviewReport validReport = reviewer.reviewStatsFieldRegistry(
                SampleEmployeeEntity.class,
                SampleEmployeeResponseDTO.class,
                validRegistry
        );
        assertFalse(validReport.hasErrors(), validReport.issues().toString());

        StatsFieldRegistry invalidRegistry = StatsFieldRegistry.of(List.of(
                new StatsFieldDescriptor("departmentName", "department.name", "department.name", Set.of(StatsMetric.COUNT), true, false, false, false, false),
                new StatsFieldDescriptor("DepartmentName", "department.name", "department.name", Set.of(StatsMetric.COUNT), true, false, false, false, false),
                new StatsFieldDescriptor("transientLabel", "transientComputedLabel", "transientComputedLabel", Set.of(StatsMetric.COUNT), true, false, false, false, false),
                new StatsFieldDescriptor("healthNotes", "healthNotes", "healthNotes", Set.of(StatsMetric.COUNT), true, false, false, false, false),
                new StatsFieldDescriptor("restrictedMetric", "presetPersonalId", null, Set.of(StatsMetric.SUM), false, false, false, false, true),
                new StatsFieldDescriptor("restrictedEndSeries", "startDate", null, Set.of(StatsMetric.COUNT), false, true, false, false, false, "taxId", null),
                new StatsFieldDescriptor("blankPathMetric", "", null, Set.of(StatsMetric.COUNT), false, false, false, false, true)
        ));
        SemanticMetadataReviewReport invalidReport = reviewer.reviewStatsFieldRegistry(
                SampleEmployeeEntity.class,
                SampleEmployeeResponseDTO.class,
                invalidRegistry
        );
        Set<String> codes = invalidReport.issues().stream()
                .map(SemanticMetadataReviewIssue::code)
                .collect(Collectors.toSet());
        assertTrue(invalidReport.hasErrors());
        assertTrue(codes.contains("stats-field-duplicate-key"));
        assertTrue(codes.contains("stats-field-property-path-unresolved"));
        assertTrue(codes.contains("restricted-field-in-analytics-or-option-source"));
        List<String> restrictedFields = invalidReport.issues().stream()
                .filter(i -> "restricted-field-in-analytics-or-option-source".equals(i.code()))
                .map(SemanticMetadataReviewIssue::fieldName)
                .toList();
        assertTrue(restrictedFields.contains("healthNotes"));
        assertTrue(restrictedFields.contains("presetPersonalId"));
        assertTrue(restrictedFields.contains("taxId"));
        assertTrue(invalidReport.issues().stream().anyMatch(i ->
                "stats-field-property-path-unresolved".equals(i.code())
                        && "blankPathMetric".equals(i.fieldName())));
    }

    @Test
    void flagsNarrativeAndRestrictedOmniboxRelationsAndNarrativeOptionSourcePaths() {
        SemanticMetadataReviewReport dtoReport = reviewer.review(SampleFilterDTO.class);
        List<SemanticMetadataReviewIssue> narrativeIssues = dtoReport.issues().stream()
                .filter(i -> "filterable-omnibox-narrative-relation".equals(i.code())
                        && i.severity() == SemanticMetadataIssueSeverity.WARNING)
                .toList();
        assertEquals(2, narrativeIssues.size(), dtoReport.issues().toString());
        assertTrue(narrativeIssues.stream().anyMatch(i -> "searchTerm".equals(i.fieldName())));
        assertTrue(narrativeIssues.stream().anyMatch(i -> "quickNotesSearch".equals(i.fieldName())));

        SemanticMetadataReviewReport ctrlReport = reviewer.reviewResourceController(
                SampleEmployeeController.class,
                SampleEmployeeResponseDTO.class,
                SampleFilterDTO.class
        );
        assertTrue(
                ctrlReport.issues().stream().anyMatch(i ->
                        "filterable-omnibox-restricted-relation".equals(i.code())
                                && i.severity() == SemanticMetadataIssueSeverity.ERROR
                                && "searchTerm".equals(i.fieldName())),
                ctrlReport.issues().toString()
        );
        assertTrue(
                ctrlReport.issues().stream().anyMatch(i ->
                        "filterable-omnibox-restricted-relation".equals(i.code())
                                && i.severity() == SemanticMetadataIssueSeverity.ERROR
                                && "quickNotesSearch".equals(i.fieldName())),
                ctrlReport.issues().toString()
        );

        OptionSourceDescriptor descriptor = new OptionSourceDescriptor(
                "employees",
                OptionSourceType.RESOURCE_ENTITY,
                "/employees",
                "employeeId",
                "id",
                "fullName",
                "id",
                List.of(),
                Map.of(),
                OptionSourcePolicy.defaults(),
                EntityLookupDescriptor.directoryBuilder("employees", "code", "fullName")
                        .searchPaths("code", "fullName", "observations")
                        .detailSurface("workforce.employees", "detail", "detail")
                        .build()
        );
        SemanticMetadataReviewReport optionReport = reviewer.reviewOptionSourceDescriptor(descriptor);
        assertTrue(optionReport.issues().stream().anyMatch(i ->
                "option-source-narrative-search-path".equals(i.code())
                        && i.severity() == SemanticMetadataIssueSeverity.WARNING));
    }

    @Entity
    static class SampleDepartmentEntity {
        @Id
        private Long id;
        private String name;
    }

    @Entity
    static class SampleEmployeeEntity {
        @Id
        private Long id;
        private String code;
        private String fullName;
        private String healthNotes;
        private String taxId;
        private String presetPersonalId;
        private LocalDate startDate;
        private LocalDate endDate;
        @ManyToOne
        private SampleDepartmentEntity department;
        @Transient
        private String transientComputedLabel;
    }

    static class BaseEmployeeResponseDTO {
        @Schema(description = "Internal compliance flag blocked from collection exports.")
        @UISchema(label = "Internal audit", icon = "shield", hidden = true, formHidden = true, tableHidden = true)
        @DomainGovernance(preset = DomainGovernancePreset.SECURITY_CREDENTIAL)
        private String internalAuditFlag;
    }

    @ResourceIdentity(
            keyField = "id",
            titleField = "fullName",
            subtitleField = "code",
            metadataFields = {"departmentName"}
    )
    static class SampleEmployeeResponseDTO extends BaseEmployeeResponseDTO {
        private Long id;
        @Schema(description = "Unique operational employee code assigned by human resources.")
        @UISchema(label = "Code", icon = "badge")
        @JsonProperty("publicCode")
        private String code;

        @Schema(description = "Full name displayed on identity badges and official lists.")
        @UISchema(label = "Full name", icon = "person")
        @ResourceReference(resourceKey = "workforce.employees", valueField = "id", surfaceId = "detail", previewSurfaceId = "detail")
        private String fullName;

        @Schema(description = "Assigned organizational department title for the active position.")
        @UISchema(label = "Department", icon = "apartment")
        private String departmentName;

        @Schema(description = "Confidential clinical accommodation notes.")
        @UISchema(label = "Health notes", icon = "medical_information")
        @DomainGovernance(preset = DomainGovernancePreset.LGPD_SENSITIVE_DATA, exportable = false)
        private String healthNotes;

        @Schema(description = "Individual tax identifier governed with restricted export.")
        @UISchema(label = "Tax ID", icon = "fingerprint")
        @DomainGovernance(preset = DomainGovernancePreset.LGPD_PERSONAL_ID, exportable = false)
        private String taxId;

        @Schema(description = "National identifier protected solely via governance preset.")
        @UISchema(label = "Personal ID", icon = "badge")
        @DomainGovernance(preset = DomainGovernancePreset.LGPD_PERSONAL_ID)
        private String presetPersonalId;
    }

    record SampleExportRecord(
            String code,
            String fullName,
            @DomainGovernance(preset = DomainGovernancePreset.SECURITY_CREDENTIAL)
            String secretToken
    ) {
    }

    @DomainGovernance(preset = DomainGovernancePreset.CONFIDENTIAL_FINANCIAL, exportable = false)
    static class RestrictedTypeDTO {
        public String getComputedLabel() {
            return "restricted";
        }
    }

    static class SampleFilterDTO {
        @Schema(description = "Unified search across employee name, code, or operational department.")
        @UISchema(label = "Search", icon = "search")
        @Filterable(
                operation = Filterable.FilterOperation.LIKE,
                relations = {"fullName", "code", "healthNotes", "observacoes"}
        )
        private String searchTerm;

        @Schema(description = "Filter records by employee identification code prefix.")
        @UISchema(label = "Code", icon = "badge")
        @Filterable(operation = Filterable.FilterOperation.EQUAL)
        private String code;

        @Filterable(
                operation = Filterable.FilterOperation.LIKE,
                relations = {"observations", "presetPersonalId"}
        )
        public String getQuickNotesSearch() {
            return null;
        }
    }

    @ApiResource(
            value = "/api/workforce/employees",
            resourceKey = "workforce.employees",
            quickFilters = {
                    @QuickFilter(
                            id = "with-code",
                            label = "With code",
                            icon = "badge",
                            tone = QuickFilterTone.PRIMARY,
                            criteria = {@FilterCriterion(field = "code", values = {"E-01"})}
                    ),
                    @QuickFilter(
                            id = "search-active",
                            label = "Search active",
                            icon = "search",
                            tone = QuickFilterTone.INFO,
                            criteria = {@FilterCriterion(field = "searchTerm", values = {"active"})}
                    )
            }
    )
    static class SampleEmployeeController {
        @UiSurface(id = "detail", title = "Employee detail", kind = SurfaceKind.READ_PROJECTION, scope = SurfaceScope.ITEM)
        public SampleEmployeeResponseDTO detail() {
            return null;
        }
    }
}
