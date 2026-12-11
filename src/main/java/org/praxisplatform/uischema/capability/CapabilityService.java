package org.praxisplatform.uischema.capability;

import org.praxisplatform.uischema.exporting.CollectionExportCapability;
import org.praxisplatform.uischema.stats.StatsFieldRegistry;
import org.praxisplatform.uischema.stats.StatsSupportConfig;
import org.praxisplatform.uischema.stats.StatsSupportMode;

/**
 * Agrega operacoes canonicas, surfaces e actions para uma colecao ou instancia.
 *
 * <p>
 * Esta interface expõe o snapshot consolidado de capabilities usado por consumidores runtime e
 * documentais. Ela agrega discovery semantico e availability contextual, mas nao redefine schemas
 * ou payloads das operacoes publicadas pelo recurso.
 * </p>
 */
public interface CapabilityService {

    /**
     * Resolve o snapshot de capabilities no escopo da colecao do recurso.
     */
    CapabilitySnapshot collectionCapabilities(String resourceKey, String resourcePath);

    default CapabilitySnapshot collectionCapabilities(
            String resourceKey,
            String resourcePath,
            boolean collectionExportSupported
    ) {
        return collectionCapabilities(resourceKey, resourcePath);
    }

    default CapabilitySnapshot collectionCapabilities(
            String resourceKey,
            String resourcePath,
            CollectionExportCapability collectionExportCapability
    ) {
        return collectionCapabilities(resourceKey, resourcePath, false, collectionExportCapability);
    }

    default CapabilitySnapshot collectionCapabilities(
            String resourceKey,
            String resourcePath,
            boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability
    ) {
        return collectionCapabilities(resourceKey, resourcePath, collectionExportSupported);
    }

    default CapabilitySnapshot collectionCapabilities(
            String resourceKey,
            String resourcePath,
            boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability,
            StatsFieldRegistry statsFieldRegistry
    ) {
        return collectionCapabilities(resourceKey, resourcePath, collectionExportSupported, collectionExportCapability);
    }

    /**
     * @deprecated Prefira {@link #collectionCapabilities(String, String, boolean, CollectionExportCapability, StatsFieldRegistry, StatsSupportConfig)}.
     */
    @Deprecated(forRemoval = false)
    @SuppressWarnings("deprecation")
    default CapabilitySnapshot collectionCapabilities(
            String resourceKey,
            String resourcePath,
            boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability,
            StatsFieldRegistry statsFieldRegistry,
            StatsSupportMode groupByStatsSupportMode,
            StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode
    ) {
        return collectionCapabilities(
                resourceKey,
                resourcePath,
                collectionExportSupported,
                collectionExportCapability,
                statsFieldRegistry
        );
    }

