package org.praxisplatform.uischema.stats;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Discovery publico das dimensoes estatisticas declaradas por um recurso.
 *
 * <p>
 * Este contrato e uma projecao do {@link StatsFieldRegistry}; ele nao redefine a regra de
 * elegibilidade. Consumidores podem usar este inventario para escolher charts antes de executar
 * consultas em {@code /stats/group-by}, {@code /stats/timeseries} ou {@code /stats/distribution}.
 * </p>
 *
 * @param fields campos estatisticos elegiveis no recurso
 * @param maxDimensions numero maximo de dimensoes simultaneas suportadas em group-by
 * @param maxCells numero maximo de celulas (buckets) suportadas em consultas multidimensionais/densificadas
 * @param maxTimeSeriesWindowDays janela maxima em dias permitida para series temporais diarias ({@code DAY})
 * @param defaultMinBucketCount limiar minimo padrao de k-anonymity (LGPD) aplicado aos campos sem override proprio ({@code 0} = desabilitado por padrao)
 * @param maxInMemorySampleRows limite maximo de linhas carregadas em memoria para agregacoes que exigem ordenacao/amostragem em Java
 * @param inference indica se o endpoint {@code /stats/inference} esta ativo e suportado para o recurso
 * @param anomalies indica se o endpoint {@code /stats/anomalies} esta ativo e suportado para o recurso
 * @param simulation indica se o endpoint {@code /stats/simulation} esta ativo e suportado para o recurso
 * @param counterfactual indica se o endpoint {@code /stats/counterfactual} esta ativo e suportado para o recurso
 */
