package org.praxisplatform.uischema.capability;

import org.praxisplatform.uischema.action.ActionCatalogItem;
import org.praxisplatform.uischema.action.ActionCatalogNotFoundException;
import org.praxisplatform.uischema.action.ActionCatalogResponse;
import org.praxisplatform.uischema.action.ActionCatalogService;
import org.praxisplatform.uischema.action.ActionScope;
import org.praxisplatform.uischema.analytics.ResolvedVerifiedAnalyticalRecipe;
import org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeAuthorizationFilter;
import org.praxisplatform.uischema.annotation.AnalyticsOperation;
import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.praxisplatform.uischema.exporting.CollectionExportCapability;
import org.praxisplatform.uischema.openapi.OpenApiDocumentReaders;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.stats.StatsCapability;
import org.praxisplatform.uischema.stats.StatsFieldDescriptor;
import org.praxisplatform.uischema.stats.StatsFieldRegistry;
import org.praxisplatform.uischema.stats.StatsSupportConfig;
import org.praxisplatform.uischema.stats.StatsSupportMode;
import org.praxisplatform.uischema.surface.SurfaceCatalogItem;
import org.praxisplatform.uischema.surface.SurfaceCatalogNotFoundException;
import org.praxisplatform.uischema.surface.SurfaceCatalogResponse;
import org.praxisplatform.uischema.surface.SurfaceCatalogService;
import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceScope;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Monta snapshots unificados de capabilities sobre os eixos canonicamente publicados.
 *
 * <p>
 * A implementacao combina tres fontes: operacoes canonicas extraidas do OpenAPI, surfaces
 * publicadas pelo catalogo semantico e actions publicadas pelo catalogo de workflow. A composicao
 * continua defensiva: ausencia de surfaces ou actions nao invalida o snapshot inteiro.
 * </p>
 */
public class DefaultCapabilityService implements CapabilityService {

    private final ResourceOperationAvailabilityEvaluator operationAvailability;
    private final CanonicalCapabilityResolver canonicalCapabilityResolver;
    private final SurfaceCatalogService surfaceCatalogService;
    private final ActionCatalogService actionCatalogService;
    private final OpenApiDocumentService openApiDocumentService;
    private final ResourceOperationAvailabilityProvider resourceOperationAvailabilityProvider;
    private final ResourceStateSnapshotProvider resourceStateSnapshotProvider;
    private final ResourceStructuralCapabilityResolver structuralCapabilityResolver;
    private final java.util.function.Supplier<org.praxisplatform.uischema.bulk.BulkOperationLifecycle> bulkLifecycle;
    private final java.util.function.Supplier<org.praxisplatform.uischema.bulk.BulkCapabilityContractProvider> bulkContractProvider;
    private final java.util.function.Supplier<VerifiedAnalyticalRecipeAuthorizationFilter> verifiedRecipeAuthzFilter;

    public DefaultCapabilityService(
            CanonicalCapabilityResolver canonicalCapabilityResolver,
            SurfaceCatalogService surfaceCatalogService,
            ActionCatalogService actionCatalogService,
            OpenApiDocumentService openApiDocumentService
    ) {
        this(
                canonicalCapabilityResolver,
                surfaceCatalogService,
                actionCatalogService,
                openApiDocumentService,
                new NoOpResourceOperationAvailabilityProvider(),
                new NoOpResourceStateSnapshotProvider(),
                null
        );
    }

    public DefaultCapabilityService(
            CanonicalCapabilityResolver canonicalCapabilityResolver,
            SurfaceCatalogService surfaceCatalogService,
            ActionCatalogService actionCatalogService,
            OpenApiDocumentService openApiDocumentService,
            ResourceOperationAvailabilityProvider resourceOperationAvailabilityProvider,
            ResourceStateSnapshotProvider resourceStateSnapshotProvider
    ) {
        this(
                canonicalCapabilityResolver,
                surfaceCatalogService,
                actionCatalogService,
                openApiDocumentService,
                resourceOperationAvailabilityProvider,
                resourceStateSnapshotProvider,
                null
        );
    }

    public DefaultCapabilityService(
            CanonicalCapabilityResolver canonicalCapabilityResolver,
            SurfaceCatalogService surfaceCatalogService,
            ActionCatalogService actionCatalogService,
            OpenApiDocumentService openApiDocumentService,
            ResourceOperationAvailabilityProvider resourceOperationAvailabilityProvider,
            ResourceStateSnapshotProvider resourceStateSnapshotProvider,
            ResourceStructuralCapabilityResolver structuralCapabilityResolver
    ) {
        this(canonicalCapabilityResolver, surfaceCatalogService, actionCatalogService, openApiDocumentService,
                resourceOperationAvailabilityProvider, resourceStateSnapshotProvider, structuralCapabilityResolver, () -> null);
    }

    public DefaultCapabilityService(CanonicalCapabilityResolver canonicalCapabilityResolver,
            SurfaceCatalogService surfaceCatalogService, ActionCatalogService actionCatalogService,
            OpenApiDocumentService openApiDocumentService,
            ResourceOperationAvailabilityProvider resourceOperationAvailabilityProvider,
            ResourceStateSnapshotProvider resourceStateSnapshotProvider,
            ResourceStructuralCapabilityResolver structuralCapabilityResolver,
            java.util.function.Supplier<org.praxisplatform.uischema.bulk.BulkOperationLifecycle> bulkLifecycle) {
        this(canonicalCapabilityResolver, surfaceCatalogService, actionCatalogService, openApiDocumentService,
                resourceOperationAvailabilityProvider, resourceStateSnapshotProvider, structuralCapabilityResolver,
                bulkLifecycle, () -> null);
    }

