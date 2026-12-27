package org.praxisplatform.uischema.configuration;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.praxisplatform.uischema.customfields.*;
import org.praxisplatform.uischema.fact.*;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.praxisplatform.uischema.capability.CapabilityService;
import org.praxisplatform.uischema.capability.AnnotationDrivenResourceStructuralCapabilityResolver;
import org.praxisplatform.uischema.capability.CanonicalCapabilityResolver;
import org.praxisplatform.uischema.capability.DefaultCapabilityService;
import org.praxisplatform.uischema.capability.MvcCanonicalCapabilityResolver;
import org.praxisplatform.uischema.capability.NoOpResourceOperationAvailabilityProvider;
import org.praxisplatform.uischema.capability.OpenApiCanonicalCapabilityResolver;
import org.praxisplatform.uischema.capability.ResourceOperationAvailabilityProvider;
import org.praxisplatform.uischema.capability.ResourceStateSnapshotProvider;
import org.praxisplatform.uischema.capability.ResourceStructuralCapabilityResolver;
import org.praxisplatform.uischema.analytics.UiAnalyticsAnnotationMapper;
import org.praxisplatform.uischema.analytics.UiAnalyticsOpenApiCustomizer;
import org.praxisplatform.uischema.controller.base.AnnotationDrivenResourceRepresentationMaterializer;
import org.praxisplatform.uischema.controller.base.ResourceRepresentationMaterializer;
import org.praxisplatform.uischema.controller.docs.ApiDocsController;
import org.praxisplatform.uischema.controller.docs.ActionCatalogController;
import org.praxisplatform.uischema.controller.docs.OpenApiDocsSupport;
import org.praxisplatform.uischema.controller.docs.SemanticDomainCatalogController;
import org.praxisplatform.uischema.controller.docs.SurfaceCatalogController;
import org.praxisplatform.rules.contract.RuleSetDefinition;
import org.praxisplatform.uischema.domain.DomainRuleSetCatalogProvider;
import org.praxisplatform.uischema.domain.DomainRuleSetDescriptor;
import org.praxisplatform.uischema.domain.SemanticDomainCatalogService;
import org.praxisplatform.uischema.determination.DefaultReactiveDeterminationDefinitionRegistry;
import org.praxisplatform.uischema.determination.ReactiveDeterminationDefinitionProvider;
import org.praxisplatform.uischema.determination.ReactiveDeterminationDefinitionRegistry;
import org.praxisplatform.uischema.determination.ReactiveDeterminationMetadataCompiler;
import org.praxisplatform.uischema.exporting.CollectionExportEngine;
import org.praxisplatform.uischema.exporting.CollectionExportExecutor;
import org.praxisplatform.uischema.exporting.CsvCollectionExportEngine;
import org.praxisplatform.uischema.exporting.DefaultCollectionExportExecutor;
import org.praxisplatform.uischema.exporting.ExcelCollectionExportEngine;
import org.praxisplatform.uischema.exporting.JsonCollectionExportEngine;
import org.praxisplatform.uischema.extension.CustomOpenApiResolver;
import org.praxisplatform.uischema.id.CompositeIdConverter;
import org.praxisplatform.uischema.id.CompositeIdJacksonModule;
import org.praxisplatform.uischema.filter.relativeperiod.RelativePeriodPayloadNormalizer;
import org.praxisplatform.uischema.filter.range.RangePayloadNormalizer;
import org.praxisplatform.uischema.filter.specification.GenericSpecificationsBuilder;
import org.praxisplatform.uischema.filter.web.FilterPayloadNormalizer;
import org.praxisplatform.uischema.filter.web.FilterRequestBodyAdvice;
import org.praxisplatform.uischema.openapi.BulkOpenApiGuardMode;
import org.praxisplatform.uischema.openapi.CachedOpenApiDocumentService;
import org.praxisplatform.uischema.openapi.CanonicalOperationResolver;
import org.praxisplatform.uischema.openapi.OpenApiCanonicalOperationResolver;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.openapi.OpenApiDocumentWarmup;
import org.praxisplatform.uischema.openapi.RelatedResourceResponseSchemaCustomizer;
import org.praxisplatform.uischema.bulk.BulkResourceOperationBindings;
import org.praxisplatform.uischema.bulk.BulkResourceOperationIdCustomizer;
import org.praxisplatform.uischema.options.OptionSourceEligibility;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.options.diagnostics.OptionSourcePublicationDiagnostics;
import org.praxisplatform.uischema.options.diagnostics.OptionSourcePublicationInventory;
import org.praxisplatform.uischema.options.service.CompositeOptionSourceQueryExecutor;
import org.praxisplatform.uischema.options.service.DefaultOptionSourceProviderRegistry;
import org.praxisplatform.uischema.options.service.DefaultOptionSourceContextResolver;
import org.praxisplatform.uischema.options.service.InProcessOptionSourceService;
import org.praxisplatform.uischema.options.service.OptionSourceContextResolver;
import org.praxisplatform.uischema.options.service.OptionSourceProvider;
import org.praxisplatform.uischema.options.service.OptionSourceProviderRegistry;
import org.praxisplatform.uischema.options.service.OptionSourceQueryExecutor;
import org.praxisplatform.uischema.options.service.jpa.JpaOptionSourceProvider;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionService;
import org.praxisplatform.uischema.schema.FilteredSchemaReferenceResolver;
import org.praxisplatform.uischema.schema.SchemaReferenceResolver;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.praxisplatform.uischema.validation.AnnotationConflictMode;
import org.praxisplatform.uischema.action.ActionAvailabilityRule;
import org.praxisplatform.uischema.action.ActionAvailabilityContextResolver;
import org.praxisplatform.uischema.action.ActionAvailabilityEvaluator;
import org.praxisplatform.uischema.action.AllowedStatesActionAvailabilityRule;
import org.praxisplatform.uischema.action.ActionCatalogService;
import org.praxisplatform.uischema.action.ActionDefinitionRegistry;
import org.praxisplatform.uischema.action.AnnotationDrivenActionDefinitionRegistry;
import org.praxisplatform.uischema.action.ContextualActionAvailabilityRule;
import org.praxisplatform.uischema.action.DefaultActionAvailabilityContextResolver;
import org.praxisplatform.uischema.action.DefaultActionAvailabilityEvaluator;
import org.praxisplatform.uischema.action.RequiredAuthoritiesActionAvailabilityRule;
import org.praxisplatform.uischema.surface.AnnotationDrivenSurfaceDefinitionRegistry;
import org.praxisplatform.uischema.surface.AllowedStatesSurfaceAvailabilityRule;
import org.praxisplatform.uischema.surface.ContextualSurfaceAvailabilityRule;
import org.praxisplatform.uischema.surface.DefaultSurfaceAvailabilityContextResolver;
import org.praxisplatform.uischema.surface.DefaultSurfaceAvailabilityEvaluator;
import org.praxisplatform.uischema.surface.RequiredAuthoritiesSurfaceAvailabilityRule;
import org.praxisplatform.uischema.surface.SurfaceAvailabilityContextResolver;
import org.praxisplatform.uischema.surface.SurfaceAvailabilityEvaluator;
import org.praxisplatform.uischema.surface.SurfaceAvailabilityRule;
import org.praxisplatform.uischema.surface.SurfaceCatalogService;
import org.praxisplatform.uischema.surface.SurfaceDefinitionRegistry;
import org.praxisplatform.uischema.stats.StatsEligibility;
import org.praxisplatform.uischema.stats.StatsProperties;
import org.praxisplatform.uischema.stats.StatsSupportMode;
import org.praxisplatform.uischema.stats.service.StatsQueryExecutor;
import org.praxisplatform.uischema.stats.service.jpa.JpaStatsQueryExecutor;
import org.praxisplatform.uischema.util.OpenApiGroupResolver;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.OrderUtils;
import org.springframework.util.StringUtils;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.annotation.Order;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationContext;
import org.springframework.aop.support.AopUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springdoc.core.models.GroupedOpenApi;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.praxisplatform.uischema.validation.ExpressionValidationProperties;
import org.praxisplatform.uischema.validation.PraxisExpressionStaticValidator;
import org.praxisplatform.uischema.validation.PraxisExpressionValidationOpenApiCustomizer;
import org.springframework.core.env.Environment;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springdoc.core.customizers.OpenApiCustomizer;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.ZoneId;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Auto-configuracao principal do modulo de OpenAPI e UI Schema.
 *
 * <p>
 * Esta classe registra os beans de infraestrutura usados pelo runtime metadata-driven: fetch de
 * documentos OpenAPI, resolucao canonica de operacao/schema, enriquecimento de schema e suporte
 * aos fluxos de filtro e stats.
 * </p>
 *
 * <p>
 * O objetivo aqui nao e documentar o comportamento interno de cada bean em detalhes, mas deixar
 * claro quais fronteiras o starter publica por convencao, quais beans aceitam override direto via
 * {@code @ConditionalOnMissingBean} e quais exigem substituicao mais explicita da auto-configuracao.
 * A narrativa arquitetural maior fica no documento tecnico da lane, nao nesta classe de bootstrap.
 * </p>
 */
@AutoConfiguration(
        after = {JacksonAutoConfiguration.class, WebMvcAutoConfiguration.class},
        afterName = "org.springframework.boot.actuate.autoconfigure.endpoint.web.servlet.WebMvcEndpointManagementContextConfiguration"
)
public class OpenApiUiSchemaAutoConfiguration {

    /**
     * Publishes the central fail-closed resolver for the MVC {@link RequestMappingHandlerMapping}
     * shared across metadata discovery, OpenAPI enrichment, capabilities, and dynamic grouping.
     */
    @Bean
    @ConditionalOnMissingBean
    PraxisRequestMappingHandlerMappingResolver praxisRequestMappingHandlerMappingResolver(
            ConfigurableListableBeanFactory beanFactory,
            Environment environment
    ) {
        PraxisRequestMappingHandlerMappingResolver resolver =
                new PraxisRequestMappingHandlerMappingResolver(beanFactory, environment);
        resolver.validateUnambiguousConfiguration();
        return resolver;
    }

    /**
     * Validates MVC handler-mapping resolution after all auto-configurations register bean definitions
     * and before singleton instantiation, ensuring ambiguity or invalid-selector diagnostics are not
     * masked by unrelated downstream {@code NoSuchBeanDefinitionException} failures.
     */
    @Bean
    @ConditionalOnMissingBean(name = "praxisRequestMappingHandlerMappingValidationPostProcessor")
    static BeanFactoryPostProcessor praxisRequestMappingHandlerMappingValidationPostProcessor() {
        return new RequestMappingHandlerMappingValidationPostProcessor();
    }

