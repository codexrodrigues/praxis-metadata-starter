package org.praxisplatform.uischema.governance;

import org.praxisplatform.intelligence.contracts.spi.ResourceIntelligenceExecutor;
import org.praxisplatform.uischema.dto.OptionDTO;
import org.praxisplatform.uischema.exporting.CollectionExportField;
import org.praxisplatform.uischema.exporting.CollectionExportRequest;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.service.OptionSourceOperation;
import org.praxisplatform.uischema.options.service.OptionSourceQueryExecutor;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.praxisplatform.uischema.service.base.ResourceFilterAccessScope;
import org.praxisplatform.uischema.stats.StatsFieldRegistry;
import org.praxisplatform.uischema.stats.service.StatsQueryExecutor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;

/**
 * SPI extensivel de governanca transversal para servicos resource-oriented do starter.
 *
 * <p>Permite que starters externos (como engines de autorizacao ou auditoria) componham escopo SQL,
 * verificacao de acesso a itens, decoracao de DTOs, allowlist/autorizacao de exportacao, registro de
 * metricas analiticas e interceptacao transacional de mutacoes sem alterar metodos {@code final} nem
 * exigir overrides manuais em cada servico do host.</p>
 *
 * <p>Implementacoes podem declarar {@link org.springframework.core.annotation.Order} ou implementar
 * {@link org.springframework.core.Ordered}; os interceptors sao ordenados pelo
 * {@link org.springframework.core.annotation.AnnotationAwareOrderComparator}.</p>
 */
public interface ResourceGovernanceInterceptor {

    /**
     * Valida propriedades de ordenacao solicitadas antes da resolucao no registro de sort e da execucao SQL.
     * Deve lancar excecao de seguranca ({@code 403 Forbidden}) quando a politica proibir {@code SORT}
     * sobre um atributo sensivel, preservando precedencia de autorizacao sobre {@code 400 INVALID_SORT_FIELD}.
     */
    default void verifySortProperties(
            BaseResourceQueryService<?, ?, ?> service,
            Collection<String> sortProperties
    ) {
    }

    /**
     * Refina ou restringe o escopo de filtros SQL aplicado antes de consultas, options, stats e exportacao.
     */
    default <E> ResourceFilterAccessScope<E> customizeFilterAccessScope(
            BaseResourceQueryService<?, ?, ?> service,
            ResourceFilterAccessScope<E> baseScope
    ) {
        return baseScope;
    }

    /**
     * Valida acesso a uma entidade carregada para o {@link AccessMode} informado.
     */
    default <E> void verifyEntityAccess(
            BaseResourceQueryService<?, ?, ?> service,
            E entity,
            AccessMode mode
    ) {
    }

    /**
     * Valida acesso em lote sobre uma colecao de entidades carregadas.
     */
    default <E> void verifyEntitiesAccess(
            BaseResourceQueryService<?, ?, ?> service,
            Collection<E> entities,
            AccessMode mode
    ) {
        if (entities != null) {
            entities.forEach(entity -> verifyEntityAccess(service, entity, mode));
        }
    }

    /**
     * Decora (ou mascara) um DTO individual de resposta antes da entrega ao chamador.
     */
    default <E, R> R decorateResponse(
            BaseResourceQueryService<?, ?, ?> service,
            E entity,
            R dto,
            String surfaceOrOperation
    ) {
        return dto;
    }

    /**
     * Decora (ou mascara) um lote de DTOs de resposta ja enriquecidos.
     */
    default <R> List<R> decorateResponses(
            BaseResourceQueryService<?, ?, ?> service,
            List<R> dtos,
            String surfaceOrOperation
    ) {
        return dtos;
    }

    /**
     * Filtra ou ajusta a allowlist efetiva de campos exportaveis do recurso.
     */
    default List<CollectionExportField> filterExportFields(
            BaseResourceQueryService<?, ?, ?> service,
            List<CollectionExportField> fields
    ) {
        return fields;
    }

    /**
     * Autoriza a execucao de uma exportacao antes da leitura paginada de linhas.
     */
    default void authorizeExport(
            BaseResourceQueryService<?, ?, ?> service,
            CollectionExportRequest<?> request
    ) {
    }

    /**
     * Envolve a execucao completa de consultas filtradas de colecao ({@code filter},
     * {@code filterByCursor} e {@code locate}), permitindo extrair usos de campos de filtro e
     * ordenacao ({@code FilterDTO} + {@code Pageable}/{@code Sort}) e estabelecer checkpoints de
     * contexto antes da resolucao do escopo SQL.
     */
    default <T> T executeFilter(
            BaseResourceQueryService<?, ?, ?> service,
            String operation,
            Object filterPayload,
            Pageable pageable,
            Sort sort,
            Supplier<T> invocation
    ) {
        return invocation.get();
    }