    public DefaultCapabilityService(CanonicalCapabilityResolver canonicalCapabilityResolver,
            SurfaceCatalogService surfaceCatalogService, ActionCatalogService actionCatalogService,
            OpenApiDocumentService openApiDocumentService,
            ResourceOperationAvailabilityProvider resourceOperationAvailabilityProvider,
            ResourceStateSnapshotProvider resourceStateSnapshotProvider,
            ResourceStructuralCapabilityResolver structuralCapabilityResolver,
            java.util.function.Supplier<org.praxisplatform.uischema.bulk.BulkOperationLifecycle> bulkLifecycle,
            java.util.function.Supplier<org.praxisplatform.uischema.bulk.BulkCapabilityContractProvider> bulkContractProvider) {
        this(canonicalCapabilityResolver, surfaceCatalogService, actionCatalogService, openApiDocumentService,
                resourceOperationAvailabilityProvider, resourceStateSnapshotProvider, structuralCapabilityResolver,
                bulkLifecycle, bulkContractProvider, () -> null);
    }

    public DefaultCapabilityService(CanonicalCapabilityResolver canonicalCapabilityResolver,
            SurfaceCatalogService surfaceCatalogService, ActionCatalogService actionCatalogService,
            OpenApiDocumentService openApiDocumentService,
            ResourceOperationAvailabilityProvider resourceOperationAvailabilityProvider,
            ResourceStateSnapshotProvider resourceStateSnapshotProvider,
            ResourceStructuralCapabilityResolver structuralCapabilityResolver,
            java.util.function.Supplier<org.praxisplatform.uischema.bulk.BulkOperationLifecycle> bulkLifecycle,
            java.util.function.Supplier<org.praxisplatform.uischema.bulk.BulkCapabilityContractProvider> bulkContractProvider,
            java.util.function.Supplier<VerifiedAnalyticalRecipeAuthorizationFilter> verifiedRecipeAuthzFilter) {
        this.bulkLifecycle = java.util.Objects.requireNonNull(bulkLifecycle, "bulkLifecycle");
        this.bulkContractProvider = java.util.Objects.requireNonNull(bulkContractProvider, "bulkContractProvider");
        this.verifiedRecipeAuthzFilter = verifiedRecipeAuthzFilter == null ? () -> null : verifiedRecipeAuthzFilter;
        this.canonicalCapabilityResolver = canonicalCapabilityResolver;
        this.surfaceCatalogService = surfaceCatalogService;
        this.actionCatalogService = actionCatalogService;
        this.openApiDocumentService = openApiDocumentService;
        this.resourceOperationAvailabilityProvider = resourceOperationAvailabilityProvider == null
                ? new NoOpResourceOperationAvailabilityProvider()
                : resourceOperationAvailabilityProvider;
        this.resourceStateSnapshotProvider = resourceStateSnapshotProvider == null
                ? new NoOpResourceStateSnapshotProvider()
                : resourceStateSnapshotProvider;
        this.structuralCapabilityResolver = structuralCapabilityResolver;
        this.operationAvailability = new ResourceOperationAvailabilityEvaluator(canonicalCapabilityResolver,
                openApiDocumentService, this.resourceOperationAvailabilityProvider, this.resourceStateSnapshotProvider, surfaceCatalogService);
    }

    @Override
    public CapabilitySnapshot collectionCapabilities(String resourceKey, String resourcePath) {
        return collectionCapabilities(resourceKey, resourcePath, false);
    }

    @Override
    public CapabilitySnapshot collectionCapabilities(
            String resourceKey,
            String resourcePath,
            boolean collectionExportSupported
    ) {
        return collectionCapabilities(resourceKey, resourcePath, collectionExportSupported, null);
    }

    @Override
    public CapabilitySnapshot collectionCapabilities(
            String resourceKey,
            String resourcePath,
            CollectionExportCapability collectionExportCapability
    ) {
        return collectionCapabilities(resourceKey, resourcePath, false, collectionExportCapability);
    }

    @Override
    public CapabilitySnapshot collectionCapabilities(
            String resourceKey,
            String resourcePath,
            boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability
    ) {
        return collectionCapabilities(
                resourceKey,
                resourcePath,
                collectionExportSupported,
                collectionExportCapability,
                StatsFieldRegistry.empty()
        );
    }

    @Override
    public CapabilitySnapshot collectionCapabilities(
            String resourceKey,
            String resourcePath,
            boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability,
            StatsFieldRegistry statsFieldRegistry
    ) {
        return collectionCapabilities(
                resourceKey,
                resourcePath,
                collectionExportSupported,
                collectionExportCapability,
                statsFieldRegistry,
                StatsSupportConfig.defaults()
        );
    }

    /**
     * @deprecated Prefira {@link #collectionCapabilities(String, String, boolean, CollectionExportCapability, StatsFieldRegistry, StatsSupportConfig)}.
     */
    @Deprecated(forRemoval = false)
    @Override
    @SuppressWarnings("deprecation")
    public CapabilitySnapshot collectionCapabilities(
            String resourceKey,
            String resourcePath,
            boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability,
            StatsFieldRegistry statsFieldRegistry,
            StatsSupportMode groupByStatsSupportMode,
            StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode
    ) {
        return collectionCapabilities(resourceKey, resourcePath, collectionExportSupported, collectionExportCapability,
                statsFieldRegistry, groupByStatsSupportMode, timeSeriesStatsSupportMode, distributionStatsSupportMode,
                StatsSupportMode.AUTO);
    }

    /**
     * @deprecated Prefira {@link #collectionCapabilities(String, String, boolean, CollectionExportCapability, StatsFieldRegistry, StatsSupportConfig)}.
     */
    @Deprecated(forRemoval = false)
    @Override
    @SuppressWarnings("deprecation")
    public CapabilitySnapshot collectionCapabilities(
            String resourceKey, String resourcePath, boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability, StatsFieldRegistry statsFieldRegistry,
            StatsSupportMode groupByStatsSupportMode, StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode, StatsSupportMode comparisonStatsSupportMode
    ) {
        return collectionCapabilities(resourceKey, resourcePath, collectionExportSupported, collectionExportCapability,
                statsFieldRegistry, groupByStatsSupportMode, timeSeriesStatsSupportMode, distributionStatsSupportMode,
                comparisonStatsSupportMode, StatsSupportMode.DISABLED, StatsSupportMode.DISABLED);
    }

