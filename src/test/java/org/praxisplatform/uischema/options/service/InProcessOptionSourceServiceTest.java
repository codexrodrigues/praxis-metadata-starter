package org.praxisplatform.uischema.options.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.AiUsagePolicy;
import org.praxisplatform.uischema.annotation.AiVisibilityMode;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.praxisplatform.uischema.dto.OptionDTO;
import org.praxisplatform.uischema.e2e.fixture.E2eFixtureApplication;
import org.praxisplatform.uischema.e2e.fixture.E2eFixtureDataSupport;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.filter.range.RangePayloadNormalizer;
import org.praxisplatform.uischema.filter.relativeperiod.RelativePeriodPayloadNormalizer;
import org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor;
import org.praxisplatform.uischema.options.EntityLookupDescriptor;
import org.praxisplatform.uischema.options.LookupFilterRequest;
import org.praxisplatform.uischema.options.OptionSourceByIdsRequest;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.OptionSourceExecutionMode;
import org.praxisplatform.uischema.options.OptionSourceFilterRequest;
import org.praxisplatform.uischema.options.OptionSourcePolicy;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.options.OptionSourceType;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionService;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InProcessOptionSourceServiceTest {

    @AfterEach
    void cleanUp() {
        RequestContextHolder.resetRequestAttributes();
        LocaleContextHolder.resetLocaleContext();
        SecurityContextHolder.clearContext();
    }

    @Test
    void executesStandaloneProviderInAsyncThreadWithExplicitContextAndNoThreadLocalLeak() throws Exception {
        OptionSourceDescriptor descriptor = new OptionSourceDescriptor(
                "costCenters",
                OptionSourceType.LIGHT_LOOKUP,
                "/cost-centers",
                "costCenterId",
                null,
                "label",
                "id",
                List.of("companyId"),
                OptionSourcePolicy.defaults()
        ).withExecutionMode(OptionSourceExecutionMode.PROVIDER_REQUIRED);

        OptionSourceRegistry registry = OptionSourceRegistry.of(Map.of(Object.class, List.of(descriptor)));
        AtomicReference<OptionSourceExecutionContext> capturedContext = new AtomicReference<>();
        AtomicReference<Locale> capturedLocaleHolder = new AtomicReference<>();

        OptionSourceProvider provider = new OptionSourceProvider() {
            @Override
            public boolean supports(
                    OptionSourceDescriptor d,
                    OptionSourceExecutionContext ctx,
                    OptionSourceOperation op
            ) {
                return "costCenters".equals(d.key());
            }

            @Override
            public Page<OptionDTO<Object>> filter(OptionSourceExecutionRequest<?> request) {
                capturedContext.set(request.context());
                capturedLocaleHolder.set(LocaleContextHolder.getLocale());
                return new PageImpl<>(List.of(new OptionDTO<>("CC-01", "Engineering", null)));
            }

            @Override
            public List<OptionDTO<Object>> byIds(OptionSourceExecutionRequest<?> request) {
                capturedContext.set(request.context());
                capturedLocaleHolder.set(LocaleContextHolder.getLocale());
                return List.of(new OptionDTO<>("CC-01", "Engineering", null));
            }
        };

        OptionSourceContextResolver hostPreservingResolver = (d, op) -> new OptionSourceExecutionContext(
                d.key(),
                d.type(),
                d.resourcePath(),
                op,
                Map.of("hostKey", "host-secret")
        );

        CompositeOptionSourceQueryExecutor executor = new CompositeOptionSourceQueryExecutor(
                new DefaultOptionSourceProviderRegistry(List.of(provider)),
                new OptionSourceRequestValidator(),
                hostPreservingResolver
        );

        InProcessOptionSourceService service = new InProcessOptionSourceService(
                registry,
                executor,
                List.of(),
                List.of(),
                new ObjectMapper(),
                List.of(),
                200,
                200,
                "",
                (desc, op, ctx) -> {
                    if (!ctx.authorities().contains("COST_CENTER_READ")) {
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "missing authority");
                    }
                }
        );

        Principal principal = () -> "agent-runner";
        OptionSourceInvocationContext invocationContext = OptionSourceInvocationContext.builder()
                .tenant("tenant-42")
                .locale(Locale.forLanguageTag("pt-BR"))
                .principal(principal)
                .authorities(Set.of("COST_CENTER_READ"))
                .header("X-Env", "staging")
                .attribute("hostKey", "caller-should-not-override")
                .attribute("correlationId", "corr-123")
                .build();

        Page<OptionDTO<Object>> page = CompletableFuture.supplyAsync(() -> {
            assertNull(RequestContextHolder.getRequestAttributes());
            Page<OptionDTO<Object>> result = service.filterOptions(
                    "/cost-centers",
                    "costCenters",
                    InProcessOptionSourceFilterRequest.builder()
                            .filterParam("companyId", 10L)
                            .search("Eng")
                            .build(),
                    PageRequest.of(0, 10),
                    invocationContext
            );
            assertTrue(OptionSourceExecutionScope.current().isEmpty());
            return result;
        }).get();

        assertEquals(1, page.getTotalElements());
        assertEquals("CC-01", page.getContent().getFirst().id());
        OptionSourceExecutionContext ctx = capturedContext.get();
        assertNotNull(ctx);
        assertEquals("tenant-42", ctx.tenant().orElse(null));
        assertEquals(Locale.forLanguageTag("pt-BR"), ctx.locale().orElse(null));
        assertEquals(principal, ctx.principal().orElse(null));
        assertEquals(Set.of("COST_CENTER_READ"), ctx.authorities());
        assertEquals("host-secret", ctx.attributes().get("hostKey"));
        assertEquals("corr-123", ctx.attributes().get("correlationId"));
        assertEquals(Locale.forLanguageTag("pt-BR"), capturedLocaleHolder.get());

        List<OptionDTO<Object>> byIds = CompletableFuture.supplyAsync(() -> {
            assertNull(RequestContextHolder.getRequestAttributes());
            return service.byIdsOptions(
                    "/cost-centers/",
                    "costCenters",
                    InProcessOptionSourceByIdsRequest.ofIds(List.of("CC-01")),
                    invocationContext
            );
        }).get();
        assertEquals(1, byIds.size());
        assertEquals("Engineering", byIds.getFirst().label());
    }

    @Test
    @SuppressWarnings("unchecked")
    void resolvesControllerOwnedCrossResourceOptionSourceAndApiPrefixToggle() throws Exception {
        OptionSourceDescriptor crossResourceDescriptor = new OptionSourceDescriptor(
                "departmentRef",
                OptionSourceType.RESOURCE_ENTITY,
                "/departments",
                "departmentId",
                null,
                "nome",
                "id",
                List.of(),
                OptionSourcePolicy.defaults()
        ).withExecutionMode(OptionSourceExecutionMode.PROVIDER_REQUIRED);

        BaseResourceQueryService<Object, Long, org.praxisplatform.uischema.filter.dto.GenericFilterDTO> owningService =
                org.mockito.Mockito.mock(BaseResourceQueryService.class);
        org.mockito.Mockito.when(owningService.hasOptionSource("departmentRef")).thenReturn(true);
        org.mockito.Mockito.when(owningService.resolveOptionSource("departmentRef")).thenReturn(crossResourceDescriptor);
        org.mockito.Mockito.when(owningService.filterOptionSourceOptions(
                org.mockito.ArgumentMatchers.eq("departmentRef"),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()
        )).thenReturn(new PageImpl<>(List.of(new OptionDTO<>(7L, "Finance", null))));

        @ApiResource(value = "/employees", resourceKey = "hr.employees")
        class DummyEmployeeController extends AbstractResourceQueryController<Object, Long, org.praxisplatform.uischema.filter.dto.GenericFilterDTO> {
            @Override
            protected BaseResourceQueryService<Object, Long, org.praxisplatform.uischema.filter.dto.GenericFilterDTO> getService() {
                return owningService;
            }

            @Override
            protected Long getResponseId(Object dto) {
                return null;
            }
        }

        ObjectProvider<BaseResourceQueryService<?, ?, ?>> emptyServices =
                new org.springframework.beans.factory.support.StaticListableBeanFactory().getBeanProvider(
                        org.springframework.core.ResolvableType.forClass(BaseResourceQueryService.class));
        var controllerFactory = new org.springframework.beans.factory.support.StaticListableBeanFactory();
        controllerFactory.addBean("dummyEmployeeController", new DummyEmployeeController());
        ObjectProvider<AbstractResourceQueryController<?, ?, ?>> controllersProvider =
                controllerFactory.getBeanProvider(org.springframework.core.ResolvableType.forClass(AbstractResourceQueryController.class));

        OptionSourceQueryExecutor unusedExecutor = org.mockito.Mockito.mock(OptionSourceQueryExecutor.class);
        InProcessOptionSourceService service = new InProcessOptionSourceService(
                OptionSourceRegistry.empty(),
                unusedExecutor,
                emptyServices,
                controllersProvider,
                null
        );

        assertTrue(service.resolveDescriptor("/api/employees", "departmentRef").isPresent());
        Page<OptionDTO<Object>> page = CompletableFuture.supplyAsync(() -> {
            assertNull(RequestContextHolder.getRequestAttributes());
            return service.filterOptions(
                    "/api/employees",
                    "departmentRef",
                    InProcessOptionSourceFilterRequest.empty(),
                    PageRequest.of(0, 10),
                    OptionSourceInvocationContext.builder().tenant("t-1").build()
            );
        }).get();
        assertEquals(1, page.getTotalElements());
        assertEquals("Finance", page.getContent().getFirst().label());
    }

    @Test
    void autoConfigurationRegistersBeansWithConditionalOnMissingBean() {
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        JacksonAutoConfiguration.class,
                        org.praxisplatform.uischema.configuration.OpenApiUiSchemaAutoConfiguration.class
                ));

        runner.run(ctx -> {
            assertTrue(ctx.containsBean("filteredSchemaProjectionService"));
            assertTrue(ctx.containsBean("inProcessOptionSourceService"));
            assertNotNull(ctx.getBean(FilteredSchemaProjectionService.class));
            assertNotNull(ctx.getBean(InProcessOptionSourceService.class));
        });

        runner.withUserConfiguration(CustomBeansConfig.class).run(ctx -> {
            assertSame(ctx.getBean(CustomBeansConfig.class).customInProcess, ctx.getBean(InProcessOptionSourceService.class));
        });
    }

    @Test
    void standaloneFallbackFailsClosedWithoutAuthorizerAndAlwaysBlocksJpaWithoutOwner() {
        OptionSourceDescriptor nonJpaDescriptor = new OptionSourceDescriptor(
                "costCenters",
                OptionSourceType.LIGHT_LOOKUP,
                "/cost-centers",
                "costCenterId",
                null,
                "label",
                "id",
                List.of(),
                OptionSourcePolicy.defaults()
        ).withExecutionMode(OptionSourceExecutionMode.PROVIDER_REQUIRED);
        OptionSourceDescriptor jpaDescriptor = new OptionSourceDescriptor(
                "employeesLookup",
                OptionSourceType.RESOURCE_ENTITY,
                "/employees",
                "employeeId",
                null,
                "name",
                "id",
                List.of(),
                OptionSourcePolicy.defaults()
        ).withExecutionMode(OptionSourceExecutionMode.JPA);

        OptionSourceRegistry registry = OptionSourceRegistry.of(Map.of(
                Object.class, List.of(nonJpaDescriptor, jpaDescriptor)
        ));
        OptionSourceQueryExecutor executor = org.mockito.Mockito.mock(OptionSourceQueryExecutor.class);

        InProcessOptionSourceService unguarded = new InProcessOptionSourceService(
                registry, executor, List.of(), new ObjectMapper());

        ResponseStatusException noAuthFilter = assertThrows(ResponseStatusException.class, () ->
                unguarded.filterOptions("/cost-centers", "costCenters",
                        InProcessOptionSourceFilterRequest.empty(), PageRequest.of(0, 10),
                        OptionSourceInvocationContext.empty()));
        assertEquals(HttpStatus.FORBIDDEN, noAuthFilter.getStatusCode());

        ResponseStatusException noAuthByIds = assertThrows(ResponseStatusException.class, () ->
                unguarded.byIdsOptions("/cost-centers", "costCenters",
                        InProcessOptionSourceByIdsRequest.ofIds(List.of("CC-01")),
                        OptionSourceInvocationContext.empty()));
        assertEquals(HttpStatus.FORBIDDEN, noAuthByIds.getStatusCode());
        org.mockito.Mockito.verifyNoInteractions(executor);

        InProcessOptionSourceService withAuthorizer = new InProcessOptionSourceService(
                registry,
                executor,
                List.of(),
                List.of(),
                new ObjectMapper(),
                List.of(),
                200,
                200,
                "",
                (d, op, ctx) -> { }
        );
        ResponseStatusException jpaWithoutOwner = assertThrows(ResponseStatusException.class, () ->
                withAuthorizer.filterOptions("/employees", "employeesLookup",
                        InProcessOptionSourceFilterRequest.empty(), PageRequest.of(0, 10),
                        OptionSourceInvocationContext.empty()));
        assertEquals(HttpStatus.FORBIDDEN, jpaWithoutOwner.getStatusCode());
        org.mockito.Mockito.verifyNoInteractions(executor);
    }

    @Test
    @SuppressWarnings("unchecked")
    void invokesProxiedControllerPreservingPreAuthorizeLimitsAndNormalizers() {
        OptionSourceDescriptor descriptor = new OptionSourceDescriptor(
                "payrollProfile",
                OptionSourceType.DISTINCT_DIMENSION,
                "/secured-employees",
                "payrollProfile",
                null,
                "payrollProfileLabel",
                "payrollProfile",
                List.of(),
                OptionSourcePolicy.defaults()
        ).withExecutionMode(OptionSourceExecutionMode.PROVIDER_REQUIRED);

        AtomicReference<OptionSourceFilterRequest<SecuredFilterDto>> capturedFilterRequest = new AtomicReference<>();
        BaseResourceQueryService<SecuredResponseDto, Long, SecuredFilterDto> backingService =
                org.mockito.Mockito.mock(BaseResourceQueryService.class);
        org.mockito.Mockito.when(backingService.hasOptionSource("payrollProfile")).thenReturn(true);
        org.mockito.Mockito.when(backingService.resolveOptionSource("payrollProfile")).thenReturn(descriptor);
        org.mockito.Mockito.when(backingService.getOptionSourceDatasetVersion("payrollProfile"))
                .thenReturn(Optional.empty());
        org.mockito.Mockito.when(backingService.filterOptionSourceOptions(
                org.mockito.ArgumentMatchers.eq("payrollProfile"),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()
        )).thenAnswer(inv -> {
            capturedFilterRequest.set(inv.getArgument(1));
            return new PageImpl<>(List.of(new OptionDTO<>("CLT", "CLT", null)));
        });

        @ApiResource(value = "/secured-employees", resourceKey = "hr.secured-employees")
        class SecuredController extends AbstractResourceQueryController<SecuredResponseDto, Long, SecuredFilterDto> {
            @Override
            protected BaseResourceQueryService<SecuredResponseDto, Long, SecuredFilterDto> getService() {
                return backingService;
            }

            @Override
            protected Long getResponseId(SecuredResponseDto dto) {
                return dto != null ? dto.id() : null;
            }

            @Override
            @PreAuthorize("hasRole('ADMIN')")
            public ResponseEntity<Page<OptionDTO<Object>>> filterOptionSourceOptions(
                    String sourceKey,
                    com.fasterxml.jackson.databind.JsonNode request,
                    String search,
                    String searchStrategy,
                    List<String> includeIds,
                    int page,
                    int size,
                    MultiValueMap<String, String> queryParams
            ) {
                return super.filterOptionSourceOptions(
                        sourceKey, request, search, searchStrategy, includeIds, page, size, queryParams);
            }
        }

        ProxyFactory proxyFactory = new ProxyFactory(new SecuredController());
        proxyFactory.setProxyTargetClass(true);
        proxyFactory.addAdvice((MethodInterceptor) invocation -> {
            PreAuthorize preAuth = AnnotatedElementUtils.findMergedAnnotation(
                    invocation.getMethod(), PreAuthorize.class);
            if (preAuth != null) {
                var auth = SecurityContextHolder.getContext().getAuthentication();
                boolean hasAdmin = auth != null && auth.getAuthorities().stream()
                        .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
                if (!hasAdmin) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN, "PreAuthorize denied");
                }
            }
            return invocation.proceed();
        });
        AbstractResourceQueryController<?, ?, ?> proxiedController =
                (AbstractResourceQueryController<?, ?, ?>) proxyFactory.getProxy();

        Clock fixedClock = Clock.fixed(Instant.parse("2026-06-15T12:00:00Z"), ZoneOffset.UTC);
        InProcessOptionSourceService service = new InProcessOptionSourceService(
                OptionSourceRegistry.empty(),
                org.mockito.Mockito.mock(OptionSourceQueryExecutor.class),
                List.of(),
                List.of(proxiedController),
                new ObjectMapper().findAndRegisterModules(),
                List.of(new RangePayloadNormalizer(), new RelativePeriodPayloadNormalizer(fixedClock)),
                25,
                5,
                "",
                null
        );

        // Even with ROLE_ADMIN inside OptionSourceInvocationContext, SecurityContext lacks ROLE_ADMIN -> proxy denies!
        ResponseStatusException denied = assertThrows(ResponseStatusException.class, () ->
                service.filterOptions(
                        "/secured-employees",
                        "payrollProfile",
                        InProcessOptionSourceFilterRequest.empty(),
                        PageRequest.of(0, 10),
                        OptionSourceInvocationContext.builder().authorities(Set.of("ROLE_ADMIN")).build()
                ));
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatusCode());

        // Pagination max size and by-ids max are enforced before execution
        ResponseStatusException pageTooBig = assertThrows(ResponseStatusException.class, () ->
                service.filterOptions("/secured-employees", "payrollProfile",
                        InProcessOptionSourceFilterRequest.empty(), PageRequest.of(0, 26),
                        OptionSourceInvocationContext.empty()));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, pageTooBig.getStatusCode());

        ResponseStatusException idsTooMany = assertThrows(ResponseStatusException.class, () ->
                service.byIdsOptions("/secured-employees", "payrollProfile",
                        InProcessOptionSourceByIdsRequest.ofIds(List.of(1, 2, 3, 4, 5, 6)),
                        OptionSourceInvocationContext.empty()));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, idsTooMany.getStatusCode());

        // With real SecurityContext authentication, proxied controller succeeds and applies Range + RelativePeriod normalizers
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("admin", "pw", "ROLE_ADMIN"));
        Page<OptionDTO<Object>> page = service.filterOptions(
                "/secured-employees",
                "payrollProfile",
                InProcessOptionSourceFilterRequest.builder()
                        .filterParam("salary", Map.of("from", 1000, "to", 2500))
                        .filterParam("admissionDatePreset", "thisMonth")
                        .build(),
                PageRequest.of(0, 10),
                OptionSourceInvocationContext.empty()
        );
        assertEquals(1, page.getTotalElements());
        assertNotNull(capturedFilterRequest.get());
        SecuredFilterDto normalized = capturedFilterRequest.get().filter();
        assertNotNull(normalized);
        assertEquals(List.of(new BigDecimal("1000"), new BigDecimal("2500")), normalized.getSalary());
        assertEquals(List.of(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 15)), normalized.getAdmissionDate());
    }

    @Test
    @SuppressWarnings("unchecked")
    void supportsStandardOptionsEndpointsInvokingApplyOptionsGovernanceAndPreAuthorize() {
        AtomicBoolean governanceDecorated = new AtomicBoolean(false);
        ResourceGovernanceInterceptor governanceInterceptor = new ResourceGovernanceInterceptor() {
            @Override
            public <E, ID> List<OptionDTO<ID>> decorateOptions(
                    BaseResourceQueryService<?, ?, ?> service,
                    List<E> entities,
                    List<OptionDTO<ID>> options,
                    String operation
            ) {
                governanceDecorated.set(true);
                return options.stream()
                        .map(opt -> new OptionDTO<>(opt.id(), opt.label() + " [gov:" + operation + "]", opt.extra()))
                        .toList();
            }
        };

        org.praxisplatform.uischema.repository.base.BaseCrudRepository<SecuredResponseDto, Long> repository =
                org.mockito.Mockito.mock(org.praxisplatform.uischema.repository.base.BaseCrudRepository.class);
        org.mockito.Mockito.when(repository.findAll(
                org.mockito.ArgumentMatchers.any(org.springframework.data.jpa.domain.Specification.class),
                org.mockito.ArgumentMatchers.any(Pageable.class)
        )).thenAnswer(inv -> new PageImpl<>(
                List.of(new SecuredResponseDto(1L, "Alice")),
                inv.getArgument(1),
                1
        ));
        org.mockito.Mockito.when(repository.findAllById(org.mockito.ArgumentMatchers.anyIterable()))
                .thenReturn(List.of(new SecuredResponseDto(1L, "Alice")));

        org.praxisplatform.uischema.mapper.base.ResourceMapper<
                SecuredResponseDto, SecuredResponseDto, ?, ?, Long> mapper =
                org.mockito.Mockito.mock(org.praxisplatform.uischema.mapper.base.ResourceMapper.class);
        org.mockito.Mockito.when(mapper.extractId(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(inv -> {
                    SecuredResponseDto dto = inv.getArgument(0);
                    return dto != null ? dto.id() : null;
                });

        org.praxisplatform.uischema.service.base.AbstractReadOnlyResourceService<
                SecuredResponseDto, SecuredResponseDto, Long, SecuredFilterDto> resourceService =
                new org.praxisplatform.uischema.service.base.AbstractReadOnlyResourceService<>(
                        repository, SecuredResponseDto.class) {
                    @Override
                    protected org.praxisplatform.uischema.mapper.base.ResourceMapper<
                            SecuredResponseDto, SecuredResponseDto, ?, ?, Long> getResourceMapper() {
                        return mapper;
                    }

                    @Override
                    protected org.praxisplatform.uischema.mapper.base.OptionMapper<SecuredResponseDto, Long> getOptionMapper() {
                        return dto -> new OptionDTO<>(dto.id(), dto.name(), null);
                    }
                };
        resourceService.setResourceGovernanceInterceptors(List.of(governanceInterceptor));

        @ApiResource(value = "/standard-opts", resourceKey = "hr.standard-opts")
        class StandardOptionsController extends AbstractResourceQueryController<SecuredResponseDto, Long, SecuredFilterDto> {
            @Override
            protected BaseResourceQueryService<SecuredResponseDto, Long, SecuredFilterDto> getService() {
                return resourceService;
            }

            @Override
            protected Long getResponseId(SecuredResponseDto dto) {
                return dto != null ? dto.id() : null;
            }

            @Override
            @PreAuthorize("hasRole('OPTIONS_USER')")
            public ResponseEntity<Page<OptionDTO<Long>>> filterOptions(
                    SecuredFilterDto filterDTO, int page, int size, MultiValueMap<String, String> queryParams) {
                return super.filterOptions(filterDTO, page, size, queryParams);
            }

            @Override
            @PreAuthorize("hasRole('OPTIONS_USER')")
            public ResponseEntity<List<OptionDTO<Long>>> getOptionsByIds(List<Long> ids) {
                return super.getOptionsByIds(ids);
            }
        }

        ProxyFactory pf = new ProxyFactory(new StandardOptionsController());
        pf.setProxyTargetClass(true);
        pf.addAdvice((MethodInterceptor) invocation -> {
            if (AnnotatedElementUtils.findMergedAnnotation(invocation.getMethod(), PreAuthorize.class) != null) {
                var auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth == null || auth.getAuthorities().stream().noneMatch(a -> "ROLE_OPTIONS_USER".equals(a.getAuthority()))) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Denied");
                }
            }
            return invocation.proceed();
        });
        AbstractResourceQueryController<?, ?, ?> controller = (AbstractResourceQueryController<?, ?, ?>) pf.getProxy();

        InProcessOptionSourceService service = new InProcessOptionSourceService(
                OptionSourceRegistry.empty(),
                org.mockito.Mockito.mock(OptionSourceQueryExecutor.class),
                List.of(),
                List.of(controller),
                new ObjectMapper().findAndRegisterModules(),
                List.of(new RangePayloadNormalizer()),
                200,
                200,
                "",
                null
        );

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () ->
                service.filterResourceOptions("/standard-opts", Map.of(), PageRequest.of(0, 10),
                        OptionSourceInvocationContext.empty())).getStatusCode());
        assertFalse(governanceDecorated.get());

        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("user", "pw", "ROLE_OPTIONS_USER"));
        Page<OptionDTO<Object>> filterResult = service.filterOptions(
                "/standard-opts/options/filter",
                null,
                InProcessOptionSourceFilterRequest.builder().filterParam("salary", Map.of("from", 500)).build(),
                PageRequest.of(0, 10),
                OptionSourceInvocationContext.empty()
        );
        assertTrue(governanceDecorated.get());
        assertEquals("Alice [gov:filterOptions]", filterResult.getContent().getFirst().label());

        List<OptionDTO<Object>> byIdsResult = service.byIdsOptions(
                "/standard-opts/options/by-ids",
                null,
                InProcessOptionSourceByIdsRequest.ofIds(List.of(1L)),
                OptionSourceInvocationContext.empty()
        );
        assertEquals("Alice [gov:byIdsOptions]", byIdsResult.getFirst().label());
    }

    @Test
    @SuppressWarnings("unchecked")
    void enforcesDomainGovernanceAiVisibilityAndPathPrecedenceAndFailClosedFilterDto() {
        OptionSourceDescriptor hiddenDescriptor = new OptionSourceDescriptor(
                "secretField",
                OptionSourceType.DISTINCT_DIMENSION,
                "/governed-employees",
                "secretCode",
                null,
                "secretCode",
                "id",
                List.of(),
                OptionSourcePolicy.defaults()
        ).withExecutionMode(OptionSourceExecutionMode.PROVIDER_REQUIRED);
        OptionSourceDescriptor maskedDescriptor = new OptionSourceDescriptor(
                "maskedField",
                OptionSourceType.DISTINCT_DIMENSION,
                "/governed-employees",
                "maskedPhone",
                null,
                "maskedPhone",
                "id",
                List.of(),
                OptionSourcePolicy.defaults()
        ).withExecutionMode(OptionSourceExecutionMode.PROVIDER_REQUIRED);
        OptionSourceDescriptor publicDescriptor = new OptionSourceDescriptor(
                "publicField",
                OptionSourceType.DISTINCT_DIMENSION,
                "/governed-employees",
                "publicName",
                null,
                "publicName",
                "id",
                List.of(),
                OptionSourcePolicy.defaults()
        ).withExecutionMode(OptionSourceExecutionMode.PROVIDER_REQUIRED);

        BaseResourceQueryService<GovernedResponseDto, Long, SecuredFilterDto> governedService =
                org.mockito.Mockito.mock(BaseResourceQueryService.class);
        org.mockito.Mockito.when(governedService.hasOptionSource("secretField")).thenReturn(true);
        org.mockito.Mockito.when(governedService.resolveOptionSource("secretField")).thenReturn(hiddenDescriptor);
        org.mockito.Mockito.when(governedService.hasOptionSource("maskedField")).thenReturn(true);
        org.mockito.Mockito.when(governedService.resolveOptionSource("maskedField")).thenReturn(maskedDescriptor);
        org.mockito.Mockito.when(governedService.hasOptionSource("publicField")).thenReturn(true);
        org.mockito.Mockito.when(governedService.resolveOptionSource("publicField")).thenReturn(publicDescriptor);
        org.mockito.Mockito.when(governedService.filterOptionSourceOptions(
                org.mockito.ArgumentMatchers.eq("publicField"),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()
        )).thenReturn(new PageImpl<>(List.of(new OptionDTO<>(1L, "Public", null))));

        @ApiResource(value = "/governed-employees", resourceKey = "hr.governed")
        class GovernedController extends AbstractResourceQueryController<GovernedResponseDto, Long, SecuredFilterDto> {
            @Override protected BaseResourceQueryService<GovernedResponseDto, Long, SecuredFilterDto> getService() { return governedService; }
            @Override protected Long getResponseId(GovernedResponseDto dto) { return dto != null ? dto.id() : null; }
        }

        // Exact collision (/collision vs /api/collision) + multi-path (@ApiResource/@RequestMapping) + root "/"
        OptionSourceDescriptor exactDesc = new OptionSourceDescriptor(
                "tag", OptionSourceType.LIGHT_LOOKUP, "/collision", "tag", null, "tag", "id", List.of(), OptionSourcePolicy.defaults());
        OptionSourceDescriptor apiDesc = new OptionSourceDescriptor(
                "tag", OptionSourceType.LIGHT_LOOKUP, "/api/collision", "tag", null, "tag", "id", List.of(), OptionSourcePolicy.defaults());
        BaseResourceQueryService<SecuredResponseDto, Long, SecuredFilterDto> exactSvc =
                org.mockito.Mockito.mock(BaseResourceQueryService.class);
        org.mockito.Mockito.when(exactSvc.hasOptionSource("tag")).thenReturn(true);
        org.mockito.Mockito.when(exactSvc.resolveOptionSource("tag")).thenReturn(exactDesc);
        org.mockito.Mockito.when(exactSvc.filterOptionSourceOptions(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new PageImpl<>(List.of(new OptionDTO<>("EXACT", "Exact Controller", null))));

        BaseResourceQueryService<SecuredResponseDto, Long, SecuredFilterDto> apiSvc =
                org.mockito.Mockito.mock(BaseResourceQueryService.class);
        org.mockito.Mockito.when(apiSvc.hasOptionSource("tag")).thenReturn(true);
        org.mockito.Mockito.when(apiSvc.resolveOptionSource("tag")).thenReturn(apiDesc);
        org.mockito.Mockito.when(apiSvc.filterOptionSourceOptions(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new PageImpl<>(List.of(new OptionDTO<>("API", "Api Controller", null))));

        @ApiResource(value = {"/collision", "/multi-alias"}, resourceKey = "hr.exact")
        @RequestMapping({"/collision", "/legacy-alias"})
        class ExactController extends AbstractResourceQueryController<SecuredResponseDto, Long, SecuredFilterDto> {
            @Override protected BaseResourceQueryService<SecuredResponseDto, Long, SecuredFilterDto> getService() { return exactSvc; }
            @Override protected Long getResponseId(SecuredResponseDto dto) { return null; }
        }

        @ApiResource(value = "/api/collision", resourceKey = "hr.api")
        class ApiController extends AbstractResourceQueryController<SecuredResponseDto, Long, SecuredFilterDto> {
            @Override protected BaseResourceQueryService<SecuredResponseDto, Long, SecuredFilterDto> getService() { return apiSvc; }
            @Override protected Long getResponseId(SecuredResponseDto dto) { return null; }
        }

        // Root "/" controller + abstract GenericFilterDTO fail-closed check
        OptionSourceDescriptor rootDesc = new OptionSourceDescriptor(
                "rootOpt", OptionSourceType.LIGHT_LOOKUP, "/", "rootOpt", null, "rootOpt", "id", List.of(), OptionSourcePolicy.defaults());
        BaseResourceQueryService<Object, Long, GenericFilterDTO> rootSvc =
                org.mockito.Mockito.mock(BaseResourceQueryService.class);
        org.mockito.Mockito.when(rootSvc.hasOptionSource("rootOpt")).thenReturn(true);
        org.mockito.Mockito.when(rootSvc.resolveOptionSource("rootOpt")).thenReturn(rootDesc);
        org.mockito.Mockito.when(rootSvc.filterOptionSourceOptions(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new PageImpl<>(List.of(new OptionDTO<>("R", "Root", null))));

        @ApiResource(value = "/", resourceKey = "hr.root")
        class RootController extends AbstractResourceQueryController<Object, Long, GenericFilterDTO> {
            @Override protected BaseResourceQueryService<Object, Long, GenericFilterDTO> getService() { return rootSvc; }
            @Override protected Long getResponseId(Object dto) { return null; }
        }

        InProcessOptionSourceService service = new InProcessOptionSourceService(
                OptionSourceRegistry.empty(),
                org.mockito.Mockito.mock(OptionSourceQueryExecutor.class),
                List.of(),
                List.of(new GovernedController(), new ExactController(), new ApiController(), new RootController()),
                new ObjectMapper().findAndRegisterModules(),
                List.of(),
                200,
                200,
                "/ctx",
                null
        );

        // 1. @DomainGovernance / aiUsage.visibility checks
        assertFalse(service.isAiVisibilityAllowed("/governed-employees", "secretField"));
        assertFalse(service.isAiVisibilityAllowed("/governed-employees", "maskedField"));
        assertTrue(service.isAiVisibilityAllowed("/governed-employees", "publicField"));

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () ->
                service.filterOptions("/governed-employees", "secretField",
                        InProcessOptionSourceFilterRequest.empty(), PageRequest.of(0, 10),
                        OptionSourceInvocationContext.empty())).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () ->
                service.byIdsOptions("/governed-employees", "maskedField",
                        InProcessOptionSourceByIdsRequest.ofIds(List.of(1L)),
                        OptionSourceInvocationContext.empty())).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () ->
                service.filterOptions("/governed-employees", "publicField",
                        InProcessOptionSourceFilterRequest.builder().filterParam("secretCode", "X").build(),
                        PageRequest.of(0, 10),
                        OptionSourceInvocationContext.empty())).getStatusCode());
        assertEquals(1, service.filterOptions("/governed-employees", "publicField",
                InProcessOptionSourceFilterRequest.empty(), PageRequest.of(0, 10),
                OptionSourceInvocationContext.empty()).getTotalElements());

        // 2. Exact match precedence on /collision vs /api/collision + multi-paths + /ctx root normalization
        assertEquals("EXACT", service.filterOptions("/collision", "tag",
                InProcessOptionSourceFilterRequest.empty(), PageRequest.of(0, 10),
                OptionSourceInvocationContext.empty()).getContent().getFirst().id());
        assertEquals("API", service.filterOptions("/api/collision", "tag",
                InProcessOptionSourceFilterRequest.empty(), PageRequest.of(0, 10),
                OptionSourceInvocationContext.empty()).getContent().getFirst().id());
        assertEquals("EXACT", service.filterOptions("/legacy-alias", "tag",
                InProcessOptionSourceFilterRequest.empty(), PageRequest.of(0, 10),
                OptionSourceInvocationContext.empty()).getContent().getFirst().id());
        assertEquals("R", service.filterOptions("/ctx", "rootOpt",
                InProcessOptionSourceFilterRequest.empty(), PageRequest.of(0, 10),
                OptionSourceInvocationContext.empty()).getContent().getFirst().id());

        // 3. Fail-closed when non-empty resourceFilterMap cannot resolve a concrete FilterDTO class
        assertThrows(IllegalStateException.class, () ->
                service.filterOptions("/", "rootOpt",
                        InProcessOptionSourceFilterRequest.builder().filterParam("name", "abc").build(),
                        PageRequest.of(0, 10),
                        OptionSourceInvocationContext.empty()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void enforcesGovernanceAcrossStructuredFiltersSortDependencyMapAndRejectsUnpagedAndControllerBypass() {
        OptionSourceDescriptor publicWithDepMapping = new OptionSourceDescriptor(
                "publicWithDep",
                OptionSourceType.DISTINCT_DIMENSION,
                "/governed-employees",
                "publicName",
                null,
                "publicName",
                "id",
                List.of("deptFilter"),
                Map.of("deptFilter", "secretCode"),
                OptionSourcePolicy.defaults(),
                null
        ).withExecutionMode(OptionSourceExecutionMode.PROVIDER_REQUIRED);
        OptionSourceDescriptor publicDesc = new OptionSourceDescriptor(
                "publicField",
                OptionSourceType.DISTINCT_DIMENSION,
                "/governed-employees",
                "publicName",
                null,
                "publicName",
                "id",
                List.of(),
                OptionSourcePolicy.defaults()
        ).withExecutionMode(OptionSourceExecutionMode.PROVIDER_REQUIRED);

        BaseResourceQueryService<GovernedResponseDto, Long, SecuredFilterDto> governedService =
                org.mockito.Mockito.mock(BaseResourceQueryService.class);
        org.mockito.Mockito.when(governedService.hasOptionSource("publicField")).thenReturn(true);
        org.mockito.Mockito.when(governedService.resolveOptionSource("publicField")).thenReturn(publicDesc);
        org.mockito.Mockito.when(governedService.hasOptionSource("publicWithDep")).thenReturn(true);
        org.mockito.Mockito.when(governedService.resolveOptionSource("publicWithDep")).thenReturn(publicWithDepMapping);
        org.mockito.Mockito.when(governedService.getOptionSourceRegistry()).thenReturn(OptionSourceRegistry.of(
                Map.of(GovernedResponseDto.class, List.of(publicDesc, publicWithDepMapping))
        ));
        org.mockito.Mockito.when(governedService.filterOptionSourceOptions(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new PageImpl<>(List.of(new OptionDTO<>(1L, "Public", null))));

        @ApiResource(value = "/governed-employees", resourceKey = "hr.governed")
        @PreAuthorize("hasRole('HR_ADMIN')")
        class PreAuthGovernedController extends AbstractResourceQueryController<GovernedResponseDto, Long, SecuredFilterDto> {
            @Override protected BaseResourceQueryService<GovernedResponseDto, Long, SecuredFilterDto> getService() { return governedService; }
            @Override protected Long getResponseId(GovernedResponseDto dto) { return dto != null ? dto.id() : null; }
        }

        ProxyFactory factory = new ProxyFactory(new PreAuthGovernedController());
        factory.setProxyTargetClass(true);
        factory.addAdvice((MethodInterceptor) invocation -> {
            java.lang.reflect.Method method = invocation.getMethod();
            boolean hasPreAuthorize = AnnotatedElementUtils.hasAnnotation(method, PreAuthorize.class)
                    || AnnotatedElementUtils.hasAnnotation(invocation.getThis().getClass(), PreAuthorize.class);
            if (hasPreAuthorize) {
                var auth = SecurityContextHolder.getContext().getAuthentication();
                boolean allowed = auth != null && auth.getAuthorities().stream()
                        .anyMatch(a -> "ROLE_HR_ADMIN".equals(a.getAuthority()));
                if (!allowed) {
                    throw new org.springframework.security.access.AccessDeniedException("PreAuthorize denied");
                }
            }
            return invocation.proceed();
        });
        AbstractResourceQueryController<?, ?, ?> proxiedController =
                (AbstractResourceQueryController<?, ?, ?>) factory.getProxy();

        // Also register an unmatched alias on governedService so even service-path fallback routes via proxiedController.
        OptionSourceDescriptor aliasOnlyInService = new OptionSourceDescriptor(
                "aliasField",
                OptionSourceType.DISTINCT_DIMENSION,
                "/governed-service-alias",
                "publicName",
                null,
                "publicName",
                "id",
                List.of(),
                OptionSourcePolicy.defaults()
        );
        org.mockito.Mockito.when(governedService.hasOptionSource("aliasField")).thenReturn(true);
        org.mockito.Mockito.when(governedService.resolveOptionSource("aliasField")).thenReturn(aliasOnlyInService);
        org.mockito.Mockito.when(governedService.getOptionSourceRegistry()).thenReturn(OptionSourceRegistry.of(
                Map.of(GovernedResponseDto.class, List.of(publicDesc, publicWithDepMapping, aliasOnlyInService))
        ));

        InProcessOptionSourceService service = new InProcessOptionSourceService(
                OptionSourceRegistry.empty(),
                org.mockito.Mockito.mock(OptionSourceQueryExecutor.class),
                List.of(governedService),
                List.of(proxiedController),
                new ObjectMapper().findAndRegisterModules(),
                List.of(),
                200,
                200,
                "",
                null
        );

        // 1. Metadata inspection succeeds even WITHOUT SecurityContext when controller has class-level @PreAuthorize
        assertTrue(service.resolveDescriptor("/governed-employees", "publicField").isPresent());
        assertTrue(service.isAiVisibilityAllowed("/governed-employees", "publicField"));
        assertTrue(service.isResourceOptionsAiVisibilityAllowed("/governed-employees"));

        // 2. Execution without role fails with AccessDeniedException (both directly and even via service-path match)
        assertThrows(org.springframework.security.access.AccessDeniedException.class, () ->
                service.filterOptions("/governed-employees", "publicField",
                        InProcessOptionSourceFilterRequest.empty(), PageRequest.of(0, 10),
                        OptionSourceInvocationContext.empty()));
        assertThrows(org.springframework.security.access.AccessDeniedException.class, () ->
                service.filterOptions("/governed-service-alias", "aliasField",
                        InProcessOptionSourceFilterRequest.empty(), PageRequest.of(0, 10),
                        OptionSourceInvocationContext.empty()));
        assertThrows(org.springframework.security.access.AccessDeniedException.class, () ->
                service.filterResourceOptions("/governed-employees/options/filter",
                        Map.of(), PageRequest.of(0, 10), OptionSourceInvocationContext.empty()));
        assertThrows(org.springframework.security.access.AccessDeniedException.class, () ->
                service.filterResourceOptions("/governed-service-alias/options/filter",
                        Map.of(), PageRequest.of(0, 10), OptionSourceInvocationContext.empty()));

        // Authenticate as HR_ADMIN for governance + unpaged checks
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("hr", "pw", "ROLE_HR_ADMIN"));

        // 3. Governance enforcement across structured filters(), sort string, Pageable.getSort(), and dependencyFilterMap
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () ->
                service.filterOptions("/governed-employees", "publicField",
                        InProcessOptionSourceFilterRequest.builder()
                                .filters(List.of(new LookupFilterRequest("secretCode", "eq", "X")))
                                .build(),
                        PageRequest.of(0, 10), OptionSourceInvocationContext.empty())).getStatusCode());

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () ->
                service.byIdsOptions("/governed-employees", "publicField",
                        InProcessOptionSourceByIdsRequest.builder()
                                .ids(List.of(1L))
                                .filters(List.of(new LookupFilterRequest("maskedPhone", "eq", "999")))
                                .build(),
                        OptionSourceInvocationContext.empty())).getStatusCode());

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () ->
                service.filterOptions("/governed-employees", "publicField",
                        InProcessOptionSourceFilterRequest.builder().sort("secretCode,desc").build(),
                        PageRequest.of(0, 10), OptionSourceInvocationContext.empty())).getStatusCode());

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () ->
                service.filterOptions("/governed-employees", "publicField",
                        InProcessOptionSourceFilterRequest.empty(),
                        PageRequest.of(0, 10, Sort.by("maskedPhone")), OptionSourceInvocationContext.empty())).getStatusCode());

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () ->
                service.filterResourceOptions("/governed-employees/options/filter",
                        Map.of(), PageRequest.of(0, 10, Sort.by("secretCode")),
                        OptionSourceInvocationContext.empty())).getStatusCode());

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () ->
                service.filterOptions("/governed-employees", "publicWithDep",
                        InProcessOptionSourceFilterRequest.builder().filterParam("deptFilter", "42").build(),
                        PageRequest.of(0, 10), OptionSourceInvocationContext.empty())).getStatusCode());

        // 4. Rejects Pageable.unpaged() with 422
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, assertThrows(ResponseStatusException.class, () ->
                service.filterOptions("/governed-employees", "publicField",
                        InProcessOptionSourceFilterRequest.empty(),
                        Pageable.unpaged(), OptionSourceInvocationContext.empty())).getStatusCode());
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, assertThrows(ResponseStatusException.class, () ->
                service.filterResourceOptions("/governed-employees/options/filter",
                        Map.of(), Pageable.unpaged(), OptionSourceInvocationContext.empty())).getStatusCode());

        // 5. Nested empty/null OptionSourceExecutionScope masks outer scope and restores cleanly
        try (OptionSourceExecutionScope outer = OptionSourceExecutionScope.open(
                OptionSourceInvocationContext.builder().tenant("tenant-a").build())) {
            assertEquals("tenant-a", OptionSourceExecutionScope.current().orElseThrow().tenant());
            try (OptionSourceExecutionScope nestedEmpty = OptionSourceExecutionScope.open(OptionSourceInvocationContext.empty())) {
                assertTrue(OptionSourceExecutionScope.current().isEmpty());
                try (OptionSourceExecutionScope nestedNull = OptionSourceExecutionScope.open(null)) {
                    assertTrue(OptionSourceExecutionScope.current().isEmpty());
                }
                assertTrue(OptionSourceExecutionScope.current().isEmpty());
            }
            assertEquals("tenant-a", OptionSourceExecutionScope.current().orElseThrow().tenant());
        }
        assertTrue(OptionSourceExecutionScope.current().isEmpty());
    }

    public record SecuredResponseDto(Long id, String name) {
    }

    public record GovernedResponseDto(
            Long id,
            String publicName,
            @DomainGovernance(aiUsage = @AiUsagePolicy(visibility = AiVisibilityMode.DENY))
            String secretCode,
            @DomainGovernance(aiUsage = @AiUsagePolicy(visibility = AiVisibilityMode.MASK))
            String maskedPhone
    ) {
    }

    public static class SecuredFilterDto implements GenericFilterDTO {
        @Filterable(operation = Filterable.FilterOperation.BETWEEN)
        private List<BigDecimal> salary;

        @Filterable(operation = Filterable.FilterOperation.BETWEEN)
        private List<LocalDate> admissionDate;

        @UISchema(controlType = FieldControlType.INLINE_RELATIVE_PERIOD)
        private String admissionDatePreset;

        private String secretCode;

        public List<BigDecimal> getSalary() {
            return salary;
        }

        public void setSalary(List<BigDecimal> salary) {
            this.salary = salary;
        }

        public List<LocalDate> getAdmissionDate() {
            return admissionDate;
        }

        public void setAdmissionDate(List<LocalDate> admissionDate) {
            this.admissionDate = admissionDate;
        }

        public String getAdmissionDatePreset() {
            return admissionDatePreset;
        }

        public void setAdmissionDatePreset(String admissionDatePreset) {
            this.admissionDatePreset = admissionDatePreset;
        }

        public String getSecretCode() {
            return secretCode;
        }

        public void setSecretCode(String secretCode) {
            this.secretCode = secretCode;
        }
    }

    @Configuration
    static class CustomBeansConfig {
        InProcessOptionSourceService customInProcess;

        @Bean
        InProcessOptionSourceService customInProcessOptionSourceService(
                OptionSourceRegistry registry,
                OptionSourceQueryExecutor executor
        ) {
            customInProcess = new InProcessOptionSourceService(registry, executor, List.of(), new ObjectMapper());
            return customInProcess;
        }
    }

    @org.junit.jupiter.api.Nested
    @SpringBootTest(classes = E2eFixtureApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
    @ActiveProfiles("e2e-h2")
    class ResourceServiceBackedInProcessOptionSourceTest {

        @Autowired
        private InProcessOptionSourceService inProcessOptionSourceService;

        @Autowired
        private E2eFixtureDataSupport fixtureData;

        @Test
        void resolvesJpaResourceBackedOptionSourceInAsyncThreadWithoutHttpLoopback() throws Exception {
            fixtureData.resetDefaultData();

            Page<OptionDTO<Object>> page = CompletableFuture.supplyAsync(() -> {
                assertNull(RequestContextHolder.getRequestAttributes());
                return inProcessOptionSourceService.filterOptions(
                        "/employees",
                        "payrollProfile",
                        InProcessOptionSourceFilterRequest.empty(),
                        PageRequest.of(0, 10),
                        OptionSourceInvocationContext.builder()
                                .tenant("fixture-tenant")
                                .locale(Locale.ENGLISH)
                                .build()
                );
            }).get();

            assertFalse(page.isEmpty());
            Object firstId = page.getContent().getFirst().id();

            List<OptionDTO<Object>> reloaded = CompletableFuture.supplyAsync(() -> {
                assertNull(RequestContextHolder.getRequestAttributes());
                return inProcessOptionSourceService.byIdsOptions(
                        "/employees",
                        "payrollProfile",
                        InProcessOptionSourceByIdsRequest.ofIds(List.of(firstId)),
                        OptionSourceInvocationContext.builder().tenant("fixture-tenant").build()
                );
            }).get();

            assertEquals(1, reloaded.size());
            assertEquals(firstId, reloaded.getFirst().id());

            assertTrue(inProcessOptionSourceService.resolveDescriptor("/api/employees", "payrollProfile").isPresent());
            Page<OptionDTO<Object>> prefixedPage = CompletableFuture.supplyAsync(() -> {
                assertNull(RequestContextHolder.getRequestAttributes());
                return inProcessOptionSourceService.filterOptions(
                        "/api/employees",
                        "payrollProfile",
                        InProcessOptionSourceFilterRequest.empty(),
                        PageRequest.of(0, 10),
                        OptionSourceInvocationContext.builder().tenant("fixture-tenant").build()
                );
            }).get();
            assertFalse(prefixedPage.isEmpty());
        }
    }
}