    /**
     * Envolve a execucao completa dos endpoints genericos de opcoes ({@code /options/filter} e
     * {@code /options/by-ids}), permitindo estabelecer checkpoints de contexto e escopo de filtros
     * e ordenacoes antes da resolucao do acesso.
     */
    default <T> T executeOptions(
            BaseResourceQueryService<?, ?, ?> service,
            String operation,
            Object filterPayload,
            Sort sort,
            Supplier<T> invocation
    ) {
        return invocation.get();
    }

    /**
     * Envolve a execucao completa de uma consulta ou hidratacao de {@code option-sources},
     * permitindo estabelecer checkpoints de contexto e escopo de campos antes da resolucao do acesso.
     */
    default <T> T executeOptionSource(
            BaseResourceQueryService<?, ?, ?> service,
            OptionSourceDescriptor descriptor,
            OptionSourceOperation operation,
            Object filterPayload,
            Sort sort,
            Supplier<T> invocation
    ) {
        return invocation.get();
    }

    /**
     * Decora ou envolve o {@link OptionSourceQueryExecutor} utilizado para executar fontes nomeadas
     * de lookup vinculadas a este servico.
     */
    default OptionSourceQueryExecutor wrapOptionSourceQueryExecutor(
            BaseResourceQueryService<?, ?, ?> service,
            OptionSourceQueryExecutor executor
    ) {
        return executor;
    }

    /**
     * Decora (ou mascara) opcoes leves produzidas por endpoints genericos de opcoes
     * ({@code /options/filter} e {@code /options/by-ids}).
     */
    default <E, ID> List<OptionDTO<ID>> decorateOptions(
            BaseResourceQueryService<?, ?, ?> service,
            List<E> entities,
            List<OptionDTO<ID>> options,
            String operation
    ) {
        return options;
    }

    /**
     * Filtra ou ajusta os descritores analiticos visiveis e consultaveis em {@code /stats/*}.
     */
    default StatsFieldRegistry filterStatsRegistry(
            BaseResourceQueryService<?, ?, ?> service,
            StatsFieldRegistry registry
    ) {
        return registry;
    }

    /**
     * Decora ou envolve o {@link StatsQueryExecutor} utilizado para executar consultas analiticas
     * ({@code groupByStats}, {@code timeSeriesStats}, {@code distributionStats} e
     * {@code comparisonStats}) vinculadas a este servico.
     */
    default StatsQueryExecutor wrapStatsQueryExecutor(
            BaseResourceQueryService<?, ?, ?> service,
            StatsQueryExecutor executor
    ) {
        return executor;
    }

    /**
     * Decora ou envolve o {@link ResourceIntelligenceExecutor} utilizado para executar os eixos
     * de Intelligence Stats ({@code inferenceStats}, {@code anomalyScanStats},
     * {@code stochasticSimulationStats} e {@code counterfactualStats}, incluindo submissao de jobs)
     * vinculados a este servico.
     */
    default ResourceIntelligenceExecutor wrapResourceIntelligenceExecutor(
            BaseResourceQueryService<?, ?, ?> service,
            ResourceIntelligenceExecutor executor
    ) {
        return executor;
    }

    /**
     * Executado na mesma transacao imediatamente antes da persistencia (save/delete) da mutacao.
     */
    default <E> void beforeMutation(
            BaseResourceQueryService<?, ?, ?> service,
            MutationContext mutationContext,
            E candidate,
            E previous
    ) {
    }

    /**
     * Validacao nao persistente executada durante avaliacao ou pre-checagem de mutacao em lote
     * antes da persistencia definitiva.
     */
    default <E> void verifyBulkCandidateMutation(
            BaseResourceQueryService<?, ?, ?> service,
            MutationContext mutationContext,
            E candidate,
            E previous
    ) {
    }

    /**
     * Validacao nao persistente executada durante avaliacao ou pre-checagem de mutacao em lote
     * antes da persistencia definitiva, informando se a etapa e um dry-run ({@code EVALUATION}) ou
     * uma pre-checagem de confirmacao ({@code CONFIRMATION}).
     */
    default <E> void verifyBulkCandidateMutation(
            BaseResourceQueryService<?, ?, ?> service,
            MutationContext mutationContext,
            E candidate,
            E previous,
            boolean dryRun
    ) {
        verifyBulkCandidateMutation(service, mutationContext, candidate, previous);
    }

    /**
     * Executado na mesma transacao apos persistencia/hooks e antes do commit final.
     */
    default <E> void afterMutationBeforeCommit(
            BaseResourceQueryService<?, ?, ?> service,
            MutationContext mutationContext,
            E persistedEntity
    ) {
    }
}
