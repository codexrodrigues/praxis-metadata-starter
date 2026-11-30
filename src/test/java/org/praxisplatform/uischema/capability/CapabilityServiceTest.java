package org.praxisplatform.uischema.capability;

import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.action.ActionCatalogItem;
import org.praxisplatform.uischema.action.ActionCatalogNotFoundException;
import org.praxisplatform.uischema.action.ActionCatalogResponse;
import org.praxisplatform.uischema.action.ActionCatalogService;
import org.praxisplatform.uischema.action.ActionScope;
import org.praxisplatform.uischema.exporting.CollectionExportCapability;
import org.praxisplatform.uischema.exporting.CollectionExportFormat;
import org.praxisplatform.uischema.exporting.CollectionExportScope;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.stats.StatsFieldCapability;
import org.praxisplatform.uischema.stats.StatsFieldRegistry;
import org.praxisplatform.uischema.stats.StatsSupportConfig;
import org.praxisplatform.uischema.stats.StatsSupportMode;
import org.praxisplatform.uischema.surface.SurfaceCatalogItem;
import org.praxisplatform.uischema.surface.SurfaceCatalogNotFoundException;
import org.praxisplatform.uischema.surface.SurfaceCatalogResponse;
import org.praxisplatform.uischema.surface.SurfaceCatalogService;
import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceResponseCardinality;
import org.praxisplatform.uischema.surface.SurfaceScope;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CapabilityServiceTest {

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"true,true,true", "false,true,false",
            "true,false,false", "false,false,false"})
    void snapshotsPreserveDuplicateDraftStructuralDecision(boolean optIn, boolean mapping, boolean expected)
            throws Exception {
        var document = new com.fasterxml.jackson.databind.ObjectMapper().readTree(mapping
                ? "{\"paths\":{\"/employees/{id}/duplicate-draft\":{\"post\":{}}}}"
                : "{\"paths\":{}}");
        OpenApiDocumentService documents = org.mockito.Mockito.mock(
                OpenApiDocumentService.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        org.mockito.Mockito.when(documents.resolveGroupFromPath("/employees")).thenReturn("human-resources");
        org.mockito.Mockito.when(documents.getDocumentForGroup("human-resources")).thenReturn(document);
        ResourceStructuralCapabilityResolver structural = ignored -> new ResourceStructuralCapabilities(
                false, false, false, false, false, false, false, optIn, null, null);
        CapabilityService service = new DefaultCapabilityService(
                new OpenApiCanonicalCapabilityResolver(documents, structural),
                emptySurfaceCatalogService(), emptyActionCatalogService(), documents,
                new NoOpResourceOperationAvailabilityProvider(), new NoOpResourceStateSnapshotProvider(), structural);

        for (CapabilitySnapshot snapshot : List.of(
                service.collectionCapabilities("test.employees", "/employees"),
                service.itemCapabilities("test.employees", "/employees", 1L))) {
            assertEquals(expected, snapshot.canonicalOperations().get("duplicate-draft"));
            CapabilityOperation operation = snapshot.operations().get("duplicate-draft");
            assertEquals(expected, operation.supported());
            assertEquals("ITEM", operation.scope());
            assertEquals(expected ? "POST" : null, operation.preferredMethod());
            assertEquals("duplicate-draft", operation.preferredRel());
        }
    }

    @Test
    void collectionCapabilitiesAggregateCanonicalOperationsAndCollectionScopedDiscoveries() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of("create", true, "update", true)),
                new SurfaceCatalogService(null, null, null) {
                    @Override
                    public SurfaceCatalogResponse findByResourceKey(String resourceKey) {
                        return new SurfaceCatalogResponse(
                                resourceKey,
                                "/employees",
                                "human-resources",
                                null,
                                List.of(
                                        surface("create", SurfaceScope.COLLECTION),
                                        surface("detail", SurfaceScope.ITEM)
                                )
                        );
                    }
                },
                new ActionCatalogService(null, null, null) {
                    @Override
                    public ActionCatalogResponse findCollectionActions(String resourceKey) {
                        return new ActionCatalogResponse(
                                resourceKey,
                                "/employees",
                                "human-resources",
                                null,
                                List.of(
                                        action("bulk-approve", ActionScope.COLLECTION),
                                        action("approve", ActionScope.ITEM)
                                )
                        );
                    }
                },
                new StaticOpenApiDocumentService("human-resources")
        );

        CapabilitySnapshot snapshot = service.collectionCapabilities("human-resources.employees", "/employees");

        assertEquals("human-resources.employees", snapshot.resourceKey());
        assertEquals("/employees", snapshot.resourcePath());
        assertEquals("human-resources", snapshot.group());
        assertEquals(null, snapshot.resourceId());
        assertEquals(Boolean.TRUE, snapshot.canonicalOperations().get("create"));
        assertEquals(Boolean.FALSE, snapshot.canonicalOperations().get("export"));
        assertEquals(Boolean.TRUE, snapshot.operations().get("create").supported());
        assertEquals("COLLECTION", snapshot.operations().get("create").scope());
        assertEquals("POST", snapshot.operations().get("create").preferredMethod());
        assertEquals(List.of("create"), snapshot.surfaces().stream().map(SurfaceCatalogItem::id).toList());
        assertEquals(List.of("bulk-approve"), snapshot.actions().stream().map(ActionCatalogItem::id).toList());
    }

    @Test
    void collectionCapabilitiesExposeExportOnlyWhenServiceSupportIsProvided() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of("filter", true, "export", false)),
                new SurfaceCatalogService(null, null, null) {
                    @Override
                    public SurfaceCatalogResponse findByResourceKey(String resourceKey) {
                        throw SurfaceCatalogNotFoundException.unknownResourceKey(resourceKey);
                    }
                },
                new ActionCatalogService(null, null, null) {
                    @Override
                    public ActionCatalogResponse findCollectionActions(String resourceKey) {
                        throw ActionCatalogNotFoundException.missingCollectionActions(resourceKey);
                    }
                },
                new StaticOpenApiDocumentService("human-resources")
        );

        CapabilitySnapshot unsupported = service.collectionCapabilities("human-resources.employees", "/employees");
        CapabilitySnapshot supported = service.collectionCapabilities("human-resources.employees", "/employees", true);

        assertEquals(Boolean.FALSE, unsupported.canonicalOperations().get("export"));
        assertEquals(Boolean.TRUE, supported.canonicalOperations().get("export"));
        assertFalse(unsupported.operations().get("export").supported());
        assertTrue(supported.operations().get("export").supported());
        assertEquals("POST", supported.operations().get("export").preferredMethod());
    }

    @Test
    void collectionCapabilitiesExposeCollectionExportDetailsWhenProvided() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of("filter", true)),
                new SurfaceCatalogService(null, null, null) {
                    @Override
                    public SurfaceCatalogResponse findByResourceKey(String resourceKey) {
                        throw SurfaceCatalogNotFoundException.unknownResourceKey(resourceKey);
                    }
                },
                new ActionCatalogService(null, null, null) {
                    @Override
                    public ActionCatalogResponse findCollectionActions(String resourceKey) {
                        throw ActionCatalogNotFoundException.missingCollectionActions(resourceKey);
                    }
                },
                new StaticOpenApiDocumentService("human-resources")
        );

        CapabilitySnapshot snapshot = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                true,
                new CollectionExportCapability(
                        List.of(CollectionExportFormat.CSV, CollectionExportFormat.JSON),
                        List.of(CollectionExportScope.SELECTED, CollectionExportScope.FILTERED),
                        Map.of(CollectionExportFormat.CSV.value(), 500, CollectionExportFormat.JSON.value(), 500),
                        false
                )
        );

        CapabilityOperation export = snapshot.operations().get("export");
        assertTrue(snapshot.canonicalOperations().get("export"));
        assertTrue(export.supported());
        assertEquals(List.of(CollectionExportFormat.CSV, CollectionExportFormat.JSON), export.formats());
        assertEquals(List.of(CollectionExportScope.SELECTED, CollectionExportScope.FILTERED), export.scopes());
        assertEquals(500, export.maxRows().get(CollectionExportFormat.CSV.value()));
        assertFalse(export.async());
    }

    @Test
    void collectionCapabilitiesExposeStatsDiscoveryFromRegistry() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of("statsGroupBy", true, "statsTimeSeries", true)),
                emptySurfaceCatalogService(),
                emptyActionCatalogService(),
                new StaticOpenApiDocumentService("human-resources")
        );

        CapabilitySnapshot snapshot = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                false,
                null,
                StatsFieldRegistry.builder()
                        .categoricalGroupByBucket("status", "status")
                        .temporalTimeSeriesField("admissionDate", "admissionDate")
                        .numericHistogramMeasureField("salario", "salario")
                        .build()
        );

        assertEquals(3, snapshot.stats().fields().size());
        StatsFieldCapability status = snapshot.stats().fields().get(0);
        assertEquals("status", status.field());
        assertEquals("Status", status.label());
        assertFalse(status.keyAndLabelDistinct());
        assertEquals(List.of("COUNT"), status.metrics());
        assertEquals(List.of("GROUP_BY", "DISTRIBUTION_TERMS"), status.modes());
        assertTrue(status.groupByEligible());
        assertTrue(status.distributionTermsEligible());
        assertFalse(status.timeSeriesEligible());

        StatsFieldCapability salario = snapshot.stats().fields().get(2);
        assertEquals("salario", salario.field());
        assertEquals(List.of(
                "COUNT",
                "DISTINCT_COUNT",
                "SUM",
                "AVG",
                "MIN",
                "MAX",
                "PERCENTILE_25",
                "MEDIAN",
                "PERCENTILE_75",
                "PERCENTILE_90",
                "PERCENTILE_95"
        ), salario.metrics());
        assertEquals(List.of("DISTRIBUTION_HISTOGRAM", "METRIC_FIELD"), salario.modes());
    }

    @Test
    void collectionCapabilitiesRespectDisabledStatsSupportModes() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of(
                        "statsGroupBy", true,
                        "statsTimeSeries", true,
                        "statsDistribution", true
                )),
                emptySurfaceCatalogService(),
                emptyActionCatalogService(),
                new StaticOpenApiDocumentService("human-resources")
        );

        CapabilitySnapshot snapshot = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                false,
                null,
                StatsFieldRegistry.builder()
                        .categoricalGroupByBucket("status", "status")
                        .temporalTimeSeriesField("admissionDate", "admissionDate")
                        .numericHistogramMeasureField("salario", "salario")
                        .build(),
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED
        );

        assertFalse(snapshot.canonicalOperations().get("statsGroupBy"));
        assertFalse(snapshot.canonicalOperations().get("statsTimeSeries"));
        assertFalse(snapshot.canonicalOperations().get("statsDistribution"));
        assertFalse(snapshot.operations().get("statsGroupBy").supported());
        assertFalse(snapshot.operations().get("statsTimeSeries").supported());
        assertFalse(snapshot.operations().get("statsDistribution").supported());
        assertTrue(snapshot.stats().fields().isEmpty());
    }

    @Test
    void collectionCapabilitiesSupportSimulationAndCounterfactualModesWithoutStatsFields() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of(
                        "statsInference", true,
                        "statsAnomalies", true,
                        "statsSimulation", true,
                        "statsCounterfactual", true
                )),
                emptySurfaceCatalogService(),
                emptyActionCatalogService(),
                new StaticOpenApiDocumentService("human-resources")
        );

        CapabilitySnapshot snapshot = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                false,
                null,
                StatsFieldRegistry.empty(),
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO
        );

        assertFalse(snapshot.canonicalOperations().get("statsInference"));
        assertFalse(snapshot.canonicalOperations().get("statsAnomalies"));
        assertTrue(snapshot.canonicalOperations().get("statsSimulation"));
        assertTrue(snapshot.canonicalOperations().get("statsCounterfactual"));
        assertTrue(snapshot.operations().get("statsSimulation").supported());
        assertTrue(snapshot.operations().get("statsCounterfactual").supported());
        assertFalse(snapshot.stats().inference());
        assertFalse(snapshot.stats().anomalies());
        assertTrue(snapshot.stats().simulation());
        assertTrue(snapshot.stats().counterfactual());
    }

    @Test
    void collectionCapabilitiesPublishTemporalIntervalAndMinBucketCountMetadata() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of(
                        "statsGroupBy", true,
                        "statsTimeSeries", true,
                        "statsDistribution", true
                )),
                emptySurfaceCatalogService(),
                emptyActionCatalogService(),
                new StaticOpenApiDocumentService("human-resources")
        );

        CapabilitySnapshot snapshot = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                false,
                null,
                StatsFieldRegistry.builder()
                        .categoricalGroupByBucket("protectedProfile", "profile", 5)
                        .temporalIntervalTimeSeriesField("activePeriod", "validFrom", "validTo")
                        .build()
        );

        StatsFieldCapability protectedField = snapshot.stats().fields().get(0);
        assertEquals("protectedProfile", protectedField.field());
        assertFalse(protectedField.temporalInterval());
        assertEquals(5, protectedField.minBucketCount());

        StatsFieldCapability intervalField = snapshot.stats().fields().get(1);
        assertEquals("activePeriod", intervalField.field());
        assertTrue(intervalField.temporalInterval());
        assertTrue(intervalField.timeSeriesEligible());
        assertTrue(intervalField.supportedExtractions().isEmpty());
        assertFalse(intervalField.keyAndLabelDistinct());
    }

    @Test
    void collectionCapabilitiesRequireEligibleStatsFieldsBeforeAdvertisingStatsOperations() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of(
                        "statsGroupBy", true,
                        "statsTimeSeries", true,
                        "statsDistribution", true
                )),
                emptySurfaceCatalogService(),
                emptyActionCatalogService(),
                new StaticOpenApiDocumentService("human-resources")
        );

        CapabilitySnapshot snapshot = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                false,
                null,
                StatsFieldRegistry.empty(),
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO
        );

        assertFalse(snapshot.canonicalOperations().get("statsGroupBy"));
        assertFalse(snapshot.canonicalOperations().get("statsTimeSeries"));
        assertFalse(snapshot.canonicalOperations().get("statsDistribution"));
        assertTrue(snapshot.stats().fields().isEmpty());
    }

    @Test
    void collectionCapabilitiesDoNotInferExportSupportFromDetailsWithoutOptIn() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of("filter", true)),
                new SurfaceCatalogService(null, null, null) {
                    @Override
                    public SurfaceCatalogResponse findByResourceKey(String resourceKey) {
                        throw SurfaceCatalogNotFoundException.unknownResourceKey(resourceKey);
                    }
                },
                new ActionCatalogService(null, null, null) {
                    @Override
                    public ActionCatalogResponse findCollectionActions(String resourceKey) {
                        throw ActionCatalogNotFoundException.missingCollectionActions(resourceKey);
                    }
                },
                new StaticOpenApiDocumentService("human-resources")
        );

        CapabilitySnapshot snapshot = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                new CollectionExportCapability(
                        List.of(CollectionExportFormat.CSV, CollectionExportFormat.JSON),
                        List.of(CollectionExportScope.SELECTED, CollectionExportScope.FILTERED),
                        Map.of(CollectionExportFormat.CSV.value(), 500, CollectionExportFormat.JSON.value(), 500),
                        false
                )
        );

        CapabilityOperation export = snapshot.operations().get("export");
        assertFalse(snapshot.canonicalOperations().get("export"));
        assertFalse(export.supported());
        assertEquals(null, export.preferredMethod());
        assertTrue(export.formats().isEmpty());
        assertTrue(export.scopes().isEmpty());
        assertTrue(export.maxRows().isEmpty());
        assertEquals(null, export.async());
    }

    @Test
    void itemCapabilitiesAggregateItemScopedDiscoveriesAndPreserveResourceId() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of("byId", true, "update", true)),
                new SurfaceCatalogService(null, null, null) {
                    @Override
                    public SurfaceCatalogResponse findItemSurfaces(String resourceKey, Object resourceId) {
                        return new SurfaceCatalogResponse(
                                resourceKey,
                                "/employees",
                                "human-resources",
                                resourceId,
                                List.of(surface("detail", SurfaceScope.ITEM), surface("edit", SurfaceScope.ITEM))
                        );
                    }
                },
                new ActionCatalogService(null, null, null) {
                    @Override
                    public ActionCatalogResponse findItemActions(String resourceKey, Object resourceId) {
                        return new ActionCatalogResponse(
                                resourceKey,
                                "/employees",
                                "human-resources",
                                resourceId,
                                List.of(action("approve", ActionScope.ITEM))
                        );
                    }
                },
                new StaticOpenApiDocumentService("human-resources")
        );

        CapabilitySnapshot snapshot = service.itemCapabilities("human-resources.employees", "/employees", 42L);

        assertEquals(42L, snapshot.resourceId());
        assertEquals(List.of("detail", "edit"), snapshot.surfaces().stream().map(SurfaceCatalogItem::id).toList());
        assertEquals(List.of("approve"), snapshot.actions().stream().map(ActionCatalogItem::id).toList());
        assertEquals(Boolean.TRUE, snapshot.canonicalOperations().get("update"));
        assertEquals(Boolean.TRUE, snapshot.operations().get("edit").supported());
        assertEquals("ITEM", snapshot.operations().get("edit").scope());
        assertEquals("GET", snapshot.operations().get("view").preferredMethod());
    }

    @Test
    void capabilitiesReturnEmptyCatalogsWhenSurfacesOrActionsAreNotPublished() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of("all", true)),
                new SurfaceCatalogService(null, null, null) {
                    @Override
                    public SurfaceCatalogResponse findByResourceKey(String resourceKey) {
                        throw SurfaceCatalogNotFoundException.unknownResourceKey(resourceKey);
                    }

                    @Override
                    public SurfaceCatalogResponse findItemSurfaces(String resourceKey, Object resourceId) {
                        throw SurfaceCatalogNotFoundException.missingItemSurfaces(resourceKey);
                    }
                },
                new ActionCatalogService(null, null, null) {
                    @Override
                    public ActionCatalogResponse findCollectionActions(String resourceKey) {
                        throw ActionCatalogNotFoundException.missingCollectionActions(resourceKey);
                    }

                    @Override
                    public ActionCatalogResponse findItemActions(String resourceKey, Object resourceId) {
                        throw ActionCatalogNotFoundException.missingItemActions(resourceKey);
                    }
                },
                new StaticOpenApiDocumentService("human-resources")
        );

        CapabilitySnapshot collection = service.collectionCapabilities("human-resources.payroll-view", "/payroll-view");
        CapabilitySnapshot item = service.itemCapabilities("human-resources.payroll-view", "/payroll-view", 99L);

        assertTrue(collection.surfaces().isEmpty());
        assertTrue(collection.actions().isEmpty());
        assertTrue(collection.operations().containsKey("view"));
        assertTrue(item.surfaces().isEmpty());
        assertTrue(item.actions().isEmpty());
        assertTrue(item.operations().containsKey("delete"));
    }

    @Test
    void repeatedCapabilitySnapshotsRemainDeterministicAcrossCalls() {
        AtomicInteger collectionSurfaceCalls = new AtomicInteger();
        AtomicInteger itemSurfaceCalls = new AtomicInteger();
        AtomicInteger collectionActionCalls = new AtomicInteger();
        AtomicInteger itemActionCalls = new AtomicInteger();

        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of("all", true, "update", true)),
                new SurfaceCatalogService(null, null, null) {
                    @Override
                    public SurfaceCatalogResponse findByResourceKey(String resourceKey) {
                        collectionSurfaceCalls.incrementAndGet();
                        return new SurfaceCatalogResponse(
                                resourceKey,
                                "/employees",
                                "human-resources",
                                null,
                                List.of(surface("create", SurfaceScope.COLLECTION), surface("detail", SurfaceScope.ITEM))
                        );
                    }

                    @Override
                    public SurfaceCatalogResponse findItemSurfaces(String resourceKey, Object resourceId) {
                        itemSurfaceCalls.incrementAndGet();
                        return new SurfaceCatalogResponse(
                                resourceKey,
                                "/employees",
                                "human-resources",
                                resourceId,
                                List.of(surface("detail", SurfaceScope.ITEM), surface("edit", SurfaceScope.ITEM))
                        );
                    }
                },
                new ActionCatalogService(null, null, null) {
                    @Override
                    public ActionCatalogResponse findCollectionActions(String resourceKey) {
                        collectionActionCalls.incrementAndGet();
                        return new ActionCatalogResponse(
                                resourceKey,
                                "/employees",
                                "human-resources",
                                null,
                                List.of(action("bulk-approve", ActionScope.COLLECTION), action("approve", ActionScope.ITEM))
                        );
                    }

                    @Override
                    public ActionCatalogResponse findItemActions(String resourceKey, Object resourceId) {
                        itemActionCalls.incrementAndGet();
                        return new ActionCatalogResponse(
                                resourceKey,
                                "/employees",
                                "human-resources",
                                resourceId,
                                List.of(action("approve", ActionScope.ITEM))
                        );
                    }
                },
                new StaticOpenApiDocumentService("human-resources")
        );

        CapabilitySnapshot firstCollection = service.collectionCapabilities("human-resources.employees", "/employees");
        CapabilitySnapshot secondCollection = service.collectionCapabilities("human-resources.employees", "/employees");
        CapabilitySnapshot firstItem = service.itemCapabilities("human-resources.employees", "/employees", 42L);
        CapabilitySnapshot secondItem = service.itemCapabilities("human-resources.employees", "/employees", 42L);

        assertEquals(firstCollection, secondCollection);
        assertEquals(firstItem, secondItem);
        assertEquals(List.of("create"), firstCollection.surfaces().stream().map(SurfaceCatalogItem::id).toList());
        assertEquals(List.of("bulk-approve"), firstCollection.actions().stream().map(ActionCatalogItem::id).toList());
        assertEquals("POST", firstCollection.operations().get("create").preferredMethod());
        assertEquals(List.of("detail", "edit"), firstItem.surfaces().stream().map(SurfaceCatalogItem::id).toList());
        assertEquals(List.of("approve"), firstItem.actions().stream().map(ActionCatalogItem::id).toList());
        assertEquals("GET", firstItem.operations().get("view").preferredMethod());
        assertEquals(2, collectionSurfaceCalls.get());
        assertEquals(2, itemSurfaceCalls.get());
        assertEquals(2, collectionActionCalls.get());
        assertEquals(2, itemActionCalls.get());
    }

    @Test
    void deleteWorkflowActionDoesNotOverrideCanonicalDeleteOperation() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of("byId", true, "delete", false)),
                new SurfaceCatalogService(null, null, null) {
                    @Override
                    public SurfaceCatalogResponse findItemSurfaces(String resourceKey, Object resourceId) {
                        return new SurfaceCatalogResponse(
                                resourceKey,
                                "/employees",
                                "human-resources",
                                resourceId,
                                List.of(surface("detail", SurfaceScope.ITEM))
                        );
                    }
                },
                new ActionCatalogService(null, null, null) {
                    @Override
                    public ActionCatalogResponse findItemActions(String resourceKey, Object resourceId) {
                        return new ActionCatalogResponse(
                                resourceKey,
                                "/employees",
                                "human-resources",
                                resourceId,
                                List.of(deleteAction("archive"))
                        );
                    }
                },
                new StaticOpenApiDocumentService("human-resources")
        );

        CapabilitySnapshot snapshot = service.itemCapabilities("human-resources.employees", "/employees", 42L);

        assertFalse(snapshot.operations().get("delete").supported());
        assertEquals("ITEM", snapshot.operations().get("delete").scope());
        assertEquals(null, snapshot.operations().get("delete").preferredMethod());
        assertEquals(List.of("archive"), snapshot.actions().stream().map(ActionCatalogItem::id).toList());
    }

    @Test
    void resourceOperationAvailabilityProviderEnrichesCanonicalOperations() {
        List<ResourceOperationAvailabilityContext> evaluated = new ArrayList<>();
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of("create", true, "delete", true)),
                emptySurfaceCatalogService(),
                emptyActionCatalogService(),
                new StaticOpenApiDocumentService("human-resources"),
                context -> {
                    evaluated.add(context);
                    return "delete".equals(context.operationId())
                            ? AvailabilityDecision.deny("legacy-denied", Map.of("source", "test-guard"))
                            : AvailabilityDecision.allowAll();
                },
                (resourceKey, resourceId) -> java.util.Optional.of(ResourceStateSnapshot.of("LOCKED"))
        );

        CapabilitySnapshot snapshot = service.itemCapabilities("human-resources.employees", "/employees", 42L);

        assertFalse(snapshot.operations().get("delete").availability().allowed());
        assertEquals("legacy-denied", snapshot.operations().get("delete").availability().reason());
        assertEquals("test-guard", snapshot.operations().get("delete").availability().metadata().get("source"));
        assertTrue(snapshot.operations().get("edit").availability().allowed());
        ResourceOperationAvailabilityContext deleteContext = evaluated.stream()
                .filter(context -> "delete".equals(context.operationId()))
                .findFirst()
                .orElseThrow();
        assertEquals("DELETE", deleteContext.metadata().get("preferredMethod"));
        assertEquals("delete", deleteContext.metadata().get("preferredRel"));
        assertEquals(true, deleteContext.metadata().get("supported"));
    }

    @Test
    void resourceOperationAvailabilityProviderGovernsQueryAndStatsWithStableIds() {
        List<ResourceOperationAvailabilityContext> evaluated = new ArrayList<>();
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of(
                        "filter", true,
                        "cursor", true,
                        "statsGroupBy", true,
                        "statsTimeSeries", true,
                        "statsComparison", true
                )),
                emptySurfaceCatalogService(),
                emptyActionCatalogService(),
                new StaticOpenApiDocumentService("human-resources"),
                context -> {
                    evaluated.add(context);
                    if ("filter".equals(context.operationId()) || "cursor".equals(context.operationId())) {
                        return AvailabilityDecision.deny("missing-authority", Map.of("policy", "analytics-access"));
                    }
                    return AvailabilityDecision.allow(Map.of("policy", "analytics-access"));
                },
                (resourceKey, resourceId) -> java.util.Optional.empty()
        );

        CapabilitySnapshot snapshot = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                false,
                null,
                StatsFieldRegistry.builder()
                        .categoricalGroupByBucket("status", "status")
                        .temporalTimeSeriesField("admissionDate", "admissionDate")
                        .build(),
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO,
                StatsSupportMode.DISABLED,
                StatsSupportMode.AUTO
        );

        assertFalse(snapshot.operations().get("filter").availability().allowed());
        assertFalse(snapshot.operations().get("cursor").availability().allowed());
        assertTrue(snapshot.operations().get("statsComparison").supported());
        assertTrue(snapshot.operations().get("statsComparison").availability().allowed());
        assertEquals(
                Set.of("filter", "cursor", "statsComparison"),
                evaluated.stream()
                        .filter(context -> List.of("filter", "cursor", "statsComparison").contains(context.operationId()))
                        .map(ResourceOperationAvailabilityContext::operationId)
                        .collect(java.util.stream.Collectors.toSet())
        );
        evaluated.stream()
                .filter(context -> List.of("filter", "cursor", "statsComparison").contains(context.operationId()))
                .forEach(context -> {
                    assertEquals("COLLECTION", context.scope());
                    assertEquals(null, context.resourceId());
                });
    }

    @Test
    void itemSnapshotEvaluatesEachOperationUsingItsOwnScope() {
        List<ResourceOperationAvailabilityContext> evaluated = new ArrayList<>();
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of("byId", true, "update", true, "filter", true)),
                emptySurfaceCatalogService(),
                emptyActionCatalogService(),
                new StaticOpenApiDocumentService("human-resources"),
                context -> {
                    evaluated.add(context);
                    return AvailabilityDecision.allowAll();
                },
                (resourceKey, resourceId) -> java.util.Optional.of(ResourceStateSnapshot.of("ACTIVE"))
        );

        service.itemCapabilities("human-resources.employees", "/employees", 42L);

        ResourceOperationAvailabilityContext filter = evaluated.stream()
                .filter(context -> "filter".equals(context.operationId()))
                .findFirst()
                .orElseThrow();
        ResourceOperationAvailabilityContext edit = evaluated.stream()
                .filter(context -> "edit".equals(context.operationId()))
                .findFirst()
                .orElseThrow();
        assertEquals("COLLECTION", filter.scope());
        assertEquals(null, filter.resourceId());
        assertEquals(null, filter.resourceState());
        assertEquals("ITEM", edit.scope());
        assertEquals(42L, edit.resourceId());
        assertEquals("ACTIVE", edit.resourceState().state());
    }

    @Test
    void resourceOperationAvailabilityProviderErrorsFailClosed() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of("create", true)),
                emptySurfaceCatalogService(),
                emptyActionCatalogService(),
                new StaticOpenApiDocumentService("human-resources"),
                context -> {
                    throw new IllegalStateException("guard unavailable");
                },
                (resourceKey, resourceId) -> java.util.Optional.empty()
        );

        CapabilitySnapshot snapshot = service.collectionCapabilities("human-resources.employees", "/employees");

        assertFalse(snapshot.operations().get("create").availability().allowed());
        assertEquals("availability-provider-error", snapshot.operations().get("create").availability().reason());
        assertEquals("create", snapshot.operations().get("create").availability().metadata().get("operationId"));
    }

    @Test
    void itemCapabilitiesDeduplicatesSharedResourceStateSnapshotProviderAcrossSurfacesActionsAndOperations() {
        AtomicInteger stateCalls = new AtomicInteger();
        ResourceStateSnapshotProvider sharedProvider = (resourceKey, resourceId) -> {
            stateCalls.incrementAndGet();
            return java.util.Optional.of(ResourceStateSnapshot.of("ACTIVE"));
        };
        org.praxisplatform.uischema.surface.SurfaceDefinition surfaceDefinition =
                new org.praxisplatform.uischema.surface.SurfaceDefinition(
                        "detail",
                        "human-resources.employees",
                        "/employees",
                        "human-resources",
                        SurfaceKind.VIEW,
                        SurfaceScope.ITEM,
                        "Detail",
                        "",
                        "detail",
                        "response",
                        SurfaceResponseCardinality.OBJECT,
                        new org.praxisplatform.uischema.openapi.CanonicalOperationRef("human-resources", "getById", "/employees/{id}", "GET"),
                        new org.praxisplatform.uischema.schema.CanonicalSchemaRef("schema-detail", "response", "/schemas/filtered?path=/employees/{id}"),
                        10,
                        List.of(),
                        List.of("ACTIVE"),
                        List.of()
                );
        org.praxisplatform.uischema.action.ActionDefinition actionDefinition =
                new org.praxisplatform.uischema.action.ActionDefinition(
                        "approve",
                        "human-resources.employees",
                        "/employees",
                        "human-resources",
                        ActionScope.ITEM,
                        "Approve",
                        "",
                        new org.praxisplatform.uischema.openapi.CanonicalOperationRef("human-resources", "approveEmployee", "/employees/{id}/actions/approve", "POST"),
                        null,
                        new org.praxisplatform.uischema.schema.CanonicalSchemaRef("schema-approve", "response", "/schemas/filtered?path=/employees/{id}/actions/approve"),
                        10,
                        "ok",
                        List.of(),
                        List.of("ACTIVE"),
                        List.of(),
                        org.praxisplatform.uischema.action.ActionExecutionContract.defaults(ActionScope.ITEM)
                );
        SurfaceCatalogService surfaceCatalogService = new SurfaceCatalogService(
                new org.praxisplatform.uischema.surface.SurfaceDefinitionRegistry() {
                    @Override
                    public List<org.praxisplatform.uischema.surface.SurfaceDefinition> findByResourceKey(String resourceKey) {
                        return List.of(surfaceDefinition);
                    }

                    @Override
                    public List<org.praxisplatform.uischema.surface.SurfaceDefinition> findByGroup(String group) {
                        return List.of(surfaceDefinition);
                    }
                },
                (def, ctx) -> AvailabilityDecision.allowAll(),
                new org.praxisplatform.uischema.surface.DefaultSurfaceAvailabilityContextResolver(sharedProvider)
        );
        ActionCatalogService actionCatalogService = new ActionCatalogService(
                new org.praxisplatform.uischema.action.ActionDefinitionRegistry() {
                    @Override
                    public List<org.praxisplatform.uischema.action.ActionDefinition> findByResourceKey(String resourceKey) {
                        return List.of(actionDefinition);
                    }

                    @Override
                    public List<org.praxisplatform.uischema.action.ActionDefinition> findByGroup(String group) {
                        return List.of(actionDefinition);
                    }
                },
                (def, ctx) -> AvailabilityDecision.allowAll(),
                new org.praxisplatform.uischema.action.DefaultActionAvailabilityContextResolver(sharedProvider)
        );
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of("byId", true, "update", true)),
                surfaceCatalogService,
                actionCatalogService,
                new StaticOpenApiDocumentService("human-resources"),
                context -> AvailabilityDecision.allowAll(),
                sharedProvider
        );

        CapabilitySnapshot snapshot = service.itemCapabilities("human-resources.employees", "/employees", 42L);

        assertEquals(1, stateCalls.get());
        assertEquals(List.of("detail"), snapshot.surfaces().stream().map(SurfaceCatalogItem::id).toList());
        assertEquals(List.of("approve"), snapshot.actions().stream().map(ActionCatalogItem::id).toList());
    }

    private SurfaceCatalogItem surface(String id, SurfaceScope scope) {
        return new SurfaceCatalogItem(
                id,
                "human-resources.employees",
                scope == SurfaceScope.COLLECTION ? SurfaceKind.FORM : SurfaceKind.VIEW,
                scope,
                id,
                "",
                id,
                id,
                scope == SurfaceScope.COLLECTION ? "/employees" : "/employees/{id}",
                scope == SurfaceScope.COLLECTION ? "POST" : "GET",
                "surface-schema-" + id,
                "/schemas/filtered?path=/employees",
                SurfaceResponseCardinality.OBJECT,
                AvailabilityDecision.allowAll(),
                10,
                List.of()
        );
    }

    private ActionCatalogItem action(String id, ActionScope scope) {
        return new ActionCatalogItem(
                id,
                "human-resources.employees",
                scope,
                id,
                "",
                id,
                scope == ActionScope.COLLECTION ? "/employees/actions/" + id : "/employees/{id}/actions/" + id,
                "POST",
                "request-schema-" + id,
                "/schemas/filtered?path=/employees/actions/" + id + "&schemaType=request",
                "response-schema-" + id,
                "/schemas/filtered?path=/employees/actions/" + id + "&schemaType=response",
                List.of(),
                AvailabilityDecision.allowAll(),
                10,
                "ok",
                List.of(),
                org.praxisplatform.uischema.action.ActionExecutionContract.defaults(scope)
        );
    }

    private ActionCatalogItem deleteAction(String id) {
        return new ActionCatalogItem(
                id,
                "human-resources.employees",
                ActionScope.ITEM,
                id,
                "",
                id,
                "/employees/{id}/actions/" + id,
                "DELETE",
                null,
                null,
                null,
                null,
                List.of(),
                AvailabilityDecision.allowAll(),
                10,
                "ok",
                List.of(),
                org.praxisplatform.uischema.action.ActionExecutionContract.defaults(ActionScope.ITEM)
        );
    }

    @Test
    void collectionCapabilitiesRespectInferenceAndAnomalySupportModes() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of(
                        "statsGroupBy", true,
                        "statsInference", true,
                        "statsAnomalies", true
                )),
                emptySurfaceCatalogService(),
                emptyActionCatalogService(),
                new StaticOpenApiDocumentService("human-resources")
        );

        StatsFieldRegistry registry = StatsFieldRegistry.builder()
                .categoricalGroupByBucket("status", "status")
                .numericHistogramMeasureField("salario", "salario")
                .build();

        CapabilitySnapshot disabledSnapshot = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                false,
                null,
                registry,
                StatsSupportMode.AUTO,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED
        );
        assertFalse(disabledSnapshot.canonicalOperations().get("statsInference"));
        assertFalse(disabledSnapshot.canonicalOperations().get("statsAnomalies"));
        assertFalse(disabledSnapshot.operations().get("statsInference").supported());
        assertFalse(disabledSnapshot.operations().get("statsAnomalies").supported());
        assertFalse(disabledSnapshot.stats().inference());
        assertFalse(disabledSnapshot.stats().anomalies());

        CapabilitySnapshot enabledSnapshot = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                false,
                null,
                registry,
                StatsSupportMode.AUTO,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO
        );
        assertTrue(enabledSnapshot.canonicalOperations().get("statsInference"));
        assertTrue(enabledSnapshot.canonicalOperations().get("statsAnomalies"));
        assertTrue(enabledSnapshot.operations().get("statsInference").supported());
        assertTrue(enabledSnapshot.operations().get("statsAnomalies").supported());
        assertTrue(enabledSnapshot.stats().inference());
        assertTrue(enabledSnapshot.stats().anomalies());
        assertEquals(2, enabledSnapshot.stats().fields().size());

        CapabilitySnapshot intelligenceOnlySnapshot = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                false,
                null,
                registry,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.AUTO,
                StatsSupportMode.DISABLED
        );
        assertTrue(intelligenceOnlySnapshot.canonicalOperations().get("statsInference"));
        assertFalse(intelligenceOnlySnapshot.canonicalOperations().get("statsAnomalies"));
        assertTrue(intelligenceOnlySnapshot.stats().inference());
        assertFalse(intelligenceOnlySnapshot.stats().anomalies());
        assertEquals(2, intelligenceOnlySnapshot.stats().fields().size());

        CapabilitySnapshot emptyRegistrySnapshot = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                false,
                null,
                StatsFieldRegistry.empty(),
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO
        );
        assertFalse(emptyRegistrySnapshot.canonicalOperations().get("statsInference"));
        assertFalse(emptyRegistrySnapshot.canonicalOperations().get("statsAnomalies"));
        assertFalse(emptyRegistrySnapshot.operations().get("statsInference").supported());
        assertFalse(emptyRegistrySnapshot.operations().get("statsAnomalies").supported());
        assertFalse(emptyRegistrySnapshot.stats().inference());
        assertFalse(emptyRegistrySnapshot.stats().anomalies());
        assertTrue(emptyRegistrySnapshot.stats().fields().isEmpty());
    }

    @Test
    void statsSupportConfigOverloadsMatchPositionalOverloadsAndPreserveLegacyImplementations() {
        CapabilityService service = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of(
                        "statsGroupBy", true,
                        "statsInference", true,
                        "statsAnomalies", true,
                        "statsSimulation", true,
                        "statsCounterfactual", true
                )),
                emptySurfaceCatalogService(),
                emptyActionCatalogService(),
                new StaticOpenApiDocumentService("human-resources")
        );

        StatsFieldRegistry registry = StatsFieldRegistry.builder()
                .categoricalGroupByBucket("department", "department")
                .numericHistogramMeasureField("salary", "salary")
                .build();

        StatsSupportConfig config = StatsSupportConfig.builder()
                .groupBy(StatsSupportMode.AUTO)
                .timeSeries(StatsSupportMode.DISABLED)
                .distribution(StatsSupportMode.DISABLED)
                .comparison(StatsSupportMode.DISABLED)
                .inference(StatsSupportMode.AUTO)
                .anomaly(StatsSupportMode.AUTO)
                .simulation(StatsSupportMode.AUTO)
                .counterfactual(StatsSupportMode.AUTO)
                .build();

        CapabilitySnapshot positionalCollection = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                false,
                null,
                registry,
                config.groupBy(),
                config.timeSeries(),
                config.distribution(),
                config.comparison(),
                config.inference(),
                config.anomaly(),
                config.simulation(),
                config.counterfactual()
        );
        CapabilitySnapshot structuredCollection = service.collectionCapabilities(
                "human-resources.employees",
                "/employees",
                false,
                null,
                registry,
                config
        );
        assertEquals(positionalCollection, structuredCollection);
        assertTrue(structuredCollection.canonicalOperations().get("statsSimulation"));
        assertTrue(structuredCollection.canonicalOperations().get("statsCounterfactual"));
        assertTrue(structuredCollection.stats().simulation());
        assertTrue(structuredCollection.stats().counterfactual());

        CapabilitySnapshot positionalItem = service.itemCapabilities(
                "human-resources.employees",
                "/employees",
                42L,
                registry,
                config.groupBy(),
                config.timeSeries(),
                config.distribution(),
                config.comparison(),
                config.inference(),
                config.anomaly(),
                config.simulation(),
                config.counterfactual()
        );
        CapabilitySnapshot structuredItem = service.itemCapabilities(
                "human-resources.employees",
                "/employees",
                42L,
                registry,
                config
        );
        assertEquals(positionalItem, structuredItem);

        List<String> invokedLegacy = new ArrayList<>();
        CapabilityService legacyStub = new CapabilityService() {
            @Override
            public CapabilitySnapshot collectionCapabilities(String resourceKey, String resourcePath) {
                throw new AssertionError("Should delegate to 13-arg overload");
            }

            @Override
            public CapabilitySnapshot collectionCapabilities(
                    String resourceKey, String resourcePath, boolean collectionExportSupported,
                    CollectionExportCapability collectionExportCapability, StatsFieldRegistry statsFieldRegistry,
                    StatsSupportMode groupByStatsSupportMode, StatsSupportMode timeSeriesStatsSupportMode,
                    StatsSupportMode distributionStatsSupportMode, StatsSupportMode comparisonStatsSupportMode,
                    StatsSupportMode inferenceStatsSupportMode, StatsSupportMode anomalyStatsSupportMode,
                    StatsSupportMode simulationStatsSupportMode, StatsSupportMode counterfactualStatsSupportMode
            ) {
                invokedLegacy.add("collection:" + simulationStatsSupportMode + ":" + counterfactualStatsSupportMode);
                return positionalCollection;
            }

            @Override
            public CapabilitySnapshot itemCapabilities(String resourceKey, String resourcePath, Object resourceId) {
                throw new AssertionError("Should delegate to 12-arg overload");
            }

            @Override
            public CapabilitySnapshot itemCapabilities(
                    String resourceKey, String resourcePath, Object resourceId, StatsFieldRegistry statsFieldRegistry,
                    StatsSupportMode groupByStatsSupportMode, StatsSupportMode timeSeriesStatsSupportMode,
                    StatsSupportMode distributionStatsSupportMode, StatsSupportMode comparisonStatsSupportMode,
                    StatsSupportMode inferenceStatsSupportMode, StatsSupportMode anomalyStatsSupportMode,
                    StatsSupportMode simulationStatsSupportMode, StatsSupportMode counterfactualStatsSupportMode
            ) {
                invokedLegacy.add("item:" + inferenceStatsSupportMode + ":" + anomalyStatsSupportMode);
                return positionalItem;
            }
        };

        assertEquals(positionalCollection, legacyStub.collectionCapabilities(
                "human-resources.employees", "/employees", false, null, registry, config));
        assertEquals(positionalItem, legacyStub.itemCapabilities(
                "human-resources.employees", "/employees", 42L, registry, config));
        assertEquals(List.of("collection:AUTO:AUTO", "item:AUTO:AUTO"), invokedLegacy);

        // Temporal-interval-only timeSeries descriptor keeps timeSeries enabled while disabling comparison
        CapabilityService canonicalCompService = new DefaultCapabilityService(
                new StaticCanonicalCapabilityResolver(Map.of(
                        "statsGroupBy", true,
                        "statsTimeSeries", true,
                        "statsComparison", true
                )),
                emptySurfaceCatalogService(),
                emptyActionCatalogService(),
                new StaticOpenApiDocumentService("human-resources")
        );
        StatsFieldRegistry intervalOnlyRegistry = StatsFieldRegistry.builder()
                .categoricalGroupByBucket("department", "department")
                .add(new org.praxisplatform.uischema.stats.StatsFieldDescriptor(
                        "employmentInterval", "hireDate", "hireDate",
                        Set.of(org.praxisplatform.uischema.stats.StatsMetric.COUNT),
                        false, true, false, false, false, "terminationDate", null))
                .build();
        CapabilitySnapshot intervalSnapshot = canonicalCompService.collectionCapabilities(
                "human-resources.employees", "/employees", false, null, intervalOnlyRegistry, StatsSupportConfig.defaults());
        assertTrue(intervalSnapshot.canonicalOperations().get("statsGroupBy"));
        assertTrue(intervalSnapshot.canonicalOperations().get("statsTimeSeries"));
        assertFalse(intervalSnapshot.canonicalOperations().get("statsComparison"));
    }

    private SurfaceCatalogService emptySurfaceCatalogService() {
        return new SurfaceCatalogService(null, null, null) {
            @Override
            public SurfaceCatalogResponse findByResourceKey(String resourceKey) {
                throw SurfaceCatalogNotFoundException.unknownResourceKey(resourceKey);
            }

            @Override
            public SurfaceCatalogResponse findItemSurfaces(String resourceKey, Object resourceId) {
                throw SurfaceCatalogNotFoundException.missingItemSurfaces(resourceKey);
            }
        };
    }

    private ActionCatalogService emptyActionCatalogService() {
        return new ActionCatalogService(null, null, null) {
            @Override
            public ActionCatalogResponse findCollectionActions(String resourceKey) {
                throw ActionCatalogNotFoundException.missingCollectionActions(resourceKey);
            }

            @Override
            public ActionCatalogResponse findItemActions(String resourceKey, Object resourceId) {
                throw ActionCatalogNotFoundException.missingItemActions(resourceKey);
            }
        };
    }

    private record StaticOpenApiDocumentService(String group) implements OpenApiDocumentService {

        @Override
        public String resolveGroupFromPath(String path) {
            return group;
        }

        @Override
        public com.fasterxml.jackson.databind.JsonNode getDocumentForGroup(String groupName) {
            return null;
        }

        @Override
        public String getOrComputeSchemaHash(String schemaId, java.util.function.Supplier<com.fasterxml.jackson.databind.JsonNode> payloadSupplier) {
            return "unused";
        }

        @Override
        public void clearCaches() {
        }
    }

    private record StaticCanonicalCapabilityResolver(Map<String, Boolean> capabilities) implements CanonicalCapabilityResolver {

        @Override
        public Map<String, Boolean> resolve(String resourcePath) {
            return capabilities;
        }

        @Override
        public Map<String, Boolean> resolve(com.fasterxml.jackson.databind.JsonNode openApiDocument, String resourcePath) {
            return capabilities;
        }

        @Override
        public Map<String, CapabilityOperation> resolveCrudOperations(String resourcePath) {
            return Map.of(
                    "create", new CapabilityOperation("create", capabilities.getOrDefault("create", false), "COLLECTION", capabilities.getOrDefault("create", false) ? "POST" : null, "create", AvailabilityDecision.allowAll()),
                    "view", new CapabilityOperation("view", capabilities.getOrDefault("byId", false), "ITEM", capabilities.getOrDefault("byId", false) ? "GET" : null, "self", AvailabilityDecision.allowAll()),
                    "edit", new CapabilityOperation("edit", capabilities.getOrDefault("update", false), "ITEM", capabilities.getOrDefault("update", false) ? "PUT" : null, "edit", AvailabilityDecision.allowAll()),
                    "delete", new CapabilityOperation("delete", capabilities.getOrDefault("delete", false), "ITEM", capabilities.getOrDefault("delete", false) ? "DELETE" : null, "delete", AvailabilityDecision.allowAll()),
                    "duplicate-draft", new CapabilityOperation("duplicate-draft", capabilities.getOrDefault("duplicate-draft", false), "ITEM", capabilities.getOrDefault("duplicate-draft", false) ? "POST" : null, "duplicate-draft", AvailabilityDecision.allowAll())
            );
        }

        @Override
        public Map<String, CapabilityOperation> resolveCrudOperations(com.fasterxml.jackson.databind.JsonNode openApiDocument, String resourcePath) {
            return resolveCrudOperations(resourcePath);
        }

        @Override
        public Map<String, CapabilityOperation> resolveOperations(String resourcePath) {
            Map<String, CapabilityOperation> operations = new LinkedHashMap<>(resolveCrudOperations(resourcePath));
            operations.put("byId", operation("byId", "ITEM", "GET", "self"));
            operations.put("update", operation("update", "ITEM", "PUT", "update"));
            operations.put("all", operation("all", "COLLECTION", "GET", "all"));
            operations.put("filter", operation("filter", "COLLECTION", "POST", "filter"));
            operations.put("cursor", operation("cursor", "COLLECTION", "POST", "filter-cursor"));
            operations.put("options", operation("options", "COLLECTION", "POST", "options"));
            operations.put("optionSources", operation("optionSources", "COLLECTION", "POST", "option-sources"));
            operations.put("export", operation("export", "COLLECTION", "POST", "export"));
            operations.put("statsGroupBy", operation("statsGroupBy", "COLLECTION", "POST", "stats-group-by"));
            operations.put("statsTimeSeries", operation("statsTimeSeries", "COLLECTION", "POST", "stats-timeseries"));
            operations.put("statsDistribution", operation("statsDistribution", "COLLECTION", "POST", "stats-distribution"));
            operations.put("statsComparison", operation("statsComparison", "COLLECTION", "POST", "stats-comparison"));
            operations.put("statsInference", operation("statsInference", "COLLECTION", "POST", "stats-inference"));
            operations.put("statsAnomalies", operation("statsAnomalies", "COLLECTION", "POST", "stats-anomalies"));
            operations.put("statsSimulation", operation("statsSimulation", "COLLECTION", "POST", "stats-simulation"));
            operations.put("statsCounterfactual", operation("statsCounterfactual", "COLLECTION", "POST", "stats-counterfactual"));
            return Map.copyOf(operations);
        }

        @Override
        public Map<String, CapabilityOperation> resolveOperations(
                com.fasterxml.jackson.databind.JsonNode openApiDocument,
                String resourcePath
        ) {
            return resolveOperations(resourcePath);
        }

        private CapabilityOperation operation(String id, String scope, String method, String rel) {
            boolean supported = capabilities.getOrDefault(id, false);
            return new CapabilityOperation(
                    id,
                    supported,
                    scope,
                    supported ? method : null,
                    rel,
                    AvailabilityDecision.allowAll()
            );
        }
    }
}
