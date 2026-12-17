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
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.ContextScopeBinding;
import org.praxisplatform.uischema.annotation.DomainClassification;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainLineage;
import org.praxisplatform.uischema.annotation.ResourceReference;
import org.praxisplatform.uischema.annotation.ScopeDimension;
import org.praxisplatform.uischema.annotation.SemanticDimension;
import org.praxisplatform.uischema.authoring.SemanticMetadataIssueSeverity;
import org.praxisplatform.uischema.authoring.SemanticMetadataReviewReport;
import org.praxisplatform.uischema.authoring.SemanticMetadataReviewer;
import org.praxisplatform.uischema.authoring.XUiFieldSchemaRegistry;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FilterSemanticMetadataInheritanceAndDimensionTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT})
    @Retention(RetentionPolicy.RUNTIME)
    @SemanticDimension("finance.cost_center")
    @interface CostCenterDimension {
    }

    @ContextScopeBinding(dimension = ScopeDimension.ORGANIZATION, lockWhenActive = true, targetField = "organizationId")
    static class WorkforceAssignmentResponseDTO {

        private Long id;

        private Integer organizationId;

        @CostCenterDimension
        @ResourceReference(resourceKey = "finance.cost-centers")
        private String costCenterCode;

        @DomainGovernance(classification = DomainClassification.INTERNAL)
        @DomainLineage(attributeId = "workforce.assignments.department-id", sourcePaths = {"department.id"})
        private Long departmentId;

        @DomainGovernance(classification = DomainClassification.INTERNAL)
        @DomainLineage(attributeId = "workforce.assignments.org-unit-code", sourcePaths = {"orgUnit.code"})
        @SemanticDimension("workforce.org_unit")
        private String orgUnitCode;

        @ResourceReference(
                resourceKey = "workforce.departments",
                valueField = "departmentId",
                previewSurfaceId = "department-preview",
                detailPresentation = "drawer"
        )
        private String departmentName;

        // FK without @DomainLineage — resolved via camelCase bridge ("unit.id" -> "unitId")
        private Long unitId;

        @ResourceReference(resourceKey = "workforce.units", valueField = "unitId", surfaceId = "unit-detail")
        private String unitLabel;

        // Self-referencing QuickView pattern on status (valueField = "id" != "status")
        @ResourceReference(resourceKey = "workforce.assignments", valueField = "id")
        private String status;

        // Ambiguous reverse FK (two different resourceKeys point to ownerId)
        private Long ownerId;

        @ResourceReference(resourceKey = "workforce.employees", valueField = "ownerId")
        private String ownerEmployeeName;

        @ResourceReference(resourceKey = "workforce.contractors", valueField = "ownerId")
        private String ownerContractorName;

        @SemanticDimension("calendar.competence_period")
        private LocalDate competenceDate;

        @SemanticDimension("workforce.employment_regime")
        private String employmentRegime;

        public Long getId() { return id; }
        public Integer getOrganizationId() { return organizationId; }
        public String getCostCenterCode() { return costCenterCode; }
        public Long getDepartmentId() { return departmentId; }
        public String getOrgUnitCode() { return orgUnitCode; }
        public String getDepartmentName() { return departmentName; }
        public Long getUnitId() { return unitId; }
        public String getUnitLabel() { return unitLabel; }
        public String getStatus() { return status; }
        public Long getOwnerId() { return ownerId; }
        public String getOwnerEmployeeName() { return ownerEmployeeName; }
        public String getOwnerContractorName() { return ownerContractorName; }
        public LocalDate getCompetenceDate() { return competenceDate; }
        public String getEmploymentRegime() { return employmentRegime; }
    }

    static class WorkforceAssignmentFilterDTO implements GenericFilterDTO {

        @Filterable(operation = Filterable.FilterOperation.IN, relation = "organizationId")
        private List<Integer> organizationIdsIn;

        @Filterable(operation = Filterable.FilterOperation.EQUAL)
        private Integer organizationId;

        @Filterable(operation = Filterable.FilterOperation.IN, relation = "costCenterCode")
        private List<String> costCentersIn;

        // Explicit FilterDTO override must win over ResponseDTO
        @SemanticDimension("finance.cost_center_override")
        @ContextScopeBinding(dimension = ScopeDimension.UNIT, lockWhenActive = false)
        @ResourceReference(resourceKey = "finance.custom-cost-centers")
        @Filterable(operation = Filterable.FilterOperation.EQUAL, relation = "costCenterCode")
        private String explicitCostCenterOverride;

        // Dotted FK resolved via @DomainLineage + unambiguous reverse-FK resourceReference
        @Filterable(operation = Filterable.FilterOperation.IN, relation = "department.id")
        private List<Long> departmentIds;

        // Non-.id dotted path resolved exclusively via @DomainLineage(sourcePaths = {"orgUnit.code"})
        @Filterable(operation = Filterable.FilterOperation.IN, relation = "orgUnit.code")
        private List<String> orgUnitCodes;

        // Dotted FK resolved via deterministic camelCase bridge ("unit.id" -> "unitId") + reverse-FK
        @Filterable(operation = Filterable.FilterOperation.EQUAL, relation = "unit.id")
        private Long unitFilterId;

        // QuickView anti-self-reference guard: must NOT inherit resourceReference from status(valueField="id")
        @Filterable(operation = Filterable.FilterOperation.IN, relation = "status")
        private List<String> statusIn;

        // Ambiguous reverse-FK: must NOT inherit resourceReference (fail-closed)
        @Filterable(operation = Filterable.FilterOperation.EQUAL, relation = "ownerId")
        private Long ownerId;

        // Range/temporal operation: inherits semanticDimensionKey, does NOT inherit contextBinding/resourceReference
        @Filterable(operation = Filterable.FilterOperation.BETWEEN, relation = "competenceDate")
        private List<LocalDate> competenceDateRange;

        @Filterable(operation = Filterable.FilterOperation.EFFECTIVE_ON_DATE, relation = "competenceDate", endRelation = "competenceDate")
        private LocalDate effectiveOn;

        // Blocked operations/targets
        @Filterable(operation = Filterable.FilterOperation.LIKE, relations = {"costCenterCode", "departmentName"}, primarySearch = true)
        private String searchTerm;

        @Filterable(operation = Filterable.FilterOperation.LIKE, relation = "costCenterCode")
        private String costCenterLike;

        @Filterable(operation = Filterable.FilterOperation.IN_LAST_DAYS, relation = "competenceDate")
        private Integer competenceLastDays;

        @Filterable(operation = Filterable.FilterOperation.IS_NULL, relation = "costCenterCode")
        private Boolean costCenterMissing;

        @UISchema(controlType = FieldControlType.INPUT)
        @Filterable(operation = Filterable.FilterOperation.EQUAL, relation = "employmentRegime")
        private String freeTextRegime;

        public List<Integer> getOrganizationIdsIn() { return organizationIdsIn; }
        public Integer getOrganizationId() { return organizationId; }
        public List<String> getCostCentersIn() { return costCentersIn; }
        public String getExplicitCostCenterOverride() { return explicitCostCenterOverride; }
        public List<Long> getDepartmentIds() { return departmentIds; }
        public List<String> getOrgUnitCodes() { return orgUnitCodes; }
        public Long getUnitFilterId() { return unitFilterId; }
        public List<String> getStatusIn() { return statusIn; }
        public Long getOwnerId() { return ownerId; }
        public List<LocalDate> getCompetenceDateRange() { return competenceDateRange; }
        public LocalDate getEffectiveOn() { return effectiveOn; }
        public String getSearchTerm() { return searchTerm; }
        public String getCostCenterLike() { return costCenterLike; }
        public Integer getCompetenceLastDays() { return competenceLastDays; }
        public Boolean getCostCenterMissing() { return costCenterMissing; }
        public String getFreeTextRegime() { return freeTextRegime; }
    }

    static class InvalidSemanticDimensionDTO {
        @SemanticDimension("Finance.CostCenter")
        private String upperCaseDim;

        @SemanticDimension("   ")
        private String blankDim;

        @SemanticDimension("finance.cost center")
        private String spaceDim;

        @SemanticDimension(" finance.cost_center ")
        private String paddedDim;

        public String getUpperCaseDim() { return upperCaseDim; }
        public String getBlankDim() { return blankDim; }
        public String getSpaceDim() { return spaceDim; }
        public String getPaddedDim() { return paddedDim; }
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void openApiAndSchemaMapPathsShouldInheritSemanticMetadataWithStrictGuards() throws Exception {
        ModelConverters converters = new ModelConverters();
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(objectMapper);
        resolver.registerFilterResponsePair(WorkforceAssignmentFilterDTO.class, WorkforceAssignmentResponseDTO.class);
        converters.addConverter(resolver);

        ResolvedSchema resolvedResponse = converters.resolveAsResolvedSchema(
                new AnnotatedType(WorkforceAssignmentResponseDTO.class).resolveAsRef(false));
        ResolvedSchema resolvedFilter = converters.resolveAsResolvedSchema(
                new AnnotatedType(WorkforceAssignmentFilterDTO.class).resolveAsRef(false));

        assertNotNull(resolvedResponse.schema);
        assertNotNull(resolvedFilter.schema);

        // Verify meta-annotated @CostCenterDimension serialized directly onto ResponseDTO
        Map<String, Object> respCostCenterXUi = extractXUi(resolvedResponse.schema, "costCenterCode");
        assertEquals("finance.cost_center", respCostCenterXUi.get("semanticDimensionKey"));

        // Verify x-ui-field.schema.json strict compliance on emitted FilterDTO properties
        JsonSchema fieldSchema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(XUiFieldSchemaRegistry.loadSchema(objectMapper));
        assertTrue(XUiFieldSchemaRegistry.allowedTopLevelKeys().contains("semanticDimensionKey"));

        Map<String, Schema> openApiFilterProps = resolvedFilter.schema.getProperties();
        assertInheritedFilterProperties(prop -> extractXUi(resolvedFilter.schema, prop));

        for (Map.Entry<String, Schema> entry : openApiFilterProps.entrySet()) {
            Map<String, Object> xui = extractXUi(resolvedFilter.schema, entry.getKey());
            if (!xui.isEmpty()) {
                JsonNode node = objectMapper.valueToTree(xui);
                Set<ValidationMessage> errors = fieldSchema.validate(node);
                assertTrue(errors.isEmpty(),
                        "Filter property '" + entry.getKey() + "' failed x-ui-field.schema.json: " + errors);
            }
        }

        // Also validate inheritToSchemaMap (/schemas/filtered path) without OpenAPI auto-inheritance
        ModelConverters plainConverters = new ModelConverters();
        plainConverters.addConverter(new CustomOpenApiResolver(objectMapper));
        ResolvedSchema plainResponse = plainConverters.resolveAsResolvedSchema(
                new AnnotatedType(WorkforceAssignmentResponseDTO.class).resolveAsRef(false));
        ResolvedSchema plainFilter = plainConverters.resolveAsResolvedSchema(
                new AnnotatedType(WorkforceAssignmentFilterDTO.class).resolveAsRef(false));

        Map<String, Object> responseMap = objectMapper.convertValue(
                io.swagger.v3.core.util.Json.mapper().valueToTree(plainResponse.schema),
                LinkedHashMap.class
        );
        Map<String, Object> filterMap = objectMapper.convertValue(
                io.swagger.v3.core.util.Json.mapper().valueToTree(plainFilter.schema),
                LinkedHashMap.class
        );

        FilterFieldMetadataInheritanceSupport.inheritToSchemaMap(
                filterMap,
                WorkforceAssignmentFilterDTO.class,
                responseMap,
                WorkforceAssignmentResponseDTO.class,
                Map.of()
        );

        Map<String, Object> mapProps = (Map<String, Object>) filterMap.get("properties");
        assertInheritedFilterProperties(prop -> {
            Map<String, Object> p = (Map<String, Object>) mapProps.get(prop);
            return p != null && p.get("x-ui") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        });
    }

    @SuppressWarnings("unchecked")
    private void assertInheritedFilterProperties(java.util.function.Function<String, Map<String, Object>> xUiLookup) {
        // 1. TYPE-level @ContextScopeBinding inherited on alias omits targetField; same-name preserves it
        Map<String, Object> orgIdsIn = xUiLookup.apply("organizationIdsIn");
        Map<String, Object> orgIdsCb = (Map<String, Object>) orgIdsIn.get("contextBinding");
        assertNotNull(orgIdsCb);
        assertEquals("organization", orgIdsCb.get("dimension"));
        assertEquals(Boolean.TRUE, orgIdsCb.get("lockWhenActive"));
        assertNull(orgIdsCb.get("targetField"), "Aliased filter property must omit targetField");

        Map<String, Object> orgId = xUiLookup.apply("organizationId");
        Map<String, Object> orgIdCb = (Map<String, Object>) orgId.get("contextBinding");
        assertNotNull(orgIdCb);
        assertEquals("organization", orgIdCb.get("dimension"));
        assertEquals("organizationId", orgIdCb.get("targetField"));

        // 2. Meta-annotated @SemanticDimension + direct @ResourceReference inherited on IN alias
        Map<String, Object> costCentersIn = xUiLookup.apply("costCentersIn");
        assertEquals("finance.cost_center", costCentersIn.get("semanticDimensionKey"));
        Map<String, Object> costCenterRef = (Map<String, Object>) costCentersIn.get("resourceReference");
        assertNotNull(costCenterRef);
        assertEquals("finance.cost-centers", costCenterRef.get("resourceKey"));

        // 3. Explicit FilterDTO override takes absolute precedence
        Map<String, Object> overrideXUi = xUiLookup.apply("explicitCostCenterOverride");
        assertEquals("finance.cost_center_override", overrideXUi.get("semanticDimensionKey"));
        Map<String, Object> overrideCb = (Map<String, Object>) overrideXUi.get("contextBinding");
        assertEquals("unit", overrideCb.get("dimension"));
        assertEquals(Boolean.FALSE, overrideCb.get("lockWhenActive"));
        Map<String, Object> overrideRef = (Map<String, Object>) overrideXUi.get("resourceReference");
        assertEquals("finance.custom-cost-centers", overrideRef.get("resourceKey"));

        // 4. Dotted FK via @DomainLineage + unambiguous reverse-FK resourceReference (valueField omitted)
        Map<String, Object> deptIds = xUiLookup.apply("departmentIds");
        Map<String, Object> deptRef = (Map<String, Object>) deptIds.get("resourceReference");
        assertNotNull(deptRef);
        assertEquals("workforce.departments", deptRef.get("resourceKey"));
        assertEquals("department-preview", deptRef.get("previewSurfaceId"));
        assertEquals("drawer", deptRef.get("detailPresentation"));
        assertNull(deptRef.get("valueField"), "Reverse-FK resourceReference must omit valueField on FilterDTO");

        // 4b. Non-.id dotted path resolved exclusively via @DomainLineage(sourcePaths = {"orgUnit.code"})
        assertEquals("workforce.org_unit", xUiLookup.apply("orgUnitCodes").get("semanticDimensionKey"));

        // 5. Dotted FK via deterministic camelCase bridge ("unit.id" -> "unitId") + reverse-FK
        Map<String, Object> unitFilter = xUiLookup.apply("unitFilterId");
        Map<String, Object> unitRef = (Map<String, Object>) unitFilter.get("resourceReference");
        assertNotNull(unitRef);
        assertEquals("workforce.units", unitRef.get("resourceKey"));
        assertEquals("unit-detail", unitRef.get("surfaceId"));
        assertNull(unitRef.get("valueField"));

        // 6. QuickView anti-self-reference guard blocks status(valueField="id")
        Map<String, Object> statusIn = xUiLookup.apply("statusIn");
        assertNull(statusIn.get("resourceReference"), "QuickView self-reference on status must NOT be inherited");

        // 7. Ambiguous reverse-FK on ownerId fails closed
        Map<String, Object> ownerId = xUiLookup.apply("ownerId");
        assertNull(ownerId.get("resourceReference"), "Ambiguous reverse-FK must fail closed");

        // 8. Range/temporal operations inherit semanticDimensionKey
        assertEquals("calendar.competence_period", xUiLookup.apply("competenceDateRange").get("semanticDimensionKey"));
        assertEquals("calendar.competence_period", xUiLookup.apply("effectiveOn").get("semanticDimensionKey"));

        // 9. Omnibox / LIKE / IN_LAST_DAYS / IS_NULL / explicit free-text are all blocked
        for (String blocked : List.of("searchTerm", "costCenterLike", "competenceLastDays", "costCenterMissing", "freeTextRegime")) {
            Map<String, Object> blockedXUi = xUiLookup.apply(blocked);
            assertNull(blockedXUi.get("semanticDimensionKey"), blocked + " must not inherit semanticDimensionKey");
            assertNull(blockedXUi.get("contextBinding"), blocked + " must not inherit contextBinding");
            assertNull(blockedXUi.get("resourceReference"), blocked + " must not inherit resourceReference");
        }
    }

    @Test
    void semanticMetadataReviewerShouldFlagInvalidSemanticDimensionTokensAndAcceptValidMetaAnnotation() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();

        SemanticMetadataReviewReport validReport = reviewer.review(WorkforceAssignmentResponseDTO.class);
        assertFalse(validReport.issues().stream()
                .anyMatch(issue -> "invalid-semantic-dimension-key".equals(issue.code())));

        SemanticMetadataReviewReport invalidReport = reviewer.review(InvalidSemanticDimensionDTO.class);
        List<String> invalidProps = invalidReport.issues().stream()
                .filter(issue -> issue.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "invalid-semantic-dimension-key".equals(issue.code()))
                .map(issue -> issue.fieldName())
                .toList();
        assertEquals(Set.of("upperCaseDim", "blankDim", "spaceDim", "paddedDim"), Set.copyOf(invalidProps));

        // P2-1 regression: getter-only property annotated solely with invalid @SemanticDimension must be reviewed
        class GetterOnlyInvalidSemanticDimensionDTO {
            @SemanticDimension("BAD GETTER TOKEN")
            public String getOnlyGetterDim() {
                return null;
            }
        }
        SemanticMetadataReviewReport getterReport = reviewer.review(GetterOnlyInvalidSemanticDimensionDTO.class);
        assertTrue(getterReport.issues().stream().anyMatch(issue ->
                issue.severity() == SemanticMetadataIssueSeverity.ERROR
                        && "invalid-semantic-dimension-key".equals(issue.code())
                        && "onlyGetterDim".equals(issue.fieldName())));
    }

    @Test
    void customOpenApiResolverShouldNotEmitInvalidSemanticDimensionValue() {
        ModelConverters converters = new ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(objectMapper));
        ResolvedSchema resolved = converters.resolveAsResolvedSchema(
                new AnnotatedType(InvalidSemanticDimensionDTO.class).resolveAsRef(false));
        for (String prop : List.of("upperCaseDim", "blankDim", "spaceDim", "paddedDim")) {
            assertNull(extractXUi(resolved.schema, prop).get("semanticDimensionKey"));
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Map<String, Object> extractXUi(Schema<?> schema, String propName) {
        Map<String, Schema> props = schema.getProperties();
        if (props == null || !props.containsKey(propName)) {
            return Map.of();
        }
        Schema<?> prop = props.get(propName);
        if (prop.getExtensions() != null && prop.getExtensions().get("x-ui") instanceof Map<?, ?> xui) {
            return (Map<String, Object>) xui;
        }
        return Map.of();
    }
}
