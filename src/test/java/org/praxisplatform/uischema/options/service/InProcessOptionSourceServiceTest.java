package org.praxisplatform.uischema.options.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.praxisplatform.uischema.dto.OptionDTO;
import org.praxisplatform.uischema.e2e.fixture.E2eFixtureApplication;
import org.praxisplatform.uischema.e2e.fixture.E2eFixtureDataSupport;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.OptionSourceExecutionMode;
import org.praxisplatform.uischema.options.OptionSourcePolicy;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.options.OptionSourceType;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionService;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.context.request.RequestContextHolder;

import java.security.Principal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InProcessOptionSourceServiceTest {

    @AfterEach
    void cleanUp() {
        RequestContextHolder.resetRequestAttributes();
        LocaleContextHolder.resetLocaleContext();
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
                new ObjectMapper()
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
