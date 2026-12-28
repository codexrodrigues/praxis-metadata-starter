package org.praxisplatform.uischema.concurrency;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.bulk.BulkChangeOperator;
import org.praxisplatform.uischema.bulk.BulkEditableFields;
import org.praxisplatform.uischema.bulk.BulkFieldChange;
import org.praxisplatform.uischema.bulk.BulkMode;
import org.praxisplatform.uischema.configuration.PraxisMetadataAutoConfiguration;
import org.praxisplatform.uischema.controller.base.AbstractCreateUpdateResourceController;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.mapper.base.ResourceMapper;
import org.praxisplatform.uischema.repository.base.BaseCrudRepository;
import org.praxisplatform.uischema.rest.exceptionhandler.GlobalExceptionHandler;
import org.praxisplatform.uischema.service.base.AbstractBaseResourceService;
import org.praxisplatform.uischema.service.base.BaseCreateUpdateResourceCommandService;
import org.praxisplatform.uischema.service.base.ResourceMutationContext;
import org.praxisplatform.uischema.service.base.VersionedCreateUpdateResourceService;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ResourceVersionEtagEdgeNormalizationTest {

    private static final String SECRET = "edge-safe-hmac-test-secret";
    private static final ResourceVersionScope SCOPE = new ResourceVersionScope("tenant-a|prod");
    private static final String RESOURCE_KEY = "workforce.employees";

    @Test
    void normalizeCandidateEnforcesStrictDefaultAndOptInFailClosedRules() {
        ResourceVersionEtagService strict = new ResourceVersionEtagService(SECRET);
        String strongTag = strict.create(SCOPE, RESOURCE_KEY, 42L, 3L);
        String weakTag = "W/" + strongTag;

        // Default strict RFC 9110 mode rejects W/
        assertEquals("INVALID_RESOURCE_VERSION", assertThrows(ResourceVersionPreconditionException.class,
                () -> ResourceVersionPreconditions.normalizeCandidate(weakTag, false)).code());
        assertEquals("INVALID_RESOURCE_VERSION", assertThrows(ResourceVersionPreconditionException.class,
                () -> ResourceVersionPreconditions.requireStrongEtag(weakTag)).code());
        assertFalse(strict.matches(weakTag, SCOPE, RESOURCE_KEY, 42L, 3L));
        assertTrue(strict.matches(strongTag, SCOPE, RESOURCE_KEY, 42L, 3L));

        // Opt-in edge-weakened mode normalizes single W/"<hmac>" token
        assertEquals(strongTag, ResourceVersionPreconditions.normalizeCandidate("  " + weakTag + "  ", true));
        assertEquals(strongTag, ResourceVersionPreconditions.normalizeCandidate(strongTag, true));

        ResourceVersionEtagService edgeSafe = new ResourceVersionEtagService(SECRET, true);
        assertTrue(edgeSafe.matches(weakTag, SCOPE, RESOURCE_KEY, 42L, 3L));
        assertDoesNotThrow(() -> ResourceVersionPreconditions.requireMatch(
                edgeSafe, weakTag, SCOPE, RESOURCE_KEY, 42L, 3L));

        // Tampered HMAC passes shape check but fails cryptographic match with 412 STALE
        String tamperedToken = "W/\"" + "A".repeat(43) + "\"";
        assertFalse(edgeSafe.matches(tamperedToken, SCOPE, RESOURCE_KEY, 42L, 3L));
        assertEquals("STALE_RESOURCE_VERSION", assertThrows(ResourceVersionPreconditionException.class,
                () -> ResourceVersionPreconditions.requireMatch(
                        edgeSafe, tamperedToken, SCOPE, RESOURCE_KEY, 42L, 3L)).code());

        // Malformed inputs always fail closed with INVALID_RESOURCE_VERSION
        List<String> invalidCandidates = List.of(
                "*",
                "W/*",
                "W/\"short\"",
                "W/\"" + "a".repeat(129) + "\"",
                "W/\"bad+char==1234567890\"",
                "w/" + strongTag,
                strongTag + ", " + weakTag,
                weakTag + ", " + strongTag,
                "\"\"",
                "\"",
                "unquoted-token-1234567890"
        );
        for (String invalid : invalidCandidates) {
            assertEquals("INVALID_RESOURCE_VERSION", assertThrows(ResourceVersionPreconditionException.class,
                    () -> ResourceVersionPreconditions.normalizeCandidate(invalid, true),
                    () -> "Expected INVALID_RESOURCE_VERSION for: " + invalid).code());
            assertFalse(edgeSafe.matches(invalid, SCOPE, RESOURCE_KEY, 42L, 3L));
        }

        // Absent/blank always returns 428 RESOURCE_VERSION_REQUIRED
        assertEquals("RESOURCE_VERSION_REQUIRED", assertThrows(ResourceVersionPreconditionException.class,
                () -> ResourceVersionPreconditions.normalizeCandidate(null, true)).code());
        assertEquals("RESOURCE_VERSION_REQUIRED", assertThrows(ResourceVersionPreconditionException.class,
                () -> ResourceVersionPreconditions.normalizeCandidate("   ", true)).code());
    }

    @Test
    void bindsConcurrencyPropertyDefaultFalseAndOptInTrueViaPraxisMetadataAutoConfiguration() {
        org.springframework.boot.context.properties.EnableConfigurationProperties ann =
                PraxisMetadataAutoConfiguration.class.getAnnotation(
                        org.springframework.boot.context.properties.EnableConfigurationProperties.class);
        assertTrue(ann != null && java.util.Arrays.asList(ann.value()).contains(PraxisConcurrencyProperties.class));

        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withUserConfiguration(ConcurrencyBindingTestConfig.class)
                .withPropertyValues("praxis.resource-version.etag.secret=" + SECRET);

        runner.run(context -> {
            PraxisConcurrencyProperties props = context.getBean(PraxisConcurrencyProperties.class);
            ResourceVersionEtagService etags = context.getBean(ResourceVersionEtagService.class);
            assertFalse(props.isAcceptEdgeWeakenedStrongEtag());
            assertFalse(etags.isAcceptEdgeWeakenedStrongEtag());
        });

        runner.withPropertyValues("praxis.concurrency.etag.accept-edge-weakened-strong-etag=true")
                .run(context -> {
                    PraxisConcurrencyProperties props = context.getBean(PraxisConcurrencyProperties.class);
                    ResourceVersionEtagService etags = context.getBean(ResourceVersionEtagService.class);
                    assertTrue(props.isAcceptEdgeWeakenedStrongEtag());
                    assertTrue(etags.isAcceptEdgeWeakenedStrongEtag());
                    String strong = etags.create(SCOPE, RESOURCE_KEY, 10L, 1L);
                    assertTrue(etags.matches("W/" + strong, SCOPE, RESOURCE_KEY, 10L, 1L));
                });
    }

    @org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
    @org.springframework.boot.context.properties.EnableConfigurationProperties(PraxisConcurrencyProperties.class)
    static class ConcurrencyBindingTestConfig {
        @Bean
        ResourceVersionEtagService resourceVersionEtagService(
                @org.springframework.beans.factory.annotation.Value("${praxis.resource-version.etag.secret}") String secret,
                org.springframework.beans.factory.ObjectProvider<PraxisConcurrencyProperties> propertiesProvider
        ) {
            return new PraxisMetadataAutoConfiguration().resourceVersionEtagService(secret, propertiesProvider);
        }
    }

    @Test
    void mockMvcPutEnforcesIfMatchUniformlyForStrictAndEdgeSafeModes() throws Exception {
        jakarta.servlet.http.HttpServletRequest currentRequestProxy = (jakarta.servlet.http.HttpServletRequest)
                java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[]{jakarta.servlet.http.HttpServletRequest.class},
                        (proxy, method, args) -> {
                            var attrs = (org.springframework.web.context.request.ServletRequestAttributes)
                                    org.springframework.web.context.request.RequestContextHolder.currentRequestAttributes();
                            return method.invoke(attrs.getRequest(), args);
                        }
                );

        EmployeeVersionedService strictService = org.mockito.Mockito.mock(EmployeeVersionedService.class);
        org.mockito.Mockito.when(strictService.getResourceKey()).thenReturn(RESOURCE_KEY);
        org.mockito.Mockito.when(strictService.update(
                org.mockito.ArgumentMatchers.eq(7L),
                org.mockito.ArgumentMatchers.any(EmployeeDto.class),
                org.mockito.ArgumentMatchers.any()
        )).thenAnswer(invocation -> {
            ResourceVersionUpdatePrecondition<Long> precondition = invocation.getArgument(2);
            precondition.requireMatch(5L);
            return ResourceRepresentationResult.versioned(invocation.getArgument(1), 6L);
        });

        EmployeeVersionedController strictController = new EmployeeVersionedController(strictService);
        ResourceVersionEtagService strictEtags = new ResourceVersionEtagService(SECRET, false);
        ReflectionTestUtils.setField(strictController, "request", currentRequestProxy);
        ReflectionTestUtils.setField(strictController, "resourceVersionEtagService", strictEtags);
        ReflectionTestUtils.setField(strictController, "resourceVersionScopeProvider",
                (ResourceVersionScopeProvider) () -> SCOPE);

        MockMvc strictMvc = MockMvcBuilders.standaloneSetup(strictController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        String strong = strictEtags.create(SCOPE, RESOURCE_KEY, 7L, 5L);
        String weak = "W/" + strong;
        String tamperedWeak = "W/\"" + "B".repeat(43) + "\"";

        strictMvc.perform(put("/employees/7")
                        .header("If-Match", weak)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":7,\"name\":\"Alice\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("INVALID_RESOURCE_VERSION"));

        // Opt-in edge-safe controller accepts W/"<valid-hmac>" and rejects tampered/wildcard/list
        EmployeeVersionedController edgeController = new EmployeeVersionedController(strictService);
        ResourceVersionEtagService edgeEtags = new ResourceVersionEtagService(SECRET, true);
        ReflectionTestUtils.setField(edgeController, "request", currentRequestProxy);
        ReflectionTestUtils.setField(edgeController, "resourceVersionEtagService", edgeEtags);
        ReflectionTestUtils.setField(edgeController, "resourceVersionScopeProvider",
                (ResourceVersionScopeProvider) () -> SCOPE);

        MockMvc edgeMvc = MockMvcBuilders.standaloneSetup(edgeController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        edgeMvc.perform(put("/employees/7")
                        .header("If-Match", weak)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":7,\"name\":\"Alice\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Alice"));

        edgeMvc.perform(put("/employees/7")
                        .header("If-Match", tamperedWeak)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":7,\"name\":\"Alice\"}"))
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.errors[0].code").value("STALE_RESOURCE_VERSION"));

        edgeMvc.perform(put("/employees/7")
                        .header("If-Match", "W/*")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":7,\"name\":\"Alice\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("INVALID_RESOURCE_VERSION"));

        edgeMvc.perform(put("/employees/7")
                        .header("If-Match", strong + ", " + weak)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":7,\"name\":\"Alice\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("INVALID_RESOURCE_VERSION"));
    }

    @Test
    void bulkDomainAndCommandAdaptersHonorOptInEdgeWeakenedExpectedVersionFailClosed() {
        try (EntityManagerFactory emf = new Configuration()
                .addAnnotatedClass(VersionedEmployee.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:edge-etag-bulk;DB_CLOSE_DELAY=-1")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory();
             EntityManager em = emf.createEntityManager()) {

            em.getTransaction().begin();
            var repository = new JpaRepositoryFactory(em).getRepository(VersionedEmployeeRepository.class);
            VersionedEmployee employee = new VersionedEmployee();
            employee.id = 1L;
            employee.name = "Initial";
            em.persist(employee);
            em.flush();
            em.clear();

            VersionedEmployeeService service = new VersionedEmployeeService(repository);
            ReflectionTestUtils.setField(service, "entityManager", em);
            ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
            Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
            ResourceVersionEtagService strictEtags = new ResourceVersionEtagService(SECRET, false);
            ResourceVersionEtagService edgeEtags = new ResourceVersionEtagService(SECRET, true);

            String strong = strictEtags.create(SCOPE, RESOURCE_KEY, 1L, 0L);
            String weak = "W/" + strong;
            String tampered = "W/\"" + "C".repeat(43) + "\"";
            BulkEditableFields fields = BulkEditableFields.compile(
                    mapper,
                    mapper.constructType(EmployeeDto.class),
                    mapper.createObjectNode()
                            .put("type", "object")
                            .set("properties", mapper.createObjectNode()
                                    .set("name", mapper.createObjectNode().put("type", "string"))),
                    io.swagger.v3.oas.models.SpecVersion.V31,
                    Set.of("id")
            );
            List<BulkFieldChange> changes = List.of(new BulkFieldChange("name", BulkChangeOperator.SET, mapper.valueToTree("Updated")));
            ResourceMutationContext evalCtx = ResourceMutationContext.bulkEvaluation(BulkMode.UNIFORM_UPDATE, Instant.now());

            // Strict bulk adapter rejects W/"<hmac>"
            var strictAdapter = service.bulkDomainAdapter(mapper, validator, strictEtags, () -> SCOPE);
            assertEquals("INVALID_RESOURCE_VERSION", assertThrows(ResourceVersionPreconditionException.class,
                    () -> strictAdapter.evaluate(1L, weak, changes, evalCtx, fields)).code());

            // Edge-safe bulk adapter accepts W/"<valid-hmac>" and rejects tampered/wildcard
            var edgeAdapter = service.bulkDomainAdapter(mapper, validator, edgeEtags, () -> SCOPE);
            var candidate = edgeAdapter.evaluate(1L, weak, changes, evalCtx, fields);
            assertEquals(strong, candidate.observedVersion());
            assertEquals("STALE_RESOURCE_VERSION", assertThrows(ResourceVersionPreconditionException.class,
                    () -> edgeAdapter.evaluate(1L, tampered, changes, evalCtx, fields)).code());
            assertEquals("INVALID_RESOURCE_VERSION", assertThrows(ResourceVersionPreconditionException.class,
                    () -> edgeAdapter.evaluate(1L, "W/*", changes, evalCtx, fields)).code());

            // Bulk domain command adapter enforces the same contract
            var strictCommand = service.bulkDomainCommandAdapter(mapper, strictEtags, () -> SCOPE);
            assertEquals("INVALID_RESOURCE_VERSION", assertThrows(ResourceVersionPreconditionException.class,
                    () -> strictCommand.evaluate(1L, weak, mapper.createObjectNode())).code());

            var edgeCommand = service.bulkDomainCommandAdapter(mapper, edgeEtags, () -> SCOPE);
            assertEquals(strong, edgeCommand.evaluate(1L, weak, mapper.createObjectNode()).observedVersion());
            assertEquals("STALE_RESOURCE_VERSION", assertThrows(ResourceVersionPreconditionException.class,
                    () -> edgeCommand.evaluate(1L, tampered, mapper.createObjectNode())).code());

            em.getTransaction().rollback();
        }
    }

    @Test
    void idempotencyReplayNormalizesEdgeWeakenedAndStrongIfMatchToSameFingerprint() {
        EmployeeVersionedService service = org.mockito.Mockito.mock(EmployeeVersionedService.class);
        org.mockito.Mockito.when(service.getResourceKey()).thenReturn(RESOURCE_KEY);
        org.mockito.Mockito.when(service.findById(7L))
                .thenReturn(ResourceRepresentationResult.versioned(new EmployeeDto(7L, "Alice"), 5L));

        java.util.Map<org.praxisplatform.uischema.command.ResourceCommandIdempotencyStore.Identity, String> fingerprints =
                new java.util.concurrent.ConcurrentHashMap<>();
        java.util.Map<org.praxisplatform.uischema.command.ResourceCommandIdempotencyStore.Identity, ResourceRepresentationResult<?>> receipts =
                new java.util.concurrent.ConcurrentHashMap<>();
        org.praxisplatform.uischema.command.ResourceCommandIdempotencyStore store =
                new org.praxisplatform.uischema.command.ResourceCommandIdempotencyStore() {
                    @Override
                    @SuppressWarnings("unchecked")
                    public <T> ResourceRepresentationResult<T> execute(
                            Identity identity,
                            String fingerprint,
                            Class<T> bodyType,
                            Runnable authorize,
                            java.util.function.Supplier<ResourceRepresentationResult<T>> mutation
                    ) {
                        authorize.run();
                        String existingFingerprint = fingerprints.get(identity);
                        if (existingFingerprint != null) {
                            if (!existingFingerprint.equals(fingerprint)) {
                                throw new org.springframework.web.server.ResponseStatusException(
                                        org.springframework.http.HttpStatus.CONFLICT,
                                        "Idempotency-Key fingerprint mismatch");
                            }
                            return (ResourceRepresentationResult<T>) receipts.get(identity);
                        }
                        ResourceRepresentationResult<T> computed = mutation.get();
                        fingerprints.put(identity, fingerprint);
                        receipts.put(identity, computed);
                        return computed;
                    }
                };

        EmployeeVersionedController edgeController = new EmployeeVersionedController(service);
        ResourceVersionEtagService edgeEtags = new ResourceVersionEtagService(SECRET, true);
        ReflectionTestUtils.setField(edgeController, "resourceVersionEtagService", edgeEtags);
        ReflectionTestUtils.setField(edgeController, "resourceVersionScopeProvider",
                (ResourceVersionScopeProvider) () -> SCOPE);
        ReflectionTestUtils.setField(edgeController, "resourceCommandIdempotencyStore", store);

        String strong = edgeEtags.create(SCOPE, RESOURCE_KEY, 7L, 5L);
        String weak = "W/" + strong;
        EmployeeDto payload = new EmployeeDto(7L, "Alice");
        java.util.concurrent.atomic.AtomicInteger executions = new java.util.concurrent.atomic.AtomicInteger();

        var first = edgeController.runIdempotentAction(7L, weak, "idem-1", payload, precondition -> {
            precondition.requireMatch(5L);
            executions.incrementAndGet();
            return ResourceRepresentationResult.versioned(payload, 6L);
        });
        assertEquals(200, first.getStatusCode().value());
        assertEquals(1, executions.get());

        // Replay with strong ETag form and same Idempotency-Key must produce identical fingerprint and NOT re-execute
        var replay = edgeController.runIdempotentAction(7L, strong, "idem-1", payload, precondition -> {
            executions.incrementAndGet();
            throw new AssertionError("Mutation must not re-execute on idempotent replay.");
        });
        assertEquals(200, replay.getStatusCode().value());
        assertEquals(1, executions.get());
        assertEquals(1, fingerprints.size());

        // Strict mode still rejects W/"<hmac>" with 400 INVALID_RESOURCE_VERSION before executing
        EmployeeVersionedController strictController = new EmployeeVersionedController(service);
        ResourceVersionEtagService strictEtags = new ResourceVersionEtagService(SECRET, false);
        ReflectionTestUtils.setField(strictController, "resourceVersionEtagService", strictEtags);
        ReflectionTestUtils.setField(strictController, "resourceVersionScopeProvider",
                (ResourceVersionScopeProvider) () -> SCOPE);
        ReflectionTestUtils.setField(strictController, "resourceCommandIdempotencyStore", store);

        ResourceVersionPreconditionException strictRejected = assertThrows(
                ResourceVersionPreconditionException.class,
                () -> strictController.runIdempotentAction(7L, weak, "idem-strict", payload, precondition -> {
                    precondition.requireMatch(5L);
                    executions.incrementAndGet();
                    return ResourceRepresentationResult.versioned(payload, 6L);
                }));
        assertEquals(400, strictRejected.status().value());
        assertEquals("INVALID_RESOURCE_VERSION", strictRejected.code());
        assertEquals(1, executions.get());
    }

    @Entity(name = "EdgeEtagEmployee")
    @Table(name = "edge_etag_employee")
    static class VersionedEmployee {
        @Id
        Long id;
        @Version
        Long version;
        String name;
    }

    interface VersionedEmployeeRepository extends BaseCrudRepository<VersionedEmployee, Long> {
    }

    record EmployeeDto(Long id, @org.praxisplatform.uischema.annotation.BulkEditable(modes = BulkMode.UNIFORM_UPDATE) String name) {
    }

    static final class EmployeeFilter implements GenericFilterDTO {
    }

    static final class VersionedEmployeeService extends AbstractBaseResourceService<
            VersionedEmployee, EmployeeDto, Long, EmployeeFilter, EmployeeDto, EmployeeDto> {

        VersionedEmployeeService(VersionedEmployeeRepository repository) {
            super(repository, VersionedEmployee.class);
        }

        @Override
        protected String resolveResourceKey() {
            return RESOURCE_KEY;
        }

        @Override
        protected ResourceMapper<VersionedEmployee, EmployeeDto, EmployeeDto, EmployeeDto, Long> getResourceMapper() {
            return new ResourceMapper<>() {
                @Override
                public EmployeeDto toResponse(VersionedEmployee entity) {
                    return new EmployeeDto(entity.id, entity.name);
                }

                @Override
                public VersionedEmployee newEntity(EmployeeDto dto) {
                    VersionedEmployee e = new VersionedEmployee();
                    e.id = dto.id();
                    e.name = dto.name();
                    return e;
                }

                @Override
                public void applyUpdate(VersionedEmployee entity, EmployeeDto dto) {
                    entity.name = dto.name();
                }

                @Override
                public Long extractId(VersionedEmployee entity) {
                    return entity.id;
                }
            };
        }

        @Override
        protected JsonNode evaluateBulkDomainCommandCandidate(Long id, VersionedEmployee candidate, JsonNode parameters) {
            return parameters;
        }
    }

    interface EmployeeVersionedService extends VersionedCreateUpdateResourceService<
            EmployeeDto, Long, EmployeeFilter, EmployeeDto, EmployeeDto> {
    }

    @ApiResource(value = "/employees", resourceKey = RESOURCE_KEY)
    static final class EmployeeVersionedController extends AbstractCreateUpdateResourceController<
            EmployeeDto, Long, EmployeeFilter, EmployeeDto, EmployeeDto> {

        private final EmployeeVersionedService service;

        EmployeeVersionedController(EmployeeVersionedService service) {
            this.service = service;
        }

        @Override
        protected EmployeeVersionedService getService() {
            return service;
        }

        @Override
        protected Long getResponseId(EmployeeDto dto) {
            return dto.id();
        }

        @Override
        protected String getBasePath() {
            return "/employees";
        }

        org.springframework.http.ResponseEntity<?> runIdempotentAction(
                Long id,
                String ifMatch,
                String idempotencyKey,
                Object payload,
                java.util.function.Function<ResourceVersionUpdatePrecondition<Long>, ResourceRepresentationResult<EmployeeDto>> mutation
        ) {
            return executeVersionedItemCommand("approve", id, ifMatch, idempotencyKey, payload, mutation);
        }
    }
}