    /**
     * @deprecated Prefira {@link #collectionCapabilities(String, String, boolean, CollectionExportCapability, StatsFieldRegistry, StatsSupportConfig)}.
     */
    @Deprecated(forRemoval = false)
    @Override
    public CapabilitySnapshot collectionCapabilities(
            String resourceKey, String resourcePath, boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability, StatsFieldRegistry statsFieldRegistry,
            StatsSupportMode groupByStatsSupportMode, StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode, StatsSupportMode comparisonStatsSupportMode,
            StatsSupportMode inferenceStatsSupportMode, StatsSupportMode anomalyStatsSupportMode
    ) {
        return collectionCapabilities(resourceKey, resourcePath, collectionExportSupported, collectionExportCapability,
                statsFieldRegistry, groupByStatsSupportMode, timeSeriesStatsSupportMode, distributionStatsSupportMode,
                comparisonStatsSupportMode, inferenceStatsSupportMode, anomalyStatsSupportMode,
                StatsSupportMode.DISABLED, StatsSupportMode.DISABLED);
    }

    /**
     * @deprecated Prefira {@link #collectionCapabilities(String, String, boolean, CollectionExportCapability, StatsFieldRegistry, StatsSupportConfig)}.
     */
    @Deprecated(forRemoval = false)
    @Override
    @SuppressWarnings("deprecation")
    public CapabilitySnapshot collectionCapabilities(
            String resourceKey, String resourcePath, boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability, StatsFieldRegistry statsFieldRegistry,
            StatsSupportMode groupByStatsSupportMode, StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode, StatsSupportMode comparisonStatsSupportMode,
            StatsSupportMode inferenceStatsSupportMode, StatsSupportMode anomalyStatsSupportMode,
            StatsSupportMode simulationStatsSupportMode, StatsSupportMode counterfactualStatsSupportMode
    ) {
        return collectionCapabilities(
                resourceKey,
                resourcePath,
                collectionExportSupported,
                collectionExportCapability,
                statsFieldRegistry,
                new StatsSupportConfig(
                        groupByStatsSupportMode,
                        timeSeriesStatsSupportMode,
                        distributionStatsSupportMode,
                        comparisonStatsSupportMode,
                        inferenceStatsSupportMode,
                        anomalyStatsSupportMode,
                        simulationStatsSupportMode,
                        counterfactualStatsSupportMode
                )
        );
    }

    @Override
    public CapabilitySnapshot collectionCapabilities(
            String resourceKey,
            String resourcePath,
            boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability,
            StatsFieldRegistry statsFieldRegistry,
            StatsSupportConfig statsSupportConfig
    ) {
        StatsSupportConfig effectiveConfig = statsSupportConfig == null
                ? StatsSupportConfig.defaults()
                : statsSupportConfig;
        return projectBulkCapabilities(resourceKey, contracts -> buildCollectionCapabilities(
                resourceKey,
                resourcePath,
                collectionExportSupported,
                collectionExportCapability,
                statsFieldRegistry,
                effectiveConfig,
                contracts));
    }

    private CapabilitySnapshot projectBulkCapabilities(
            String resourceKey,
            java.util.function.Function<Map<String, org.praxisplatform.uischema.bulk.BulkExecutionContract>, CapabilitySnapshot> builder
    ) {
        var provider = bulkContractProvider.get();
        if (provider != null) {
            Map<String, org.praxisplatform.uischema.bulk.BulkExecutionContract> contracts =
                    provider.resourceContracts(resourceKey);
            return builder.apply(contracts == null ? Map.of() : Map.copyOf(contracts));
        }
        var lifecycle = bulkLifecycle.get();
        if (lifecycle == null) {
            return builder.apply(Map.of());
        }
        return lifecycle.projectReadyCapabilities(resourceKey, builder);
    }

    private CapabilitySnapshot buildCollectionCapabilities(
            String resourceKey,
            String resourcePath,
            boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability,
            StatsFieldRegistry statsFieldRegistry,
            StatsSupportConfig statsSupportConfig,
            Map<String, org.praxisplatform.uischema.bulk.BulkExecutionContract> bulkContracts) {
        return withCanonicalProjection(resourcePath, projection -> materializeCollectionCapabilities(
                resourceKey,
                resourcePath,
                collectionExportSupported,
                collectionExportCapability,
                statsFieldRegistry,
                statsSupportConfig,
                bulkContracts,
                projection));
    }

    private CapabilitySnapshot materializeCollectionCapabilities(
            String resourceKey,
            String resourcePath,
            boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability,
            StatsFieldRegistry statsFieldRegistry,
            StatsSupportConfig statsSupportConfig,
            Map<String, org.praxisplatform.uischema.bulk.BulkExecutionContract> bulkContracts,
            CanonicalProjection projection) {
        ResourceStructuralCapabilities structural = structuralCapabilities(resourcePath);
        if (structural != null) {
            collectionExportSupported = structural.export();
            collectionExportCapability = structural.exportCapability();
        }
        Map<String, Boolean> canonicalOperations = new LinkedHashMap<>(projection.indicators());
        canonicalOperations.put("export", collectionExportSupported);
        if (structural == null) {
            applyStatsSupport(canonicalOperations, statsFieldRegistry, statsSupportConfig);
        }
        List<SurfaceCatalogItem> collectionSurfaces = collectionSurfaces(resourceKey);
        List<ActionCatalogItem> collectionActions = collectionActions(resourceKey);
        String group = openApiDocumentService.resolveGroupFromPath(resourcePath);
        CapabilitySnapshot snapshot = new CapabilitySnapshot(
                resourceKey,
                resourcePath,
                group,
                null,
                Map.copyOf(canonicalOperations),
                resolveCollectionOperations(
                        resourcePath,
                        collectionSurfaces,
                        collectionActions,
                        canonicalOperations,
                        collectionExportSupported,
                        collectionExportCapability,
                        projection
                ),
                collectionSurfaces,
                collectionActions,
                structural != null ? structural.stats() : StatsCapability.from(
                        statsFieldRegistry,
                        statsSupportConfig,
                        StatsCapability.DEFAULT_MAX_DIMENSIONS,
                        StatsCapability.DEFAULT_MAX_CELLS,
                        StatsCapability.DEFAULT_MAX_TIME_SERIES_WINDOW_DAYS,
                        StatsCapability.DEFAULT_MIN_BUCKET_COUNT,
                        StatsCapability.DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS
                )
        );
        CapabilitySnapshot withAvailability = snapshot.withOperations(applyCollectionAvailability(
                withBulkOperations(snapshot.operations(), bulkContracts), resourceKey, resourcePath));
        return enrichSnapshotWithVerifiedRecipes(withAvailability);
    }

