package org.praxisplatform.uischema.stats.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Resposta canonica de agregacao de fluxo single-resource ({@code POST /{resource}/stats/flow}).
 */
public record FlowStatsResponse(
        FlowStatsMode mode,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String sourceField,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String targetField,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        List<String> stages,
        StatsMetricRequest metric,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        List<StatsMetricRequest> metrics,
        List<FlowStatsNode> nodes,
        List<FlowStatsLink> links,
        boolean acyclic,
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
    public FlowStatsResponse {
        stages = stages == null ? null : List.copyOf(stages);
        metrics = metrics == null ? null : List.copyOf(metrics);
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        links = links == null ? List.of() : List.copyOf(links);
    }

    public List<StatsMetricRequest> effectiveMetrics() {
        if (metrics != null && !metrics.isEmpty()) {
            return List.copyOf(metrics);
        }
        return metric != null ? List.of(metric) : List.of();
    }
}
