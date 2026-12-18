package org.praxisplatform.uischema.stats.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * No da resposta canonica de {@code POST /{resource}/stats/flow}.
 */
public record FlowStatsNode(
        String id,
        Object key,
        String label,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Integer stageIndex,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String stageField,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Number totalIn,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Number totalOut,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Boolean suppressed
) {
}
