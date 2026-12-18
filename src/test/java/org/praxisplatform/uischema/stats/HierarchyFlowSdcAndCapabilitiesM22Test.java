package org.praxisplatform.uischema.stats;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.media.Schema;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.analytics.ResolvedVerifiedAnalyticalRecipe;
import org.praxisplatform.uischema.analytics.UiAnalyticsAnnotationMapper;
import org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeAuthorizationFilter;
import org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeResolver;
import org.praxisplatform.uischema.annotation.AnalyticalRecipeKpiHint;
import org.praxisplatform.uischema.annotation.AnalyticalRecipeKpiThreshold;
import org.praxisplatform.uischema.annotation.AnalyticsDimensionBinding;
import org.praxisplatform.uischema.annotation.AnalyticsIntent;
import org.praxisplatform.uischema.annotation.AnalyticsMetricBinding;
import org.praxisplatform.uischema.annotation.AnalyticsOperation;
import org.praxisplatform.uischema.annotation.AnalyticsPresentationFamily;
import org.praxisplatform.uischema.annotation.AnalyticsProjection;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.ResourceRelationshipGraph;
import org.praxisplatform.uischema.annotation.ResourceTimelineLanes;
import org.praxisplatform.uischema.annotation.UiAnalytics;
import org.praxisplatform.uischema.annotation.VerifiedAnalyticalRecipe;
import org.praxisplatform.uischema.authoring.SemanticMetadataReviewIssue;
import org.praxisplatform.uischema.authoring.SemanticMetadataReviewer;
import org.praxisplatform.uischema.capability.AvailabilityDecision;
import org.praxisplatform.uischema.capability.CapabilityOperation;
import org.praxisplatform.uischema.capability.CapabilitySnapshot;
import org.praxisplatform.uischema.capability.CanonicalCapabilityResolver;
import org.praxisplatform.uischema.capability.DefaultCapabilityService;
import org.praxisplatform.uischema.capability.ResourceStructuralCapabilities;
import org.praxisplatform.uischema.capability.ResourceStructuralCapabilityResolver;
import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.praxisplatform.uischema.extension.CustomOpenApiResolver;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.mapper.base.ResourceMapper;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.repository.base.BaseCrudRepository;
import org.praxisplatform.uischema.security.PraxisMetadataRequestMatchers;
import org.praxisplatform.uischema.service.base.AbstractReadOnlyResourceService;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.praxisplatform.uischema.stats.dto.FlowStatsMode;
import org.praxisplatform.uischema.stats.dto.FlowStatsNode;
import org.praxisplatform.uischema.stats.dto.FlowStatsRequest;
import org.praxisplatform.uischema.stats.dto.FlowStatsResponse;
import org.praxisplatform.uischema.stats.dto.GroupByBucket;
import org.praxisplatform.uischema.stats.dto.GroupByStatsRequest;
import org.praxisplatform.uischema.stats.dto.GroupByStatsResponse;
import org.praxisplatform.uischema.stats.dto.HierarchyStatsMode;
import org.praxisplatform.uischema.stats.dto.HierarchyStatsNode;
import org.praxisplatform.uischema.stats.dto.HierarchyStatsRequest;
import org.praxisplatform.uischema.stats.dto.HierarchyStatsResponse;
import org.praxisplatform.uischema.stats.dto.StatsDimensionRequest;
import org.praxisplatform.uischema.stats.dto.StatsMetricRequest;
import org.praxisplatform.uischema.stats.service.ResolvedStatsDimension;
import org.praxisplatform.uischema.stats.service.ResolvedStatsMetric;
import org.praxisplatform.uischema.stats.service.StatsDisclosureControlSupport;
import org.praxisplatform.uischema.stats.service.StatsDisclosureControlSupport.HierarchyNodeSdcInput;
import org.praxisplatform.uischema.stats.service.StatsDisclosureControlSupport.HierarchySdcOutcome;
import org.praxisplatform.uischema.stats.service.StatsQueryExecutor;
import org.praxisplatform.uischema.stats.service.jpa.JpaStatsQueryExecutor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * M2-2 comprehensive proof for:
 * - Bottom-up hierarchical sibling complementary SDC ({@link StatsDisclosureControlSupport})
 * - SQL GROUP BY with MAX(label) when {@code labelPropertyPath != keyPropertyPath} without JVM fallback
 * - Single-resource {@code /stats/hierarchy} (DIMENSIONS & ADJACENCY + cycle guard + RLS + SDC)
 * - Single-resource {@code /stats/flow} (PAIR & STAGES + anti-cycle + RLS + SDC)
 * - {@code verifiedRecipes} in {@code /capabilities} with per-caller authz filtering + {@code @AnalyticalRecipeKpiHint}
 * - {@code @AnalyticsProjection(preferredChartType)}, {@code @ResourceTimelineLanes}, {@code @ResourceRelationshipGraph}
 */
@SpringBootTest(
        classes = HierarchyFlowSdcAndCapabilitiesM22Test.TestApplication.class,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:m22stats;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "springdoc.api-docs.enabled=false",
                "springdoc.swagger-ui.enabled=false",
                "praxis.stats.enabled=true",
                "praxis.stats.default-min-bucket-count=0"
        }
)
class HierarchyFlowSdcAndCapabilitiesM22Test {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private StatsQueryExecutor statsQueryExecutor;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private AllocationRepository allocationRepository;

    @Autowired
    private OrgUnitRepository orgUnitRepository;

    @Autowired
    private TransitionRepository transitionRepository;

    @Autowired
    private AllocationReadOnlyService allocationService;