    private static final class RequestMappingHandlerMappingValidationPostProcessor
            implements BeanFactoryPostProcessor, EnvironmentAware {

        private Environment environment;

        @Override
        public void setEnvironment(Environment environment) {
            this.environment = environment;
        }

        @Override
        public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
            new PraxisRequestMappingHandlerMappingResolver(beanFactory, environment)
                    .validateUnambiguousConfiguration();
        }
    }
    /**
     * Publica o {@link RestTemplate} usado para fetch interno de documentos OpenAPI.
     */
    @Bean(name = "openApiUiSchemaRestTemplate")
    @ConditionalOnMissingBean
    public RestTemplate restTemplate(
            @Value("${praxis.openapi.http.connect-timeout:1s}") String connectTimeout,
            @Value("${praxis.openapi.http.read-timeout:10s}") String readTimeout,
            Environment environment,
            org.springframework.core.io.ResourceLoader resourceLoader,
            ObjectProvider<org.springframework.boot.ssl.SslBundles> sslBundlesProvider) {
        javax.net.ssl.SSLContext sslContext = org.praxisplatform.uischema.openapi.OpenApiLoopbackTlsSupport
                .buildLoopbackSslContext(environment, resourceLoader, sslBundlesProvider);
        return new org.praxisplatform.uischema.openapi.OpenApiInternalRestTemplate(
                org.springframework.boot.convert.DurationStyle.detectAndParse(connectTimeout),
                org.springframework.boot.convert.DurationStyle.detectAndParse(readTimeout),
                sslContext);
    }

    /**
     * Sobrecarga de compatibilidade para invocacao direta fora do container Spring.
     */
    public RestTemplate restTemplate(String connectTimeout, String readTimeout) {
        return new org.praxisplatform.uischema.openapi.OpenApiInternalRestTemplate(
                org.springframework.boot.convert.DurationStyle.detectAndParse(connectTimeout),
                org.springframework.boot.convert.DurationStyle.detectAndParse(readTimeout));
    }

    /**
     * Personaliza o {@link ObjectMapper} gerenciado pelo Spring Boot quando {@link JacksonAutoConfiguration}
     * esta presente, garantindo registro de {@link CompositeIdJacksonModule} sem substituir o mapper do host.
     */
    @Bean
    @ConditionalOnMissingBean(name = "praxisCompositeIdJacksonCustomizer")
    @ConditionalOnClass(Jackson2ObjectMapperBuilderCustomizer.class)
    public Jackson2ObjectMapperBuilderCustomizer praxisCompositeIdJacksonCustomizer(
            CompositeIdJacksonModule compositeIdJacksonModule
    ) {
        return builder -> builder.postConfigurer(mapper -> mapper.registerModule(compositeIdJacksonModule));
    }

    /**
     * Fallback minimo para {@link ObjectMapper} apenas quando nenhum bean {@link ObjectMapper}
     * foi registrado (por exemplo, em testes leves sem {@code JacksonAutoConfiguration}).
     */
    @Bean(name = "openApiUiSchemaObjectMapper")
    @ConditionalOnMissingBean(ObjectMapper.class)
    public ObjectMapper objectMapper() {
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        objectMapper.registerModule(new CompositeIdJacksonModule());
        return objectMapper;
    }

    @Bean
    @ConditionalOnMissingBean(CompositeIdJacksonModule.class)
    public CompositeIdJacksonModule compositeIdJacksonModule() {
        return new CompositeIdJacksonModule();
    }

    @Bean
    public org.springframework.web.servlet.config.annotation.WebMvcConfigurer praxisCompositeIdWebMvcConfigurer() {
        return new org.springframework.web.servlet.config.annotation.WebMvcConfigurer() {
            @Override
            public void addFormatters(org.springframework.format.FormatterRegistry registry) {
                registry.addConverter(new CompositeIdConverter());
            }
        };
    }

    /**
     * Publica o {@link CustomOpenApiResolver} que enriquece schemas OpenAPI com metadados de UI.
     */
    @Bean
    // Springdoc prepends converters: register this terminal resolver before its decorators.
    @Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
    public CustomOpenApiResolver modelResolver(
            ObjectMapper mapper, ObjectProvider<SpringDocConfigProperties> springDocConfigProperties) {
        CustomOpenApiResolver resolver = new CustomOpenApiResolver(mapper);
        springDocConfigProperties.ifAvailable(properties -> resolver.setOpenapi31(properties.isOpenapi31()));
        return resolver;
    }

    @Bean
    @ConditionalOnMissingBean
    public UiAnalyticsAnnotationMapper uiAnalyticsAnnotationMapper() {
        return new UiAnalyticsAnnotationMapper();
    }

    /**
     * Publishes the canonical boundary used by parent projections to materialize child resources.
     */
    @Bean
    @Conditional(OnResolvableRequestMappingHandlerMappingCondition.class)
    @ConditionalOnMissingBean(ResourceRepresentationMaterializer.class)
    public ResourceRepresentationMaterializer resourceRepresentationMaterializer(
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver,
            ApplicationContext applicationContext
    ) {
        return new AnnotationDrivenResourceRepresentationMaterializer(
                handlerMappingResolver.resolveRequired(),
                applicationContext
        );
    }

    @Bean
    @Conditional(OnResolvableRequestMappingHandlerMappingCondition.class)
    @ConditionalOnMissingBean(RelatedResourceResponseSchemaCustomizer.class)
    public RelatedResourceResponseSchemaCustomizer relatedResourceResponseSchemaCustomizer(
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver,
            CanonicalOperationResolver canonicalOperationResolver
    ) {
        return new RelatedResourceResponseSchemaCustomizer(
                handlerMappingResolver.resolveRequired(),
                canonicalOperationResolver
        );
    }

    @Bean
    @Conditional(OnResolvableRequestMappingHandlerMappingCondition.class)
    @ConditionalOnMissingBean(name = "uiAnalyticsOpenApiCustomizer")
    public GlobalOpenApiCustomizer uiAnalyticsOpenApiCustomizer(
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver,
            CanonicalOperationResolver canonicalOperationResolver,
            UiAnalyticsAnnotationMapper uiAnalyticsAnnotationMapper,
            ObjectProvider<org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeResolver> recipeResolverProvider
    ) {
        return new UiAnalyticsOpenApiCustomizer(
                handlerMappingResolver.resolveRequired(),
                canonicalOperationResolver,
                uiAnalyticsAnnotationMapper,
                recipeResolverProvider.getIfAvailable()
        );
    }

    @Bean
    @Conditional(OnResolvableRequestMappingHandlerMappingCondition.class)
    @ConditionalOnMissingBean(name = "filterSchemaInheritanceOpenApiCustomizer")
    public GlobalOpenApiCustomizer filterSchemaInheritanceOpenApiCustomizer(
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver
    ) {
        RequestMappingHandlerMapping requestMappingHandlerMapping = handlerMappingResolver.resolveRequired();
        record FilterInheritanceSnapshot(
                org.springframework.web.method.HandlerMethod[] handlers,
                Map<Class<?>, Class<?>> mapping
        ) {}
        final Object cacheLock = new Object();
        final AtomicReference<FilterInheritanceSnapshot> cachedSnapshot = new AtomicReference<>();
        return openApi -> {
            if (requestMappingHandlerMapping == null
                    || openApi == null
                    || openApi.getComponents() == null
                    || openApi.getComponents().getSchemas() == null) {
                return;
            }
            @SuppressWarnings("rawtypes")
            Map<String, io.swagger.v3.oas.models.media.Schema> componentSchemas = openApi.getComponents().getSchemas();
            var handlerValues = requestMappingHandlerMapping.getHandlerMethods().values();
            FilterInheritanceSnapshot snapshot = cachedSnapshot.get();
            if (snapshot == null || !sameHandlerCollection(snapshot.handlers(), handlerValues)) {
                synchronized (cacheLock) {
                    var currentValues = requestMappingHandlerMapping.getHandlerMethods().values();
                    snapshot = cachedSnapshot.get();
                    if (snapshot == null || !sameHandlerCollection(snapshot.handlers(), currentValues)) {
                        Map<Class<?>, Class<?>> built = new java.util.LinkedHashMap<>();
                        for (var handler : currentValues) {
                            Class<?> beanType = org.springframework.util.ClassUtils.getUserClass(handler.getBeanType());
                            if (org.praxisplatform.uischema.controller.base.AbstractResourceQueryController.class.isAssignableFrom(beanType)) {
                                Class<?>[] args = org.springframework.core.GenericTypeResolver.resolveTypeArguments(
                                        beanType,
                                        org.praxisplatform.uischema.controller.base.AbstractResourceQueryController.class
                                );
                                if (args != null && args.length >= 3
                                        && args[0] != null && args[0] != Object.class
                                        && args[2] != null && args[2] != Object.class) {
                                    built.putIfAbsent(args[2], args[0]);
                                }
                            }
                        }
                        snapshot = new FilterInheritanceSnapshot(
                                currentValues.toArray(org.springframework.web.method.HandlerMethod[]::new),
                                java.util.Collections.unmodifiableMap(built));
                        cachedSnapshot.set(snapshot);
                    }
                }
            }
            Map<Class<?>, Class<?>> filterToResponse = snapshot.mapping();
            for (var entry : filterToResponse.entrySet()) {
                Class<?> filterClass = entry.getKey();
                Class<?> responseClass = entry.getValue();
                io.swagger.v3.oas.models.media.Schema<?> filterSchema = componentSchemas.get(filterClass.getSimpleName());
                io.swagger.v3.oas.models.media.Schema<?> responseSchema = componentSchemas.get(responseClass.getSimpleName());
                if (filterSchema != null && responseSchema != null) {
                    org.praxisplatform.uischema.extension.FilterFieldMetadataInheritanceSupport.inheritToOpenApiFilterSchema(
                            filterSchema,
                            filterClass,
                            responseSchema,
                            responseClass,
                            componentSchemas
                    );
                }
            }
        };
    }

    private static boolean sameHandlerCollection(
            org.springframework.web.method.HandlerMethod[] cached,
            java.util.Collection<org.springframework.web.method.HandlerMethod> current
    ) {
        if (cached == null || cached.length != current.size()) {
            return false;
        }
        int i = 0;
        for (var handler : current) {
            if (cached[i++] != handler) {
                return false;
            }
        }
        return true;
    }

    @Bean
    @ConditionalOnMissingBean(name = "rangePayloadNormalizer")
    @Order(0)
    public FilterPayloadNormalizer rangePayloadNormalizer() {
        return new RangePayloadNormalizer();
    }

    @Bean
    @ConditionalOnMissingBean(name = "relativePeriodPayloadNormalizer")
    @Order(100)
    public FilterPayloadNormalizer relativePeriodPayloadNormalizer(
            @Value("${praxis.filter.time-zone:${praxis.filter.relative-period.zone-id:UTC}}") String relativePeriodZoneId
    ) {
        return new RelativePeriodPayloadNormalizer(Clock.system(ZoneId.of(relativePeriodZoneId)));
    }

    @Bean
    @ConditionalOnMissingBean
    public FilterRequestBodyAdvice filterRequestBodyAdvice(
            ObjectMapper mapper,
            List<FilterPayloadNormalizer> payloadNormalizers
    ) {
        return new FilterRequestBodyAdvice(mapper, payloadNormalizers);
    }

    @Bean
    @ConditionalOnMissingBean
    public CsvCollectionExportEngine csvCollectionExportEngine() {
        return new CsvCollectionExportEngine();
    }

    @Bean
    @ConditionalOnMissingBean
    public JsonCollectionExportEngine jsonCollectionExportEngine(ObjectMapper objectMapper) {
        return new JsonCollectionExportEngine(objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public ExcelCollectionExportEngine excelCollectionExportEngine() {
        return new ExcelCollectionExportEngine();
    }

    @Bean
    @ConditionalOnMissingBean
    public CollectionExportExecutor collectionExportExecutor(List<CollectionExportEngine> engines) {
        return new DefaultCollectionExportExecutor(engines);
    }

    /**
     * Publica o builder generico de specifications usado pelos fluxos canonicos de filtro.
     */
    @Bean(name = "openApiUiSchemaSpecificationsBuilder")
    @ConditionalOnMissingBean(GenericSpecificationsBuilder.class)
    public <E> GenericSpecificationsBuilder<E> genericSpecificationsBuilder(
            @Value("${praxis.filter.time-zone:${praxis.filter.relative-period.zone-id:UTC}}") String filterTimeZone
    ) {
        java.time.ZoneId zoneId = (filterTimeZone == null || filterTimeZone.isBlank())
                ? java.time.ZoneOffset.UTC
                : java.time.ZoneId.of(filterTimeZone.trim());
        return new GenericSpecificationsBuilder<>(zoneId);
    }

    public <E> GenericSpecificationsBuilder<E> genericSpecificationsBuilder() {
        return new GenericSpecificationsBuilder<>();
    }

    @Bean
    @ConditionalOnMissingBean
    public StatsEligibility statsEligibility() {
        return new StatsEligibility();
    }

    @Bean
    @ConditionalOnMissingBean
    public StatsQueryExecutor statsQueryExecutor() {
        return new JpaStatsQueryExecutor();
    }

    @Bean
    @ConditionalOnMissingBean
    public OptionSourceEligibility optionSourceEligibility() {
        return new OptionSourceEligibility();
    }

    @Bean
    @ConditionalOnMissingBean
    public JpaOptionSourceProvider jpaOptionSourceProvider() {
        return new JpaOptionSourceProvider(new org.praxisplatform.uischema.options.service.jpa.JpaOptionSourceQueryExecutor());
    }

    @Bean
    @ConditionalOnMissingBean
    public OptionSourceProviderRegistry optionSourceProviderRegistry(
            ObjectProvider<OptionSourceProvider> providers,
            ListableBeanFactory beanFactory
    ) {
        List<OptionSourceProvider> providerList = providers.stream().toList();
        return new DefaultOptionSourceProviderRegistry(providerList, resolveOptionSourceProviderOrders(providerList, beanFactory));
    }

    private Map<OptionSourceProvider, Integer> resolveOptionSourceProviderOrders(
            List<OptionSourceProvider> providers,
            ListableBeanFactory beanFactory
    ) {
        Map<OptionSourceProvider, Integer> orders = new IdentityHashMap<>();
        if (beanFactory == null || providers == null || providers.isEmpty()) {
            return orders;
        }
        String[] beanNames = beanFactory.getBeanNamesForType(OptionSourceProvider.class, false, false);
        for (String beanName : beanNames) {
            OptionSourceProvider provider;
            try {
                provider = beanFactory.getBean(beanName, OptionSourceProvider.class);
            } catch (RuntimeException ex) {
                continue;
            }
            Order order = beanFactory.findAnnotationOnBean(beanName, Order.class);
            if (order != null && providers.contains(provider)) {
                orders.put(provider, order.value());
            }
        }
        return orders;
    }

    @Bean
    @ConditionalOnMissingBean
    public OptionSourceContextResolver optionSourceContextResolver() {
        return new DefaultOptionSourceContextResolver();
    }

    @Bean
    @ConditionalOnMissingBean
    public OptionSourceQueryExecutor optionSourceQueryExecutor(
            OptionSourceProviderRegistry optionSourceProviderRegistry,
            OptionSourceContextResolver optionSourceContextResolver
    ) {
        return new CompositeOptionSourceQueryExecutor(
                optionSourceProviderRegistry,
                new org.praxisplatform.uischema.options.service.OptionSourceRequestValidator(),
                optionSourceContextResolver
        );
    }

    @Bean
    @ConditionalOnMissingBean
    public OptionSourceRegistry optionSourceRegistry(
            ObjectProvider<BaseResourceQueryService<?, ?, ?>> queryServices,
            ObjectProvider<org.praxisplatform.uischema.options.OptionSourceRegistryContributor> contributors
    ) {
        java.util.List<OptionSourceRegistry> registries = new java.util.ArrayList<>();
        queryServices.orderedStream()
                .map(this::resolveRegistryForAggregation)
                .filter(registry -> registry != null && !registry.isEmpty())
                .forEach(registries::add);
        OptionSourceRegistry.Builder contributorBuilder = OptionSourceRegistry.builder();
        contributors.orderedStream().forEach(c -> c.contribute(contributorBuilder));
        OptionSourceRegistry contributed = contributorBuilder.build();
        if (contributed != null && !contributed.isEmpty()) {
            registries.add(contributed);
        }
        return registries.isEmpty()
                ? OptionSourceRegistry.empty()
                : OptionSourceRegistry.merge(registries.toArray(OptionSourceRegistry[]::new));
    }

    @Bean
    @ConditionalOnMissingBean
    public OptionSourcePublicationDiagnostics optionSourcePublicationDiagnostics(
            OptionSourceRegistry optionSourceRegistry,
            ObjectProvider<OptionSourcePublicationInventory> inventories
    ) {
        return new OptionSourcePublicationDiagnostics(optionSourceRegistry, inventories.orderedStream().toList());
    }

    @Bean
    @ConditionalOnMissingBean
    public InProcessOptionSourceService inProcessOptionSourceService(
            OptionSourceRegistry optionSourceRegistry,
            OptionSourceQueryExecutor optionSourceQueryExecutor,
            ObjectProvider<BaseResourceQueryService<?, ?, ?>> queryServices,
            ObjectProvider<org.praxisplatform.uischema.controller.base.AbstractResourceQueryController<?, ?, ?>> controllers,
            ObjectMapper objectMapper,
            ObjectProvider<FilterPayloadNormalizer> payloadNormalizers,
            @Value("${praxis.pagination.max-size:200}") int paginationMaxSize,
            @Value("${praxis.query.by-ids.max:200}") int byIdsMax,
            @Value("${server.servlet.context-path:}") String contextBasePath,
            ObjectProvider<org.praxisplatform.uischema.options.service.StandaloneOptionSourceAuthorizer> standaloneAuthorizerProvider
    ) {
        return new InProcessOptionSourceService(
                optionSourceRegistry,
                optionSourceQueryExecutor,
                queryServices,
                controllers,
                objectMapper,
                payloadNormalizers,
                paginationMaxSize,
                byIdsMax,
                contextBasePath,
                standaloneAuthorizerProvider.getIfAvailable()
        );
    }

    /**
     * Sobrecarga de compatibilidade para invocacao direta fora do container Spring.
     */
    public InProcessOptionSourceService inProcessOptionSourceService(
            OptionSourceRegistry optionSourceRegistry,
            OptionSourceQueryExecutor optionSourceQueryExecutor,
            ObjectProvider<BaseResourceQueryService<?, ?, ?>> queryServices,
            ObjectProvider<org.praxisplatform.uischema.controller.base.AbstractResourceQueryController<?, ?, ?>> controllers,
            ObjectMapper objectMapper
    ) {
        return new InProcessOptionSourceService(
                optionSourceRegistry,
                optionSourceQueryExecutor,
                queryServices,
                controllers,
                objectMapper
        );
    }

    private OptionSourceRegistry resolveRegistryForAggregation(BaseResourceQueryService<?, ?, ?> service) {
        if (service instanceof org.praxisplatform.uischema.service.base.AbstractBaseQueryResourceService<?, ?, ?, ?> abstractService) {
            OptionSourceRegistry declaredRegistry = abstractService.getDeclaredOptionSourceRegistry();
            if (declaredRegistry != null && !declaredRegistry.isEmpty()) {
                return declaredRegistry;
            }
            if (overridesOptionSourceRegistry(abstractService)) {
                OptionSourceRegistry overriddenRegistry = abstractService.getOptionSourceRegistry();
                if (overriddenRegistry != null && !overriddenRegistry.isEmpty()) {
                    return overriddenRegistry;
                }
            }
            return OptionSourceRegistry.empty();
        }
        return service.getOptionSourceRegistry();
    }

    private boolean overridesOptionSourceRegistry(
            org.praxisplatform.uischema.service.base.AbstractBaseQueryResourceService<?, ?, ?, ?> service
    ) {
        try {
            Class<?> userClass = AopUtils.getTargetClass(service);
            Method method = userClass.getMethod("getOptionSourceRegistry");
            return method.getDeclaringClass()
                    != org.praxisplatform.uischema.service.base.AbstractBaseQueryResourceService.class;
        } catch (NoSuchMethodException ex) {
            return false;
        }
    }

    @Bean
    @ConditionalOnMissingBean
    public StatsProperties statsProperties(
            @Value("${praxis.stats.enabled:false}") boolean enabled,
            @Value("${praxis.stats.max-buckets:20}") int maxBuckets,
            @Value("${praxis.stats.max-series-points:100}") int maxSeriesPoints,
            @Value("${praxis.stats.default-mode:DISABLED}") StatsSupportMode defaultMode,
            @Value("${praxis.stats.max-comparison-candidates:1000}") int maxComparisonCandidates,
            @Value("${praxis.stats.max-comparison-period-days:366}") int maxComparisonPeriodDays,
            @Value("${praxis.stats.max-dimensions:2}") int maxDimensions,
            @Value("${praxis.stats.max-cells:500}") int maxCells,
            @Value("${praxis.stats.max-time-series-window-days:366}") int maxTimeSeriesWindowDays,
            @Value("${praxis.stats.default-min-bucket-count:0}") int defaultMinBucketCount,
            @Value("${praxis.stats.max-in-memory-sample-rows:100000}") int maxInMemorySampleRows,
            @Value("${praxis.stats.max-time-series-window-weeks:156}") int maxTimeSeriesWindowWeeks,
            @Value("${praxis.stats.max-time-series-window-months:120}") int maxTimeSeriesWindowMonths,
            @Value("${praxis.stats.max-hierarchy-depth:6}") int maxHierarchyDepth,
            @Value("${praxis.stats.max-hierarchy-nodes:200}") int maxHierarchyNodes,
            @Value("${praxis.stats.max-flow-stages:5}") int maxFlowStages,
            @Value("${praxis.stats.max-flow-links:200}") int maxFlowLinks
    ) {
        return new StatsProperties(
                enabled,
                maxBuckets,
                maxSeriesPoints,
                defaultMode,
                maxComparisonCandidates,
                maxComparisonPeriodDays,
                maxDimensions,
                maxCells,
                maxTimeSeriesWindowDays,
                defaultMinBucketCount,
                maxInMemorySampleRows,
                maxTimeSeriesWindowWeeks,
                maxTimeSeriesWindowMonths,
                maxHierarchyDepth,
                maxHierarchyNodes,
                maxFlowStages,
                maxFlowLinks
        );
    }

    @Bean
    @ConditionalOnMissingBean
    public ExpressionValidationProperties expressionValidationProperties(
            @Value("${praxis.metadata.expression-validation.enabled:true}") boolean enabled,
            @Value("${praxis.metadata.expression-validation.strict:false}") boolean strict
    ) {
        return new ExpressionValidationProperties(enabled, strict);
    }

    @Bean
    @ConditionalOnMissingBean
    public PraxisExpressionStaticValidator praxisExpressionStaticValidator() {
        return new PraxisExpressionStaticValidator();
    }

    @Bean
    @ConditionalOnMissingBean
    public PraxisExpressionValidationOpenApiCustomizer praxisExpressionValidationOpenApiCustomizer(
            ExpressionValidationProperties properties,
            Environment environment,
            PraxisExpressionStaticValidator validator
    ) {
        return new PraxisExpressionValidationOpenApiCustomizer(properties, environment, validator);
    }

    /**
     * Publica o resolver de grupos OpenAPI usado pelos servicos canonicamente expostos.
     *
     * <p>
     * O bean existe para manter a estrategia oficial de mapeamento entre path e grupo SpringDoc.
     * Como este metodo nao usa {@code @ConditionalOnMissingBean}, trocar essa estrategia exige
     * substituir explicitamente a auto-configuracao ou este bean.
     * </p>
     */
    @Bean
    public OpenApiGroupResolver openApiGroupResolver(
            ObjectProvider<GroupedOpenApi> groupedOpenApis,
            @Autowired(required = false) ConfigurableListableBeanFactory beanFactory
    ) {
        GroupedOpenApiSnapshotSupplier snapshotSupplier = new GroupedOpenApiSnapshotSupplier(
                beanFactory,
                groupedOpenApis
        );
        return new OpenApiGroupResolver(snapshotSupplier);
    }

    /**
     * Sobrecarga de compatibilidade para invocacao direta fora do container Spring.
     */
    public OpenApiGroupResolver openApiGroupResolver(ObjectProvider<GroupedOpenApi> groupedOpenApis) {
        return openApiGroupResolver(groupedOpenApis, null);
    }

    /**
     * Publica utilitarios compartilhados para leitura e navegacao de documentos OpenAPI.
     */
    @Bean
    @ConditionalOnMissingBean
    public OpenApiDocsSupport openApiDocsSupport() {
        return new OpenApiDocsSupport();
    }

    /**
     * Publica o servico canonico de fetch/cache de documentos OpenAPI e hash estrutural.
     */
    @Bean
    @ConditionalOnMissingBean
    public OpenApiDocumentService openApiDocumentService(
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            OpenApiDocsSupport openApiDocsSupport,
            @Value("${springdoc.cache.disabled:false}") boolean springdocCacheDisabled,
            @Value("${praxis.openapi.bulk-composition-timeout:60s}") String bulkCompositionTimeout,
            @Value("${praxis.bulk.lifecycle.openapi-guard-mode:GLOBAL_STRICT}") String bulkOpenApiGuardMode
    ) {
        return new CachedOpenApiDocumentService(
                restTemplate,
                objectMapper,
                openApiDocsSupport,
                springdocCacheDisabled,
                org.springframework.boot.convert.DurationStyle.detectAndParse(bulkCompositionTimeout),
                BulkOpenApiGuardMode.fromProperty(bulkOpenApiGuardMode));
    }

    /**
     * Sobrecarga de compatibilidade para invocacao direta fora do container Spring
     * preservando a assinatura historica de 5 argumentos com guardiao {@code GLOBAL_STRICT}.
     */
    public OpenApiDocumentService openApiDocumentService(
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            OpenApiDocsSupport openApiDocsSupport,
            boolean springdocCacheDisabled,
            String bulkCompositionTimeout
    ) {
        return openApiDocumentService(
                restTemplate,
                objectMapper,
                openApiDocsSupport,
                springdocCacheDisabled,
                bulkCompositionTimeout,
                BulkOpenApiGuardMode.GLOBAL_STRICT.name());
    }

    /**
     * Executor isolado para aquecimento opcional dos documentos OpenAPI. O host deve optar por
     * esse custo de bootstrap quando publica um cockpit ou catálogo de domínio de primeira tela.
     */
    @Bean(name = "openApiDocumentWarmupExecutor", destroyMethod = "shutdown")
    @ConditionalOnMissingBean(name = "openApiDocumentWarmupExecutor")
    public ExecutorService openApiDocumentWarmupExecutor() {
        return Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "praxis-openapi-prewarm");
            thread.setDaemon(true);
            return thread;
        });
    }

    @Bean
    @ConditionalOnMissingBean
    public OpenApiDocumentWarmup openApiDocumentWarmup(
            OpenApiDocumentService openApiDocumentService,
            ObjectProvider<GroupedOpenApi> groupedOpenApis,
            @Autowired(required = false) ConfigurableListableBeanFactory beanFactory,
            @Qualifier("openApiDocumentWarmupExecutor") ExecutorService executor,
            @Value("${praxis.openapi.prewarm.enabled:false}") boolean enabled) {
        GroupedOpenApiSnapshotSupplier snapshotSupplier = new GroupedOpenApiSnapshotSupplier(
                beanFactory,
                groupedOpenApis
        );
        return new OpenApiDocumentWarmup(
                openApiDocumentService,
                snapshotSupplier.get(),
                executor,
                enabled);
    }

    /**
     * Sobrecarga de compatibilidade para invocacao direta fora do container Spring.
     */
    public OpenApiDocumentWarmup openApiDocumentWarmup(
            OpenApiDocumentService openApiDocumentService,
            ObjectProvider<GroupedOpenApi> groupedOpenApis,
            ExecutorService executor,
            boolean enabled) {
        return openApiDocumentWarmup(openApiDocumentService, groupedOpenApis, null, executor, enabled);
    }

    /**
     * Publica o resolvedor canonico de operacoes OpenAPI a partir de path ou handler Spring MVC.
     */
    @Bean
    @ConditionalOnMissingBean
    public CanonicalOperationResolver canonicalOperationResolver(
            OpenApiDocumentService openApiDocumentService,
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver,
            BulkResourceOperationBindings bulkResourceOperationBindings,
            ObjectProvider<GroupedOpenApi> groupedOpenApis,
            @Autowired(required = false) ConfigurableListableBeanFactory beanFactory,
            @Value("${praxis.openapi.bulk-identity-verification-scope:ALL_PUBLISHED_GROUPS}")
            String bulkIdentityVerificationScope
    ) {
        return createCanonicalOperationResolver(
                openApiDocumentService,
                handlerMappingResolver.resolveOptional(),
                bulkResourceOperationBindings,
                groupedOpenApis,
                beanFactory,
                bulkIdentityVerificationScope);
    }

    private CanonicalOperationResolver createCanonicalOperationResolver(
            OpenApiDocumentService openApiDocumentService,
            RequestMappingHandlerMapping requestMappingHandlerMapping,
            BulkResourceOperationBindings bulkResourceOperationBindings,
            ObjectProvider<GroupedOpenApi> groupedOpenApis,
            ConfigurableListableBeanFactory beanFactory,
            String bulkIdentityVerificationScope
    ) {
        GroupedOpenApiSnapshotSupplier snapshotSupplier = new GroupedOpenApiSnapshotSupplier(
                beanFactory,
                groupedOpenApis
        );
        return new OpenApiCanonicalOperationResolver(
                openApiDocumentService,
                requestMappingHandlerMapping,
                bulkResourceOperationBindings,
                snapshotSupplier::groupNames,
                org.praxisplatform.uischema.openapi.BulkIdentityVerificationScope
                        .fromProperty(bulkIdentityVerificationScope));
    }

    /**
     * Sobrecarga de compatibilidade para invocacao direta fora do container Spring
     * preservando a assinatura historica de 5 argumentos.
     */
    public CanonicalOperationResolver canonicalOperationResolver(
            OpenApiDocumentService openApiDocumentService,
            RequestMappingHandlerMapping requestMappingHandlerMapping,
            BulkResourceOperationBindings bulkResourceOperationBindings,
            ObjectProvider<GroupedOpenApi> groupedOpenApis,
            String bulkIdentityVerificationScope
    ) {
        return createCanonicalOperationResolver(
                openApiDocumentService,
                requestMappingHandlerMapping,
                bulkResourceOperationBindings,
                groupedOpenApis,
                null,
                bulkIdentityVerificationScope);
    }

    /**
     * Sobrecarga de compatibilidade para invocacao direta fora do container Spring
     * preservando a assinatura historica de 4 argumentos com escopo {@code ALL_PUBLISHED_GROUPS}.
     */
    public CanonicalOperationResolver canonicalOperationResolver(
            OpenApiDocumentService openApiDocumentService,
            RequestMappingHandlerMapping requestMappingHandlerMapping,
            BulkResourceOperationBindings bulkResourceOperationBindings,
            ObjectProvider<GroupedOpenApi> groupedOpenApis
    ) {
        return createCanonicalOperationResolver(
                openApiDocumentService,
                requestMappingHandlerMapping,
                bulkResourceOperationBindings,
                groupedOpenApis,
                null,
                org.praxisplatform.uischema.openapi.BulkIdentityVerificationScope.ALL_PUBLISHED_GROUPS.name());
    }

    /**
     * Memoiza a lista ordenada de {@link GroupedOpenApi} evitando chamadas repetidas a
     * {@code ObjectProvider.orderedStream()}, que aciona {@code getMergedBeanDefinition()}
     * e dispara {@code NoSuchBeanDefinitionException} para cada singleton manual registrado
     * por {@link DynamicSwaggerConfig}.
     */
    static final class GroupedOpenApiSnapshotSupplier implements java.util.function.Supplier<List<GroupedOpenApi>> {

        private final ConfigurableListableBeanFactory beanFactory;
        private final ObjectProvider<GroupedOpenApi> fallbackProvider;
        private final Object monitor = new Object();
        private volatile Snapshot cached;

        private record Snapshot(
                long dynamicRevision,
                int beanDefinitionCount,
                int singletonCount,
                List<GroupedOpenApi> groups,
                List<String> groupNames
        ) {}

        GroupedOpenApiSnapshotSupplier(
                ConfigurableListableBeanFactory beanFactory,
                ObjectProvider<GroupedOpenApi> fallbackProvider
        ) {
            this.beanFactory = beanFactory;
            this.fallbackProvider = fallbackProvider;
        }

        @Override
        public List<GroupedOpenApi> get() {
            if (beanFactory == null || beanFactory.getParentBeanFactory() != null) {
                return fallbackProvider == null ? List.of() : fallbackProvider.orderedStream().toList();
            }
            return currentSnapshot().groups();
        }

        List<String> groupNames() {
            if (beanFactory == null || beanFactory.getParentBeanFactory() != null) {
                return get().stream().map(GroupedOpenApi::getGroup).filter(StringUtils::hasText).toList();
            }
            return currentSnapshot().groupNames();
        }

        private Snapshot currentSnapshot() {
            long dynamicRevision = DynamicSwaggerConfig.globalRegistrationRevision();
            int beanDefinitionCount = beanFactory.getBeanDefinitionCount();
            int singletonCount = beanFactory.getSingletonCount();
            Snapshot current = this.cached;
            if (current != null
                    && current.dynamicRevision() == dynamicRevision
                    && current.beanDefinitionCount() == beanDefinitionCount
                    && current.singletonCount() == singletonCount) {
                return current;
            }
            synchronized (monitor) {
                dynamicRevision = DynamicSwaggerConfig.globalRegistrationRevision();
                beanDefinitionCount = beanFactory.getBeanDefinitionCount();
                singletonCount = beanFactory.getSingletonCount();
                current = this.cached;
                if (current != null
                        && current.dynamicRevision() == dynamicRevision
                        && current.beanDefinitionCount() == beanDefinitionCount
                        && current.singletonCount() == singletonCount) {
                    return current;
                }
                List<GroupedOpenApi> groups = loadOrderedGroupsWithoutBeanDefinitionStorm();
                List<String> names = groups.stream()
                        .map(GroupedOpenApi::getGroup)
                        .filter(StringUtils::hasText)
                        .toList();
                // Re-read counts after materializing lazy beans so subsequent lookups hit the fast path.
                Snapshot rebuilt = new Snapshot(
                        DynamicSwaggerConfig.globalRegistrationRevision(),
                        beanFactory.getBeanDefinitionCount(),
                        beanFactory.getSingletonCount(),
                        groups,
                        names
                );
                this.cached = rebuilt;
                return rebuilt;
            }
        }

        private List<GroupedOpenApi> loadOrderedGroupsWithoutBeanDefinitionStorm() {
            String[] beanNames = beanFactory.getBeanNamesForType(GroupedOpenApi.class, true, false);
            if (beanNames.length == 0) {
                return List.of();
            }
            record OrderedGroup(int order, int index, GroupedOpenApi group) {}
            List<OrderedGroup> ordered = new java.util.ArrayList<>(beanNames.length);
            for (int i = 0; i < beanNames.length; i++) {
                String beanName = beanNames[i];
                GroupedOpenApi group = beanFactory.getBean(beanName, GroupedOpenApi.class);
                if (group != null) {
                    ordered.add(new OrderedGroup(resolveOrderSafely(beanName, group), i, group));
                }
            }
            ordered.sort(java.util.Comparator.comparingInt(OrderedGroup::order)
                    .thenComparingInt(OrderedGroup::index));
            List<GroupedOpenApi> groups = new java.util.ArrayList<>(ordered.size());
            for (OrderedGroup entry : ordered) {
                groups.add(entry.group());
            }
            return List.copyOf(groups);
        }

        private int resolveOrderSafely(String beanName, GroupedOpenApi group) {
            if (group instanceof Ordered ordered) {
                return ordered.getOrder();
            }
            Integer classOrder = OrderUtils.getOrder(group.getClass());
            if (classOrder != null) {
                return classOrder;
            }
            if (!beanFactory.containsBeanDefinition(beanName)) {
                return Ordered.LOWEST_PRECEDENCE;
            }
            BeanDefinition bd = beanFactory.getMergedBeanDefinition(beanName);
            if (bd instanceof RootBeanDefinition root && root.getResolvedFactoryMethod() != null) {
                Integer factoryOrder = OrderUtils.getOrder(root.getResolvedFactoryMethod());
                if (factoryOrder != null) {
                    return factoryOrder;
                }
            }
            if (bd instanceof AnnotatedBeanDefinition annotated && annotated.getFactoryMethodMetadata() != null) {
                java.util.Map<String, Object> attrs = annotated.getFactoryMethodMetadata()
                        .getAnnotationAttributes(Order.class.getName());
                if (attrs != null && attrs.get("value") instanceof Integer value) {
                    return value;
                }
            }
            return Ordered.LOWEST_PRECEDENCE;
        }
    }

    /** Captures the class-declared bulk operation identities against real MVC handler mappings. */
    @Bean
    @ConditionalOnMissingBean
    public BulkResourceOperationBindings bulkResourceOperationBindings(
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver) {
        return BulkResourceOperationBindings.from(handlerMappingResolver.resolveOptional());
    }

    /** Applies the same immutable bulk binding used by the canonical resolver to OpenAPI output. */
    @Bean
    @Order(org.springframework.core.Ordered.LOWEST_PRECEDENCE)
    public GlobalOperationCustomizer bulkResourceOperationIdCustomizer(
            BulkResourceOperationBindings bulkResourceOperationBindings) {
        return new BulkResourceOperationIdCustomizer(bulkResourceOperationBindings);
    }

    /**
     * Publica o gerador canonico de {@code schemaId}/{@code schemaUrl} para {@code /schemas/filtered}.
     */
    @Bean
    @ConditionalOnMissingBean
    public SchemaReferenceResolver schemaReferenceResolver() {
        return new FilteredSchemaReferenceResolver();
    }

    /**
     * Descobre declaracoes {@code @ReactiveDetermination} anotadas diretamente nos controllers
     * ({@code PLAT-EVO-16}), eliminando classes manuais de configuracao nos projetos hosts.
     */
    @Bean
    @ConditionalOnMissingBean(org.praxisplatform.uischema.determination.AnnotationDrivenReactiveDeterminationDefinitionProvider.class)
    public org.praxisplatform.uischema.determination.AnnotationDrivenReactiveDeterminationDefinitionProvider
            annotationDrivenReactiveDeterminationDefinitionProvider(
                    PraxisRequestMappingHandlerMappingResolver handlerMappingResolver,
                    ApplicationContext applicationContext
            ) {
        return new org.praxisplatform.uischema.determination.AnnotationDrivenReactiveDeterminationDefinitionProvider(
                handlerMappingResolver.resolveOptional(),
                applicationContext
        );
    }

    /**
     * Captura uma unica vez os bindings estruturais declarados pelos providers do host.
     *
     * <p>O snapshot de bootstrap e intencional: {@code /schemas/filtered} permanece independente
     * de request, principal e tenant, preservando sua identidade estrutural e seu cache publico.</p>
     */
    @Bean
    @ConditionalOnMissingBean
    public ReactiveDeterminationDefinitionRegistry reactiveDeterminationDefinitionRegistry(
            ObjectProvider<ReactiveDeterminationDefinitionProvider> providers
    ) {
        return new DefaultReactiveDeterminationDefinitionRegistry(providers.orderedStream().toList());
    }

    /** Compila bindings estruturais contra operacoes e schemas OpenAPI canonicos. */
    @Bean
    @ConditionalOnMissingBean
    public ReactiveDeterminationMetadataCompiler reactiveDeterminationMetadataCompiler(
            ReactiveDeterminationDefinitionRegistry registry,
            CanonicalOperationResolver canonicalOperationResolver,
            SchemaReferenceResolver schemaReferenceResolver,
            OpenApiDocumentService openApiDocumentService
    ) {
        return new ReactiveDeterminationMetadataCompiler(
                registry,
                canonicalOperationResolver,
                schemaReferenceResolver,
                openApiDocumentService
        );
    }

    @Bean
    @ConditionalOnMissingBean
    public ResourceStructuralCapabilityResolver resourceStructuralCapabilityResolver(
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver,
            ApplicationContext applicationContext
    ) {
        RequestMappingHandlerMapping requestMappingHandlerMapping = handlerMappingResolver.resolveOptional();
        if (requestMappingHandlerMapping == null) {
            return new org.praxisplatform.uischema.capability.NoOpResourceStructuralCapabilityResolver();
        }
        return new AnnotationDrivenResourceStructuralCapabilityResolver(
                requestMappingHandlerMapping,
                applicationContext
        );
    }

    @Bean
    @ConditionalOnMissingBean
    public CanonicalCapabilityResolver canonicalCapabilityResolver(
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver,
            OpenApiDocumentService openApiDocumentService,
            ResourceStructuralCapabilityResolver resourceStructuralCapabilityResolver
    ) {
        RequestMappingHandlerMapping handlerMapping = handlerMappingResolver.resolveOptional();
        if (handlerMapping != null) {
            return new MvcCanonicalCapabilityResolver(
                    handlerMapping,
                    openApiDocumentService,
                    resourceStructuralCapabilityResolver
            );
        }
        return new OpenApiCanonicalCapabilityResolver(
                openApiDocumentService,
                resourceStructuralCapabilityResolver
        );
    }

    @Bean
    @ConditionalOnMissingBean
    public org.praxisplatform.uischema.capability.DefaultResourceAvailabilityService defaultResourceAvailabilityService() {
        return org.praxisplatform.uischema.capability.DefaultResourceAvailabilityService.INSTANCE;
    }

    @Bean
    @ConditionalOnMissingBean(name = "contextualSurfaceAvailabilityRule")
    @Order(100)
    public SurfaceAvailabilityRule contextualSurfaceAvailabilityRule(
            org.praxisplatform.uischema.capability.DefaultResourceAvailabilityService defaultResourceAvailabilityService
    ) {
        return new ContextualSurfaceAvailabilityRule(defaultResourceAvailabilityService);
    }

    @Bean
    @ConditionalOnMissingBean(name = "requiredAuthoritiesSurfaceAvailabilityRule")
    @Order(0)
    public SurfaceAvailabilityRule requiredAuthoritiesSurfaceAvailabilityRule() {
        return new RequiredAuthoritiesSurfaceAvailabilityRule();
    }

    @Bean
    @ConditionalOnMissingBean(name = "allowedStatesSurfaceAvailabilityRule")
    @Order(200)
    public SurfaceAvailabilityRule allowedStatesSurfaceAvailabilityRule() {
        return new AllowedStatesSurfaceAvailabilityRule();
    }

    @Bean
    @ConditionalOnMissingBean
    public SurfaceAvailabilityEvaluator surfaceAvailabilityEvaluator(List<SurfaceAvailabilityRule> surfaceAvailabilityRules) {
        return new DefaultSurfaceAvailabilityEvaluator(surfaceAvailabilityRules);
    }

    @Bean
    @ConditionalOnMissingBean
    public ResourceStateSnapshotProvider resourceStateSnapshotProvider(
            ObjectProvider<BaseResourceQueryService<?, ?, ?>> services) {
        return new org.praxisplatform.uischema.capability.ResourceServiceDelegatingStateSnapshotProvider(services);
    }

    @Bean
    @ConditionalOnBean(org.praxisplatform.uischema.capability.ResourceOperationAvailabilityRule.class)
    @ConditionalOnMissingBean(ResourceOperationAvailabilityProvider.class)
    public org.praxisplatform.uischema.capability.CompositeResourceOperationAvailabilityEvaluator compositeResourceOperationAvailabilityEvaluator(
            ObjectProvider<org.praxisplatform.uischema.capability.ResourceOperationAvailabilityRule> rulesProvider
    ) {
        return new org.praxisplatform.uischema.capability.CompositeResourceOperationAvailabilityEvaluator(
                rulesProvider.orderedStream().toList()
        );
    }

    @Bean
    @ConditionalOnMissingBean(ResourceOperationAvailabilityProvider.class)
    public ResourceOperationAvailabilityProvider resourceOperationAvailabilityProvider(
            ObjectProvider<org.praxisplatform.uischema.capability.ResourceOperationAvailabilityRule> rulesProvider
    ) {
        List<org.praxisplatform.uischema.capability.ResourceOperationAvailabilityRule> rules =
                rulesProvider.orderedStream().toList();
        return rules.isEmpty()
                ? new NoOpResourceOperationAvailabilityProvider()
                : new org.praxisplatform.uischema.capability.CompositeResourceOperationAvailabilityEvaluator(rules);
    }

    @Bean
    @ConditionalOnMissingBean
    public SurfaceAvailabilityContextResolver surfaceAvailabilityContextResolver(
            ResourceStateSnapshotProvider resourceStateSnapshotProvider
    ) {
        return new DefaultSurfaceAvailabilityContextResolver(resourceStateSnapshotProvider);
    }

    @Bean
    @Conditional(OnResolvableRequestMappingHandlerMappingCondition.class)
    @ConditionalOnMissingBean
    public SurfaceDefinitionRegistry surfaceDefinitionRegistry(
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver,
            ApplicationContext applicationContext,
            CanonicalOperationResolver canonicalOperationResolver,
            SchemaReferenceResolver schemaReferenceResolver,
            @Value("${praxis.metadata.validation.surface-workflow-conflict:WARN}") AnnotationConflictMode conflictMode
    ) {
        return new AnnotationDrivenSurfaceDefinitionRegistry(
                handlerMappingResolver.resolveRequired(),
                applicationContext,
                canonicalOperationResolver,
                schemaReferenceResolver,
                conflictMode
        );
    }

    @Bean
    @ConditionalOnBean(SurfaceDefinitionRegistry.class)
    @ConditionalOnMissingBean
    public SurfaceCatalogService surfaceCatalogService(
            SurfaceDefinitionRegistry surfaceDefinitionRegistry,
            SurfaceAvailabilityEvaluator surfaceAvailabilityEvaluator,
            SurfaceAvailabilityContextResolver surfaceAvailabilityContextResolver,
            CanonicalCapabilityResolver canonicalCapabilityResolver,
            OpenApiDocumentService openApiDocumentService
    ) {
        return new SurfaceCatalogService(
                surfaceDefinitionRegistry,
                surfaceAvailabilityEvaluator,
                surfaceAvailabilityContextResolver,
                canonicalCapabilityResolver,
                openApiDocumentService
        );
    }

    @Bean
    @ConditionalOnMissingBean(name = "contextualActionAvailabilityRule")
    @Order(0)
    public ActionAvailabilityRule contextualActionAvailabilityRule(
            org.praxisplatform.uischema.capability.DefaultResourceAvailabilityService defaultResourceAvailabilityService
    ) {
        return new ContextualActionAvailabilityRule(defaultResourceAvailabilityService);
    }

    @Bean
    @ConditionalOnMissingBean(name = "requiredAuthoritiesActionAvailabilityRule")
    @Order(100)
    public ActionAvailabilityRule requiredAuthoritiesActionAvailabilityRule() {
        return new RequiredAuthoritiesActionAvailabilityRule();
    }

    @Bean
    @ConditionalOnMissingBean(name = "allowedStatesActionAvailabilityRule")
    @Order(200)
    public ActionAvailabilityRule allowedStatesActionAvailabilityRule() {
        return new AllowedStatesActionAvailabilityRule();
    }

    @Bean
    @ConditionalOnMissingBean
    public ActionAvailabilityEvaluator actionAvailabilityEvaluator(List<ActionAvailabilityRule> actionAvailabilityRules) {
        return new DefaultActionAvailabilityEvaluator(actionAvailabilityRules);
    }

    @Bean
    @ConditionalOnMissingBean
    public ActionAvailabilityContextResolver actionAvailabilityContextResolver(
            ResourceStateSnapshotProvider resourceStateSnapshotProvider
    ) {
        return new DefaultActionAvailabilityContextResolver(resourceStateSnapshotProvider);
    }

    @Bean
    @Conditional(OnResolvableRequestMappingHandlerMappingCondition.class)
    @ConditionalOnMissingBean
    public ActionDefinitionRegistry actionDefinitionRegistry(
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver,
            ApplicationContext applicationContext,
            CanonicalOperationResolver canonicalOperationResolver,
            SchemaReferenceResolver schemaReferenceResolver,
            @Value("${praxis.metadata.validation.surface-workflow-conflict:WARN}") AnnotationConflictMode conflictMode,
            @Value("${praxis.metadata.validation.workflow-action-shape:WARN}") AnnotationConflictMode workflowActionShapeMode
    ) {
        return new AnnotationDrivenActionDefinitionRegistry(
                handlerMappingResolver.resolveRequired(),
                applicationContext,
                canonicalOperationResolver,
                schemaReferenceResolver,
                conflictMode,
                workflowActionShapeMode
        );
    }

    @Bean
    @ConditionalOnBean(ActionDefinitionRegistry.class)
    @ConditionalOnMissingBean
    public ActionCatalogService actionCatalogService(
            ActionDefinitionRegistry actionDefinitionRegistry,
            ActionAvailabilityEvaluator actionAvailabilityEvaluator,
            ActionAvailabilityContextResolver actionAvailabilityContextResolver,
            ObjectProvider<org.praxisplatform.uischema.bulk.BulkOperationLifecycle> bulkLifecycle,
            ObjectProvider<org.praxisplatform.uischema.bulk.BulkCapabilityContractProvider> bulkContractProvider,
            CanonicalCapabilityResolver canonicalCapabilityResolver,
            OpenApiDocumentService openApiDocumentService,
            ResourceOperationAvailabilityProvider resourceOperationAvailabilityProvider,
            ResourceStateSnapshotProvider resourceStateSnapshotProvider,
            ObjectProvider<SurfaceCatalogService> surfaceCatalogServiceProvider
    ) {
        // Ordinary custom action registries do not require MVC/surfaces. Only compose the
        // duplicate-draft policy when its surface baseline collaborator is present.
        SurfaceCatalogService surfaceCatalogService = surfaceCatalogServiceProvider.getIfAvailable();
        return new ActionCatalogService(
                actionDefinitionRegistry,
                actionAvailabilityEvaluator,
                actionAvailabilityContextResolver,
                (definitions, consumer) -> {
                    var contractProvider = bulkContractProvider.getIfAvailable();
                    if (contractProvider != null) {
                        var contracts = contractProvider.actionContracts(definitions);
                        return consumer.apply(contracts == null ? java.util.Map.of() : contracts);
                    }
                    var lifecycle = bulkLifecycle.getIfAvailable();
                    return lifecycle == null ? consumer.apply(java.util.Map.of())
                            : lifecycle.projectReadyActions(definitions, consumer);
                },
                surfaceCatalogService == null ? null
                        : new org.praxisplatform.uischema.capability.ResourceOperationAvailabilityEvaluator(
                        canonicalCapabilityResolver, openApiDocumentService,
                        resourceOperationAvailabilityProvider, resourceStateSnapshotProvider, surfaceCatalogService)
        );
    }

    @Bean
    @Conditional(OnResolvableRequestMappingHandlerMappingCondition.class)
    @ConditionalOnMissingBean(org.praxisplatform.uischema.schema.ApiResourceIdentityResolver.class)
    public org.praxisplatform.uischema.schema.ApiResourceIdentityResolver apiResourceIdentityResolver(
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver) {
        return new org.praxisplatform.uischema.schema.ApiResourceIdentityResolver(
                handlerMappingResolver.resolveRequired());
    }

    @Bean
    @Conditional(OnResolvableRequestMappingHandlerMappingCondition.class)
    @ConditionalOnMissingBean(org.praxisplatform.uischema.schema.ResourceSortabilitySchemaEnricher.class)
    public org.praxisplatform.uischema.schema.ResourceSortabilitySchemaEnricher resourceSortabilitySchemaEnricher(
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver,
            ApplicationContext applicationContext) {
        return new org.praxisplatform.uischema.schema.ResourceSortabilitySchemaEnricher(
                handlerMappingResolver.resolveRequired(), applicationContext);
    }

    @Bean
    @Conditional(OnResolvableRequestMappingHandlerMappingCondition.class)
    @ConditionalOnMissingBean(org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeResolver.class)
    public org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeResolver verifiedAnalyticalRecipeResolver(
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver,
            ObjectProvider<ObjectMapper> objectMapperProvider,
            ApplicationContext applicationContext,
            ObjectProvider<java.util.List<org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeProvider>> recipeProviders) {
        return new org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeResolver(
                handlerMappingResolver.resolveRequired(),
                objectMapperProvider.getIfUnique(),
                applicationContext,
                recipeProviders.getIfAvailable(java.util.List::of)
        );
    }

    @Bean
    @Conditional(OnResolvableRequestMappingHandlerMappingCondition.class)
    @ConditionalOnMissingBean(org.praxisplatform.uischema.schema.ApiResourceQuickFilterResolver.class)
    public org.praxisplatform.uischema.schema.ApiResourceQuickFilterResolver apiResourceQuickFilterResolver(
            PraxisRequestMappingHandlerMappingResolver handlerMappingResolver,
            ObjectProvider<ObjectMapper> objectMapperProvider,
            ApplicationContext applicationContext) {
        return new org.praxisplatform.uischema.schema.ApiResourceQuickFilterResolver(
                handlerMappingResolver.resolveRequired(),
                objectMapperProvider.getIfUnique(),
                applicationContext
        );
    }

    @Bean
    @ConditionalOnMissingBean(ResourceTenantContextResolver.class)
    public ResourceTenantContextResolver resourceTenantContextResolver() {
        return new RequestHeaderResourceTenantContextResolver();
    }

    @Bean
    @ConditionalOnMissingBean(CustomFieldDefinitionProvider.class)
    public CustomFieldDefinitionProvider customFieldDefinitionProvider() {
        return new NoOpCustomFieldDefinitionProvider();
    }

    @Bean
    @ConditionalOnMissingBean
    public CustomFieldValidator customFieldValidator(CustomFieldDefinitionProvider definitions) {
        return new CustomFieldValidator(definitions);
    }

    @Bean
    @ConditionalOnMissingBean
    public CustomFieldSchemaEnricher customFieldSchemaEnricher(CustomFieldDefinitionProvider definitions, ObjectMapper mapper) {
        return new CustomFieldSchemaEnricher(definitions, mapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public org.praxisplatform.uischema.schema.DateRangeShortcutSchemaEnricher dateRangeShortcutSchemaEnricher(
            ObjectProvider<org.praxisplatform.uischema.schema.DateRangeShortcutProvider> providers,
            ObjectProvider<Clock> clockProvider,
            ObjectMapper mapper
    ) {
        return new org.praxisplatform.uischema.schema.DateRangeShortcutSchemaEnricher(
                providers.orderedStream().toList(),
                clockProvider.getIfUnique(Clock::systemUTC),
                mapper
        );
    }

    @Bean
    @ConditionalOnMissingBean(ResourceFactCatalogProvider.class)
    public ResourceFactCatalogProvider resourceFactCatalogProvider(org.springframework.beans.factory.ListableBeanFactory beanFactory) {
        return new AnnotationResourceFactCatalogProvider(beanFactory);
    }

    @Bean
    @ConditionalOnMissingBean(DomainRuleSetCatalogProvider.class)
    public DomainRuleSetCatalogProvider domainRuleSetCatalogProvider(
            ObjectProvider<DomainRuleSetDescriptor> ruleSetDescriptors,
            ObjectProvider<org.praxisplatform.uischema.domain.DomainRuleSetDescriptorContributor> descriptorContributors,
            ObjectProvider<RuleSetDefinition> ruleSetDefinitions,
            ObjectProvider<org.praxisplatform.rules.violation.RuleErrorCatalog> ruleErrorCatalog
    ) {
        java.util.List<DomainRuleSetDescriptor> allDescriptors = new java.util.ArrayList<>(
                ruleSetDescriptors.orderedStream().toList());
        descriptorContributors.orderedStream()
                .map(org.praxisplatform.uischema.domain.DomainRuleSetDescriptorContributor::getDomainRuleSetDescriptors)
                .filter(java.util.Objects::nonNull)
                .forEach(allDescriptors::addAll);
        java.util.List<org.praxisplatform.rules.violation.RuleErrorCatalog> catalogs =
                ruleErrorCatalog.orderedStream().toList();
        return DomainRuleSetCatalogProvider.of(
                allDescriptors,
                ruleSetDefinitions.orderedStream().toList(),
                catalogs.isEmpty() ? null : org.praxisplatform.rules.violation.RuleErrorCatalog.merge(catalogs)
        );
    }

    @Bean
    @ConditionalOnBean(org.praxisplatform.uischema.schema.ApiResourceIdentityResolver.class)
    @ConditionalOnMissingBean
    public org.praxisplatform.uischema.domain.ReactiveDeterminationCatalogSource reactiveDeterminationCatalogSource(
            ReactiveDeterminationDefinitionRegistry registry, ReactiveDeterminationMetadataCompiler compiler,
            CanonicalOperationResolver operations, OpenApiDocumentService documents,
            org.praxisplatform.uischema.schema.ApiResourceIdentityResolver identities, SchemaReferenceResolver schemas,
            CanonicalCapabilityResolver capabilities, ObjectMapper mapper,
            ObjectProvider<org.praxisplatform.uischema.customfields.CustomFieldSchemaEnricher> customFieldSchemaEnricherProvider,
            ObjectProvider<org.praxisplatform.uischema.customfields.ResourceTenantContextResolver> tenantContextResolverProvider) {
        return new org.praxisplatform.uischema.domain.ReactiveDeterminationCatalogSource(
                registry, compiler, operations, documents, identities, schemas, capabilities, mapper,
                customFieldSchemaEnricherProvider.getIfAvailable(),
                tenantContextResolverProvider.getIfAvailable());
    }

    @Bean
    @ConditionalOnBean({ActionDefinitionRegistry.class, SurfaceDefinitionRegistry.class,
            org.praxisplatform.uischema.domain.ReactiveDeterminationCatalogSource.class})
    @ConditionalOnMissingBean
    public SemanticDomainCatalogService semanticDomainCatalogService(
            ActionDefinitionRegistry actionDefinitionRegistry,
            SurfaceDefinitionRegistry surfaceDefinitionRegistry,
            OptionSourceRegistry optionSourceRegistry,
            OpenApiDocumentService openApiDocumentService,
            CanonicalCapabilityResolver canonicalCapabilityResolver,
            @Value("${spring.application.name:praxis-service}") String serviceKey,
            @Value("${praxis.metadata.domain.service-name:${spring.application.name:praxis-service}}") String serviceName,
            @Value("${praxis.metadata.domain.service-version:}") String serviceVersion,
            CustomFieldDefinitionProvider customFieldDefinitions,
            ResourceFactCatalogProvider resourceFacts,
            ResourceTenantContextResolver tenantResolver,
            DomainRuleSetCatalogProvider domainRuleSetCatalogProvider,
            org.praxisplatform.uischema.domain.ReactiveDeterminationCatalogSource determinationCatalogSource,
            ObjectProvider<org.praxisplatform.uischema.schema.ApiResourceQuickFilterResolver> quickFilterResolverProvider,
            ObjectProvider<org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeResolver> verifiedAnalyticalRecipeResolverProvider,
            ObjectProvider<org.praxisplatform.uischema.controller.docs.OpenApiDocsSupport> openApiDocsSupportProvider,
            ObjectProvider<org.praxisplatform.uischema.schema.ApiResourceIdentityResolver> apiResourceIdentityResolverProvider,
            @Value("${praxis.openapi.application-group.enabled:true}") boolean applicationGroupEnabled,
            @Value("${praxis.domain-catalog.cache.max-entries:512}") int maxCatalogCacheEntries
    ) {
        SemanticDomainCatalogService service = new SemanticDomainCatalogService(
                actionDefinitionRegistry,
                surfaceDefinitionRegistry,
                optionSourceRegistry,
                openApiDocumentService,
                canonicalCapabilityResolver,
                Clock.systemUTC(),
                serviceKey,
                serviceName,
                serviceVersion,
                customFieldDefinitions,
                resourceFacts,
                tenantResolver,
                domainRuleSetCatalogProvider,
                determinationCatalogSource,
                quickFilterResolverProvider.getIfAvailable(),
                verifiedAnalyticalRecipeResolverProvider.getIfAvailable()
        );
        service.setMaxCatalogCacheEntries(maxCatalogCacheEntries);
        service.setApiResourceIdentityResolver(apiResourceIdentityResolverProvider.getIfAvailable());
        org.praxisplatform.uischema.controller.docs.OpenApiDocsSupport docsSupport =
                openApiDocsSupportProvider.getIfAvailable();
        service.setApplicationGroupAvailableSupplier(docsSupport != null
                ? docsSupport::isApplicationGroupAvailable
                : () -> applicationGroupEnabled);
        return service;
    }

    @Bean
    @ConditionalOnBean({SurfaceCatalogService.class, ActionCatalogService.class})
    @ConditionalOnMissingBean
    public CapabilityService capabilityService(
            CanonicalCapabilityResolver canonicalCapabilityResolver,
            SurfaceCatalogService surfaceCatalogService,
            ActionCatalogService actionCatalogService,
            OpenApiDocumentService openApiDocumentService,
            ResourceOperationAvailabilityProvider resourceOperationAvailabilityProvider,
            ResourceStateSnapshotProvider resourceStateSnapshotProvider,
            ResourceStructuralCapabilityResolver resourceStructuralCapabilityResolver,
            ObjectProvider<org.praxisplatform.uischema.bulk.BulkOperationLifecycle> bulkLifecycle,
            ObjectProvider<org.praxisplatform.uischema.bulk.BulkCapabilityContractProvider> bulkContractProvider,
            ObjectProvider<org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeAuthorizationFilter> verifiedRecipeAuthzFilter
    ) {
        return new DefaultCapabilityService(
                canonicalCapabilityResolver,
                surfaceCatalogService,
                actionCatalogService,
                openApiDocumentService,
                resourceOperationAvailabilityProvider,
                resourceStateSnapshotProvider,
                resourceStructuralCapabilityResolver,
                bulkLifecycle::getIfAvailable,
                bulkContractProvider::getIfAvailable,
                verifiedRecipeAuthzFilter::getIfAvailable
        );
    }

    /**
     * Publica o servico canonico de projecao in-process para {@code /schemas/filtered}, utilizavel
     * tanto pelo {@link ApiDocsController} quanto por threads assincronas sem {@code RequestContextHolder}.
     */
    @Bean
    @ConditionalOnMissingBean
    public FilteredSchemaProjectionService filteredSchemaProjectionService(
            ObjectMapper objectMapper,
            OpenApiDocsSupport openApiDocsSupport,
            OpenApiDocumentService openApiDocumentService,
            CanonicalOperationResolver canonicalOperationResolver,
            SchemaReferenceResolver schemaReferenceResolver,
            CanonicalCapabilityResolver canonicalCapabilityResolver,
            ObjectProvider<OptionSourceRegistry> optionSourceRegistryProvider,
            ObjectProvider<ReactiveDeterminationMetadataCompiler> reactiveDeterminationMetadataCompilerProvider,
            ObjectProvider<CustomFieldSchemaEnricher> customFieldSchemaEnricherProvider,
            ObjectProvider<ResourceTenantContextResolver> resourceTenantContextResolverProvider,
            ObjectProvider<org.praxisplatform.uischema.schema.ApiResourceIdentityResolver> apiResourceIdentityResolverProvider,
            ObjectProvider<org.praxisplatform.uischema.schema.ApiResourceQuickFilterResolver> apiResourceQuickFilterResolverProvider,
            ObjectProvider<org.praxisplatform.uischema.schema.DateRangeShortcutSchemaEnricher> dateRangeShortcutSchemaEnricherProvider,
            ObjectProvider<org.praxisplatform.uischema.schema.ResourceSortabilitySchemaEnricher> resourceSortabilitySchemaEnricherProvider,
            ObjectProvider<org.praxisplatform.uischema.schema.FilteredSchemaAuthorizationEnricher> filteredSchemaAuthorizationEnricherProvider
    ) {
        return new FilteredSchemaProjectionService(
                objectMapper,
                openApiDocsSupport,
                openApiDocumentService,
                canonicalOperationResolver,
                schemaReferenceResolver,
                canonicalCapabilityResolver,
                optionSourceRegistryProvider,
                reactiveDeterminationMetadataCompilerProvider.getIfAvailable(),
                customFieldSchemaEnricherProvider.getIfAvailable(),
                resourceTenantContextResolverProvider.getIfAvailable(),
                apiResourceIdentityResolverProvider.getIfAvailable(),
                apiResourceQuickFilterResolverProvider.getIfAvailable(),
                dateRangeShortcutSchemaEnricherProvider.getIfAvailable(),
                resourceSortabilitySchemaEnricherProvider.getIfAvailable(),
                filteredSchemaAuthorizationEnricherProvider.getIfAvailable()
        );
    }

    /**
     * Publica o {@link ApiDocsController} com as dependencias canonicas ja resolvidas.
     *
     * <p>
     * O controller continua registrado por auto-configuracao, mas a semantica pesada de grupo,
     * documento e schema agora vive em servicos dedicados. Como este bean nao usa
     * {@code @ConditionalOnMissingBean}, substituir a superficie HTTP exige excluir ou substituir
     * explicitamente esta auto-configuracao.
     * </p>
     */
    @Bean
    public ApiDocsController apiDocsController() {
        return new ApiDocsController();
    }

    @Bean
    @ConditionalOnBean(SurfaceCatalogService.class)
    @ConditionalOnMissingBean
    public SurfaceCatalogController surfaceCatalogController(SurfaceCatalogService surfaceCatalogService) {
        return new SurfaceCatalogController(surfaceCatalogService);
    }

    @Bean
    @ConditionalOnBean(ActionCatalogService.class)
    @ConditionalOnMissingBean
    public ActionCatalogController actionCatalogController(ActionCatalogService actionCatalogService) {
        return new ActionCatalogController(actionCatalogService);
    }

    @Bean
    @ConditionalOnBean(SemanticDomainCatalogService.class)
    @ConditionalOnMissingBean
    public SemanticDomainCatalogController semanticDomainCatalogController(
            SemanticDomainCatalogService semanticDomainCatalogService
    ) {
        return new SemanticDomainCatalogController(semanticDomainCatalogService);
    }

    @Bean
    @ConditionalOnMissingBean
    public org.praxisplatform.uischema.service.base.ScopedBatchReferenceHydrator scopedBatchReferenceHydrator(
            ObjectProvider<org.praxisplatform.uischema.service.base.AbstractBaseQueryResourceService<?, ?, ?, ?>> queryServices
    ) {
        return new org.praxisplatform.uischema.service.base.ScopedBatchReferenceHydrator(
                resourceKey -> queryServices.orderedStream()
                        .filter(svc -> resourceKey.equals(svc.getResourceKey()))
                        .findFirst());
    }

    @Bean
    @ConditionalOnMissingBean(org.praxisplatform.uischema.authoring.DtoMetadataFactCatalogEnricher.class)
    public org.praxisplatform.uischema.authoring.DtoMetadataFactCatalogEnricher dtoMetadataFactCatalogEnricher() {
        return new org.praxisplatform.uischema.authoring.DtoMetadataFactCatalogEnricher();
    }

    @Bean
    @ConditionalOnMissingBean(org.praxisplatform.uischema.capability.ResourceDecisionPointCatalogService.class)
    public org.praxisplatform.uischema.capability.ResourceDecisionPointCatalogService resourceDecisionPointCatalogService(
            org.praxisplatform.uischema.authoring.DtoMetadataFactCatalogEnricher dtoEnricher
    ) {
        return new org.praxisplatform.uischema.capability.ResourceDecisionPointCatalogService(dtoEnricher);
    }

    @Bean
    @ConditionalOnBean(org.praxisplatform.uischema.customfields.ResourceTenantContextResolver.class)
    @ConditionalOnMissingBean(org.praxisplatform.uischema.multitenancy.TenantRequestValidationInterceptor.class)
    public org.praxisplatform.uischema.multitenancy.TenantRequestValidationInterceptor tenantRequestValidationInterceptor(
            org.praxisplatform.uischema.customfields.ResourceTenantContextResolver tenantContextResolver,
            @Value("${praxis.multitenancy.realm-header:X-Tenant-Realm}") String realmHeader
    ) {
        return new org.praxisplatform.uischema.multitenancy.TenantRequestValidationInterceptor(
                tenantContextResolver, realmHeader);
    }

    @Bean
    @ConditionalOnBean(org.praxisplatform.uischema.customfields.ResourceTenantContextResolver.class)
    @ConditionalOnClass(org.springframework.web.servlet.config.annotation.WebMvcConfigurer.class)
    public org.springframework.web.servlet.config.annotation.WebMvcConfigurer praxisTenantValidationWebMvcConfigurer(
            ObjectProvider<org.praxisplatform.uischema.multitenancy.TenantRequestValidationInterceptor> interceptorProvider
    ) {
        return new org.springframework.web.servlet.config.annotation.WebMvcConfigurer() {
            @Override
            public void addInterceptors(
                    org.springframework.web.servlet.config.annotation.InterceptorRegistry registry
            ) {
                interceptorProvider.ifAvailable(registry::addInterceptor);
            }
        };
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({
            org.springframework.jdbc.core.JdbcTemplate.class,
            org.springframework.transaction.PlatformTransactionManager.class
    })
    @ConditionalOnProperty(name = "praxis.command.receipts.jdbc.enabled", havingValue = "true")
    static class JdbcCommandReceiptsConfiguration {

        @Bean
        @ConditionalOnBean({
                org.springframework.jdbc.core.JdbcTemplate.class,
                org.springframework.transaction.PlatformTransactionManager.class
        })
        @ConditionalOnMissingBean(org.praxisplatform.uischema.command.ResourceCommandIdempotencyStore.class)
        public org.praxisplatform.uischema.command.JdbcResourceCommandReceiptStore jdbcResourceCommandReceiptStore(
                org.springframework.jdbc.core.JdbcTemplate jdbcTemplate,
                org.springframework.transaction.PlatformTransactionManager transactionManager,
                ObjectMapper objectMapper,
                @Value("${praxis.command.receipts.jdbc.table:praxis_resource_command_receipts}") String table
        ) {
            return new org.praxisplatform.uischema.command.JdbcResourceCommandReceiptStore(
                    jdbcTemplate, transactionManager, objectMapper, table);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = {
            "org.springframework.security.web.context.SecurityContextRepository",
            "org.springframework.security.web.csrf.CsrfTokenRepository"
    })
    static class RealmScopedSecurityConfiguration {

        @Bean
        @ConditionalOnProperty(name = "praxis.multitenancy.realm-scoped-security.enabled", havingValue = "true")
        @ConditionalOnMissingBean(org.praxisplatform.uischema.multitenancy.RealmScopedSecurityContextRepository.class)
        public org.praxisplatform.uischema.multitenancy.RealmScopedSecurityContextRepository realmScopedSecurityContextRepository() {
            return new org.praxisplatform.uischema.multitenancy.RealmScopedSecurityContextRepository();
        }

        @Bean
        @ConditionalOnProperty(name = "praxis.multitenancy.realm-scoped-csrf.enabled", havingValue = "true")
        @ConditionalOnMissingBean(org.praxisplatform.uischema.multitenancy.RealmScopedCsrfTokenRepository.class)
        public org.praxisplatform.uischema.multitenancy.RealmScopedCsrfTokenRepository realmScopedCsrfTokenRepository(
                @Value("${praxis.multitenancy.realm-scoped-csrf.cookie-based:false}") boolean cookieBased
        ) {
            return new org.praxisplatform.uischema.multitenancy.RealmScopedCsrfTokenRepository(cookieBased);
        }
    }
}