    @Override
    public CapabilitySnapshot itemCapabilities(String resourceKey, String resourcePath, Object resourceId) {
        return itemCapabilities(resourceKey, resourcePath, resourceId, StatsFieldRegistry.empty());
    }

    @Override
    public CapabilitySnapshot itemCapabilities(
            String resourceKey,
            String resourcePath,
            Object resourceId,
            StatsFieldRegistry statsFieldRegistry
    ) {
        return itemCapabilities(
                resourceKey,
                resourcePath,
                resourceId,
                statsFieldRegistry,
                StatsSupportConfig.defaults()
        );
    }

    /**
     * @deprecated Prefira {@link #itemCapabilities(String, String, Object, StatsFieldRegistry, StatsSupportConfig)}.
     */
    @Deprecated(forRemoval = false)
    @Override
    @SuppressWarnings("deprecation")
    public CapabilitySnapshot itemCapabilities(
            String resourceKey,
            String resourcePath,
            Object resourceId,
            StatsFieldRegistry statsFieldRegistry,
            StatsSupportMode groupByStatsSupportMode,
            StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode
    ) {
        return itemCapabilities(resourceKey, resourcePath, resourceId, statsFieldRegistry,
                groupByStatsSupportMode, timeSeriesStatsSupportMode, distributionStatsSupportMode, StatsSupportMode.AUTO);
    }

    /**
     * @deprecated Prefira {@link #itemCapabilities(String, String, Object, StatsFieldRegistry, StatsSupportConfig)}.
     */
    @Deprecated(forRemoval = false)
    @Override
    @SuppressWarnings("deprecation")
    public CapabilitySnapshot itemCapabilities(
            String resourceKey, String resourcePath, Object resourceId, StatsFieldRegistry statsFieldRegistry,
            StatsSupportMode groupByStatsSupportMode, StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode, StatsSupportMode comparisonStatsSupportMode
    ) {
        return itemCapabilities(resourceKey, resourcePath, resourceId, statsFieldRegistry,
                groupByStatsSupportMode, timeSeriesStatsSupportMode, distributionStatsSupportMode,
                comparisonStatsSupportMode, StatsSupportMode.DISABLED, StatsSupportMode.DISABLED);
    }

    /**
     * @deprecated Prefira {@link #itemCapabilities(String, String, Object, StatsFieldRegistry, StatsSupportConfig)}.
     */
    @Deprecated(forRemoval = false)
    @Override
    @SuppressWarnings("deprecation")
    public CapabilitySnapshot itemCapabilities(
            String resourceKey, String resourcePath, Object resourceId, StatsFieldRegistry statsFieldRegistry,
            StatsSupportMode groupByStatsSupportMode, StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode, StatsSupportMode comparisonStatsSupportMode,
            StatsSupportMode inferenceStatsSupportMode, StatsSupportMode anomalyStatsSupportMode
    ) {
        return itemCapabilities(resourceKey, resourcePath, resourceId, statsFieldRegistry,
                groupByStatsSupportMode, timeSeriesStatsSupportMode, distributionStatsSupportMode,
                comparisonStatsSupportMode, inferenceStatsSupportMode, anomalyStatsSupportMode,
                StatsSupportMode.DISABLED, StatsSupportMode.DISABLED);
    }

    /**
     * @deprecated Prefira {@link #itemCapabilities(String, String, Object, StatsFieldRegistry, StatsSupportConfig)}.
     */
    @Deprecated(forRemoval = false)
    @Override
    public CapabilitySnapshot itemCapabilities(
            String resourceKey, String resourcePath, Object resourceId, StatsFieldRegistry statsFieldRegistry,
            StatsSupportMode groupByStatsSupportMode, StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode, StatsSupportMode comparisonStatsSupportMode,
            StatsSupportMode inferenceStatsSupportMode, StatsSupportMode anomalyStatsSupportMode,
            StatsSupportMode simulationStatsSupportMode, StatsSupportMode counterfactualStatsSupportMode
    ) {
        return itemCapabilities(
                resourceKey,
                resourcePath,
                resourceId,
                statsFieldRegistry,
                new StatsSupportConfig(
                        groupByStatsSupportMode,
                        timeSeriesStatsSupportMode,
                        distributionStatsSupportMode,
                        comparisonStatsSupportMode,
                        inferenceStatsSupportMode,
                        anomalyStatsSupportMode,
                        simulationStatsSupportMode,
                        counterfactualStatsSupportMode
                )
        );
    }

    @Override
    public CapabilitySnapshot itemCapabilities(
            String resourceKey,
            String resourcePath,
            Object resourceId,
            StatsFieldRegistry statsFieldRegistry,
            StatsSupportConfig statsSupportConfig
    ) {
        StatsSupportConfig effectiveConfig = statsSupportConfig == null
                ? StatsSupportConfig.defaults()
                : statsSupportConfig;
        return projectBulkCapabilities(resourceKey, contracts -> buildItemCapabilities(
                resourceKey,
                resourcePath,
                resourceId,
                statsFieldRegistry,
                effectiveConfig,
                contracts));
    }