    @Autowired
    private AllocationTestController allocationController;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void seedOnce() {
        if (allocationRepository.count() > 0) {
            return;
        }
        DepartmentEntity eng = departmentRepository.save(new DepartmentEntity(null, "Engenharia"));
        DepartmentEntity ops = departmentRepository.save(new DepartmentEntity(null, "Operacoes"));

        // Seed 24 allocations across regions, departments, roles, and statuses.
        // Region NORTH / Engenharia: 10 SENIOR (salary 100), 2 JUNIOR (salary 50) -> avg = (1000+100)/12 = 91.666...
        for (int i = 0; i < 10; i++) {
            allocationRepository.save(new AllocationEntity(
                    null, "TENANT_A", "NORTH", eng, "ENG", i == 0 ? null : "Engenharia", "SENIOR", "ACTIVE", new BigDecimal("100.00")));
        }
        for (int i = 0; i < 2; i++) {
            allocationRepository.save(new AllocationEntity(
                    null, "TENANT_A", "NORTH", eng, "ENG", "Engenharia", "JUNIOR", "ONBOARDING", new BigDecimal("50.00")));
        }
        // Region NORTH / Operacoes: 6 ANALYST (salary 80)
        for (int i = 0; i < 6; i++) {
            allocationRepository.save(new AllocationEntity(
                    null, "TENANT_A", "NORTH", ops, "OPS", "Operacoes", "ANALYST", "ACTIVE", new BigDecimal("80.00")));
        }
        // Region SOUTH / Operacoes: 6 ANALYST (salary 90)
        for (int i = 0; i < 6; i++) {
            allocationRepository.save(new AllocationEntity(
                    null, "TENANT_A", "SOUTH", ops, "OPS", "Operacoes", "ANALYST", "COMPLETED", new BigDecimal("90.00")));
        }
        // Restricted tenant row to prove RLS Specification pushdown
        allocationRepository.save(new AllocationEntity(
                null, "TENANT_B", "SECRET_REGION", eng, "SEC", "Secreto", "EXEC", "ACTIVE", new BigDecimal("9999.00")));

        // Adjacency tree: ROOT(own=6) -> CHILD_A(own=5) -> LEAF_A1(own=2), LEAF_A2(own=6) ; CHILD_B(own=7)
        // Plus cycle nodes CYC_1 <-> CYC_2 to prove deterministic cycle breaking.
        for (int i = 0; i < 6; i++) {
            orgUnitRepository.save(new OrgUnitEntity(null, "ROOT", null, "Diretoria Geral", new BigDecimal("10")));
        }
        for (int i = 0; i < 5; i++) {
            orgUnitRepository.save(new OrgUnitEntity(null, "CHILD_A", "ROOT", "Area A", new BigDecimal("20")));
        }
        for (int i = 0; i < 2; i++) {
            orgUnitRepository.save(new OrgUnitEntity(null, "LEAF_A1", "CHILD_A", "Celula A1", new BigDecimal("30")));
        }
        for (int i = 0; i < 6; i++) {
            orgUnitRepository.save(new OrgUnitEntity(null, "LEAF_A2", "CHILD_A", "Celula A2", new BigDecimal("40")));
        }
        for (int i = 0; i < 7; i++) {
            orgUnitRepository.save(new OrgUnitEntity(null, "CHILD_B", "ROOT", "Area B", new BigDecimal("15")));
        }
        for (int i = 0; i < 5; i++) {
            orgUnitRepository.save(new OrgUnitEntity(null, "CYC_1", "CYC_2", "Ciclo 1", new BigDecimal("5")));
            orgUnitRepository.save(new OrgUnitEntity(null, "CYC_2", "CYC_1", "Ciclo 2", new BigDecimal("5")));
        }

        // Flow pair transitions: DRAFT->REVIEW (7), REVIEW->APPROVED (6), APPROVED->DRAFT (5 -> cycle!),
        // DRAFT->DRAFT (3 -> self-loop!), REVIEW->REJECTED (2 -> sparse < k=5)
        for (int i = 0; i < 7; i++) {
            transitionRepository.save(new TransitionEntity(null, "DRAFT", "REVIEW", new BigDecimal("10")));
        }
        for (int i = 0; i < 6; i++) {
            transitionRepository.save(new TransitionEntity(null, "REVIEW", "APPROVED", new BigDecimal("20")));
        }
        for (int i = 0; i < 5; i++) {
            transitionRepository.save(new TransitionEntity(null, "APPROVED", "DRAFT", new BigDecimal("5")));
        }
        for (int i = 0; i < 3; i++) {
            transitionRepository.save(new TransitionEntity(null, "DRAFT", "DRAFT", new BigDecimal("1")));
        }
        for (int i = 0; i < 2; i++) {
            transitionRepository.save(new TransitionEntity(null, "REVIEW", "REJECTED", new BigDecimal("3")));
        }
    }

    @Test
    void bottomUpHierarchySdcBlocksSiblingSubtractionPartitionAndOwnResidualLeaks() {
        // Case 1: ownCount=0, R(16) -> C1(2), C2(6), C3(8), k=5 -> suppresses C1 + C2, keeps C3 and R.
        HierarchySdcOutcome<String> siblingOutcome = StatsDisclosureControlSupport.suppressHierarchyTreeBottomUp(
                List.of(
                        new HierarchyNodeSdcInput<>("R", null, 0, 16, List.of(), List.of()),
                        new HierarchyNodeSdcInput<>("C1", "R", 2, 2, List.of(), List.of()),
                        new HierarchyNodeSdcInput<>("C2", "R", 6, 6, List.of(), List.of()),
                        new HierarchyNodeSdcInput<>("C3", "R", 8, 8, List.of(), List.of())
                ),
                5,
                String::compareTo
        );
        assertEquals(Set.of("C1", "C2"), siblingOutcome.suppressedNodeIds());
        assertEquals(16L, siblingOutcome.totals().populationTotalCount());

        // Case 2: Pigeonhole partition guard: R(15) -> C1(2), C2(3), C3(10), k=5 -> 2+3=5 < 2+5-1=6 -> absorbs C3 too!
        HierarchySdcOutcome<String> partitionOutcome = StatsDisclosureControlSupport.suppressHierarchyTreeBottomUp(
                List.of(
                        new HierarchyNodeSdcInput<>("R", null, 0, 15, List.of(), List.of()),
                        new HierarchyNodeSdcInput<>("C1", "R", 2, 2, List.of(), List.of()),
                        new HierarchyNodeSdcInput<>("C2", "R", 3, 3, List.of(), List.of()),
                        new HierarchyNodeSdcInput<>("C3", "R", 10, 10, List.of(), List.of())
                ),
                5,
                String::compareTo
        );
        assertEquals(Set.of("C1", "C2", "C3"), partitionOutcome.suppressedNodeIds());
        assertFalse(partitionOutcome.suppressedNodeIds().contains("R"));

        // Case 3: Parent ownCount residual leak: P(total=24, own=2 < 5) -> C1(10), C2(12) -> suppresses C1 so P-C2=12 hides own+C1.
        HierarchySdcOutcome<String> ownResidualOutcome = StatsDisclosureControlSupport.suppressHierarchyTreeBottomUp(
                List.of(
                        new HierarchyNodeSdcInput<>("P", null, 2, 24, List.of(), List.of()),
                        new HierarchyNodeSdcInput<>("C1", "P", 10, 10, List.of(), List.of()),
                        new HierarchyNodeSdcInput<>("C2", "P", 12, 12, List.of(), List.of())
                ),
                5,
                String::compareTo
        );
        assertEquals(Set.of("C1"), ownResidualOutcome.suppressedNodeIds());
        assertFalse(ownResidualOutcome.suppressedNodeIds().contains("P"));
        assertFalse(ownResidualOutcome.suppressedNodeIds().contains("C2"));
    }

