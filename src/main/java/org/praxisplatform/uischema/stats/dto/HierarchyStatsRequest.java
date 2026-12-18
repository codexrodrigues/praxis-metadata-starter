package org.praxisplatform.uischema.stats.dto;

import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.stats.StatsBucketOrder;

import java.util.List;

/**
 * Contrato canonico de request para agregacoes hierarquicas single-resource
 * ({@code POST /{resource}/stats/hierarchy}).
 *
 * <p>
 * Suporta dois modos complementares sobre o mesmo recurso:
 * </p>
 * <ul>
 *   <li>{@link HierarchyStatsMode#DIMENSIONS}: rollup multi-nivel sobre {@code dimensions[]} (2..N dimensoes categoricas);</li>
 *   <li>{@link HierarchyStatsMode#ADJACENCY}: arvore pai-filho auto-referenciada sobre {@code idField} e {@code parentField}.</li>
 * </ul>
 *
 * @param <FD> tipo do filtro do recurso
 */
public record HierarchyStatsRequest<FD extends GenericFilterDTO>(
        FD filter,
        HierarchyStatsMode mode,
        List<String> dimensions,
        String idField,
        String parentField,
        String rootKey,
        Integer maxDepth,
        Integer maxNodes,
        StatsMetricRequest metric,
        List<StatsMetricRequest> metrics,
        StatsBucketOrder orderBy
) {
    /**
     * Resolve o modo efetivo de execucao a partir dos campos fornecidos.
     */
    public HierarchyStatsMode effectiveMode() {
        if (mode != null) {
            return mode;
        }
        if ((idField != null && !idField.isBlank()) || (parentField != null && !parentField.isBlank())) {
            return HierarchyStatsMode.ADJACENCY;
        }
        return HierarchyStatsMode.DIMENSIONS;
    }

    /**
     * Retorna a lista efetiva de metricas solicitadas (fallback para {@code metric}).
     */
    public List<StatsMetricRequest> effectiveMetrics() {
        if (metrics != null && !metrics.isEmpty()) {
            return List.copyOf(metrics);
        }
        return metric != null ? List.of(metric) : List.of();
    }

    /**
     * Retorna a metrica primaria efetiva ou {@code null}.
     */
    public StatsMetricRequest primaryMetric() {
        List<StatsMetricRequest> effective = effectiveMetrics();
        return effective.isEmpty() ? null : effective.get(0);
    }

    /**
     * Retorna a lista normalizada de dimensoes (trim, omitindo vazios).
     */
    public List<String> effectiveDimensions() {
        if (dimensions == null || dimensions.isEmpty()) {
            return List.of();
        }
        return dimensions.stream()
                .filter(d -> d != null && !d.isBlank())
                .map(String::trim)
                .toList();
    }
}
