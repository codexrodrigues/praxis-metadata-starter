package org.praxisplatform.uischema.stats.dto;

/**
 * Modo de execucao de agregacoes de fluxo single-resource em {@code POST /{resource}/stats/flow}.
 */
public enum FlowStatsMode {
    /** Transicoes diretas entre dois campos ({@code sourceField -> targetField}) no mesmo recurso. */
    PAIR,
    /** Fluxo multi-estagio DAG entre 2..N dimensoes consecutivas ({@code stages[i] -> stages[i+1]}). */
    STAGES
}