    @Test
    void advancedGroupByWithDistinctLabelUsesSqlGroupByWithoutJvmFallbackOrOverwrite() {
        StatsFieldDescriptor deptDesc = StatsFieldDescriptor.labeledGroupByBucket(
                "department", "department.id", "department.name", Set.of(StatsMetric.COUNT));
        StatsFieldDescriptor codeDesc = StatsFieldDescriptor.labeledGroupByBucket(
                "deptCode", "deptCode", "deptDisplayLabel", Set.of(StatsMetric.COUNT));
        StatsFieldDescriptor roleDesc = StatsFieldDescriptor.categoricalGroupByBucket("role", "role");
        StatsFieldDescriptor amountDesc = StatsFieldDescriptor.numericMeasureField("amount", "amount");

        Specification<AllocationEntity> tenantASpec = (root, q, cb) -> cb.equal(root.get("tenantId"), "TENANT_A");
        GroupByStatsRequest<EmptyFilter> req = new GroupByStatsRequest<>(
                new EmptyFilter(),
                null,
                new StatsMetricRequest(StatsMetric.SUM, "amount", "totalAmount"),
                20,
                StatsBucketOrder.VALUE_DESC,
                List.of(new StatsMetricRequest(StatsMetric.SUM, "amount", "totalAmount")),
                List.of(
                        new StatsDimensionRequest("department", StatsDimensionExtraction.NONE, "department"),
                        new StatsDimensionRequest("role", StatsDimensionExtraction.NONE, "role")
                ),
                null, null, null, null, false, null
        );

        // Pass maxInMemorySampleRows = 2 (< 24 seeded rows!): would throw if JVM fallback were triggered!
        GroupByStatsResponse fkResponse = statsQueryExecutor.executeGroupBy(
                entityManager,
                AllocationEntity.class,
                tenantASpec,
                List.of(
                        new ResolvedStatsDimension(req.dimensions().get(0), deptDesc),
                        new ResolvedStatsDimension(req.dimensions().get(1), roleDesc)
                ),
                List.of(new ResolvedStatsMetric(req.primaryMetric(), amountDesc)),
                req,
                null,
                20,
                100,
                0,
                2
        );
        assertEquals(3, fkResponse.buckets().size());
        Map<String, GroupByBucket> byLabel = fkResponse.buckets().stream()
                .collect(Collectors.toMap(b -> b.labels().get(0) + ":" + b.labels().get(1), b -> b));
        assertTrue(byLabel.containsKey("Engenharia:SENIOR"));
        assertEquals(10L, byLabel.get("Engenharia:SENIOR").count());
        assertEquals(1000.0d, byLabel.get("Engenharia:SENIOR").value().doubleValue(), 0.01d);

        // Denormalized key ("ENG") with one null label and nine "Engenharia" labels: MAX(label) collapses to 1 bucket, count=12 (no overwrite!)
        GroupByStatsRequest<EmptyFilter> denormReq = new GroupByStatsRequest<>(
                new EmptyFilter(),
                null,
                new StatsMetricRequest(StatsMetric.COUNT, null, "count"),
                20,
                StatsBucketOrder.VALUE_DESC,
                List.of(new StatsMetricRequest(StatsMetric.COUNT, null, "count")),
                List.of(new StatsDimensionRequest("deptCode", StatsDimensionExtraction.NONE, "deptCode")),
                null, null, null, null, false, null
        );
        GroupByStatsResponse denormResponse = statsQueryExecutor.executeGroupBy(
                entityManager,
                AllocationEntity.class,
                tenantASpec,
                List.of(new ResolvedStatsDimension(denormReq.dimensions().get(0), codeDesc)),
                List.of(new ResolvedStatsMetric(denormReq.primaryMetric(), null)),
                denormReq,
                null,
                20,
                100,
                0,
                2
        );
        assertEquals(2, denormResponse.buckets().size());
        GroupByBucket engBucket = denormResponse.buckets().stream()
                .filter(b -> "ENG".equals(b.key()))
                .findFirst()
                .orElseThrow();
        assertEquals("Engenharia", engBucket.label());
        assertEquals(12L, engBucket.count());
    }

    @Test
    void hierarchyDimensionsModeExecutesWeightedAvgRollupRlsAndBottomUpSdc() {
        StatsFieldDescriptor regionDesc = StatsFieldDescriptor.categoricalGroupByBucket("region", "region");
        StatsFieldDescriptor deptDesc = StatsFieldDescriptor.labeledGroupByBucket("department", "department.id", "department.name", Set.of(StatsMetric.COUNT));
        StatsFieldDescriptor roleDesc = StatsFieldDescriptor.categoricalGroupByBucket("role", "role");
        StatsFieldDescriptor amountDesc = StatsFieldDescriptor.numericMeasureField("amount", "amount");

        Specification<AllocationEntity> tenantASpec = (root, q, cb) -> cb.equal(root.get("tenantId"), "TENANT_A");
        StatsMetricRequest avgMetric = new StatsMetricRequest(StatsMetric.AVG, "amount", "avgSalary");
        StatsMetricRequest sumMetric = new StatsMetricRequest(StatsMetric.SUM, "amount", "sumSalary");

        HierarchyStatsRequest<EmptyFilter> req = new HierarchyStatsRequest<>(
                new EmptyFilter(),
                HierarchyStatsMode.DIMENSIONS,
                List.of("region", "department", "role"),
                null,
                null,
                null,
                6,
                100,
                avgMetric,
                List.of(avgMetric, sumMetric),
                StatsBucketOrder.VALUE_DESC
        );

        // First without SDC: prove exact weighted AVG rollup & RLS exclusion of TENANT_B
        HierarchyStatsResponse full = statsQueryExecutor.executeHierarchy(
                entityManager,
                AllocationEntity.class,
                tenantASpec,
                List.of(regionDesc, deptDesc, roleDesc),
                null,
                null,
                List.of(new ResolvedStatsMetric(avgMetric, amountDesc), new ResolvedStatsMetric(sumMetric, amountDesc)),
                req,
                6,
                100,
                0,
                1000
        );
        assertEquals(HierarchyStatsMode.DIMENSIONS, full.mode());
        assertTrue(full.nodes().stream().noneMatch(n -> "SECRET_REGION".equals(n.key())));
        HierarchyStatsNode engNode = full.nodes().stream()
                .filter(n -> n.depth() == 1 && "Engenharia".equals(n.label()))
                .findFirst()
                .orElseThrow();
        assertEquals(12L, engNode.count());
        // Exact weighted AVG: (10*100 + 2*50) / 12 = 1100 / 12 = 91.6667 (NOT (100+50)/2 = 75!)
        assertEquals(1100.0d / 12.0d, engNode.value().doubleValue(), 0.01d);
        assertEquals(1100.0d, engNode.values().get("sumSalary").doubleValue(), 0.01d);

        // Now with k=5 SDC: JUNIOR (2) violates k=5 -> sibling SENIOR (10) under Engenharia (12) MUST be suppressed too!
        HierarchyStatsResponse sdcResp = statsQueryExecutor.executeHierarchy(
                entityManager,
                AllocationEntity.class,
                tenantASpec,
                List.of(regionDesc, deptDesc, roleDesc),
                null,
                null,
                List.of(new ResolvedStatsMetric(avgMetric, amountDesc)),
                req,
                6,
                100,
                5,
                1000
        );
        assertEquals(Boolean.TRUE, sdcResp.suppressed());
        assertEquals(2, sdcResp.suppressedBucketCount()); // JUNIOR + SENIOR both suppressed under Engenharia
        assertTrue(sdcResp.nodes().stream().anyMatch(n -> "Engenharia".equals(n.label()) && n.count() == 12L && !n.hasChildren()));
        assertTrue(sdcResp.nodes().stream().noneMatch(n -> "JUNIOR".equals(n.key()) || "SENIOR".equals(n.key())));
    }

