package org.praxisplatform.uischema.service.base;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Transient;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.annotation.DomainLineage;
import org.praxisplatform.uischema.annotation.DomainLineageTransformation;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.annotation.ResourceReference;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourceSortRegistryTest {

    @Embeddable
    static class EmbeddedAddress {
        private String city;
    }

    static class DepartmentModel {
        @Id
        private Long id;
        private String name;
    }

    static class AssignmentModel {
        @Id
        private Long code;
        private String status;
        private LocalDate startDate;
        private LocalDate endDate;
        @ManyToOne
        private DepartmentModel department;
        @Embedded
        private EmbeddedAddress address;
        @Transient
        private String transientLabel;
        @OneToMany
        private List<DepartmentModel> history;
        @Lob
        private String rawClob;
        private Map<String, Object> customFields;
    }

    static class AssignmentFilterDTO implements GenericFilterDTO {
        @Filterable(relation = "address.city")
        private String cityFilter;
    }

    static class AssignmentResponseDTO {
        @UISchema(label = "ID")
        private Long id;

        @UISchema(label = "Status")
        private String status;

        @UISchema(label = "Start Date", sortable = false)
        private LocalDate startDate;

        @UISchema(label = "Department", sortPath = "department.name")
        private String departmentName;

        @UISchema(label = "City")
        private String cityFilter;

        @DomainLineage(
                sourceClass = AssignmentModel.class,
                sourcePaths = {"endDate"},
                transformation = DomainLineageTransformation.ALIAS
        )
        @UISchema(label = "End Date")
        private LocalDate terminationDate;

        @DomainLineage(
                sourceClass = AssignmentModel.class,
                sourcePaths = {"startDate"},
                transformation = DomainLineageTransformation.DERIVED
        )
        @UISchema(label = "Years Active")
        private Integer yearsActive;

        @UISchema(label = "Address")
        private EmbeddedAddress address;

        @UISchema(label = "Raw Department")
        private DepartmentModel department;

        @UISchema(label = "Custom Fields")
        private Map<String, Object> customFields;

        @UISchema(label = "History")
        private List<String> history;

        @UISchema(label = "Transient Label")
        private String transientLabel;

        @UISchema(label = "Raw CLOB")
        private String rawClob;

        @UISchema(label = "Service Alias")
        private String serviceAliasedDepartment;

        @UISchema(label = "Duration Days")
        public Long getDurationDays() {
            return 10L;
        }
    }

    @Test
    void resolvesSortableAndNonSortablePropertiesDeterministically() {
        ResourceSortRegistry registry = ResourceSortRegistry.build(
                AssignmentModel.class,
                AssignmentResponseDTO.class,
                AssignmentFilterDTO.class,
                "hr.assignments",
                "code",
                List.of("code"),
                Map.of("serviceAliasedDepartment", "department.name")
        );

        // Identity alias "id" -> "code"
        var idTarget = registry.resolve("id").orElseThrow();
        assertEquals(List.of("code"), idTarget.jpaPaths());
        assertFalse(idTarget.requiresLeftJoin());

        // Direct scalar
        var statusTarget = registry.resolve("status").orElseThrow();
        assertEquals(List.of("status"), statusTarget.jpaPaths());
        assertFalse(statusTarget.requiresLeftJoin());

        // Explicit sortable = false overrides direct scalar
        assertFalse(registry.isSortable("startDate"));

        // Explicit @UISchema(sortPath = "department.name") requires LEFT JOIN
        var deptTarget = registry.resolve("departmentName").orElseThrow();
        assertEquals(List.of("department.name"), deptTarget.jpaPaths());
        assertTrue(deptTarget.requiresLeftJoin());

        // Service alias requires LEFT JOIN
        var aliasTarget = registry.resolve("serviceAliasedDepartment").orElseThrow();
        assertEquals(List.of("department.name"), aliasTarget.jpaPaths());
        assertTrue(aliasTarget.requiresLeftJoin());

        // Single @Filterable(relation = "address.city") through @Embedded does NOT require LEFT JOIN
        var cityTarget = registry.resolve("cityFilter").orElseThrow();
        assertEquals(List.of("address.city"), cityTarget.jpaPaths());
        assertFalse(cityTarget.requiresLeftJoin());

        // @DomainLineage(ALIAS) single sourcePath resolves to entity scalar
        var aliasLineage = registry.resolve("terminationDate").orElseThrow();
        assertEquals(List.of("endDate"), aliasLineage.jpaPaths());
        assertFalse(aliasLineage.requiresLeftJoin());

        // DERIVED lineage, computed getter, JSON/Map, Collection, @Transient, @Lob, @Embedded leaf, @ManyToOne leaf -> NOT sortable
        assertFalse(registry.isSortable("yearsActive"));
        assertFalse(registry.isSortable("durationDays"));
        assertFalse(registry.isSortable("customFields"));
        assertFalse(registry.isSortable("history"));
        assertFalse(registry.isSortable("transientLabel"));
        assertFalse(registry.isSortable("rawClob"));
        assertFalse(registry.isSortable("address"));
        assertFalse(registry.isSortable("department"));
        assertFalse(registry.isSortable("unknownProperty"));

        // Fail-closed: internal JPA paths not exposed on the ResponseDTO / aliases / filter relations / defaultSort are rejected
        assertFalse(registry.isSortable("department.name"));
        assertFalse(registry.isSortable("endDate"));

        // Explicit defaultSortPaths remain allowed without opening arbitrary JPA paths
        ResourceSortRegistry withDefaultSort = ResourceSortRegistry.build(
                AssignmentModel.class,
                AssignmentResponseDTO.class,
                AssignmentFilterDTO.class,
                "hr.assignments",
                "code",
                List.of("code"),
                Map.of("serviceAliasedDepartment", "department.name"),
                List.of("endDate")
        );
        assertTrue(withDefaultSort.isSortable("endDate"));
        assertFalse(withDefaultSort.isSortable("department.name"));
    }

    static class PersonRecordModel {
        @Id
        private Long recordNumber;
        private String fullName;
        private Double pValue;
        private Double qValueFdr;
        private String eMail;
        private String internalCode;
        private String altDisplay;
    }

    static class PersonBaseDTO {
        @DomainLineage(sourceClass = PersonRecordModel.class, sourcePaths = {"fullName"}, sourceResourceKey = "hr.people")
        @UISchema(label = "Full Name")
        private String fullName;

        @UISchema(label = "p-Value")
        private Double pValue;

        @UISchema(label = "q-Value FDR")
        private Double qValueFdr;

        @JsonProperty("eMail")
        @UISchema(label = "Email")
        private String eMail;

        @JsonProperty("custom_code")
        @UISchema(label = "Code", sortable = false)
        private String internalCode;

        @JsonProperty("wire_display")
        @UISchema(label = "Display")
        private String altDisplay;

        public String getFullName() {
            return fullName;
        }

        public Double getPValue() {
            return pValue;
        }

        public Double getQValueFdr() {
            return qValueFdr;
        }

        @JsonProperty("eMail")
        public String getEMail() {
            return eMail;
        }

        public String getInternalCode() {
            return internalCode;
        }

        public String getAltDisplay() {
            return altDisplay;
        }
    }

    @ResourceIdentity(keyField = "id", titleField = "fullName")
    static class PersonResponseDTO extends PersonBaseDTO {
        @UISchema(label = "ID")
        private Long id;

        @Override
        @ResourceReference(resourceKey = "hr.people", valueField = "id", surfaceId = "detail")
        public String getFullName() {
            return super.getFullName();
        }
    }

    @Test
    void resolvesSelfLinkWithNonIdEntityPrimaryKeyAndJacksonWireAliases() {
        ResourceSortRegistry registry = ResourceSortRegistry.build(
                PersonRecordModel.class,
                PersonResponseDTO.class,
                null,
                "hr.people",
                "recordNumber",
                List.of("recordNumber"),
                Map.of("wire_display", "fullName")
        );

        // Self-link @ResourceReference(valueField = "id") on entity with @Id "recordNumber" must remain sortable
        var nameTarget = registry.resolve("fullName").orElseThrow();
        assertEquals(List.of("fullName"), nameTarget.jpaPaths());
        assertFalse(nameTarget.requiresLeftJoin());

        // Jackson legacy-mangled getter wire names ("pvalue", "qvalueFdr") map cleanly to JPA fields
        assertTrue(registry.isKnownDtoProperty("pvalue"));
        assertTrue(registry.isKnownDtoProperty("qvalueFdr"));
        assertEquals(List.of("pValue"), registry.resolve("pvalue").orElseThrow().jpaPaths());
        assertEquals(List.of("qValueFdr"), registry.resolve("qvalueFdr").orElseThrow().jpaPaths());
        assertEquals(List.of("pValue"), registry.resolve("pValue").orElseThrow().jpaPaths());

        // Explicit @JsonProperty("eMail") keeps wire name "eMail" without registering bogus "email"
        assertEquals(List.of("eMail"), registry.resolve("eMail").orElseThrow().jpaPaths());
        assertFalse(registry.isSortable("email"));

        // Explicit sortable = false also disables @JsonProperty wire alias
        assertTrue(registry.isKnownDtoProperty("custom_code"));
        assertFalse(registry.isSortable("internalCode"));
        assertFalse(registry.isSortable("custom_code"));

        // Service alias keyed by @JsonProperty wire name takes precedence over direct field resolution (Rule 2)
        assertEquals(List.of("fullName"), registry.resolve("wire_display").orElseThrow().jpaPaths());
        assertEquals(List.of("fullName"), registry.resolve("altDisplay").orElseThrow().jpaPaths());
    }

    @MappedSuperclass
    static abstract class GenericBaseEntity<ID extends java.io.Serializable> {
        @Id
        private ID id;
    }

    static class ConcreteGenericEntity extends GenericBaseEntity<Long> {
        private String code;
        private String formattedBadge;
        private String secretNote;
        @Column(columnDefinition = "jsonb")
        private String rawJsonText;
    }

    static class GenericParentDTO {
        @UISchema(label = "Code")
        private String code;

        @DomainLineage(
                sourceClass = ConcreteGenericEntity.class,
                sourcePaths = {"formattedBadge"},
                transformation = DomainLineageTransformation.FORMATTED
        )
        @UISchema(label = "Formatted Badge")
        private String formattedBadge;

        @UISchema(label = "Secret")
        private String secretNote;

        @UISchema(label = "JSON Text")
        private String rawJsonText;

        public String getCode() {
            return code;
        }

        @JsonIgnore
        public String getSecretNote() {
            return secretNote;
        }
    }

    static class GenericChildDTO extends GenericParentDTO {
        @UISchema(label = "ID")
        private Long id;

        @Override
        @UISchema(label = "Code", sortable = false)
        public String getCode() {
            return super.getCode();
        }
    }

    @Test
    void handlesGenericSuperclassFormattedLineageJsonIgnoreGetterAndSubclassOverride() {
        ResourceSortRegistry registry = ResourceSortRegistry.build(
                ConcreteGenericEntity.class,
                GenericChildDTO.class,
                null,
                "core.items",
                "id",
                List.of("id"),
                Map.of()
        );

        // CRITICAL-6: Generic @MappedSuperclass ID resolves concretely to Long
        assertTrue(registry.isSortable("id"));
        // CRITICAL-4: @DomainLineage(FORMATTED) is NEVER auto-promoted to sortable
        assertFalse(registry.isSortable("formattedBadge"));
        // CRITICAL-5: @JsonIgnore on getter removes property completely
        assertFalse(registry.isKnownDtoProperty("secretNote"));
        assertFalse(registry.isSortable("secretNote"));
        // CRITICAL-5: Subclass getter @UISchema(sortable = false) wins over superclass field @UISchema
        assertFalse(registry.isSortable("code"));
        // H-9: @Column(columnDefinition = "jsonb") is rejected as non-sortable
        assertFalse(registry.isSortable("rawJsonText"));
    }
}
