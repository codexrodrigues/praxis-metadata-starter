package org.praxisplatform.uischema.governance;

import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.capability.AvailabilityDecision;
import org.praxisplatform.uischema.capability.CompositeResourceOperationAvailabilityEvaluator;
import org.praxisplatform.uischema.capability.NoOpResourceOperationAvailabilityProvider;
import org.praxisplatform.uischema.capability.ResourceOperationAvailabilityContext;
import org.praxisplatform.uischema.capability.ResourceOperationAvailabilityProvider;
import org.praxisplatform.uischema.capability.ResourceOperationAvailabilityRule;
import org.praxisplatform.uischema.configuration.OpenApiUiSchemaAutoConfiguration;
import org.praxisplatform.uischema.dto.CursorPage;
import org.praxisplatform.uischema.dto.OptionDTO;
import org.praxisplatform.uischema.exporting.CollectionExportField;
import org.praxisplatform.uischema.exporting.CollectionExportFormat;
import org.praxisplatform.uischema.exporting.CollectionExportRequest;
import org.praxisplatform.uischema.exporting.CollectionExportScope;
import org.praxisplatform.uischema.exporting.CsvCollectionExportEngine;
import org.praxisplatform.uischema.exporting.DefaultCollectionExportExecutor;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.mapper.base.ResourceMapper;
import org.praxisplatform.uischema.options.LookupFilterRequest;
import org.praxisplatform.uischema.options.OptionSourceByIdsRequest;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.OptionSourceFilterRequest;
import org.praxisplatform.uischema.options.OptionSourcePolicy;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.options.OptionSourceType;
import org.praxisplatform.uischema.options.service.OptionSourceOperation;
import org.praxisplatform.uischema.options.service.OptionSourceQueryExecutor;
import org.praxisplatform.uischema.repository.base.BaseCrudRepository;
import org.praxisplatform.uischema.service.base.AbstractBaseResourceService;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.praxisplatform.uischema.service.base.ResourceFilterAccessScope;
import org.praxisplatform.uischema.stats.ComparisonPeriodMode;
import org.praxisplatform.uischema.stats.ComparisonPeriodPreset;
import org.praxisplatform.uischema.stats.DistributionMode;
import org.praxisplatform.uischema.stats.StatsBucketOrder;
import org.praxisplatform.uischema.stats.StatsEligibility;
import org.praxisplatform.uischema.stats.StatsFieldDescriptor;
import org.praxisplatform.uischema.stats.StatsFieldRegistry;
import org.praxisplatform.uischema.stats.StatsMetric;
import org.praxisplatform.uischema.stats.StatsProperties;
import org.praxisplatform.uischema.stats.StatsSupportMode;
import org.praxisplatform.uischema.stats.TimeSeriesGranularity;
import org.praxisplatform.uischema.stats.dto.ComparisonPeriodRequest;
import org.praxisplatform.uischema.stats.dto.ComparisonPeriodWindow;
import org.praxisplatform.uischema.stats.dto.ComparisonStatsRequest;
import org.praxisplatform.uischema.stats.dto.ComparisonStatsResponse;
import org.praxisplatform.uischema.stats.dto.DistributionStatsRequest;
import org.praxisplatform.uischema.stats.dto.DistributionStatsResponse;
import org.praxisplatform.uischema.stats.dto.GroupByBucket;
import org.praxisplatform.uischema.stats.dto.GroupByStatsRequest;
import org.praxisplatform.uischema.stats.dto.GroupByStatsResponse;
import org.praxisplatform.uischema.stats.dto.StatsMetricRequest;
import org.praxisplatform.uischema.stats.dto.TimeSeriesStatsRequest;
import org.praxisplatform.uischema.stats.dto.TimeSeriesStatsResponse;
import org.praxisplatform.uischema.stats.service.ResolvedStatsDimension;
import org.praxisplatform.uischema.stats.service.ResolvedStatsMetric;
import org.praxisplatform.uischema.stats.service.StatsQueryExecutor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.Ordered;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ResourceGovernanceInterceptorAndAvailabilityTest {

    @Test
    void governanceInterceptorsAreOrderedAndInvokeAllTenHooksAcrossReadsExportsStatsAndMutations() {
        @SuppressWarnings("unchecked")
        BaseCrudRepository<SampleEntity, Long> repository = mock(BaseCrudRepository.class);
        SampleEntity entityOne = new SampleEntity(1L, "Alice", "PUBLIC");
        SampleEntity entityTwo = new SampleEntity(2L, "Bob", "RESTRICTED");

        when(repository.findById(1L)).thenReturn(Optional.of(entityOne));
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(entityOne), PageRequest.of(0, 10), 1));
        when(repository.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of(entityOne));
        when(repository.save(any(SampleEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        List<String> events = new ArrayList<>();
        AtomicReference<MutationContext> capturedMutationContext = new AtomicReference<>();
        AtomicReference<SampleEntity> capturedPrevious = new AtomicReference<>();

        class SecondInterceptor implements ResourceGovernanceInterceptor, Ordered {
            @Override
            public int getOrder() {
                return 20;
            }

            @Override
            public <E> ResourceFilterAccessScope<E> customizeFilterAccessScope(
                    BaseResourceQueryService<?, ?, ?> service,
                    ResourceFilterAccessScope<E> baseScope
            ) {
                events.add("scope-2");
                return ResourceFilterAccessScope.restricted((root, query, cb) -> cb.conjunction());
            }

            @Override
            public <E> void verifyEntityAccess(
                    BaseResourceQueryService<?, ?, ?> service,
                    E entity,
                    AccessMode mode
            ) {
                events.add("verify-" + mode.name() + "-2");
                if (entity instanceof SampleEntity s && "RESTRICTED".equals(s.classification)) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN, "restricted");
                }
            }

            @Override
            public <E, R> R decorateResponse(
                    BaseResourceQueryService<?, ?, ?> service,
                    E entity,
                    R dto,
                    String surfaceOrOperation
            ) {
                events.add("decorateItem-" + surfaceOrOperation + "-2");
                if (dto instanceof SampleDto d) {
                    return (R) new SampleDto(d.id, d.name + "[masked]", d.classification);
                }
                return dto;
            }

            @Override
            public <R> List<R> decorateResponses(
                    BaseResourceQueryService<?, ?, ?> service,
                    List<R> dtos,
                    String surfaceOrOperation
            ) {
                events.add("decorateBatch-" + surfaceOrOperation + "-2");
                return dtos;
            }

            @Override
            public List<CollectionExportField> filterExportFields(
                    BaseResourceQueryService<?, ?, ?> service,
                    List<CollectionExportField> fields
            ) {
                events.add("filterExportFields-2");
                return fields.stream().filter(f -> !"classification".equals(f.key())).toList();
            }

            @Override
            public void authorizeExport(
                    BaseResourceQueryService<?, ?, ?> service,
                    CollectionExportRequest<?> request
            ) {
                events.add("authorizeExport-2");
            }

            @Override
            public StatsFieldRegistry filterStatsRegistry(
                    BaseResourceQueryService<?, ?, ?> service,
                    StatsFieldRegistry registry
            ) {
                events.add("filterStats-2");
                return StatsFieldRegistry.empty();
            }

            @Override
            public <E> void beforeMutation(
                    BaseResourceQueryService<?, ?, ?> service,
                    MutationContext mutationContext,
                    E candidate,
                    E previous
            ) {
                events.add("beforeMutation-" + mutationContext.kind().name() + "-2");
                capturedMutationContext.set(mutationContext);
                capturedPrevious.set((SampleEntity) previous);
            }

            @Override
            public <E> void afterMutationBeforeCommit(
                    BaseResourceQueryService<?, ?, ?> service,
                    MutationContext mutationContext,
                    E persistedEntity
            ) {
                events.add("afterMutation-" + mutationContext.kind().name() + "-2");
            }
        }

        class FirstInterceptor implements ResourceGovernanceInterceptor, Ordered {
            @Override
            public int getOrder() {
                return 10;
            }

            @Override
            public <E> ResourceFilterAccessScope<E> customizeFilterAccessScope(
                    BaseResourceQueryService<?, ?, ?> service,
                    ResourceFilterAccessScope<E> baseScope
            ) {
                events.add("scope-1");
                return baseScope;
            }

            @Override
            public <E> void verifyEntitiesAccess(
                    BaseResourceQueryService<?, ?, ?> service,
                    Collection<E> entities,
                    AccessMode mode
            ) {
                events.add("verifyBatch-" + mode.name() + "-1");
                ResourceGovernanceInterceptor.super.verifyEntitiesAccess(service, entities, mode);
            }
        }

        SampleService service = new SampleService(repository);
        service.setResourceGovernanceInterceptors(List.of(new SecondInterceptor(), new FirstInterceptor()));
        DefaultCollectionExportExecutor exportExecutor = new DefaultCollectionExportExecutor(
                List.of(new CsvCollectionExportEngine()));
        org.springframework.test.util.ReflectionTestUtils.setField(service, "collectionExportExecutor", exportExecutor);

        // 1. Read single item + verify order 10 then 20
        var found = service.findById(1L);
        assertThat(found.body().name).isEqualTo("Alice[masked]");
        assertThat(events).contains("verify-READ-2", "decorateItem-findById-2", "decorateBatch-findById-2");

        // 2. Filter collection checks scope-1 before scope-2 and batch verify + decorate
        events.clear();
        var page = service.filter(new SampleFilter(), PageRequest.of(0, 10), List.of());
        assertThat(page.getContent()).singleElement().extracting(dto -> dto.name).isEqualTo("Alice[masked]");
        assertThat(events.indexOf("scope-1")).isLessThan(events.indexOf("scope-2"));
        assertThat(events).contains("verifyBatch-READ-1", "decorateItem-filter-2", "decorateBatch-filter-2");

        // 3. Stats filtering hides stats when governance empties registry
        assertThat(service.getGroupByStatsSupportMode()).isEqualTo(StatsSupportMode.DISABLED);
        assertThat(events).contains("filterStats-2");

        // 4. Export hooks: filterExportFields removes classification, authorizeExport runs, READ/EXPORT verify runs
        events.clear();
        var exportResult = service.exportCollection(new CollectionExportRequest<SampleFilter>(
                "table", "sample", "/api/workforce/sample",
                CollectionExportFormat.CSV, CollectionExportScope.ALL, null,
                List.of(), new SampleFilter(), null, null, Map.of(),
                true, true, 10, null, null, null, Map.of()
        ));
        assertThat(exportResult.rowCount()).isEqualTo(1);
        assertThat(new String(exportResult.content())).doesNotContain("Classification");
        assertThat(events).contains("authorizeExport-2", "filterExportFields-2", "verifyBatch-EXPORT-1", "decorateItem-export-2");

        // 5. Mutations invoke beforeMutation & afterMutationBeforeCommit with previous snapshot
        events.clear();
        service.create(new SampleDto(null, "Carol", "PUBLIC"));
        assertThat(events).contains("beforeMutation-CREATE-2", "afterMutation-CREATE-2");

        events.clear();
        service.update(1L, new SampleDto(1L, "Alice Updated", "PUBLIC"));
        assertThat(events).contains("verify-WRITE-2", "beforeMutation-UPDATE-2", "afterMutation-UPDATE-2");
        assertThat(capturedMutationContext.get().kind()).isEqualTo(MutationKind.UPDATE);
        assertThat(capturedPrevious.get().name).isEqualTo("Alice");

        events.clear();
        service.deleteById(1L);
        assertThat(events).contains("verify-DELETE-2", "beforeMutation-DELETE-2", "afterMutation-DELETE-2");

        // 6. Access denial from verifyEntityAccess rejects restricted record
        when(repository.findById(2L)).thenReturn(Optional.of(entityTwo));
        assertThatThrownBy(() -> service.findById(2L))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("restricted");
        assertThat(CursorPage.class).isNotNull();
    }

    @Test
    void optionSourceAndGenericOptionInterceptorsPreserveOrderAndWrapScopeAndExecutor() {
        @SuppressWarnings("unchecked")
        BaseCrudRepository<SampleEntity, Long> repository = mock(BaseCrudRepository.class);
        SampleEntity entityOne = new SampleEntity(1L, "Alice", "PUBLIC");
        SampleEntity entityTwo = new SampleEntity(2L, "Bob", "INTERNAL");

        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(entityOne, entityTwo), PageRequest.of(0, 10), 2));
        when(repository.findAllById(any()))
                .thenReturn(List.of(entityTwo, entityOne));

        List<String> events = new ArrayList<>();

        OptionSourceQueryExecutor baseExecutor = new OptionSourceQueryExecutor() {
            @Override
            public <E> Page<OptionDTO<Object>> filterOptions(
                    EntityManager entityManager,
                    Class<E> entityClass,
                    Specification<E> specification,
                    Object filterPayload,
                    OptionSourceDescriptor descriptor,
                    String search,
                    List<LookupFilterRequest> filters,
                    String sortKey,
                    Pageable pageable,
                    Collection<Object> includeIds
            ) {
                events.add("rawExecutor-filter");
                return new PageImpl<>(List.of(new OptionDTO<>(1L, "Alice", Map.of())), pageable, 1);
            }

            @Override
            public <E> Page<OptionDTO<Object>> filterOptions(
                    EntityManager entityManager,
                    Class<E> entityClass,
                    Specification<E> specification,
                    Object filterPayload,
                    OptionSourceDescriptor descriptor,
                    String search,
                    String searchStrategy,
                    List<LookupFilterRequest> filters,
                    String sortKey,
                    Pageable pageable,
                    Collection<Object> includeIds
            ) {
                events.add("rawExecutor-filter");
                return new PageImpl<>(List.of(new OptionDTO<>(1L, "Alice", Map.of())), pageable, 1);
            }

            @Override
            public <E> List<OptionDTO<Object>> byIdsOptions(
                    EntityManager entityManager,
                    Class<E> entityClass,
                    OptionSourceDescriptor descriptor,
                    Collection<Object> ids
            ) {
                events.add("rawExecutor-byIds-simple");
                return List.of(new OptionDTO<>(1L, "Alice", Map.of()));
            }

            @Override
            public <E> List<OptionDTO<Object>> byIdsOptions(
                    EntityManager entityManager,
                    Class<E> entityClass,
                    Specification<E> specification,
                    Object filterPayload,
                    OptionSourceDescriptor descriptor,
                    List<LookupFilterRequest> filters,
                    Collection<Object> ids
            ) {
                events.add("rawExecutor-byIds");
                return List.of(new OptionDTO<>(1L, "Alice", Map.of()));
            }
        };

        class FirstOptionInterceptor implements ResourceGovernanceInterceptor, Ordered {
            @Override
            public int getOrder() {
                return 10;
            }

            @Override
            public <E> ResourceFilterAccessScope<E> customizeFilterAccessScope(
                    BaseResourceQueryService<?, ?, ?> service,
                    ResourceFilterAccessScope<E> baseScope
            ) {
                events.add("scope-1");
                return ResourceFilterAccessScope.restricted((root, query, cb) -> cb.conjunction());
            }

            @Override
            public <E> void verifyEntitiesAccess(
                    BaseResourceQueryService<?, ?, ?> service,
                    Collection<E> entities,
                    AccessMode mode
            ) {
                events.add("verifyEntitiesAccess-1-" + mode.name() + "-" + entities.size());
            }

            @Override
            public <T> T executeOptions(
                    BaseResourceQueryService<?, ?, ?> service,
                    String operation,
                    Object filterPayload,
                    Sort sort,
                    Supplier<T> invocation
            ) {
                String sortLabel = sort != null && sort.isSorted() ? sort.iterator().next().getProperty() : "unsorted";
                events.add("executeOptions-enter-1-" + operation + "-" + sortLabel);
                try {
                    return invocation.get();
                } finally {
                    events.add("executeOptions-exit-1-" + operation);
                }
            }

            @Override
            public <T> T executeOptionSource(
                    BaseResourceQueryService<?, ?, ?> service,
                    OptionSourceDescriptor descriptor,
                    OptionSourceOperation operation,
                    Object filterPayload,
                    Sort sort,
                    Supplier<T> invocation
            ) {
                events.add("executeOptionSource-enter-1-" + operation.name());
                try {
                    return invocation.get();
                } finally {
                    events.add("executeOptionSource-exit-1-" + operation.name());
                }
            }

            @Override
            public OptionSourceQueryExecutor wrapOptionSourceQueryExecutor(
                    BaseResourceQueryService<?, ?, ?> service,
                    OptionSourceQueryExecutor executor
            ) {
                return new OptionSourceQueryExecutor() {
                    @Override
                    public <E> Page<OptionDTO<Object>> filterOptions(
                            EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                            Object filterPayload, OptionSourceDescriptor descriptor, String search,
                            List<LookupFilterRequest> filters, String sortKey, Pageable pageable, Collection<Object> includeIds
                    ) {
                        events.add("wrapped1-filter");
                        return executor.filterOptions(entityManager, entityClass, specification, filterPayload,
                                descriptor, search, filters, sortKey, pageable, includeIds);
                    }

                    @Override
                    public <E> Page<OptionDTO<Object>> filterOptions(
                            EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                            Object filterPayload, OptionSourceDescriptor descriptor, String search, String searchStrategy,
                            List<LookupFilterRequest> filters, String sortKey, Pageable pageable, Collection<Object> includeIds
                    ) {
                        events.add("wrapped1-filter");
                        return executor.filterOptions(entityManager, entityClass, specification, filterPayload,
                                descriptor, search, searchStrategy, filters, sortKey, pageable, includeIds);
                    }

                    @Override
                    public <E> List<OptionDTO<Object>> byIdsOptions(
                            EntityManager entityManager, Class<E> entityClass, OptionSourceDescriptor descriptor, Collection<Object> ids
                    ) {
                        events.add("wrapped1-byIds-simple");
                        return executor.byIdsOptions(entityManager, entityClass, descriptor, ids);
                    }

                    @Override
                    public <E> List<OptionDTO<Object>> byIdsOptions(
                            EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                            Object filterPayload, OptionSourceDescriptor descriptor, List<LookupFilterRequest> filters, Collection<Object> ids
                    ) {
                        events.add("wrapped1-byIds");
                        return executor.byIdsOptions(entityManager, entityClass, specification, filterPayload, descriptor, filters, ids);
                    }
                };
            }

            @Override
            public <E, ID> List<OptionDTO<ID>> decorateOptions(
                    BaseResourceQueryService<?, ?, ?> service,
                    List<E> entities,
                    List<OptionDTO<ID>> options,
                    String operation
            ) {
                events.add("decorateOptions-1-" + operation + "-" + entities.size());
                return options.stream()
                        .map(o -> new OptionDTO<>(o.id(), o.label() + "[g1]", o.extra()))
                        .toList();
            }
        }

        class SecondOptionInterceptor implements ResourceGovernanceInterceptor, Ordered {
            @Override
            public int getOrder() {
                return 20;
            }

            @Override
            public <E> ResourceFilterAccessScope<E> customizeFilterAccessScope(
                    BaseResourceQueryService<?, ?, ?> service,
                    ResourceFilterAccessScope<E> baseScope
            ) {
                events.add("scope-2");
                return baseScope;
            }

            @Override
            public <T> T executeOptions(
                    BaseResourceQueryService<?, ?, ?> service,
                    String operation,
                    Object filterPayload,
                    Sort sort,
                    Supplier<T> invocation
            ) {
                String sortLabel = sort != null && sort.isSorted() ? sort.iterator().next().getProperty() : "unsorted";
                events.add("executeOptions-enter-2-" + operation + "-" + sortLabel);
                try {
                    return invocation.get();
                } finally {
                    events.add("executeOptions-exit-2-" + operation);
                }
            }

            @Override
            public <T> T executeOptionSource(
                    BaseResourceQueryService<?, ?, ?> service,
                    OptionSourceDescriptor descriptor,
                    OptionSourceOperation operation,
                    Object filterPayload,
                    Sort sort,
                    Supplier<T> invocation
            ) {
                events.add("executeOptionSource-enter-2-" + operation.name());
                try {
                    return invocation.get();
                } finally {
                    events.add("executeOptionSource-exit-2-" + operation.name());
                }
            }

            @Override
            public OptionSourceQueryExecutor wrapOptionSourceQueryExecutor(
                    BaseResourceQueryService<?, ?, ?> service,
                    OptionSourceQueryExecutor executor
            ) {
                return new OptionSourceQueryExecutor() {
                    @Override
                    public <E> Page<OptionDTO<Object>> filterOptions(
                            EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                            Object filterPayload, OptionSourceDescriptor descriptor, String search,
                            List<LookupFilterRequest> filters, String sortKey, Pageable pageable, Collection<Object> includeIds
                    ) {
                        events.add("wrapped2-filter");
                        Page<OptionDTO<Object>> page = executor.filterOptions(entityManager, entityClass, specification,
                                filterPayload, descriptor, search, filters, sortKey, pageable, includeIds);
                        return new PageImpl<>(
                                page.getContent().stream().map(o -> new OptionDTO<>(o.id(), o.label() + "[w2]", o.extra())).toList(),
                                page.getPageable(),
                                page.getTotalElements()
                        );
                    }

                    @Override
                    public <E> Page<OptionDTO<Object>> filterOptions(
                            EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                            Object filterPayload, OptionSourceDescriptor descriptor, String search, String searchStrategy,
                            List<LookupFilterRequest> filters, String sortKey, Pageable pageable, Collection<Object> includeIds
                    ) {
                        events.add("wrapped2-filter");
                        Page<OptionDTO<Object>> page = executor.filterOptions(entityManager, entityClass, specification,
                                filterPayload, descriptor, search, searchStrategy, filters, sortKey, pageable, includeIds);
                        return new PageImpl<>(
                                page.getContent().stream().map(o -> new OptionDTO<>(o.id(), o.label() + "[w2]", o.extra())).toList(),
                                page.getPageable(),
                                page.getTotalElements()
                        );
                    }

                    @Override
                    public <E> List<OptionDTO<Object>> byIdsOptions(
                            EntityManager entityManager, Class<E> entityClass, OptionSourceDescriptor descriptor, Collection<Object> ids
                    ) {
                        events.add("wrapped2-byIds-simple");
                        return executor.byIdsOptions(entityManager, entityClass, descriptor, ids);
                    }

                    @Override
                    public <E> List<OptionDTO<Object>> byIdsOptions(
                            EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                            Object filterPayload, OptionSourceDescriptor descriptor, List<LookupFilterRequest> filters, Collection<Object> ids
                    ) {
                        events.add("wrapped2-byIds");
                        return executor.byIdsOptions(entityManager, entityClass, specification, filterPayload, descriptor, filters, ids).stream()
                                .map(o -> new OptionDTO<>(o.id(), o.label() + "[w2]", o.extra()))
                                .toList();
                    }
                };
            }

            @Override
            public <E, ID> List<OptionDTO<ID>> decorateOptions(
                    BaseResourceQueryService<?, ?, ?> service,
                    List<E> entities,
                    List<OptionDTO<ID>> options,
                    String operation
            ) {
                events.add("decorateOptions-2-" + operation + "-" + entities.size());
                return options.stream()
                        .map(o -> new OptionDTO<>(o.id(), o.label() + "[g2]", o.extra()))
                        .toList();
            }
        }

        OptionSourceDescriptor descriptor = new OptionSourceDescriptor(
                "sampleLookup",
                OptionSourceType.LIGHT_LOOKUP,
                "/api/workforce/sample",
                "sampleId",
                "name",
                "name",
                "id",
                List.of(),
                OptionSourcePolicy.defaults()
        );
        SampleService service = new SampleService(repository) {
            @Override
            public Sort getDefaultSort() {
                return Sort.by("name");
            }

            @Override
            public OptionSourceRegistry getDeclaredOptionSourceRegistry() {
                return OptionSourceRegistry.builder().add(SampleEntity.class, descriptor).build();
            }
        };
        service.setResourceGovernanceInterceptors(List.of(new SecondOptionInterceptor(), new FirstOptionInterceptor()));
        org.springframework.test.util.ReflectionTestUtils.setField(service, "optionSourceQueryExecutor", baseExecutor);

        Page<OptionDTO<Object>> sourceFiltered = service.filterOptionSourceOptions(
                "sampleLookup",
                new OptionSourceFilterRequest<>(new SampleFilter(), List.of(), null, null, null),
                PageRequest.of(0, 10)
        );
        assertThat(sourceFiltered.getContent()).singleElement().extracting(OptionDTO::label).isEqualTo("Alice[w2]");
        assertThat(events).containsExactly(
                "executeOptionSource-enter-1-FILTER",
                "executeOptionSource-enter-2-FILTER",
                "scope-1",
                "scope-2",
                "wrapped2-filter",
                "wrapped1-filter",
                "rawExecutor-filter",
                "executeOptionSource-exit-2-FILTER",
                "executeOptionSource-exit-1-FILTER"
        );

        events.clear();
        List<OptionDTO<Object>> sourceByIdsSimple = service.byIdsOptionSourceOptions("sampleLookup", List.of(1L));
        assertThat(sourceByIdsSimple).singleElement().extracting(OptionDTO::label).isEqualTo("Alice[w2]");
        assertThat(events).containsExactly(
                "executeOptionSource-enter-1-BY_IDS",
                "executeOptionSource-enter-2-BY_IDS",
                "scope-1",
                "scope-2",
                "wrapped2-byIds",
                "wrapped1-byIds",
                "rawExecutor-byIds",
                "executeOptionSource-exit-2-BY_IDS",
                "executeOptionSource-exit-1-BY_IDS"
        );

        events.clear();
        List<OptionDTO<Object>> sourceByIdsRequest = service.byIdsOptionSourceOptions(
                "sampleLookup",
                new OptionSourceByIdsRequest<>(new SampleFilter(), List.of(), List.of(1L))
        );
        assertThat(sourceByIdsRequest).singleElement().extracting(OptionDTO::label).isEqualTo("Alice[w2]");
        assertThat(events).containsExactly(
                "executeOptionSource-enter-1-BY_IDS",
                "executeOptionSource-enter-2-BY_IDS",
                "scope-1",
                "scope-2",
                "wrapped2-byIds",
                "wrapped1-byIds",
                "rawExecutor-byIds",
                "executeOptionSource-exit-2-BY_IDS",
                "executeOptionSource-exit-1-BY_IDS"
        );

        events.clear();
        Page<OptionDTO<Long>> genericFiltered = service.filterOptions(new SampleFilter(), PageRequest.of(0, 10));
        assertThat(genericFiltered.getContent()).extracting(OptionDTO::label)
                .containsExactly("Alice[g1][g2]", "Bob[g1][g2]");
        assertThat(events).containsExactly(
                "executeOptions-enter-1-filterOptions-name",
                "executeOptions-enter-2-filterOptions-name",
                "scope-1",
                "scope-2",
                "verifyEntitiesAccess-1-READ-2",
                "decorateOptions-1-filterOptions-2",
                "decorateOptions-2-filterOptions-2",
                "executeOptions-exit-2-filterOptions",
                "executeOptions-exit-1-filterOptions"
        );

        events.clear();
        List<OptionDTO<Long>> genericByIds = service.byIdsOptions(List.of(1L, 2L));
        assertThat(genericByIds).extracting(OptionDTO::id).containsExactly(1L, 2L);
        assertThat(genericByIds).extracting(OptionDTO::label)
                .containsExactly("Alice[g1][g2]", "Bob[g1][g2]");
        assertThat(events).containsExactly(
                "executeOptions-enter-1-byIdsOptions-unsorted",
                "executeOptions-enter-2-byIdsOptions-unsorted",
                "verifyEntitiesAccess-1-READ-2",
                "decorateOptions-1-byIdsOptions-2",
                "decorateOptions-2-byIdsOptions-2",
                "executeOptions-exit-2-byIdsOptions",
                "executeOptions-exit-1-byIdsOptions"
        );

        events.clear();
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 10), 0));
        Page<OptionDTO<Long>> emptyFiltered = service.filterOptions(new SampleFilter(), PageRequest.of(0, 10));
        assertThat(emptyFiltered.getContent()).isEmpty();
        assertThat(events).containsExactly(
                "executeOptions-enter-1-filterOptions-name",
                "executeOptions-enter-2-filterOptions-name",
                "scope-1",
                "scope-2",
                "decorateOptions-1-filterOptions-0",
                "decorateOptions-2-filterOptions-0",
                "executeOptions-exit-2-filterOptions",
                "executeOptions-exit-1-filterOptions"
        );
    }

    @Test
    void compositeAvailabilityEvaluatorCombinesOrderedRulesWithAndDenyWinsSemanticsAndWiresInAutoConfig() {
        record OrderedRule(int order, ResourceOperationAvailabilityRule delegate)
                implements ResourceOperationAvailabilityRule, Ordered {
            @Override public int getOrder() { return order; }
            @Override public AvailabilityDecision evaluate(ResourceOperationAvailabilityContext context) {
                return delegate.evaluate(context);
            }
        }

        ResourceOperationAvailabilityRule ruleOne = new OrderedRule(1, ctx ->
                AvailabilityDecision.allow(Map.of("policy", "rbac", "trace", "r1")));
        ResourceOperationAvailabilityRule ruleTwo = new OrderedRule(2, ctx -> "delete".equals(ctx.operationId())
                ? AvailabilityDecision.deny("opa-denied", Map.of("policyId", "authz-del-1"))
                : AvailabilityDecision.allow(Map.of("evaluatedBy", "opa")));

        CompositeResourceOperationAvailabilityEvaluator evaluator =
                new CompositeResourceOperationAvailabilityEvaluator(List.of(ruleTwo, ruleOne));

        AvailabilityDecision allowed = evaluator.evaluate(ResourceOperationAvailabilityContext.collection(
                "workforce.employees", "/api/workforce/employees", "filter"));
        assertThat(allowed.allowed()).isTrue();
        assertThat(allowed.metadata()).containsEntry("policy", "rbac").containsEntry("evaluatedBy", "opa");

        AvailabilityDecision denied = evaluator.evaluate(ResourceOperationAvailabilityContext.item(
                "workforce.employees", "/api/workforce/employees", "delete", "10"));
        assertThat(denied.allowed()).isFalse();
        assertThat(denied.reason()).isEqualTo("opa-denied");
        assertThat(denied.metadata()).containsEntry("policy", "rbac").containsEntry("policyId", "authz-del-1");

        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(OpenApiUiSchemaAutoConfiguration.class));

        runner.run(ctx -> assertThat(ctx.getBean(ResourceOperationAvailabilityProvider.class))
                .isInstanceOf(NoOpResourceOperationAvailabilityProvider.class));

        runner.withBean("ruleOne", ResourceOperationAvailabilityRule.class, () -> ruleOne)
                .withBean("ruleTwo", ResourceOperationAvailabilityRule.class, () -> ruleTwo)
                .run(ctx -> {
                    ResourceOperationAvailabilityProvider provider = ctx.getBean(ResourceOperationAvailabilityProvider.class);
                    assertThat(provider).isInstanceOf(CompositeResourceOperationAvailabilityEvaluator.class);
                    assertThat(provider.evaluate(ResourceOperationAvailabilityContext.item(
                            "workforce.employees", "/api/workforce/employees", "delete", "10"
                    )).allowed()).isFalse();
                });
    }

    @Test
    void defaultHooksOnResourceGovernanceInterceptorAreBackwardsCompatibleNoOps() {
        @SuppressWarnings("unchecked")
        BaseCrudRepository<SampleEntity, Long> repository = mock(BaseCrudRepository.class);
        SampleService service = new SampleService(repository);
        ResourceGovernanceInterceptor noOp = new ResourceGovernanceInterceptor() {};
        StatsQueryExecutor rawExecutor = mock(StatsQueryExecutor.class);

        String result = noOp.executeFilter(
                service,
                "filter",
                new SampleFilter(),
                PageRequest.of(0, 10),
                Sort.by("name"),
                () -> "delegated"
        );
        assertThat(result).isEqualTo("delegated");
        assertThat(noOp.wrapStatsQueryExecutor(service, rawExecutor)).isSameAs(rawExecutor);
    }

    @Test
    void executeFilterCoversFilterCursorAndLocateInOrderWithoutDoubleInterception() {
        @SuppressWarnings("unchecked")
        BaseCrudRepository<SampleEntity, Long> repository = mock(BaseCrudRepository.class);
        SampleEntity entityOne = new SampleEntity(1L, "Alice", "PUBLIC");

        when(repository.findById(1L)).thenReturn(Optional.of(entityOne));
        when(repository.findAllById(any())).thenReturn(List.of(entityOne));
        when(repository.findOne(any(Specification.class))).thenReturn(Optional.of(entityOne));
        when(repository.count(any(Specification.class))).thenReturn(0L);
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(entityOne), PageRequest.of(0, 10), 1));

        List<String> events = new ArrayList<>();
        AtomicInteger executeFilterCount = new AtomicInteger();
        AtomicInteger executeOptionsCount = new AtomicInteger();
        AtomicInteger executeOptionSourceCount = new AtomicInteger();
        AtomicInteger authorizeExportCount = new AtomicInteger();
        AtomicInteger wrapStatsCount = new AtomicInteger();

        class FirstFilterInterceptor implements ResourceGovernanceInterceptor, Ordered {
            @Override
            public int getOrder() {
                return 10;
            }

            @Override
            public <T> T executeFilter(
                    BaseResourceQueryService<?, ?, ?> service,
                    String operation,
                    Object filterPayload,
                    Pageable pageable,
                    Sort sort,
                    Supplier<T> invocation
            ) {
                executeFilterCount.incrementAndGet();
                String sortProp = sort != null && sort.isSorted() ? sort.iterator().next().getProperty() : "unsorted";
                events.add("executeFilter-enter-1-" + operation + "-" + (pageable != null) + "-" + sortProp);
                try {
                    return invocation.get();
                } finally {
                    events.add("executeFilter-exit-1-" + operation);
                }
            }

            @Override
            public <T> T executeOptions(
                    BaseResourceQueryService<?, ?, ?> service,
                    String operation,
                    Object filterPayload,
                    Sort sort,
                    Supplier<T> invocation
            ) {
                executeOptionsCount.incrementAndGet();
                return invocation.get();
            }

            @Override
            public <T> T executeOptionSource(
                    BaseResourceQueryService<?, ?, ?> service,
                    OptionSourceDescriptor descriptor,
                    OptionSourceOperation operation,
                    Object filterPayload,
                    Sort sort,
                    Supplier<T> invocation
            ) {
                executeOptionSourceCount.incrementAndGet();
                return invocation.get();
            }

            @Override
            public void authorizeExport(
                    BaseResourceQueryService<?, ?, ?> service,
                    CollectionExportRequest<?> request
            ) {
                authorizeExportCount.incrementAndGet();
            }

            @Override
            public StatsQueryExecutor wrapStatsQueryExecutor(
                    BaseResourceQueryService<?, ?, ?> service,
                    StatsQueryExecutor executor
            ) {
                wrapStatsCount.incrementAndGet();
                return executor;
            }
        }

        class SecondFilterInterceptor implements ResourceGovernanceInterceptor, Ordered {
            @Override
            public int getOrder() {
                return 20;
            }

            @Override
            public <T> T executeFilter(
                    BaseResourceQueryService<?, ?, ?> service,
                    String operation,
                    Object filterPayload,
                    Pageable pageable,
                    Sort sort,
                    Supplier<T> invocation
            ) {
                executeFilterCount.incrementAndGet();
                String sortProp = sort != null && sort.isSorted() ? sort.iterator().next().getProperty() : "unsorted";
                events.add("executeFilter-enter-2-" + operation + "-" + (pageable != null) + "-" + sortProp);
                try {
                    return invocation.get();
                } finally {
                    events.add("executeFilter-exit-2-" + operation);
                }
            }
        }

        OptionSourceDescriptor descriptor = new OptionSourceDescriptor(
                "sampleLookup",
                OptionSourceType.LIGHT_LOOKUP,
                "/api/workforce/sample",
                "sampleId",
                "name",
                "name",
                "id",
                List.of(),
                OptionSourcePolicy.defaults()
        );

        SampleService service = new SampleService(repository) {
            @Override
            public Sort getDefaultSort() {
                return Sort.by("name");
            }

            @Override
            public OptionSourceRegistry getDeclaredOptionSourceRegistry() {
                return OptionSourceRegistry.builder().add(SampleEntity.class, descriptor).build();
            }
        };
        service.setResourceGovernanceInterceptors(List.of(new SecondFilterInterceptor(), new FirstFilterInterceptor()));

        DefaultCollectionExportExecutor exportExecutor = new DefaultCollectionExportExecutor(
                List.of(new CsvCollectionExportEngine()));
        ReflectionTestUtils.setField(service, "collectionExportExecutor", exportExecutor);

        OptionSourceQueryExecutor optionExecutor = new OptionSourceQueryExecutor() {
            @Override
            public <E> Page<OptionDTO<Object>> filterOptions(
                    EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                    Object filterPayload, OptionSourceDescriptor d, String search,
                    List<LookupFilterRequest> filters, String sortKey, Pageable pageable, Collection<Object> includeIds
            ) {
                return new PageImpl<>(List.of(), pageable, 0);
            }

            @Override
            public <E> Page<OptionDTO<Object>> filterOptions(
                    EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                    Object filterPayload, OptionSourceDescriptor d, String search, String searchStrategy,
                    List<LookupFilterRequest> filters, String sortKey, Pageable pageable, Collection<Object> includeIds
            ) {
                return new PageImpl<>(List.of(), pageable, 0);
            }

            @Override
            public <E> List<OptionDTO<Object>> byIdsOptions(
                    EntityManager entityManager, Class<E> entityClass, OptionSourceDescriptor d, Collection<Object> ids
            ) {
                return List.of();
            }

            @Override
            public <E> List<OptionDTO<Object>> byIdsOptions(
                    EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                    Object filterPayload, OptionSourceDescriptor d, List<LookupFilterRequest> filters, Collection<Object> ids
            ) {
                return List.of();
            }
        };
        ReflectionTestUtils.setField(service, "optionSourceQueryExecutor", optionExecutor);

        // 1. filter() invokes executeFilter once per interceptor using default sort fallback
        Page<SampleDto> filtered = service.filter(new SampleFilter(), PageRequest.of(0, 10), List.of());
        assertThat(filtered.getContent()).hasSize(1);
        assertThat(events).containsExactly(
                "executeFilter-enter-1-filter-true-name",
                "executeFilter-enter-2-filter-true-name",
                "executeFilter-exit-2-filter",
                "executeFilter-exit-1-filter"
        );
        assertThat(executeOptionsCount.get()).isZero();
        assertThat(executeOptionSourceCount.get()).isZero();
        assertThat(authorizeExportCount.get()).isZero();
        assertThat(wrapStatsCount.get()).isZero();

        // 2. filterByCursor() invokes executeFilter once per interceptor with explicit sort
        events.clear();
        CursorPage<SampleDto> cursorPage = service.filterByCursor(new SampleFilter(), Sort.by("id"), null, null, 10);
        assertThat(cursorPage.content()).hasSize(1);
        assertThat(events).containsExactly(
                "executeFilter-enter-1-filterByCursor-false-id",
                "executeFilter-enter-2-filterByCursor-false-id",
                "executeFilter-exit-2-filterByCursor",
                "executeFilter-exit-1-filterByCursor"
        );
        assertThat(executeOptionsCount.get()).isZero();
        assertThat(authorizeExportCount.get()).isZero();

        // 3. locate() invokes executeFilter once per interceptor
        events.clear();
        OptionalLong located = service.locate(new SampleFilter(), Sort.by("name"), 1L);
        assertThat(located).hasValue(0L);
        assertThat(events).containsExactly(
                "executeFilter-enter-1-locate-false-name",
                "executeFilter-enter-2-locate-false-name",
                "executeFilter-exit-2-locate",
                "executeFilter-exit-1-locate"
        );

        // 4. Options, OptionSource and Export MUST NOT invoke executeFilter (no double interception)
        executeFilterCount.set(0);
        service.filterOptions(new SampleFilter(), PageRequest.of(0, 10));
        service.byIdsOptions(List.of(1L));
        service.filterOptionSourceOptions(
                "sampleLookup",
                new OptionSourceFilterRequest<>(new SampleFilter(), List.of(), null, null, null),
                PageRequest.of(0, 10)
        );
        service.byIdsOptionSourceOptions("sampleLookup", List.of(1L));
        service.exportCollection(new CollectionExportRequest<>(
                "table", "sample", "/api/workforce/sample",
                CollectionExportFormat.CSV, CollectionExportScope.ALL, null,
                List.of(), new SampleFilter(), null, null, Map.of(),
                true, true, 10, null, null, null, Map.of()
        ));

        assertThat(executeFilterCount.get()).isZero();
        assertThat(executeOptionsCount.get()).isEqualTo(2);
        assertThat(executeOptionSourceCount.get()).isEqualTo(2);
        assertThat(authorizeExportCount.get()).isEqualTo(1);

        // 5. Edge-case sort fallbacks (unpaged, unpaged+sorted, explicit sort, null sort on cursor/locate, null getSort() custom Pageable)
        events.clear();
        service.filter(new SampleFilter(), Pageable.unpaged(), List.of());
        service.filter(new SampleFilter(), Pageable.unpaged(Sort.by("id")), List.of());
        service.filter(new SampleFilter(), PageRequest.of(0, 10, Sort.by("id")), List.of());
        service.filterByCursor(new SampleFilter(), null, null, null, 10);
        service.locate(new SampleFilter(), null, 1L);
        assertThat(events).containsExactly(
                "executeFilter-enter-1-filter-true-unsorted",
                "executeFilter-enter-2-filter-true-unsorted",
                "executeFilter-exit-2-filter",
                "executeFilter-exit-1-filter",
                "executeFilter-enter-1-filter-true-id",
                "executeFilter-enter-2-filter-true-id",
                "executeFilter-exit-2-filter",
                "executeFilter-exit-1-filter",
                "executeFilter-enter-1-filter-true-id",
                "executeFilter-enter-2-filter-true-id",
                "executeFilter-exit-2-filter",
                "executeFilter-exit-1-filter",
                "executeFilter-enter-1-filterByCursor-false-name",
                "executeFilter-enter-2-filterByCursor-false-name",
                "executeFilter-exit-2-filterByCursor",
                "executeFilter-exit-1-filterByCursor",
                "executeFilter-enter-1-locate-false-name",
                "executeFilter-enter-2-locate-false-name",
                "executeFilter-exit-2-locate",
                "executeFilter-exit-1-locate"
        );

        // Custom Pageable returning null from getSort() must not NPE inside resolveEffectiveFilterSort
        Pageable nullSortPageable = new Pageable() {
            @Override public int getPageNumber() { return 0; }
            @Override public int getPageSize() { return 10; }
            @Override public long getOffset() { return 0; }
            @Override public Sort getSort() { return null; }
            @Override public Pageable next() { return this; }
            @Override public Pageable previousOrFirst() { return this; }
            @Override public Pageable first() { return this; }
            @Override public Pageable withPage(int pageNumber) { return this; }
            @Override public boolean hasPrevious() { return false; }
        };
        AtomicReference<Sort> capturedNullSortFallback = new AtomicReference<>();
        SampleService guardedService = new SampleService(repository) {
            @Override
            public Sort getDefaultSort() {
                return Sort.by("name");
            }
        };
        guardedService.setResourceGovernanceInterceptors(List.of(new ResourceGovernanceInterceptor() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> T executeFilter(
                    BaseResourceQueryService<?, ?, ?> s,
                    String operation,
                    Object filterPayload,
                    Pageable pageable,
                    Sort sort,
                    Supplier<T> invocation
            ) {
                capturedNullSortFallback.set(sort);
                return (T) Page.empty();
            }
        }));
        assertThat(guardedService.filter(new SampleFilter(), nullSortPageable, List.of())).isEmpty();
        assertThat(capturedNullSortFallback.get()).isEqualTo(Sort.by("name"));
    }

    @Test
    void executeFilterFailsClosedBeforeAnyRepositoryQueryAcrossFilterCursorAndLocate() {
        @SuppressWarnings("unchecked")
        BaseCrudRepository<SampleEntity, Long> repository = mock(BaseCrudRepository.class);
        SampleService service = new SampleService(repository);
        service.setResourceGovernanceInterceptors(List.of(new ResourceGovernanceInterceptor() {
            @Override
            public <T> T executeFilter(
                    BaseResourceQueryService<?, ?, ?> s,
                    String operation,
                    Object filterPayload,
                    Pageable pageable,
                    Sort sort,
                    Supplier<T> invocation
            ) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "field-use-denied:" + operation);
            }
        }));

        assertThatThrownBy(() -> service.filter(new SampleFilter(), PageRequest.of(0, 10), List.of()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("field-use-denied:filter");
        assertThatThrownBy(() -> service.filterByCursor(new SampleFilter(), Sort.by("id"), null, null, 10))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("field-use-denied:filterByCursor");
        assertThatThrownBy(() -> service.locate(new SampleFilter(), Sort.by("id"), 1L))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("field-use-denied:locate");

        verifyNoInteractions(repository);
    }

    @Test
    void wrapStatsQueryExecutorCoversAllDescriptiveStatsInOrderWithoutDoubleInterception() {
        @SuppressWarnings("unchecked")
        BaseCrudRepository<SampleEntity, Long> repository = mock(BaseCrudRepository.class);
        List<String> events = new ArrayList<>();
        AtomicInteger executeFilterCount = new AtomicInteger();
        AtomicInteger wrap1Calls = new AtomicInteger();
        AtomicInteger wrap2Calls = new AtomicInteger();
        List<GroupByStatsRequest<?>> observedGroupByRequests = new ArrayList<>();

        StatsQueryExecutor rawExecutor = new StatsQueryExecutor() {
            @Override
            public <E> GroupByStatsResponse executeGroupBy(
                    EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                    StatsFieldDescriptor groupDescriptor, List<ResolvedStatsMetric> resolvedMetrics,
                    GroupByStatsRequest<?> request, int maxBuckets
            ) {
                throw new AssertionError("Legacy 7-arg overload should not be called");
            }

            @Override
            public <E> GroupByStatsResponse executeGroupBy(
                    EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                    List<ResolvedStatsDimension> dimensions, List<ResolvedStatsMetric> resolvedMetrics,
                    GroupByStatsRequest<?> request, ComparisonPeriodWindow window, int maxBuckets,
                    int maxCells, int defaultMinBucketCount, int maxInMemorySampleRows
            ) {
                events.add("raw-groupBy");
                observedGroupByRequests.add(request);
                return new GroupByStatsResponse(
                        request.field(),
                        request.primaryMetric(),
                        List.of(new GroupByBucket("PUBLIC", "PUBLIC", 10L, 10L, Map.of("count", 10L)))
                );
            }

            @Override
            public <E> TimeSeriesStatsResponse executeTimeSeries(
                    EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                    StatsFieldDescriptor timeDescriptor, List<ResolvedStatsMetric> resolvedMetrics,
                    TimeSeriesStatsRequest<?> request, int maxPoints
            ) {
                throw new AssertionError("Legacy 7-arg overload should not be called");
            }

            @Override
            public <E> TimeSeriesStatsResponse executeTimeSeries(
                    EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                    StatsFieldDescriptor timeDescriptor, List<ResolvedStatsMetric> resolvedMetrics,
                    TimeSeriesStatsRequest<?> request, int maxPoints, int maxTimeSeriesWindowDays,
                    int defaultMinBucketCount, int maxInMemorySampleRows
            ) {
                events.add("raw-timeSeries");
                return new TimeSeriesStatsResponse(
                        request.field(),
                        request.granularity(),
                        request.effectiveMetrics().getFirst(),
                        List.of()
                );
            }

            @Override
            public <E> DistributionStatsResponse executeDistribution(
                    EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                    StatsFieldDescriptor distributionDescriptor, StatsFieldDescriptor metricDescriptor,
                    DistributionStatsRequest<?> request, int maxBuckets
            ) {
                throw new AssertionError("Legacy 7-arg overload should not be called");
            }

            @Override
            public <E> DistributionStatsResponse executeDistribution(
                    EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                    StatsFieldDescriptor distributionDescriptor, StatsFieldDescriptor metricDescriptor,
                    DistributionStatsRequest<?> request, int maxBuckets, int defaultMinBucketCount,
                    int maxInMemorySampleRows
            ) {
                events.add("raw-distribution");
                return new DistributionStatsResponse(
                        request.field(),
                        request.mode(),
                        request.metric(),
                        List.of()
                );
            }

            @Override
            public <E> Map<Object, Long> resolveComparisonPositiveNumericCounts(
                    EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                    StatsFieldDescriptor groupDescriptor, List<ResolvedStatsMetric> resolvedMetrics
            ) {
                events.add("raw-comparisonCounts");
                return Map.of("PUBLIC", 10L);
            }
        };

        class FirstStatsInterceptor implements ResourceGovernanceInterceptor, Ordered {
            @Override
            public int getOrder() {
                return 10;
            }

            @Override
            public <T> T executeFilter(
                    BaseResourceQueryService<?, ?, ?> service,
                    String operation,
                    Object filterPayload,
                    Pageable pageable,
                    Sort sort,
                    Supplier<T> invocation
            ) {
                executeFilterCount.incrementAndGet();
                return invocation.get();
            }

            @Override
            public StatsQueryExecutor wrapStatsQueryExecutor(
                    BaseResourceQueryService<?, ?, ?> service,
                    StatsQueryExecutor executor
            ) {
                wrap1Calls.incrementAndGet();
                return new DelegatingStatsQueryExecutor(executor, "w1", events);
            }
        }

        class NullReturningInterceptor implements ResourceGovernanceInterceptor, Ordered {
            @Override
            public int getOrder() {
                return 15;
            }

            @Override
            public StatsQueryExecutor wrapStatsQueryExecutor(
                    BaseResourceQueryService<?, ?, ?> service,
                    StatsQueryExecutor executor
            ) {
                return null;
            }
        }

        class SecondStatsInterceptor implements ResourceGovernanceInterceptor, Ordered {
            @Override
            public int getOrder() {
                return 20;
            }

            @Override
            public StatsQueryExecutor wrapStatsQueryExecutor(
                    BaseResourceQueryService<?, ?, ?> service,
                    StatsQueryExecutor executor
            ) {
                wrap2Calls.incrementAndGet();
                return new DelegatingStatsQueryExecutor(executor, "w2", events);
            }
        }

        SampleService service = new SampleService(repository) {
            @Override
            public StatsFieldRegistry getStatsFieldRegistry() {
                return StatsFieldRegistry.builder()
                        .categoricalGroupByBucket("classification", "classification")
                        .temporalTimeSeriesField("createdAt", "createdAt")
                        .categoricalTermsBucket("classificationTerms", "classification")
                        .build();
            }
        };
        service.setResourceGovernanceInterceptors(List.of(
                new SecondStatsInterceptor(),
                new NullReturningInterceptor(),
                new FirstStatsInterceptor()
        ));
        ReflectionTestUtils.setField(service, "statsQueryExecutor", rawExecutor);
        ReflectionTestUtils.setField(service, "statsEligibility", new StatsEligibility());
        ReflectionTestUtils.setField(service, "statsProperties", new StatsProperties(
                true, 20, 100, StatsSupportMode.AUTO, 1000, 366, 2, 500, 366, 3, 10000
        ));

        StatsMetricRequest countMetric = new StatsMetricRequest(StatsMetric.COUNT, null, "count");

        service.groupByStats(new GroupByStatsRequest<>(
                new SampleFilter(), "classification", countMetric, 10, StatsBucketOrder.VALUE_DESC
        ));
        assertThat(events).containsExactly("w2-groupBy", "w1-groupBy", "raw-groupBy");

        events.clear();
        service.timeSeriesStats(new TimeSeriesStatsRequest<>(
                new SampleFilter(), "createdAt", TimeSeriesGranularity.DAY, countMetric,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 10), false
        ));
        assertThat(events).containsExactly("w2-timeSeries", "w1-timeSeries", "raw-timeSeries");

        events.clear();
        service.distributionStats(new DistributionStatsRequest<>(
                new SampleFilter(), "classificationTerms", DistributionMode.TERMS, countMetric,
                null, null, 10, StatsBucketOrder.VALUE_DESC
        ));
        assertThat(events).containsExactly("w2-distribution", "w1-distribution", "raw-distribution");

        events.clear();
        int beforeComparisonWraps = wrap1Calls.get();
        ComparisonStatsResponse comparison = service.comparisonStats(new ComparisonStatsRequest<>(
                new SampleFilter(),
                "classification",
                "createdAt",
                List.of(countMetric),
                new ComparisonPeriodRequest(
                        ComparisonPeriodPreset.LAST_7_DAYS,
                        null,
                        null,
                        "UTC",
                        ComparisonPeriodMode.PREVIOUS_ALIGNED
                ),
                10,
                StatsBucketOrder.KEY_ASC
        ));
        assertThat(comparison.buckets()).hasSize(1);
        assertThat(wrap1Calls.get() - beforeComparisonWraps).isEqualTo(1);
        assertThat(wrap2Calls.get()).isEqualTo(4);
        assertThat(events).containsExactly(
                "w2-groupBy", "w1-groupBy", "raw-groupBy",
                "w2-groupBy", "w1-groupBy", "raw-groupBy",
                "w2-comparisonCounts", "w1-comparisonCounts", "raw-comparisonCounts",
                "w2-comparisonCounts", "w1-comparisonCounts", "raw-comparisonCounts"
        );
        assertThat(observedGroupByRequests).hasSize(3);
        assertThat(observedGroupByRequests.get(1).periodField()).isEqualTo("createdAt");
        assertThat(observedGroupByRequests.get(1).hasTemporalWindow()).isFalse();
        assertThat(observedGroupByRequests.get(2).periodField()).isEqualTo("createdAt");
        assertThat(observedGroupByRequests.get(2).hasTemporalWindow()).isFalse();
        assertThat(executeFilterCount.get()).isZero();
    }

    private record DelegatingStatsQueryExecutor(
            StatsQueryExecutor delegate,
            String tag,
            List<String> events
    ) implements StatsQueryExecutor {
        @Override
        public <E> GroupByStatsResponse executeGroupBy(
                EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                StatsFieldDescriptor groupDescriptor, List<ResolvedStatsMetric> resolvedMetrics,
                GroupByStatsRequest<?> request, int maxBuckets
        ) {
            events.add(tag + "-groupBy-legacy");
            return delegate.executeGroupBy(entityManager, entityClass, specification, groupDescriptor, resolvedMetrics, request, maxBuckets);
        }

        @Override
        public <E> GroupByStatsResponse executeGroupBy(
                EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                List<ResolvedStatsDimension> dimensions, List<ResolvedStatsMetric> resolvedMetrics,
                GroupByStatsRequest<?> request, ComparisonPeriodWindow window, int maxBuckets,
                int maxCells, int defaultMinBucketCount, int maxInMemorySampleRows
        ) {
            events.add(tag + "-groupBy");
            return delegate.executeGroupBy(entityManager, entityClass, specification, dimensions, resolvedMetrics,
                    request, window, maxBuckets, maxCells, defaultMinBucketCount, maxInMemorySampleRows);
        }

        @Override
        public <E> TimeSeriesStatsResponse executeTimeSeries(
                EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                StatsFieldDescriptor timeDescriptor, List<ResolvedStatsMetric> resolvedMetrics,
                TimeSeriesStatsRequest<?> request, int maxPoints
        ) {
            events.add(tag + "-timeSeries-legacy");
            return delegate.executeTimeSeries(entityManager, entityClass, specification, timeDescriptor, resolvedMetrics, request, maxPoints);
        }

        @Override
        public <E> TimeSeriesStatsResponse executeTimeSeries(
                EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                StatsFieldDescriptor timeDescriptor, List<ResolvedStatsMetric> resolvedMetrics,
                TimeSeriesStatsRequest<?> request, int maxPoints, int maxTimeSeriesWindowDays,
                int defaultMinBucketCount, int maxInMemorySampleRows
        ) {
            events.add(tag + "-timeSeries");
            return delegate.executeTimeSeries(entityManager, entityClass, specification, timeDescriptor, resolvedMetrics,
                    request, maxPoints, maxTimeSeriesWindowDays, defaultMinBucketCount, maxInMemorySampleRows);
        }

        @Override
        public <E> DistributionStatsResponse executeDistribution(
                EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                StatsFieldDescriptor distributionDescriptor, StatsFieldDescriptor metricDescriptor,
                DistributionStatsRequest<?> request, int maxBuckets
        ) {
            events.add(tag + "-distribution-legacy");
            return delegate.executeDistribution(entityManager, entityClass, specification, distributionDescriptor, metricDescriptor, request, maxBuckets);
        }

        @Override
        public <E> DistributionStatsResponse executeDistribution(
                EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                StatsFieldDescriptor distributionDescriptor, StatsFieldDescriptor metricDescriptor,
                DistributionStatsRequest<?> request, int maxBuckets, int defaultMinBucketCount,
                int maxInMemorySampleRows
        ) {
            events.add(tag + "-distribution");
            return delegate.executeDistribution(entityManager, entityClass, specification, distributionDescriptor, metricDescriptor,
                    request, maxBuckets, defaultMinBucketCount, maxInMemorySampleRows);
        }

        @Override
        public <E> Map<Object, Long> resolveComparisonPositiveNumericCounts(
                EntityManager entityManager, Class<E> entityClass, Specification<E> specification,
                StatsFieldDescriptor groupDescriptor, List<ResolvedStatsMetric> resolvedMetrics
        ) {
            events.add(tag + "-comparisonCounts");
            return delegate.resolveComparisonPositiveNumericCounts(entityManager, entityClass, specification, groupDescriptor, resolvedMetrics);
        }
    }

    public static class SampleEntity {
        public Long id;
        public String name;
        public String classification;

        public SampleEntity() {
        }

        public SampleEntity(Long id, String name, String classification) {
            this.id = id;
            this.name = name;
            this.classification = classification;
        }
    }

    public static class SampleDto {
        @UISchema(label = "ID", order = 1)
        public Long id;
        @UISchema(label = "Name", order = 2)
        public String name;
        @UISchema(label = "Classification", order = 3)
        public String classification;

        public SampleDto() {
        }

        public SampleDto(Long id, String name, String classification) {
            this.id = id;
            this.name = name;
            this.classification = classification;
        }
    }

    public static class SampleFilter implements GenericFilterDTO {
    }

    @ApiResource(
            value = "/api/workforce/sample",
            resourceKey = "workforce.sample",
            identity = @ResourceIdentity(keyField = "id", titleField = "name")
    )
    static class SampleService extends AbstractBaseResourceService<SampleEntity, SampleDto, Long, SampleFilter, SampleDto, SampleDto> {
        private final ResourceMapper<SampleEntity, SampleDto, SampleDto, SampleDto, Long> mapper = new ResourceMapper<>() {
            @Override
            public SampleDto toResponse(SampleEntity entity) {
                return new SampleDto(entity.id, entity.name, entity.classification);
            }

            @Override
            public SampleEntity newEntity(SampleDto dto) {
                return new SampleEntity(99L, dto.name, dto.classification);
            }

            @Override
            public void applyUpdate(SampleEntity entity, SampleDto dto) {
                entity.name = dto.name;
                entity.classification = dto.classification;
            }

            @Override
            public Long extractId(SampleEntity entity) {
                return entity.id;
            }
        };

        SampleService(BaseCrudRepository<SampleEntity, Long> repository) {
            super(repository, SampleEntity.class, "id");
        }

        @Override
        protected ResourceMapper<SampleEntity, SampleDto, SampleDto, SampleDto, Long> getResourceMapper() {
            return mapper;
        }

        @Override
        public StatsFieldRegistry getStatsFieldRegistry() {
            return StatsFieldRegistry.builder()
                    .categoricalGroupByBucket("classification", "classification")
                    .build();
        }
    }
}