    /**
     * @deprecated Prefira {@link #collectionCapabilities(String, String, boolean, CollectionExportCapability, StatsFieldRegistry, StatsSupportConfig)}.
     */
    @Deprecated(forRemoval = false)
    @SuppressWarnings("deprecation")
    default CapabilitySnapshot collectionCapabilities(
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
    @SuppressWarnings("deprecation")
    default CapabilitySnapshot collectionCapabilities(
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
    @SuppressWarnings("deprecation")
    default CapabilitySnapshot collectionCapabilities(
            String resourceKey, String resourcePath, boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability, StatsFieldRegistry statsFieldRegistry,
            StatsSupportMode groupByStatsSupportMode, StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode, StatsSupportMode comparisonStatsSupportMode,
            StatsSupportMode inferenceStatsSupportMode, StatsSupportMode anomalyStatsSupportMode,
            StatsSupportMode simulationStatsSupportMode, StatsSupportMode counterfactualStatsSupportMode
    ) {
        return collectionCapabilities(resourceKey, resourcePath, collectionExportSupported, collectionExportCapability,
                statsFieldRegistry, groupByStatsSupportMode, timeSeriesStatsSupportMode, distributionStatsSupportMode);
    }

    /**
     * Resolve o snapshot de capabilities no escopo da colecao utilizando {@link StatsSupportConfig}.
     */
    @SuppressWarnings("deprecation")
    default CapabilitySnapshot collectionCapabilities(
            String resourceKey,
            String resourcePath,
            boolean collectionExportSupported,
            CollectionExportCapability collectionExportCapability,
            StatsFieldRegistry statsFieldRegistry,
            StatsSupportConfig statsSupportConfig
    ) {
        StatsSupportConfig effective = statsSupportConfig == null
                ? StatsSupportConfig.defaults()
                : statsSupportConfig;
        return collectionCapabilities(
                resourceKey,
                resourcePath,
                collectionExportSupported,
                collectionExportCapability,
                statsFieldRegistry,
                effective.groupBy(),
                effective.timeSeries(),
                effective.distribution(),
                effective.comparison(),
                effective.inference(),
                effective.anomaly(),
                effective.simulation(),
                effective.counterfactual()
        );
    }

    /**
     * Resolve o snapshot de capabilities no escopo de um item especifico do recurso.
     */
    CapabilitySnapshot itemCapabilities(String resourceKey, String resourcePath, Object resourceId);

    default CapabilitySnapshot itemCapabilities(
            String resourceKey,
            String resourcePath,
            Object resourceId,
            StatsFieldRegistry statsFieldRegistry
    ) {
        return itemCapabilities(resourceKey, resourcePath, resourceId);
    }

    /**
     * @deprecated Prefira {@link #itemCapabilities(String, String, Object, StatsFieldRegistry, StatsSupportConfig)}.
     */
    @Deprecated(forRemoval = false)
    @SuppressWarnings("deprecation")
    default CapabilitySnapshot itemCapabilities(
            String resourceKey,
            String resourcePath,
            Object resourceId,
            StatsFieldRegistry statsFieldRegistry,
            StatsSupportMode groupByStatsSupportMode,
            StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode
    ) {
        return itemCapabilities(resourceKey, resourcePath, resourceId, statsFieldRegistry);
    }

    /**
     * @deprecated Prefira {@link #itemCapabilities(String, String, Object, StatsFieldRegistry, StatsSupportConfig)}.
     */
    @Deprecated(forRemoval = false)
    @SuppressWarnings("deprecation")
    default CapabilitySnapshot itemCapabilities(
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
    @SuppressWarnings("deprecation")
    default CapabilitySnapshot itemCapabilities(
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
    @SuppressWarnings("deprecation")
    default CapabilitySnapshot itemCapabilities(
            String resourceKey, String resourcePath, Object resourceId, StatsFieldRegistry statsFieldRegistry,
            StatsSupportMode groupByStatsSupportMode, StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode, StatsSupportMode comparisonStatsSupportMode,
            StatsSupportMode inferenceStatsSupportMode, StatsSupportMode anomalyStatsSupportMode,
            StatsSupportMode simulationStatsSupportMode, StatsSupportMode counterfactualStatsSupportMode
    ) {
        return itemCapabilities(resourceKey, resourcePath, resourceId, statsFieldRegistry,
                groupByStatsSupportMode, timeSeriesStatsSupportMode, distributionStatsSupportMode);
    }

    /**
     * Resolve o snapshot de capabilities de um item utilizando {@link StatsSupportConfig}.
     */
    @SuppressWarnings("deprecation")
    default CapabilitySnapshot itemCapabilities(
            String resourceKey,
            String resourcePath,
            Object resourceId,
            StatsFieldRegistry statsFieldRegistry,
            StatsSupportConfig statsSupportConfig
    ) {
        StatsSupportConfig effective = statsSupportConfig == null
                ? StatsSupportConfig.defaults()
                : statsSupportConfig;
        return itemCapabilities(
                resourceKey,
                resourcePath,
                resourceId,
                statsFieldRegistry,
                effective.groupBy(),
                effective.timeSeries(),
                effective.distribution(),
                effective.comparison(),
                effective.inference(),
                effective.anomaly(),
                effective.simulation(),
                effective.counterfactual()
        );
    }

    /**
     * Resolve somente a disponibilidade contextual de uma operacao canonica de colecao.
     */
    default AvailabilityDecision collectionOperationAvailability(
            String resourceKey,
            String resourcePath,
            String operationId
    ) {
        return AvailabilityDecision.allowAll();
    }

    /**
     * Resolve somente a disponibilidade contextual de uma operacao canonica de item.
     */
    default AvailabilityDecision itemOperationAvailability(
            String resourceKey,
            String resourcePath,
            String operationId,
            Object resourceId
    ) {
        return AvailabilityDecision.allowAll();
    }

    /**
     * Abre um escopo limitado de disponibilidade de operacoes para um path de recurso,
     * compartilhando a fotografia estrutural e a fence final durante a montagem de links/guardas.
     */
    default <T> T withOperationAvailabilityScope(
            String resourcePath,
            java.util.function.Supplier<T> action
    ) {
        return action.get();
    }

    /**
     * Resolves only the structural operation descriptors for {@code resourcePath} from the
     * canonical OpenAPI document or installed photograph, without opening a cross-callback fence
     * or evaluating host availability rules. Safe in async threads without
     * {@code RequestContextHolder} and inside operational transactions when backed by an
     * immutable published photograph.
     */
    default java.util.Map<String, CapabilityOperation> structuralOperations(String resourcePath) {
        return java.util.Map.of();
    }
}
