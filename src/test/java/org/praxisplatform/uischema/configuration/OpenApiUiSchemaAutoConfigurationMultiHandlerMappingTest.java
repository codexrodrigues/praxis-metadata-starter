package org.praxisplatform.uischema.configuration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.action.ActionCatalogService;
import org.praxisplatform.uischema.action.ActionDefinitionRegistry;
import org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeResolver;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.FilterCriterion;
import org.praxisplatform.uischema.annotation.QuickFilter;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.bulk.BulkResourceOperationBindings;
import org.praxisplatform.uischema.capability.AnnotationDrivenResourceStructuralCapabilityResolver;
import org.praxisplatform.uischema.capability.CanonicalCapabilityResolver;
import org.praxisplatform.uischema.capability.CapabilityService;
import org.praxisplatform.uischema.capability.MvcCanonicalCapabilityResolver;
import org.praxisplatform.uischema.capability.NoOpResourceStructuralCapabilityResolver;
import org.praxisplatform.uischema.capability.OpenApiCanonicalCapabilityResolver;
import org.praxisplatform.uischema.capability.ResourceStructuralCapabilityResolver;
import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.praxisplatform.uischema.controller.base.ResourceRepresentationMaterializer;
import org.praxisplatform.uischema.controller.docs.ActionCatalogController;
import org.praxisplatform.uischema.controller.docs.DomainCatalogController;
import org.praxisplatform.uischema.controller.docs.SemanticDomainCatalogController;
import org.praxisplatform.uischema.controller.docs.SurfaceCatalogController;
import org.praxisplatform.uischema.determination.AnnotationDrivenReactiveDeterminationDefinitionProvider;
import org.praxisplatform.uischema.domain.ReactiveDeterminationCatalogSource;
import org.praxisplatform.uischema.domain.SemanticDomainCatalogService;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.openapi.CanonicalOperationResolver;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.openapi.RelatedResourceResponseSchemaCustomizer;
import org.praxisplatform.uischema.schema.ApiResourceIdentityResolver;
import org.praxisplatform.uischema.schema.ApiResourceQuickFilterResolver;
import org.praxisplatform.uischema.schema.ResourceSortabilitySchemaEnricher;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.praxisplatform.uischema.surface.SurfaceCatalogService;
import org.praxisplatform.uischema.surface.SurfaceDefinitionRegistry;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.models.GroupedOpenApi;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.MultipleOpenApiSupportConfiguration;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OpenApiUiSchemaAutoConfigurationMultiHandlerMappingTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(OpenApiUiSchemaAutoConfiguration.class))
            .withBean(OpenApiDocumentService.class, OpenApiUiSchemaAutoConfigurationMultiHandlerMappingTest::mockOpenApiDocumentService);

    private final ApplicationContextRunner swaggerContextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    OpenApiUiSchemaAutoConfiguration.class,
                    PraxisMetadataAutoConfiguration.class
            ))
            .withBean(OpenApiDocumentService.class, OpenApiUiSchemaAutoConfigurationMultiHandlerMappingTest::mockOpenApiDocumentService);

    @Test
    void startsWithoutFailureInNonMvcContextAndLeavesOnlyFallbacksActive() {
        contextRunner
                .withBean(DomainCatalogController.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(PraxisRequestMappingHandlerMappingResolver.class);
                    assertThat(context.getBean(CanonicalCapabilityResolver.class))
                            .isInstanceOf(OpenApiCanonicalCapabilityResolver.class);
                    assertThat(context.getBean(ResourceStructuralCapabilityResolver.class))
                            .isInstanceOf(NoOpResourceStructuralCapabilityResolver.class);
                    assertThat(context).hasSingleBean(CanonicalOperationResolver.class);
                    assertThat(context).hasSingleBean(BulkResourceOperationBindings.class);
                    assertThat(context).hasSingleBean(AnnotationDrivenReactiveDeterminationDefinitionProvider.class);

                    assertThat(context).doesNotHaveBean(ResourceRepresentationMaterializer.class);
                    assertThat(context).doesNotHaveBean(RelatedResourceResponseSchemaCustomizer.class);
                    assertThat(context).doesNotHaveBean(SurfaceDefinitionRegistry.class);
                    assertThat(context).doesNotHaveBean(ActionDefinitionRegistry.class);
                    assertThat(context).doesNotHaveBean("uiAnalyticsOpenApiCustomizer");
                    assertThat(context).doesNotHaveBean("filterSchemaInheritanceOpenApiCustomizer");
                    assertThat(context).doesNotHaveBean(ApiResourceIdentityResolver.class);
                    assertThat(context).doesNotHaveBean(ResourceSortabilitySchemaEnricher.class);
                    assertThat(context).doesNotHaveBean(VerifiedAnalyticalRecipeResolver.class);
                    assertThat(context).doesNotHaveBean(ApiResourceQuickFilterResolver.class);

                    assertThat(context).doesNotHaveBean(SurfaceCatalogService.class);
                    assertThat(context).doesNotHaveBean(SurfaceCatalogController.class);
                    assertThat(context).doesNotHaveBean(ActionCatalogService.class);
                    assertThat(context).doesNotHaveBean(ActionCatalogController.class);
                    assertThat(context).doesNotHaveBean(CapabilityService.class);
                    assertThat(context).doesNotHaveBean(ReactiveDeterminationCatalogSource.class);
                    assertThat(context).doesNotHaveBean(SemanticDomainCatalogService.class);
                    assertThat(context).doesNotHaveBean(SemanticDomainCatalogController.class);

                    ResponseEntity<DomainCatalogController.CatalogResponse> response =
                            context.getBean(DomainCatalogController.class).getResourceCatalog(null);
                    assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
                    assertThat(response.getBody()).isNotNull();
                    assertThat(response.getBody().getEndpoints()).isEmpty();
                });
    }

    @Test
    void resolvesSingleCustomHandlerMappingAcrossAllBeansAndRealConsumers() {
        swaggerContextRunner
                .withBean("customOnlyHandlerMapping", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new PrimaryResourceController(), "/api/primary-items"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertFullMvcStackActive(context, "customOnlyHandlerMapping");
                    assertConsumersSeeResource(
                            context,
                            "/api/primary-items",
                            "test.primary-items",
                            "active-primary",
                            "api_primary_items_ApiGroup"
                    );
                });
    }

    @Test
    void resolvesCanonicalHandlerMappingWhenSecondaryExistsAndIgnoresSecondary() {
        swaggerContextRunner
                .withBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new PrimaryResourceController(), "/api/primary-items"))
                .withBean("controllerEndpointHandlerMapping", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new SecondaryResourceController(), "/api/secondary-items"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertFullMvcStackActive(context, "requestMappingHandlerMapping");
                    assertConsumersSeeResource(
                            context,
                            "/api/primary-items",
                            "test.primary-items",
                            "active-primary",
                            "api_primary_items_ApiGroup"
                    );
                    assertConsumersDoNotSeeResource(context, "/api/secondary-items");
                });
    }

    @Test
    void resolvesSinglePrimaryAmongMultipleCustomHandlerMappingsAcrossAllBeans() {
        swaggerContextRunner
                .withBean("customPrimaryMapping", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new PrimaryResourceController(), "/api/primary-items"),
                        bd -> bd.setPrimary(true))
                .withBean("customSecondaryMapping", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new SecondaryResourceController(), "/api/secondary-items"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertFullMvcStackActive(context, "customPrimaryMapping");
                    assertConsumersSeeResource(
                            context,
                            "/api/primary-items",
                            "test.primary-items",
                            "active-primary",
                            "api_primary_items_ApiGroup"
                    );
                    assertConsumersDoNotSeeResource(context, "/api/secondary-items");
                });
    }

    @Test
    void resolvesExplicitSelectorAmongAmbiguousCustomHandlerMappings() {
        swaggerContextRunner
                .withPropertyValues(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY + "=customHandlerMappingB")
                .withBean("customHandlerMappingA", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new PrimaryResourceController(), "/api/primary-items"))
                .withBean("customHandlerMappingB", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new SecondaryResourceController(), "/api/secondary-items"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertFullMvcStackActive(context, "customHandlerMappingB");
                    assertConsumersSeeResource(
                            context,
                            "/api/secondary-items",
                            "test.secondary-items",
                            "active-secondary",
                            "api_secondary_items_ApiGroup"
                    );
                    assertConsumersDoNotSeeResource(context, "/api/primary-items");
                });
    }

    @Test
    void explicitSelectorOverridesCanonicalHandlerMapping() {
        swaggerContextRunner
                .withPropertyValues(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY + "=secondaryHandlerMapping")
                .withBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new PrimaryResourceController(), "/api/primary-items"))
                .withBean("secondaryHandlerMapping", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new SecondaryResourceController(), "/api/secondary-items"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertFullMvcStackActive(context, "secondaryHandlerMapping");
                    assertConsumersSeeResource(
                            context,
                            "/api/secondary-items",
                            "test.secondary-items",
                            "active-secondary",
                            "api_secondary_items_ApiGroup"
                    );
                    assertConsumersDoNotSeeResource(context, "/api/primary-items");
                });
    }

    @Test
    void eagerDynamicSwaggerPostProcessorTargetsOnlySelectedBeanName() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean("customA", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new);
            context.registerBean("customB", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new);
            context.getEnvironment().getSystemProperties()
                    .put(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY, "customB");
            DynamicSwaggerConfig swaggerConfig = mock(DynamicSwaggerConfig.class);
            BeanPostProcessor postProcessor = PraxisMetadataAutoConfiguration.eagerDynamicSwaggerConfigPostProcessor(
                    providerOf(swaggerConfig),
                    context.getBeanFactory(),
                    context.getEnvironment()
            );
            RequestMappingHandlerMapping mappingA = new RequestMappingHandlerMapping();
            RequestMappingHandlerMapping mappingB = new RequestMappingHandlerMapping();

            postProcessor.postProcessAfterInitialization(mappingA, "customA");
            verify(swaggerConfig, never()).createDynamicGroups(any());

            postProcessor.postProcessAfterInitialization(mappingB, "customB");
            verify(swaggerConfig).createDynamicGroups(mappingB);
        } finally {
            System.clearProperty(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY);
        }
    }

    @Test
    void failsFastWithDiagnosticWhenAmbiguousEvenWithPraxisMetadataAutoConfiguration() {
        swaggerContextRunner
                .withBean("customHandlerMappingA", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new)
                .withBean("customHandlerMappingB", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(rootCause(context.getStartupFailure()))
                            .isInstanceOf(IllegalStateException.class);
                    assertThat(rootCause(context.getStartupFailure()).getMessage())
                            .contains("customHandlerMappingA")
                            .contains("customHandlerMappingB")
                            .contains(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY);
                });
    }

    @Test
    void failsFastWithDiagnosticWhenMultipleNonPrimaryMappingsLackCanonicalAndSelector() {
        contextRunner
                .withBean("customHandlerMappingA", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new)
                .withBean("customHandlerMappingB", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new)
                .run(context -> {
                    assertThat(context).hasFailed();
                    Throwable root = rootCause(context.getStartupFailure());
                    assertThat(root)
                            .isInstanceOf(IllegalStateException.class);
                    assertThat(root.getMessage())
                            .contains("customHandlerMappingA")
                            .contains("customHandlerMappingB")
                            .contains(PraxisRequestMappingHandlerMappingResolver.CANONICAL_BEAN_NAME)
                            .contains("@Primary")
                            .contains(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY);
                });
    }

    @Test
    void failsFastWithDiagnosticWhenMultiplePrimaryMappingsExistWithoutSelector() {
        contextRunner
                .withBean("primaryA", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new,
                        bd -> bd.setPrimary(true))
                .withBean("primaryB", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new,
                        bd -> bd.setPrimary(true))
                .run(context -> {
                    assertThat(context).hasFailed();
                    Throwable root = rootCause(context.getStartupFailure());
                    assertThat(root)
                            .isInstanceOf(IllegalStateException.class);
                    assertThat(root.getMessage())
                            .contains("@Primary")
                            .contains("primaryA")
                            .contains("primaryB")
                            .contains(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY);
                });
    }

    @Test
    void failsFastWithDiagnosticWhenExplicitSelectorIsInvalidWithCandidatesOrAbsent() {
        contextRunner
                .withPropertyValues(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY + "=missingMapping")
                .withBean("customHandlerMappingA", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(rootCause(context.getStartupFailure()))
                            .isInstanceOf(IllegalStateException.class);
                    assertThat(rootCause(context.getStartupFailure()).getMessage())
                            .contains("missingMapping")
                            .contains(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY)
                            .contains("customHandlerMappingA");
                });

        contextRunner
                .withPropertyValues(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY + "=missingMapping")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(rootCause(context.getStartupFailure()))
                            .isInstanceOf(IllegalStateException.class);
                    assertThat(rootCause(context.getStartupFailure()).getMessage())
                            .contains("missingMapping")
                            .contains("<none>");
                });
    }

    @Test
    void resolvesMappingFromParentContextAndFailsFastOnAmbiguousParentMappings() {
        try (AnnotationConfigApplicationContext parent = new AnnotationConfigApplicationContext()) {
            parent.registerBean("parentOnlyMapping", RequestMappingHandlerMapping.class,
                    () -> mappingWithController(new PrimaryResourceController(), "/api/primary-items"));
            parent.refresh();

            contextRunner
                    .withParent(parent)
                    .withBean(DomainCatalogController.class)
                    .run(child -> {
                        assertThat(child).hasNotFailed();
                        assertFullMvcStackActive(child, "parentOnlyMapping");
                        assertConsumersSeeResource(child, "/api/primary-items", "test.primary-items", "active-primary", null);
                    });
        }

        try (AnnotationConfigApplicationContext ambiguousParent = new AnnotationConfigApplicationContext()) {
            ambiguousParent.registerBean("parentMappingA", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new);
            ambiguousParent.registerBean("parentMappingB", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new);
            ambiguousParent.refresh();

            contextRunner
                    .withParent(ambiguousParent)
                    .run(child -> {
                        assertThat(child).hasFailed();
                        assertThat(rootCause(child.getStartupFailure()))
                                .isInstanceOf(IllegalStateException.class);
                        assertThat(rootCause(child.getStartupFailure()).getMessage())
                                .contains("parentMappingA")
                                .contains("parentMappingB");
                    });
        }
    }

    @Test
    void autoConfigurationOrderingResolvesWebMvcCanonicalMappingWhenRegisteredFirst() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        OpenApiUiSchemaAutoConfiguration.class,
                        PraxisMetadataAutoConfiguration.class,
                        WebMvcAutoConfiguration.class
                ))
                .withBean(OpenApiDocumentService.class, OpenApiUiSchemaAutoConfigurationMultiHandlerMappingTest::mockOpenApiDocumentService)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertFullMvcStackActive(context, "requestMappingHandlerMapping");
                });
    }

    @Test
    void normalizesCanonicalAliasAndSelectorAliasToCanonicalBeanId() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean("myApiMapping", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new);
            context.registerAlias("myApiMapping", PraxisRequestMappingHandlerMappingResolver.CANONICAL_BEAN_NAME);
            context.registerBean("secondaryMapping", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new);

            PraxisRequestMappingHandlerMappingResolver.ResolutionOutcome outcome =
                    PraxisRequestMappingHandlerMappingResolver.inspect(context.getBeanFactory(), context.getEnvironment());
            assertThat(outcome.status()).isEqualTo(PraxisRequestMappingHandlerMappingResolver.ResolutionStatus.RESOLVED);
            assertThat(outcome.source()).isEqualTo(PraxisRequestMappingHandlerMappingResolver.ResolutionSource.CANONICAL_BEAN_NAME);
            assertThat(outcome.selectedBeanName()).isEqualTo("myApiMapping");

            DynamicSwaggerConfig swaggerConfig = mock(DynamicSwaggerConfig.class);
            BeanPostProcessor postProcessor = PraxisMetadataAutoConfiguration.eagerDynamicSwaggerConfigPostProcessor(
                    providerOf(swaggerConfig),
                    context.getBeanFactory(),
                    context.getEnvironment()
            );
            RequestMappingHandlerMapping apiMapping = new RequestMappingHandlerMapping();
            postProcessor.postProcessAfterInitialization(new RequestMappingHandlerMapping(), "secondaryMapping");
            verify(swaggerConfig, never()).createDynamicGroups(any());
            postProcessor.postProcessAfterInitialization(apiMapping, "myApiMapping");
            verify(swaggerConfig).createDynamicGroups(apiMapping);
        }

        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean("customMappingA", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new);
            context.registerBean("customMappingB", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new);
            context.registerAlias("customMappingB", "customAliasB");
            context.getEnvironment().getSystemProperties()
                    .put(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY, "customAliasB");

            PraxisRequestMappingHandlerMappingResolver.ResolutionOutcome outcome =
                    PraxisRequestMappingHandlerMappingResolver.inspect(context.getBeanFactory(), context.getEnvironment());
            assertThat(outcome.status()).isEqualTo(PraxisRequestMappingHandlerMappingResolver.ResolutionStatus.RESOLVED);
            assertThat(outcome.source()).isEqualTo(PraxisRequestMappingHandlerMappingResolver.ResolutionSource.EXPLICIT_SELECTOR);
            assertThat(outcome.selectedBeanName()).isEqualTo("customMappingB");

            DynamicSwaggerConfig swaggerConfig = mock(DynamicSwaggerConfig.class);
            BeanPostProcessor postProcessor = PraxisMetadataAutoConfiguration.eagerDynamicSwaggerConfigPostProcessor(
                    providerOf(swaggerConfig),
                    context.getBeanFactory(),
                    context.getEnvironment()
            );
            RequestMappingHandlerMapping mappingB = new RequestMappingHandlerMapping();
            postProcessor.postProcessAfterInitialization(new RequestMappingHandlerMapping(), "customMappingA");
            verify(swaggerConfig, never()).createDynamicGroups(any());
            postProcessor.postProcessAfterInitialization(mappingB, "customMappingB");
            verify(swaggerConfig).createDynamicGroups(mappingB);
        } finally {
            System.clearProperty(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY);
        }
    }

    @Test
    void ignoresNonAutowireCandidateAndFallbackBeansDuringAutomaticDiscovery() {
        contextRunner
                .withBean("customApiMapping", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new PrimaryResourceController(), "/api/primary-items"))
                .withBean("internalAuxiliaryMapping", RequestMappingHandlerMapping.class,
                        RequestMappingHandlerMapping::new,
                        bd -> bd.setAutowireCandidate(false))
                .withBean(DomainCatalogController.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertFullMvcStackActive(context, "customApiMapping");
                });

        contextRunner
                .withBean("customApiMapping", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new PrimaryResourceController(), "/api/primary-items"))
                .withBean("fallbackMapping", RequestMappingHandlerMapping.class,
                        RequestMappingHandlerMapping::new,
                        bd -> bd.setFallback(true))
                .withBean(DomainCatalogController.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertFullMvcStackActive(context, "customApiMapping");
                });

        contextRunner
                .withInitializer(ctx -> ctx.getBeanFactory().registerSingleton(
                        "manualSingletonMapping",
                        mappingWithController(new PrimaryResourceController(), "/api/primary-items")))
                .withBean(DomainCatalogController.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertFullMvcStackActive(context, "manualSingletonMapping");
                });
    }

    @Test
    void parentPrimaryMappingWinsOverChildNonPrimaryMapping() {
        try (AnnotationConfigApplicationContext parent = new AnnotationConfigApplicationContext()) {
            parent.registerBean("parentPrimaryMapping", RequestMappingHandlerMapping.class,
                    () -> mappingWithController(new PrimaryResourceController(), "/api/primary-items"),
                    bd -> bd.setPrimary(true));
            parent.refresh();

            contextRunner
                    .withParent(parent)
                    .withBean("childSecondaryMapping", RequestMappingHandlerMapping.class,
                            () -> mappingWithController(new SecondaryResourceController(), "/api/secondary-items"))
                    .withBean(DomainCatalogController.class)
                    .run(child -> {
                        assertThat(child).hasNotFailed();
                        assertFullMvcStackActive(child, "parentPrimaryMapping");
                        assertConsumersSeeResource(child, "/api/primary-items", "test.primary-items", "active-primary", null);
                        assertConsumersDoNotSeeResource(child, "/api/secondary-items");
                    });
        }
    }

    @Test
    void fullStackServletHostServesDiscoveryEndpointsWithSecondaryHandlerMapping() {
        new WebApplicationContextRunner()
                .withPropertyValues("spring.profiles.active=multi-handler-mapping-test-fixture")
                .withConfiguration(AutoConfigurations.of(
                        ConfigurationPropertiesAutoConfiguration.class,
                        JacksonAutoConfiguration.class,
                        HttpMessageConvertersAutoConfiguration.class,
                        WebMvcAutoConfiguration.class,
                        SpringDocConfiguration.class,
                        SpringDocWebMvcConfiguration.class,
                        MultipleOpenApiSupportConfiguration.class,
                        OpenApiResponseGenerationAutoConfiguration.class,
                        OpenApiUiSchemaAutoConfiguration.class,
                        PraxisMetadataAutoConfiguration.class
                ))
                .withBean(SpringDocConfigProperties.class, SpringDocConfigProperties::new)
                .withBean("controllerEndpointHandlerMapping", RequestMappingHandlerMapping.class,
                        RequestMappingHandlerMapping::new)
                .withBean(OpenApiDocumentService.class, OpenApiUiSchemaAutoConfigurationMultiHandlerMappingTest::mockOpenApiDocumentService)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertFullMvcStackActive(context, "requestMappingHandlerMapping");
                    assertThat(context.getBeanFactory().containsSingleton("api_primary_items_ApiGroup")).isTrue();
                    assertThat(context.getBeanFactory().getSingleton("api_primary_items_ApiGroup"))
                            .isInstanceOf(GroupedOpenApi.class);

                    MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
                    mockMvc.perform(get("/schemas/catalog/resources"))
                            .andExpect(status().isOk())
                            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                            .andExpect(jsonPath("$.endpoints[?(@.resourcePath=='/api/primary-items')].resourceKey")
                                    .value(org.hamcrest.Matchers.hasItem("test.primary-items")));

                    mockMvc.perform(get("/schemas/surfaces").param("resource", "test.primary-items"))
                            .andExpect(status().isOk())
                            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));

                    mockMvc.perform(get("/schemas/actions").param("resource", "test.primary-items"))
                            .andExpect(status().isOk())
                            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                            .andExpect(jsonPath("$.actions[?(@.id=='recalculate')].id")
                                    .value(org.hamcrest.Matchers.hasItem("recalculate")));

                    mockMvc.perform(get("/schemas/domain").param("resource", "test.primary-items"))
                            .andExpect(status().isOk())
                            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));

                    mockMvc.perform(get("/api/primary-items/capabilities"))
                            .andExpect(status().isOk())
                            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                            .andExpect(jsonPath("$.resourceKey").value("test.primary-items"));

                    mockMvc.perform(get("/api/primary-items/actions"))
                            .andExpect(status().isOk())
                            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                            .andExpect(jsonPath("$.actions[?(@.id=='recalculate')].id")
                                    .value(org.hamcrest.Matchers.hasItem("recalculate")));
                });
    }

    @Test
    void fullStackSpringDocHostFailsFastWithDiagnosticOnAmbiguousCustomMappings() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        ConfigurationPropertiesAutoConfiguration.class,
                        JacksonAutoConfiguration.class,
                        HttpMessageConvertersAutoConfiguration.class,
                        SpringDocConfiguration.class,
                        MultipleOpenApiSupportConfiguration.class,
                        OpenApiResponseGenerationAutoConfiguration.class,
                        OpenApiUiSchemaAutoConfiguration.class,
                        PraxisMetadataAutoConfiguration.class
                ))
                .withBean(SpringDocConfigProperties.class, SpringDocConfigProperties::new)
                .withBean("customMappingA", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new)
                .withBean("customMappingB", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new)
                .withBean(OpenApiDocumentService.class, OpenApiUiSchemaAutoConfigurationMultiHandlerMappingTest::mockOpenApiDocumentService)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(rootCause(context.getStartupFailure()))
                            .isInstanceOf(IllegalStateException.class);
                    assertThat(rootCause(context.getStartupFailure()).getMessage())
                            .contains("customMappingA")
                            .contains("customMappingB")
                            .contains(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY);
                });
    }

    @Test
    void primaryBeanWinsOverNonPrimaryCanonicalNamedBean() {
        swaggerContextRunner
                .withBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new SecondaryResourceController(), "/api/secondary-items"))
                .withBean("customPrimaryMapping", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new PrimaryResourceController(), "/api/primary-items"),
                        bd -> bd.setPrimary(true))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    PraxisRequestMappingHandlerMappingResolver.ResolutionOutcome outcome =
                            context.getBean(PraxisRequestMappingHandlerMappingResolver.class).inspect();
                    assertThat(outcome.source())
                            .isEqualTo(PraxisRequestMappingHandlerMappingResolver.ResolutionSource.PRIMARY_BEAN);
                    assertThat(outcome.selectedBeanName()).isEqualTo("customPrimaryMapping");
                    assertFullMvcStackActive(context, "customPrimaryMapping");
                    assertConsumersSeeResource(
                            context,
                            "/api/primary-items",
                            "test.primary-items",
                            "active-primary",
                            "api_primary_items_ApiGroup"
                    );
                    assertConsumersDoNotSeeResource(context, "/api/secondary-items");
                });
    }

    @Test
    void failsFastWhenCanonicalAndCustomAreBothPrimaryAndHonorsExplicitSelector() {
        contextRunner
                .withBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class,
                        RequestMappingHandlerMapping::new,
                        bd -> bd.setPrimary(true))
                .withBean("customPrimaryMapping", RequestMappingHandlerMapping.class,
                        RequestMappingHandlerMapping::new,
                        bd -> bd.setPrimary(true))
                .run(context -> {
                    assertThat(context).hasFailed();
                    Throwable root = rootCause(context.getStartupFailure());
                    assertThat(root).isInstanceOf(IllegalStateException.class);
                    assertThat(root.getMessage())
                            .contains("@Primary")
                            .contains("requestMappingHandlerMapping")
                            .contains("customPrimaryMapping")
                            .contains(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY);
                });

        swaggerContextRunner
                .withPropertyValues(PraxisRequestMappingHandlerMappingResolver.SELECTOR_PROPERTY + "=requestMappingHandlerMapping")
                .withBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new PrimaryResourceController(), "/api/primary-items"),
                        bd -> bd.setPrimary(true))
                .withBean("customPrimaryMapping", RequestMappingHandlerMapping.class,
                        () -> mappingWithController(new SecondaryResourceController(), "/api/secondary-items"),
                        bd -> bd.setPrimary(true))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    PraxisRequestMappingHandlerMappingResolver.ResolutionOutcome outcome =
                            context.getBean(PraxisRequestMappingHandlerMappingResolver.class).inspect();
                    assertThat(outcome.source())
                            .isEqualTo(PraxisRequestMappingHandlerMappingResolver.ResolutionSource.EXPLICIT_SELECTOR);
                    assertThat(outcome.selectedBeanName()).isEqualTo("requestMappingHandlerMapping");
                    assertFullMvcStackActive(context, "requestMappingHandlerMapping");
                });
    }

    @Test
    void resolverVisibilityRemainsConservativeInternalApi() {
        Class<PraxisRequestMappingHandlerMappingResolver> type = PraxisRequestMappingHandlerMappingResolver.class;
        assertThat(Modifier.isFinal(type.getModifiers())).isTrue();
        assertThat(type.getConstructors()).isEmpty();
        assertThat(Arrays.stream(type.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .map(Method::getName)
                .toList())
                .containsExactly("resolveOptional");
        assertThat(Arrays.stream(type.getDeclaredFields())
                .filter(field -> Modifier.isPublic(field.getModifiers()))
                .map(java.lang.reflect.Field::getName)
                .toList())
                .containsExactly("SELECTOR_PROPERTY");
        assertThat(Modifier.isPublic(PraxisRequestMappingHandlerMappingResolver.ResolutionStatus.class.getModifiers())).isFalse();
        assertThat(Modifier.isPublic(PraxisRequestMappingHandlerMappingResolver.ResolutionSource.class.getModifiers())).isFalse();
        assertThat(Modifier.isPublic(PraxisRequestMappingHandlerMappingResolver.ResolutionOutcome.class.getModifiers())).isFalse();
    }

    @Test
    void compatibilityOverloadsAndDirectQualifierConstructorsRemainIntact() throws Exception {
        Method eagerLegacy = PraxisMetadataAutoConfiguration.class
                .getMethod("eagerDynamicSwaggerConfigPostProcessor", ObjectProvider.class);
        assertThat(Modifier.isPublic(eagerLegacy.getModifiers())).isTrue();
        assertThat(Modifier.isStatic(eagerLegacy.getModifiers())).isTrue();

        Method canonicalOp4 = OpenApiUiSchemaAutoConfiguration.class.getMethod(
                "canonicalOperationResolver",
                OpenApiDocumentService.class,
                RequestMappingHandlerMapping.class,
                BulkResourceOperationBindings.class,
                ObjectProvider.class
        );
        Method canonicalOp5 = OpenApiUiSchemaAutoConfiguration.class.getMethod(
                "canonicalOperationResolver",
                OpenApiDocumentService.class,
                RequestMappingHandlerMapping.class,
                BulkResourceOperationBindings.class,
                ObjectProvider.class,
                String.class
        );
        assertThat(Modifier.isPublic(canonicalOp4.getModifiers())).isTrue();
        assertThat(Modifier.isPublic(canonicalOp5.getModifiers())).isTrue();

        Constructor<ApiResourceIdentityResolver> identityCtor =
                ApiResourceIdentityResolver.class.getConstructor(RequestMappingHandlerMapping.class);
        Constructor<ApiResourceQuickFilterResolver> quickFilterCtor =
                ApiResourceQuickFilterResolver.class.getConstructor(
                        RequestMappingHandlerMapping.class,
                        ObjectMapper.class,
                        org.springframework.context.ApplicationContext.class
                );
        Constructor<ResourceSortabilitySchemaEnricher> sortabilityCtor =
                ResourceSortabilitySchemaEnricher.class.getConstructor(
                        RequestMappingHandlerMapping.class,
                        org.springframework.context.ApplicationContext.class
                );
        for (Constructor<?> ctor : List.of(identityCtor, quickFilterCtor, sortabilityCtor)) {
            Qualifier qualifier = ctor.getParameters()[0].getAnnotation(Qualifier.class);
            assertThat(qualifier).isNotNull();
            assertThat(qualifier.value()).isEqualTo("requestMappingHandlerMapping");
        }
    }

    @Test
    void failsFastWhenLateAutoConfigurationAddsSecondNonPrimaryMapping() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        OpenApiUiSchemaAutoConfiguration.class,
                        LateSecondHandlerMappingAutoConfiguration.class
                ))
                .withBean("earlyCustomMapping", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new)
                .withBean(OpenApiDocumentService.class, OpenApiUiSchemaAutoConfigurationMultiHandlerMappingTest::mockOpenApiDocumentService)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(rootCause(context.getStartupFailure()))
                            .isInstanceOf(IllegalStateException.class);
                    assertThat(rootCause(context.getStartupFailure()).getMessage())
                            .contains("earlyCustomMapping")
                            .contains("lateCustomMapping");
                });
    }

    private void assertFullMvcStackActive(ConfigurableApplicationContext context, String expectedBeanName) {
        assertThat(context.getBeanNamesForType(PraxisRequestMappingHandlerMappingResolver.class)).hasSize(1);
        assertThat(context.getBean(PraxisRequestMappingHandlerMappingResolver.class).inspect().selectedBeanName())
                .isEqualTo(expectedBeanName);

        assertThat(context.getBean(CanonicalCapabilityResolver.class))
                .isInstanceOf(MvcCanonicalCapabilityResolver.class);
        assertThat(context.getBean(ResourceStructuralCapabilityResolver.class))
                .isInstanceOf(AnnotationDrivenResourceStructuralCapabilityResolver.class);
        assertThat(context.getBeanNamesForType(CanonicalOperationResolver.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(BulkResourceOperationBindings.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(AnnotationDrivenReactiveDeterminationDefinitionProvider.class)).hasSize(1);

        assertThat(context.getBeanNamesForType(ResourceRepresentationMaterializer.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(RelatedResourceResponseSchemaCustomizer.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(SurfaceDefinitionRegistry.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(ActionDefinitionRegistry.class)).hasSize(1);
        assertThat(context.containsBean("uiAnalyticsOpenApiCustomizer")).isTrue();
        assertThat(context.containsBean("filterSchemaInheritanceOpenApiCustomizer")).isTrue();

        assertThat(context.getBeanNamesForType(ApiResourceIdentityResolver.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(ResourceSortabilitySchemaEnricher.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(VerifiedAnalyticalRecipeResolver.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(ApiResourceQuickFilterResolver.class)).hasSize(1);

        assertThat(context.getBeanNamesForType(SurfaceCatalogService.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(SurfaceCatalogController.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(ActionCatalogService.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(ActionCatalogController.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(CapabilityService.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(ReactiveDeterminationCatalogSource.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(SemanticDomainCatalogService.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(SemanticDomainCatalogController.class)).hasSize(1);
    }

    private void assertConsumersSeeResource(
            ConfigurableApplicationContext context,
            String basePath,
            String expectedResourceKey,
            String expectedQuickFilterId,
            String expectedSwaggerGroupBeanName
    ) {
        ApiResourceIdentityResolver identityResolver = context.getBean(ApiResourceIdentityResolver.class);
        assertThat(identityResolver.resolve(basePath))
                .isPresent()
                .get()
                .satisfies(identity -> assertThat(identity.get("titleField")).isEqualTo("name"));

        ApiResourceQuickFilterResolver quickFilterResolver = context.getBean(ApiResourceQuickFilterResolver.class);
        assertThat(quickFilterResolver.resolve(basePath))
                .extracting(map -> map.get("id"))
                .contains(expectedQuickFilterId);

        DomainCatalogController catalogController = context.getBean(DomainCatalogController.class);
        ResponseEntity<DomainCatalogController.CatalogResponse> response = catalogController.getResourceCatalog(null);
        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getEndpoints())
                .anySatisfy(endpoint -> {
                    assertThat(endpoint.getResourcePath()).isEqualTo(basePath);
                    assertThat(endpoint.getResourceKey()).isEqualTo(expectedResourceKey);
                });

        CanonicalCapabilityResolver capabilityResolver = context.getBean(CanonicalCapabilityResolver.class);
        Map<String, Boolean> indicators = capabilityResolver.resolve(null, basePath);
        assertThat(indicators).isNotEmpty();

        if (expectedSwaggerGroupBeanName != null) {
            assertThat(context.getBeanFactory().containsSingleton(expectedSwaggerGroupBeanName)).isTrue();
            assertThat(context.getBeanFactory().getSingleton(expectedSwaggerGroupBeanName))
                    .isInstanceOf(GroupedOpenApi.class);
        }
    }

    private void assertConsumersDoNotSeeResource(ConfigurableApplicationContext context, String basePath) {
        assertThat(context.getBean(ApiResourceIdentityResolver.class).resolve(basePath)).isEmpty();
        assertThat(context.getBean(ApiResourceQuickFilterResolver.class).resolve(basePath)).isEmpty();
        ResponseEntity<DomainCatalogController.CatalogResponse> response =
                context.getBean(DomainCatalogController.class).getResourceCatalog(null);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getEndpoints())
                .noneMatch(endpoint -> basePath.equals(endpoint.getResourcePath()));
    }

    private static ObjectProvider<DynamicSwaggerConfig> providerOf(DynamicSwaggerConfig target) {
        return new ObjectProvider<>() {
            @Override public DynamicSwaggerConfig getObject(Object... args) { return target; }
            @Override public DynamicSwaggerConfig getIfAvailable() { return target; }
            @Override public DynamicSwaggerConfig getIfUnique() { return target; }
            @Override public DynamicSwaggerConfig getObject() { return target; }
        };
    }

    private static OpenApiDocumentService mockOpenApiDocumentService() {
        OpenApiDocumentService service = mock(OpenApiDocumentService.class);
        ObjectMapper mapper = new ObjectMapper();
        com.fasterxml.jackson.databind.node.ObjectNode doc = mapper.createObjectNode();
        doc.put("openapi", "3.0.1");
        com.fasterxml.jackson.databind.node.ObjectNode paths = doc.putObject("paths");
        paths.putObject("/api/primary-items/actions/recalculate")
                .putObject("post")
                .put("operationId", "recalculatePrimaryItems");
        paths.putObject("/api/primary-items/all")
                .putObject("get")
                .put("operationId", "listPrimaryItems");
        when(service.getDocumentForGroup(org.mockito.ArgumentMatchers.anyString())).thenReturn(doc);
        when(service.resolveGroupFromPath(org.mockito.ArgumentMatchers.anyString())).thenReturn("api-primary-items");
        when(service.withSchemaCacheReadLock(any())).thenAnswer(inv -> {
            java.util.function.Supplier<?> action = inv.getArgument(0);
            return action.get();
        });
        return service;
    }

    private static RequestMappingHandlerMapping mappingWithController(Object controller, String basePath) {
        RequestMappingHandlerMapping mapping = new RequestMappingHandlerMapping() {
            @Override
            protected boolean isHandler(Class<?> beanType) {
                return false;
            }
        };
        try {
            Method method = controller.getClass().getMethod("list");
            RequestMappingInfo info = RequestMappingInfo.paths(basePath + "/all")
                    .methods(RequestMethod.GET)
                    .build();
            mapping.registerMapping(info, controller, method);
        } catch (NoSuchMethodException ex) {
            throw new IllegalStateException(ex);
        }
        return mapping;
    }

    private static Throwable rootCause(Throwable error) {
        Throwable current = error;
        while (current != null && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    @AutoConfiguration(after = OpenApiUiSchemaAutoConfiguration.class)
    static class LateSecondHandlerMappingAutoConfiguration {
        @org.springframework.context.annotation.Bean("lateCustomMapping")
        RequestMappingHandlerMapping lateCustomMapping() {
            return new RequestMappingHandlerMapping();
        }
    }

    static class DummyFilter implements GenericFilterDTO {
        public Boolean active;
    }

    static class DummyResponse {
        public Long id;
        public String name;
    }

    @Profile("multi-handler-mapping-test-fixture")
    @ApiResource(
            value = "/api/primary-items",
            resourceKey = "test.primary-items",
            quickFilters = {
                    @QuickFilter(
                            id = "active-primary",
                            label = "Ativos",
                            criteria = @FilterCriterion(field = "active", bool = true)
                    )
            }
    )
    @ResourceIdentity(keyField = "id", titleField = "name")
    public static class PrimaryResourceController
            extends AbstractResourceQueryController<DummyResponse, Long, DummyFilter> {

        private final BaseResourceQueryService<DummyResponse, Long, DummyFilter> service = createStubService();

        public List<DummyResponse> list() {
            return List.of();
        }

        @org.springframework.web.bind.annotation.PostMapping("/actions/recalculate")
        @org.praxisplatform.uischema.annotation.WorkflowAction(
                id = "recalculate",
                title = "Recalcular",
                scope = org.praxisplatform.uischema.action.ActionScope.COLLECTION
        )
        public ResponseEntity<Void> recalculate() {
            return ResponseEntity.ok().build();
        }

        @Override
        protected BaseResourceQueryService<DummyResponse, Long, DummyFilter> getService() {
            return service;
        }

        @SuppressWarnings("unchecked")
        private static BaseResourceQueryService<DummyResponse, Long, DummyFilter> createStubService() {
            BaseResourceQueryService<DummyResponse, Long, DummyFilter> mock = mock(BaseResourceQueryService.class);
            when(mock.getDatasetVersion()).thenReturn(java.util.Optional.empty());
            return mock;
        }

        @Override
        protected Long getResponseId(DummyResponse dto) {
            return dto != null ? dto.id : null;
        }
    }

    @Profile("multi-handler-mapping-test-fixture")
    @ApiResource(
            value = "/api/secondary-items",
            resourceKey = "test.secondary-items",
            quickFilters = {
                    @QuickFilter(
                            id = "active-secondary",
                            label = "Ativos",
                            criteria = @FilterCriterion(field = "active", bool = true)
                    )
            }
    )
    @ResourceIdentity(keyField = "id", titleField = "name")
    public static class SecondaryResourceController
            extends AbstractResourceQueryController<DummyResponse, Long, DummyFilter> {

        public List<DummyResponse> list() {
            return List.of();
        }

        @Override
        protected BaseResourceQueryService<DummyResponse, Long, DummyFilter> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(DummyResponse dto) {
            return dto != null ? dto.id : null;
        }
    }
}
