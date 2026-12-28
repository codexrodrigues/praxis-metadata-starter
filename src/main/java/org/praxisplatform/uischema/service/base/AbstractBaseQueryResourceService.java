package org.praxisplatform.uischema.service.base;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.Id;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Version;
import org.praxisplatform.uischema.capability.ResourceStateSnapshot;
import org.praxisplatform.uischema.exporting.*;
import org.springframework.core.ResolvableType;
import org.springframework.core.convert.support.DefaultConversionService;
import org.praxisplatform.uischema.concurrency.ResourceRepresentationResult;
import org.praxisplatform.uischema.dto.CursorPage;
import org.praxisplatform.uischema.dto.OptionDTO;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.filter.specification.GenericSpecification;
import org.praxisplatform.uischema.filter.specification.GenericSpecificationsBuilder;
import org.praxisplatform.uischema.id.CompositeIdSupport;
import org.praxisplatform.uischema.id.JpaCriteriaPathSupport;
import org.praxisplatform.uischema.mapper.base.OptionMapper;
import org.praxisplatform.uischema.mapper.base.ResourceMapper;
import org.praxisplatform.uischema.options.OptionSourceByIdsRequest;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.OptionSourceFilterRequest;
import org.praxisplatform.uischema.options.OptionSourceEligibility;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.options.UnknownOptionSourceException;
import org.praxisplatform.uischema.options.service.OptionSourceOperation;
import org.praxisplatform.uischema.options.service.OptionSourceQueryExecutor;
import org.praxisplatform.uischema.spi.PraxisContributorComposer;
import org.praxisplatform.uischema.repository.base.BaseCrudRepository;
import org.praxisplatform.uischema.rest.exceptionhandler.exception.InvalidSortParameterException;
import org.praxisplatform.uischema.service.base.annotation.DefaultSortColumn;
import org.praxisplatform.uischema.stats.StatsEligibility;
import org.praxisplatform.uischema.stats.StatsDimensionExtraction;
import org.praxisplatform.uischema.stats.StatsFieldDescriptor;
import org.praxisplatform.uischema.stats.StatsFieldRegistry;
import org.praxisplatform.uischema.stats.StatsProperties;
import org.praxisplatform.uischema.stats.StatsSupportConfig;
import org.praxisplatform.uischema.stats.StatsSupportMode;
import org.praxisplatform.uischema.util.OpenApiUiUtils;
import org.praxisplatform.uischema.stats.ComparisonPeriodMode;
import org.praxisplatform.uischema.stats.ComparisonPeriodResolver;
import org.praxisplatform.uischema.stats.StatsBucketOrder;
import org.praxisplatform.uischema.stats.StatsCapability;
import org.praxisplatform.uischema.stats.StatsMetric;
import org.praxisplatform.uischema.stats.dto.ComparisonBucket;
import org.praxisplatform.uischema.stats.dto.ComparisonMetricValue;
import org.praxisplatform.uischema.stats.dto.ComparisonPeriodRequest;
import org.praxisplatform.uischema.stats.dto.ComparisonStatsRequest;
import org.praxisplatform.uischema.stats.dto.ComparisonStatsResponse;
import org.praxisplatform.uischema.stats.dto.ComparisonPeriodWindow;
import org.praxisplatform.uischema.stats.dto.GroupByBucket;
import org.praxisplatform.uischema.stats.dto.ResolvedComparisonPeriod;
import org.praxisplatform.uischema.stats.dto.DistributionStatsRequest;
import org.praxisplatform.uischema.stats.dto.DistributionStatsResponse;
import org.praxisplatform.uischema.stats.dto.FlowStatsMode;
import org.praxisplatform.uischema.stats.dto.FlowStatsRequest;
import org.praxisplatform.uischema.stats.dto.FlowStatsResponse;
import org.praxisplatform.uischema.stats.dto.GroupByStatsRequest;
import org.praxisplatform.uischema.stats.dto.GroupByStatsResponse;
import org.praxisplatform.uischema.stats.dto.HierarchyStatsMode;
import org.praxisplatform.uischema.stats.dto.HierarchyStatsRequest;
import org.praxisplatform.uischema.stats.dto.HierarchyStatsResponse;
import org.praxisplatform.uischema.stats.dto.StatsMetricRequest;
import org.praxisplatform.uischema.stats.dto.TimeSeriesStatsRequest;
import org.praxisplatform.uischema.stats.dto.TimeSeriesStatsResponse;
import org.praxisplatform.uischema.stats.service.ResolvedStatsDimension;
import org.praxisplatform.uischema.stats.service.ResolvedStatsMetric;
import org.praxisplatform.uischema.stats.service.StatsDisclosureControlSupport;
import org.praxisplatform.intelligence.contracts.error.IntelligenceErrorCode;
import org.praxisplatform.intelligence.contracts.error.IntelligenceExecutionException;
import org.praxisplatform.intelligence.contracts.anomaly.AnomalyScanRequest;
import org.praxisplatform.intelligence.contracts.anomaly.AnomalyScanResponse;
import org.praxisplatform.intelligence.contracts.counterfactual.CounterfactualCandidate;
import org.praxisplatform.intelligence.contracts.counterfactual.CounterfactualFeasibilityStatus;
import org.praxisplatform.intelligence.contracts.counterfactual.CounterfactualLeverDelta;
import org.praxisplatform.intelligence.contracts.counterfactual.CounterfactualLeverSpec;
import org.praxisplatform.intelligence.contracts.counterfactual.CounterfactualRequest;
import org.praxisplatform.intelligence.contracts.counterfactual.CounterfactualResponse;
import org.praxisplatform.intelligence.contracts.inference.InferenceRequest;
import org.praxisplatform.intelligence.contracts.inference.InferenceResponse;
import org.praxisplatform.intelligence.contracts.jobs.IntelligenceJobReceipt;
import org.praxisplatform.intelligence.contracts.simulation.AnchorRevalidationStatus;
import org.praxisplatform.intelligence.contracts.simulation.AnchorScenarioPoint;
import org.praxisplatform.intelligence.contracts.simulation.SimulationModelPoint;
import org.praxisplatform.intelligence.contracts.simulation.StochasticSimulationRequest;
import org.praxisplatform.intelligence.contracts.simulation.StochasticSimulationResponse;
import org.praxisplatform.intelligence.contracts.spi.AnchorScenarioRevalidator;
import org.praxisplatform.intelligence.contracts.spi.CounterfactualRuleValidator;
import org.praxisplatform.intelligence.contracts.spi.CounterfactualRuleVerdict;
import org.praxisplatform.intelligence.contracts.spi.CounterfactualSearchOrchestrator;
import org.praxisplatform.intelligence.contracts.spi.ResourceIntelligenceExecutor;
import org.praxisplatform.intelligence.contracts.spi.StochasticRevalidationPolicy;
import org.praxisplatform.intelligence.contracts.spi.StochasticSimulationOrchestrator;
import org.praxisplatform.intelligence.contracts.spi.TabularFrameSource;
import org.praxisplatform.uischema.stats.dto.AnomalyScanStatsRequest;
import org.praxisplatform.uischema.stats.dto.CounterfactualStatsRequest;
import org.praxisplatform.uischema.stats.dto.InferenceStatsRequest;
import org.praxisplatform.uischema.stats.dto.StochasticSimulationStatsRequest;
import org.praxisplatform.uischema.stats.service.StatsQueryExecutor;
import org.praxisplatform.uischema.stats.service.jpa.JpaStatsTabularFrameSource;
import org.praxisplatform.uischema.action.ActionDefinition;
import org.praxisplatform.uischema.action.ActionDefinitionRegistry;
import org.praxisplatform.uischema.action.ActionScope;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.annotation.ResourceState;
import org.praxisplatform.uischema.capability.DefaultResourceAvailabilityService;
import org.praxisplatform.uischema.capability.ResourceStructuralCapabilities;
import org.praxisplatform.uischema.governance.AccessMode;
import org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.slf4j.MDC;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.ClassUtils;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.math.BigDecimal;
import java.time.Clock;

/**
 * Base query-only do novo core resource-oriented.
 *
 * <p>
 * Esta hierarquia concentra a superficie de leitura, options, option-sources e stats sem carregar
 * semantica de escrita. Recursos read-only nascem diretamente daqui; recursos mutantes sobem para
 * {@link AbstractBaseResourceService} apenas quando realmente precisam de create/update/delete.
 * </p>
 */
public abstract class AbstractBaseQueryResourceService<
        E,
        ResponseDTO,
        ID,
        FilterDTO extends GenericFilterDTO