public record StatsCapability(
        List<StatsFieldCapability> fields,
        int maxDimensions,
        int maxCells,
        int maxTimeSeriesWindowDays,
        int defaultMinBucketCount,
        int maxInMemorySampleRows,
        boolean inference,
        boolean anomalies,
        boolean simulation,
        boolean counterfactual,
        boolean hierarchy,
        boolean flow,
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        List<Map<String, Object>> verifiedRecipes
) {

    public static final int DEFAULT_MAX_DIMENSIONS = 2;
    public static final int DEFAULT_MAX_CELLS = 500;
    public static final int DEFAULT_MAX_TIME_SERIES_WINDOW_DAYS = 366;
    public static final int DEFAULT_MIN_BUCKET_COUNT = 0;
    public static final int DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS = 100_000;

    public StatsCapability {
        fields = fields == null ? List.of() : List.copyOf(fields);
        maxDimensions = maxDimensions <= 0 ? DEFAULT_MAX_DIMENSIONS : maxDimensions;
        maxCells = maxCells <= 0 ? DEFAULT_MAX_CELLS : maxCells;
        maxTimeSeriesWindowDays = maxTimeSeriesWindowDays <= 0
                ? DEFAULT_MAX_TIME_SERIES_WINDOW_DAYS
                : maxTimeSeriesWindowDays;
        defaultMinBucketCount = Math.max(0, defaultMinBucketCount);
        maxInMemorySampleRows = maxInMemorySampleRows <= 0
                ? DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS
                : maxInMemorySampleRows;
        verifiedRecipes = verifiedRecipes == null ? List.of() : List.copyOf(verifiedRecipes);
    }

    public StatsCapability(
            List<StatsFieldCapability> fields,
            int maxDimensions,
            int maxCells,
            int maxTimeSeriesWindowDays,
            int defaultMinBucketCount,
            int maxInMemorySampleRows,
            boolean inference,
            boolean anomalies,
            boolean simulation,
            boolean counterfactual
    ) {
        this(
                fields,
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                maxInMemorySampleRows,
                inference,
                anomalies,
                simulation,
                counterfactual,
                false,
                false,
                List.of()
        );
    }

    public StatsCapability withVerifiedRecipes(List<Map<String, Object>> recipes) {
        return new StatsCapability(
                fields,
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                maxInMemorySampleRows,
                inference,
                anomalies,
                simulation,
                counterfactual,
                hierarchy,
                flow,
                recipes
        );
    }

    public StatsCapability(
            List<StatsFieldCapability> fields,
            int maxDimensions,
            int maxCells,
            int maxTimeSeriesWindowDays,
            int defaultMinBucketCount,
            int maxInMemorySampleRows,
            boolean inference,
            boolean anomalies
    ) {
        this(
                fields,
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                maxInMemorySampleRows,
                inference,
                anomalies,
                false,
                false
        );
    }

    public StatsCapability(
            List<StatsFieldCapability> fields,
            int maxDimensions,
            int maxCells,
            int maxTimeSeriesWindowDays,
            int defaultMinBucketCount,
            int maxInMemorySampleRows
    ) {
        this(
                fields,
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                maxInMemorySampleRows,
                false,
                false,
                false,
                false
        );
    }

    public StatsCapability(List<StatsFieldCapability> fields) {
        this(
                fields,
                DEFAULT_MAX_DIMENSIONS,
                DEFAULT_MAX_CELLS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_DAYS,
                DEFAULT_MIN_BUCKET_COUNT,
                DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS
        );
    }

    public StatsCapability(List<StatsFieldCapability> fields, int maxDimensions, int maxCells) {
        this(
                fields,
                maxDimensions,
                maxCells,
                DEFAULT_MAX_TIME_SERIES_WINDOW_DAYS,
                DEFAULT_MIN_BUCKET_COUNT,
                DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS
        );
    }

    public StatsCapability(
            List<StatsFieldCapability> fields,
            int maxDimensions,
            int maxCells,
            int maxTimeSeriesWindowDays,
            int defaultMinBucketCount
    ) {
        this(
                fields,
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS
        );
    }

    public static StatsCapability empty() {
        return new StatsCapability(
                List.of(),
                DEFAULT_MAX_DIMENSIONS,
                DEFAULT_MAX_CELLS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_DAYS,
                DEFAULT_MIN_BUCKET_COUNT,
                DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS
        );
    }

    public static StatsCapability from(StatsFieldRegistry registry) {
        if (registry == null || registry.isEmpty()) {
            return empty();
        }
        return new StatsCapability(
                registry.descriptors().stream()
                        .map(StatsFieldCapability::from)
                        .toList(),
                DEFAULT_MAX_DIMENSIONS,
                DEFAULT_MAX_CELLS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_DAYS,
                DEFAULT_MIN_BUCKET_COUNT,
                DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS
        );
    }

    /**
     * @deprecated Prefira {@link #from(StatsFieldRegistry, StatsSupportConfig)}.
     */
    @Deprecated(forRemoval = false)
    @SuppressWarnings("deprecation")
    public static StatsCapability from(
            StatsFieldRegistry registry,
            StatsSupportMode groupByStatsSupportMode,
            StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode
    ) {
        return from(
                registry,
                groupByStatsSupportMode,
                timeSeriesStatsSupportMode,
                distributionStatsSupportMode,
                DEFAULT_MAX_DIMENSIONS,
                DEFAULT_MAX_CELLS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_DAYS,
                DEFAULT_MIN_BUCKET_COUNT
        );
    }

    /**
     * @deprecated Prefira {@link #from(StatsFieldRegistry, StatsSupportConfig, int, int, int, int, int)}.
     */
    @Deprecated(forRemoval = false)
    @SuppressWarnings("deprecation")
    public static StatsCapability from(
            StatsFieldRegistry registry,
            StatsSupportMode groupByStatsSupportMode,
            StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode,
            int maxDimensions,
            int maxCells
    ) {
        return from(
                registry,
                groupByStatsSupportMode,
                timeSeriesStatsSupportMode,
                distributionStatsSupportMode,
                maxDimensions,
                maxCells,
                DEFAULT_MAX_TIME_SERIES_WINDOW_DAYS,
                DEFAULT_MIN_BUCKET_COUNT
        );
    }

    /**
     * @deprecated Prefira {@link #from(StatsFieldRegistry, StatsSupportConfig, int, int, int, int, int)}.
     */
    @Deprecated(forRemoval = false)
    @SuppressWarnings("deprecation")
    public static StatsCapability from(
            StatsFieldRegistry registry,
            StatsSupportMode groupByStatsSupportMode,
            StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode,
            int maxDimensions,
            int maxCells,
            int maxTimeSeriesWindowDays,
            int defaultMinBucketCount
    ) {
        return from(
                registry,
                groupByStatsSupportMode,
                timeSeriesStatsSupportMode,
                distributionStatsSupportMode,
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS
        );
    }

    /**
     * @deprecated Prefira {@link #from(StatsFieldRegistry, StatsSupportConfig, int, int, int, int, int)}.
     */
    @Deprecated(forRemoval = false)
    @SuppressWarnings("deprecation")
    public static StatsCapability from(
            StatsFieldRegistry registry,
            StatsSupportMode groupByStatsSupportMode,
            StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode,
            int maxDimensions,
            int maxCells,
            int maxTimeSeriesWindowDays,
            int defaultMinBucketCount,
            int maxInMemorySampleRows
    ) {
        return from(
                registry,
                groupByStatsSupportMode,
                timeSeriesStatsSupportMode,
                distributionStatsSupportMode,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                maxInMemorySampleRows
        );
    }

    /**
     * @deprecated Prefira {@link #from(StatsFieldRegistry, StatsSupportConfig, int, int, int, int, int)}.
     */
    @Deprecated(forRemoval = false)
    @SuppressWarnings("deprecation")
    public static StatsCapability from(
            StatsFieldRegistry registry,
            StatsSupportMode groupByStatsSupportMode,
            StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode,
            StatsSupportMode inferenceStatsSupportMode,
            StatsSupportMode anomalyStatsSupportMode,
            int maxDimensions,
            int maxCells,
            int maxTimeSeriesWindowDays,
            int defaultMinBucketCount,
            int maxInMemorySampleRows
    ) {
        return from(
                registry,
                groupByStatsSupportMode,
                timeSeriesStatsSupportMode,
                distributionStatsSupportMode,
                inferenceStatsSupportMode,
                anomalyStatsSupportMode,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                maxInMemorySampleRows
        );
    }

    /**
     * Projeta as capabilities estatisticas usando o contrato estruturado {@link StatsSupportConfig}.
     */
    public static StatsCapability from(
            StatsFieldRegistry registry,
            StatsSupportConfig config
    ) {
        return from(
                registry,
                config,
                DEFAULT_MAX_DIMENSIONS,
                DEFAULT_MAX_CELLS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_DAYS,
                DEFAULT_MIN_BUCKET_COUNT,
                DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS
        );
    }

    /**
     * Projeta as capabilities estatisticas com configuracao estruturada e limites operacionais explicitos.
     */
    public static StatsCapability from(
            StatsFieldRegistry registry,
            StatsSupportConfig config,
            int maxDimensions,
            int maxCells,
            int maxTimeSeriesWindowDays,
            int defaultMinBucketCount,
            int maxInMemorySampleRows
    ) {
        StatsSupportConfig effective = config == null ? StatsSupportConfig.defaults() : config;
        boolean hasFields = registry != null && !registry.isEmpty();
        long groupByEligibleCount = hasFields
                ? registry.descriptors().stream().filter(StatsFieldDescriptor::groupByEligible).count()
                : 0L;
        boolean inferenceEnabled = hasFields && effective.inference() != StatsSupportMode.DISABLED;
        boolean anomaliesEnabled = hasFields && effective.anomaly() != StatsSupportMode.DISABLED;
        boolean simulationEnabled = effective.simulation() != StatsSupportMode.DISABLED;
        boolean counterfactualEnabled = effective.counterfactual() != StatsSupportMode.DISABLED;
        boolean hierarchyEnabled = groupByEligibleCount >= 2 && effective.hierarchy() != StatsSupportMode.DISABLED;
        boolean flowEnabled = groupByEligibleCount >= 2 && effective.flow() != StatsSupportMode.DISABLED;
        if (!hasFields) {
            return new StatsCapability(
                    List.of(),
                    maxDimensions,
                    maxCells,
                    maxTimeSeriesWindowDays,
                    defaultMinBucketCount,
                    maxInMemorySampleRows,
                    false,
                    false,
                    simulationEnabled,
                    counterfactualEnabled,
                    false,
                    false,
                    List.of()
            );
        }
        boolean groupByEnabled = effective.groupBy() != StatsSupportMode.DISABLED;
        boolean timeSeriesEnabled = effective.timeSeries() != StatsSupportMode.DISABLED;
        boolean distributionEnabled = effective.distribution() != StatsSupportMode.DISABLED;
        if (!groupByEnabled && !timeSeriesEnabled && !distributionEnabled
                && !inferenceEnabled && !anomaliesEnabled
                && !simulationEnabled && !counterfactualEnabled
                && !hierarchyEnabled && !flowEnabled) {
            return new StatsCapability(
                    List.of(),
                    maxDimensions,
                    maxCells,
                    maxTimeSeriesWindowDays,
                    defaultMinBucketCount,
                    maxInMemorySampleRows,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    List.of()
            );
        }
        boolean retainAllForIntelligence = inferenceEnabled || anomaliesEnabled
                || simulationEnabled || counterfactualEnabled;
        boolean groupByLikeEnabled = groupByEnabled || hierarchyEnabled || flowEnabled;
        return new StatsCapability(
                registry.descriptors().stream()
                        .map(descriptor -> restrictDescriptor(
                                descriptor,
                                groupByLikeEnabled,
                                timeSeriesEnabled,
                                distributionEnabled
                        ))
                        .filter(descriptor -> retainAllForIntelligence
                                || descriptor.groupByEligible()
                                || descriptor.timeSeriesEligible()
                                || descriptor.distributionTermsEligible()
                                || descriptor.distributionHistogramEligible()
                                || descriptor.metricFieldEligible())
                        .map(StatsFieldCapability::from)
                        .toList(),
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                maxInMemorySampleRows,
                inferenceEnabled,
                anomaliesEnabled,
                simulationEnabled,
                counterfactualEnabled,
                hierarchyEnabled,
                flowEnabled,
                List.of()
        );
    }

    /**
     * @deprecated Prefira {@link #from(StatsFieldRegistry, StatsSupportConfig, int, int, int, int, int)}.
     */
    @Deprecated(forRemoval = false)
    public static StatsCapability from(
            StatsFieldRegistry registry,
            StatsSupportMode groupByStatsSupportMode,
            StatsSupportMode timeSeriesStatsSupportMode,
            StatsSupportMode distributionStatsSupportMode,
            StatsSupportMode inferenceStatsSupportMode,
            StatsSupportMode anomalyStatsSupportMode,
            StatsSupportMode simulationStatsSupportMode,
            StatsSupportMode counterfactualStatsSupportMode,
            int maxDimensions,
            int maxCells,
            int maxTimeSeriesWindowDays,
            int defaultMinBucketCount,
            int maxInMemorySampleRows
    ) {
        return from(
                registry,
                new StatsSupportConfig(
                        groupByStatsSupportMode,
                        timeSeriesStatsSupportMode,
                        distributionStatsSupportMode,
                        StatsSupportMode.AUTO,
                        inferenceStatsSupportMode,
                        anomalyStatsSupportMode,
                        simulationStatsSupportMode,
                        counterfactualStatsSupportMode
                ),
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                maxInMemorySampleRows
        );
    }

    private static StatsFieldDescriptor restrictDescriptor(
            StatsFieldDescriptor descriptor,
            boolean groupByEnabled,
            boolean timeSeriesEnabled,
            boolean distributionEnabled
    ) {
        boolean hasBucketMode = groupByEnabled && descriptor.groupByEligible();
        boolean hasTimeSeriesMode = timeSeriesEnabled && descriptor.timeSeriesEligible();
        boolean hasTermsMode = distributionEnabled && descriptor.distributionTermsEligible();
        boolean hasHistogramMode = distributionEnabled && descriptor.distributionHistogramEligible();
        boolean hasAnyStatsMode = hasBucketMode || hasTimeSeriesMode || hasTermsMode || hasHistogramMode;
        boolean hasMetricMode = descriptor.metricFieldEligible()
                && (groupByEnabled || timeSeriesEnabled || distributionEnabled);
        return new StatsFieldDescriptor(
                descriptor.field(),
                descriptor.keyPropertyPath(),
                descriptor.labelPropertyPath(),
                hasAnyStatsMode || hasMetricMode ? descriptor.metrics() : Set.of(),
                hasBucketMode,
                hasTimeSeriesMode,
                hasTermsMode,
                hasHistogramMode,
                hasMetricMode,
                descriptor.endPropertyPath(),
                descriptor.minBucketCount()
        );
    }
}
