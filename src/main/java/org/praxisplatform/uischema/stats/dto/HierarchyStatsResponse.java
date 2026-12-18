package org.praxisplatform.uischema.stats.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Resposta canonica de agregacao hierarquica single-resource ({@code POST /{resource}/stats/hierarchy}).
 */
public record HierarchyStatsResponse(
        HierarchyStatsMode mode,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        List<String> dimensions,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String idField,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String parentField,
        StatsMetricRequest metric,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        List<StatsMetricRequest> metrics,
        List<HierarchyStatsNode> nodes,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Boolean suppressed,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Integer suppressedBucketCount,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Integer minBucketCount,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Long populationTotalCount,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Long suppressedPoolCount,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Boolean truncated
) {
    public HierarchyStatsResponse {
        dimensions = dimensions == null ? null : List.copyOf(dimensions);
        metrics = metrics == null ? null : List.copyOf(metrics);
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
    }

    public List<StatsMetricRequest> effectiveMetrics() {
        if (metrics != null && !metrics.isEmpty()) {
            return List.copyOf(metrics);
        }
        return metric != null ? List.of(metric) : List.of();
    }
}
