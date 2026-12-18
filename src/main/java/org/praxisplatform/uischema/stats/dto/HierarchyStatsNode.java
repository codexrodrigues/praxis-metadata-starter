package org.praxisplatform.uischema.stats.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

/**
 * No achatado ({@code parent-id}) da resposta de {@code POST /{resource}/stats/hierarchy}.
 *
 * <p>
 * A representacao plana por {@code id}/{@code parentId} evita recursao infinita em JSON Schema /
 * OpenAPI e integra-se diretamente ao modo {@code parent-id} de {@code @praxisui/charts}
 * (Sunburst, Treemap) e {@code @praxisui/list} (Organograma).
 * </p>
 */
public record HierarchyStatsNode(
        String id,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String parentId,
        Object key,
        String label,
        int depth,
        List<String> path,
        Number value,
        long count,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Map<String, Number> values,
        boolean hasChildren,
        int childCount,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String dimensionField,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Boolean suppressed
) {
    public HierarchyStatsNode {
        path = path == null ? List.of() : List.copyOf(path);
        values = values == null ? null : Map.copyOf(values);
    }
}