    private CapabilitySnapshot buildItemCapabilities(
            String resourceKey,
            String resourcePath,
            Object resourceId,
            StatsFieldRegistry statsFieldRegistry,
            StatsSupportConfig statsSupportConfig,
            Map<String, org.praxisplatform.uischema.bulk.BulkExecutionContract> bulkContracts) {
        return withCanonicalProjection(resourcePath, projection -> materializeItemCapabilities(
                resourceKey,
                resourcePath,
                resourceId,
                statsFieldRegistry,
                statsSupportConfig,
                bulkContracts,
                projection));
    }

    private CapabilitySnapshot materializeItemCapabilities(
            String resourceKey,
            String resourcePath,
            Object resourceId,
            StatsFieldRegistry statsFieldRegistry,
            StatsSupportConfig statsSupportConfig,
            Map<String, org.praxisplatform.uischema.bulk.BulkExecutionContract> bulkContracts,
            CanonicalProjection projection) {
        try (var ignored = ResourceStateSnapshotScope.open()) {
            ResourceStructuralCapabilities structural = structuralCapabilities(resourcePath);
            Map<String, Boolean> canonicalOperations = new LinkedHashMap<>(projection.indicators());
            if (structural == null) {
                applyStatsSupport(canonicalOperations, statsFieldRegistry, statsSupportConfig);
            }
            List<SurfaceCatalogItem> itemSurfaces = itemSurfaces(resourceKey, resourceId);
            List<ActionCatalogItem> itemActions = itemActions(resourceKey, resourceId);
            List<SurfaceCatalogItem> operationSurfaces = itemSurfaces;
            CapabilityOperation duplicate = projection.operations().get("duplicate-draft");
            if (duplicate != null && duplicate.supported()) {
                operationSurfaces = java.util.stream.Stream.concat(itemSurfaces.stream(),
                        collectionSurfaces(resourceKey).stream()).toList();
            }
            String group = openApiDocumentService.resolveGroupFromPath(resourcePath);
            ResourceStateSnapshot stateSnapshot = ResourceStateSnapshotScope
                    .resolve(resourceStateSnapshotProvider, resourceKey, resourceId)
                    .orElse(null);
            CapabilitySnapshot snapshot = new CapabilitySnapshot(
                    resourceKey,
                    resourcePath,
                    group,
                    resourceId,
                    canonicalOperations,
                    resolveOperations(resourcePath, operationSurfaces, itemActions, canonicalOperations, projection),
                    itemSurfaces,
                    itemActions,
                    structural != null ? structural.stats() : StatsCapability.from(
                            statsFieldRegistry,
                            statsSupportConfig,
                            StatsCapability.DEFAULT_MAX_DIMENSIONS,
                            StatsCapability.DEFAULT_MAX_CELLS,
                            StatsCapability.DEFAULT_MAX_TIME_SERIES_WINDOW_DAYS,
                            StatsCapability.DEFAULT_MIN_BUCKET_COUNT,
                            StatsCapability.DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS
                    )
            );
            CapabilitySnapshot withAvailability = snapshot.withOperations(applyItemAvailability(withBulkOperations(snapshot.operations(), bulkContracts),
                    resourceKey, resourcePath, resourceId, stateSnapshot));
            return enrichSnapshotWithVerifiedRecipes(withAvailability);
        }
    }

    private CapabilitySnapshot enrichSnapshotWithVerifiedRecipes(CapabilitySnapshot snapshot) {
        if (snapshot == null || structuralCapabilityResolver == null) {
            return snapshot;
        }
        AbstractResourceQueryController<?, ?, ?> controller =
                structuralCapabilityResolver.resolveController(snapshot.resourcePath()).orElse(null);
        if (controller == null) {
            return snapshot;
        }
        List<ResolvedVerifiedAnalyticalRecipe> candidates = controller.resolveVerifiedAnalyticalRecipesForDiscovery();
        if (candidates == null || candidates.isEmpty()) {
            return snapshot;
        }
        Map<String, CapabilityOperation> ops = snapshot.operations();
        List<ResolvedVerifiedAnalyticalRecipe> operationAvailable = candidates.stream()
                .filter(recipe -> isRecipeOperationAllowed(ops, recipe.operation()))
                .toList();
        if (operationAvailable.isEmpty()) {
            return snapshot;
        }
        VerifiedAnalyticalRecipeAuthorizationFilter authzFilter = verifiedRecipeAuthzFilter.get();
        List<ResolvedVerifiedAnalyticalRecipe> authorized = authzFilter == null
                ? operationAvailable
                : authzFilter.filterAuthorizedRecipes(controller, snapshot.resourceKey(), snapshot.resourcePath(), operationAvailable);
        if (authorized == null || authorized.isEmpty()) {
            return snapshot;
        }
        List<Map<String, Object>> metadataMaps = authorized.stream()
                .map(ResolvedVerifiedAnalyticalRecipe::toMetadataMap)
                .toList();
        return snapshot.withStats(snapshot.stats().withVerifiedRecipes(metadataMaps));
    }

    private static boolean isRecipeOperationAllowed(
            Map<String, CapabilityOperation> operations,
            AnalyticsOperation operation
    ) {
        if (operations == null || operations.isEmpty()) {
            return false;
        }
        String operationId = switch (operation == null ? AnalyticsOperation.GROUP_BY : operation) {
            case GROUP_BY -> "statsGroupBy";
            case TIMESERIES -> "statsTimeSeries";
            case DISTRIBUTION -> "statsDistribution";
            case COMPARISON -> "statsComparison";
            case INFERENCE -> "statsInference";
            case ANOMALIES -> "statsAnomalies";
            case SIMULATION -> "statsSimulation";
            case COUNTERFACTUAL -> "statsCounterfactual";
            case HIERARCHY -> "statsHierarchy";
            case FLOW -> "statsFlow";
        };
        CapabilityOperation capabilityOp = operations.get(operationId);
        if (capabilityOp == null || !capabilityOp.supported()) {
            return false;
        }
        AvailabilityDecision decision = capabilityOp.availability();
        return decision == null || decision.allowed();
    }

