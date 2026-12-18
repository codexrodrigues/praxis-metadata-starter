package org.praxisplatform.uischema.stats.dto;

import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.stats.StatsBucketOrder;

import java.util.List;

/**
 * Contrato canonico de request para agregacoes de fluxo single-resource
 * ({@code POST /{resource}/stats/flow}) destinadas a visualizacoes Sankey e Chord.
 *
 * @param <FD> tipo do filtro do recurso
 */
public record FlowStatsRequest<FD extends GenericFilterDTO>(
        FD filter,
        FlowStatsMode mode,
        String sourceField,
        String targetField,
        List<String> stages,
        StatsMetricRequest metric,
        List<StatsMetricRequest> metrics,
        Integer limit,
        StatsBucketOrder orderBy,
        Boolean excludeSelfLoops,
        Boolean allowCycles
) {
    /**
     * Resolve o modo efetivo de execucao a partir dos campos fornecidos.
     */
    public FlowStatsMode effectiveMode() {
        if (mode != null) {
            return mode;
        }
        if (stages != null && !stages.isEmpty()) {
            return FlowStatsMode.STAGES;
        }
        return FlowStatsMode.PAIR;
    }

    public List<String> effectiveStages() {
        if (stages == null || stages.isEmpty()) {
            return List.of();
        }
        return stages.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .toList();
    }

    public List<StatsMetricRequest> effectiveMetrics() {
        if (metrics != null && !metrics.isEmpty()) {
            return List.copyOf(metrics);
        }
        return metric != null ? List.of(metric) : List.of();
    }

    public StatsMetricRequest primaryMetric() {
        List<StatsMetricRequest> effective = effectiveMetrics();
        return effective.isEmpty() ? null : effective.get(0);
    }

    public boolean effectiveExcludeSelfLoops() {
        return excludeSelfLoops == null || excludeSelfLoops;
    }

    public boolean effectiveAllowCycles() {
        return Boolean.TRUE.equals(allowCycles);
    }
}
