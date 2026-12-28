package org.praxisplatform.uischema.service.base;

/**
 * Optional typed hook for enriching materialized response DTOs with derived read facts,
 * counters, or computed summary attributes without subclass-level boilerplate in host services.
 *
 * <p>Enrichers run after {@link AbstractBaseQueryResourceService#enrichResponses(java.util.List)}
 * and before {@code ResourceGovernanceInterceptor} masking/decoration so governance policies
 * always observe and protect the enriched representation.</p>
 *
 * @param <R> response DTO type handled by this enricher
 */
@FunctionalInterface
public interface ResourceReadFactsEnricher<R> {

    /**
     * Enriches a single response DTO for the given canonical resource key.
     *
     * @param resourceKey canonical semantic key of the owning resource
     * @param responseDto mapped response DTO (never {@code null})
     * @return enriched response DTO (must not be {@code null})
     */
    R enrich(String resourceKey, R responseDto);
}
