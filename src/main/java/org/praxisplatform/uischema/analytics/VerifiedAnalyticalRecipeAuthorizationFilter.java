package org.praxisplatform.uischema.analytics;

import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;

import java.util.List;

/**
 * SPI de filtragem per-request de receitas analiticas verificadas publicadas em
 * {@code GET /{resource}/capabilities}, {@code GET /{resource}/stats/capabilities} e
 * {@code GET /{resource}/stats/recipes}.
 *
 * <p>
 * Implementacoes de autorizacao (como {@code praxis-authz-starter}) usam esta SPI para ocultar
 * receitas cujas dimensoes, metricas, filtros bloqueados ou parametros ajustaveis referenciem
 * atributos negados para o chamador atual (sem jamais poluir caches globais de metadados).
 * </p>
 */
@FunctionalInterface
public interface VerifiedAnalyticalRecipeAuthorizationFilter {

    /**
     * Filtra a lista de receitas resolvidas para o chamador atual.
     *
     * @param controller instancia do controller dono do recurso
     * @param resourceKey chave semantica do recurso
     * @param resourcePath caminho base do recurso
     * @param recipes receitas candidatas ja resolvidas
     * @return lista imutavel das receitas autorizadas para o chamador atual
     */
    List<ResolvedVerifiedAnalyticalRecipe> filterAuthorizedRecipes(
            AbstractResourceQueryController<?, ?, ?> controller,
            String resourceKey,
            String resourcePath,
            List<ResolvedVerifiedAnalyticalRecipe> recipes
    );
}