> implements BaseResourceQueryService<ResponseDTO, ID, FilterDTO> {

    private record StatsSupportOverrideProfile(
            boolean overridesStatsSupportConfig,
            boolean overridesGroupBy,
            boolean overridesTimeSeries,
            boolean overridesDistribution,
            boolean overridesComparison,
            boolean overridesInference,
            boolean overridesAnomaly,
            boolean overridesSimulation,
            boolean overridesCounterfactual,
            boolean overridesHierarchy,
            boolean overridesFlow
    ) {}

    private static final ClassValue<StatsSupportOverrideProfile> STATS_SUPPORT_OVERRIDE_PROFILES =
            new ClassValue<>() {
                @Override
                protected StatsSupportOverrideProfile computeValue(Class<?> type) {
                    boolean overridesConfig = false;
                    boolean overridesGroupBy = false;
                    boolean overridesTimeSeries = false;
                    boolean overridesDistribution = false;
                    boolean overridesComparison = false;
                    boolean overridesInference = false;
                    boolean overridesAnomaly = false;
                    boolean overridesSimulation = false;
                    boolean overridesCounterfactual = false;
                    boolean overridesHierarchy = false;
                    boolean overridesFlow = false;
                    for (Class<?> current = type;
                            current != null
                                    && current != AbstractBaseQueryResourceService.class
                                    && current != Object.class;
                            current = current.getSuperclass()) {
                        if (isGeneratedProxyOrMockClass(current)) {
                            continue;
                        }
                        for (Method method : current.getDeclaredMethods()) {
                            if (method.isBridge() || method.isSynthetic() || method.getParameterCount() != 0) {
                                continue;
                            }
                            switch (method.getName()) {
                                case "getStatsSupportConfig" -> overridesConfig = true;
                                case "getGroupByStatsSupportMode" -> overridesGroupBy = true;
                                case "getTimeSeriesStatsSupportMode" -> overridesTimeSeries = true;
                                case "getDistributionStatsSupportMode" -> overridesDistribution = true;
                                case "getComparisonStatsSupportMode" -> overridesComparison = true;
                                case "getInferenceStatsSupportMode" -> overridesInference = true;
                                case "getAnomalyStatsSupportMode" -> overridesAnomaly = true;
                                case "getSimulationStatsSupportMode" -> overridesSimulation = true;
                                case "getCounterfactualStatsSupportMode" -> overridesCounterfactual = true;
                                case "getHierarchyStatsSupportMode" -> overridesHierarchy = true;
                                case "getFlowStatsSupportMode" -> overridesFlow = true;
                                default -> {
                                }
                            }
                        }
                    }
                    return new StatsSupportOverrideProfile(
                            overridesConfig,
                            overridesGroupBy,
                            overridesTimeSeries,
                            overridesDistribution,
                            overridesComparison,
                            overridesInference,
                            overridesAnomaly,
                            overridesSimulation,
                            overridesCounterfactual,
                            overridesHierarchy,
                            overridesFlow
                    );
                }
            };

    private record ActiveStatsSupportFrame(
            AbstractBaseQueryResourceService<?, ?, ?, ?> service,
            @Nullable StatsFieldRegistry registry
    ) {}

    private static final ThreadLocal<Deque<ActiveStatsSupportFrame>> ACTIVE_STATS_SUPPORT_FRAMES =
            ThreadLocal.withInitial(ArrayDeque::new);

    private StatsSupportOverrideProfile resolveStatsSupportOverrideProfile() {
        Class<?> targetClass = ClassUtils.getUserClass(AopUtils.getTargetClass(this));
        return STATS_SUPPORT_OVERRIDE_PROFILES.get(targetClass);
    }

    private boolean isCurrentlyResolvingStatsSupportForThis() {
        Deque<ActiveStatsSupportFrame> stack = ACTIVE_STATS_SUPPORT_FRAMES.get();
        for (ActiveStatsSupportFrame frame : stack) {
            if (frame.service() == this) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private StatsFieldRegistry activeRegistryForThis() {
        Deque<ActiveStatsSupportFrame> stack = ACTIVE_STATS_SUPPORT_FRAMES.get();
        for (ActiveStatsSupportFrame frame : stack) {
            if (frame.service() == this && frame.registry() != null) {
                return frame.registry();
            }
        }
        return null;
    }

    @Override
    public ResourceStructuralCapabilities getStructuralCapabilities() {
        StatsProperties properties = statsProperties != null ? statsProperties : StatsProperties.defaults();
        StatsFieldRegistry registry = resolveEffectiveStatsFieldRegistry();
        StatsSupportConfig statsConfig = resolveStatsSupportConfig(registry);
        boolean statsInfrastructure = properties.enabled() && statsQueryExecutor != null && statsEligibility != null;
        boolean groupBy = statsInfrastructure
                && statsConfig.groupBy() != StatsSupportMode.DISABLED
                && registry.descriptors().stream().anyMatch(StatsFieldDescriptor::groupByEligible);
        boolean timeSeries = statsInfrastructure
                && statsConfig.timeSeries() != StatsSupportMode.DISABLED
                && registry.descriptors().stream().anyMatch(StatsFieldDescriptor::timeSeriesEligible);
        boolean distribution = statsInfrastructure
                && statsConfig.distribution() != StatsSupportMode.DISABLED
                && registry.descriptors().stream().anyMatch(descriptor ->
                        descriptor.distributionTermsEligible() || descriptor.distributionHistogramEligible());
        boolean comparison = statsInfrastructure
                && statsConfig.comparison() != StatsSupportMode.DISABLED
                && groupBy
                && timeSeries
                && registry.descriptors().stream().anyMatch(descriptor ->
                        descriptor.timeSeriesEligible() && !descriptor.isTemporalInterval());
        boolean optionSources = optionSourceQueryExecutor != null
                && optionSourceEligibility != null
                && getOptionSourceRegistry().containsAny(getEntityClass());
        ResourceIntelligenceExecutor intelligenceExecutor = resolveResourceIntelligenceExecutor();
        StochasticSimulationOrchestrator simOrchestrator = resolveStochasticSimulationOrchestrator();
        CounterfactualSearchOrchestrator cfOrchestrator = resolveCounterfactualSearchOrchestrator();
        boolean intelligenceInfrastructure = properties.enabled()
                && statsEligibility != null
                && intelligenceExecutor != null;
        StatsSupportMode inferenceSupportMode = statsConfig.inference();
        StatsSupportMode anomalySupportMode = statsConfig.anomaly();
        StatsSupportMode simulationSupportMode = statsConfig.simulation();
        StatsSupportMode counterfactualSupportMode = statsConfig.counterfactual();
        boolean inference = intelligenceInfrastructure
                && inferenceSupportMode != StatsSupportMode.DISABLED
                && !registry.descriptors().isEmpty();
        boolean anomalies = intelligenceInfrastructure
                && anomalySupportMode != StatsSupportMode.DISABLED
                && !registry.descriptors().isEmpty();
        CounterfactualRuleValidator cfValidator = resolveCounterfactualRuleValidator();
        boolean simulation = properties.enabled()
                && simulationSupportMode != StatsSupportMode.DISABLED
                && (intelligenceExecutor != null || simOrchestrator != null);
        boolean counterfactual = properties.enabled()
                && counterfactualSupportMode != StatsSupportMode.DISABLED
                && ((cfOrchestrator != null && cfOrchestrator.isRuleValidatorReady(cfValidator))
                        || (intelligenceExecutor != null && cfValidator != null));
        long groupByEligibleCount = registry.descriptors().stream()
                .filter(StatsFieldDescriptor::groupByEligible)
                .count();
        boolean hierarchy = statsInfrastructure
                && statsConfig.hierarchy() != StatsSupportMode.DISABLED
                && groupByEligibleCount >= 2;
        boolean flow = statsInfrastructure
                && statsConfig.flow() != StatsSupportMode.DISABLED
                && groupByEligibleCount >= 2;
        boolean export = supportsCollectionExport();
        StatsSupportConfig effectiveCapabilityConfig = new StatsSupportConfig(
                groupBy ? StatsSupportMode.AUTO : StatsSupportMode.DISABLED,
                timeSeries ? StatsSupportMode.AUTO : StatsSupportMode.DISABLED,
                distribution ? StatsSupportMode.AUTO : StatsSupportMode.DISABLED,
                comparison ? StatsSupportMode.AUTO : StatsSupportMode.DISABLED,
                inference ? inferenceSupportMode : StatsSupportMode.DISABLED,
                anomalies ? anomalySupportMode : StatsSupportMode.DISABLED,
                simulation ? simulationSupportMode : StatsSupportMode.DISABLED,
                counterfactual ? counterfactualSupportMode : StatsSupportMode.DISABLED,
                hierarchy ? statsConfig.hierarchy() : StatsSupportMode.DISABLED,
                flow ? statsConfig.flow() : StatsSupportMode.DISABLED
        );
        boolean customFields = supportsCustomFields();
        return new ResourceStructuralCapabilities(
                true,
                optionSources,
                groupBy,
                timeSeries,
                distribution,
                comparison,
                inference,
                anomalies,
                simulation,
                counterfactual,
                hierarchy,
                flow,
                export,
                BaseResourceQueryService.super.getStructuralCapabilities().duplicateDraft(),
                supportsCursorPagination(),
                customFields,
                (statsInfrastructure || inference || anomalies || simulation || counterfactual)
                        ? StatsCapability.from(
                                registry,
                                effectiveCapabilityConfig,
                                properties.maxDimensions(),
                                properties.maxCells(),
                                properties.maxTimeSeriesWindowDays(),
                                properties.defaultMinBucketCount(),
                                properties.maxInMemorySampleRows()
                        )
                        : StatsCapability.empty(),
                getCollectionExportCapability().orElse(null)
        );
    }

    /**
     * Indica se o recurso declara suporte estrutural a {@code @CustomFields} na entidade ou no
     * {@code ResponseDTO}, alimentando {@code capabilities.customFields}.
     */
    protected boolean supportsCustomFields() {
        return org.praxisplatform.uischema.customfields.CustomFieldSupport.property(getEntityClass()).isPresent()
                || org.praxisplatform.uischema.customfields.CustomFieldSupport.property(getResponseType()).isPresent();
    }

    private StatsSupportConfig resolveStatsSupportConfig(@Nullable StatsFieldRegistry precomputedRegistry) {
        StatsSupportOverrideProfile profile = resolveStatsSupportOverrideProfile();
        if (profile.overridesStatsSupportConfig()) {
            Deque<ActiveStatsSupportFrame> stack = ACTIVE_STATS_SUPPORT_FRAMES.get();
            StatsFieldRegistry effectiveRegistry = precomputedRegistry != null
                    ? precomputedRegistry
                    : activeRegistryForThis();
            stack.push(new ActiveStatsSupportFrame(this, effectiveRegistry));
            try {
                StatsSupportConfig config = getStatsSupportConfig();
                return config != null ? config : StatsSupportConfig.disabled();
            } finally {
                stack.pop();
                if (stack.isEmpty()) {
                    ACTIVE_STATS_SUPPORT_FRAMES.remove();
                }
            }
        }
        return buildLegacyStatsSupportConfig(precomputedRegistry, profile);
    }

    private StatsSupportConfig buildLegacyStatsSupportConfig(@Nullable StatsFieldRegistry precomputedRegistry) {
        return buildLegacyStatsSupportConfig(precomputedRegistry, resolveStatsSupportOverrideProfile());
    }

    @SuppressWarnings("deprecation")
    private StatsSupportConfig buildLegacyStatsSupportConfig(
            @Nullable StatsFieldRegistry precomputedRegistry,
            StatsSupportOverrideProfile profile
    ) {
        boolean needsDefaultDescriptive = !profile.overridesGroupBy()
                || !profile.overridesTimeSeries()
                || !profile.overridesDistribution()
                || !profile.overridesComparison();
        StatsSupportMode defaultDescriptive = StatsSupportMode.DISABLED;
        if (needsDefaultDescriptive) {
            StatsFieldRegistry registry = precomputedRegistry != null
                    ? precomputedRegistry
                    : resolveEffectiveStatsFieldRegistry();
            defaultDescriptive = registry.descriptors().isEmpty()
                    ? StatsSupportMode.DISABLED
                    : StatsSupportMode.AUTO;
        }
        StatsSupportMode groupBy = profile.overridesGroupBy()
                ? nonNullMode(getGroupByStatsSupportMode(), StatsSupportMode.DISABLED)
                : defaultDescriptive;
        StatsSupportMode timeSeries = profile.overridesTimeSeries()
                ? nonNullMode(getTimeSeriesStatsSupportMode(), StatsSupportMode.DISABLED)
                : defaultDescriptive;
        StatsSupportMode distribution = profile.overridesDistribution()
                ? nonNullMode(getDistributionStatsSupportMode(), StatsSupportMode.DISABLED)
                : defaultDescriptive;
        StatsSupportMode comparison = profile.overridesComparison()
                ? nonNullMode(getComparisonStatsSupportMode(), StatsSupportMode.DISABLED)
                : defaultDescriptive;
        StatsSupportMode inference = profile.overridesInference()
                ? nonNullMode(getInferenceStatsSupportMode(), StatsSupportMode.DISABLED)
                : StatsSupportMode.DISABLED;
        StatsSupportMode anomaly = profile.overridesAnomaly()
                ? nonNullMode(getAnomalyStatsSupportMode(), StatsSupportMode.DISABLED)
                : StatsSupportMode.DISABLED;
        StatsSupportMode simulation = profile.overridesSimulation()
                ? nonNullMode(getSimulationStatsSupportMode(), StatsSupportMode.DISABLED)
                : StatsSupportMode.DISABLED;
        StatsSupportMode counterfactual = profile.overridesCounterfactual()
                ? nonNullMode(getCounterfactualStatsSupportMode(), StatsSupportMode.DISABLED)
                : StatsSupportMode.DISABLED;
        StatsSupportMode hierarchy = profile.overridesHierarchy()
                ? nonNullMode(getHierarchyStatsSupportMode(), StatsSupportMode.DISABLED)
                : StatsSupportMode.DISABLED;
        StatsSupportMode flow = profile.overridesFlow()
                ? nonNullMode(getFlowStatsSupportMode(), StatsSupportMode.DISABLED)
                : StatsSupportMode.DISABLED;
        return new StatsSupportConfig(
                groupBy,
                timeSeries,
                distribution,
                comparison,
                inference,
                anomaly,
                simulation,
                counterfactual,
                hierarchy,
                flow
        );
    }

    @SuppressWarnings("deprecation")
    private StatsSupportMode resolveSimulationSupportMode() {
        StatsSupportOverrideProfile profile = resolveStatsSupportOverrideProfile();
        if (profile.overridesStatsSupportConfig() && !isCurrentlyResolvingStatsSupportForThis()) {
            return resolveStatsSupportConfig(null).simulation();
        }
        return profile.overridesSimulation()
                ? nonNullMode(getSimulationStatsSupportMode(), StatsSupportMode.DISABLED)
                : StatsSupportMode.DISABLED;
    }

    @SuppressWarnings("deprecation")
    private StatsSupportMode resolveCounterfactualSupportMode() {
        StatsSupportOverrideProfile profile = resolveStatsSupportOverrideProfile();
        if (profile.overridesStatsSupportConfig() && !isCurrentlyResolvingStatsSupportForThis()) {
            return resolveStatsSupportConfig(null).counterfactual();
        }
        return profile.overridesCounterfactual()
                ? nonNullMode(getCounterfactualStatsSupportMode(), StatsSupportMode.DISABLED)
                : StatsSupportMode.DISABLED;
    }

    private static StatsSupportMode nonNullMode(@Nullable StatsSupportMode mode, StatsSupportMode fallback) {
        return mode != null ? mode : fallback;
    }

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired(required = false)
    private StatsQueryExecutor statsQueryExecutor;

    @Autowired(required = false)
    private StatsEligibility statsEligibility;

    @Autowired(required = false)
    private StatsProperties statsProperties;

    @Autowired(required = false)
    private Clock statsClock;

    @Autowired(required = false)
    private ObjectProvider<ResourceIntelligenceExecutor> resourceIntelligenceExecutorProvider;

    private volatile ResourceIntelligenceExecutor manualResourceIntelligenceExecutor;

    @Autowired(required = false)
    private ObjectProvider<StochasticSimulationOrchestrator> stochasticSimulationOrchestratorProvider;

    private volatile StochasticSimulationOrchestrator manualStochasticSimulationOrchestrator;

    @Autowired(required = false)
    private ObjectProvider<CounterfactualSearchOrchestrator> counterfactualSearchOrchestratorProvider;

    private volatile CounterfactualSearchOrchestrator manualCounterfactualSearchOrchestrator;

    @Autowired(required = false)
    private ObjectProvider<CounterfactualRuleValidator> counterfactualRuleValidatorProvider;

    private volatile CounterfactualRuleValidator manualCounterfactualRuleValidator;

    @Autowired(required = false)
    private ObjectProvider<PlatformTransactionManager> statsTransactionManagerProvider;

    private volatile PlatformTransactionManager manualStatsTransactionManager;

    @Autowired(required = false)
    private ObjectProvider<OptionSourceRegistry> optionSourceRegistryProvider;

    @Autowired(required = false)
    private OptionSourceQueryExecutor optionSourceQueryExecutor;

    @Autowired(required = false)
    private OptionSourceEligibility optionSourceEligibility;

    @Autowired(required = false)
    private CollectionExportExecutor collectionExportExecutor;

    @Autowired(required = false)
    private ObjectProvider<ScopedBatchReferenceHydrator> scopedBatchReferenceHydratorProvider;

    @Autowired(required = false)
    private ObjectProvider<ResourceReadFactsEnricher<?>> resourceReadFactsEnricherProvider;

    @Autowired(required = false)
    private org.springframework.beans.factory.config.ConfigurableListableBeanFactory readFactsBeanFactory;

    private volatile List<ResourceReadFactsEnricher<ResponseDTO>> manualReadFactsEnrichers = List.of();

    @Autowired(required = false)
    private ObjectProvider<ResourceGovernanceInterceptor> resourceGovernanceInterceptorProvider;

    private volatile List<ResourceGovernanceInterceptor> manualGovernanceInterceptors = List.of();

    @Autowired(required = false)
    private ObjectProvider<ActionDefinitionRegistry> actionDefinitionRegistryProvider;

    @Value("${praxis.export.include-table-hidden-by-default:true}")
    private boolean includeTableHiddenExportFieldsByDefault = true;

    private static final ClassValue<Optional<java.lang.reflect.AccessibleObject>> VERSION_ACCESSORS = new ClassValue<>() {
        @Override protected Optional<java.lang.reflect.AccessibleObject> computeValue(Class<?> type) {
            for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Method method : c.getDeclaredMethods()) {
                    if (method.isAnnotationPresent(Version.class) && method.getParameterCount() == 0) {
                        method.setAccessible(true);
                        return Optional.of(method);
                    }
                }
                for (Field field : c.getDeclaredFields()) {
                    if (field.isAnnotationPresent(Version.class)) {
                        field.setAccessible(true);
                        return Optional.of(field);
                    }
                }
            }
            return Optional.empty();
        }
    };

    private final BaseCrudRepository<E, ID> repository;
    private final GenericSpecificationsBuilder<E> specificationsBuilder;
    private final Class<E> entityClass;
    private final List<String> configuredIdentityPaths;
    private final boolean defaultCursorPagination;

    protected AbstractBaseQueryResourceService(
            BaseCrudRepository<E, ID> repository,
            GenericSpecificationsBuilder<E> specificationsBuilder,
            Class<E> entityClass
    ) {
        this(repository, specificationsBuilder, entityClass, false);
    }

    protected AbstractBaseQueryResourceService(BaseCrudRepository<E, ID> repository, Class<E> entityClass) {
        this(repository, new GenericSpecificationsBuilder<>(), entityClass);
    }

    protected AbstractBaseQueryResourceService(
            BaseCrudRepository<E, ID> repository,
            Class<E> entityClass,
            String... identityPaths
    ) {
        this(repository, new GenericSpecificationsBuilder<>(), entityClass, true, identityPaths);
    }

    protected AbstractBaseQueryResourceService(
            BaseCrudRepository<E, ID> repository,
            GenericSpecificationsBuilder<E> specificationsBuilder,
            Class<E> entityClass,
            String... identityPaths
    ) {
        this(repository, specificationsBuilder, entityClass, true, identityPaths);
    }

    private AbstractBaseQueryResourceService(
            BaseCrudRepository<E, ID> repository,
            GenericSpecificationsBuilder<E> specificationsBuilder,
            Class<E> entityClass,
            boolean cursorPaginationEnabled,
            String... identityPaths
    ) {
        this.repository = repository;
        this.specificationsBuilder = specificationsBuilder;
        this.entityClass = entityClass;
        List<String> normalizedPaths = identityPaths == null
                ? List.of()
                : Arrays.stream(identityPaths)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(path -> !path.isEmpty())
                .toList();
        this.configuredIdentityPaths = normalizedPaths.isEmpty() ? List.of() : List.copyOf(normalizedPaths);
        this.defaultCursorPagination = cursorPaginationEnabled && !this.configuredIdentityPaths.isEmpty();
        CompositeIdSupport.registerEntityCompositeIdTypes(entityClass);
    }

    public void setResourceGovernanceInterceptors(List<ResourceGovernanceInterceptor> interceptors) {
        if (interceptors == null || interceptors.isEmpty()) {
            this.manualGovernanceInterceptors = List.of();
            return;
        }
        List<ResourceGovernanceInterceptor> copy = new ArrayList<>();
        for (ResourceGovernanceInterceptor interceptor : interceptors) {
            if (interceptor != null) {
                copy.add(interceptor);
            }
        }
        AnnotationAwareOrderComparator.sort(copy);
        this.manualGovernanceInterceptors = List.copyOf(copy);
    }

    public void setResourceIntelligenceExecutor(ResourceIntelligenceExecutor resourceIntelligenceExecutor) {
        this.manualResourceIntelligenceExecutor = resourceIntelligenceExecutor;
    }

    protected final ResourceIntelligenceExecutor resolveResourceIntelligenceExecutor() {
        if (manualResourceIntelligenceExecutor != null) {
            return manualResourceIntelligenceExecutor;
        }
        return resourceIntelligenceExecutorProvider != null
                ? resourceIntelligenceExecutorProvider.getIfAvailable()
                : null;
    }

    public void setStochasticSimulationOrchestrator(StochasticSimulationOrchestrator orchestrator) {
        this.manualStochasticSimulationOrchestrator = orchestrator;
    }

    protected final StochasticSimulationOrchestrator resolveStochasticSimulationOrchestrator() {
        if (manualStochasticSimulationOrchestrator != null) {
            return manualStochasticSimulationOrchestrator;
        }
        return stochasticSimulationOrchestratorProvider != null
                ? stochasticSimulationOrchestratorProvider.getIfAvailable()
                : null;
    }

    public void setCounterfactualSearchOrchestrator(CounterfactualSearchOrchestrator orchestrator) {
        this.manualCounterfactualSearchOrchestrator = orchestrator;
    }

    protected final CounterfactualSearchOrchestrator resolveCounterfactualSearchOrchestrator() {
        if (manualCounterfactualSearchOrchestrator != null) {
            return manualCounterfactualSearchOrchestrator;
        }
        return counterfactualSearchOrchestratorProvider != null
                ? counterfactualSearchOrchestratorProvider.getIfAvailable()
                : null;
    }

    public void setCounterfactualRuleValidator(CounterfactualRuleValidator validator) {
        this.manualCounterfactualRuleValidator = validator;
    }

    protected CounterfactualRuleValidator resolveCounterfactualRuleValidator() {
        if (manualCounterfactualRuleValidator != null) {
            return manualCounterfactualRuleValidator;
        }
        return counterfactualRuleValidatorProvider != null
                ? counterfactualRuleValidatorProvider.getIfAvailable()
                : null;
    }

    public void setStatsTransactionManager(PlatformTransactionManager transactionManager) {
        this.manualStatsTransactionManager = transactionManager;
    }

    protected final TransactionTemplate resolveReadOnlyStatsTransactionTemplate() {
        PlatformTransactionManager txManager = manualStatsTransactionManager != null
                ? manualStatsTransactionManager
                : (statsTransactionManagerProvider != null ? statsTransactionManagerProvider.getIfAvailable() : null);
        if (txManager == null) {
            return null;
        }
        TransactionTemplate template = new TransactionTemplate(txManager);
        template.setReadOnly(true);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        return template;
    }

    public void setIncludeTableHiddenExportFieldsByDefault(boolean includeTableHiddenExportFieldsByDefault) {
        this.includeTableHiddenExportFieldsByDefault = includeTableHiddenExportFieldsByDefault;
    }

    protected final List<ResourceGovernanceInterceptor> getResourceGovernanceInterceptors() {
        List<ResourceGovernanceInterceptor> combined = new ArrayList<>();
        if (resourceGovernanceInterceptorProvider != null) {
            resourceGovernanceInterceptorProvider.orderedStream().forEach(combined::add);
        }
        if (!manualGovernanceInterceptors.isEmpty()) {
            for (ResourceGovernanceInterceptor manual : manualGovernanceInterceptors) {
                if (!combined.contains(manual)) {
                    combined.add(manual);
                }
            }
            AnnotationAwareOrderComparator.sort(combined);
        }
        return combined.isEmpty() ? List.of() : List.copyOf(combined);
    }

    @Override
    public boolean supportsCursorPagination() {
        return defaultCursorPagination;
    }

    private org.praxisplatform.uischema.customfields.CustomFieldDefinitionProvider customFieldDefinitions =
            new org.praxisplatform.uischema.customfields.NoOpCustomFieldDefinitionProvider();
    private org.praxisplatform.uischema.customfields.ResourceTenantContextResolver customFieldTenant = java.util.Optional::empty;

    private static final org.slf4j.Logger SORT_LOGGER =
            org.slf4j.LoggerFactory.getLogger(AbstractBaseQueryResourceService.class);

    @org.springframework.beans.factory.annotation.Value("${praxis.query.sort.invalid-policy:REJECT}")
    private CollectionInvalidSortPolicy collectionInvalidSortPolicy = CollectionInvalidSortPolicy.REJECT;

    @org.springframework.beans.factory.annotation.Value("${praxis.query.sort.max-orders:8}")
    private int maxSortOrders = 8;

    private volatile ResourceSortRegistry cachedSortRegistry;

    public void setCollectionInvalidSortPolicy(CollectionInvalidSortPolicy policy) {
        this.collectionInvalidSortPolicy = policy != null ? policy : CollectionInvalidSortPolicy.REJECT;
    }

    public void setMaxSortOrders(int maxSortOrders) {
        this.maxSortOrders = maxSortOrders;
    }

    @Autowired(required = false)
    public void configureCustomFieldFiltering(
            org.praxisplatform.uischema.customfields.CustomFieldDefinitionProvider definitions,
            org.praxisplatform.uischema.customfields.ResourceTenantContextResolver tenant) {
        this.customFieldDefinitions = java.util.Objects.requireNonNull(definitions);
        this.customFieldTenant = java.util.Objects.requireNonNull(tenant);
    }

    /** Stable semantic key; override when the service is not itself annotated. */
    protected String resolveResourceKey() {
        return org.praxisplatform.uischema.customfields.CustomFieldSupport.resourceKey(
                org.springframework.util.ClassUtils.getUserClass(this),
                org.praxisplatform.uischema.customfields.CustomFieldSupport.resourceKey(entityClass, entityClass.getSimpleName()));
    }

    protected abstract ResourceMapper<E, ResponseDTO, ?, ?, ID> getResourceMapper();

    public BaseCrudRepository<E, ID> getRepository() {
        return repository;
    }

    public GenericSpecificationsBuilder<E> getSpecificationsBuilder() {
        return specificationsBuilder;
    }

    public Class<E> getEntityClass() {
        return entityClass;
    }

    protected EntityManager getEntityManager() {
        return entityManager;
    }

    @Override
    public String getIdFieldName() {
        Class<?> current = entityClass;
        while (current != null && current != Object.class) {
            for (Field field : current.getDeclaredFields()) {
                if (field.isAnnotationPresent(Id.class) || field.isAnnotationPresent(EmbeddedId.class)) {
                    return field.getName();
                }
            }
            current = current.getSuperclass();
        }
        for (Method method : getAllMethods(entityClass)) {
            if (method.isAnnotationPresent(Id.class) || method.isAnnotationPresent(EmbeddedId.class))
                return java.beans.Introspector.decapitalize(method.getName().substring(3));
        }
        return "id";
    }

    @Override
    public Sort getDefaultSort() {
        record SortCandidate(String property, int priority, boolean ascending) {}
        Map<String, SortCandidate> byProperty = new LinkedHashMap<>();

        for (Field field : getAllFields(getEntityClass())) {
            DefaultSortColumn annotation = field.getAnnotation(DefaultSortColumn.class);
            if (annotation != null) {
                byProperty.putIfAbsent(field.getName(),
                        new SortCandidate(field.getName(), annotation.priority(), annotation.ascending()));
            }
        }

        Class<?> current = getEntityClass();
        while (current != null && current != Object.class && current != Record.class) {
            for (var method : current.getDeclaredMethods()) {
                DefaultSortColumn annotation = method.getAnnotation(DefaultSortColumn.class);
                if (annotation == null || Modifier.isStatic(method.getModifiers())
                        || method.isSynthetic() || method.isBridge()) {
                    continue;
                }
                String propName = resolveDefaultSortPropertyName(current, method);
                if (propName != null) {
                    byProperty.putIfAbsent(propName,
                            new SortCandidate(propName, annotation.priority(), annotation.ascending()));
                }
            }
            if (current.isRecord()) {
                for (var component : current.getRecordComponents()) {
                    DefaultSortColumn annotation = component.getAnnotation(DefaultSortColumn.class);
                    if (annotation != null) {
                        byProperty.putIfAbsent(component.getName(),
                                new SortCandidate(component.getName(), annotation.priority(), annotation.ascending()));
                    }
                }
            }
            current = current.getSuperclass();
        }

        if (byProperty.isEmpty()) {
            if (!configuredIdentityPaths.isEmpty()) {
                List<Sort.Order> identityOrders = configuredIdentityPaths.stream()
                        .map(Sort.Order::asc)
                        .toList();
                return JpaCriteriaPathSupport.expandCompositeSort(getEntityClass(), Sort.by(identityOrders));
            }
            return Sort.unsorted();
        }

        List<Sort.Order> orders = byProperty.values().stream()
                .sorted(Comparator.comparingInt(SortCandidate::priority))
                .map(candidate -> new Sort.Order(
                        candidate.ascending() ? Sort.Direction.ASC : Sort.Direction.DESC,
                        candidate.property()
                ))
                .toList();

        return JpaCriteriaPathSupport.expandCompositeSort(getEntityClass(), Sort.by(orders));
    }

    private static String resolveDefaultSortPropertyName(Class<?> owner, java.lang.reflect.Method method) {
        if (method.getParameterCount() != 0 || method.getReturnType() == void.class) {
            return null;
        }
        String name = method.getName();
        if (owner.isRecord()) {
            return name;
        }
        if (name.startsWith("get") && name.length() > 3) {
            return Character.toLowerCase(name.charAt(3)) + name.substring(4);
        }
        if (name.startsWith("is") && name.length() > 2
                && (method.getReturnType() == boolean.class || method.getReturnType() == Boolean.class)) {
            return Character.toLowerCase(name.charAt(2)) + name.substring(3);
        }
        return name;
    }

    @Override
    public Optional<String> getDatasetVersion() {
        return Optional.empty();
    }

    /**
     * Configuracao consolidada dos oito eixos estatisticos e analiticos do recurso.
     *
     * <p>Quando sobrescrito em uma subclasse, {@code getStatsSupportConfig()} passa a ter
     * precedencia sobre os getters individuais legados, evitando divergencias ("split-brain")
     * entre endpoints e descoberta de capabilities. Caso {@code getStatsSupportConfig()} retorne
     * {@code null}, todos os eixos falham fechados ({@link StatsSupportConfig#disabled()}).</p>
     */
    @Override
    public StatsSupportConfig getStatsSupportConfig() {
        return buildLegacyStatsSupportConfig(activeRegistryForThis());
    }

    /**
     * @deprecated Prefira sobrescrever {@link #getStatsSupportConfig()}. Quando
     * {@link #getStatsSupportConfig()} e sobrescrito em uma subclasse, este getter delega para o
     * eixo {@code groupBy} dessa configuracao estruturada.
     */
    @Deprecated(forRemoval = false)
    @Override
    public StatsSupportMode getGroupByStatsSupportMode() {
        StatsSupportOverrideProfile profile = resolveStatsSupportOverrideProfile();
        if (profile.overridesStatsSupportConfig() && !isCurrentlyResolvingStatsSupportForThis()) {
            return resolveStatsSupportConfig(null).groupBy();
        }
        StatsFieldRegistry registry = resolveLegacyStatsRegistryFallback();
        return registry.descriptors().isEmpty()
                ? StatsSupportMode.DISABLED : StatsSupportMode.AUTO;
    }

    /**
     * @deprecated Prefira sobrescrever {@link #getStatsSupportConfig()}. Quando sobrescrito, este
     * getter delega para o eixo {@code timeSeries} de {@link #getStatsSupportConfig()}.
     */
    @Deprecated(forRemoval = false)
    @Override
    public StatsSupportMode getTimeSeriesStatsSupportMode() {
        StatsSupportOverrideProfile profile = resolveStatsSupportOverrideProfile();
        if (profile.overridesStatsSupportConfig() && !isCurrentlyResolvingStatsSupportForThis()) {
            return resolveStatsSupportConfig(null).timeSeries();
        }
        StatsFieldRegistry registry = resolveLegacyStatsRegistryFallback();
        return registry.descriptors().isEmpty()
                ? StatsSupportMode.DISABLED : StatsSupportMode.AUTO;
    }

    /**
     * @deprecated Prefira sobrescrever {@link #getStatsSupportConfig()}. Quando sobrescrito, este
     * getter delega para o eixo {@code distribution} de {@link #getStatsSupportConfig()}.
     */
    @Deprecated(forRemoval = false)
    @Override
    public StatsSupportMode getDistributionStatsSupportMode() {
        StatsSupportOverrideProfile profile = resolveStatsSupportOverrideProfile();
        if (profile.overridesStatsSupportConfig() && !isCurrentlyResolvingStatsSupportForThis()) {
            return resolveStatsSupportConfig(null).distribution();
        }
        StatsFieldRegistry registry = resolveLegacyStatsRegistryFallback();
        return registry.descriptors().isEmpty()
                ? StatsSupportMode.DISABLED : StatsSupportMode.AUTO;
    }

    /**
     * @deprecated Prefira sobrescrever {@link #getStatsSupportConfig()}. Quando sobrescrito, este
     * getter delega para o eixo {@code inference} de {@link #getStatsSupportConfig()}.
     */
    @Deprecated(forRemoval = false)
    @Override
    public StatsSupportMode getInferenceStatsSupportMode() {
        StatsSupportOverrideProfile profile = resolveStatsSupportOverrideProfile();
        if (profile.overridesStatsSupportConfig() && !isCurrentlyResolvingStatsSupportForThis()) {
            return resolveStatsSupportConfig(null).inference();
        }
        return StatsSupportMode.DISABLED;
    }

    /**
     * @deprecated Prefira sobrescrever {@link #getStatsSupportConfig()}. Quando sobrescrito, este
     * getter delega para o eixo {@code anomaly} de {@link #getStatsSupportConfig()}.
     */
    @Deprecated(forRemoval = false)
    @Override
    public StatsSupportMode getAnomalyStatsSupportMode() {
        StatsSupportOverrideProfile profile = resolveStatsSupportOverrideProfile();
        if (profile.overridesStatsSupportConfig() && !isCurrentlyResolvingStatsSupportForThis()) {
            return resolveStatsSupportConfig(null).anomaly();
        }
        return StatsSupportMode.DISABLED;
    }

    /**
     * @deprecated Prefira sobrescrever {@link #getStatsSupportConfig()}. Quando sobrescrito, este
     * getter delega para o eixo {@code simulation} de {@link #getStatsSupportConfig()}.
     */
    @Deprecated(forRemoval = false)
    @Override
    public StatsSupportMode getSimulationStatsSupportMode() {
        StatsSupportOverrideProfile profile = resolveStatsSupportOverrideProfile();
        if (profile.overridesStatsSupportConfig() && !isCurrentlyResolvingStatsSupportForThis()) {
            return resolveStatsSupportConfig(null).simulation();
        }
        return StatsSupportMode.DISABLED;
    }

    /**
     * @deprecated Prefira sobrescrever {@link #getStatsSupportConfig()}. Quando sobrescrito, este
     * getter delega para o eixo {@code counterfactual} de {@link #getStatsSupportConfig()}.
     */
    @Deprecated(forRemoval = false)
    @Override
    public StatsSupportMode getCounterfactualStatsSupportMode() {
        StatsSupportOverrideProfile profile = resolveStatsSupportOverrideProfile();
        if (profile.overridesStatsSupportConfig() && !isCurrentlyResolvingStatsSupportForThis()) {
            return resolveStatsSupportConfig(null).counterfactual();
        }
        return StatsSupportMode.DISABLED;
    }

    /**
     * @deprecated Prefira sobrescrever {@link #getStatsSupportConfig()}. Quando sobrescrito, este
     * getter delega para o eixo {@code comparison} de {@link #getStatsSupportConfig()}.
     */
    @Deprecated(forRemoval = false)
    @Override
    public StatsSupportMode getComparisonStatsSupportMode() {
        StatsSupportOverrideProfile profile = resolveStatsSupportOverrideProfile();
        if (profile.overridesStatsSupportConfig() && !isCurrentlyResolvingStatsSupportForThis()) {
            return resolveStatsSupportConfig(null).comparison();
        }
        StatsFieldRegistry registry = resolveLegacyStatsRegistryFallback();
        return registry.descriptors().isEmpty()
                ? StatsSupportMode.DISABLED : StatsSupportMode.AUTO;
    }

    private StatsFieldRegistry resolveLegacyStatsRegistryFallback() {
        StatsFieldRegistry active = activeRegistryForThis();
        return active != null ? active : resolveEffectiveStatsFieldRegistry();
    }

    @Override
    public StatsFieldRegistry getStatsFieldRegistry() {
        return StatsFieldRegistry.empty();
    }

    protected final StatsFieldRegistry resolveEffectiveStatsFieldRegistry() {
        StatsFieldRegistry registry = getStatsFieldRegistry();
        if (registry == null) {
            registry = StatsFieldRegistry.empty();
        }
        StatsFieldRegistry declared = registry;
        for (ResourceGovernanceInterceptor interceptor : getResourceGovernanceInterceptors()) {
            StatsFieldRegistry filtered = interceptor.filterStatsRegistry(this, registry);
            registry = filtered != null
                    ? preserveExtendedStatsDescriptorMetadata(declared, filtered)
                    : StatsFieldRegistry.empty();
        }
        return registry;
    }

    private static StatsFieldRegistry preserveExtendedStatsDescriptorMetadata(
            StatsFieldRegistry declared,
            StatsFieldRegistry filtered
    ) {
        if (declared == null || declared.isEmpty() || filtered == null || filtered.isEmpty()) {
            return filtered != null ? filtered : StatsFieldRegistry.empty();
        }
        boolean needsRehydration = false;
        for (StatsFieldDescriptor desc : filtered.descriptors()) {
            Optional<StatsFieldDescriptor> originalOpt = declared.resolve(desc.field());
            if (originalOpt.isPresent()) {
                StatsFieldDescriptor orig = originalOpt.get();
                if ((desc.endPropertyPath() == null && orig.endPropertyPath() != null)
                        || (desc.minBucketCount() == null && orig.minBucketCount() != null)) {
                    needsRehydration = true;
                    break;
                }
            }
        }
        if (!needsRehydration) {
            return filtered;
        }
        List<StatsFieldDescriptor> rehydrated = new ArrayList<>(filtered.descriptors().size());
        for (StatsFieldDescriptor desc : filtered.descriptors()) {
            Optional<StatsFieldDescriptor> originalOpt = declared.resolve(desc.field());
            if (originalOpt.isPresent()) {
                StatsFieldDescriptor orig = originalOpt.get();
                String endPath = desc.endPropertyPath() != null ? desc.endPropertyPath() : orig.endPropertyPath();
                Integer minCount = desc.minBucketCount() != null ? desc.minBucketCount() : orig.minBucketCount();
                if (!Objects.equals(endPath, desc.endPropertyPath())
                        || !Objects.equals(minCount, desc.minBucketCount())) {
                    rehydrated.add(new StatsFieldDescriptor(
                            desc.field(),
                            desc.keyPropertyPath(),
                            desc.labelPropertyPath(),
                            desc.metrics(),
                            desc.groupByEligible(),
                            desc.timeSeriesEligible(),
                            desc.distributionTermsEligible(),
                            desc.distributionHistogramEligible(),
                            desc.metricFieldEligible(),
                            endPath,
                            minCount
                    ));
                    continue;
                }
            }
            rehydrated.add(desc);
        }
        return StatsFieldRegistry.of(rehydrated);
    }

    @Override
    public OptionSourceRegistry getOptionSourceRegistry() {
        OptionSourceRegistry declaredRegistry = getDeclaredOptionSourceRegistry();
        if (declaredRegistry != null && !declaredRegistry.isEmpty()) {
            return declaredRegistry;
        }
        OptionSourceRegistry sharedRegistry = optionSourceRegistryProvider != null
                ? optionSourceRegistryProvider.getIfAvailable()
                : null;
        return sharedRegistry != null ? sharedRegistry : OptionSourceRegistry.empty();
    }

    public OptionSourceRegistry getDeclaredOptionSourceRegistry() {
        return OptionSourceRegistry.empty();
    }

    @Override
    public boolean hasOptionSource(String sourceKey) {
        return getOptionSourceRegistry().contains(getEntityClass(), sourceKey);
    }

    @Override
    public OptionSourceDescriptor resolveOptionSource(String sourceKey) {
        return getOptionSourceRegistry()
                .resolve(getEntityClass(), sourceKey)
                .orElseThrow(() -> new UnknownOptionSourceException(getEntityClass(), sourceKey));
    }

    private static boolean isGeneratedProxyOrMockClass(Class<?> candidate) {
        if (candidate == null) {
            return false;
        }
        if (candidate != org.springframework.util.ClassUtils.getUserClass(candidate)) {
            return true;
        }
        String name = candidate.getName();
        return name.contains("$MockitoMock$") || name.contains("$ByteBuddy$");
    }

    private static final ClassValue<Boolean> OVERRIDES_FIND_BY_ID = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> current = org.springframework.util.ClassUtils.getUserClass(type);
                    current != null && current != AbstractBaseQueryResourceService.class;
                    current = current.getSuperclass()) {
                if (isGeneratedProxyOrMockClass(current)) {
                    continue;
                }
                for (Method method : current.getDeclaredMethods()) {
                    if ("findById".equals(method.getName())
                            && method.getParameterCount() == 1
                            && !method.isBridge()
                            && !method.isSynthetic()) {
                        return true;
                    }
                }
            }
            return false;
        }
    };

    private static final ClassValue<Boolean> OVERRIDES_FIND_RESOURCE_STATE_SNAPSHOT = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> current = org.springframework.util.ClassUtils.getUserClass(type);
                    current != null && current != AbstractBaseQueryResourceService.class;
                    current = current.getSuperclass()) {
                if (isGeneratedProxyOrMockClass(current)) {
                    continue;
                }
                for (Method method : current.getDeclaredMethods()) {
                    if ("findResourceStateSnapshot".equals(method.getName())
                            && method.getParameterCount() == 1
                            && !method.isBridge()
                            && !method.isSynthetic()) {
                        return true;
                    }
                }
            }
            return false;
        }
    };

    private static final ClassValue<Boolean> OVERRIDES_TO_RESOURCE_STATE_SNAPSHOT = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> current = org.springframework.util.ClassUtils.getUserClass(type);
                    current != null && current != AbstractBaseQueryResourceService.class;
                    current = current.getSuperclass()) {
                if (isGeneratedProxyOrMockClass(current)) {
                    continue;
                }
                for (Method method : current.getDeclaredMethods()) {
                    if ("toResourceStateSnapshot".equals(method.getName())
                            && method.getParameterCount() == 1
                            && !method.isBridge()
                            && !method.isSynthetic()) {
                        return true;
                    }
                }
            }
            return false;
        }
    };

    private static final ClassValue<Boolean> HAS_RESOURCE_STATE_ANNOTATION = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            if (type == null) {
                return false;
            }
            for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
                for (Field field : current.getDeclaredFields()) {
                    if (AnnotatedElementUtils.hasAnnotation(field, ResourceState.class)) {
                        return true;
                    }
                }
            }
            for (Method method : type.getMethods()) {
                if (method.getParameterCount() == 0
                        && !method.isBridge()
                        && !method.isSynthetic()
                        && AnnotatedElementUtils.hasAnnotation(method, ResourceState.class)) {
                    return true;
                }
            }
            return false;
        }
    };

    /**
     * Explicit capability hook declaring whether this service exposes a domain
     * {@link ResourceStateSnapshot} without requiring {@code ClassValue} or reflection
     * scanning of concrete subclasses in host base services.
     *
     * <p>Returns {@code false} by default. Concrete services that provide domain state
     * snapshots should override this method to return {@code true}.</p>
     *
     * @return {@code true} when this service explicitly supports domain state snapshots
     */
    protected boolean supportsResourceStateSnapshot() {
        return false;
    }

    @Override
    public boolean isResourceStateSnapshotSupported() {
        return supportsResourceStateSnapshot()
                || OVERRIDES_TO_RESOURCE_STATE_SNAPSHOT.get(getClass())
                || OVERRIDES_FIND_RESOURCE_STATE_SNAPSHOT.get(getClass())
                || (entityClass != null && HAS_RESOURCE_STATE_ANNOTATION.get(entityClass));
    }

    /**
     * Indicates whether the snapshot computed during {@link #findById(Object)} or
     * {@link #assertItemAccessible(Object)} is semantically equivalent to calling
     * {@link #findResourceStateSnapshot(Object)}, allowing {@link ResourceServiceDelegatingStateSnapshotProvider}
     * to reuse it safely within the active {@link ResourceStateSnapshotScope} without invoking
     * {@code findResourceStateSnapshot} again through AOP proxies.
     *
     * <p>Subclasses that override {@link #findResourceStateSnapshot(Object)} only to map absent/denied
     * errors around {@code super.findResourceStateSnapshot(id)} may opt back in by returning {@code true}.</p>
     */
    protected boolean supportsSeededStateSnapshotReuse() {
        return !OVERRIDES_FIND_RESOURCE_STATE_SNAPSHOT.get(getClass());
    }

    private void seedStateSnapshotInActiveScope(ID id, Optional<ResourceStateSnapshot> snapshot) {
        if (!org.praxisplatform.uischema.capability.ResourceStateSnapshotScope.isOpen() || id == null) {
            return;
        }
        org.praxisplatform.uischema.capability.ResourceStateSnapshotScope.seedServiceSnapshot(this, id, snapshot);
        if (supportsSeededStateSnapshotReuse()) {
            String resourceKey = getResourceKey();
            if (org.springframework.util.StringUtils.hasText(resourceKey)) {
                org.praxisplatform.uischema.capability.ResourceStateSnapshotScope.seedReusableResourceSnapshot(
                        resourceKey, id, snapshot);
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void assertItemAccessible(ID id) {
        if (OVERRIDES_FIND_BY_ID.get(getClass())) {
            findById(id);
            return;
        }
        E entity = findEntityById(id);
        seedStateSnapshotInActiveScope(id, resolveEffectiveStateSnapshot(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public ResourceRepresentationResult<ResponseDTO> findById(ID id) {
        E entity = findEntityById(id);
        seedStateSnapshotInActiveScope(id, resolveEffectiveStateSnapshot(entity));
        return toResourceRepresentation(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Map<String, Object> readContextualSurfaceSummary(
            ID id,
            org.praxisplatform.uischema.surface.ContextualSurfaceSummaryProjector.ProjectionPlan plan,
            java.util.Set<String> principalAuthorities) {
        return BaseResourceQueryService.super.readContextualSurfaceSummary(id, plan, principalAuthorities);
    }

    /**
     * Reads a numeric JPA @Version from the supplied entity through a cached field/getter accessor.
     * Overrides may project another persisted numeric revision, but must never reload the entity,
     * query a second revision or substitute an expected client version. Missing/non-numeric
     * revisions remain empty; versioned mutations reject them before reporting success.
     */
    protected OptionalLong getEntityResourceVersion(E entity) {
        if (entity == null) return OptionalLong.empty();
        var accessor = VERSION_ACCESSORS.get(entityClass);
        if (accessor.isEmpty()) return OptionalLong.empty();
        try {
            Object versionOwner = entity instanceof org.hibernate.proxy.HibernateProxy proxy
                    ? proxy.getHibernateLazyInitializer().getImplementation() : entity;
            Object value = accessor.get() instanceof Field field ? field.get(versionOwner) : ((Method) accessor.get()).invoke(versionOwner);
            if (value == null) return OptionalLong.empty();
            if (!(value instanceof Number number)) return OptionalLong.empty();
            return OptionalLong.of(number.longValue());
        } catch (ReflectiveOperationException ex) { throw new IllegalStateException("Cannot read resource @Version", ex); }
    }

    /**
     * Called once for each materialized response batch, inside its read/write transaction.
     * By default, delegates to {@link #hydrateScopedResourceReferences(List)} so null/blank
     * {@code @ResourceReference} display fields are batch-resolved within the caller's access scope.
     */
    protected void enrichResponses(List<ResponseDTO> responses) {
        hydrateScopedResourceReferences(responses);
    }

    /**
     * Batch-hydrates any null/blank {@code @ResourceReference} display fields across {@code responses}
     * using at most 1 scoped query per referenced {@code resourceKey} when a {@link ScopedBatchReferenceHydrator}
     * bean is available in the application context.
     */
    protected final List<ResponseDTO> hydrateScopedResourceReferences(List<ResponseDTO> responses) {
        if (responses == null || responses.isEmpty() || scopedBatchReferenceHydratorProvider == null) {
            return responses;
        }
        ScopedBatchReferenceHydrator hydrator = scopedBatchReferenceHydratorProvider.getIfAvailable();
        return hydrator != null ? hydrator.hydrate(responses) : responses;
    }

    /**
     * Registers programmatic {@link ResourceReadFactsEnricher} instances for tests or
     * non-Spring hosts. Passing {@code null} clears manual enrichers.
     *
     * @param enrichers ordered enrichers to invoke on response DTOs
     */
    protected final void configureResourceReadFactsEnrichers(List<ResourceReadFactsEnricher<ResponseDTO>> enrichers) {
        this.manualReadFactsEnrichers = enrichers == null ? List.of() : List.copyOf(enrichers);
    }

    private record ResolvedReadFactsEnricher(ResourceReadFactsEnricher<?> enricher, Class<?> targetType) {
    }

    /**
     * Applies all applicable ordered {@link ResourceReadFactsEnricher} hooks to a single
     * response DTO after {@link #enrichResponses(List)} and before governance decoration.
     *
     * @param response materialized response DTO
     * @return enriched response DTO (or {@code null} if {@code response} was {@code null})
     */
    protected ResponseDTO applyReadFactsEnrichers(ResponseDTO response) {
        if (response == null) {
            return null;
        }
        List<ResolvedReadFactsEnricher> resolved = resolveApplicableReadFactsEnrichers();
        if (resolved.isEmpty()) {
            return response;
        }
        return applyResolvedReadFactsEnrichers(getResourceKey(), resolved, response);
    }

    /**
     * Applies all applicable ordered {@link ResourceReadFactsEnricher} hooks to a batch of
     * response DTOs, resolving enrichers and their generic target types only once per batch.
     *
     * @param responses materialized response DTO batch
     * @return enriched response DTO list
     */
    protected List<ResponseDTO> applyReadFactsEnrichers(List<ResponseDTO> responses) {
        if (responses == null) {
            return List.of();
        }
        if (responses.isEmpty()) {
            return responses;
        }
        List<ResolvedReadFactsEnricher> resolved = resolveApplicableReadFactsEnrichers();
        if (resolved.isEmpty()) {
            return responses;
        }
        String resourceKey = getResourceKey();
        List<ResponseDTO> enriched = new ArrayList<>(responses.size());
        for (ResponseDTO item : responses) {
            enriched.add(item == null ? null : applyResolvedReadFactsEnrichers(resourceKey, resolved, item));
        }
        return enriched;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private ResponseDTO applyResolvedReadFactsEnrichers(
            String resourceKey,
            List<ResolvedReadFactsEnricher> resolved,
            ResponseDTO response
    ) {
        ResponseDTO current = response;
        for (ResolvedReadFactsEnricher entry : resolved) {
            Class<?> targetType = entry.targetType();
            if (targetType != null && targetType != Object.class && !targetType.isInstance(current)) {
                continue;
            }
            ResourceReadFactsEnricher enricher = entry.enricher();
            ResponseDTO enriched = (ResponseDTO) enricher.enrich(resourceKey, current);
            current = Objects.requireNonNull(
                    enriched,
                    "ResourceReadFactsEnricher " + enricher.getClass().getName() + " must not return null."
            );
        }
        return current;
    }

    private List<ResolvedReadFactsEnricher> resolveApplicableReadFactsEnrichers() {
        List<ResourceReadFactsEnricher<?>> enrichers = resolveOrderedReadFactsEnrichers();
        if (enrichers.isEmpty()) {
            return List.of();
        }
        Map<Object, Class<?>> targetTypes = resolveReadFactsBeanTargetTypes();
        List<ResourceReadFactsEnricher<ResponseDTO>> manual = manualReadFactsEnrichers;
        List<ResolvedReadFactsEnricher> resolved = new ArrayList<>(enrichers.size());
        for (ResourceReadFactsEnricher<?> enricher : enrichers) {
            Class<?> targetType = targetTypes.get(enricher);
            if (targetType == null && !containsByIdentity(manual, enricher)) {
                targetType = org.springframework.core.ResolvableType
                        .forClass(org.springframework.aop.support.AopUtils.getTargetClass(enricher))
                        .as(ResourceReadFactsEnricher.class)
                        .getGeneric(0)
                        .resolve();
            }
            resolved.add(new ResolvedReadFactsEnricher(enricher, targetType));
        }
        return resolved;
    }

    private static boolean containsByIdentity(List<?> items, Object target) {
        for (Object item : items) {
            if (item == target) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private List<ResourceReadFactsEnricher<?>> resolveOrderedReadFactsEnrichers() {
        ObjectProvider<ResourceReadFactsEnricher<?>> provider = resourceReadFactsEnricherProvider;
        List<ResourceReadFactsEnricher<ResponseDTO>> manual = manualReadFactsEnrichers;
        if (provider == null && manual.isEmpty()) {
            return List.of();
        }
        return PraxisContributorComposer.composeOrdered(
                provider,
                (Collection<ResourceReadFactsEnricher<?>>) (Collection) manual
        );
    }

    private Map<Object, Class<?>> resolveReadFactsBeanTargetTypes() {
        org.springframework.beans.factory.config.ConfigurableListableBeanFactory bf = readFactsBeanFactory;
        if (bf == null) {
            return Map.of();
        }
        Map<Object, Class<?>> map = new java.util.IdentityHashMap<>();
        String[] names = bf.getBeanNamesForType(ResourceReadFactsEnricher.class, false, false);
        for (String name : names) {
            if (!bf.containsBeanDefinition(name) && !bf.containsSingleton(name)) {
                continue;
            }
            Class<?> targetType = null;
            if (bf.containsBeanDefinition(name)) {
                targetType = bf.getBeanDefinition(name).getResolvableType()
                        .as(ResourceReadFactsEnricher.class)
                        .getGeneric(0)
                        .resolve();
            }
            Object bean = bf.containsSingleton(name) ? bf.getSingleton(name) : null;
            if (bean != null && targetType != null) {
                map.put(bean, targetType);
            }
        }
        return map;
    }

    protected final ResponseDTO enrichSingleResponse(ResponseDTO response) {
        if (response == null) {
            return null;
        }
        enrichResponses(List.of(response));
        return applyReadFactsEnrichers(response);
    }

    /** Resolves a selected proxy before field-based mapping, authorization or state snapshots. */
    protected final E unproxyEntity(E entity) {
        return entity == null ? null : entityClass.cast(org.hibernate.Hibernate.unproxy(entity));
    }

    private List<ResponseDTO> toResponses(Collection<E> entities) {
        return toResponses(entities, "list");
    }

    private List<ResponseDTO> toResponses(Collection<E> entities, String surfaceOrOperation) {
        if (entities == null || entities.isEmpty()) {
            return List.of();
        }
        List<E> unproxied = entities.stream().map(this::unproxyEntity).toList();
        List<ResponseDTO> responses = unproxied.stream()
                .map(getResourceMapper()::toResponse)
                .collect(Collectors.toCollection(ArrayList::new));
        enrichResponses(responses);
        responses = applyReadFactsEnrichers(responses);
        return applyResponsesGovernance(unproxied, responses, surfaceOrOperation);
    }

    protected final List<ResponseDTO> applyResponsesGovernance(
            List<E> entities,
            List<ResponseDTO> responses,
            String surfaceOrOperation
    ) {
        if (responses == null || responses.isEmpty()) {
            return responses == null ? List.of() : responses;
        }
        List<ResourceGovernanceInterceptor> interceptors = getResourceGovernanceInterceptors();
        if (interceptors.isEmpty()) {
            return responses;
        }
        List<ResponseDTO> current = new ArrayList<>(responses);
        int pairCount = entities != null ? Math.min(entities.size(), current.size()) : 0;
        for (ResourceGovernanceInterceptor interceptor : interceptors) {
            for (int i = 0; i < pairCount; i++) {
                current.set(i, interceptor.decorateResponse(this, entities.get(i), current.get(i), surfaceOrOperation));
            }
            List<ResponseDTO> batch = interceptor.decorateResponses(this, List.copyOf(current), surfaceOrOperation);
            current = batch == null ? List.of() : new ArrayList<>(batch);
            pairCount = entities != null ? Math.min(entities.size(), current.size()) : 0;
        }
        return List.copyOf(current);
    }

    protected final ResponseDTO applySingleResponseGovernance(
            E entity,
            ResponseDTO response,
            String surfaceOrOperation
    ) {
        if (response == null) {
            return null;
        }
        List<ResponseDTO> decorated = applyResponsesGovernance(
                entity == null ? List.of() : List.of(entity),
                List.of(response),
                surfaceOrOperation
        );
        return decorated.isEmpty() ? null : decorated.getFirst();
    }

    protected Optional<ResourceStateSnapshot> toResourceStateSnapshot(E entity) { return Optional.empty(); }

    /** Public transactional bridge for the default state-snapshot provider. */
    @Override
    @Transactional(readOnly = true)
    public Optional<ResourceStateSnapshot> findResourceStateSnapshot(ID id) {
        if (!isResourceStateSnapshotSupported()) {
            return Optional.empty();
        }
        return org.praxisplatform.uischema.capability.ResourceStateSnapshotScope.findSeededServiceSnapshot(this, id)
                .orElseGet(() -> {
                    try {
                        E entity = findEntityById(id);
                        Optional<ResourceStateSnapshot> snapshot = resolveEffectiveStateSnapshot(entity);
                        seedStateSnapshotInActiveScope(id, snapshot);
                        return snapshot;
                    } catch (EntityNotFoundException ex) {
                        return Optional.empty();
                    } catch (ResponseStatusException ex) {
                        int status = ex.getStatusCode().value();
                        if (status == 403 || status == 404) {
                            return Optional.empty();
                        }
                        throw ex;
                    } catch (RuntimeException ex) {
                        if (isAccessDeniedException(ex)) {
                            return Optional.empty();
                        }
                        throw ex;
                    }
                });
    }

    /** Stable semantic identity used by service-backed discovery. */
    @Override
    public String getResourceKey() { return resolveResourceKey(); }

    /**
     * Captures the projection and revision while the supplied entity still belongs to the
     * caller's transaction. Mutation implementations call this after their last modifying
     * hook and flush, so optimistic-lock failure occurs before returning a successful result.
     */
    protected final ResourceRepresentationResult<ResponseDTO> toResourceRepresentation(E entity) {
        return toResourceRepresentation(entity, "findById");
    }

    protected final ResourceRepresentationResult<ResponseDTO> toResourceRepresentation(
            E entity,
            String surfaceOrOperation
    ) {
        entity = unproxyEntity(entity);
        ResponseDTO response = enrichSingleResponse(getResourceMapper().toResponse(entity));
        response = applySingleResponseGovernance(entity, response, surfaceOrOperation);
        ResourceRepresentationResult<ResponseDTO> result = new ResourceRepresentationResult<>(
                response, getEntityResourceVersion(entity));
        if (this instanceof VersionedCreateUpdateResourceService<?, ?, ?, ?, ?>) {
            result.requirePersistedVersion();
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ResponseDTO> findAll() {
        return toResponses(findAllEntities(), "findAll");
    }

    @Override
    @Transactional(readOnly = true)
    public List<ResponseDTO> findAllById(Collection<ID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        Map<ID, E> byId = findEntitiesById(ids).stream()
                .collect(Collectors.toMap(this::extractId, Function.identity(), (left, right) -> left));
        return toResponses(ids.stream().map(byId::get).filter(Objects::nonNull).toList(), "findAllById");
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ResponseDTO> filter(FilterDTO filter, Pageable pageable, Collection<ID> includeIds) {
        Sort effectiveSort = resolveEffectiveFilterSort(pageable);
        return executeWithFilterInterceptors("filter", filter, pageable, effectiveSort, () -> {
            Page<E> page = filterEntitiesWithIncludeIds(filter, pageable, includeIds);
            return new PageImpl<>(toResponses(page.getContent(), "filter"), page.getPageable(), page.getTotalElements());
        });
    }

    @Override
    @Transactional(readOnly = true)
    public CursorPage<ResponseDTO> filterByCursor(FilterDTO filter, Sort sort, String after, String before, int size) {
        Sort effectiveSort = (sort != null && sort.isSorted()) ? sort : safeDefaultSort();
        return executeWithFilterInterceptors("filterByCursor", filter, null, effectiveSort, () -> {
            CursorPage<E> page = filterEntitiesByCursor(filter, sort, after, before, size);
            enforceEntitiesAccessAllowed(page.content(), AccessMode.READ);
            return new CursorPage<>(
                    toResponses(page.content(), "cursor"),
                    page.next(),
                    page.prev(),
                    page.size()
            );
        });
    }

    @Override
    @Transactional(readOnly = true)
    public OptionalLong locate(FilterDTO filter, Sort sort, ID id) {
        Sort effectiveSort = (sort != null && sort.isSorted()) ? sort : safeDefaultSort();
        return executeWithFilterInterceptors("locate", filter, null, effectiveSort, () -> {
            if (supportsCursorPagination()) {
                return executeDefaultLocate(filter, sort, id);
            }
            return OptionalLong.empty();
        });
    }

    protected Class<?> getResponseType() {
        return ResolvableType.forClass(org.springframework.util.ClassUtils.getUserClass(this))
                .as(AbstractBaseQueryResourceService.class).getGeneric(1).resolve();
    }

    protected Class<?> getFilterType() {
        return ResolvableType.forClass(org.springframework.util.ClassUtils.getUserClass(this))
                .as(AbstractBaseQueryResourceService.class).getGeneric(3).resolve();
    }

    /**
     * Policy applied when a collection query requests sorting on an unsupported or explicitly
     * non-sortable property. Defaults to {@link CollectionInvalidSortPolicy#REJECT} (HTTP 400
     * {@code INVALID_SORT_FIELD}), configurable via {@code praxis.query.sort.invalid-policy}.
     */
    protected CollectionInvalidSortPolicy getInvalidSortPolicy() {
        return collectionInvalidSortPolicy != null ? collectionInvalidSortPolicy : CollectionInvalidSortPolicy.REJECT;
    }

    /**
     * Allows specialized services with custom query delegation to opt out of strict
     * {@link ResourceSortRegistry} validation when needed. Defaults to {@code true}.
     */
    protected boolean isStrictSortValidationEnabled() {
        return true;
    }

    protected final ResourceSortRegistry resolveSortRegistry() {
        ResourceSortRegistry current = cachedSortRegistry;
        if (current != null) {
            return current;
        }
        Sort defaultSort = getDefaultSort();
        List<String> defaultSortPaths = defaultSort != null && defaultSort.isSorted()
                ? defaultSort.stream().map(Sort.Order::getProperty).toList()
                : List.of();
        ResourceSortRegistry built = ResourceSortRegistry.build(
                entityClass,
                getResponseType(),
                getFilterType(),
                resolveResourceKey(),
                getIdFieldName(),
                getIdentityPaths(),
                getSortPropertyAliases(),
                defaultSortPaths
        );
        cachedSortRegistry = built;
        return built;
    }

    @Override
    public Optional<Boolean> isPropertySortable(String propertyName) {
        if (!isStrictSortValidationEnabled() || propertyName == null || propertyName.isBlank()) {
            return Optional.empty();
        }
        ResourceSortRegistry registry = resolveSortRegistry();
        if (registry.responseDtoClass() != null
                && !registry.isKnownDtoProperty(propertyName)
                && !registry.isSortable(propertyName)) {
            return Optional.empty();
        }
        return Optional.of(registry.isSortable(propertyName));
    }

    protected List<CollectionExportField> defaultExportFields() { return ResourceExportSupport.defaults(getResponseType()); }

    protected List<CollectionExportField> allExportableFields() { return ResourceExportSupport.allExportableFields(getResponseType()); }

    protected List<CollectionExportField> exportFields() {
        return includeTableHiddenExportFieldsByDefault ? allExportableFields() : defaultExportFields();
    }

    /** Reapplies DTO governance even to host-authored field allowlists and integrates active exportable custom fields. */
    protected final List<CollectionExportField> governedExportFields() {
        Class<?> responseType = getResponseType();
        var cfProp = responseType != null
                ? org.praxisplatform.uischema.customfields.CustomFieldSupport.property(responseType)
                : Optional.<org.praxisplatform.uischema.customfields.CustomFieldSupport.Property>empty();

        Map<String, org.praxisplatform.uischema.customfields.CustomFieldDescriptor> dynamicByPath = new LinkedHashMap<>();
        if (cfProp.isPresent() && customFieldDefinitions != null) {
            String effectiveResource = org.praxisplatform.uischema.customfields.CustomFieldSupport.resourceKey(
                    responseType, resolveResourceKey());
            String tenant = customFieldTenant != null ? customFieldTenant.resolveTenant().orElse(null) : null;
            for (var descriptor : customFieldDefinitions.findDefinitions(effectiveResource, tenant, "response")) {
                if (descriptor != null) {
                    dynamicByPath.putIfAbsent(cfProp.get().name() + "." + descriptor.key(), descriptor);
                }
            }
        }

        List<CollectionExportField> combined = new ArrayList<>();
        Set<String> seenPaths = new LinkedHashSet<>();
        for (CollectionExportField field : exportFields()) {
            if (field == null || field.exportable() == Boolean.FALSE) continue;
            String path = field.valuePath() == null || field.valuePath().isBlank() ? field.key() : field.valuePath();
            var dynamicOverride = dynamicByPath.get(path);
            if (dynamicOverride != null && (!dynamicOverride.exportable() || !isCustomFieldGovernanceExportable(dynamicOverride))) {
                continue;
            }
            if (ResourceExportSupport.exportable(responseType, path)) {
                combined.add(field);
                seenPaths.add(path);
            }
        }

        for (var entry : dynamicByPath.entrySet()) {
            String path = entry.getKey();
            var descriptor = entry.getValue();
            if (!seenPaths.contains(path)
                    && descriptor.exportable()
                    && isCustomFieldGovernanceExportable(descriptor)
                    && ResourceExportSupport.exportable(responseType, path)) {
                String label = descriptor.label() != null && !descriptor.label().isBlank()
                        ? descriptor.label()
                        : descriptor.key();
                String exportType = mapCustomFieldExportType(descriptor.dataType());
                CollectionExportFieldPresentation presentation = buildCustomFieldExportPresentation(descriptor, exportType);
                combined.add(new CollectionExportField(
                        path, label, !descriptor.tableHidden(), true, exportType, path, null, presentation));
                seenPaths.add(path);
            }
        }
        List<CollectionExportField> fields = List.copyOf(combined);
        for (ResourceGovernanceInterceptor interceptor : getResourceGovernanceInterceptors()) {
            List<CollectionExportField> filtered = interceptor.filterExportFields(this, fields);
            fields = filtered == null ? List.of() : List.copyOf(filtered);
        }
        return fields;
    }

    private static boolean isCustomFieldGovernanceExportable(
            org.praxisplatform.uischema.customfields.CustomFieldDescriptor descriptor) {
        Map<String, Object> gov = descriptor.governance();
        if (gov == null || gov.isEmpty()) return true;
        if (Boolean.FALSE.equals(gov.get("exportable"))) return false;
        Object tags = gov.get("complianceTags");
        if (tags instanceof Collection<?> col) {
            for (Object tag : col) {
                if (tag != null && "NON_EXPORTABLE".equalsIgnoreCase(tag.toString())) return false;
            }
        }
        Object classification = gov.get("classification");
        if (classification != null && "restricted".equalsIgnoreCase(classification.toString())) return false;
        Object sensitivity = gov.get("sensitivity");
        return sensitivity == null || !"PERSONAL_SENSITIVE".equalsIgnoreCase(sensitivity.toString()) || Boolean.TRUE.equals(gov.get("exportable"));
    }

    private static String mapCustomFieldExportType(
            org.praxisplatform.uischema.customfields.CustomFieldDataType dataType) {
        if (dataType == null) return "string";
        return switch (dataType) {
            case INTEGER -> "integer";
            case DECIMAL -> "number";
            case BOOLEAN -> "boolean";
            case DATE -> "date";
            case DATE_TIME -> "datetime";
            default -> "string";
        };
    }

    private static CollectionExportFieldPresentation buildCustomFieldExportPresentation(
            org.praxisplatform.uischema.customfields.CustomFieldDescriptor descriptor,
            String exportType) {
        var control = descriptor.controlType();
        if (control == org.praxisplatform.uischema.FieldControlType.CURRENCY_INPUT
                || control == org.praxisplatform.uischema.FieldControlType.INLINE_CURRENCY) {
            return new CollectionExportFieldPresentation(
                    "currency", null, "BRL", "pt-BR", null, null, null, null);
        }
        if ("percent".equalsIgnoreCase(String.valueOf(descriptor.uiExtensions().get("numericFormat")))) {
            return new CollectionExportFieldPresentation(
                    "percent", null, null, "pt-BR", null, null, null, null);
        }
        if (!descriptor.options().isEmpty()) {
            Map<String, String> labels = new LinkedHashMap<>();
            for (Map<String, Object> opt : descriptor.options()) {
                Object val = opt.get("value");
                Object lbl = opt.get("label");
                if (val != null && lbl != null && !String.valueOf(lbl).isBlank()) {
                    labels.put(String.valueOf(val), String.valueOf(lbl));
                }
            }
            if (!labels.isEmpty()) {
                String semanticType = descriptor.dataType() == org.praxisplatform.uischema.customfields.CustomFieldDataType.ENUM
                        ? "enum"
                        : exportType;
                return new CollectionExportFieldPresentation(
                        semanticType, null, null, "pt-BR", null, null, null, null, labels);
            }
        }
        return null;
    }

    protected int maxExportRows(CollectionExportFormat format) { return 10_000; }

    @Override public boolean supportsCollectionExport() {
        if (collectionExportExecutor == null) {
            return false;
        }
        if (hasStaticGovernedExportFields()) {
            return true;
        }
        return !governedExportFields().isEmpty();
    }

    /**
     * Avalia se ha ao menos um campo estatico exportavel permitido pelas regras de governanca,
     * evitando consultar {@code customFieldDefinitions} durante discovery estrutural quando o
     * recurso ja possui colunas estaticas exportaveis.
     */
    private boolean hasStaticGovernedExportFields() {
        Class<?> responseType = getResponseType();
        var cfProp = responseType != null
                ? org.praxisplatform.uischema.customfields.CustomFieldSupport.property(responseType)
                : Optional.<org.praxisplatform.uischema.customfields.CustomFieldSupport.Property>empty();
        String customFieldPrefix = cfProp.map(prop -> prop.name() + ".").orElse(null);

        List<CollectionExportField> staticFields = new ArrayList<>();
        for (CollectionExportField field : exportFields()) {
            if (field == null || field.exportable() == Boolean.FALSE) continue;
            String path = field.valuePath() == null || field.valuePath().isBlank() ? field.key() : field.valuePath();
            if (customFieldPrefix != null && path != null && path.startsWith(customFieldPrefix)) {
                continue;
            }
            if (ResourceExportSupport.exportable(responseType, path)) {
                staticFields.add(field);
            }
        }
        if (staticFields.isEmpty()) {
            return false;
        }
        List<CollectionExportField> fields = List.copyOf(staticFields);
        for (ResourceGovernanceInterceptor interceptor : getResourceGovernanceInterceptors()) {
            List<CollectionExportField> filtered = interceptor.filterExportFields(this, fields);
            fields = filtered == null ? List.of() : List.copyOf(filtered);
            if (fields.isEmpty()) {
                return false;
            }
        }
        return !fields.isEmpty();
    }

    @Override public Optional<CollectionExportCapability> getCollectionExportCapability() {
        if (!supportsCollectionExport()) return Optional.empty();
        Map<String, Integer> limits = new LinkedHashMap<>();
        for (CollectionExportFormat format : CollectionExportFormat.values()) limits.put(format.value(), maxExportRows(format));
        return Optional.of(new CollectionExportCapability(List.of(CollectionExportFormat.values()),
                List.of(CollectionExportScope.values()), limits, false));
    }

    @Override
    @Transactional(readOnly = true)
    public CollectionExportResult exportCollection(CollectionExportRequest<FilterDTO> request) {
        Objects.requireNonNull(request, "request");
        if (!supportsCollectionExport()) throw new UnsupportedOperationException("Collection export is not configured for this resource");
        int limit = maxExportRows(request.format());
        if (limit < 1 || limit == Integer.MAX_VALUE) throw new IllegalStateException("Invalid resource export limit");
        int maxRows = request.maxRows() == null ? limit : request.maxRows();
        if (maxRows < 1 || maxRows > limit) throw new IllegalArgumentException("maxRows exceeds the resource export limit");
        for (ResourceGovernanceInterceptor interceptor : getResourceGovernanceInterceptors()) {
            interceptor.authorizeExport(this, request);
        }
        CollectionExportSelection selection = request.selection();
        boolean selected = selection != null && (!selection.selectedKeys().isEmpty() || Boolean.TRUE.equals(selection.allMatchingSelected()));
        CollectionExportScope scope = request.scope() == CollectionExportScope.AUTO
                ? selected ? CollectionExportScope.SELECTED : CollectionExportScope.FILTERED : request.scope();
        boolean hasExplicitExportSort = request.sort() != null;
        Sort requestedSort = resolveExportSort(request.sort());
        ResourceFilterQuery<E> filterQuery = resolveResourceFilterQuery(
                request.filters(), PageRequest.of(0, 1, requestedSort), hasExplicitExportSort);
        final Sort sort = ensureDeterministicIdTieBreaker(filterQuery.pageable().getSort());
        Specification<E> spec = scope == CollectionExportScope.ALL ? filterQuery.accessSpecification() : filterQuery.effectiveSpecification();
        if (scope == CollectionExportScope.SELECTED) {
            if (selection == null) throw new IllegalArgumentException("SELECTED requires selection");
            if (!Boolean.TRUE.equals(selection.allMatchingSelected()))
                spec = filterQuery.accessSpecification().and(selectionSpecification(selection.selectedKeys()));
            if (!selection.excludedKeys().isEmpty()) spec = spec.and(Specification.not(selectionSpecification(selection.excludedKeys())));
        }
        int offset = 0, windowSize = maxRows;
        if (scope == CollectionExportScope.CURRENT_PAGE) {
            CollectionExportPage pagination = request.pagination();
            if (pagination == null || pagination.pageSize() == null || pagination.pageSize() < 1)
                throw new IllegalArgumentException("CURRENT_PAGE requires a positive pageSize");
            int page = pagination.pageIndex() != null ? pagination.pageIndex()
                    : pagination.pageNumber() == null ? 0 : pagination.pageNumber() - 1;
            if (page < 0 || pagination.pageSize() > limit) throw new IllegalArgumentException("Invalid export pagination");
            offset = Math.multiplyExact(page, pagination.pageSize());
            windowSize = Math.min(maxRows, pagination.pageSize());
        }
        List<E> entities;
        if (getEntityManager() != null) {
            entities = executeEntityWindow(spec, sort, offset, windowSize + 1);
        } else {
            // Repository-only adapters retain bounded reads, including a non-aligned page limit.
            final int start = offset, size = windowSize + 1;
            Pageable pageable = new org.springframework.data.domain.AbstractPageRequest(0, size) {
                @Override public long getOffset() { return start; }
                @Override public Sort getSort() { return sort; }
                @Override public Pageable next() { throw new UnsupportedOperationException(); }
                @Override public Pageable previous() { throw new UnsupportedOperationException(); }
                @Override public Pageable first() { return this; }
                @Override public Pageable withPage(int pageNumber) { throw new UnsupportedOperationException(); }
            };
            entities = repository.findAll(spec, pageable).getContent();
        }
        enforceEntitiesAccessAllowed(entities, AccessMode.EXPORT);
        boolean truncated = entities.size() > windowSize && (scope != CollectionExportScope.CURRENT_PAGE
                || request.pagination().pageSize() > windowSize);
        List<ResponseDTO> rows = toResponses(entities.subList(0, Math.min(windowSize, entities.size())), "export");
        List<CollectionExportField> fields = governedExportFields();
        var effectiveRequest = new CollectionExportRequest<>(request.componentType(), request.componentId(), request.resourcePath(),
                request.format(), scope, request.selection(), request.fields(), request.filters(), request.sort(), request.pagination(),
                request.query(), request.includeHeaders(), request.applyFormatting(), maxRows, request.fileName(),
                request.formatOptions(), request.localization(), request.metadata());
        CollectionExportResult result = collectionExportExecutor.export(effectiveRequest, rows, fields,
                (row, field) -> ResourceExportSupport.requireExportableValue(ResourceKeysetSupport.read(row,
                        field.valuePath() == null || field.valuePath().isBlank() ? field.key() : field.valuePath())),
                Map.of("effectiveScope", scope.value(), "truncated", truncated, "maxRows", maxRows));
        if (!truncated) return result;
        List<String> warnings = new ArrayList<>(result.warnings());
        warnings.add("The export reached its row limit; narrow the selection or filters to export the remaining records.");
        return new CollectionExportResult(result.status(), result.format(), result.scope(), result.content(), result.fileName(),
                result.contentType(), result.downloadUrl(), result.jobId(), result.rowCount(), warnings, result.metadata());
    }

    protected Sort resolveExportSort(Object requested) {
        return parseExportSort(requested);
    }

    private Sort parseExportSort(Object requested) {
        if (requested == null) return getDefaultSort();
        if (requested instanceof Sort sort) return sort.isSorted() ? sort : getDefaultSort();
        List<?> entries = requested instanceof Collection<?> list ? new ArrayList<>(list) : List.of(requested);
        List<Sort.Order> orders = new ArrayList<>();
        for (Object entry : entries) {
            if (entry instanceof String text) {
                String[] parts = text.split(",", -1);
                if (parts.length > 2 || parts[0].isBlank()) throw new IllegalArgumentException("Invalid export sort");
                orders.add(new Sort.Order(parts.length == 2 ? Sort.Direction.fromString(parts[1]) : Sort.Direction.ASC, parts[0]));
            } else if (entry instanceof Map<?, ?> map && map.get("property") instanceof String property) {
                orders.add(new Sort.Order(map.get("direction") == null ? Sort.Direction.ASC
                        : Sort.Direction.fromString(map.get("direction").toString()), property));
            } else throw new IllegalArgumentException("Unsupported export sort");
        }
        return orders.isEmpty() ? getDefaultSort() : Sort.by(orders);
    }

    @SuppressWarnings("unchecked")
    protected Specification<E> selectionSpecification(Collection<?> keys) {
        Class<?> idType = ResolvableType.forClass(getClass()).as(AbstractBaseQueryResourceService.class).getGeneric(2).resolve();
        Specification<E> selection = (root, query, cb) -> cb.disjunction();
        for (Object key : keys) {
            if (key == null || idType == null) throw new IllegalArgumentException("Invalid export identity");
            ID id = (ID) (idType.isInstance(key) ? key : CompositeIdSupport.isCompositeIdType(idType)
                    ? CompositeIdSupport.decode(key.toString(), idType)
                    : DefaultConversionService.getSharedInstance().convert(key, idType));
            selection = selection.or(identitySpecification(id));
        }
        return selection;
    }

    private List<OptionDTO<ID>> applyOptionsGovernance(
            List<E> entities,
            List<OptionDTO<ID>> options,
            String operation
    ) {
        List<OptionDTO<ID>> safeOptions = options == null ? List.of() : List.copyOf(options);
        List<ResourceGovernanceInterceptor> interceptors = getResourceGovernanceInterceptors();
        if (interceptors.isEmpty()) {
            return safeOptions;
        }
        List<E> safeEntities = entities == null ? List.of() : List.copyOf(entities);
        List<OptionDTO<ID>> current = safeOptions;
        for (ResourceGovernanceInterceptor interceptor : interceptors) {
            List<OptionDTO<ID>> decorated = interceptor.decorateOptions(this, safeEntities, current, operation);
            current = decorated == null ? List.of() : List.copyOf(decorated);
        }
        return current;
    }

    protected final OptionSourceQueryExecutor resolveEffectiveOptionSourceQueryExecutor() {
        OptionSourceQueryExecutor current = optionSourceQueryExecutor;
        if (current == null) {
            return null;
        }
        for (ResourceGovernanceInterceptor interceptor : getResourceGovernanceInterceptors()) {
            OptionSourceQueryExecutor wrapped = interceptor.wrapOptionSourceQueryExecutor(this, current);
            if (wrapped != null) {
                current = wrapped;
            }
        }
        return current;
    }

    protected final StatsQueryExecutor resolveEffectiveStatsQueryExecutor() {
        StatsQueryExecutor current = statsQueryExecutor;
        if (current == null) {
            return null;
        }
        for (ResourceGovernanceInterceptor interceptor : getResourceGovernanceInterceptors()) {
            StatsQueryExecutor wrapped = interceptor.wrapStatsQueryExecutor(this, current);
            if (wrapped != null) {
                current = wrapped;
            }
        }
        return current;
    }

    protected final ResourceIntelligenceExecutor resolveEffectiveResourceIntelligenceExecutor() {
        return applyResourceIntelligenceExecutorInterceptors(resolveResourceIntelligenceExecutor());
    }

    private ResourceIntelligenceExecutor applyResourceIntelligenceExecutorInterceptors(
            @Nullable ResourceIntelligenceExecutor executor
    ) {
        if (executor == null) {
            return null;
        }
        ResourceIntelligenceExecutor current = executor;
        for (ResourceGovernanceInterceptor interceptor : getResourceGovernanceInterceptors()) {
            ResourceIntelligenceExecutor wrapped = interceptor.wrapResourceIntelligenceExecutor(this, current);
            if (wrapped != null) {
                current = wrapped;
            }
        }
        return current;
    }

    private ResourceIntelligenceExecutor adaptStochasticOrchestrator(
            StochasticSimulationOrchestrator orchestrator,
            @Nullable AnchorScenarioRevalidator revalidator,
            StochasticRevalidationPolicy policy
    ) {
        return new ResourceIntelligenceExecutor() {
            @Override
            public InferenceResponse executeInference(
                    String resourceKey,
                    InferenceRequest request,
                    TabularFrameSource frameSource
            ) {
                throw new UnsupportedOperationException("Inference is not supported by stochastic orchestrator adapter");
            }

            @Override
            public AnomalyScanResponse executeAnomalyScan(
                    String resourceKey,
                    AnomalyScanRequest request,
                    TabularFrameSource frameSource
            ) {
                throw new UnsupportedOperationException("Anomaly scan is not supported by stochastic orchestrator adapter");
            }

            @Override
            public StochasticSimulationResponse executeStochasticSimulation(
                    String resourceKey,
                    StochasticSimulationRequest request
            ) {
                return orchestrator.executeStochasticSimulation(resourceKey, request, revalidator, policy);
            }

            @Override
            public IntelligenceJobReceipt submitStochasticSimulationJob(
                    String resourceKey,
                    StochasticSimulationRequest request
            ) {
                return orchestrator.submitStochasticSimulationJob(resourceKey, request, revalidator, policy);
            }

            @Override
            public Optional<IntelligenceJobReceipt> getJob(String jobId) {
                return Optional.empty();
            }
        };
    }

    private ResourceIntelligenceExecutor adaptCounterfactualOrchestrator(
            CounterfactualSearchOrchestrator orchestrator,
            @Nullable CounterfactualRuleValidator validator
    ) {
        return new ResourceIntelligenceExecutor() {
            @Override
            public InferenceResponse executeInference(
                    String resourceKey,
                    InferenceRequest request,
                    TabularFrameSource frameSource
            ) {
                throw new UnsupportedOperationException("Inference is not supported by counterfactual orchestrator adapter");
            }

            @Override
            public AnomalyScanResponse executeAnomalyScan(
                    String resourceKey,
                    AnomalyScanRequest request,
                    TabularFrameSource frameSource
            ) {
                throw new UnsupportedOperationException("Anomaly scan is not supported by counterfactual orchestrator adapter");
            }

            @Override
            public CounterfactualResponse executeCounterfactualSearch(
                    String resourceKey,
                    CounterfactualRequest request
            ) {
                return orchestrator.executeCounterfactualSearch(resourceKey, request, validator);
            }

            @Override
            public IntelligenceJobReceipt submitCounterfactualJob(
                    String resourceKey,
                    CounterfactualRequest request
            ) {
                return orchestrator.submitCounterfactualJob(resourceKey, request, validator);
            }

            @Override
            public Optional<IntelligenceJobReceipt> getJob(String jobId) {
                return Optional.empty();
            }
        };
    }

    private Sort safeDefaultSort() {
        Sort defaultSort = getDefaultSort();
        return defaultSort != null ? defaultSort : Sort.unsorted();
    }

    private Sort resolveEffectiveFilterSort(@Nullable Pageable pageable) {
        if (pageable != null && pageable.getSort() != null && pageable.getSort().isSorted()) {
            return pageable.getSort();
        }
        return (pageable != null && pageable.isPaged()) ? safeDefaultSort() : Sort.unsorted();
    }

    private <T> T executeWithFilterInterceptors(
            String operation,
            Object filterPayload,
            @Nullable Pageable pageable,
            Sort sort,
            Supplier<T> invocation
    ) {
        List<ResourceGovernanceInterceptor> interceptors = getResourceGovernanceInterceptors();
        if (interceptors.isEmpty()) {
            return invocation.get();
        }
        Supplier<T> chain = invocation;
        for (int i = interceptors.size() - 1; i >= 0; i--) {
            ResourceGovernanceInterceptor interceptor = interceptors.get(i);
            Supplier<T> next = chain;
            chain = () -> interceptor.executeFilter(this, operation, filterPayload, pageable, sort, next);
        }
        return chain.get();
    }

    private <T> T executeWithOptionsInterceptors(
            String operation,
            Object filterPayload,
            Sort sort,
            Supplier<T> invocation
    ) {
        List<ResourceGovernanceInterceptor> interceptors = getResourceGovernanceInterceptors();
        if (interceptors.isEmpty()) {
            return invocation.get();
        }
        Supplier<T> chain = invocation;
        for (int i = interceptors.size() - 1; i >= 0; i--) {
            ResourceGovernanceInterceptor interceptor = interceptors.get(i);
            Supplier<T> next = chain;
            chain = () -> interceptor.executeOptions(this, operation, filterPayload, sort, next);
        }
        return chain.get();
    }

    private <T> T executeWithOptionSourceInterceptors(
            OptionSourceDescriptor descriptor,
            OptionSourceOperation operation,
            Object filterPayload,
            Sort sort,
            Supplier<T> invocation
    ) {
        List<ResourceGovernanceInterceptor> interceptors = getResourceGovernanceInterceptors();
        if (interceptors.isEmpty()) {
            return invocation.get();
        }
        Supplier<T> chain = invocation;
        for (int i = interceptors.size() - 1; i >= 0; i--) {
            ResourceGovernanceInterceptor interceptor = interceptors.get(i);
            Supplier<T> next = chain;
            chain = () -> interceptor.executeOptionSource(this, descriptor, operation, filterPayload, sort, next);
        }
        return chain.get();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OptionDTO<ID>> filterOptions(FilterDTO filter, Pageable pageable) {
        Sort effectiveSort = (pageable != null && pageable.getSort().isSorted())
                ? pageable.getSort()
                : (pageable != null && pageable.isPaged() ? getDefaultSort() : Sort.unsorted());
        return executeWithOptionsInterceptors("filterOptions", filter, effectiveSort, () -> {
            Page<E> page = filterEntities(filter, pageable);
            List<E> entities = page.getContent().stream().map(this::unproxyEntity).toList();
            enforceEntitiesAccessAllowed(entities, AccessMode.READ);
            List<OptionDTO<ID>> rawOptions = entities.stream()
                    .map(getOptionMapper()::toOption)
                    .toList();
            List<OptionDTO<ID>> governedOptions = applyOptionsGovernance(entities, rawOptions, "filterOptions");
            return new PageImpl<>(governedOptions, page.getPageable(), page.getTotalElements());
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<OptionDTO<ID>> byIdsOptions(Collection<ID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return executeWithOptionsInterceptors("byIdsOptions", null, Sort.unsorted(), () -> {
            List<E> entities = findEntitiesById(ids).stream().map(this::unproxyEntity).toList();
            List<OptionDTO<ID>> rawOptions = entities.stream()
                    .map(getOptionMapper()::toOption)
                    .toList();
            List<OptionDTO<ID>> list = applyOptionsGovernance(entities, rawOptions, "byIdsOptions");
            Map<ID, OptionDTO<ID>> byId = list.stream()
                    .collect(Collectors.toMap(OptionDTO::id, Function.identity(), (left, right) -> left));
            return ids.stream().map(byId::get).filter(Objects::nonNull).toList();
        });
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OptionDTO<Object>> filterOptionSourceOptions(
            String sourceKey,
            OptionSourceFilterRequest<FilterDTO> request,
            Pageable pageable
    ) {
        return filterOptionSourceOptions(sourceKey, request, pageable, null);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OptionDTO<Object>> filterOptionSourceOptions(
            String sourceKey,
            OptionSourceFilterRequest<FilterDTO> request,
            Pageable pageable,
            Object providerFilterPayload
    ) {
        if (optionSourceQueryExecutor == null) {
            resolveOptionSource(sourceKey);
            throw new UnsupportedOperationException("Option source options not implemented: " + sourceKey);
        }
        OptionSourceDescriptor descriptor = resolveEffectiveOptionSource(sourceKey);
        FilterDTO effectiveFilter = normalizeOptionSourceFilter(
                descriptor,
                OptionSourceOperation.FILTER,
                sanitizeFilter(request == null ? null : request.filter(), descriptor)
        );
        Object filterPayload = providerFilterPayload == null ? effectiveFilter : providerFilterPayload;
        Sort sort = pageable != null ? pageable.getSort() : null;
        return executeWithOptionSourceInterceptors(
                descriptor,
                OptionSourceOperation.FILTER,
                filterPayload,
                sort,
                () -> {
                    GenericSpecification<E> specification = effectiveFilter == null
                            ? null
                            : buildResourceSpecification(effectiveFilter, pageable);
                    OptionSourceQueryExecutor effectiveExecutor = resolveEffectiveOptionSourceQueryExecutor();
                    return effectiveExecutor.filterOptions(
                            entityManager,
                            entityClass,
                            resolveEffectiveFilterAccessScope().specification()
                                    .and(specification == null ? null : specification.spec()),
                            filterPayload,
                            descriptor,
                            request == null ? null : request.search(),
                            request == null ? null : request.searchStrategy(),
                            request == null ? List.of() : request.filters(),
                            request == null ? null : request.sort(),
                            pageable,
                            request == null ? List.of() : request.includeIds()
                    );
                }
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<OptionDTO<Object>> byIdsOptionSourceOptions(String sourceKey, Collection<Object> ids) {
        Collection<Object> safeIds = ids == null ? List.of() : ids.stream().filter(Objects::nonNull).toList();
        return byIdsOptionSourceOptions(sourceKey, new OptionSourceByIdsRequest<>(null, List.of(), safeIds), null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OptionDTO<Object>> byIdsOptionSourceOptions(
            String sourceKey,
            OptionSourceByIdsRequest<FilterDTO> request
    ) {
        return byIdsOptionSourceOptions(sourceKey, request, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OptionDTO<Object>> byIdsOptionSourceOptions(
            String sourceKey,
            OptionSourceByIdsRequest<FilterDTO> request,
            Object providerFilterPayload
    ) {
        if (optionSourceQueryExecutor == null) {
            resolveOptionSource(sourceKey);
            throw new UnsupportedOperationException("Option source by-ids not implemented: " + sourceKey);
        }
        OptionSourceDescriptor descriptor = resolveEffectiveOptionSource(sourceKey);
        FilterDTO effectiveFilter = normalizeOptionSourceFilter(
                descriptor,
                OptionSourceOperation.BY_IDS,
                sanitizeFilter(request == null ? null : request.filter(), descriptor)
        );
        Object filterPayload = providerFilterPayload == null ? effectiveFilter : providerFilterPayload;
        return executeWithOptionSourceInterceptors(
                descriptor,
                OptionSourceOperation.BY_IDS,
                filterPayload,
                Sort.unsorted(),
                () -> {
                    GenericSpecification<E> specification = effectiveFilter == null
                            ? null
                            : buildResourceSpecification(effectiveFilter, Pageable.unpaged());
                    OptionSourceQueryExecutor effectiveExecutor = resolveEffectiveOptionSourceQueryExecutor();
                    return effectiveExecutor.byIdsOptions(
                            entityManager,
                            entityClass,
                            resolveEffectiveFilterAccessScope().specification()
                                    .and(specification == null ? null : specification.spec()),
                            filterPayload,
                            descriptor,
                            request == null ? List.of() : request.filters(),
                            request == null ? List.of() : request.ids()
                    );
                }
        );
    }

    @Override
    @Transactional(readOnly = true)
    public GroupByStatsResponse groupByStats(GroupByStatsRequest<FilterDTO> request) {
        StatsProperties properties = statsProperties != null ? statsProperties : StatsProperties.defaults();
        if (!properties.enabled() || statsQueryExecutor == null || statsEligibility == null) {
            throw new UnsupportedOperationException("Group-by stats not implemented");
        }
        StatsFieldRegistry effectiveRegistry = resolveEffectiveStatsFieldRegistry();
        StatsSupportConfig statsConfig = resolveStatsSupportConfig(effectiveRegistry);
        if (statsConfig.groupBy() == StatsSupportMode.DISABLED
                || effectiveRegistry.descriptors().isEmpty()
                || effectiveRegistry.descriptors().stream().noneMatch(StatsFieldDescriptor::groupByEligible)) {
            throw new UnsupportedOperationException("Group-by stats not implemented");
        }

        List<ResolvedStatsDimension> dimensions = statsEligibility.validateGroupByDimensions(
                request,
                effectiveRegistry,
                properties.maxBuckets(),
                properties.maxDimensions(),
                properties.maxCells(),
                properties.maxComparisonPeriodDays()
        );
        List<ResolvedStatsMetric> resolvedMetrics = resolveMetrics(request.effectiveMetrics(), "group-by", effectiveRegistry);
        Specification<E> specification = resolveResourceFilterQuery(request.filter(), Pageable.unpaged()).effectiveSpecification();
        ComparisonPeriodWindow window = resolveGroupByWindow(request, dimensions, properties.maxComparisonPeriodDays());
        if (window != null) {
            StatsFieldDescriptor periodDescriptor = resolveGroupByPeriodDescriptor(request, dimensions, effectiveRegistry);
            specification = specification.and(ComparisonPeriodSpecifications.forPeriod(
                    periodDescriptor.keyPropertyPath(),
                    window.from(),
                    window.to(),
                    window.timezone()
            ));
        }
        StatsQueryExecutor effectiveExecutor = resolveEffectiveStatsQueryExecutor();
        GroupByStatsResponse response = effectiveExecutor.executeGroupBy(
                entityManager,
                entityClass,
                specification,
                dimensions,
                resolvedMetrics,
                request,
                window,
                properties.maxBuckets(),
                properties.maxCells(),
                properties.defaultMinBucketCount(),
                properties.maxInMemorySampleRows()
        );
        return enrichGroupByLabels(response, dimensions);
    }

    @Override
    @Transactional(readOnly = true)
    public HierarchyStatsResponse hierarchyStats(HierarchyStatsRequest<FilterDTO> request) {
        StatsProperties properties = statsProperties != null ? statsProperties : StatsProperties.defaults();
        if (!properties.enabled() || statsQueryExecutor == null || statsEligibility == null) {
            throw new UnsupportedOperationException("Hierarchy stats not implemented");
        }
        StatsFieldRegistry effectiveRegistry = resolveEffectiveStatsFieldRegistry();
        StatsSupportConfig statsConfig = resolveStatsSupportConfig(effectiveRegistry);
        if (statsConfig.hierarchy() == StatsSupportMode.DISABLED || effectiveRegistry.descriptors().isEmpty()) {
            throw new UnsupportedOperationException("Hierarchy stats not implemented");
        }
        if (request == null) {
            throw new IllegalArgumentException("Hierarchy stats request must not be null");
        }

        HierarchyStatsMode mode = request.effectiveMode();
        List<StatsFieldDescriptor> dimensionDescriptors = new ArrayList<>();
        StatsFieldDescriptor idDescriptor = null;
        StatsFieldDescriptor parentDescriptor = null;
        if (mode == HierarchyStatsMode.DIMENSIONS) {
            List<String> dims = request.effectiveDimensions();
            if (dims.size() < 2) {
                throw new IllegalArgumentException("Hierarchy DIMENSIONS mode requires at least 2 dimensions");
            }
            if (dims.size() > properties.maxHierarchyDepth()) {
                throw new IllegalArgumentException("Hierarchy dimensions exceed maxHierarchyDepth: " + properties.maxHierarchyDepth());
            }
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (String dimField : dims) {
                if (!seen.add(dimField)) {
                    throw new IllegalArgumentException("Duplicate hierarchy dimension: " + dimField);
                }
                StatsFieldDescriptor descriptor = effectiveRegistry.resolve(dimField).orElseThrow(() ->
                        new IllegalArgumentException("Hierarchy dimension is not registered in StatsFieldRegistry: " + dimField));
                if (!descriptor.groupByEligible()) {
                    throw new IllegalArgumentException("Hierarchy dimension is not groupByEligible: " + dimField);
                }
                dimensionDescriptors.add(descriptor);
            }
        } else {
            String idField = request.idField() == null ? "" : request.idField().trim();
            String parentField = request.parentField() == null ? "" : request.parentField().trim();
            if (parentField.isEmpty()) {
                Class<?> dtoClass = org.springframework.core.ResolvableType
                        .forClass(getClass())
                        .as(AbstractBaseQueryResourceService.class)
                        .getGeneric(1)
                        .resolve();
                org.praxisplatform.uischema.annotation.ResourceHierarchy hierarchyAnnotation =
                        dtoClass != null
                                ? AnnotatedElementUtils.findMergedAnnotation(
                                        dtoClass,
                                        org.praxisplatform.uischema.annotation.ResourceHierarchy.class)
                                : null;
                if (hierarchyAnnotation == null && getEntityClass() != null) {
                    hierarchyAnnotation = AnnotatedElementUtils.findMergedAnnotation(
                            getEntityClass(),
                            org.praxisplatform.uischema.annotation.ResourceHierarchy.class);
                }
                if (hierarchyAnnotation != null && hierarchyAnnotation.parentField() != null) {
                    parentField = hierarchyAnnotation.parentField().trim();
                }
            }
            if (idField.isEmpty() && effectiveRegistry.resolve("id").isPresent()) {
                idField = "id";
            }
            if (idField.isEmpty() || parentField.isEmpty()) {
                throw new IllegalArgumentException("Hierarchy ADJACENCY mode requires idField and parentField");
            }
            final String resolvedIdField = idField;
            final String resolvedParentField = parentField;
            idDescriptor = effectiveRegistry.resolve(resolvedIdField).orElseThrow(() ->
                    new IllegalArgumentException("Hierarchy idField is not registered in StatsFieldRegistry: " + resolvedIdField));
            parentDescriptor = effectiveRegistry.resolve(resolvedParentField).orElseThrow(() ->
                    new IllegalArgumentException("Hierarchy parentField is not registered in StatsFieldRegistry: " + resolvedParentField));
            if (!idDescriptor.groupByEligible() || !parentDescriptor.groupByEligible()) {
                throw new IllegalArgumentException("Hierarchy ADJACENCY idField and parentField must be groupByEligible");
            }
        }

        List<StatsMetricRequest> requestedMetrics = request.effectiveMetrics();
        if (requestedMetrics.isEmpty()) {
            requestedMetrics = List.of(new StatsMetricRequest(StatsMetric.COUNT, null, "count"));
        }
        List<ResolvedStatsMetric> resolvedMetrics = resolveMetrics(requestedMetrics, "hierarchy", effectiveRegistry);
        Specification<E> specification = resolveResourceFilterQuery(request.filter(), Pageable.unpaged()).effectiveSpecification();
        StatsQueryExecutor effectiveExecutor = resolveEffectiveStatsQueryExecutor();
        return effectiveExecutor.executeHierarchy(
                entityManager,
                entityClass,
                specification,
                List.copyOf(dimensionDescriptors),
                idDescriptor,
                parentDescriptor,
                resolvedMetrics,
                request,
                properties.maxHierarchyDepth(),
                properties.maxHierarchyNodes(),
                properties.defaultMinBucketCount(),
                properties.maxInMemorySampleRows()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public FlowStatsResponse flowStats(FlowStatsRequest<FilterDTO> request) {
        StatsProperties properties = statsProperties != null ? statsProperties : StatsProperties.defaults();
        if (!properties.enabled() || statsQueryExecutor == null || statsEligibility == null) {
            throw new UnsupportedOperationException("Flow stats not implemented");
        }
        StatsFieldRegistry effectiveRegistry = resolveEffectiveStatsFieldRegistry();
        StatsSupportConfig statsConfig = resolveStatsSupportConfig(effectiveRegistry);
        if (statsConfig.flow() == StatsSupportMode.DISABLED || effectiveRegistry.descriptors().isEmpty()) {
            throw new UnsupportedOperationException("Flow stats not implemented");
        }
        if (request == null) {
            throw new IllegalArgumentException("Flow stats request must not be null");
        }

        FlowStatsMode mode = request.effectiveMode();
        StatsFieldDescriptor sourceDescriptor = null;
        StatsFieldDescriptor targetDescriptor = null;
        List<StatsFieldDescriptor> stageDescriptors = new ArrayList<>();
        if (mode == FlowStatsMode.PAIR) {
            String sourceField = request.sourceField() == null ? "" : request.sourceField().trim();
            String targetField = request.targetField() == null ? "" : request.targetField().trim();
            if (sourceField.isEmpty() || targetField.isEmpty()) {
                throw new IllegalArgumentException("Flow PAIR mode requires sourceField and targetField");
            }
            sourceDescriptor = effectiveRegistry.resolve(sourceField).orElseThrow(() ->
                    new IllegalArgumentException("Flow sourceField is not registered in StatsFieldRegistry: " + sourceField));
            targetDescriptor = effectiveRegistry.resolve(targetField).orElseThrow(() ->
                    new IllegalArgumentException("Flow targetField is not registered in StatsFieldRegistry: " + targetField));
            if (!sourceDescriptor.groupByEligible() || !targetDescriptor.groupByEligible()) {
                throw new IllegalArgumentException("Flow sourceField and targetField must be groupByEligible");
            }
        } else {
            List<String> stages = request.effectiveStages();
            if (stages.size() < 2) {
                throw new IllegalArgumentException("Flow STAGES mode requires at least 2 stages");
            }
            if (stages.size() > properties.maxFlowStages()) {
                throw new IllegalArgumentException("Flow stages exceed maxFlowStages: " + properties.maxFlowStages());
            }
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (String stageField : stages) {
                if (!seen.add(stageField)) {
                    throw new IllegalArgumentException("Duplicate flow stage field: " + stageField);
                }
                StatsFieldDescriptor descriptor = effectiveRegistry.resolve(stageField).orElseThrow(() ->
                        new IllegalArgumentException("Flow stage field is not registered in StatsFieldRegistry: " + stageField));
                if (!descriptor.groupByEligible()) {
                    throw new IllegalArgumentException("Flow stage field is not groupByEligible: " + stageField);
                }
                stageDescriptors.add(descriptor);
            }
        }

        List<StatsMetricRequest> requestedMetrics = request.effectiveMetrics();
        if (requestedMetrics.isEmpty()) {
            requestedMetrics = List.of(new StatsMetricRequest(StatsMetric.COUNT, null, "count"));
        }
        List<ResolvedStatsMetric> resolvedMetrics = resolveMetrics(requestedMetrics, "flow", effectiveRegistry);
        Specification<E> specification = resolveResourceFilterQuery(request.filter(), Pageable.unpaged()).effectiveSpecification();
        StatsQueryExecutor effectiveExecutor = resolveEffectiveStatsQueryExecutor();
        return effectiveExecutor.executeFlow(
                entityManager,
                entityClass,
                specification,
                sourceDescriptor,
                targetDescriptor,
                List.copyOf(stageDescriptors),
                resolvedMetrics,
                request,
                properties.maxFlowStages(),
                properties.maxFlowLinks(),
                properties.defaultMinBucketCount(),
                properties.maxInMemorySampleRows()
        );
    }

    private ComparisonPeriodWindow resolveGroupByWindow(
            GroupByStatsRequest<FilterDTO> request,
            List<ResolvedStatsDimension> dimensions,
            int maxPeriodDays
    ) {
        if (!request.hasTemporalWindow()) {
            return null;
        }
        if (request.periodPreset() != null) {
            ResolvedComparisonPeriod resolved = new ComparisonPeriodResolver(
                    statsClock == null ? Clock.systemUTC() : statsClock
            ).resolve(new ComparisonPeriodRequest(
                    request.periodPreset(),
                    null,
                    null,
                    request.timezone(),
                    ComparisonPeriodMode.PREVIOUS_ALIGNED
            ));
            long days = java.time.temporal.ChronoUnit.DAYS.between(resolved.currentFrom(), resolved.currentTo()) + 1;
            if (days > maxPeriodDays) {
                throw new IllegalArgumentException("Maximum stats period exceeded: " + maxPeriodDays + " days.");
            }
            return new ComparisonPeriodWindow(resolved.currentFrom(), resolved.currentTo(), resolved.timezone());
        }
        java.time.ZoneId zone = java.time.ZoneId.of(request.timezone().trim());
        long days = java.time.temporal.ChronoUnit.DAYS.between(request.from(), request.to()) + 1;
        if (days > maxPeriodDays) {
            throw new IllegalArgumentException("Maximum stats period exceeded: " + maxPeriodDays + " days.");
        }
        return new ComparisonPeriodWindow(request.from(), request.to(), zone.getId());
    }

    private StatsFieldDescriptor resolveGroupByPeriodDescriptor(
            GroupByStatsRequest<FilterDTO> request,
            List<ResolvedStatsDimension> dimensions,
            StatsFieldRegistry effectiveRegistry
    ) {
        if (request.periodField() != null && !request.periodField().isBlank()) {
            return effectiveRegistry.resolve(request.periodField().trim())
                    .orElseThrow(() -> new IllegalArgumentException("Stats period field is not allowed: " + request.periodField()));
        }
        return dimensions.stream()
                .map(ResolvedStatsDimension::descriptor)
                .filter(descriptor -> descriptor.timeSeriesEligible() && !descriptor.isTemporalInterval())
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Stats group-by with temporal window requires a temporal dimension or explicit periodField."
                ));
    }

    @Override
    @Transactional(readOnly = true)
    public TimeSeriesStatsResponse timeSeriesStats(TimeSeriesStatsRequest<FilterDTO> request) {
        StatsProperties properties = statsProperties != null ? statsProperties : StatsProperties.defaults();
        if (!properties.enabled() || statsQueryExecutor == null || statsEligibility == null) {
            throw new UnsupportedOperationException("Time-series stats not implemented");
        }
        StatsFieldRegistry effectiveRegistry = resolveEffectiveStatsFieldRegistry();
        StatsSupportConfig statsConfig = resolveStatsSupportConfig(effectiveRegistry);
        if (statsConfig.timeSeries() == StatsSupportMode.DISABLED
                || effectiveRegistry.descriptors().isEmpty()
                || effectiveRegistry.descriptors().stream().noneMatch(StatsFieldDescriptor::timeSeriesEligible)) {
            throw new UnsupportedOperationException("Time-series stats not implemented");
        }

        Clock effectiveClock = statsClock == null ? Clock.systemUTC() : statsClock;
        StatsFieldDescriptor descriptor = statsEligibility.validateTimeSeries(
                request,
                effectiveRegistry,
                properties.maxSeriesPoints(),
                properties.maxTimeSeriesWindowDays(),
                properties.maxTimeSeriesWindowWeeks(),
                properties.maxTimeSeriesWindowMonths(),
                effectiveClock
        );
        TimeSeriesStatsRequest<FilterDTO> effectiveRequest = request;
        if (request.rollingWindow() != null) {
            java.time.ZoneId effectiveZone = (request.timezone() == null || request.timezone().isBlank())
                    ? java.time.ZoneOffset.UTC
                    : java.time.ZoneId.of(request.timezone().trim());
            java.time.LocalDate[] bounds = StatsEligibility.resolveRollingWindow(
                    request.rollingWindow(),
                    effectiveZone,
                    effectiveClock
            );
            effectiveRequest = new TimeSeriesStatsRequest<>(
                    request.filter(),
                    request.field(),
                    request.granularity(),
                    request.metric(),
                    bounds[0],
                    bounds[1],
                    request.fillGaps(),
                    request.metrics(),
                    request.timezone(),
                    request.rollingWindow()
            );
        }
        List<ResolvedStatsMetric> resolvedMetrics = resolveMetrics(effectiveRequest.effectiveMetrics(), "time-series", effectiveRegistry);
        Specification<E> specification = resolveResourceFilterQuery(effectiveRequest.filter(), Pageable.unpaged()).effectiveSpecification();
        StatsQueryExecutor effectiveExecutor = resolveEffectiveStatsQueryExecutor();
        return effectiveExecutor.executeTimeSeries(
                entityManager,
                entityClass,
                specification,
                descriptor,
                resolvedMetrics,
                effectiveRequest,
                properties.maxSeriesPoints(),
                properties.maxTimeSeriesWindowDays(),
                properties.defaultMinBucketCount(),
                properties.maxInMemorySampleRows()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public DistributionStatsResponse distributionStats(DistributionStatsRequest<FilterDTO> request) {
        StatsProperties properties = statsProperties != null ? statsProperties : StatsProperties.defaults();
        if (!properties.enabled() || statsQueryExecutor == null || statsEligibility == null) {
            throw new UnsupportedOperationException("Distribution stats not implemented");
        }
        StatsFieldRegistry effectiveRegistry = resolveEffectiveStatsFieldRegistry();
        StatsSupportConfig statsConfig = resolveStatsSupportConfig(effectiveRegistry);
        if (statsConfig.distribution() == StatsSupportMode.DISABLED
                || effectiveRegistry.descriptors().isEmpty()
                || effectiveRegistry.descriptors().stream().noneMatch(d ->
                        d.distributionTermsEligible() || d.distributionHistogramEligible())) {
            throw new UnsupportedOperationException("Distribution stats not implemented");
        }

        StatsFieldDescriptor descriptor = statsEligibility.validateDistribution(
                request,
                effectiveRegistry,
                properties.maxBuckets()
        );
        StatsFieldDescriptor metricDescriptor = request.mode() == org.praxisplatform.uischema.stats.DistributionMode.TERMS
                ? statsEligibility.resolveMetricField(request.metric(), effectiveRegistry, "distribution")
                : null;
        Specification<E> specification = resolveResourceFilterQuery(request.filter(), Pageable.unpaged()).effectiveSpecification();
        StatsQueryExecutor effectiveExecutor = resolveEffectiveStatsQueryExecutor();
        return effectiveExecutor.executeDistribution(
                entityManager,
                entityClass,
                specification,
                descriptor,
                metricDescriptor,
                request,
                properties.maxBuckets(),
                properties.defaultMinBucketCount(),
                properties.maxInMemorySampleRows()
        );
    }

    @Override
    public InferenceResponse inferenceStats(InferenceStatsRequest<FilterDTO> request) {
        StatsProperties properties = statsProperties != null ? statsProperties : StatsProperties.defaults();
        if (!properties.enabled() || statsEligibility == null) {
            throw new UnsupportedOperationException("Statistical inference not implemented");
        }
        StatsFieldRegistry effectiveRegistry = resolveEffectiveStatsFieldRegistry();
        StatsSupportConfig statsConfig = resolveStatsSupportConfig(effectiveRegistry);
        if (statsConfig.inference() == StatsSupportMode.DISABLED
                || effectiveRegistry.descriptors().isEmpty()) {
            throw new UnsupportedOperationException("Statistical inference not implemented");
        }
        if (request == null) {
            throw new IllegalArgumentException("Inference request must not be null.");
        }
        StatsEligibility.ResolvedInferenceFields resolved = statsEligibility.validateInference(
                request,
                effectiveRegistry,
                properties.defaultMinBucketCount()
        );
        ResourceIntelligenceExecutor executor = resolveEffectiveResourceIntelligenceExecutor();
        if (executor == null) {
            throw new IntelligenceExecutionException(
                    IntelligenceErrorCode.INTELLIGENCE_ENGINE_UNAVAILABLE,
                    "Resource intelligence executor is not configured."
            );
        }
        String resourceKey = resolveEffectiveIntelligenceResourceKey();
        InferenceRequest contractRequest = request.toInferenceRequest(resourceKey, resolved.effectiveMinBucketCount());
        Specification<E> specification = resolveResourceFilterQuery(request.filter(), Pageable.unpaged())
                .effectiveSpecification();
        TabularFrameSource frameSource = buildInferenceTabularFrameSource(
                contractRequest.datasetKey(),
                specification,
                resolved,
                properties.maxInMemorySampleRows()
        );
        return executor.executeInference(resourceKey, contractRequest, frameSource);
    }

    @Override
    public AnomalyScanResponse anomalyScanStats(AnomalyScanStatsRequest<FilterDTO> request) {
        StatsProperties properties = statsProperties != null ? statsProperties : StatsProperties.defaults();
        if (!properties.enabled() || statsEligibility == null) {
            throw new UnsupportedOperationException("Anomaly scan stats not implemented");
        }
        StatsFieldRegistry effectiveRegistry = resolveEffectiveStatsFieldRegistry();
        StatsSupportConfig statsConfig = resolveStatsSupportConfig(effectiveRegistry);
        if (statsConfig.anomaly() == StatsSupportMode.DISABLED
                || effectiveRegistry.descriptors().isEmpty()) {
            throw new UnsupportedOperationException("Anomaly scan stats not implemented");
        }
        if (request == null) {
            throw new IllegalArgumentException("Anomaly scan request must not be null.");
        }
        StatsEligibility.ResolvedAnomalyColumns resolved = statsEligibility.validateAnomalyScan(
                request,
                effectiveRegistry,
                properties.defaultMinBucketCount()
        );
        ResourceIntelligenceExecutor executor = resolveEffectiveResourceIntelligenceExecutor();
        if (executor == null) {
            throw new IntelligenceExecutionException(
                    IntelligenceErrorCode.INTELLIGENCE_ENGINE_UNAVAILABLE,
                    "Resource intelligence executor is not configured."
            );
        }
        String resourceKey = resolveEffectiveIntelligenceResourceKey();
        AnomalyScanRequest contractRequest = request.toAnomalyScanRequest(resourceKey, resolved.effectiveMinBucketCount());
        Specification<E> specification = resolveResourceFilterQuery(request.filter(), Pageable.unpaged())
                .effectiveSpecification();
        TabularFrameSource frameSource = buildAnomalyTabularFrameSource(
                contractRequest.datasetKey(),
                specification,
                resolved,
                properties.maxInMemorySampleRows()
        );
        return executor.executeAnomalyScan(resourceKey, contractRequest, frameSource);
    }

    @Nullable
    protected List<SimulationModelPoint> resolveSimulationModelPoints(
            StochasticSimulationStatsRequest<FilterDTO> request,
            Specification<E> effectiveSpecification
    ) {
        return null;
    }

    protected CounterfactualStatsRequest<FilterDTO> resolveCounterfactualRequest(
            CounterfactualStatsRequest<FilterDTO> request,
            Specification<E> effectiveSpecification
    ) {
        return request;
    }

    protected AnchorScenarioRevalidator resolveAnchorScenarioRevalidator() {
        return null;
    }

    protected double getAnchorRevalidationTolerancePct() {
        return 0.02d;
    }

    @Nullable
    protected Boolean getFailOnAnchorDriftExceeded() {
        return null;
    }

    private void assertFilterAccessScopeNotDenied() {
        if (resolveEffectiveFilterAccessScope().mode() == ResourceFilterAccessScope.Mode.DENIED) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied to resource filter scope.");
        }
    }

    @Nullable
    private String resolveIntelligenceCorrelationId(@Nullable String requestId) {
        if (requestId != null && !requestId.isBlank()) {
            return requestId.trim();
        }
        String headerCorrelation = MDC.get("X-Correlation-ID");
        if (headerCorrelation != null && !headerCorrelation.isBlank()) {
            return headerCorrelation.trim();
        }
        String mdcCorrelation = MDC.get("correlationId");
        return (mdcCorrelation != null && !mdcCorrelation.isBlank()) ? mdcCorrelation.trim() : null;
    }

    private <T> T executeInShortReadOnlyStatsTx(Supplier<T> action) {
        TransactionTemplate txTemplate = resolveReadOnlyStatsTransactionTemplate();
        if (txTemplate != null) {
            return txTemplate.execute(status -> action.get());
        }
        return action.get();
    }

    @Override
    public StochasticSimulationResponse stochasticSimulationStats(
            StochasticSimulationStatsRequest<FilterDTO> request
    ) {
        StatsProperties properties = statsProperties != null ? statsProperties : StatsProperties.defaults();
        StatsSupportMode mode = resolveSimulationSupportMode();
        if (!properties.enabled() || mode == StatsSupportMode.DISABLED) {
            throw new UnsupportedOperationException("Stochastic simulation not implemented");
        }
        assertFilterAccessScopeNotDenied();
        if (request == null) {
            throw new IllegalArgumentException("Stochastic simulation request must not be null.");
        }
        if (request.minBucketCount() != null && request.minBucketCount() < 1) {
            throw new IllegalArgumentException("minBucketCount must be >= 1.");
        }
        String callerCorrelationId = resolveIntelligenceCorrelationId(request.requestId());
        int requestedMinBucket = request.minBucketCount() == null ? 1 : request.minBucketCount();
        int effectiveMinBucket = Math.max(1, Math.max(properties.defaultMinBucketCount(), requestedMinBucket));
        Specification<E> specification = resolveResourceFilterQuery(request.filter(), Pageable.unpaged())
                .effectiveSpecification();
        List<SimulationModelPoint> modelPoints = executeInShortReadOnlyStatsTx(
                () -> resolveSimulationModelPoints(request, specification)
        );
        if (modelPoints != null && modelPoints.isEmpty()) {
            throw new IntelligenceExecutionException(
                    IntelligenceErrorCode.INSUFFICIENT_SAMPLE_SIZE,
                    "Filtered resource scope produced no simulation model points.",
                    callerCorrelationId
            );
        }
        String resourceKey = resolveEffectiveIntelligenceResourceKey();
        StochasticSimulationRequest contractRequest = request.toStochasticSimulationRequest(
                resourceKey,
                effectiveMinBucket,
                modelPoints
        );
        AnchorScenarioRevalidator revalidator = resolveAnchorScenarioRevalidator();
        StochasticRevalidationPolicy policy = new StochasticRevalidationPolicy(
                getAnchorRevalidationTolerancePct(),
                getFailOnAnchorDriftExceeded()
        );
        StochasticSimulationOrchestrator orchestrator = resolveStochasticSimulationOrchestrator();
        if (orchestrator != null) {
            ResourceIntelligenceExecutor governedOrchestrator = applyResourceIntelligenceExecutorInterceptors(
                    adaptStochasticOrchestrator(orchestrator, revalidator, policy)
            );
            StochasticSimulationResponse response = governedOrchestrator.executeStochasticSimulation(
                    resourceKey,
                    contractRequest
            );
            if (response == null) {
                throw new IntelligenceExecutionException(
                        IntelligenceErrorCode.INTELLIGENCE_ENGINE_UNAVAILABLE,
                        "Stochastic simulation orchestrator returned a null response.",
                        callerCorrelationId
                );
            }
            String effectiveCorrelation = (response.provenance() != null && response.provenance().correlationId() != null)
                    ? response.provenance().correlationId()
                    : callerCorrelationId;
            if (revalidator != null && response.anchorScenarios() != null) {
                for (AnchorScenarioPoint anchor : response.anchorScenarios()) {
                    if (anchor.revalidationStatus() == AnchorRevalidationStatus.NOT_REVALIDATED) {
                        throw new IntelligenceExecutionException(
                                IntelligenceErrorCode.CONTRACT_VERSION_MISMATCH,
                                "Stochastic simulation orchestrator returned un-revalidated anchor scenario '"
                                        + anchor.anchorLabel() + "' while an AnchorScenarioRevalidator is configured.",
                                effectiveCorrelation
                        );
                    }
                }
            }
            return response;
        }
        ResourceIntelligenceExecutor executor = resolveEffectiveResourceIntelligenceExecutor();
        if (executor == null) {
            throw new IntelligenceExecutionException(
                    IntelligenceErrorCode.INTELLIGENCE_ENGINE_UNAVAILABLE,
                    "Resource intelligence executor is not configured.",
                    callerCorrelationId
            );
        }
        StochasticSimulationResponse raw = executor.executeStochasticSimulation(resourceKey, contractRequest);
        if (revalidator == null || raw.anchorScenarios().isEmpty()) {
            return raw;
        }
        return revalidateAnchorsInline(contractRequest, raw, revalidator, callerCorrelationId);
    }

    @Override
    public IntelligenceJobReceipt submitStochasticSimulationJob(
            StochasticSimulationStatsRequest<FilterDTO> request
    ) {
        StatsProperties properties = statsProperties != null ? statsProperties : StatsProperties.defaults();
        StatsSupportMode mode = resolveSimulationSupportMode();
        if (!properties.enabled() || mode == StatsSupportMode.DISABLED) {
            throw new UnsupportedOperationException("Asynchronous stochastic simulation not implemented");
        }
        assertFilterAccessScopeNotDenied();
        if (request == null) {
            throw new IllegalArgumentException("Stochastic simulation request must not be null.");
        }
        if (request.minBucketCount() != null && request.minBucketCount() < 1) {
            throw new IllegalArgumentException("minBucketCount must be >= 1.");
        }
        String callerCorrelationId = resolveIntelligenceCorrelationId(request.requestId());
        int requestedMinBucket = request.minBucketCount() == null ? 1 : request.minBucketCount();
        int effectiveMinBucket = Math.max(1, Math.max(properties.defaultMinBucketCount(), requestedMinBucket));
        Specification<E> specification = resolveResourceFilterQuery(request.filter(), Pageable.unpaged())
                .effectiveSpecification();
        List<SimulationModelPoint> modelPoints = executeInShortReadOnlyStatsTx(
                () -> resolveSimulationModelPoints(request, specification)
        );
        if (modelPoints != null && modelPoints.isEmpty()) {
            throw new IntelligenceExecutionException(
                    IntelligenceErrorCode.INSUFFICIENT_SAMPLE_SIZE,
                    "Filtered resource scope produced no simulation model points.",
                    callerCorrelationId
            );
        }
        String resourceKey = resolveEffectiveIntelligenceResourceKey();
        StochasticSimulationRequest contractRequest = request.toStochasticSimulationRequest(
                resourceKey,
                effectiveMinBucket,
                modelPoints
        );
        AnchorScenarioRevalidator revalidator = resolveAnchorScenarioRevalidator();
        StochasticRevalidationPolicy policy = new StochasticRevalidationPolicy(
                getAnchorRevalidationTolerancePct(),
                getFailOnAnchorDriftExceeded()
        );
        StochasticSimulationOrchestrator orchestrator = resolveStochasticSimulationOrchestrator();
        if (orchestrator != null) {
            ResourceIntelligenceExecutor governedOrchestrator = applyResourceIntelligenceExecutorInterceptors(
                    adaptStochasticOrchestrator(orchestrator, revalidator, policy)
            );
            return governedOrchestrator.submitStochasticSimulationJob(resourceKey, contractRequest);
        }
        if (revalidator != null) {
            throw new UnsupportedOperationException(
                    "Governed async two-layer stochastic simulation requires a StochasticSimulationOrchestrator bean"
            );
        }
        ResourceIntelligenceExecutor executor = resolveEffectiveResourceIntelligenceExecutor();
        if (executor == null) {
            throw new IntelligenceExecutionException(
                    IntelligenceErrorCode.INTELLIGENCE_ENGINE_UNAVAILABLE,
                    "Resource intelligence executor is not configured.",
                    callerCorrelationId
            );
        }
        return executor.submitStochasticSimulationJob(resourceKey, contractRequest);
    }

    @Override
    public CounterfactualResponse counterfactualStats(CounterfactualStatsRequest<FilterDTO> request) {
        StatsProperties properties = statsProperties != null ? statsProperties : StatsProperties.defaults();
        StatsSupportMode mode = resolveCounterfactualSupportMode();
        if (!properties.enabled() || mode == StatsSupportMode.DISABLED) {
            throw new UnsupportedOperationException("Counterfactual search not implemented");
        }
        assertFilterAccessScopeNotDenied();
        if (request == null) {
            throw new IllegalArgumentException("Counterfactual request must not be null.");
        }
        String callerCorrelationId = resolveIntelligenceCorrelationId(request.requestId());
        Specification<E> effectiveSpec = resolveResourceFilterQuery(request.filter(), Pageable.unpaged())
                .effectiveSpecification();
        CounterfactualStatsRequest<FilterDTO> resolvedRequest = Objects.requireNonNull(
                executeInShortReadOnlyStatsTx(() -> resolveCounterfactualRequest(request, effectiveSpec)),
                "resolveCounterfactualRequest must not return null."
        );
        String resourceKey = resolveEffectiveIntelligenceResourceKey();
        CounterfactualRequest contractRequest = resolvedRequest.toCounterfactualRequest(resourceKey);
        CounterfactualRuleValidator validator = resolveCounterfactualRuleValidator();
        CounterfactualSearchOrchestrator orchestrator = resolveCounterfactualSearchOrchestrator();
        if (orchestrator != null) {
            ResourceIntelligenceExecutor governedOrchestrator = applyResourceIntelligenceExecutorInterceptors(
                    adaptCounterfactualOrchestrator(orchestrator, validator)
            );
            CounterfactualResponse response = governedOrchestrator.executeCounterfactualSearch(
                    resourceKey,
                    contractRequest
            );
            if (response == null) {
                throw new IntelligenceExecutionException(
                        IntelligenceErrorCode.INTELLIGENCE_ENGINE_UNAVAILABLE,
                        "Counterfactual search orchestrator returned a null response.",
                        callerCorrelationId
                );
            }
            String effectiveCorrelation = (response.provenance() != null && response.provenance().correlationId() != null)
                    ? response.provenance().correlationId()
                    : callerCorrelationId;
            if (response.candidates().size() > contractRequest.maxCandidates()) {
                throw new IntelligenceExecutionException(
                        IntelligenceErrorCode.CONTRACT_VERSION_MISMATCH,
                        "Counterfactual orchestrator exceeded maxCandidates (" + contractRequest.maxCandidates() + ").",
                        effectiveCorrelation
                );
            }
            Set<String> allowedLeverKeys = new java.util.HashSet<>(contractRequest.mutableLevers().size());
            for (CounterfactualLeverSpec lever : contractRequest.mutableLevers()) {
                allowedLeverKeys.add(lever.leverKey());
            }
            for (CounterfactualCandidate candidate : response.candidates()) {
                if (candidate.feasibilityStatus() != CounterfactualFeasibilityStatus.VALIDATED_BY_RULES_ENGINE) {
                    throw new IntelligenceExecutionException(
                            IntelligenceErrorCode.CONTRACT_VERSION_MISMATCH,
                            "Counterfactual orchestrator returned candidate '" + candidate.candidateId()
                                    + "' with non-validated status " + candidate.feasibilityStatus(),
                            effectiveCorrelation
                    );
                }
                if (candidate.leverDeltas().size() > contractRequest.maxChangedLevers()) {
                    throw new IntelligenceExecutionException(
                            IntelligenceErrorCode.CONTRACT_VERSION_MISMATCH,
                            "Counterfactual orchestrator returned candidate '" + candidate.candidateId()
                                    + "' exceeding maxChangedLevers (" + contractRequest.maxChangedLevers() + ")",
                            effectiveCorrelation
                    );
                }
                for (CounterfactualLeverDelta delta : candidate.leverDeltas()) {
                    if (!allowedLeverKeys.contains(delta.leverKey())) {
                        throw new IntelligenceExecutionException(
                                IntelligenceErrorCode.CONTRACT_VERSION_MISMATCH,
                                "Counterfactual orchestrator returned candidate '" + candidate.candidateId()
                                        + "' referencing undeclared leverKey '" + delta.leverKey() + "'",
                                effectiveCorrelation
                        );
                    }
                }
            }
            return response;
        }
        if (validator == null) {
            throw new IntelligenceExecutionException(
                    IntelligenceErrorCode.INTELLIGENCE_ENGINE_UNAVAILABLE,
                    "Counterfactual search requires a configured CounterfactualRuleValidator.",
                    callerCorrelationId
            );
        }
        ResourceIntelligenceExecutor executor = resolveEffectiveResourceIntelligenceExecutor();
        if (executor == null) {
            throw new IntelligenceExecutionException(
                    IntelligenceErrorCode.INTELLIGENCE_ENGINE_UNAVAILABLE,
                    "Resource intelligence executor is not configured.",
                    callerCorrelationId
            );
        }
        CounterfactualResponse raw = executor.executeCounterfactualSearch(resourceKey, contractRequest);
        return validateCounterfactualCandidatesFailClosed(contractRequest, raw, validator, callerCorrelationId);
    }

    @Override
    public IntelligenceJobReceipt submitCounterfactualJob(CounterfactualStatsRequest<FilterDTO> request) {
        StatsProperties properties = statsProperties != null ? statsProperties : StatsProperties.defaults();
        StatsSupportMode mode = resolveCounterfactualSupportMode();
        if (!properties.enabled() || mode == StatsSupportMode.DISABLED) {
            throw new UnsupportedOperationException("Asynchronous counterfactual search not implemented");
        }
        assertFilterAccessScopeNotDenied();
        if (request == null) {
            throw new IllegalArgumentException("Counterfactual request must not be null.");
        }
        String callerCorrelationId = resolveIntelligenceCorrelationId(request.requestId());
        Specification<E> effectiveSpec = resolveResourceFilterQuery(request.filter(), Pageable.unpaged())
                .effectiveSpecification();
        CounterfactualStatsRequest<FilterDTO> resolvedRequest = Objects.requireNonNull(
                executeInShortReadOnlyStatsTx(() -> resolveCounterfactualRequest(request, effectiveSpec)),
                "resolveCounterfactualRequest must not return null."
        );
        String resourceKey = resolveEffectiveIntelligenceResourceKey();
        CounterfactualRequest contractRequest = resolvedRequest.toCounterfactualRequest(resourceKey);
        CounterfactualSearchOrchestrator orchestrator = resolveCounterfactualSearchOrchestrator();
        if (orchestrator == null) {
            throw new IntelligenceExecutionException(
                    IntelligenceErrorCode.INTELLIGENCE_ENGINE_UNAVAILABLE,
                    "Governed async counterfactual search requires a CounterfactualSearchOrchestrator bean.",
                    callerCorrelationId
            );
        }
        ResourceIntelligenceExecutor governedOrchestrator = applyResourceIntelligenceExecutorInterceptors(
                adaptCounterfactualOrchestrator(orchestrator, resolveCounterfactualRuleValidator())
        );
        return governedOrchestrator.submitCounterfactualJob(resourceKey, contractRequest);
    }

    private StochasticSimulationResponse revalidateAnchorsInline(
            StochasticSimulationRequest contractRequest,
            StochasticSimulationResponse raw,
            AnchorScenarioRevalidator revalidator,
            String callerCorrelationId
    ) {
        String effectiveCorrelation = (raw.provenance() != null && raw.provenance().correlationId() != null)
                ? raw.provenance().correlationId()
                : callerCorrelationId;
        if (raw.suppressedModelPoints() > 0) {
            throw new IntelligenceExecutionException(
                    IntelligenceErrorCode.K_ANONYMITY_SUPPRESSED,
                    "Cannot perform exact anchor revalidation when one or more model points were suppressed by k-anonymity.",
                    effectiveCorrelation
            );
        }
        BigDecimal denomFloor = new BigDecimal("1e-9");
        double tolerancePct = getAnchorRevalidationTolerancePct();
        boolean failOnDriftExceeded = Boolean.TRUE.equals(getFailOnAnchorDriftExceeded());
        boolean anyDriftExceeded = false;
        List<AnchorScenarioPoint> revalidatedAnchors = new ArrayList<>(raw.anchorScenarios().size());
        for (AnchorScenarioPoint anchor : raw.anchorScenarios()) {
            BigDecimal exact;
            double relativeDriftPct;
            try {
                exact = Objects.requireNonNull(
                        revalidator.revalidate(contractRequest, anchor),
                        "AnchorScenarioRevalidator must return a non-null BigDecimal for anchor '"
                                + anchor.anchorLabel() + "'"
                );
                BigDecimal absDiff = exact.subtract(anchor.surrogateTerminalValue()).abs();
                if (absDiff.compareTo(BigDecimal.ZERO) == 0) {
                    relativeDriftPct = 0.0d;
                } else {
                    BigDecimal denom = exact.abs().max(anchor.surrogateTerminalValue().abs()).max(denomFloor);
                    relativeDriftPct = absDiff.divide(denom, java.math.MathContext.DECIMAL128).doubleValue();
                }
                if (!Double.isFinite(relativeDriftPct) || relativeDriftPct < 0.0d) {
                    throw new IllegalStateException(
                            "Computed non-finite relative drift for anchor '" + anchor.anchorLabel() + "'"
                    );
                }
            } catch (IntelligenceExecutionException ex) {
                if (effectiveCorrelation != null
                        && (ex.correlationId() == null || ex.correlationId().isBlank())) {
                    throw new IntelligenceExecutionException(
                            ex.errorCode(),
                            ex.detail(),
                            effectiveCorrelation,
                            ex.getCause() != null ? ex.getCause() : ex
                    );
                }
                throw ex;
            } catch (RuntimeException ex) {
                throw new IntelligenceExecutionException(
                        IntelligenceErrorCode.INTELLIGENCE_ENGINE_UNAVAILABLE,
                        "Anchor scenario revalidation failed unexpectedly for anchor '" + anchor.anchorLabel() + "'",
                        effectiveCorrelation,
                        ex
                );
            }
            AnchorRevalidationStatus status = relativeDriftPct <= tolerancePct
                    ? AnchorRevalidationStatus.REVALIDATED_WITHIN_TOLERANCE
                    : AnchorRevalidationStatus.REVALIDATED_DRIFT_EXCEEDED;
            if (status == AnchorRevalidationStatus.REVALIDATED_DRIFT_EXCEEDED) {
                anyDriftExceeded = true;
            }
            revalidatedAnchors.add(new AnchorScenarioPoint(
                    anchor.anchorLabel(),
                    anchor.quantile(),
                    anchor.scenarioIndex(),
                    anchor.surrogateTerminalValue(),
                    anchor.realizedFactorValues(),
                    exact,
                    relativeDriftPct,
                    status
            ));
        }
        if (failOnDriftExceeded && anyDriftExceeded) {
            throw new IntelligenceExecutionException(
                    IntelligenceErrorCode.DRIFT_CIRCUIT_OPEN,
                    "Deterministic anchor revalidation drift exceeded configured tolerance (" + tolerancePct + ").",
                    effectiveCorrelation
            );
        }
        return new StochasticSimulationResponse(
                raw.contractVersion(),
                raw.provenance(),
                raw.modelCard(),
                raw.scenarioCount(),
                raw.horizonPeriods(),
                raw.fanSeries(),
                raw.terminalMean(),
                raw.terminalStdDev(),
                raw.terminalCvar95(),
                raw.terminalQuantiles(),
                raw.thresholdBreaches(),
                raw.tornadoDrivers(),
                revalidatedAnchors,
                raw.suppressedModelPoints(),
                raw.suppressionStatus()
        );
    }

    private CounterfactualResponse validateCounterfactualCandidatesFailClosed(
            CounterfactualRequest contractRequest,
            CounterfactualResponse raw,
            CounterfactualRuleValidator validator,
            String callerCorrelationId
    ) {
        String effectiveCorrelation = raw.provenance().correlationId() != null
                ? raw.provenance().correlationId()
                : callerCorrelationId;
        Set<String> allowedLeverKeys = new java.util.HashSet<>(contractRequest.mutableLevers().size());
        for (CounterfactualLeverSpec lever : contractRequest.mutableLevers()) {
            allowedLeverKeys.add(lever.leverKey());
        }
        for (CounterfactualCandidate candidate : raw.candidates()) {
            if (candidate.leverDeltas().size() > contractRequest.maxChangedLevers()) {
                throw new IntelligenceExecutionException(
                        IntelligenceErrorCode.CONTRACT_VERSION_MISMATCH,
                        "Counterfactual candidate '" + candidate.candidateId()
                                + "' exceeds maxChangedLevers (" + contractRequest.maxChangedLevers() + ")",
                        effectiveCorrelation
                );
            }
            for (CounterfactualLeverDelta delta : candidate.leverDeltas()) {
                if (!allowedLeverKeys.contains(delta.leverKey())) {
                    throw new IntelligenceExecutionException(
                            IntelligenceErrorCode.CONTRACT_VERSION_MISMATCH,
                            "Counterfactual candidate '" + candidate.candidateId()
                                    + "' references undeclared leverKey '" + delta.leverKey() + "'",
                            effectiveCorrelation
                    );
                }
            }
        }
        List<CounterfactualCandidate> approved = new ArrayList<>(raw.candidates().size());
        int newlyRejected = 0;
        for (CounterfactualCandidate candidate : raw.candidates()) {
            if (approved.size() >= contractRequest.maxCandidates()) {
                break;
            }
            if (candidate.feasibilityStatus() == CounterfactualFeasibilityStatus.REJECTED_BY_RULES_ENGINE) {
                newlyRejected++;
                continue;
            }
            CounterfactualRuleVerdict verdict;
            try {
                verdict = validator.validate(contractRequest, candidate);
            } catch (IntelligenceExecutionException ex) {
                if (effectiveCorrelation != null
                        && (ex.correlationId() == null || ex.correlationId().isBlank())) {
                    throw new IntelligenceExecutionException(
                            ex.errorCode(),
                            ex.detail(),
                            effectiveCorrelation,
                            ex.getCause() != null ? ex.getCause() : ex
                    );
                }
                throw ex;
            } catch (RuntimeException ex) {
                throw new IntelligenceExecutionException(
                        IntelligenceErrorCode.INTELLIGENCE_ENGINE_UNAVAILABLE,
                        "Counterfactual rule validation failed unexpectedly while evaluating candidate '"
                                + candidate.candidateId() + "'",
                        effectiveCorrelation,
                        ex
                );
            }
            if (verdict != null && verdict.allowed()) {
                List<String> messages = new ArrayList<>(candidate.ruleValidationMessages());
                if (verdict.explanation() != null && !verdict.explanation().isBlank()) {
                    messages.add(verdict.explanation());
                }
                approved.add(new CounterfactualCandidate(
                        candidate.candidateId(),
                        approved.size() + 1,
                        candidate.leverDeltas(),
                        candidate.predictedValue(),
                        candidate.predictedDelta(),
                        candidate.distanceScore(),
                        CounterfactualFeasibilityStatus.VALIDATED_BY_RULES_ENGINE,
                        messages
                ));
            } else {
                newlyRejected++;
            }
        }
        int totalRejected = raw.rejectedCount() + newlyRejected;
        boolean converged = raw.converged() && (!approved.isEmpty() || (raw.candidates().isEmpty() && totalRejected == 0));
        return new CounterfactualResponse(
                raw.contractVersion(),
                raw.provenance(),
                raw.modelCard(),
                raw.baselineValue(),
                raw.targetValue(),
                converged,
                approved,
                totalRejected
        );
    }

    private String resolveEffectiveIntelligenceResourceKey() {
        String resolved = resolveResourceKey();
        return (resolved == null || resolved.isBlank()) ? getEntityClass().getSimpleName() : resolved.trim();
    }

    protected TabularFrameSource buildInferenceTabularFrameSource(
            String datasetKey,
            Specification<E> effectiveSpecification,
            StatsEligibility.ResolvedInferenceFields resolved,
            int maxRows
    ) {
        return new JpaStatsTabularFrameSource<>(
                datasetKey,
                getEntityManager(),
                getRepository(),
                getEntityClass(),
                effectiveSpecification,
                getIdentityPaths(),
                this::extractId,
                null,
                resolved.projectedFields(),
                maxRows,
                resolveReadOnlyStatsTransactionTemplate()
        );
    }

    protected TabularFrameSource buildAnomalyTabularFrameSource(
            String datasetKey,
            Specification<E> effectiveSpecification,
            StatsEligibility.ResolvedAnomalyColumns resolved,
            int maxRows
    ) {
        return new JpaStatsTabularFrameSource<>(
                datasetKey,
                getEntityManager(),
                getRepository(),
                getEntityClass(),
                effectiveSpecification,
                getIdentityPaths(),
                this::extractId,
                resolved.entityKeyColumn(),
                resolved.projectedFields(),
                maxRows,
                resolveReadOnlyStatsTransactionTemplate()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public ComparisonStatsResponse comparisonStats(ComparisonStatsRequest<FilterDTO> request) {
        StatsProperties properties = statsProperties != null ? statsProperties : StatsProperties.defaults();
        if (!properties.enabled() || statsQueryExecutor == null || statsEligibility == null) {
            throw new UnsupportedOperationException("Comparison stats not implemented");
        }
        StatsFieldRegistry effectiveRegistry = resolveEffectiveStatsFieldRegistry();
        StatsSupportConfig statsConfig = resolveStatsSupportConfig(effectiveRegistry);
        if (statsConfig.comparison() == StatsSupportMode.DISABLED
                || statsConfig.groupBy() == StatsSupportMode.DISABLED
                || statsConfig.timeSeries() == StatsSupportMode.DISABLED
                || effectiveRegistry.descriptors().isEmpty()
                || effectiveRegistry.descriptors().stream().noneMatch(StatsFieldDescriptor::groupByEligible)
                || effectiveRegistry.descriptors().stream().noneMatch(descriptor ->
                        descriptor.timeSeriesEligible() && !descriptor.isTemporalInterval())) {
            throw new UnsupportedOperationException("Comparison stats not implemented");
        }
        StatsFieldDescriptor descriptor = statsEligibility.validateComparison(request, effectiveRegistry, properties.maxBuckets());
        StatsFieldDescriptor periodDescriptor = effectiveRegistry.resolve(request.periodField()).orElseThrow();
        ResolvedComparisonPeriod period = new ComparisonPeriodResolver(statsClock == null ? Clock.systemUTC() : statsClock).resolve(request.period());
        long periodDays = java.time.temporal.ChronoUnit.DAYS.between(period.currentFrom(), period.currentTo()) + 1;
        if (periodDays > properties.maxComparisonPeriodDays()) {
            throw new IllegalArgumentException("Maximum comparison period exceeded: " + properties.maxComparisonPeriodDays() + " days.");
        }
        List<ResolvedStatsMetric> metrics = resolveMetrics(request.metrics(), "comparison", effectiveRegistry);
        int effectiveMinBucketCount = resolveComparisonMinBucketCount(descriptor, metrics, properties.defaultMinBucketCount());
        Specification<E> baseSpec = resolveResourceFilterQuery(request.filter(), Pageable.unpaged()).effectiveSpecification();
        int candidateLimit = properties.maxComparisonCandidates();
        GroupByStatsRequest<FilterDTO> groupRequest = new GroupByStatsRequest<>(
                request.filter(), request.field(), request.metrics().get(0), candidateLimit + 1,
                StatsBucketOrder.KEY_ASC, request.metrics(),
                null, null, null, null, null, null, request.periodField()
        );

        StatsFieldDescriptor unsuppressedDescriptor = descriptor.withMinBucketCount(0);
        List<ResolvedStatsDimension> dimensions = List.of(
                new org.praxisplatform.uischema.stats.service.ResolvedStatsDimension(
                        new org.praxisplatform.uischema.stats.dto.StatsDimensionRequest(
                                descriptor.field(),
                                org.praxisplatform.uischema.stats.StatsDimensionExtraction.NONE,
                                descriptor.field()
                        ),
                        unsuppressedDescriptor
                )
        );
        List<ResolvedStatsMetric> unsuppressedMetrics = metrics.stream()
                .map(m -> m.descriptor() != null ? new ResolvedStatsMetric(m.metric(), m.descriptor().withMinBucketCount(0)) : m)
                .toList();
        int candidateCellLimit = Math.max(properties.maxCells(), candidateLimit + 1);
        Specification<E> currentSpec = baseSpec.and(ComparisonPeriodSpecifications.forPeriod(
                periodDescriptor.keyPropertyPath(), period.currentFrom(), period.currentTo(), period.timezone()
        ));
        Specification<E> previousSpec = baseSpec.and(ComparisonPeriodSpecifications.forPeriod(
                periodDescriptor.keyPropertyPath(), period.previousFrom(), period.previousTo(), period.timezone()
        ));
        // Executa current e previous sem supressao individual; a supressao LGPD atua no par (current, previous).
        StatsQueryExecutor effectiveExecutor = resolveEffectiveStatsQueryExecutor();
        GroupByStatsResponse current = effectiveExecutor.executeGroupBy(
                entityManager, entityClass, currentSpec, dimensions, unsuppressedMetrics, groupRequest,
                null, candidateLimit + 1, candidateCellLimit, 0, properties.maxInMemorySampleRows()
        );
        GroupByStatsResponse previous = effectiveExecutor.executeGroupBy(
                entityManager, entityClass, previousSpec, dimensions, unsuppressedMetrics, groupRequest,
                null, candidateLimit + 1, candidateCellLimit, 0, properties.maxInMemorySampleRows()
        );
        if (current.buckets().size() > candidateLimit || previous.buckets().size() > candidateLimit) {
            throw new IllegalArgumentException("Comparison candidate limit exceeded: " + candidateLimit);
        }

        Map<Object, Long> currentPositiveNumeric = effectiveMinBucketCount > 0
                ? effectiveExecutor.resolveComparisonPositiveNumericCounts(entityManager, entityClass, currentSpec, descriptor, metrics)
                : Map.of();
        Map<Object, Long> previousPositiveNumeric = effectiveMinBucketCount > 0
                ? effectiveExecutor.resolveComparisonPositiveNumericCounts(entityManager, entityClass, previousSpec, descriptor, metrics)
                : Map.of();

        ComparisonSuppressionResult result = mergeAndSuppressComparisonBuckets(
                current.buckets(),
                previous.buckets(),
                currentPositiveNumeric,
                previousPositiveNumeric,
                request.metrics(),
                request.orderBy(),
                request.limit(),
                properties.maxBuckets(),
                effectiveMinBucketCount
        );
        boolean suppressionConfigured = effectiveMinBucketCount > 0;
        ComparisonStatsResponse response = new ComparisonStatsResponse(
                request.field(),
                request.periodField(),
                request.metrics(),
                new ComparisonPeriodWindow(period.currentFrom(), period.currentTo(), period.timezone()),
                new ComparisonPeriodWindow(period.previousFrom(), period.previousTo(), period.timezone()),
                result.buckets(),
                suppressionConfigured ? result.suppressedBucketCount() > 0 : Boolean.FALSE,
                suppressionConfigured ? result.suppressedBucketCount() : null,
                suppressionConfigured ? effectiveMinBucketCount : null,
                result.populationTotalCount(),
                result.suppressedPoolCount(),
                result.truncated()
        );
        return enrichComparisonLabels(response, descriptor);
    }

    private GroupByStatsResponse enrichGroupByLabels(
            GroupByStatsResponse response,
            List<ResolvedStatsDimension> dimensions
    ) {
        if (response == null || response.buckets() == null || response.buckets().isEmpty()
                || dimensions == null || dimensions.isEmpty()) {
            return response;
        }
        Class<?> responseType = getResponseType();
        if (responseType == null) {
            return response;
        }
        List<Map<String, String>> labelMapsByDim = new ArrayList<>(dimensions.size());
        boolean anyLabels = false;
        for (ResolvedStatsDimension dim : dimensions) {
            if (dim.extraction() == StatsDimensionExtraction.NONE
                    && Objects.equals(dim.descriptor().keyPropertyPath(), dim.descriptor().labelPropertyPath())) {
                Map<String, String> resolved = resolveDtoFieldOptionLabels(responseType, dim.descriptor());
                labelMapsByDim.add(resolved);
                if (!resolved.isEmpty()) {
                    anyLabels = true;
                }
            } else {
                labelMapsByDim.add(Map.of());
            }
        }
        if (!anyLabels) {
            return response;
        }

        boolean changed = false;
        List<GroupByBucket> enrichedBuckets = new ArrayList<>(response.buckets().size());
        for (GroupByBucket bucket : response.buckets()) {
            if (bucket == null) {
                enrichedBuckets.add(null);
                continue;
            }
            if (bucket.keys() != null && bucket.labels() != null && !bucket.keys().isEmpty()) {
                int count = Math.min(Math.min(bucket.keys().size(), bucket.labels().size()), labelMapsByDim.size());
                List<String> updatedLabels = new ArrayList<>(bucket.labels());
                boolean bucketChanged = false;
                for (int d = 0; d < count; d++) {
                    Map<String, String> labelMap = labelMapsByDim.get(d);
                    if (labelMap.isEmpty()) {
                        continue;
                    }
                    String resolved = resolveHumanBucketLabel(bucket.keys().get(d), updatedLabels.get(d), labelMap);
                    if (resolved != null && !Objects.equals(resolved, updatedLabels.get(d))) {
                        updatedLabels.set(d, resolved);
                        bucketChanged = true;
                    }
                }
                if (bucketChanged) {
                    changed = true;
                    String compositeLabel = updatedLabels.size() == 1
                            ? updatedLabels.get(0)
                            : String.join(" | ", updatedLabels);
                    enrichedBuckets.add(new GroupByBucket(
                            bucket.key(),
                            compositeLabel,
                            bucket.value(),
                            bucket.count(),
                            bucket.values(),
                            bucket.keys(),
                            List.copyOf(updatedLabels),
                            bucket.coordinates()
                    ));
                } else {
                    enrichedBuckets.add(bucket);
                }
            } else {
                Map<String, String> primaryMap = labelMapsByDim.get(0);
                String resolved = primaryMap.isEmpty()
                        ? null
                        : resolveHumanBucketLabel(bucket.key(), bucket.label(), primaryMap);
                if (resolved != null && !Objects.equals(resolved, bucket.label())) {
                    changed = true;
                    enrichedBuckets.add(new GroupByBucket(
                            bucket.key(),
                            resolved,
                            bucket.value(),
                            bucket.count(),
                            bucket.values(),
                            bucket.keys(),
                            bucket.labels(),
                            bucket.coordinates()
                    ));
                } else {
                    enrichedBuckets.add(bucket);
                }
            }
        }
        if (!changed) {
            return response;
        }
        return new GroupByStatsResponse(
                response.field(),
                response.metric(),
                List.copyOf(enrichedBuckets),
                response.metrics(),
                response.dimensions(),
                response.window(),
                response.suppressed(),
                response.suppressedBucketCount(),
                response.minBucketCount(),
                response.populationTotalCount(),
                response.suppressedPoolCount(),
                response.truncated()
        );
    }

    private ComparisonStatsResponse enrichComparisonLabels(
            ComparisonStatsResponse response,
            StatsFieldDescriptor descriptor
    ) {
        if (response == null || response.buckets() == null || response.buckets().isEmpty() || descriptor == null) {
            return response;
        }
        if (!Objects.equals(descriptor.keyPropertyPath(), descriptor.labelPropertyPath())) {
            return response;
        }
        Class<?> responseType = getResponseType();
        if (responseType == null) {
            return response;
        }
        Map<String, String> labelMap = resolveDtoFieldOptionLabels(responseType, descriptor);
        if (labelMap.isEmpty()) {
            return response;
        }
        boolean changed = false;
        List<ComparisonBucket> enriched = new ArrayList<>(response.buckets().size());
        for (ComparisonBucket bucket : response.buckets()) {
            if (bucket == null) {
                enriched.add(null);
                continue;
            }
            String resolved = resolveHumanBucketLabel(bucket.key(), bucket.label(), labelMap);
            if (resolved != null && !Objects.equals(resolved, bucket.label())) {
                changed = true;
                enriched.add(new ComparisonBucket(bucket.key(), resolved, bucket.values(), bucket.suppressed()));
            } else {
                enriched.add(bucket);
            }
        }
        if (!changed) {
            return response;
        }
        return new ComparisonStatsResponse(
                response.field(),
                response.periodField(),
                response.metrics(),
                response.currentPeriod(),
                response.previousPeriod(),
                List.copyOf(enriched),
                response.suppressed(),
                response.suppressedBucketCount(),
                response.minBucketCount(),
                response.populationTotalCount(),
                response.suppressedPoolCount(),
                response.truncated()
        );
    }

    private static Map<String, String> resolveDtoFieldOptionLabels(Class<?> responseType, StatsFieldDescriptor descriptor) {
        Map<String, String> byField = OpenApiUiUtils.extractUiSchemaOptionLabels(responseType, descriptor.field());
        if (!byField.isEmpty()) {
            return byField;
        }
        if (descriptor.keyPropertyPath() != null && !Objects.equals(descriptor.keyPropertyPath(), descriptor.field())) {
            return OpenApiUiUtils.extractUiSchemaOptionLabels(responseType, descriptor.keyPropertyPath());
        }
        return Map.of();
    }

    private static String resolveHumanBucketLabel(Object rawKey, String currentLabel, Map<String, String> labelMap) {
        if (rawKey == null || labelMap == null || labelMap.isEmpty()) {
            return null;
        }
        String rawKeyText = String.valueOf(rawKey);
        boolean isRawOrMissing = currentLabel == null
                || currentLabel.isBlank()
                || Objects.equals(currentLabel, rawKeyText);
        if (!isRawOrMissing) {
            return null;
        }
        String resolved = labelMap.get(rawKeyText);
        if (resolved == null) {
            resolved = labelMap.get(rawKeyText.trim());
        }
        return (resolved == null || resolved.isBlank()) ? null : resolved;
    }

    private int resolveComparisonMinBucketCount(
            StatsFieldDescriptor groupDescriptor,
            List<ResolvedStatsMetric> metrics,
            int defaultMinBucketCount
    ) {
        int effective = groupDescriptor.resolveMinBucketCount(defaultMinBucketCount);
        for (ResolvedStatsMetric metric : metrics) {
            if (metric.descriptor() != null && metric.descriptor().minBucketCount() != null) {
                effective = Math.max(effective, Math.max(0, metric.descriptor().minBucketCount()));
            }
        }
        return effective;
    }

    private ComparisonSuppressionResult mergeAndSuppressComparisonBuckets(
            List<GroupByBucket> current,
            List<GroupByBucket> previous,
            Map<Object, Long> currentPositiveNumeric,
            Map<Object, Long> previousPositiveNumeric,
            List<StatsMetricRequest> metrics,
            StatsBucketOrder order,
            Integer requestedLimit,
            int maxBuckets,
            int effectiveMinBucketCount
    ) {
        Map<Object, GroupByBucket> currentByKey = current.stream().collect(Collectors.toMap(GroupByBucket::key, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        Map<Object, GroupByBucket> previousByKey = previous.stream().collect(Collectors.toMap(GroupByBucket::key, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        Set<Object> keys = new LinkedHashSet<>();
        keys.addAll(currentByKey.keySet());
        keys.addAll(previousByKey.keySet());

        Set<Object> suppressedKeys = new LinkedHashSet<>();
        List<Object> visibleKeys = new ArrayList<>();
        Map<Object, Long> effectiveScoreByKey = new LinkedHashMap<>();

        long currentTotalRows = 0L;
        int suppressedCurrentActiveCount = 0;
        int suppressedPreviousActiveCount = 0;
        long suppressedCurrentRowSum = 0L;
        long suppressedPreviousRowSum = 0L;
        long suppressedCurrentNumericSum = 0L;
        long suppressedPreviousNumericSum = 0L;

        for (Object key : keys) {
            GroupByBucket now = currentByKey.get(key);
            GroupByBucket before = previousByKey.get(key);
            long nowCount = now == null ? 0L : now.count();
            long beforeCount = before == null ? 0L : before.count();
            if (nowCount > 0L) {
                currentTotalRows += nowCount;
            }
            Long nowNum = currentPositiveNumeric.get(key);
            Long beforeNum = previousPositiveNumeric.get(key);
            long nowNumSafe = nowNum != null && nowNum > 0L ? nowNum : 0L;
            long beforeNumSafe = beforeNum != null && beforeNum > 0L ? beforeNum : 0L;

            if (effectiveMinBucketCount > 0) {
                boolean nowViolates = (nowCount > 0L && nowCount < effectiveMinBucketCount)
                        || (nowNumSafe > 0L && nowNumSafe < effectiveMinBucketCount);
                boolean beforeViolates = (beforeCount > 0L && beforeCount < effectiveMinBucketCount)
                        || (beforeNumSafe > 0L && beforeNumSafe < effectiveMinBucketCount);

                long minPositiveCount = minPositiveLong(nowCount, nowNum, beforeCount, beforeNum);
                effectiveScoreByKey.put(key, minPositiveCount);

                if (nowViolates || beforeViolates) {
                    suppressedKeys.add(key);
                    if (nowCount > 0L) {
                        suppressedCurrentActiveCount++;
                        suppressedCurrentRowSum += nowCount;
                    }
                    if (beforeCount > 0L) {
                        suppressedPreviousActiveCount++;
                        suppressedPreviousRowSum += beforeCount;
                    }
                    suppressedCurrentNumericSum += nowNumSafe;
                    suppressedPreviousNumericSum += beforeNumSafe;
                } else {
                    visibleKeys.add(key);
                }
            }
        }

        while (effectiveMinBucketCount > 0
                && !suppressedKeys.isEmpty()
                && !visibleKeys.isEmpty()
                && (suppressedKeys.size() == 1
                    || suppressedCurrentActiveCount == 1
                    || suppressedPreviousActiveCount == 1
                    || (suppressedCurrentRowSum > 0L && suppressedCurrentRowSum < effectiveMinBucketCount)
                    || (suppressedPreviousRowSum > 0L && suppressedPreviousRowSum < effectiveMinBucketCount)
                    || (suppressedCurrentNumericSum > 0L && suppressedCurrentNumericSum < effectiveMinBucketCount)
                    || (suppressedPreviousNumericSum > 0L && suppressedPreviousNumericSum < effectiveMinBucketCount))) {
            Object complementaryKey = visibleKeys.stream()
                    .min(Comparator.<Object, Long>comparing(effectiveScoreByKey::get)
                            .thenComparing((left, right) -> compareBucketKeys(left, right)))
                    .orElse(null);
            if (complementaryKey == null) {
                break;
            }
            visibleKeys.remove(complementaryKey);
            suppressedKeys.add(complementaryKey);
            GroupByBucket now = currentByKey.get(complementaryKey);
            GroupByBucket before = previousByKey.get(complementaryKey);
            long nowCount = now == null ? 0L : now.count();
            long beforeCount = before == null ? 0L : before.count();
            if (nowCount > 0L) {
                suppressedCurrentActiveCount++;
                suppressedCurrentRowSum += nowCount;
            }
            if (beforeCount > 0L) {
                suppressedPreviousActiveCount++;
                suppressedPreviousRowSum += beforeCount;
            }
            Long nowNum = currentPositiveNumeric.get(complementaryKey);
            Long beforeNum = previousPositiveNumeric.get(complementaryKey);
            if (nowNum != null && nowNum > 0L) {
                suppressedCurrentNumericSum += nowNum;
            }
            if (beforeNum != null && beforeNum > 0L) {
                suppressedPreviousNumericSum += beforeNum;
            }
        }

        List<ComparisonBucket> buckets = keys.stream()
                .filter(key -> !suppressedKeys.contains(key))
                .map(key -> {
                    GroupByBucket now = currentByKey.get(key);
                    GroupByBucket before = previousByKey.get(key);
                    Map<String, ComparisonMetricValue> values = new LinkedHashMap<>();
                    for (StatsMetricRequest metric : metrics) {
                        String alias = metric.effectiveAlias();
                        Number nowValue = value(now, alias);
                        Number beforeValue = value(before, alias);
                        BigDecimal currentValue = decimal(nowValue);
                        BigDecimal previousValue = decimal(beforeValue);
                        BigDecimal delta = currentValue.subtract(previousValue);
                        boolean baselineMissing = previousValue.signum() == 0;
                        values.put(alias, new ComparisonMetricValue(currentValue, previousValue, delta,
                                baselineMissing ? null : delta.divide(previousValue, 8, java.math.RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100)).doubleValue(), baselineMissing));
                    }
                    String label = now != null ? now.label() : before.label();
                    return new ComparisonBucket(key, label, Map.copyOf(values));
                })
                .sorted(comparisonOrder(metrics.get(0).effectiveAlias(), order))
                .toList();
        int limit = requestedLimit == null ? maxBuckets : Math.min(requestedLimit, maxBuckets);
        boolean truncated = buckets.size() > limit;

        StatsDisclosureControlSupport.SdcTotals sdcTotals = StatsDisclosureControlSupport.resolveSdcTotals(
                currentTotalRows,
                suppressedCurrentRowSum,
                suppressedCurrentActiveCount,
                effectiveMinBucketCount
        );

        return new ComparisonSuppressionResult(
                buckets.stream().limit(limit).toList(),
                suppressedKeys.size(),
                sdcTotals.populationTotalCount(),
                sdcTotals.suppressedPoolCount(),
                truncated
        );
    }

    private long minPositiveLong(long c1, Long c2, long c3, Long c4) {
        long min = Long.MAX_VALUE;
        if (c1 > 0L) min = Math.min(min, c1);
        if (c2 != null && c2 > 0L) min = Math.min(min, c2);
        if (c3 > 0L) min = Math.min(min, c3);
        if (c4 != null && c4 > 0L) min = Math.min(min, c4);
        return min;
    }

    private record ComparisonSuppressionResult(
            List<ComparisonBucket> buckets,
            int suppressedBucketCount,
            Long populationTotalCount,
            Long suppressedPoolCount,
            boolean truncated
    ) {
    }

    private Number value(GroupByBucket bucket, String alias) {
        if (bucket == null) return BigDecimal.ZERO;
        if (bucket.values() != null && bucket.values().containsKey(alias)) return bucket.values().get(alias);
        return bucket.value() == null ? BigDecimal.ZERO : bucket.value();
    }
    private BigDecimal decimal(Number value) { return value == null ? BigDecimal.ZERO : new BigDecimal(value.toString()); }
    private Comparator<ComparisonBucket> comparisonOrder(String alias, StatsBucketOrder order) {
        Comparator<ComparisonBucket> key = (left, right) -> compareBucketKeys(left.key(), right.key());
        Comparator<ComparisonBucket> value = Comparator.comparing(bucket -> decimal(bucket.values().get(alias).current()));
        if (order == StatsBucketOrder.KEY_DESC) return key.reversed();
        if (order == StatsBucketOrder.VALUE_ASC) return value.thenComparing(key);
        if (order == StatsBucketOrder.VALUE_DESC) return value.reversed().thenComparing(key);
        return key;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private int compareBucketKeys(Object left, Object right) {
        if (left == right) return 0;
        if (left == null) return -1;
        if (right == null) return 1;
        if (left instanceof Number && right instanceof Number) return decimal((Number) left).compareTo(decimal((Number) right));
        if (left instanceof Comparable comparable && left.getClass().isInstance(right)) return comparable.compareTo(right);
        return String.valueOf(left).compareTo(String.valueOf(right));
    }

    protected CursorPage<E> filterEntitiesByCursor(FilterDTO filter, Sort sort, String after, String before, int size) {
        if (supportsCursorPagination()) {
            return executeDefaultCursorPagination(filter, sort, after, before, size);
        }
        throw new UnsupportedOperationException("Cursor pagination not implemented");
    }

    protected CursorPage<E> executeDefaultCursorPagination(
            FilterDTO filter,
            Sort sort,
            String after,
            String before,
            int size
    ) {
        if (size < 1 || size == Integer.MAX_VALUE) throw new IllegalArgumentException("Cursor size must be positive and bounded");
        boolean hasAfter = after != null && !after.isBlank();
        boolean hasBefore = before != null && !before.isBlank();
        if (hasAfter && hasBefore) throw new IllegalArgumentException("Use either after or before");
        ResolvedCursorQuery<E> resolved = resolveCursorQuery(filter, sort);
        Specification<E> spec = resolved.specification();
        if (hasAfter || hasBefore) spec = spec.and(ResourceKeysetSupport.boundary(resolved.sort(),
                ResourceKeysetSupport.decode(hasAfter ? after : before, resolved.sort()), hasAfter));
        Sort traversal = hasBefore ? ResourceKeysetSupport.reverse(resolved.sort()) : resolved.sort();
        List<E> window = executeKeysetWindow(spec, traversal, size + 1);
        if (window.isEmpty()) return new CursorPage<>(List.of(), null, null, size);
        boolean more = window.size() > size;
        List<E> content = new ArrayList<>(window.subList(0, Math.min(size, window.size())));
        if (hasBefore) java.util.Collections.reverse(content);
        String first = ResourceKeysetSupport.encode(content.getFirst(), resolved.sort());
        String last = ResourceKeysetSupport.encode(content.getLast(), resolved.sort());
        boolean previous = hasBefore ? more : hasAfter && repository.count(resolved.specification().and(
                ResourceKeysetSupport.boundary(resolved.sort(), ResourceKeysetSupport.decode(first, resolved.sort()), false))) > 0;
        boolean next = hasBefore ? repository.count(resolved.specification().and(
                ResourceKeysetSupport.boundary(resolved.sort(), ResourceKeysetSupport.decode(last, resolved.sort()), true))) > 0 : more;
        return new CursorPage<>(List.copyOf(content), next ? last : null, previous ? first : null, size);
    }

    private List<E> executeKeysetWindow(Specification<E> spec, Sort sort, int size) {
        if (getEntityManager() == null) {
            Specification<E> ordered = (root, query, cb) -> {
                var predicate = spec.toPredicate(root, query, cb);
                if (query.getResultType() != Long.class && query.getResultType() != long.class) {
                    if (query.isDistinct())
                        throw new UnsupportedOperationException("Distinct keyset pagination requires an EntityManager");
                    query.orderBy(ResourceKeysetSupport.orders(cb, root, sort));
                }
                return predicate;
            };
            // Spring Data must preserve the explicit CASE ordering, including null precedence.
            return repository.findAll(ordered, PageRequest.of(0, size, Sort.unsorted())).getContent();
        }
        return executeEntityWindow(spec, sort, 0, size);
    }

    private List<E> executeEntityWindow(Specification<E> spec, Sort sort, int offset, int size) {
        var cb = getEntityManager().getCriteriaBuilder();
        var cq = cb.createTupleQuery();
        var root = cq.from(entityClass);
        var predicate = spec != null ? spec.toPredicate(root, cq, cb) : null;
        if (predicate != null) cq.where(predicate);
        var orders = ResourceKeysetSupport.orders(cb, root, sort);
        List<jakarta.persistence.criteria.Selection<?>> selections = new ArrayList<>();
        selections.add(root);
        if (cq.isDistinct()) orders.forEach(order -> selections.add(order.getExpression()));
        cq.multiselect(selections).orderBy(orders);
        var query = getEntityManager().createQuery(cq).setMaxResults(size);
        if (offset > 0) query.setFirstResult(offset);
        return query.getResultList().stream().map(tuple -> unproxyEntity(tuple.get(0, entityClass))).toList();
    }

    protected OptionalLong executeDefaultLocate(FilterDTO filter, Sort sort, ID id) {
        if (id == null) throw getNotFoundException();
        E target = findEntityById(id);
        ResolvedCursorQuery<E> resolved = resolveCursorQuery(filter, sort);
        if (repository.findOne(resolved.specification().and(identitySpecification(id))).isEmpty()) throw getNotFoundException();
        String cursor = ResourceKeysetSupport.encode(target, resolved.sort());
        return OptionalLong.of(repository.count(resolved.specification().and(ResourceKeysetSupport.boundary(
                resolved.sort(), ResourceKeysetSupport.decode(cursor, resolved.sort()), false))));
    }

    /** Identity components in canonical declaration order; override for a host-defined mapping. */
    protected List<String> getIdentityPaths() {
        if (!configuredIdentityPaths.isEmpty()) {
            return configuredIdentityPaths;
        }
        List<String> paths = new ArrayList<>();
        for (Field field : getAllFields(entityClass)) {
            if (field.isAnnotationPresent(EmbeddedId.class)) {
                CompositeIdSupport.componentNames(field.getType()).forEach(name -> paths.add(field.getName() + "." + name));
            } else if (field.isAnnotationPresent(Id.class)) paths.add(field.getName());
        }
        if (paths.isEmpty()) {
            for (Method method : getAllMethods(entityClass)) {
                if (method.isAnnotationPresent(Id.class) || method.isAnnotationPresent(EmbeddedId.class)) {
                    String name = java.beans.Introspector.decapitalize(method.getName().substring(3));
                    if (method.isAnnotationPresent(EmbeddedId.class)) {
                        CompositeIdSupport.registerCompositeIdType(method.getReturnType());
                        CompositeIdSupport.componentNames(method.getReturnType()).forEach(component -> paths.add(name + "." + component));
                    } else paths.add(name);
                }
            }
        }
        return paths.isEmpty() ? List.of(getIdFieldName()) : List.copyOf(paths);
    }

    protected final Sort expandResourceSort(Sort sort) {
        if (sort == null) return Sort.unsorted();
        List<Sort.Order> orders = new ArrayList<>();
        for (Sort.Order order : sort) {
            if (order.getProperty().equals("id") || order.getProperty().equals(getIdFieldName())) {
                getIdentityPaths().forEach(path -> orders.add(order.withProperty(path)));
            } else orders.add(order);
        }
        return JpaCriteriaPathSupport.expandCompositeSort(entityClass, Sort.by(orders));
    }

    private record ResolvedResourceSort(
            Sort jpaSort,
            Sort logicalSort,
            boolean requiresLeftJoin
    ) {
        static final ResolvedResourceSort UNSORTED = new ResolvedResourceSort(Sort.unsorted(), Sort.unsorted(), false);
    }

    private ResolvedResourceSort resolveAndValidateSort(Sort requestedSort, boolean explicitClientSort) {
        if (requestedSort == null || !requestedSort.isSorted()) {
            return ResolvedResourceSort.UNSORTED;
        }
        List<String> requestedProperties = requestedSort.stream()
                .map(Sort.Order::getProperty)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(prop -> !prop.isEmpty())
                .toList();
        boolean strictSort = isStrictSortValidationEnabled();
        ResourceSortRegistry registry = strictSort ? resolveSortRegistry() : null;
        if (!requestedProperties.isEmpty()) {
            Set<String> sortPropertiesToVerify = new LinkedHashSet<>(requestedProperties);
            if (registry != null) {
                for (String prop : requestedProperties) {
                    registry.resolve(prop).ifPresent(target -> sortPropertiesToVerify.addAll(target.jpaPaths()));
                }
            }
            List<String> verificationList = List.copyOf(sortPropertiesToVerify);
            for (ResourceGovernanceInterceptor interceptor : getResourceGovernanceInterceptors()) {
                interceptor.verifySortProperties(this, verificationList);
            }
        }
        if (!strictSort) {
            Sort expanded = expandResourceSort(requestedSort);
            boolean leftJoin = expanded.stream()
                    .anyMatch(o -> JpaCriteriaPathSupport.requiresLeftJoinForSort(entityClass, o.getProperty()));
            return new ResolvedResourceSort(expanded, requestedSort, leftJoin);
        }

        if (explicitClientSort && maxSortOrders > 0 && requestedProperties.size() > maxSortOrders) {
            throw new InvalidSortParameterException(
                    requestedProperties.getFirst(),
                    resolveResourceKey(),
                    "Sort exceeds maximum allowed clauses (" + maxSortOrders + ") for this resource."
            );
        }

        List<Sort.Order> jpaOrders = new ArrayList<>();
        List<Sort.Order> logicalOrders = new ArrayList<>();
        Set<String> seenJpaPaths = new LinkedHashSet<>();
        boolean requiresLeftJoin = false;
        CollectionInvalidSortPolicy policy = getInvalidSortPolicy();

        for (Sort.Order order : requestedSort) {
            String property = order.getProperty();
            Optional<ResourceSortRegistry.SortTarget> targetOpt = registry.resolve(property);
            if (targetOpt.isEmpty()) {
                if (!explicitClientSort) {
                    Sort expandedDefault = expandResourceSort(Sort.by(order));
                    boolean addedFallback = false;
                    for (Sort.Order fallbackOrder : expandedDefault) {
                        if (!seenJpaPaths.add(fallbackOrder.getProperty())) {
                            continue;
                        }
                        jpaOrders.add(fallbackOrder);
                        if (JpaCriteriaPathSupport.requiresLeftJoinForSort(entityClass, fallbackOrder.getProperty())) {
                            requiresLeftJoin = true;
                        }
                        addedFallback = true;
                    }
                    if (addedFallback) {
                        logicalOrders.add(order);
                    }
                    continue;
                }
                if (policy == CollectionInvalidSortPolicy.IGNORE) {
                    SORT_LOGGER.warn("Ignoring unsupported sort property '{}' on resource '{}'",
                            InvalidSortParameterException.sanitizePropertyName(property), resolveResourceKey());
                    continue;
                }
                throw new InvalidSortParameterException(property, resolveResourceKey());
            }
            ResourceSortRegistry.SortTarget target = targetOpt.get();
            boolean addedAnyPath = false;
            for (String jpaPath : target.jpaPaths()) {
                if (!seenJpaPaths.add(jpaPath)) {
                    continue;
                }
                Sort.Order translated = new Sort.Order(order.getDirection(), jpaPath, order.getNullHandling());
                if (order.isIgnoreCase()) {
                    translated = translated.ignoreCase();
                }
                jpaOrders.add(translated);
                addedAnyPath = true;
            }
            if (addedAnyPath) {
                logicalOrders.add(order);
                if (target.requiresLeftJoin()) {
                    requiresLeftJoin = true;
                }
            }
        }

        if (jpaOrders.isEmpty()) {
            Sort defaultLogical = safeDefaultSort();
            if (!defaultLogical.isSorted()) {
                return ResolvedResourceSort.UNSORTED;
            }
            List<Sort.Order> fallbackJpa = new ArrayList<>();
            boolean fallbackLeftJoin = false;
            for (Sort.Order order : defaultLogical) {
                Optional<ResourceSortRegistry.SortTarget> defaultTarget = registry.resolve(order.getProperty());
                if (defaultTarget.isPresent()) {
                    ResourceSortRegistry.SortTarget t = defaultTarget.get();
                    if (t.requiresLeftJoin()) {
                        fallbackLeftJoin = true;
                    }
                    for (String p : t.jpaPaths()) {
                        Sort.Order translatedFallback = new Sort.Order(order.getDirection(), p, order.getNullHandling());
                        if (order.isIgnoreCase()) {
                            translatedFallback = translatedFallback.ignoreCase();
                        }
                        fallbackJpa.add(translatedFallback);
                    }
                } else {
                    expandResourceSort(Sort.by(order)).forEach(fallbackJpa::add);
                }
            }
            Sort expandedFallback = JpaCriteriaPathSupport.expandCompositeSort(entityClass, Sort.by(fallbackJpa));
            if (!fallbackLeftJoin) {
                fallbackLeftJoin = expandedFallback.stream()
                        .anyMatch(o -> JpaCriteriaPathSupport.requiresLeftJoinForSort(entityClass, o.getProperty()));
            }
            return new ResolvedResourceSort(expandedFallback, defaultLogical, fallbackLeftJoin);
        }

        Sort expandedJpa = JpaCriteriaPathSupport.expandCompositeSort(entityClass, Sort.by(jpaOrders));
        return new ResolvedResourceSort(expandedJpa, Sort.by(logicalOrders), requiresLeftJoin);
    }

    private Page<E> executeFilterPage(ResourceFilterQuery<E> query) {
        Pageable effectivePageable = query.pageable();
        if (query.requiresLeftJoin() && getEntityManager() != null && effectivePageable != null && effectivePageable.getSort().isSorted()) {
            return executeOrderedPage(query.effectiveSpecification(), effectivePageable, query.logicalPageable());
        }
        Page<E> page = repository.findAll(query.effectiveSpecification(), effectivePageable);
        if (query.logicalPageable() != null && !Objects.equals(query.logicalPageable(), page.getPageable())) {
            return new PageImpl<>(page.getContent(), query.logicalPageable(), page.getTotalElements());
        }
        return page;
    }

    private Page<E> executeOrderedPage(Specification<E> spec, Pageable jpaPageable, Pageable logicalPageable) {
        Sort deterministicSort = ensureDeterministicIdTieBreaker(jpaPageable.getSort());
        Pageable pageMeta = logicalPageable != null ? logicalPageable : jpaPageable;
        if (jpaPageable.isUnpaged()) {
            List<E> content = executeOffsetEntityWindow(spec, deterministicSort, 0, Integer.MAX_VALUE);
            return new PageImpl<>(content, pageMeta, content.size());
        }
        long rawOffset = jpaPageable.getOffset();
        if (rawOffset > Integer.MAX_VALUE) {
            return new PageImpl<>(List.of(), pageMeta, countForSpec(spec));
        }
        int offset = (int) rawOffset;
        int pageSize = jpaPageable.getPageSize();
        List<E> content = executeOffsetEntityWindow(spec, deterministicSort, offset, pageSize);
        return org.springframework.data.support.PageableExecutionUtils.getPage(
                content,
                pageMeta,
                () -> countForSpec(spec)
        );
    }

    private List<E> executeOffsetEntityWindow(Specification<E> spec, Sort sort, int offset, int size) {
        var cb = getEntityManager().getCriteriaBuilder();
        var cq = cb.createTupleQuery();
        var root = cq.from(entityClass);
        var predicate = spec != null ? spec.toPredicate(root, cq, cb) : null;
        if (predicate != null) cq.where(predicate);
        List<jakarta.persistence.criteria.Order> orders = buildOffsetOrders(cb, root, sort);
        List<jakarta.persistence.criteria.Selection<?>> selections = new ArrayList<>();
        selections.add(root);
        if (cq.isDistinct()) orders.forEach(order -> selections.add(order.getExpression()));
        cq.multiselect(selections).orderBy(orders);
        var query = getEntityManager().createQuery(cq);
        if (size < Integer.MAX_VALUE) {
            query.setMaxResults(size);
        }
        if (offset > 0) query.setFirstResult(offset);
        return query.getResultList().stream().map(tuple -> unproxyEntity(tuple.get(0, entityClass))).toList();
    }

    private List<jakarta.persistence.criteria.Order> buildOffsetOrders(
            jakarta.persistence.criteria.CriteriaBuilder cb,
            jakarta.persistence.criteria.Root<E> root,
            Sort sort
    ) {
        List<jakarta.persistence.criteria.Order> orders = new ArrayList<>();
        if (sort == null || !sort.isSorted()) {
            return orders;
        }
        for (Sort.Order order : sort) {
            jakarta.persistence.criteria.Path<?> path = JpaCriteriaPathSupport.resolvePath(root, order.getProperty(), true);
            if (order.getNullHandling() == Sort.NullHandling.NULLS_FIRST) {
                orders.add(cb.asc(cb.selectCase().when(cb.isNull(path), 0).otherwise(1)));
            } else if (order.getNullHandling() == Sort.NullHandling.NULLS_LAST) {
                orders.add(cb.asc(cb.selectCase().when(cb.isNull(path), 1).otherwise(0)));
            }
            jakarta.persistence.criteria.Expression<?> expr =
                    (order.isIgnoreCase() && path.getJavaType() == String.class)
                            ? cb.lower(path.as(String.class))
                            : path;
            orders.add(order.isAscending() ? cb.asc(expr) : cb.desc(expr));
        }
        return orders;
    }

    private long countForSpec(Specification<E> spec) {
        if (getEntityManager() == null) {
            return repository.count(spec);
        }
        var cb = getEntityManager().getCriteriaBuilder();
        var cq = cb.createQuery(Long.class);
        var root = cq.from(entityClass);
        var predicate = spec != null ? spec.toPredicate(root, cq, cb) : null;
        if (predicate != null) {
            cq.where(predicate);
        }
        if (cq.isDistinct() && getIdentityPaths().size() > 1) {
            var tupleQuery = cb.createTupleQuery();
            var tupleRoot = tupleQuery.from(entityClass);
            var tuplePred = spec != null ? spec.toPredicate(tupleRoot, tupleQuery, cb) : null;
            if (tuplePred != null) {
                tupleQuery.where(tuplePred);
            }
            List<jakarta.persistence.criteria.Selection<?>> idSelections = new ArrayList<>();
            for (String idPath : getIdentityPaths()) {
                idSelections.add(JpaCriteriaPathSupport.resolvePath(tupleRoot, idPath, false));
            }
            tupleQuery.multiselect(idSelections).distinct(true);
            return getEntityManager().createQuery(tupleQuery).getResultList().size();
        }
        cq.select(cq.isDistinct() ? cb.countDistinct(root) : cb.count(root));
        cq.distinct(false);
        Long total = getEntityManager().createQuery(cq).getSingleResult();
        return total != null ? total : 0L;
    }

    private Specification<E> identitySpecification(ID id) {
        if (getIdentityPaths().size() == 1) {
            String path = getIdentityPaths().getFirst();
            Object value = id != null && CompositeIdSupport.isCompositeIdType(id.getClass())
                    ? ResourceKeysetSupport.read(id, path.substring(path.lastIndexOf('.') + 1)) : id;
            return (root, query, cb) -> cb.equal(JpaCriteriaPathSupport.resolvePath(root, path, true), value);
        }
        return (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> parts = new ArrayList<>();
            for (String path : getIdentityPaths()) {
                String component = path.substring(path.lastIndexOf('.') + 1);
                parts.add(cb.equal(JpaCriteriaPathSupport.resolvePath(root, path, true), ResourceKeysetSupport.read(id, component)));
            }
            return cb.and(parts.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }

    private ResolvedCursorQuery<E> resolveCursorQuery(FilterDTO filter, Sort sort) {
        boolean hadExplicitSort = sort != null && sort.isSorted();
        Sort effectiveSort = hadExplicitSort ? sort : getDefaultSort();
        ResourceFilterQuery<E> query = resolveResourceFilterQuery(filter, PageRequest.of(0, 1, effectiveSort), hadExplicitSort);
        Sort resolvedSort = query.pageable() != null && query.pageable().getSort() != null
                ? query.pageable().getSort()
                : effectiveSort;
        Sort deterministicSort = ensureDeterministicIdTieBreaker(resolvedSort);
        return new ResolvedCursorQuery<>(query.effectiveSpecification(), deterministicSort);
    }

    private Sort ensureDeterministicIdTieBreaker(Sort sort) {
        sort = expandResourceSort(sort);
        Sort tieBreaker = Sort.by(getIdentityPaths().stream().map(Sort.Order::asc).toList());
        if (sort == null || !sort.isSorted()) {
            return tieBreaker;
        }
        Set<String> existingProperties = sort.stream()
                .map(Sort.Order::getProperty)
                .collect(Collectors.toSet());
        List<Sort.Order> missingIdOrders = tieBreaker.stream()
                .filter(order -> !existingProperties.contains(order.getProperty()))
                .toList();
        if (missingIdOrders.isEmpty()) {
            return sort;
        }
        List<Sort.Order> combined = new ArrayList<>();
        sort.forEach(combined::add);
        combined.addAll(missingIdOrders);
        return Sort.by(combined);
    }

    private record ResolvedCursorQuery<E>(
            Specification<E> specification,
            Sort sort
    ) {
    }

    protected ID extractId(E entity) {
        return getResourceMapper().extractId(unproxyEntity(entity));
    }

    protected OptionMapper<E, ID> getOptionMapper() {
        return entity -> new OptionDTO<>(extractId(entity), computeOptionLabel(entity), null);
    }

    protected String computeOptionLabel(E entity) {
        if (entity == null) {
            return null;
        }

        Class<?> clazz = entity.getClass();
        for (Method method : getAllMethods(clazz)) {
            if (hasOptionLabelAnnotation(method)) {
                Object value = invokeSilently(entity, method);
                String stringValue = toNonBlankString(value);
                if (stringValue != null) {
                    return stringValue;
                }
            }
        }

        for (Field field : getAllFields(clazz)) {
            if (hasOptionLabelAnnotation(field)) {
                Object value = getFieldValueSilently(entity, field);
                String stringValue = toNonBlankString(value);
                if (stringValue != null) {
                    return stringValue;
                }
            }
        }

        String identityTitle = resolveIdentityTitle(entity);
        if (identityTitle != null) {
            return identityTitle;
        }

        for (String getterName : List.of("getLabel", "getNomeCompleto", "getNome", "getDescricao", "getTitle")) {
            Method method = findMethodIgnoreCase(clazz, getterName);
            if (method == null) {
                continue;
            }
            Object value = invokeSilently(entity, method);
            String stringValue = toNonBlankString(value);
            if (stringValue != null) {
                return stringValue;
            }
        }

        return CompositeIdSupport.stringify(extractId(entity));
    }

    protected EntityNotFoundException getNotFoundException() {
        return new EntityNotFoundException("Registro nao encontrado");
    }

    protected E findEntityById(ID id) {
        E entity = unproxyEntity(repository.findById(id).orElseThrow(this::getNotFoundException));
        enforceEntityAccessAllowed(entity, AccessMode.READ);
        return entity;
    }

    protected List<E> findAllEntities() {
        Sort defaultSort = safeDefaultSort();
        ResolvedResourceSort resolvedSort = defaultSort.isSorted()
                ? resolveAndValidateSort(defaultSort, false)
                : ResolvedResourceSort.UNSORTED;
        Specification<E> accessSpec = resolveEffectiveFilterAccessScope().specification();
        if (resolvedSort.requiresLeftJoin() && getEntityManager() != null && resolvedSort.jpaSort().isSorted()) {
            return executeOffsetEntityWindow(accessSpec, ensureDeterministicIdTieBreaker(resolvedSort.jpaSort()), 0, Integer.MAX_VALUE);
        }
        return repository.findAll(accessSpec, resolvedSort.jpaSort());
    }

    protected List<E> findEntitiesById(Collection<ID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        if (ids.stream().anyMatch(Objects::isNull)) throw new IllegalArgumentException("ids must not contain null");
        List<E> entities = repository.findAllById(ids).stream().map(this::unproxyEntity).toList();
        Set<ID> found = entities.stream().map(this::extractId).collect(Collectors.toSet());
        if (ids.stream().anyMatch(id -> !found.contains(id))) throw getNotFoundException();
        enforceEntitiesAccessAllowed(entities, AccessMode.READ);
        return entities;
    }

    /** Verifies item authorization after primary-key lookup, preserving missing-item 404 semantics. */
    protected void assertEntityAccessAllowed(E entity) { }

    /**
     * Collection authorization boundary. Hosts may preload shared authorization facts in one
     * bounded query; the default preserves the individual guard for every returned entity.
     * This hook never replaces the mandatory SQL filter access scope.
     */
    protected void assertEntitiesAccessAllowed(Collection<E> entities) {
        entities.forEach(this::assertEntityAccessAllowed);
    }

    protected final void enforceEntityAccessAllowed(E entity, AccessMode mode) {
        assertEntityAccessAllowed(entity);
        AccessMode effectiveMode = mode != null ? mode : AccessMode.READ;
        for (ResourceGovernanceInterceptor interceptor : getResourceGovernanceInterceptors()) {
            interceptor.verifyEntityAccess(this, entity, effectiveMode);
        }
    }

    protected final void enforceEntitiesAccessAllowed(Collection<E> entities, AccessMode mode) {
        if (entities == null || entities.isEmpty()) {
            return;
        }
        assertEntitiesAccessAllowed(entities);
        AccessMode effectiveMode = mode != null ? mode : AccessMode.READ;
        for (ResourceGovernanceInterceptor interceptor : getResourceGovernanceInterceptors()) {
            interceptor.verifyEntitiesAccess(this, entities, effectiveMode);
        }
    }

    /**
     * Resolves the mandatory server-side row scope for resource filter queries.
     *
     * <p>The default is explicitly unrestricted so existing global resources preserve their
     * behavior. Applications with row-level authorization should override this hook and return a
     * restricted or denied scope from authenticated server context. A client {@code FilterDTO},
     * {@code includeIds}, aliases, or textual matching must never decide this scope.</p>
     */
    protected ResourceFilterAccessScope<E> resolveResourceFilterAccessScope() {
        return ResourceFilterAccessScope.unrestricted();
    }

    protected final ResourceFilterAccessScope<E> resolveEffectiveFilterAccessScope() {
        ResourceFilterAccessScope<E> scope = Objects.requireNonNull(
                resolveResourceFilterAccessScope(),
                "resolveResourceFilterAccessScope() must return an explicit scope"
        );
        for (ResourceGovernanceInterceptor interceptor : getResourceGovernanceInterceptors()) {
            ResourceFilterAccessScope<E> customized = interceptor.customizeFilterAccessScope(this, scope);
            if (customized != null) {
                scope = customized;
            }
        }
        return scope;
    }

    protected Page<E> filterEntities(FilterDTO filterDTO, Pageable pageable) {
        ResourceFilterQuery<E> query = resolveResourceFilterQuery(filterDTO, pageable);
        return executeFilterPage(query);
    }

    protected Page<E> filterEntitiesWithIncludeIds(FilterDTO filter, Pageable pageable, Collection<ID> includeIds) {
        ResourceFilterQuery<E> query = resolveResourceFilterQuery(filter, pageable);
        Page<E> page = executeFilterPage(query);
        enforceEntitiesAccessAllowed(page.getContent(), AccessMode.READ);
        if (includeIds == null || includeIds.isEmpty()) {
            return page;
        }

        Set<ID> orderedIds = new LinkedHashSet<>(includeIds);
        Map<ID, E> ensured = new HashMap<>();
        List<E> remaining = new ArrayList<>();

        for (E entity : page.getContent()) {
            ID entityId = extractId(entity);
            if (orderedIds.contains(entityId)) {
                ensured.put(entityId, entity);
            } else {
                remaining.add(entity);
            }
        }

        Pageable effectivePageable = page.getPageable();
        if (effectivePageable.isPaged() && effectivePageable.getPageNumber() != 0) {
            return new PageImpl<>(remaining, effectivePageable, page.getTotalElements());
        }

        List<ID> missing = orderedIds.stream().filter(id -> !ensured.containsKey(id)).toList();
        if (!missing.isEmpty()) {
            List<E> included = findEntitiesByIdWithinAccessScope(missing, query.accessSpecification());
            enforceEntitiesAccessAllowed(included, AccessMode.READ);
            included.forEach(entity -> ensured.put(extractId(entity), entity));
        }

        List<E> merged = new ArrayList<>(orderedIds.size() + remaining.size());
        orderedIds.forEach(id -> {
            E entity = ensured.get(id);
            if (entity != null) {
                merged.add(entity);
            }
        });
        merged.addAll(remaining);

        return new PageImpl<>(merged, effectivePageable, page.getTotalElements());
    }

    private GenericSpecification<E> buildResourceSpecification(FilterDTO filter, Pageable pageable) {
        if (filter == null) return new GenericSpecification<>((root, query, cb) -> cb.conjunction(), pageable);
        return getSpecificationsBuilder().buildSpecification(filter, pageable, customFieldDefinitions, customFieldTenant, resolveResourceKey());
    }

    protected final ResourceFilterQuery<E> resolveResourceFilterQuery(FilterDTO filter, Pageable pageable) {
        boolean hadExplicitSort = pageable != null && pageable.getSort().isSorted();
        return resolveResourceFilterQuery(filter, pageable, hadExplicitSort);
    }

    private ResourceFilterQuery<E> resolveResourceFilterQuery(FilterDTO filter, Pageable pageable, boolean explicitClientSort) {
        Pageable basePageable = pageable != null ? pageable : Pageable.unpaged();
        boolean hadExplicitSort = basePageable.getSort().isSorted();
        Sort requestedSort = hadExplicitSort
                ? basePageable.getSort()
                : (basePageable.isPaged() ? getDefaultSort() : Sort.unsorted());

        ResolvedResourceSort resolvedSort = requestedSort != null && requestedSort.isSorted()
                ? resolveAndValidateSort(requestedSort, explicitClientSort && hadExplicitSort)
                : ResolvedResourceSort.UNSORTED;

        Pageable specPageable;
        if (isStrictSortValidationEnabled()) {
            specPageable = basePageable.isPaged()
                    ? PageRequest.of(basePageable.getPageNumber(), basePageable.getPageSize(), Sort.unsorted())
                    : Pageable.unpaged();
        } else {
            specPageable = basePageable.isPaged()
                    ? PageRequest.of(basePageable.getPageNumber(), basePageable.getPageSize(), requestedSort)
                    : Pageable.unpaged(requestedSort);
        }
        GenericSpecification<E> functional = buildResourceSpecification(filter, specPageable);

        Sort finalJpaSort = resolvedSort.jpaSort();
        boolean finalRequiresLeftJoin = resolvedSort.requiresLeftJoin();
        if (!isStrictSortValidationEnabled()
                && functional.pageable() != null
                && functional.pageable().getSort().isSorted()) {
            finalJpaSort = expandResourceSort(functional.pageable().getSort());
            finalRequiresLeftJoin = finalJpaSort.stream()
                    .anyMatch(o -> JpaCriteriaPathSupport.requiresLeftJoinForSort(entityClass, o.getProperty()));
        }

        Pageable effectivePageable = basePageable.isPaged()
                ? PageRequest.of(basePageable.getPageNumber(), basePageable.getPageSize(), finalJpaSort)
                : Pageable.unpaged(finalJpaSort);
        Pageable logicalPageable = basePageable.isPaged()
                ? PageRequest.of(basePageable.getPageNumber(), basePageable.getPageSize(), resolvedSort.logicalSort())
                : Pageable.unpaged(resolvedSort.logicalSort());

        ResourceFilterAccessScope<E> accessScope = resolveEffectiveFilterAccessScope();
        Specification<E> access = accessScope.specification();
        return new ResourceFilterQuery<>(
                access,
                access.and(functional.spec()),
                effectivePageable,
                logicalPageable,
                finalRequiresLeftJoin
        );
    }

    private List<E> findEntitiesByIdWithinAccessScope(Collection<ID> ids, Specification<E> accessSpecification) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        Specification<E> requestedIds = selectionSpecification(ids);
        return repository.findAll(accessSpecification.and(requestedIds));
    }

    /**
     * Resolves human-readable display titles for a batch of entity IDs strictly within the
     * current tenant/access scope ({@link #resolveResourceFilterAccessScope()}).
     *
     * <p>Executes a single bounded query via {@link #findEntitiesByIdWithinAccessScope} and never
     * leaks titles of records outside the caller's authorized scope.</p>
     */
    @Transactional(readOnly = true)
    public Map<ID, String> resolveScopedTitlesByIds(Collection<ID> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Set<ID> distinctIds = ids.stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (distinctIds.isEmpty()) {
            return Map.of();
        }
        ResourceFilterAccessScope<E> accessScope = resolveEffectiveFilterAccessScope();
        List<E> entities = findEntitiesByIdWithinAccessScope(distinctIds, accessScope.specification());
        enforceEntitiesAccessAllowed(entities, AccessMode.READ);
        Map<ID, String> titles = new LinkedHashMap<>();
        for (E entity : entities) {
            E unproxied = unproxyEntity(entity);
            ID id = extractId(unproxied);
            String title = computeOptionLabel(unproxied);
            if (id != null && title != null) {
                titles.put(id, title);
            }
        }
        return Map.copyOf(titles);
    }

    protected record ResourceFilterQuery<E>(
            Specification<E> accessSpecification,
            Specification<E> effectiveSpecification,
            Pageable pageable,
            Pageable logicalPageable,
            boolean requiresLeftJoin
    ) {
        public ResourceFilterQuery(
                Specification<E> accessSpecification,
                Specification<E> effectiveSpecification,
                Pageable pageable
        ) {
            this(accessSpecification, effectiveSpecification, pageable, pageable, false);
        }
    }

    protected FilterDTO sanitizeFilter(FilterDTO filter, OptionSourceDescriptor descriptor) {
        if (filter == null || descriptor == null || !descriptor.policy().excludeSelfField()) {
            return filter;
        }
        try {
            var constructor = filter.getClass().getDeclaredConstructor();
            constructor.setAccessible(true);
            @SuppressWarnings("unchecked")
            FilterDTO copy = (FilterDTO) constructor.newInstance();
            for (Field field : getAllFields(filter.getClass())) {
                field.setAccessible(true);
                Object value = field.get(filter);
                if (field.getName().equals(descriptor.effectiveFilterField())) {
                    value = null;
                }
                field.set(copy, value);
            }
            return copy;
        } catch (ReflectiveOperationException ex) {
            throw new IllegalArgumentException("Option source filter could not be sanitized: " + descriptor.key(), ex);
        }
    }

    /**
     * Applies resource-owned constraints to every execution path of a derived option source.
     *
     * <p>The option-source descriptor describes discovery and query capabilities, but it must not
     * become the authority for row-level access. A resource with a principal-dependent scope can
     * override this hook to intersect the supplied filter (or create one for GET by-ids) before
     * the JPA specification is derived.</p>
     */
    protected FilterDTO normalizeOptionSourceFilter(
            OptionSourceDescriptor descriptor,
            OptionSourceOperation operation,
            FilterDTO filter
    ) {
        return filter;
    }

    protected OptionSourceDescriptor resolveEffectiveOptionSource(String sourceKey) {
        OptionSourceDescriptor descriptor = resolveOptionSource(sourceKey);
        if (optionSourceEligibility == null) {
            return descriptor;
        }
        return optionSourceEligibility.resolveEffectiveDescriptor(descriptor, resolveEffectiveStatsFieldRegistry());
    }

    protected List<ResolvedStatsMetric> resolveMetrics(List<StatsMetricRequest> metrics, String operationName) {
        return resolveMetrics(metrics, operationName, resolveEffectiveStatsFieldRegistry());
    }

    private List<ResolvedStatsMetric> resolveMetrics(
            List<StatsMetricRequest> metrics,
            String operationName,
            StatsFieldRegistry effectiveRegistry
    ) {
        return metrics.stream()
                .map(metric -> new ResolvedStatsMetric(
                        metric,
                        statsEligibility.resolveMetricField(metric, effectiveRegistry, operationName)
                ))
                .toList();
    }

    private Optional<ResourceStateSnapshot> resolveEffectiveStateSnapshot(E entity) {
        if (entity == null || !isResourceStateSnapshotSupported()) {
            return Optional.empty();
        }
        Optional<ResourceStateSnapshot> custom = toResourceStateSnapshot(entity);
        ResourceStateSnapshot base = custom.orElse(null);
        if (base == null) {
            String autoState = readResourceStateValue(entity);
            if (autoState == null) {
                return Optional.empty();
            }
            base = ResourceStateSnapshot.of(autoState);
        }
        if (actionDefinitionRegistryProvider == null) {
            return Optional.of(base);
        }
        ActionDefinitionRegistry registry = actionDefinitionRegistryProvider.getIfAvailable();
        if (registry == null) {
            return Optional.of(base);
        }
        List<ActionDefinition> actions = registry.findByResourceKey(resolveResourceKey());
        if (actions == null || actions.isEmpty()) {
            return Optional.of(base);
        }
        Map<String, Object> enrichedMetadata = new LinkedHashMap<>(base.metadata());
        String currentState = base.state() != null ? base.state().trim() : null;
        for (ActionDefinition action : actions) {
            if (action == null || action.id() == null || action.id().isBlank()) {
                continue;
            }
            String actionId = action.id().trim();
            if ((action.scope() == null || action.scope() == ActionScope.ITEM)
                    && action.allowedStates() != null && !action.allowedStates().isEmpty()
                    && currentState != null && !currentState.isEmpty()) {
                boolean allowed = action.allowedStates().contains(currentState);
                enrichedMetadata.putIfAbsent(
                        DefaultResourceAvailabilityService.ACTION_PREFIX + "." + actionId + "."
                                + DefaultResourceAvailabilityService.KEY_ALLOWED,
                        allowed
                );
                if (!allowed) {
                    String reason = action.disallowedStateReason() != null && !action.disallowedStateReason().isBlank()
                            ? action.disallowedStateReason().trim()
                            : "resource-state-blocked";
                    enrichedMetadata.putIfAbsent(
                            DefaultResourceAvailabilityService.ACTION_PREFIX + "." + actionId + "."
                                    + DefaultResourceAvailabilityService.KEY_REASON,
                            reason
                    );
                }
            }
            if (action.legalBasisRef() != null && !action.legalBasisRef().isBlank()) {
                enrichedMetadata.putIfAbsent(
                        DefaultResourceAvailabilityService.ACTION_PREFIX + "." + actionId + "."
                                + DefaultResourceAvailabilityService.KEY_LEGAL_BASIS,
                        action.legalBasisRef().trim()
                );
            }
        }
        return Optional.of(new ResourceStateSnapshot(base.state(), enrichedMetadata));
    }

    private String readResourceStateValue(Object target) {
        if (target == null) {
            return null;
        }
        Class<?> clazz = target.getClass();
        for (Field field : getAllFields(clazz)) {
            if (AnnotatedElementUtils.hasAnnotation(field, ResourceState.class)) {
                field.setAccessible(true);
                try {
                    String text = extractResourceStateText(field.get(target));
                    if (text != null) {
                        return text;
                    }
                } catch (IllegalAccessException ignored) {
                }
            }
        }
        for (Method method : getAllMethods(clazz)) {
            if (method.getParameterCount() == 0 && AnnotatedElementUtils.hasAnnotation(method, ResourceState.class)) {
                method.setAccessible(true);
                try {
                    String text = extractResourceStateText(method.invoke(target));
                    if (text != null) {
                        return text;
                    }
                } catch (ReflectiveOperationException ignored) {
                }
            }
        }
        return null;
    }

    private String extractResourceStateText(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Enum<?> enumValue) {
            return enumValue.name();
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private boolean isAccessDeniedException(Throwable ex) {
        for (Class<?> current = ex == null ? null : ex.getClass();
             current != null && current != Object.class;
             current = current.getSuperclass()) {
            String name = current.getName();
            if ("org.springframework.security.access.AccessDeniedException".equals(name)
                    || "org.springframework.security.authorization.AuthorizationDeniedException".equals(name)) {
                return true;
            }
        }
        return false;
    }

    private String resolveIdentityTitle(E entity) {
        if (entity == null) {
            return null;
        }
        for (Class<?> sourceType : List.of(getEntityClass(), getClass(), getResponseType())) {
            if (sourceType == null) {
                continue;
            }
            ResourceIdentity identity = findResourceIdentityAnnotation(sourceType);
            if (identity == null) {
                continue;
            }
            String fieldPath = !identity.titleField().isBlank()
                    ? identity.titleField().trim()
                    : !identity.displayLabelField().isBlank() ? identity.displayLabelField().trim() : null;
            if (fieldPath == null) {
                continue;
            }
            String text = readIdentityPathSilently(entity, fieldPath);
            if (text != null) {
                return text;
            }
        }
        return null;
    }

    private ResourceIdentity findResourceIdentityAnnotation(Class<?> type) {
        ResourceIdentity direct = AnnotatedElementUtils.findMergedAnnotation(type, ResourceIdentity.class);
        if (direct != null) {
            return direct;
        }
        ApiResource apiResource = AnnotatedElementUtils.findMergedAnnotation(type, ApiResource.class);
        return apiResource != null ? apiResource.identity() : null;
    }

    private String readIdentityPathSilently(E entity, String path) {
        try {
            return toNonBlankString(ResourceKeysetSupport.read(entity, path));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private boolean hasOptionLabelAnnotation(java.lang.reflect.AnnotatedElement element) {
        return Arrays.stream(element.getAnnotations())
                .anyMatch(annotation -> "OptionLabel".equals(annotation.annotationType().getSimpleName()));
    }

    private Method findMethodIgnoreCase(Class<?> clazz, String methodName) {
        for (Method method : getAllMethods(clazz)) {
            if (method.getParameterCount() == 0 && method.getName().equalsIgnoreCase(methodName)) {
                return method;
            }
        }
        return null;
    }

    private Object invokeSilently(E entity, Method method) {
        try {
            method.setAccessible(true);
            return method.invoke(entity);
        } catch (ReflectiveOperationException ex) {
            return null;
        }
    }

    private Object getFieldValueSilently(E entity, Field field) {
        try {
            field.setAccessible(true);
            return field.get(entity);
        } catch (IllegalAccessException ex) {
            return null;
        }
    }

    private String toNonBlankString(Object value) {
        if (value == null) {
            return null;
        }
        String result = String.valueOf(value).trim();
        return result.isEmpty() ? null : result;
    }

    protected List<Field> getAllFields(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        Class<?> current = type;
        while (current != null && current != Object.class) {
            fields.addAll(Arrays.asList(current.getDeclaredFields()));
            current = current.getSuperclass();
        }
        return fields;
    }

    protected Method[] getAllMethods(Class<?> type) {
        List<Method> methods = new ArrayList<>();
        Class<?> current = type;
        while (current != null && current != Object.class) {
            methods.addAll(Arrays.asList(current.getDeclaredMethods()));
            current = current.getSuperclass();
        }
        return methods.toArray(new Method[0]);
    }
}
