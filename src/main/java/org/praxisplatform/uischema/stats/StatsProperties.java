package org.praxisplatform.uischema.stats;

/**
 * Runtime properties for filtered stats support.
 */
public record StatsProperties(
        boolean enabled,
        int maxBuckets,
        int maxSeriesPoints,
        StatsSupportMode defaultMode,
        int maxComparisonCandidates,
        int maxComparisonPeriodDays,
        int maxDimensions,
        int maxCells,
        int maxTimeSeriesWindowDays,
        int defaultMinBucketCount,
        int maxInMemorySampleRows,
        int maxTimeSeriesWindowWeeks,
        int maxTimeSeriesWindowMonths,
        int maxHierarchyDepth,
        int maxHierarchyNodes,
        int maxFlowStages,
        int maxFlowLinks
) {
    public static final int DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS = 100_000;
    public static final int DEFAULT_MAX_TIME_SERIES_WINDOW_WEEKS = 156;
    public static final int DEFAULT_MAX_TIME_SERIES_WINDOW_MONTHS = 120;
    public static final int DEFAULT_MAX_HIERARCHY_DEPTH = 6;
    public static final int DEFAULT_MAX_HIERARCHY_NODES = 200;
    public static final int MAX_HIERARCHY_NODES_CEILING = 500;
    public static final int DEFAULT_MAX_FLOW_STAGES = 5;
    public static final int DEFAULT_MAX_FLOW_LINKS = 200;
    public static final int MAX_FLOW_LINKS_CEILING = 500;

    public StatsProperties {
        if (maxBuckets <= 0) {
            maxBuckets = 20;
        }
        if (maxSeriesPoints <= 0) {
            maxSeriesPoints = 100;
        }
        if (maxComparisonCandidates <= 0) {
            maxComparisonCandidates = 1_000;
        }
        if (maxComparisonPeriodDays <= 0) {
            maxComparisonPeriodDays = 366;
        }
        if (maxDimensions <= 0) {
            maxDimensions = 2;
        }
        if (maxCells <= 0) {
            maxCells = 500;
        }
        if (maxTimeSeriesWindowDays <= 0) {
            maxTimeSeriesWindowDays = 366;
        }
        if (defaultMinBucketCount < 0) {
            defaultMinBucketCount = 0;
        }
        if (maxInMemorySampleRows <= 0) {
            maxInMemorySampleRows = DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS;
        }
        if (maxTimeSeriesWindowWeeks <= 0) {
            maxTimeSeriesWindowWeeks = DEFAULT_MAX_TIME_SERIES_WINDOW_WEEKS;
        }
        if (maxTimeSeriesWindowMonths <= 0) {
            maxTimeSeriesWindowMonths = DEFAULT_MAX_TIME_SERIES_WINDOW_MONTHS;
        }
        if (maxHierarchyDepth <= 0) {
            maxHierarchyDepth = DEFAULT_MAX_HIERARCHY_DEPTH;
        }
        if (maxHierarchyNodes <= 0) {
            maxHierarchyNodes = DEFAULT_MAX_HIERARCHY_NODES;
        } else if (maxHierarchyNodes > MAX_HIERARCHY_NODES_CEILING) {
            maxHierarchyNodes = MAX_HIERARCHY_NODES_CEILING;
        }
        if (maxFlowStages <= 0) {
            maxFlowStages = DEFAULT_MAX_FLOW_STAGES;
        }
        if (maxFlowLinks <= 0) {
            maxFlowLinks = DEFAULT_MAX_FLOW_LINKS;
        } else if (maxFlowLinks > MAX_FLOW_LINKS_CEILING) {
            maxFlowLinks = MAX_FLOW_LINKS_CEILING;
        }
        defaultMode = defaultMode == null ? StatsSupportMode.DISABLED : defaultMode;
    }

    public StatsProperties(
            boolean enabled,
            int maxBuckets,
            int maxSeriesPoints,
            StatsSupportMode defaultMode,
            int maxComparisonCandidates,
            int maxComparisonPeriodDays,
            int maxDimensions,
            int maxCells,
            int maxTimeSeriesWindowDays,
            int defaultMinBucketCount,
            int maxInMemorySampleRows,
            int maxTimeSeriesWindowWeeks,
            int maxTimeSeriesWindowMonths
    ) {
        this(
                enabled,
                maxBuckets,
                maxSeriesPoints,
                defaultMode,
                maxComparisonCandidates,
                maxComparisonPeriodDays,
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                maxInMemorySampleRows,
                maxTimeSeriesWindowWeeks,
                maxTimeSeriesWindowMonths,
                DEFAULT_MAX_HIERARCHY_DEPTH,
                DEFAULT_MAX_HIERARCHY_NODES,
                DEFAULT_MAX_FLOW_STAGES,
                DEFAULT_MAX_FLOW_LINKS
        );
    }

    public StatsProperties(
            boolean enabled,
            int maxBuckets,
            int maxSeriesPoints,
            StatsSupportMode defaultMode,
            int maxComparisonCandidates,
            int maxComparisonPeriodDays,
            int maxDimensions,
            int maxCells,
            int maxTimeSeriesWindowDays,
            int defaultMinBucketCount,
            int maxInMemorySampleRows
    ) {
        this(
                enabled,
                maxBuckets,
                maxSeriesPoints,
                defaultMode,
                maxComparisonCandidates,
                maxComparisonPeriodDays,
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                maxInMemorySampleRows,
                DEFAULT_MAX_TIME_SERIES_WINDOW_WEEKS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_MONTHS
        );
    }

    public StatsProperties(
            boolean enabled,
            int maxBuckets,
            int maxSeriesPoints,
            StatsSupportMode defaultMode,
            int maxComparisonCandidates,
            int maxComparisonPeriodDays,
            int maxDimensions,
            int maxCells,
            int maxTimeSeriesWindowDays,
            int defaultMinBucketCount
    ) {
        this(
                enabled,
                maxBuckets,
                maxSeriesPoints,
                defaultMode,
                maxComparisonCandidates,
                maxComparisonPeriodDays,
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_WEEKS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_MONTHS
        );
    }

    public StatsProperties(
            boolean enabled,
            int maxBuckets,
            int maxSeriesPoints,
            StatsSupportMode defaultMode,
            int maxComparisonCandidates,
            int maxComparisonPeriodDays,
            int maxDimensions,
            int maxCells
    ) {
        this(
                enabled,
                maxBuckets,
                maxSeriesPoints,
                defaultMode,
                maxComparisonCandidates,
                maxComparisonPeriodDays,
                maxDimensions,
                maxCells,
                366,
                0,
                DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_WEEKS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_MONTHS
        );
    }

    public StatsProperties(
            boolean enabled,
            int maxBuckets,
            int maxSeriesPoints,
            StatsSupportMode defaultMode,
            int maxComparisonCandidates,
            int maxComparisonPeriodDays
    ) {
        this(
                enabled,
                maxBuckets,
                maxSeriesPoints,
                defaultMode,
                maxComparisonCandidates,
                maxComparisonPeriodDays,
                2,
                500,
                366,
                0,
                DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_WEEKS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_MONTHS
        );
    }

    public StatsProperties(boolean enabled, int maxBuckets, int maxSeriesPoints, StatsSupportMode defaultMode) {
        this(
                enabled,
                maxBuckets,
                maxSeriesPoints,
                defaultMode,
                1_000,
                366,
                2,
                500,
                366,
                0,
                DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_WEEKS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_MONTHS
        );
    }

    public static StatsProperties defaults() {
        return new StatsProperties(
                false,
                20,
                100,
                StatsSupportMode.DISABLED,
                1_000,
                366,
                2,
                500,
                366,
                0,
                DEFAULT_MAX_IN_MEMORY_SAMPLE_ROWS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_WEEKS,
                DEFAULT_MAX_TIME_SERIES_WINDOW_MONTHS
        );
    }
}
