package org.praxisplatform.uischema.service.base;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.bulk.BulkMode;
import org.praxisplatform.uischema.concurrency.ResourceVersionEtagService;
import org.praxisplatform.uischema.concurrency.ResourceVersionScope;
import org.praxisplatform.uischema.concurrency.ResourceVersionUpdatePrecondition;
import org.praxisplatform.uischema.customfields.CustomFields;
import org.praxisplatform.uischema.customfields.ResourceTenantContextResolver;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor;
import org.praxisplatform.uischema.mapper.base.ResourceMapper;
import org.praxisplatform.uischema.repository.base.BaseCrudRepository;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BaseServiceExtensionHooksTest {

    @Test
    void readFactsEnricherRunsInOrderAfterEnrichResponsesAndBeforeGovernanceAndRejectsNull() {
        @SuppressWarnings("unchecked")
        BaseCrudRepository<ProjectEntity, Long> repo = mock(BaseCrudRepository.class);
        ProjectEntity entity = new ProjectEntity();
        entity.id = 10L;
        entity.name = "Alpha";
        when(repo.findById(10L)).thenReturn(Optional.of(entity));
        when(repo.findAll()).thenReturn(List.of(entity));
        when(repo.findAll(org.mockito.ArgumentMatchers.any(org.springframework.data.domain.Sort.class)))
                .thenReturn(List.of(entity));
        when(repo.findAll(
                org.mockito.ArgumentMatchers.any(org.springframework.data.jpa.domain.Specification.class),
                org.mockito.ArgumentMatchers.any(org.springframework.data.domain.Sort.class)))
                .thenReturn(List.of(entity));

        List<String> events = new ArrayList<>();
        ProjectService service = new ProjectService(repo, events);

        ResourceReadFactsEnricher<ProjectDto> first = (key, dto) -> {
            events.add("enrich1:" + key);
            return new ProjectDto(dto.id(), dto.name(), dto.facts() + "A", dto.customFields());
        };
        ResourceReadFactsEnricher<ProjectDto> second = (key, dto) -> {
            events.add("enrich2:" + key);
            return new ProjectDto(dto.id(), dto.name(), dto.facts() + "B", dto.customFields());
        };
        service.configureResourceReadFactsEnrichers(List.of(first, second));
        service.setResourceGovernanceInterceptors(List.of(new ResourceGovernanceInterceptor() {
            @Override
            @SuppressWarnings("unchecked")
            public <E, R> R decorateResponse(BaseResourceQueryService<?, ?, ?> svc, E raw, R response, String op) {
                if (response instanceof ProjectDto dto) {
                    events.add("governance:" + dto.facts());
                    return (R) new ProjectDto(dto.id(), dto.name(), dto.facts() + "[MASKED]", dto.customFields());
                }
                return response;
            }
        }));

        ProjectDto single = service.findById(10L).body();
        assertEquals("AB[MASKED]", single.facts());
        assertEquals(List.of("enrichResponses", "enrich1:workforce.projects", "enrich2:workforce.projects", "governance:AB"), events);

        events.clear();
        List<ProjectDto> all = service.findAll();
        assertEquals("AB[MASKED]", all.getFirst().facts());
        assertEquals(List.of("enrichResponses", "enrich1:workforce.projects", "enrich2:workforce.projects", "governance:AB"), events);

        service.configureResourceReadFactsEnrichers(List.of((key, dto) -> null));
        assertThrows(NullPointerException.class, () -> service.findById(10L));
    }

    @Test
    void springBeanReadFactsEnrichersFilterByGenericTypeAndRespectOrder() {
        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
            ctx.register(EnricherBeanConfig.class);
            ctx.refresh();

            @SuppressWarnings("unchecked")
            BaseCrudRepository<ProjectEntity, Long> projectRepo = mock(BaseCrudRepository.class);
            ProjectEntity p = new ProjectEntity();
            p.id = 1L;
            p.name = "Beta";
            when(projectRepo.findById(1L)).thenReturn(Optional.of(p));

            ProjectService projectService = new ProjectService(projectRepo, new ArrayList<>());
            ctx.getAutowireCapableBeanFactory().autowireBean(projectService);

            ProjectDto result = projectService.findById(1L).body();
            // Order 1 (typed ProjectDto) then Order 2 (Object), skipping OtherDto enricher cleanly
            assertEquals("P+O", result.facts());
        }
    }

    @Test
    void mutationContextPropagatesInactiveCustomFieldKeysWithoutThreadLocalAndPreservesJsonb() {
        // Negative validation on blank/null keys
        assertThrows(IllegalArgumentException.class, () ->
                ResourceMutationContext.update().withInactiveCustomFieldKeys(Set.of("  ")));
        assertThrows(IllegalArgumentException.class, () -> {
            Set<String> withNull = new java.util.HashSet<>();
            withNull.add(null);
            ResourceMutationContext.update().withInactiveCustomFieldKeys(withNull);
        });

        try (EntityManagerFactory emf = new Configuration()
                .addAnnotatedClass(ProjectEntity.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:mutation-ctx-hooks;DB_CLOSE_DELAY=-1")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory();
             EntityManager em = emf.createEntityManager()) {

            em.getTransaction().begin();
            ProjectRepository repo = new JpaRepositoryFactory(em).getRepository(ProjectRepository.class);
            ProjectService service = new ProjectService(repo, new ArrayList<>());
            ReflectionTestUtils.setField(service, "entityManager", em);
            ReflectionTestUtils.setField(service, "resourceTenantContextResolver",
                    (ResourceTenantContextResolver) () -> Optional.of("tenant-alpha"));
            service.configureCustomFieldInactiveKeyResolver((resourceKey, tenantId) ->
                    "tenant-alpha".equals(tenantId) ? Set.of("legacyCode") : Set.of());

            ProjectEntity row = new ProjectEntity();
            row.id = 5L;
            row.name = "Initial";
            row.customFields = new LinkedHashMap<>(Map.of("legacyCode", "KEEP-ME", "activeTag", "OLD"));
            em.persist(row);
            em.flush();
            em.clear();

            ProjectDto updateDto = new ProjectDto(5L, "Renamed", "", Map.of("legacyCode", "OVERWRITE-ATTEMPT", "activeTag", "NEW"));
            ProjectDto updated = service.update(5L, updateDto);

            assertEquals("KEEP-ME", updated.customFields().get("legacyCode"));
            assertEquals("NEW", updated.customFields().get("activeTag"));
            assertTrue(service.observedContexts.getLast().isCustomFieldKeyInactive("legacyCode"));
            assertFalse(service.observedContexts.getLast().isCustomFieldKeyInactive("activeTag"));

            // Delete and batch delete carry inactive keys explicitly
            service.deleteById(5L);
            assertEquals(Set.of("legacyCode"), service.observedContexts.getLast().inactiveCustomFieldKeys());

            em.getTransaction().rollback();
        }
    }

    @Test
    void concurrentVirtualThreadsCarryIsolatedInactiveKeysWithoutLeakage() throws Exception {
        int taskCount = 32;
        List<String> failures = new CopyOnWriteArrayList<>();
        CustomFieldInactiveKeyResolver resolver = (resourceKey, tenantId) ->
                Set.of("inactive_" + tenantId);

        @SuppressWarnings("unchecked")
        BaseCrudRepository<ProjectEntity, Long> repo = mock(BaseCrudRepository.class);
        when(repo.save(org.mockito.ArgumentMatchers.any(ProjectEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(repo.findById(org.mockito.ArgumentMatchers.anyLong()))
                .thenAnswer(invocation -> {
                    ProjectEntity entity = new ProjectEntity();
                    entity.id = invocation.getArgument(0);
                    entity.name = "Existing";
                    return Optional.of(entity);
                });

        ThreadLocal<String> requestTenant = new ThreadLocal<>();
        ProjectService sharedService = new ProjectService(repo, new CopyOnWriteArrayList<>());
        ReflectionTestUtils.setField(sharedService, "resourceTenantContextResolver",
                (ResourceTenantContextResolver) () -> Optional.ofNullable(requestTenant.get()));
        sharedService.configureCustomFieldInactiveKeyResolver(resolver);

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < taskCount; i++) {
                final long id = i + 1L;
                final String tenant = "t" + i;
                final String expectedKey = "inactive_" + tenant;
                futures.add(executor.submit(() -> {
                    requestTenant.set(tenant);
                    try {
                        ResourceMutationContext ctx = ResourceMutationContext
                                .bulkEvaluation(BulkMode.UNIFORM_UPDATE, Instant.now())
                                .withInactiveCustomFieldKeys(resolver, "workforce.projects", tenant);
                        Thread.sleep(5);
                        if (!Set.of(expectedKey).equals(ctx.inactiveCustomFieldKeys())) {
                            failures.add("Context expected " + expectedKey + " but got " + ctx.inactiveCustomFieldKeys());
                        }
                        if (!ctx.isCustomFieldKeyInactive(expectedKey)) {
                            failures.add("Expected key active check true for " + expectedKey);
                        }

                        ProjectDto dto = new ProjectDto(id, "tenant-" + tenant, "", Map.of());
                        sharedService.create(dto);
                        ResourceMutationContext createCtx = sharedService.lastCreateContextById.get(id);
                        if (createCtx == null || !Set.of(expectedKey).equals(createCtx.inactiveCustomFieldKeys())) {
                            failures.add("Shared service create(" + id + ") expected " + expectedKey
                                    + " but got " + (createCtx == null ? "null" : createCtx.inactiveCustomFieldKeys()));
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(e);
                    } finally {
                        requestTenant.remove();
                    }
                }));
            }
            for (Future<?> future : futures) {
                future.get();
            }
        }
        assertTrue(failures.isEmpty(), () -> "Cross-thread leakage detected: " + failures);
    }

    @Test
    void readFactsEnricherResolvesOncePerBatchInFindAll() {
        @SuppressWarnings("unchecked")
        BaseCrudRepository<ProjectEntity, Long> repo = mock(BaseCrudRepository.class);
        List<ProjectEntity> rows = new ArrayList<>();
        for (long i = 1; i <= 3; i++) {
            ProjectEntity e = new ProjectEntity();
            e.id = i;
            e.name = "Item-" + i;
            rows.add(e);
        }
        when(repo.findAll(
                org.mockito.ArgumentMatchers.any(org.springframework.data.jpa.domain.Specification.class),
                org.mockito.ArgumentMatchers.any(org.springframework.data.domain.Sort.class)))
                .thenReturn(rows);

        ProjectService service = new ProjectService(repo, new ArrayList<>());
        AtomicInteger orderedStreamCalls = new AtomicInteger();
        ResourceReadFactsEnricher<ProjectDto> enricher = (key, dto) ->
                new ProjectDto(dto.id(), dto.name(), "FACT-" + dto.id(), dto.customFields());
        org.springframework.beans.factory.ObjectProvider<ResourceReadFactsEnricher<?>> countingProvider =
                new org.springframework.beans.factory.ObjectProvider<>() {
                    @Override public ResourceReadFactsEnricher<?> getObject(Object... args) { return enricher; }
                    @Override public ResourceReadFactsEnricher<?> getIfAvailable() { return enricher; }
                    @Override public ResourceReadFactsEnricher<?> getIfUnique() { return enricher; }
                    @Override public ResourceReadFactsEnricher<?> getObject() { return enricher; }
                    @Override public java.util.stream.Stream<ResourceReadFactsEnricher<?>> orderedStream() {
                        orderedStreamCalls.incrementAndGet();
                        return java.util.stream.Stream.of(enricher);
                    }
                    @Override public java.util.stream.Stream<ResourceReadFactsEnricher<?>> stream() {
                        return orderedStream();
                    }
                };
        ReflectionTestUtils.setField(service, "resourceReadFactsEnricherProvider", countingProvider);

        List<ProjectDto> results = service.findAll();
        assertEquals(List.of("FACT-1", "FACT-2", "FACT-3"), results.stream().map(ProjectDto::facts).toList());
        assertEquals(1, orderedStreamCalls.get(), "orderedStream() must be resolved exactly once per batch");
    }

    @Test
    void supportsResourceStateSnapshotDefaultsToFalseAndAllowsExplicitOptInAndLegacyCompatibility() {
        @SuppressWarnings("unchecked")
        BaseCrudRepository<ProjectEntity, Long> repo = mock(BaseCrudRepository.class);
        ProjectService defaultService = new ProjectService(repo, new ArrayList<>());
        assertFalse(defaultService.supportsResourceStateSnapshot());
        assertFalse(defaultService.isResourceStateSnapshotSupported());

        var defaultProvider = new org.praxisplatform.uischema.capability.ResourceServiceDelegatingStateSnapshotProvider(
                org.praxisplatform.uischema.spi.PraxisContributorComposer.forTesting(defaultService));
        assertTrue(defaultProvider.resolve("workforce.projects", 99L).isEmpty());
        org.mockito.Mockito.verifyNoInteractions(repo);

        // Explicit opt-in via supportsResourceStateSnapshot()
        ReadOnlySnapshotService optInReadOnly = new ReadOnlySnapshotService(repo);
        assertTrue(optInReadOnly.supportsResourceStateSnapshot());
        assertTrue(optInReadOnly.isResourceStateSnapshotSupported());

        // Plain read-only service without override or @ResourceState
        ReadOnlyDefaultService defaultReadOnly = new ReadOnlyDefaultService(repo);
        assertFalse(defaultReadOnly.supportsResourceStateSnapshot());
        assertFalse(defaultReadOnly.isResourceStateSnapshotSupported());

        // Legacy service overriding only toResourceStateSnapshot(E)
        @SuppressWarnings("unchecked")
        BaseCrudRepository<ProjectEntity, Long> legacyRepo = mock(BaseCrudRepository.class);
        ProjectEntity legacyEntity = new ProjectEntity();
        legacyEntity.id = 7L;
        legacyEntity.name = "Legacy";
        when(legacyRepo.findById(7L)).thenReturn(Optional.of(legacyEntity));
        LegacyToSnapshotReadOnlyService legacyOverride = new LegacyToSnapshotReadOnlyService(legacyRepo);
        assertFalse(legacyOverride.supportsResourceStateSnapshot());
        assertTrue(legacyOverride.isResourceStateSnapshotSupported());
        var legacyProvider = new org.praxisplatform.uischema.capability.ResourceServiceDelegatingStateSnapshotProvider(
                org.praxisplatform.uischema.spi.PraxisContributorComposer.forTesting(legacyOverride));
        assertEquals("LEGACY_ACTIVE", legacyProvider.resolve(legacyOverride.getResourceKey(), 7L).orElseThrow().state());

        // Legacy service whose entity declares @ResourceState with no method overrides
        @SuppressWarnings("unchecked")
        BaseCrudRepository<AnnotatedStateEntity, Long> stateRepo = mock(BaseCrudRepository.class);
        AnnotatedStateEntity stateEntity = new AnnotatedStateEntity();
        stateEntity.id = 8L;
        stateEntity.status = "OPEN";
        when(stateRepo.findById(8L)).thenReturn(Optional.of(stateEntity));
        AnnotatedStateReadOnlyService annotatedService = new AnnotatedStateReadOnlyService(stateRepo);
        assertFalse(annotatedService.supportsResourceStateSnapshot());
        assertTrue(annotatedService.isResourceStateSnapshotSupported());
        var annotatedProvider = new org.praxisplatform.uischema.capability.ResourceServiceDelegatingStateSnapshotProvider(
                org.praxisplatform.uischema.spi.PraxisContributorComposer.forTesting(annotatedService));
        assertEquals("OPEN", annotatedProvider.resolve(annotatedService.getResourceKey(), 8L).orElseThrow().state());
    }

    static class EnricherBeanConfig {
        @Bean
        EntityManagerFactory entityManagerFactory() {
            return mock(EntityManagerFactory.class);
        }

        @Bean
        @Order(1)
        ResourceReadFactsEnricher<ProjectDto> projectOnlyEnricher() {
            return (key, dto) -> new ProjectDto(dto.id(), dto.name(), dto.facts() + "P", dto.customFields());
        }

        @Bean
        @Order(2)
        ResourceReadFactsEnricher<Object> universalEnricher() {
            return (key, dto) -> dto instanceof ProjectDto p
                    ? new ProjectDto(p.id(), p.name(), p.facts() + "+O", p.customFields())
                    : dto;
        }

        @Bean
        @Order(0)
        ResourceReadFactsEnricher<OtherDto> otherTypeEnricher() {
            return (key, dto) -> {
                throw new AssertionError("OtherDto enricher must never run on ProjectDto.");
            };
        }
    }

    record OtherDto(Long id) {
    }

    record ProjectDto(Long id, String name, String facts, @CustomFields Map<String, Object> customFields) {
    }

    static final class ProjectFilter implements GenericFilterDTO {
    }

    @Entity(name = "HookProject")
    @Table(name = "hook_project")
    static class ProjectEntity {
        @Id
        Long id;
        @Version
        Long version;
        String name;
        @jakarta.persistence.Convert(converter = CustomFieldsJsonConverter.class)
        @CustomFields
        Map<String, Object> customFields = new LinkedHashMap<>();
    }

    @jakarta.persistence.Converter
    static class CustomFieldsJsonConverter implements jakarta.persistence.AttributeConverter<Map<String, Object>, String> {
        private static final com.fasterxml.jackson.databind.ObjectMapper MAPPER = new com.fasterxml.jackson.databind.ObjectMapper();

        @Override
        public String convertToDatabaseColumn(Map<String, Object> attribute) {
            try {
                return MAPPER.writeValueAsString(attribute == null ? Map.of() : attribute);
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        }

        @Override
        @SuppressWarnings("unchecked")
        public Map<String, Object> convertToEntityAttribute(String dbData) {
            try {
                return dbData == null || dbData.isBlank()
                        ? new LinkedHashMap<>()
                        : new LinkedHashMap<>(MAPPER.readValue(dbData, Map.class));
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        }
    }

    interface ProjectRepository extends BaseCrudRepository<ProjectEntity, Long> {
    }

    static final class ProjectService extends AbstractBaseResourceService<
            ProjectEntity, ProjectDto, Long, ProjectFilter, ProjectDto, ProjectDto> {

        private final List<String> events;
        final List<ResourceMutationContext> observedContexts = new CopyOnWriteArrayList<>();
        final Map<Long, ResourceMutationContext> lastCreateContextById = new java.util.concurrent.ConcurrentHashMap<>();

        ProjectService(BaseCrudRepository<ProjectEntity, Long> repository, List<String> events) {
            super(repository, ProjectEntity.class);
            this.events = events;
        }

        @Override
        protected String resolveResourceKey() {
            return "workforce.projects";
        }

        @Override
        protected void enrichResponses(List<ProjectDto> responses) {
            events.add("enrichResponses");
            super.enrichResponses(responses);
        }

        @Override
        protected void validateCreate(ResourceMutationContext context, ProjectDto dto, ProjectEntity entity) {
            lastCreateContextById.put(dto.id(), context);
            observedContexts.add(context);
        }

        @Override
        protected JsonNode validateUpdate(ResourceMutationContext context, Long id, ProjectEntity current, ProjectDto dto) {
            observedContexts.add(context);
            return null;
        }

        @Override
        protected void validateDelete(ResourceMutationContext context, Long id, ProjectEntity current) {
            observedContexts.add(context);
        }

        @Override
        protected ResourceMapper<ProjectEntity, ProjectDto, ProjectDto, ProjectDto, Long> getResourceMapper() {
            return new ResourceMapper<>() {
                @Override
                public ProjectDto toResponse(ProjectEntity entity) {
                    return new ProjectDto(entity.id, entity.name, "", new LinkedHashMap<>(entity.customFields));
                }

                @Override
                public ProjectEntity newEntity(ProjectDto dto) {
                    ProjectEntity e = new ProjectEntity();
                    e.id = dto.id();
                    e.name = dto.name();
                    e.customFields = new LinkedHashMap<>(dto.customFields() == null ? Map.of() : dto.customFields());
                    return e;
                }

                @Override
                public void applyUpdate(ProjectEntity entity, ProjectDto dto) {
                    entity.name = dto.name();
                    entity.customFields = new LinkedHashMap<>(dto.customFields() == null ? Map.of() : dto.customFields());
                }

                @Override
                public Long extractId(ProjectEntity entity) {
                    return entity.id;
                }
            };
        }
    }

    static class ReadOnlyDefaultService extends AbstractReadOnlyResourceService<
            ProjectEntity, ProjectDto, Long, ProjectFilter> {
        ReadOnlyDefaultService(BaseCrudRepository<ProjectEntity, Long> repo) {
            super(repo, ProjectEntity.class);
        }

        @Override
        protected ResourceMapper<ProjectEntity, ProjectDto, ?, ?, Long> getResourceMapper() {
            throw new UnsupportedOperationException();
        }
    }

    static final class ReadOnlySnapshotService extends ReadOnlyDefaultService {
        ReadOnlySnapshotService(BaseCrudRepository<ProjectEntity, Long> repo) {
            super(repo);
        }

        @Override
        protected boolean supportsResourceStateSnapshot() {
            return true;
        }
    }

    static final class LegacyToSnapshotReadOnlyService extends ReadOnlyDefaultService {
        LegacyToSnapshotReadOnlyService(BaseCrudRepository<ProjectEntity, Long> repo) {
            super(repo);
        }

        @Override
        protected String resolveResourceKey() {
            return "workforce.legacy-projects";
        }

        @Override
        protected Optional<org.praxisplatform.uischema.capability.ResourceStateSnapshot> toResourceStateSnapshot(ProjectEntity entity) {
            return Optional.of(org.praxisplatform.uischema.capability.ResourceStateSnapshot.of("LEGACY_ACTIVE"));
        }
    }

    static final class AnnotatedStateEntity {
        Long id;
        @org.praxisplatform.uischema.annotation.ResourceState
        String status;
    }

    record AnnotatedStateDto(Long id, String status) {
    }

    static final class AnnotatedStateReadOnlyService extends AbstractReadOnlyResourceService<
            AnnotatedStateEntity, AnnotatedStateDto, Long, ProjectFilter> {
        AnnotatedStateReadOnlyService(BaseCrudRepository<AnnotatedStateEntity, Long> repo) {
            super(repo, AnnotatedStateEntity.class);
        }

        @Override
        protected String resolveResourceKey() {
            return "workforce.annotated-state";
        }

        @Override
        protected ResourceMapper<AnnotatedStateEntity, AnnotatedStateDto, ?, ?, Long> getResourceMapper() {
            return new ResourceMapper<>() {
                @Override
                public AnnotatedStateDto toResponse(AnnotatedStateEntity entity) {
                    return new AnnotatedStateDto(entity.id, entity.status);
                }

                @Override
                public AnnotatedStateEntity newEntity(Object dto) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public void applyUpdate(AnnotatedStateEntity entity, Object dto) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public Long extractId(AnnotatedStateEntity entity) {
                    return entity.id;
                }
            };
        }
    }
}
