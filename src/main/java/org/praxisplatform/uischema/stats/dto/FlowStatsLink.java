package org.praxisplatform.uischema.stats.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * Aresta direcionada da resposta canonica de {@code POST /{resource}/stats/flow}.
 */
public record FlowStatsLink(
        String source,
        String target,
        Object sourceKey,
        Object targetKey,
        String sourceLabel,
        String targetLabel,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Integer stageIndex,
        Number value,
        long count,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Map<String, Number> values,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Boolean suppressed
) {
    public FlowStatsLink {
        values = values == null ? null : Map.copyOf(values);
    }
}
