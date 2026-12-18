package org.praxisplatform.uischema.stats.dto;

/**
 * Modo de execucao de agregacoes hierarquicas single-resource em {@code POST /{resource}/stats/hierarchy}.
 */
public enum HierarchyStatsMode {
    /** Rollup multi-nivel sobre 2..N dimensoes categoricas do mesmo recurso (ex.: departamento -> cargo). */
    DIMENSIONS,
    /** Arvore de adjacencia auto-referenciada (pai -> filho) sobre {@code idField} e {@code parentField}. */
    ADJACENCY
}