    @Test
    void hierarchyAdjacencyModeHandlesCyclesRootKeyAndBottomUpSdc() {
        StatsFieldDescriptor idDesc = StatsFieldDescriptor.labeledGroupByBucket("unitCode", "unitCode", "unitName", Set.of(StatsMetric.COUNT));
        StatsFieldDescriptor parentDesc = StatsFieldDescriptor.categoricalGroupByBucket("parentCode", "parentCode");
        StatsMetricRequest countMetric = new StatsMetricRequest(StatsMetric.COUNT, null, "count");

        HierarchyStatsRequest<EmptyFilter> fullReq = new HierarchyStatsRequest<>(
                new EmptyFilter(),
                HierarchyStatsMode.ADJACENCY,
                null,
                "unitCode",
                "parentCode",
                null,
                6,
                100,
                countMetric,
                List.of(countMetric),
                StatsBucketOrder.VALUE_DESC
        );
        HierarchyStatsResponse full = statsQueryExecutor.executeHierarchy(
                entityManager,
                OrgUnitEntity.class,
                null,
                List.of(),
                idDesc,
                parentDesc,
                List.of(new ResolvedStatsMetric(countMetric, null)),
                fullReq,
                6,
                100,
                5,
                1000
        );
        // Cycle CYC_1 <-> CYC_2 did NOT infinite-loop; ROOT rolled up 6 + (5+2+6) + 7 = 26;
        // Under CHILD_A (own=5, LEAF_A1=2<5, LEAF_A2=6): LEAF_A1 primary-suppressed, LEAF_A2 complementary-suppressed!
        HierarchyStatsNode rootNode = full.nodes().stream().filter(n -> "ROOT".equals(n.id())).findFirst().orElseThrow();
        assertEquals(26L, rootNode.count());
        HierarchyStatsNode childA = full.nodes().stream().filter(n -> "CHILD_A".equals(n.id())).findFirst().orElseThrow();
        assertEquals(13L, childA.count());
        assertFalse(childA.hasChildren());
        assertTrue(full.nodes().stream().noneMatch(n -> "LEAF_A1".equals(n.id()) || "LEAF_A2".equals(n.id())));

        // Scoped to rootKey="CHILD_A" without SDC returns only CHILD_A + LEAF_A1 + LEAF_A2 (3 nodes)
        HierarchyStatsRequest<EmptyFilter> scopedReq = new HierarchyStatsRequest<>(
                new EmptyFilter(),
                HierarchyStatsMode.ADJACENCY,
                null,
                "unitCode",
                "parentCode",
                "CHILD_A",
                6,
                100,
                countMetric,
                List.of(countMetric),
                StatsBucketOrder.VALUE_DESC
        );
        HierarchyStatsResponse scoped = statsQueryExecutor.executeHierarchy(
                entityManager,
                OrgUnitEntity.class,
                null,
                List.of(),
                idDesc,
                parentDesc,
                List.of(new ResolvedStatsMetric(countMetric, null)),
                scopedReq,
                6,
                100,
                0,
                1000
        );
        assertEquals(3, scoped.nodes().size());
        assertEquals(0, scoped.nodes().stream().filter(n -> "CHILD_A".equals(n.id())).findFirst().orElseThrow().depth());
    }

    @Test
    void flowStagesAndPairModesEnforceAcyclicitySelfLoopExclusionRlsAndSdc() {
        StatsFieldDescriptor fromDesc = StatsFieldDescriptor.categoricalGroupByBucket("fromStage", "fromStage");
        StatsFieldDescriptor toDesc = StatsFieldDescriptor.categoricalGroupByBucket("toStage", "toStage");
        StatsMetricRequest countMetric = new StatsMetricRequest(StatsMetric.COUNT, null, "count");

        // PAIR mode with allowCycles=false rejects DRAFT->REVIEW->APPROVED->DRAFT cycle fail-closed
        FlowStatsRequest<EmptyFilter> rejectCycleReq = new FlowStatsRequest<>(
                new EmptyFilter(), FlowStatsMode.PAIR, "fromStage", "toStage", null,
                countMetric, List.of(countMetric), 50, StatsBucketOrder.VALUE_DESC, true, false
        );
        assertThrows(IllegalArgumentException.class, () -> statsQueryExecutor.executeFlow(
                entityManager, TransitionEntity.class, null, fromDesc, toDesc, List.of(),
                List.of(new ResolvedStatsMetric(countMetric, null)), rejectCycleReq, 5, 50, 0, 1000
        ));

        // PAIR mode with allowCycles=true, excludeSelfLoops=true, k=5:
        // Self-loop DRAFT->DRAFT excluded; REVIEW->REJECTED(2) primary-suppressed, APPROVED->DRAFT(5) complementary-suppressed!
        // Remaining edges: DRAFT->REVIEW(7), REVIEW->APPROVED(6) -> acyclic becomes TRUE after suppressing back-edge!
        FlowStatsRequest<EmptyFilter> sdcPairReq = new FlowStatsRequest<>(
                new EmptyFilter(), FlowStatsMode.PAIR, "fromStage", "toStage", null,
                countMetric, List.of(countMetric), 50, StatsBucketOrder.VALUE_DESC, true, true
        );
        FlowStatsResponse pairResp = statsQueryExecutor.executeFlow(
                entityManager, TransitionEntity.class, null, fromDesc, toDesc, List.of(),
                List.of(new ResolvedStatsMetric(countMetric, null)), sdcPairReq, 5, 50, 5, 1000
        );
        assertEquals(Boolean.TRUE, pairResp.suppressed());
        assertEquals(2, pairResp.suppressedBucketCount());
        assertEquals(2, pairResp.links().size());
        assertTrue(pairResp.nodes().stream().noneMatch(n -> "REJECTED".equals(n.id())));

        // STAGES mode 3-stage DAG on AllocationEntity via service (with RLS excluding TENANT_B!)
        FlowStatsResponse stagesResp = allocationService.flowStats(new FlowStatsRequest<>(
                new EmptyFilter(), FlowStatsMode.STAGES, null, null,
                List.of("region", "department", "status"),
                new StatsMetricRequest(StatsMetric.COUNT, null, "count"),
                null, 50, StatsBucketOrder.VALUE_DESC, true, false
        ));
        assertEquals(FlowStatsMode.STAGES, stagesResp.mode());
        assertTrue(stagesResp.acyclic());
        assertTrue(stagesResp.nodes().stream().noneMatch(n -> "SECRET_REGION".equals(n.key())));
        assertFalse(stagesResp.links().isEmpty());
        assertTrue(stagesResp.links().stream().anyMatch(l -> "Engenharia".equals(l.targetLabel()) || "Engenharia".equals(l.sourceLabel())));
    }