    private Map<String, CapabilityOperation> withBulkOperations(Map<String, CapabilityOperation> ordinary,
            Map<String, org.praxisplatform.uischema.bulk.BulkExecutionContract> bulkContracts) {
        Map<String, CapabilityOperation> operations = new LinkedHashMap<>(ordinary);
        bulkContracts.forEach((id, contract) -> {
            CapabilityOperation operation = new CapabilityOperation(id, true, "COLLECTION", "POST", id,
                    AvailabilityDecision.allowAll(), List.of(), List.of(), Map.of(), null, contract);
            if (operations.putIfAbsent(id, operation) != null)
                throw new IllegalStateException("A bulk capability ID collides with an existing resource operation");
        });
        return Map.copyOf(operations);
    }

    private void applyStatsSupport(
            Map<String, Boolean> canonicalOperations,
            StatsFieldRegistry statsFieldRegistry,
            StatsSupportConfig statsSupportConfig
    ) {
        StatsSupportConfig effective = statsSupportConfig == null
                ? StatsSupportConfig.defaults()
                : statsSupportConfig;
        StatsFieldRegistry registry = statsFieldRegistry == null ? StatsFieldRegistry.empty() : statsFieldRegistry;
        boolean supportsGroupBy = effective.groupBy() != StatsSupportMode.DISABLED
                && registry.descriptors().stream().anyMatch(StatsFieldDescriptorPredicates::groupBy);
        boolean supportsTimeSeries = effective.timeSeries() != StatsSupportMode.DISABLED
                && registry.descriptors().stream().anyMatch(StatsFieldDescriptorPredicates::timeSeries);
        boolean supportsDistribution = effective.distribution() != StatsSupportMode.DISABLED
                && registry.descriptors().stream().anyMatch(StatsFieldDescriptorPredicates::distribution);
        boolean supportsComparison = effective.comparison() != StatsSupportMode.DISABLED
                && supportsGroupBy
                && supportsTimeSeries
                && registry.descriptors().stream().anyMatch(StatsFieldDescriptorPredicates::comparisonPeriod);
        boolean supportsInference = !registry.isEmpty()
                && effective.inference() != StatsSupportMode.DISABLED;
        boolean supportsAnomalies = !registry.isEmpty()
                && effective.anomaly() != StatsSupportMode.DISABLED;
        boolean supportsSimulation = effective.simulation() != StatsSupportMode.DISABLED;
        boolean supportsCounterfactual = effective.counterfactual() != StatsSupportMode.DISABLED;
        long groupByEligibleCount = registry.descriptors().stream()
                .filter(StatsFieldDescriptorPredicates::groupBy)
                .count();
        boolean supportsHierarchy = effective.hierarchy() != StatsSupportMode.DISABLED && groupByEligibleCount >= 2;
        boolean supportsFlow = effective.flow() != StatsSupportMode.DISABLED && groupByEligibleCount >= 2;
        canonicalOperations.computeIfPresent("statsGroupBy", (key, present) -> present && supportsGroupBy);
        canonicalOperations.computeIfPresent("statsTimeSeries", (key, present) -> present && supportsTimeSeries);
        canonicalOperations.computeIfPresent("statsDistribution", (key, present) -> present && supportsDistribution);
        canonicalOperations.computeIfPresent("statsComparison", (key, present) -> present && supportsComparison);
        canonicalOperations.computeIfPresent("statsInference", (key, present) -> present && supportsInference);
        canonicalOperations.computeIfPresent("statsAnomalies", (key, present) -> present && supportsAnomalies);
        canonicalOperations.computeIfPresent("statsSimulation", (key, present) -> present && supportsSimulation);
        canonicalOperations.computeIfPresent("statsCounterfactual", (key, present) -> present && supportsCounterfactual);
        canonicalOperations.computeIfPresent("statsHierarchy", (key, present) -> present && supportsHierarchy);
        canonicalOperations.computeIfPresent("statsFlow", (key, present) -> present && supportsFlow);
    }