    @Test
    void capabilitiesExposePerCallerFilteredVerifiedRecipesKpiHintPreferredChartTypeAndVisualizers() {
        // 1. Verify @VerifiedAnalyticalRecipe with @AnalyticalRecipeKpiHint & preferredChartType
        VerifiedAnalyticalRecipeResolver resolver = new VerifiedAnalyticalRecipeResolver(null, objectMapper, null, List.of());
        List<ResolvedVerifiedAnalyticalRecipe> resolved = resolver.resolveByController(
                AllocationTestController.class, allocationController);
        assertEquals(2, resolved.size());
        ResolvedVerifiedAnalyticalRecipe activeRecipe = resolved.stream()
                .filter(r -> "allocations-by-department".equals(r.id()))
                .findFirst()
                .orElseThrow();
        assertEquals("sunburst", activeRecipe.preferredChartType());
        assertNotNull(activeRecipe.kpiHint());
        assertEquals("higher-is-better", activeRecipe.kpiHint().polarity());
        assertEquals(new BigDecimal("100.0"), activeRecipe.kpiHint().referenceTarget());
        assertEquals(1, activeRecipe.kpiHint().suggestedThresholds().size());
        assertEquals(new BigDecimal("80.0"), activeRecipe.kpiHint().suggestedThresholds().get(0).get("max"));

        Map<String, Object> metadataMap = activeRecipe.toMetadataMap();
        assertEquals("sunburst", metadataMap.get("preferredChartType"));
        assertTrue(metadataMap.containsKey("kpiHint"));

        // 2. Verify DefaultCapabilityService publishes verifiedRecipes in /capabilities AND filters per caller without cache pollution!
        CanonicalCapabilityResolver canonicalResolver = mock(CanonicalCapabilityResolver.class);
        OpenApiDocumentService docService = mock(OpenApiDocumentService.class);
        when(docService.resolveGroupFromPath(anyString())).thenReturn("workforce");
        when(docService.withSchemaCacheReadLock(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(inv -> ((java.util.function.Supplier<?>) inv.getArgument(0)).get());
        when(canonicalResolver.resolve("/api/workforce/allocations")).thenReturn(Map.of(
                "statsGroupBy", true,
                "statsHierarchy", true,
                "statsFlow", true
        ));
        when(canonicalResolver.resolveOperations("/api/workforce/allocations")).thenReturn(Map.of(
                "statsGroupBy", new CapabilityOperation("statsGroupBy", true, "COLLECTION", "POST", "stats-group-by", AvailabilityDecision.allowAll()),
                "statsHierarchy", new CapabilityOperation("statsHierarchy", true, "COLLECTION", "POST", "stats-hierarchy", AvailabilityDecision.allowAll()),
                "statsFlow", new CapabilityOperation("statsFlow", true, "COLLECTION", "POST", "stats-flow", AvailabilityDecision.allowAll())
        ));

        ResourceStructuralCapabilityResolver structuralResolver = new ResourceStructuralCapabilityResolver() {
            @Override
            public ResourceStructuralCapabilities resolve(String resourcePath) {
                return allocationService.getStructuralCapabilities();
            }

            @Override
            public Optional<AbstractResourceQueryController<?, ?, ?>> resolveController(String resourcePath) {
                return Optional.of(allocationController);
            }
        };

        AtomicBoolean callerMaySeeSalaryRecipe = new AtomicBoolean(true);
        VerifiedAnalyticalRecipeAuthorizationFilter authzFilter = (ctrl, key, path, recipes) ->
                recipes.stream()
                        .filter(r -> callerMaySeeSalaryRecipe.get() || !"salary-by-role".equals(r.id()))
                        .toList();

        org.praxisplatform.uischema.surface.SurfaceCatalogService surfaceCatalogService =
                mock(org.praxisplatform.uischema.surface.SurfaceCatalogService.class);
        when(surfaceCatalogService.findByResourceKey(anyString())).thenReturn(
                new org.praxisplatform.uischema.surface.SurfaceCatalogResponse(
                        "workforce.allocations", "/api/workforce/allocations", "workforce", null, List.of()));
        org.praxisplatform.uischema.action.ActionCatalogService actionCatalogService =
                mock(org.praxisplatform.uischema.action.ActionCatalogService.class);
        org.praxisplatform.uischema.action.ActionCatalogResponse emptyActions =
                new org.praxisplatform.uischema.action.ActionCatalogResponse(
                        "workforce.allocations", "/api/workforce/allocations", "workforce", null, List.of());
        when(actionCatalogService.findByResourceKey(anyString())).thenReturn(emptyActions);
        when(actionCatalogService.findCollectionActions(anyString())).thenReturn(emptyActions);

        DefaultCapabilityService capService = new DefaultCapabilityService(
                canonicalResolver, surfaceCatalogService, actionCatalogService, docService, null, null,
                structuralResolver, () -> null, () -> null, () -> authzFilter
        );

        CapabilitySnapshot privilegedSnap = capService.collectionCapabilities(
                "workforce.allocations", "/api/workforce/allocations", false, null,
                allocationService.getStatsFieldRegistry(), allocationService.getStatsSupportConfig());
        assertTrue(privilegedSnap.stats().hierarchy());
        assertTrue(privilegedSnap.stats().flow());
        assertEquals(2, privilegedSnap.stats().verifiedRecipes().size());

        // Second caller is denied salary recipe -> must NOT inherit cached recipes from first caller!
        callerMaySeeSalaryRecipe.set(false);
        CapabilitySnapshot restrictedSnap = capService.collectionCapabilities(
                "workforce.allocations", "/api/workforce/allocations", false, null,
                allocationService.getStatsFieldRegistry(), allocationService.getStatsSupportConfig());
        assertEquals(1, restrictedSnap.stats().verifiedRecipes().size());
        assertEquals("allocations-by-department", restrictedSnap.stats().verifiedRecipes().get(0).get("id"));

        // 3. Verify @AnalyticsProjection(preferredChartType) in UiAnalyticsAnnotationMapper
        UiAnalytics uiAnalytics = AllocationTestController.class.getAnnotation(UiAnalytics.class);
        Map<String, Object> mappedAnalytics = new UiAnalyticsAnnotationMapper()
                .toXUiAnalytics(uiAnalytics, "/api/workforce/allocations/stats/flow");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> projections = (List<Map<String, Object>>) mappedAnalytics.get("projections");
        assertEquals(1, projections.size());
        @SuppressWarnings("unchecked")
        Map<String, Object> hints = (Map<String, Object>) projections.get(0).get("presentationHints");
        assertEquals("sankey", hints.get("preferredChartType"));
        @SuppressWarnings("unchecked")
        Map<String, Object> source = (Map<String, Object>) projections.get(0).get("source");
        assertEquals("/api/workforce/allocations", source.get("resource"));
        assertEquals("flow", source.get("operation"));

        // 4. Verify @ResourceTimelineLanes and @ResourceRelationshipGraph serialization & SemanticMetadataReviewer
        ModelConverters converters = new ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(objectMapper));
        Schema<?> validSchema = converters.resolveAsResolvedSchema(
                new AnnotatedType(ValidVisualizerDto.class).resolveAsRef(false)).schema;
        @SuppressWarnings("unchecked")
        Map<String, Object> xUi = (Map<String, Object>) validSchema.getExtensions().get("x-ui");
        assertNotNull(xUi.get("timelineLanes"));
        assertNotNull(xUi.get("relationshipGraph"));

        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();
        List<SemanticMetadataReviewIssue> validIssues = reviewer.review(ValidVisualizerDto.class).issues().stream()
                .filter(i -> i.code().startsWith("resource-visualizer-"))
                .toList();
        assertTrue(validIssues.isEmpty(), "Expected 0 visualizer issues on ValidVisualizerDto, got: " + validIssues);

        List<SemanticMetadataReviewIssue> invalidIssues = reviewer.review(InvalidVisualizerDto.class).issues().stream()
                .filter(i -> i.code().startsWith("resource-visualizer-"))
                .toList();
        assertTrue(invalidIssues.stream().anyMatch(i -> "resource-visualizer-field-unknown".equals(i.code())));
        assertTrue(invalidIssues.stream().anyMatch(i -> "resource-visualizer-enum-invalid".equals(i.code())));

        // 5. Verify PraxisMetadataRequestMatchers includes /stats/hierarchy and /stats/flow
        List<String> patterns = Arrays.asList(PraxisMetadataRequestMatchers.readOnlyPostPatterns());
        assertTrue(patterns.contains("/api/*/*/stats/hierarchy"));
        assertTrue(patterns.contains("/api/*/*/stats/flow"));
    }

    @Test
    void multiStageFlowBlocksCrossStageSingletonReconstructionAndPigeonholeTotalsLeak() {
        // Reproduce exact P0-1 adversarial dataset on AllocationEntity under TENANT_FLOW_SDC (k = 5):
        // C1 -> S1 -> APPROVED (10), C1 -> S1 -> REJECTED (1)
        // C2 -> S2 -> APPROVED (10), C2 -> S2 -> REJECTED (3)
        // C3 -> S3 -> APPROVED (6),  C3 -> S3 -> REJECTED (3)
        DepartmentEntity dDummy = departmentRepository.findAll().get(0);
        for (int i = 0; i < 10; i++) {
            allocationRepository.save(new AllocationEntity(null, "TENANT_FLOW_SDC", "C1", dDummy, "S1", "S1", "APPROVED", "OK", BigDecimal.TEN));
        }
        allocationRepository.save(new AllocationEntity(null, "TENANT_FLOW_SDC", "C1", dDummy, "S1", "S1", "REJECTED", "NOK", BigDecimal.TEN));
        for (int i = 0; i < 10; i++) {
            allocationRepository.save(new AllocationEntity(null, "TENANT_FLOW_SDC", "C2", dDummy, "S2", "S2", "APPROVED", "OK", BigDecimal.TEN));
        }
        for (int i = 0; i < 3; i++) {
            allocationRepository.save(new AllocationEntity(null, "TENANT_FLOW_SDC", "C2", dDummy, "S2", "S2", "REJECTED", "NOK", BigDecimal.TEN));
        }
        for (int i = 0; i < 6; i++) {
            allocationRepository.save(new AllocationEntity(null, "TENANT_FLOW_SDC", "C3", dDummy, "S3", "S3", "APPROVED", "OK", BigDecimal.TEN));
        }
        for (int i = 0; i < 3; i++) {
            allocationRepository.save(new AllocationEntity(null, "TENANT_FLOW_SDC", "C3", dDummy, "S3", "S3", "REJECTED", "NOK", BigDecimal.TEN));
        }
        allocationRepository.flush();

        StatsFieldDescriptor stage0 = StatsFieldDescriptor.categoricalGroupByBucket("region", "region");
        StatsFieldDescriptor stage1 = StatsFieldDescriptor.categoricalGroupByBucket("deptCode", "deptCode");
        StatsFieldDescriptor stage2 = StatsFieldDescriptor.categoricalGroupByBucket("role", "role");
        StatsMetricRequest countMetric = new StatsMetricRequest(StatsMetric.COUNT, null, "count");
        Specification<AllocationEntity> tenantSpec = (root, q, cb) -> cb.equal(root.get("tenantId"), "TENANT_FLOW_SDC");

        FlowStatsResponse resp = statsQueryExecutor.executeFlow(
                entityManager,
                AllocationEntity.class,
                tenantSpec,
                null,
                null,
                List.of(stage0, stage1, stage2),
                List.of(new ResolvedStatsMetric(countMetric, null)),
                new FlowStatsRequest<>(
                        new EmptyFilter(), FlowStatsMode.STAGES, null, null,
                        List.of("region", "deptCode", "role"),
                        countMetric, List.of(countMetric), 50, StatsBucketOrder.VALUE_DESC, true, false
                ),
                5, 50, 5, 1000
        );

        assertEquals(Boolean.TRUE, resp.suppressed());
        // None of S1/S2/S3 may expose APPROVED visibly while REJECTED is suppressed (which would let totalIn - totalOut leak 1/3/3)!
        assertTrue(
                resp.links().stream().noneMatch(l -> Integer.valueOf(1).equals(l.stageIndex())),
                "Stage 1->2 links must be suppressed to block totalIn - totalOut singleton reconstruction, got: " + resp.links()
        );
        for (FlowStatsNode node : resp.nodes()) {
            if (Integer.valueOf(1).equals(node.stageIndex())) {
                double diff = Math.abs((node.totalIn() == null ? 0d : node.totalIn().doubleValue())
                        - (node.totalOut() == null ? 0d : node.totalOut().doubleValue()));
                assertTrue(diff == 0d || diff >= 6d,
                        "Intermediate node " + node.id() + " must never expose a < 6 residual difference, got diff=" + diff);
            }
        }

        // Reproduce P0-1 part 2 (pigeonhole populationTotalCount bypass): 2 suppressed edges of 2 and 3 (total = 5 < 2 + 5 - 1 = 6)
        for (int i = 0; i < 2; i++) {
            allocationRepository.save(new AllocationEntity(null, "TENANT_FLOW_PIGEON", "P1", dDummy, "Q1", "Q1", "R1", "OK", BigDecimal.TEN));
        }
        for (int i = 0; i < 3; i++) {
            allocationRepository.save(new AllocationEntity(null, "TENANT_FLOW_PIGEON", "P2", dDummy, "Q2", "Q2", "R2", "OK", BigDecimal.TEN));
        }
        allocationRepository.flush();

        Specification<AllocationEntity> pigeonSpec = (root, q, cb) -> cb.equal(root.get("tenantId"), "TENANT_FLOW_PIGEON");
        FlowStatsResponse pigeonResp = statsQueryExecutor.executeFlow(
                entityManager,
                AllocationEntity.class,
                pigeonSpec,
                null,
                null,
                List.of(stage0, stage1, stage2),
                List.of(new ResolvedStatsMetric(countMetric, null)),
                new FlowStatsRequest<>(
                        new EmptyFilter(), FlowStatsMode.STAGES, null, null,
                        List.of("region", "deptCode", "role"),
                        countMetric, List.of(countMetric), 50, StatsBucketOrder.VALUE_DESC, true, false
                ),
                5, 50, 5, 1000
        );
        assertEquals(Boolean.TRUE, pigeonResp.suppressed());
        assertNull(pigeonResp.populationTotalCount(), "populationTotalCount must be null when stage fails pigeonhole (5 < 2+5-1)");
        assertNull(pigeonResp.suppressedBucketCount(), "suppressedBucketCount must be null when pigeonhole fails");
        assertTrue(pigeonResp.links().isEmpty());

        // P2-1: Collapsed parent with count=5 and 4 children (1,1,1,2) hides suppressedBucketCount (5 < 4 + 5 - 1 = 8)
        StatsDisclosureControlSupport.HierarchySdcOutcome<String> pigeonHierarchy =
                StatsDisclosureControlSupport.suppressHierarchyTreeBottomUp(
                        List.of(
                                new StatsDisclosureControlSupport.HierarchyNodeSdcInput<>("P", null, 0L, 5L, List.of(), List.of()),
                                new StatsDisclosureControlSupport.HierarchyNodeSdcInput<>("C1", "P", 1L, 1L, List.of(), List.of()),
                                new StatsDisclosureControlSupport.HierarchyNodeSdcInput<>("C2", "P", 1L, 1L, List.of(), List.of()),
                                new StatsDisclosureControlSupport.HierarchyNodeSdcInput<>("C3", "P", 1L, 1L, List.of(), List.of()),
                                new StatsDisclosureControlSupport.HierarchyNodeSdcInput<>("C4", "P", 2L, 2L, List.of(), List.of())
                        ),
                        5,
                        String::compareTo
                );
        assertTrue(pigeonHierarchy.hideSuppressedCount());
        assertFalse(pigeonHierarchy.suppressedNodeIds().contains("P"));

        // P2-3: StatsProperties enforces 500 ceiling and StatsCapability.from requires >= 2 groupBy-eligible fields
        StatsProperties capped = new StatsProperties(
                true, 20, 100, StatsSupportMode.AUTO, 1000, 366, 2, 500, 366, 0, 100_000, 156, 120,
                6, 9999, 5, 9999
        );
        assertEquals(StatsProperties.MAX_HIERARCHY_NODES_CEILING, capped.maxHierarchyNodes());
        assertEquals(StatsProperties.MAX_FLOW_LINKS_CEILING, capped.maxFlowLinks());

        StatsSupportConfig allAuto = new StatsSupportConfig(
                StatsSupportMode.AUTO, StatsSupportMode.AUTO, StatsSupportMode.AUTO, StatsSupportMode.AUTO,
                StatsSupportMode.AUTO, StatsSupportMode.AUTO, StatsSupportMode.AUTO, StatsSupportMode.AUTO,
                StatsSupportMode.AUTO, StatsSupportMode.AUTO
        );
        StatsFieldRegistry singleFieldRegistry = StatsFieldRegistry.builder()
                .add(StatsFieldDescriptor.categoricalGroupByBucket("onlyOne", "onlyOne"))
                .build();
        StatsCapability singleCap = StatsCapability.from(singleFieldRegistry, allAuto);
        assertFalse(singleCap.hierarchy());
        assertFalse(singleCap.flow());

        StatsFieldRegistry twoFieldRegistry = StatsFieldRegistry.builder()
                .add(StatsFieldDescriptor.categoricalGroupByBucket("first", "first"))
                .add(StatsFieldDescriptor.categoricalGroupByBucket("second", "second"))
                .build();
        StatsCapability twoCap = StatsCapability.from(twoFieldRegistry, allAuto);
        assertTrue(twoCap.hierarchy());
        assertTrue(twoCap.flow());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = {DepartmentEntity.class, AllocationEntity.class, OrgUnitEntity.class, TransitionEntity.class})
    @EnableJpaRepositories(basePackageClasses = AllocationRepository.class, considerNestedRepositories = true)
    @Import({AllocationReadOnlyService.class, AllocationMapper.class, AllocationTestController.class})
    static class TestApplication {
        @Bean
        @ConditionalOnMissingBean
        StatsQueryExecutor statsQueryExecutor() {
            return new JpaStatsQueryExecutor();
        }
    }

    @Entity
    @Table(name = "m22_departments")
    static class DepartmentEntity {
        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        Long id;
        @Column(nullable = false)
        String name;

        DepartmentEntity() {}
        DepartmentEntity(Long id, String name) { this.id = id; this.name = name; }
    }

    @Entity
    @Table(name = "m22_allocations")
    static class AllocationEntity {
        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        Long id;
        String tenantId;
        String region;
        @ManyToOne(fetch = FetchType.LAZY)
        @JoinColumn(name = "department_id")
        DepartmentEntity department;
        String deptCode;
        String deptDisplayLabel;
        String role;
        String status;
        BigDecimal amount;

        AllocationEntity() {}
        AllocationEntity(Long id, String tenantId, String region, DepartmentEntity department,
                         String deptCode, String deptDisplayLabel, String role, String status, BigDecimal amount) {
            this.id = id;
            this.tenantId = tenantId;
            this.region = region;
            this.department = department;
            this.deptCode = deptCode;
            this.deptDisplayLabel = deptDisplayLabel;
            this.role = role;
            this.status = status;
            this.amount = amount;
        }
    }

    @Entity
    @Table(name = "m22_org_units")
    static class OrgUnitEntity {
        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        Long id;
        String unitCode;
        String parentCode;
        String unitName;
        BigDecimal headcountWeight;

        OrgUnitEntity() {}
        OrgUnitEntity(Long id, String unitCode, String parentCode, String unitName, BigDecimal headcountWeight) {
            this.id = id;
            this.unitCode = unitCode;
            this.parentCode = parentCode;
            this.unitName = unitName;
            this.headcountWeight = headcountWeight;
        }
    }

    @Entity
    @Table(name = "m22_transitions")
    static class TransitionEntity {
        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        Long id;
        String fromStage;
        String toStage;
        BigDecimal volume;

        TransitionEntity() {}
        TransitionEntity(Long id, String fromStage, String toStage, BigDecimal volume) {
            this.id = id;
            this.fromStage = fromStage;
            this.toStage = toStage;
            this.volume = volume;
        }
    }

    interface DepartmentRepository extends BaseCrudRepository<DepartmentEntity, Long> {}
    interface AllocationRepository extends BaseCrudRepository<AllocationEntity, Long> {}
    interface OrgUnitRepository extends BaseCrudRepository<OrgUnitEntity, Long> {}
    interface TransitionRepository extends BaseCrudRepository<TransitionEntity, Long> {}

    static class EmptyFilter implements GenericFilterDTO {}

    static class AllocationDto {
        Long id;
        String region;
        String department;
        String role;
        String status;
        BigDecimal amount;
    }

    @Component
    static class AllocationMapper implements ResourceMapper<AllocationEntity, AllocationDto, AllocationDto, AllocationDto, Long> {
        @Override
        public AllocationDto toResponse(AllocationEntity entity) {
            AllocationDto dto = new AllocationDto();
            dto.id = entity.id;
            dto.region = entity.region;
            dto.role = entity.role;
            dto.status = entity.status;
            dto.amount = entity.amount;
            return dto;
        }
        @Override public AllocationEntity newEntity(AllocationDto dto) { return new AllocationEntity(); }
        @Override public void applyUpdate(AllocationEntity entity, AllocationDto dto) {}
        @Override public Long extractId(AllocationEntity entity) { return entity.id; }
    }

    @Service
    static class AllocationReadOnlyService extends AbstractReadOnlyResourceService<AllocationEntity, AllocationDto, Long, EmptyFilter> {
        private final AllocationMapper mapper;

        AllocationReadOnlyService(AllocationRepository repo, AllocationMapper mapper) {
            super(repo, AllocationEntity.class);
            this.mapper = mapper;
        }

        @Override
        protected ResourceMapper<AllocationEntity, AllocationDto, Void, Void, Long> getResourceMapper() {
            return new ResourceMapper<>() {
                @Override public AllocationDto toResponse(AllocationEntity entity) { return mapper.toResponse(entity); }
                @Override public AllocationEntity newEntity(Void dto) { throw new UnsupportedOperationException(); }
                @Override public void applyUpdate(AllocationEntity entity, Void dto) { throw new UnsupportedOperationException(); }
                @Override public Long extractId(AllocationEntity entity) { return entity.id; }
            };
        }

        @Override
        protected org.praxisplatform.uischema.service.base.ResourceFilterAccessScope<AllocationEntity> resolveResourceFilterAccessScope() {
            return org.praxisplatform.uischema.service.base.ResourceFilterAccessScope.restricted(
                    (root, q, cb) -> cb.equal(root.get("tenantId"), "TENANT_A")
            );
        }

        @Override
        public StatsSupportConfig getStatsSupportConfig() {
            return StatsSupportConfig.builder()
                    .hierarchy(StatsSupportMode.AUTO)
                    .flow(StatsSupportMode.AUTO)
                    .build();
        }

        @Override
        public StatsFieldRegistry getStatsFieldRegistry() {
            return StatsFieldRegistry.builder()
                    .categoricalGroupByBucket("region", "region")
                    .labeledGroupByBucket("department", "department.id", "department.name", Set.of(StatsMetric.COUNT))
                    .categoricalGroupByBucket("role", "role")
                    .categoricalGroupByBucket("status", "status")
                    .numericMeasureField("amount", "amount")
                    .build();
        }
    }

    @ApiResource(value = "/api/workforce/allocations", resourceKey = "workforce.allocations")
    @UiAnalytics(projections = {
            @AnalyticsProjection(
                    id = "allocation-stage-flow",
                    intent = AnalyticsIntent.FLOW,
                    sourceOperation = AnalyticsOperation.FLOW,
                    primaryDimension = @AnalyticsDimensionBinding(field = "region"),
                    secondaryDimension = @AnalyticsDimensionBinding(field = "status"),
                    primaryMetrics = { @AnalyticsMetricBinding(field = "id", aggregation = "count") },
                    preferredFamilies = { AnalyticsPresentationFamily.CHART },
                    preferredChartType = "sankey"
            )
    })
    @VerifiedAnalyticalRecipe(
            id = "allocations-by-department",
            title = "Alocacoes por Departamento",
            operation = AnalyticsOperation.GROUP_BY,
            field = "department",
            metric = StatsMetric.COUNT,
            preferredChartType = "sunburst",
            kpiHint = @AnalyticalRecipeKpiHint(
                    polarity = "higher-is-better",
                    unitSingular = "alocacao",
                    unitPlural = "alocacoes",
                    suggestedDerivationKind = "scalar",
                    suggestedVisualizationKind = "bullet",
                    referenceTarget = "100.0",
                    suggestedThresholds = {
                            @AnalyticalRecipeKpiThreshold(min = "0.0", max = "80.0", tone = "success", label = "Meta")
                    }
            )
    )
    @VerifiedAnalyticalRecipe(
            id = "salary-by-role",
            title = "Massa Salarial por Cargo",
            operation = AnalyticsOperation.GROUP_BY,
            field = "role",
            metric = StatsMetric.SUM,
            metricField = "amount"
    )
    @Component
    static class AllocationTestController extends AbstractResourceQueryController<AllocationDto, Long, EmptyFilter> {
        private final AllocationReadOnlyService service;
        AllocationTestController(AllocationReadOnlyService service) { this.service = service; }
        @Override protected BaseResourceQueryService<AllocationDto, Long, EmptyFilter> getService() { return service; }
        @Override protected Long getResponseId(AllocationDto dto) { return dto.id; }
    }

    @ResourceTimelineLanes(
            title = "Raias de Vigencia",
            laneKeyField = "laneKey",
            laneLabelField = "laneLabel",
            startDateField = "startDate",
            endDateField = "endDate",
            openEndedPolicy = "project-to-reference"
    )
    @ResourceRelationshipGraph(
            title = "Grafo de Relacionamentos",
            nodesPath = "nodes",
            edgesPath = "edges",
            defaultAlgorithm = "layered-dag",
            defaultOrientation = "LR"
    )
    static class ValidVisualizerDto {
        @UISchema(label = "Raia", type = FieldDataType.TEXT, controlType = FieldControlType.INPUT)
        public String laneKey;
        @UISchema(label = "Rotulo", type = FieldDataType.TEXT, controlType = FieldControlType.INPUT)
        public String laneLabel;
        @UISchema(label = "Inicio", type = FieldDataType.DATE, controlType = FieldControlType.DATE_PICKER)
        public LocalDate startDate;
        @UISchema(label = "Fim", type = FieldDataType.DATE, controlType = FieldControlType.DATE_PICKER)
        public LocalDate endDate;
        public List<Map<String, Object>> nodes;
        public List<Map<String, Object>> edges;
    }

    @ResourceTimelineLanes(
            laneKeyField = "missingField",
            openEndedPolicy = "invalid-policy"
    )
    @ResourceRelationshipGraph(
            nodesPath = "missingNodes",
            defaultAlgorithm = "invalid-algo",
            defaultOrientation = "DIAG"
    )
    static class InvalidVisualizerDto {
        public String id;
    }
}