    // Only structural resolvers run inside the photograph. Host rules and state loading run
    // after it closes; the short final fence rejects drift even when a host caught a denial.
    private <T> T withCanonicalProjection(String resourcePath,
            java.util.function.Function<CanonicalProjection, T> consumer) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                && openApiDocumentService.isGovernedBulkOpenApiLifecycleInstalled())
            throw new IllegalStateException(
                    "Discovery projection must start outside operational transactions "
                            + "(run outside @Transactional or use structuralOperations() for immutable published reads)");
        class Owner implements AutoCloseable {
            CanonicalProjection projection;
            @Override public void close() {
                if (projection != null && projection.fence() != null) projection.fence().close();
            }
        }
        try (var owner = new Owner()) {
            CanonicalProjection projection = openApiDocumentService.withSchemaCacheReadLock(() -> {
                // Presence selects the existing resolver overload, never supplies authority. The
                // enclosing schema scope and final fence independently validate a governed tuple.
                boolean published = openApiDocumentService.admittedPublicationRevision() != null;
                if (published && org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
                    throw new IllegalStateException(
                            "Discovery projection must start outside operational transactions "
                                    + "(run outside @Transactional or use structuralOperations() for immutable published reads)");
                Map<String, Boolean> indicators;
                Map<String, CapabilityOperation> operations;
                if (published) {
                    var document = OpenApiDocumentReaders.readOnlyGroupDocument(
                            openApiDocumentService, openApiDocumentService.resolveGroupFromPath(resourcePath), false);
                    indicators = Map.copyOf(canonicalCapabilityResolver.resolve(document, resourcePath));
                    operations = Map.copyOf(canonicalCapabilityResolver.resolveOperations(document, resourcePath));
                } else {
                    indicators = Map.copyOf(canonicalCapabilityResolver.resolve(resourcePath));
                    operations = Map.copyOf(canonicalCapabilityResolver.resolveOperations(resourcePath));
                }
                owner.projection = new CanonicalProjection(indicators, operations,
                        published ? openApiDocumentService.captureBulkLifecycleDocumentFence() : null);
                return owner.projection;
            });
            T result = consumer.apply(projection);
            if (projection.fence() != null) projection.fence().verify();
            return result;
        }
    }

    @Override
    public Map<String, CapabilityOperation> structuralOperations(String resourcePath) {
        if (canonicalCapabilityResolver == null) {
            return Map.of();
        }
        if (openApiDocumentService == null) {
            return Map.copyOf(canonicalCapabilityResolver.resolveOperations(resourcePath));
        }
        return openApiDocumentService.withReadOnlyDocumentProjection(() -> {
            if (openApiDocumentService.admittedPublicationRevision() != null) {
                var document = OpenApiDocumentReaders.readOnlyGroupDocument(
                        openApiDocumentService,
                        openApiDocumentService.resolveGroupFromPath(resourcePath),
                        false
                );
                return Map.copyOf(canonicalCapabilityResolver.resolveOperations(document, resourcePath));
            }
            return Map.copyOf(canonicalCapabilityResolver.resolveOperations(resourcePath));
        });
    }

    private record CanonicalProjection(Map<String, Boolean> indicators,
            Map<String, CapabilityOperation> operations,
            OpenApiDocumentService.BulkLifecycleDocumentFence fence) {
    }

    private ResourceStructuralCapabilities structuralCapabilities(String resourcePath) {
        return structuralCapabilityResolver == null ? null : structuralCapabilityResolver.resolve(resourcePath);
    }

    private static final class StatsFieldDescriptorPredicates {
        private StatsFieldDescriptorPredicates() {
        }

        static boolean groupBy(StatsFieldDescriptor descriptor) {
            return descriptor.groupByEligible();
        }

        static boolean timeSeries(StatsFieldDescriptor descriptor) {
            return descriptor.timeSeriesEligible();
        }

        static boolean comparisonPeriod(StatsFieldDescriptor descriptor) {
            return descriptor.timeSeriesEligible() && !descriptor.isTemporalInterval();
        }

        static boolean distribution(StatsFieldDescriptor descriptor) {
            return descriptor.distributionTermsEligible() || descriptor.distributionHistogramEligible();
        }
    }

    @Override
    public <T> T withOperationAvailabilityScope(String resourcePath, java.util.function.Supplier<T> action) {
        return operationAvailability.withOperations(resourcePath, ignored -> action.get());
    }

    @Override
    public AvailabilityDecision collectionOperationAvailability(
            String resourceKey,
            String resourcePath,
            String operationId
    ) {
        return operationAvailability.withOperations(resourcePath, operations ->
                operationAvailability.evaluate(operations, resourceKey, resourcePath, operationId, null));
    }

    @Override
    public AvailabilityDecision itemOperationAvailability(
            String resourceKey,
            String resourcePath,
            String operationId,
            Object resourceId
    ) {
        return operationAvailability.withOperations(resourcePath, operations ->
                !operations.containsKey(operationId) && !"duplicate-draft".equals(operationId)
                        ? operationAvailability.evaluateUnknownItem(resourceKey, resourcePath, operationId, resourceId)
                        : evaluateOperation(operations, resourceKey, resourcePath, operationId, resourceId, false));
    }

    private AvailabilityDecision evaluateOperation(Map<String, CapabilityOperation> operations,
            String key, String path, String id, Object resourceId, boolean surfaceBaselinesResolved) {
        AvailabilityDecision decision = operationAvailability.evaluateProjection(operations, key, path, id,
                resourceId, surfaceBaselinesResolved);
        if (!"duplicate-draft".equals(id) || !decision.allowed()) return decision;
        // The narrow declared-rule evaluation does not assemble a catalog or call capabilities.
        return actionCatalogService.evaluateDeclaredDuplicateDraftAvailability(key, path, resourceId);
    }

    private Map<String, CapabilityOperation> applyCollectionAvailability(
            Map<String, CapabilityOperation> operations,
            String resourceKey,
            String resourcePath
    ) {
        return applyAvailability(operations, resourceKey, resourcePath, null, null);
    }

    private Map<String, CapabilityOperation> applyItemAvailability(
            Map<String, CapabilityOperation> operations,
            String resourceKey,
            String resourcePath,
            Object resourceId,
            ResourceStateSnapshot stateSnapshot
    ) {
        return applyAvailability(operations, resourceKey, resourcePath, resourceId, stateSnapshot);
    }

    private Map<String, CapabilityOperation> applyAvailability(
            Map<String, CapabilityOperation> operations,
            String resourceKey,
            String resourcePath,
            Object resourceId,
            ResourceStateSnapshot stateSnapshot
    ) {
        Map<String, CapabilityOperation> resolved = new LinkedHashMap<>();
        try (var ignored = ResourceStateSnapshotScope.open()) {
            operations.forEach((id, operation) -> resolved.put(id, operation.withAvailability(
                    evaluateOperation(operations, resourceKey, resourcePath, id, resourceId, true))));
        }
        return Map.copyOf(resolved);
    }

    private Map<String, CapabilityOperation> resolveCollectionOperations(
            String resourcePath,
            List<SurfaceCatalogItem> surfaces,
            List<ActionCatalogItem> actions,
            Map<String, Boolean> canonicalOperations,
            boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability,
            CanonicalProjection projection
    ) {
        Map<String, CapabilityOperation> operations = new LinkedHashMap<>(
                resolveOperations(resourcePath, surfaces, actions, canonicalOperations, projection)
        );
        operations.put("export", exportOperation(collectionExportSupported, collectionExportCapability));
        return Map.copyOf(operations);
    }

    private Map<String, CapabilityOperation> resolveOperations(
            String resourcePath,
            List<SurfaceCatalogItem> surfaces,
            List<ActionCatalogItem> actions,
            Map<String, Boolean> canonicalOperations,
            CanonicalProjection projection
    ) {
        Map<String, CapabilityOperation> operations = new LinkedHashMap<>(
                projection.operations()
        );

        reconcileSupportedOperations(operations, canonicalOperations);

        operations.computeIfPresent("create", (id, operation) ->
                enrichFromSurface(operation, findCreateSurface(surfaces))
        );
        operations.computeIfPresent("view", (id, operation) ->
                enrichFromSurface(operation, findViewSurface(surfaces))
        );
        operations.computeIfPresent("edit", (id, operation) ->
                enrichFromSurface(operation, findEditSurface(surfaces))
        );
        operations.computeIfPresent("delete", (id, operation) ->
                enrichDeleteOperation(operation, surfaces, actions)
        );
        return Map.copyOf(operations);
    }

    private void reconcileSupportedOperations(
            Map<String, CapabilityOperation> operations,
            Map<String, Boolean> canonicalOperations
    ) {
        operations.replaceAll((id, operation) -> {
            String canonicalId = switch (id) {
                case "view" -> "byId";
                case "edit" -> "update";
                default -> id;
            };
            Boolean canonicalSupport = canonicalOperations.get(canonicalId);
            return canonicalSupport == null
                    ? operation
                    : operation.withSupported(operation.supported() && canonicalSupport);
        });
    }

    private CapabilityOperation exportOperation(
            boolean supported,
            CollectionExportCapability collectionExportCapability
    ) {
        if (!supported || collectionExportCapability == null) {
            return new CapabilityOperation(
                    "export",
                    supported,
                    "COLLECTION",
                    supported ? "POST" : null,
                    "export",
                    AvailabilityDecision.allowAll()
            );
        }
        return new CapabilityOperation(
                "export",
                supported,
                "COLLECTION",
                supported ? "POST" : null,
                "export",
                AvailabilityDecision.allowAll(),
                collectionExportCapability.formats(),
                collectionExportCapability.scopes(),
                collectionExportCapability.maxRows(),
                collectionExportCapability.async()
        );
    }

    private CapabilityOperation enrichFromSurface(
            CapabilityOperation operation,
            SurfaceCatalogItem surface
    ) {
        if (operation == null || surface == null) {
            return operation;
        }
        return new CapabilityOperation(
                operation.id(),
                operation.supported(),
                operation.scope(),
                surface.method() != null && !surface.method().isBlank()
                        ? surface.method()
                        : operation.preferredMethod(),
                operation.preferredRel(),
                surface.availability(), operation.formats(), operation.scopes(), operation.maxRows(),
                operation.async(), operation.bulk()
        );
    }

    private CapabilityOperation enrichDeleteOperation(
            CapabilityOperation operation,
            List<SurfaceCatalogItem> surfaces,
            List<ActionCatalogItem> actions
    ) {
        if (operation == null) {
            return null;
        }

        SurfaceCatalogItem writableItemSurface = findEditSurface(surfaces);
        if (writableItemSurface != null && writableItemSurface.availability() != null) {
            return operation.withAvailability(writableItemSurface.availability());
        }

        return operation;
    }

    private List<SurfaceCatalogItem> collectionSurfaces(String resourceKey) {
        try {
            SurfaceCatalogResponse response = surfaceCatalogService.findByResourceKey(resourceKey);
            return response.surfaces().stream()
                    .filter(surface -> surface.scope() == SurfaceScope.COLLECTION)
                    .toList();
        } catch (SurfaceCatalogNotFoundException ex) {
            return List.of();
        }
    }

    private List<SurfaceCatalogItem> itemSurfaces(String resourceKey, Object resourceId) {
        try {
            return surfaceCatalogService.findItemSurfaces(resourceKey, resourceId).surfaces();
        } catch (SurfaceCatalogNotFoundException ex) {
            return List.of();
        }
    }

    private List<ActionCatalogItem> collectionActions(String resourceKey) {
        try {
            ActionCatalogResponse response = actionCatalogService.findCollectionActions(resourceKey);
            return response.actions().stream()
                    .filter(action -> action.scope() == ActionScope.COLLECTION)
                    .toList();
        } catch (ActionCatalogNotFoundException ex) {
            return List.of();
        }
    }

    private List<ActionCatalogItem> itemActions(String resourceKey, Object resourceId) {
        try {
            return actionCatalogService.findItemActions(resourceKey, resourceId).actions();
        } catch (ActionCatalogNotFoundException ex) {
            return List.of();
        }
    }

    private SurfaceCatalogItem findCreateSurface(List<SurfaceCatalogItem> surfaces) {
        return ResourceOperationAvailabilityEvaluator.selectSurface(surfaces, "create");
    }

    private SurfaceCatalogItem findViewSurface(List<SurfaceCatalogItem> surfaces) {
        return ResourceOperationAvailabilityEvaluator.selectSurface(surfaces, "view");
    }

    private SurfaceCatalogItem findEditSurface(List<SurfaceCatalogItem> surfaces) {
        return surfaces.stream()
                .filter(surface -> surface.scope() == SurfaceScope.ITEM)
                .filter(surface -> isWritable(surface.kind()))
                .filter(surface -> "edit".equalsIgnoreCase(surface.id()) || "update".equalsIgnoreCase(surface.id()))
                .findFirst()
                .orElseGet(() -> surfaces.stream()
                        .filter(surface -> surface.scope() == SurfaceScope.ITEM)
                        .filter(surface -> isWritable(surface.kind()))
                        .findFirst()
                        .orElse(null));
    }

    private boolean isWritable(SurfaceKind kind) {
        return kind == SurfaceKind.FORM || kind == SurfaceKind.PARTIAL_FORM;
    }

    private boolean isReadable(SurfaceKind kind) {
        return kind == SurfaceKind.VIEW || kind == SurfaceKind.READ_PROJECTION || kind == SurfaceKind.CHART;
    }
}
