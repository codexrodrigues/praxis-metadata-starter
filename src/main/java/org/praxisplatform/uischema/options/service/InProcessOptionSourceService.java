package org.praxisplatform.uischema.options.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainLineage;
import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.praxisplatform.uischema.dto.OptionDTO;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.filter.range.RangePayloadNormalizer;
import org.praxisplatform.uischema.filter.relativeperiod.RelativePeriodPayloadNormalizer;
import org.praxisplatform.uischema.filter.web.FilterPayloadNormalizer;
import org.praxisplatform.uischema.id.CompositeIdSupport;
import org.praxisplatform.uischema.options.EntityLookupDescriptor;
import org.praxisplatform.uischema.options.LookupDisplayDescriptor;
import org.praxisplatform.uischema.options.LookupDisplayFieldDescriptor;
import org.praxisplatform.uischema.options.LookupFilterRequest;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.OptionSourceExecutionMode;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.options.UnknownOptionSourceException;
import org.praxisplatform.uischema.schema.DomainLineageResolver;
import org.praxisplatform.uischema.schema.DomainSchemaGovernance;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.convert.support.DefaultConversionService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * In-process facade for executing governed option-source and standard resource option
 * {@code filter} and {@code by-ids} lookups without HTTP loopback calls or {@code RequestContextHolder}.
 *
 * <p>
 * When the option source belongs to an {@link AbstractResourceQueryController}, invocations route
 * directly through the Spring-proxied controller bean so {@code @PreAuthorize} annotations on the
 * controller and service, request limits ({@code paginationMaxSize} / {@code byIdsMax}), filter
 * payload normalizers, {@code ResourceGovernanceInterceptor} hooks ({@code applyOptionsGovernance}),
 * and {@code @DomainGovernance} AI-visibility policies remain identical to HTTP requests.
 * </p>
 *
 * <p>
 * Standalone (controller-less and service-less) descriptors fail closed unless a
 * {@link StandaloneOptionSourceAuthorizer} bean explicitly authorizes non-JPA execution.
 * </p>
 */
public class InProcessOptionSourceService {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int DEFAULT_MAX_PAGE_SIZE = 200;
    public static final int DEFAULT_MAX_BY_IDS = 200;

    private static final String STANDARD_FILTER_SUFFIX = "/options/filter";
    private static final String STANDARD_BY_IDS_SUFFIX = "/options/by-ids";

    private final OptionSourceRegistry optionSourceRegistry;
    private final OptionSourceQueryExecutor optionSourceQueryExecutor;
    private final Supplier<List<BaseResourceQueryService<?, ?, ?>>> queryServicesSupplier;
    private final Supplier<List<AbstractResourceQueryController<?, ?, ?>>> controllersSupplier;
    private final ObjectMapper objectMapper;
    private final List<FilterPayloadNormalizer> payloadNormalizers;
    private final int paginationMaxSize;
    private final int byIdsMax;
    private final String contextBasePath;
    private final StandaloneOptionSourceAuthorizer standaloneAuthorizer;

    public InProcessOptionSourceService(
            OptionSourceRegistry optionSourceRegistry,
            OptionSourceQueryExecutor optionSourceQueryExecutor,
            ObjectProvider<BaseResourceQueryService<?, ?, ?>> queryServicesProvider,
            ObjectProvider<AbstractResourceQueryController<?, ?, ?>> controllersProvider,
            ObjectMapper objectMapper
    ) {
        this(
                optionSourceRegistry,
                optionSourceQueryExecutor,
                queryServicesProvider,
                controllersProvider,
                objectMapper,
                null,
                DEFAULT_MAX_PAGE_SIZE,
                DEFAULT_MAX_BY_IDS,
                "",
                null
        );
    }

    public InProcessOptionSourceService(
            OptionSourceRegistry optionSourceRegistry,
            OptionSourceQueryExecutor optionSourceQueryExecutor,
            ObjectProvider<BaseResourceQueryService<?, ?, ?>> queryServicesProvider,
            ObjectProvider<AbstractResourceQueryController<?, ?, ?>> controllersProvider,
            ObjectMapper objectMapper,
            ObjectProvider<FilterPayloadNormalizer> payloadNormalizersProvider,
            int paginationMaxSize,
            int byIdsMax,
            String contextBasePath,
            StandaloneOptionSourceAuthorizer standaloneAuthorizer
    ) {
        this(
                optionSourceRegistry,
                optionSourceQueryExecutor,
                queryServicesProvider != null
                        ? () -> queryServicesProvider.orderedStream().toList()
                        : List::of,
                controllersProvider != null
                        ? () -> controllersProvider.orderedStream().toList()
                        : List::of,
                objectMapper,
                resolveNormalizers(payloadNormalizersProvider),
                paginationMaxSize,
                byIdsMax,
                contextBasePath,
                standaloneAuthorizer
        );
    }

    public InProcessOptionSourceService(
            OptionSourceRegistry optionSourceRegistry,
            OptionSourceQueryExecutor optionSourceQueryExecutor,
            ObjectProvider<BaseResourceQueryService<?, ?, ?>> queryServicesProvider,
            ObjectMapper objectMapper
    ) {
        this(optionSourceRegistry, optionSourceQueryExecutor, queryServicesProvider, null, objectMapper);
    }

    public InProcessOptionSourceService(
            OptionSourceRegistry optionSourceRegistry,
            OptionSourceQueryExecutor optionSourceQueryExecutor,
            List<BaseResourceQueryService<?, ?, ?>> queryServices,
            ObjectMapper objectMapper
    ) {
        this(
                optionSourceRegistry,
                optionSourceQueryExecutor,
                queryServices == null ? List::of : () -> List.copyOf(queryServices),
                List::of,
                objectMapper,
                defaultNormalizers(),
                DEFAULT_MAX_PAGE_SIZE,
                DEFAULT_MAX_BY_IDS,
                "",
                null
        );
    }

    public InProcessOptionSourceService(
            OptionSourceRegistry optionSourceRegistry,
            OptionSourceQueryExecutor optionSourceQueryExecutor,
            List<BaseResourceQueryService<?, ?, ?>> queryServices,
            List<AbstractResourceQueryController<?, ?, ?>> controllers,
            ObjectMapper objectMapper,
            List<FilterPayloadNormalizer> payloadNormalizers,
            int paginationMaxSize,
            int byIdsMax,
            String contextBasePath,
            StandaloneOptionSourceAuthorizer standaloneAuthorizer
    ) {
        this(
                optionSourceRegistry,
                optionSourceQueryExecutor,
                queryServices == null ? List::of : () -> List.copyOf(queryServices),
                controllers == null ? List::of : () -> List.copyOf(controllers),
                objectMapper,
                payloadNormalizers,
                paginationMaxSize,
                byIdsMax,
                contextBasePath,
                standaloneAuthorizer
        );
    }

    private InProcessOptionSourceService(
            OptionSourceRegistry optionSourceRegistry,
            OptionSourceQueryExecutor optionSourceQueryExecutor,
            Supplier<List<BaseResourceQueryService<?, ?, ?>>> queryServicesSupplier,
            Supplier<List<AbstractResourceQueryController<?, ?, ?>>> controllersSupplier,
            ObjectMapper objectMapper,
            List<FilterPayloadNormalizer> payloadNormalizers,
            int paginationMaxSize,
            int byIdsMax,
            String contextBasePath,
            StandaloneOptionSourceAuthorizer standaloneAuthorizer
    ) {
        this.optionSourceRegistry = optionSourceRegistry != null
                ? optionSourceRegistry
                : OptionSourceRegistry.empty();
        this.optionSourceQueryExecutor = Objects.requireNonNull(
                optionSourceQueryExecutor,
                "optionSourceQueryExecutor"
        );
        this.queryServicesSupplier = queryServicesSupplier;
        this.controllersSupplier = controllersSupplier != null ? controllersSupplier : List::of;
        this.objectMapper = objectMapper != null
                ? objectMapper
                : new ObjectMapper()
                        .findAndRegisterModules()
                        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        this.payloadNormalizers = payloadNormalizers == null || payloadNormalizers.isEmpty()
                ? defaultNormalizers()
                : List.copyOf(payloadNormalizers);
        this.paginationMaxSize = paginationMaxSize > 0 ? paginationMaxSize : DEFAULT_MAX_PAGE_SIZE;
        this.byIdsMax = byIdsMax > 0 ? byIdsMax : DEFAULT_MAX_BY_IDS;
        this.contextBasePath = normalizePath(contextBasePath);
        this.standaloneAuthorizer = standaloneAuthorizer;
    }

    private static List<FilterPayloadNormalizer> resolveNormalizers(
            ObjectProvider<FilterPayloadNormalizer> provider
    ) {
        if (provider != null) {
            List<FilterPayloadNormalizer> beans = provider.orderedStream().toList();
            if (!beans.isEmpty()) {
                return beans;
            }
        }
        return defaultNormalizers();
    }

    private static List<FilterPayloadNormalizer> defaultNormalizers() {
        return List.of(new RangePayloadNormalizer(), new RelativePeriodPayloadNormalizer());
    }

    /** Resolves an {@link OptionSourceDescriptor} by normalized {@code resourcePath} and {@code sourceKey}. */
    public Optional<OptionSourceDescriptor> resolveDescriptor(String resourcePath, String sourceKey) {
        if (!StringUtils.hasText(resourcePath) || !StringUtils.hasText(sourceKey)) {
            return Optional.empty();
        }
        String normalizedPath = normalizePath(resourcePath);
        String trimmedKey = sourceKey.trim();
        PathMatchTiers tiers = buildPathMatchTiers(normalizedPath, null);
        for (Set<String> tierPaths : tiers.tiers()) {
            Optional<OptionSourceDescriptor> fromRegistry = resolveRegistryDescriptorInTier(tierPaths, trimmedKey);
            if (fromRegistry.isPresent()) {
                return fromRegistry;
            }
            ControllerMatch controllerMatch = findMatchingControllerInTier(tierPaths, trimmedKey);
            if (controllerMatch != null && controllerMatch.descriptor() != null) {
                return Optional.of(controllerMatch.descriptor());
            }
            BaseResourceQueryService<?, ?, ?> service = findMatchingServiceInTier(tierPaths, trimmedKey);
            if (service != null) {
                return Optional.ofNullable(service.resolveOptionSource(trimmedKey));
            }
        }
        return Optional.empty();
    }

    /**
     * Checks declaratively whether the given option-source allows AI visibility
     * ({@code @DomainGovernance} / {@code @DomainLineage} with {@code aiUsage.visibility == "allow"}
     * and non-denied reasoning/credential policy). Fails closed when the source cannot be resolved.
     */
    public boolean isAiVisibilityAllowed(String resourcePath, String sourceKey) {
        if (!StringUtils.hasText(resourcePath) || !StringUtils.hasText(sourceKey)) {
            return false;
        }
        String normalizedPath = normalizePath(resourcePath);
        String trimmedKey = sourceKey.trim();
        PathMatchTiers tiers = buildPathMatchTiers(normalizedPath, null);
        ResourceResolution resolution = resolveResourceOwner(tiers, trimmedKey);
        if (resolution.controller() != null) {
            ControllerMatch match = resolution.controller();
            return isGovernanceAllowedForOptionSource(
                    AopProxyUtils.ultimateTargetClass(match.controller()),
                    resolveControllerResponseDtoClass(match.controller()),
                    resolveControllerFilterDtoClass(match.controller()),
                    match.descriptor(),
                    Set.of()
            );
        }
        if (resolution.service() != null) {
            BaseResourceQueryService<?, ?, ?> service = resolution.service();
            OptionSourceDescriptor descriptor = service.resolveOptionSource(trimmedKey);
            return isGovernanceAllowedForOptionSource(
                    null,
                    resolveServiceResponseDtoClass(service),
                    resolveServiceFilterDtoClass(service),
                    descriptor,
                    Set.of()
            );
        }
        OptionSourceDescriptor descriptor = resolveRegistryDescriptor(tiers, trimmedKey).orElse(null);
        if (descriptor == null) {
            return false;
        }
        return isGovernanceAllowedForOptionSource(null, null, null, descriptor, Set.of());
    }

    /**
     * Checks declaratively whether standard {@code /options/filter} and {@code /options/by-ids}
     * lookups on {@code resourcePath} allow AI visibility. Fails closed if no owner resolves.
     */
    public boolean isResourceOptionsAiVisibilityAllowed(String resourcePath) {
        if (!StringUtils.hasText(resourcePath)) {
            return false;
        }
        String baseResourcePath = stripStandardOptionsSuffix(normalizePath(resourcePath));
        PathMatchTiers tiers = buildPathMatchTiers(baseResourcePath, null);
        AbstractResourceQueryController<?, ?, ?> controller = findMatchingControllerForResource(tiers);
        if (controller != null) {
            return isGovernanceAllowedForResourceOptions(
                    AopProxyUtils.ultimateTargetClass(controller),
                    resolveControllerResponseDtoClass(controller),
                    resolveControllerFilterDtoClass(controller),
                    Set.of()
            );
        }
        BaseResourceQueryService<?, ?, ?> service = findMatchingServiceForResource(tiers);
        if (service != null) {
            AbstractResourceQueryController<?, ?, ?> owningController = findOwningControllerForService(service);
            if (owningController != null) {
                return isGovernanceAllowedForResourceOptions(
                        AopProxyUtils.ultimateTargetClass(owningController),
                        resolveControllerResponseDtoClass(owningController),
                        resolveControllerFilterDtoClass(owningController),
                        Set.of()
                );
            }
            return isGovernanceAllowedForResourceOptions(
                    null,
                    resolveServiceResponseDtoClass(service),
                    resolveServiceFilterDtoClass(service),
                    Set.of()
            );
        }
        return false;
    }

    /**
     * Executes an option-source {@code filter} lookup in-process using the explicit
     * {@link OptionSourceInvocationContext}. When {@code sourceKey} is blank and
     * {@code resourcePath} targets {@code .../options/filter}, delegates to the standard
     * resource options endpoint.
     */
    public Page<OptionDTO<Object>> filterOptions(
            String resourcePath,
            String sourceKey,
            InProcessOptionSourceFilterRequest request,
            Pageable pageable,
            OptionSourceInvocationContext context
    ) {
        String normalizedPath = requireResourcePath(resourcePath);
        if (!StringUtils.hasText(sourceKey) && normalizedPath.endsWith(STANDARD_FILTER_SUFFIX)) {
            Map<String, Object> rawFilter = request != null ? request.filter() : Map.of();
            return filterResourceOptions(normalizedPath, rawFilter, pageable, context);
        }
        String trimmedKey = requireSourceKey(sourceKey);
        InProcessOptionSourceFilterRequest effectiveRequest = request != null
                ? request
                : InProcessOptionSourceFilterRequest.empty();
        Pageable effectivePageable = pageable != null ? pageable : PageRequest.of(0, DEFAULT_PAGE_SIZE);
        enforcePaginationLimit(effectivePageable);
        OptionSourceInvocationContext effectiveContext = context != null
                ? context
                : OptionSourceInvocationContext.empty();

        return withInvocationScope(effectiveContext, () -> {
            PathMatchTiers tiers = buildPathMatchTiers(normalizedPath, effectiveContext);
            ResourceResolution resolution = resolveResourceOwner(tiers, trimmedKey);
            if (resolution.controller() != null) {
                return executeControllerFilter(
                        resolution.controller(),
                        trimmedKey,
                        effectiveRequest,
                        effectivePageable
                );
            }
            if (resolution.service() != null) {
                return executeServiceFilter(
                        resolution.service(),
                        trimmedKey,
                        effectiveRequest,
                        effectivePageable
                );
            }
            OptionSourceDescriptor descriptor = resolveRegistryDescriptor(tiers, trimmedKey)
                    .orElseThrow(() -> new UnknownOptionSourceException(null, trimmedKey));
            return executeStandaloneFilter(descriptor, effectiveRequest, effectivePageable, effectiveContext);
        });
    }

    /**
     * Executes an option-source {@code by-ids} reload lookup in-process using the explicit
     * {@link OptionSourceInvocationContext}. When {@code sourceKey} is blank and
     * {@code resourcePath} targets {@code .../options/by-ids}, delegates to the standard
     * resource options endpoint.
     */
    public List<OptionDTO<Object>> byIdsOptions(
            String resourcePath,
            String sourceKey,
            InProcessOptionSourceByIdsRequest request,
            OptionSourceInvocationContext context
    ) {
        String normalizedPath = requireResourcePath(resourcePath);
        if (!StringUtils.hasText(sourceKey) && normalizedPath.endsWith(STANDARD_BY_IDS_SUFFIX)) {
            Collection<Object> ids = request != null ? request.ids() : List.of();
            return byIdsResourceOptions(normalizedPath, ids, context);
        }
        String trimmedKey = requireSourceKey(sourceKey);
        InProcessOptionSourceByIdsRequest effectiveRequest = request != null
                ? request
                : InProcessOptionSourceByIdsRequest.ofIds(List.of());
        enforceByIdsLimit(effectiveRequest.ids());
        OptionSourceInvocationContext effectiveContext = context != null
                ? context
                : OptionSourceInvocationContext.empty();

        return withInvocationScope(effectiveContext, () -> {
            PathMatchTiers tiers = buildPathMatchTiers(normalizedPath, effectiveContext);
            ResourceResolution resolution = resolveResourceOwner(tiers, trimmedKey);
            if (resolution.controller() != null) {
                return executeControllerByIds(
                        resolution.controller(),
                        trimmedKey,
                        effectiveRequest
                );
            }
            if (resolution.service() != null) {
                return executeServiceByIds(
                        resolution.service(),
                        trimmedKey,
                        effectiveRequest
                );
            }
            OptionSourceDescriptor descriptor = resolveRegistryDescriptor(tiers, trimmedKey)
                    .orElseThrow(() -> new UnknownOptionSourceException(null, trimmedKey));
            return executeStandaloneByIds(descriptor, effectiveRequest, effectiveContext);
        });
    }

    /**
     * Executes the standard resource {@code /options/filter} surface through the proxied
     * {@link AbstractResourceQueryController} (or owning {@link BaseResourceQueryService}),
     * preserving {@code @PreAuthorize}, {@code applyOptionsGovernance}, pagination limits, and
     * payload normalizers.
     */
    public Page<OptionDTO<Object>> filterResourceOptions(
            String resourcePath,
            Map<String, Object> filter,
            Pageable pageable,
            OptionSourceInvocationContext context
    ) {
        String baseResourcePath = stripStandardOptionsSuffix(requireResourcePath(resourcePath));
        Map<String, Object> effectiveFilter = filter != null ? filter : Map.of();
        Pageable effectivePageable = pageable != null ? pageable : PageRequest.of(0, DEFAULT_PAGE_SIZE);
        enforcePaginationLimit(effectivePageable);
        OptionSourceInvocationContext effectiveContext = context != null
                ? context
                : OptionSourceInvocationContext.empty();

        return withInvocationScope(effectiveContext, () -> {
            PathMatchTiers tiers = buildPathMatchTiers(baseResourcePath, effectiveContext);
            AbstractResourceQueryController<?, ?, ?> controller = findMatchingControllerForResource(tiers);
            if (controller != null) {
                return executeControllerResourceFilterOptions(controller, effectiveFilter, effectivePageable);
            }
            BaseResourceQueryService<?, ?, ?> service = findMatchingServiceForResource(tiers);
            if (service != null) {
                AbstractResourceQueryController<?, ?, ?> owningController = findOwningControllerForService(service);
                if (owningController != null) {
                    return executeControllerResourceFilterOptions(owningController, effectiveFilter, effectivePageable);
                }
                return executeServiceResourceFilterOptions(service, effectiveFilter, effectivePageable);
            }
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "No resource controller or service registered for options path: " + baseResourcePath
            );
        });
    }

    /**
     * Executes the standard resource {@code /options/by-ids} surface through the proxied
     * {@link AbstractResourceQueryController} (or owning {@link BaseResourceQueryService}),
     * preserving {@code @PreAuthorize}, {@code applyOptionsGovernance}, and {@code byIdsMax}.
     */
    public List<OptionDTO<Object>> byIdsResourceOptions(
            String resourcePath,
            Collection<?> ids,
            OptionSourceInvocationContext context
    ) {
        String baseResourcePath = stripStandardOptionsSuffix(requireResourcePath(resourcePath));
        Collection<?> effectiveIds = ids != null ? ids : List.of();
        enforceByIdsLimit(effectiveIds);
        OptionSourceInvocationContext effectiveContext = context != null
                ? context
                : OptionSourceInvocationContext.empty();

        return withInvocationScope(effectiveContext, () -> {
            PathMatchTiers tiers = buildPathMatchTiers(baseResourcePath, effectiveContext);
            AbstractResourceQueryController<?, ?, ?> controller = findMatchingControllerForResource(tiers);
            if (controller != null) {
                return executeControllerResourceByIdsOptions(controller, effectiveIds);
            }
            BaseResourceQueryService<?, ?, ?> service = findMatchingServiceForResource(tiers);
            if (service != null) {
                AbstractResourceQueryController<?, ?, ?> owningController = findOwningControllerForService(service);
                if (owningController != null) {
                    return executeControllerResourceByIdsOptions(owningController, effectiveIds);
                }
                return executeServiceResourceByIdsOptions(service, effectiveIds);
            }
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "No resource controller or service registered for options path: " + baseResourcePath
            );
        });
    }

    private Page<OptionDTO<Object>> executeControllerFilter(
            ControllerMatch match,
            String sourceKey,
            InProcessOptionSourceFilterRequest request,
            Pageable pageable
    ) {
        AbstractResourceQueryController<?, ?, ?> controller = match.controller();
        OptionSourceDescriptor descriptor = match.descriptor();
        Class<?> filterDtoClass = resolveControllerFilterDtoClass(controller);
        SplitFilterNodes split = normalizeFilterParts(request.filter(), descriptor, filterDtoClass);
        requireGovernanceAllowed(
                AopProxyUtils.ultimateTargetClass(controller),
                resolveControllerResponseDtoClass(controller),
                filterDtoClass,
                descriptor,
                collectGovernedQueryFields(
                        split.resourceFilterFields(),
                        request.filters(),
                        request.sort(),
                        pageable,
                        descriptor,
                        split.dependencyPayload()
                )
        );

        ObjectNode envelope = buildFilterEnvelope(request, split.combinedFilterNode());
        int page = pageable.isPaged() ? pageable.getPageNumber() : 0;
        int size = pageable.isPaged() ? pageable.getPageSize() : DEFAULT_PAGE_SIZE;
        MultiValueMap<String, String> queryParams = toSortQueryParams(pageable);
        List<String> includeIds = toStringList(request.includeIds());

        try {
            ResponseEntity<Page<OptionDTO<Object>>> response = controller.filterOptionSourceOptions(
                    sourceKey,
                    envelope,
                    request.search(),
                    request.searchStrategy(),
                    includeIds,
                    page,
                    size,
                    queryParams
            );
            Page<OptionDTO<Object>> body = response != null ? response.getBody() : null;
            return body != null ? body : Page.empty(pageable);
        } catch (ResponseStatusException ex) {
            if (ex.getCause() instanceof UnknownOptionSourceException unknown) {
                throw unknown;
            }
            throw ex;
        }
    }

    private List<OptionDTO<Object>> executeControllerByIds(
            ControllerMatch match,
            String sourceKey,
            InProcessOptionSourceByIdsRequest request
    ) {
        AbstractResourceQueryController<?, ?, ?> controller = match.controller();
        OptionSourceDescriptor descriptor = match.descriptor();
        Class<?> filterDtoClass = resolveControllerFilterDtoClass(controller);
        SplitFilterNodes split = normalizeFilterParts(request.filter(), descriptor, filterDtoClass);
        requireGovernanceAllowed(
                AopProxyUtils.ultimateTargetClass(controller),
                resolveControllerResponseDtoClass(controller),
                filterDtoClass,
                descriptor,
                collectGovernedQueryFields(
                        split.resourceFilterFields(),
                        request.filters(),
                        null,
                        null,
                        descriptor,
                        split.dependencyPayload()
                )
        );

        ObjectNode envelope = buildByIdsEnvelope(request, split.combinedFilterNode());
        try {
            ResponseEntity<List<OptionDTO<Object>>> response = controller.postOptionSourceOptionsByIds(
                    sourceKey,
                    envelope
            );
            List<OptionDTO<Object>> body = response != null ? response.getBody() : null;
            return body != null ? body : List.of();
        } catch (ResponseStatusException ex) {
            if (ex.getCause() instanceof UnknownOptionSourceException unknown) {
                throw unknown;
            }
            throw ex;
        }
    }

    @SuppressWarnings("unchecked")
    private <ID, FD extends GenericFilterDTO> Page<OptionDTO<Object>> executeControllerResourceFilterOptions(
            AbstractResourceQueryController<?, ?, ?> rawController,
            Map<String, Object> filter,
            Pageable pageable
    ) {
        AbstractResourceQueryController<?, ID, FD> controller =
                (AbstractResourceQueryController<?, ID, FD>) rawController;
        Class<?> filterDtoClass = resolveControllerFilterDtoClass(rawController);
        requireResourceOptionsGovernanceAllowed(
                AopProxyUtils.ultimateTargetClass(rawController),
                resolveControllerResponseDtoClass(rawController),
                filterDtoClass,
                collectGovernedQueryFields(filter.keySet(), null, null, pageable, null, null)
        );
        FD filterDto = convertNormalizedResourceFilterDto(filter, (Class<FD>) filterDtoClass);
        int page = pageable.isPaged() ? pageable.getPageNumber() : 0;
        int size = pageable.isPaged() ? pageable.getPageSize() : DEFAULT_PAGE_SIZE;
        MultiValueMap<String, String> queryParams = toSortQueryParams(pageable);

        ResponseEntity<Page<OptionDTO<ID>>> response = controller.filterOptions(
                filterDto,
                page,
                size,
                queryParams
        );
        Page<OptionDTO<ID>> body = response != null ? response.getBody() : null;
        return widenOptionPage(body, pageable);
    }

    @SuppressWarnings("unchecked")
    private <ID> List<OptionDTO<Object>> executeControllerResourceByIdsOptions(
            AbstractResourceQueryController<?, ?, ?> rawController,
            Collection<?> ids
    ) {
        AbstractResourceQueryController<?, ID, ?> controller =
                (AbstractResourceQueryController<?, ID, ?>) rawController;
        Class<?> idClass = resolveControllerIdClass(rawController);
        requireResourceOptionsGovernanceAllowed(
                AopProxyUtils.ultimateTargetClass(rawController),
                resolveControllerResponseDtoClass(rawController),
                resolveControllerFilterDtoClass(rawController),
                Set.of()
        );
        List<ID> typedIds = convertIds(ids, idClass);
        ResponseEntity<List<OptionDTO<ID>>> response = controller.getOptionsByIds(typedIds);
        List<OptionDTO<ID>> body = response != null ? response.getBody() : null;
        return widenOptionList(body);
    }

    @SuppressWarnings("unchecked")
    private <FD extends GenericFilterDTO> Page<OptionDTO<Object>> executeServiceFilter(
            BaseResourceQueryService<?, ?, ?> rawService,
            String sourceKey,
            InProcessOptionSourceFilterRequest request,
            Pageable pageable
    ) {
        BaseResourceQueryService<?, ?, FD> service = (BaseResourceQueryService<?, ?, FD>) rawService;
        OptionSourceDescriptor descriptor = service.resolveOptionSource(sourceKey);
        Class<FD> filterDtoClass = resolveServiceFilterDtoClass(service);
        SplitFilterNodes split = normalizeFilterParts(request.filter(), descriptor, filterDtoClass);
        requireGovernanceAllowed(
                null,
                resolveServiceResponseDtoClass(service),
                filterDtoClass,
                descriptor,
                collectGovernedQueryFields(
                        split.resourceFilterFields(),
                        request.filters(),
                        request.sort(),
                        pageable,
                        descriptor,
                        split.dependencyPayload()
                )
        );
        FD filterDto = split.resourceFilterNode() == null || split.resourceFilterNode().isEmpty()
                ? null
                : objectMapper.convertValue(split.resourceFilterNode(), filterDtoClass);
        org.praxisplatform.uischema.options.OptionSourceFilterRequest<FD> filterRequest =
                new org.praxisplatform.uischema.options.OptionSourceFilterRequest<>(
                        filterDto,
                        request.filters(),
                        request.search(),
                        request.searchStrategy(),
                        request.sort(),
                        request.includeIds()
                );
        return service.filterOptionSourceOptions(
                sourceKey,
                filterRequest,
                pageable,
                split.dependencyPayload()
        );
    }

    @SuppressWarnings("unchecked")
    private <FD extends GenericFilterDTO> List<OptionDTO<Object>> executeServiceByIds(
            BaseResourceQueryService<?, ?, ?> rawService,
            String sourceKey,
            InProcessOptionSourceByIdsRequest request
    ) {
        BaseResourceQueryService<?, ?, FD> service = (BaseResourceQueryService<?, ?, FD>) rawService;
        OptionSourceDescriptor descriptor = service.resolveOptionSource(sourceKey);
        Class<FD> filterDtoClass = resolveServiceFilterDtoClass(service);
        SplitFilterNodes split = normalizeFilterParts(request.filter(), descriptor, filterDtoClass);
        requireGovernanceAllowed(
                null,
                resolveServiceResponseDtoClass(service),
                filterDtoClass,
                descriptor,
                collectGovernedQueryFields(
                        split.resourceFilterFields(),
                        request.filters(),
                        null,
                        null,
                        descriptor,
                        split.dependencyPayload()
                )
        );
        FD filterDto = split.resourceFilterNode() == null || split.resourceFilterNode().isEmpty()
                ? null
                : objectMapper.convertValue(split.resourceFilterNode(), filterDtoClass);
        org.praxisplatform.uischema.options.OptionSourceByIdsRequest<FD> byIdsRequest =
                new org.praxisplatform.uischema.options.OptionSourceByIdsRequest<>(
                        filterDto,
                        request.filters(),
                        request.ids()
                );
        return service.byIdsOptionSourceOptions(
                sourceKey,
                byIdsRequest,
                split.dependencyPayload()
        );
    }

    @SuppressWarnings("unchecked")
    private <ID, FD extends GenericFilterDTO> Page<OptionDTO<Object>> executeServiceResourceFilterOptions(
            BaseResourceQueryService<?, ?, ?> rawService,
            Map<String, Object> filter,
            Pageable pageable
    ) {
        BaseResourceQueryService<?, ID, FD> service = (BaseResourceQueryService<?, ID, FD>) rawService;
        Class<FD> filterDtoClass = resolveServiceFilterDtoClass(service);
        requireResourceOptionsGovernanceAllowed(
                null,
                resolveServiceResponseDtoClass(service),
                filterDtoClass,
                collectGovernedQueryFields(filter.keySet(), null, null, pageable, null, null)
        );
        FD filterDto = convertNormalizedResourceFilterDto(filter, filterDtoClass);
        return widenOptionPage(service.filterOptions(filterDto, pageable), pageable);
    }

    @SuppressWarnings("unchecked")
    private <ID> List<OptionDTO<Object>> executeServiceResourceByIdsOptions(
            BaseResourceQueryService<?, ?, ?> rawService,
            Collection<?> ids
    ) {
        BaseResourceQueryService<?, ID, ?> service = (BaseResourceQueryService<?, ID, ?>) rawService;
        Class<?> idClass = resolveServiceIdClass(service);
        requireResourceOptionsGovernanceAllowed(
                null,
                resolveServiceResponseDtoClass(service),
                resolveServiceFilterDtoClass(service),
                Set.of()
        );
        List<ID> typedIds = convertIds(ids, idClass);
        return widenOptionList(service.byIdsOptions(typedIds));
    }

    private Page<OptionDTO<Object>> executeStandaloneFilter(
            OptionSourceDescriptor descriptor,
            InProcessOptionSourceFilterRequest request,
            Pageable pageable,
            OptionSourceInvocationContext context
    ) {
        authorizeStandalone(
                descriptor,
                OptionSourceOperation.FILTER,
                context,
                collectGovernedQueryFields(
                        request.filter().keySet(),
                        request.filters(),
                        request.sort(),
                        pageable,
                        descriptor,
                        null
                )
        );
        Object filterPayload = request.filter().isEmpty() ? null : request.filter();
        return optionSourceQueryExecutor.filterOptions(
                null,
                null,
                null,
                filterPayload,
                descriptor,
                request.search(),
                request.searchStrategy(),
                request.filters(),
                request.sort(),
                pageable,
                request.includeIds(),
                context
        );
    }

    private List<OptionDTO<Object>> executeStandaloneByIds(
            OptionSourceDescriptor descriptor,
            InProcessOptionSourceByIdsRequest request,
            OptionSourceInvocationContext context
    ) {
        authorizeStandalone(
                descriptor,
                OptionSourceOperation.BY_IDS,
                context,
                collectGovernedQueryFields(
                        request.filter().keySet(),
                        request.filters(),
                        null,
                        null,
                        descriptor,
                        null
                )
        );
        Object filterPayload = request.filter().isEmpty() ? null : request.filter();
        return optionSourceQueryExecutor.byIdsOptions(
                null,
                null,
                null,
                filterPayload,
                descriptor,
                request.filters(),
                request.ids(),
                context
        );
    }

    private void authorizeStandalone(
            OptionSourceDescriptor descriptor,
            OptionSourceOperation operation,
            OptionSourceInvocationContext context,
            Set<String> filterFields
    ) {
        requireGovernanceAllowed(null, null, null, descriptor, filterFields);
        if (descriptor.executionMode() == OptionSourceExecutionMode.JPA) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "JPA option source '" + descriptor.key()
                            + "' cannot be executed without an owning resource controller or service"
            );
        }
        if (standaloneAuthorizer == null) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Standalone option source '" + descriptor.key()
                            + "' requires an explicit StandaloneOptionSourceAuthorizer"
            );
        }
        standaloneAuthorizer.authorize(descriptor, operation, context);
    }

    private SplitFilterNodes normalizeFilterParts(
            Map<String, Object> rawFilter,
            OptionSourceDescriptor descriptor,
            Class<?> filterDtoClass
    ) {
        if (rawFilter == null || rawFilter.isEmpty()) {
            return new SplitFilterNodes(null, null, null, Set.of());
        }
        Set<String> dependencyKeys = optionSourceDependencyKeys(descriptor);
        Map<String, Object> resourceFilterMap = new LinkedHashMap<>();
        Map<String, Object> dependencyPayload = new LinkedHashMap<>();
        rawFilter.forEach((field, value) -> {
            if (dependencyKeys.contains(field)) {
                dependencyPayload.put(field, value);
            } else {
                resourceFilterMap.put(field, value);
            }
        });

        ObjectNode resourceFilterNode = null;
        if (!resourceFilterMap.isEmpty()) {
            if (!isConcreteFilterDtoClass(filterDtoClass)) {
                throw new IllegalStateException(
                        "Unable to resolve concrete FilterDTO class for option-source filter payload"
                );
            }
            resourceFilterNode = objectMapper.valueToTree(resourceFilterMap);
            for (FilterPayloadNormalizer normalizer : payloadNormalizers) {
                normalizer.normalizeInPlace(resourceFilterNode, filterDtoClass);
            }
        }

        ObjectNode combinedFilterNode = objectMapper.createObjectNode();
        if (resourceFilterNode != null) {
            combinedFilterNode.setAll(resourceFilterNode);
        }
        dependencyPayload.forEach((key, value) -> combinedFilterNode.set(key, objectMapper.valueToTree(value)));

        Object immutableDependencyPayload = dependencyPayload.isEmpty()
                ? null
                : Collections.unmodifiableMap(dependencyPayload);
        return new SplitFilterNodes(
                resourceFilterNode,
                combinedFilterNode.isEmpty() ? null : combinedFilterNode,
                immutableDependencyPayload,
                resourceFilterMap.keySet()
        );
    }

    private <FD extends GenericFilterDTO> FD convertNormalizedResourceFilterDto(
            Map<String, Object> filter,
            Class<FD> filterDtoClass
    ) {
        if (filter == null || filter.isEmpty()) {
            return isConcreteFilterDtoClass(filterDtoClass)
                    ? objectMapper.convertValue(Map.of(), filterDtoClass)
                    : null;
        }
        if (!isConcreteFilterDtoClass(filterDtoClass)) {
            throw new IllegalStateException(
                    "Unable to resolve concrete FilterDTO class for resource options filter payload"
            );
        }
        ObjectNode node = objectMapper.valueToTree(filter);
        for (FilterPayloadNormalizer normalizer : payloadNormalizers) {
            normalizer.normalizeInPlace(node, filterDtoClass);
        }
        return objectMapper.convertValue(node, filterDtoClass);
    }

    private ObjectNode buildFilterEnvelope(
            InProcessOptionSourceFilterRequest request,
            ObjectNode combinedFilterNode
    ) {
        ObjectNode envelope = objectMapper.createObjectNode();
        if (combinedFilterNode != null && !combinedFilterNode.isEmpty()) {
            envelope.set("filter", combinedFilterNode);
        }
        if (!request.filters().isEmpty()) {
            envelope.set("filters", objectMapper.valueToTree(request.filters()));
        }
        if (request.search() != null) {
            envelope.put("search", request.search());
        }
        if (request.searchStrategy() != null) {
            envelope.put("searchStrategy", request.searchStrategy());
        }
        if (request.sort() != null) {
            envelope.put("sort", request.sort());
        }
        if (!request.includeIds().isEmpty()) {
            envelope.set("includeIds", objectMapper.valueToTree(request.includeIds()));
        }
        return envelope;
    }

    private ObjectNode buildByIdsEnvelope(
            InProcessOptionSourceByIdsRequest request,
            ObjectNode combinedFilterNode
    ) {
        ObjectNode envelope = objectMapper.createObjectNode();
        if (combinedFilterNode != null && !combinedFilterNode.isEmpty()) {
            envelope.set("filter", combinedFilterNode);
        }
        if (!request.filters().isEmpty()) {
            envelope.set("filters", objectMapper.valueToTree(request.filters()));
        }
        envelope.set("ids", objectMapper.valueToTree(request.ids()));
        return envelope;
    }

    private MultiValueMap<String, String> toSortQueryParams(Pageable pageable) {
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        if (pageable != null && pageable.getSort().isSorted()) {
            for (Sort.Order order : pageable.getSort()) {
                params.add("sort", order.getProperty() + "," + order.getDirection().name());
            }
        }
        return params;
    }

    private List<String> toStringList(Collection<Object> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        List<String> list = new ArrayList<>(values.size());
        for (Object value : values) {
            if (value != null) {
                list.add(String.valueOf(value));
            }
        }
        return list.isEmpty() ? null : list;
    }

    @SuppressWarnings("unchecked")
    private <ID> List<ID> convertIds(Collection<?> ids, Class<?> idClass) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<ID> converted = new ArrayList<>(ids.size());
        for (Object rawId : ids) {
            if (rawId == null) {
                continue;
            }
            if (idClass == null || idClass == Object.class || idClass.isInstance(rawId)) {
                converted.add((ID) rawId);
            } else if (CompositeIdSupport.isCompositeIdType(idClass)) {
                converted.add((ID) CompositeIdSupport.decode(String.valueOf(rawId), idClass));
            } else {
                Object value = DefaultConversionService.getSharedInstance().canConvert(rawId.getClass(), idClass)
                        ? DefaultConversionService.getSharedInstance().convert(rawId, idClass)
                        : objectMapper.convertValue(rawId, idClass);
                converted.add((ID) value);
            }
        }
        return converted;
    }

    private static <ID> Page<OptionDTO<Object>> widenOptionPage(Page<OptionDTO<ID>> page, Pageable pageable) {
        if (page == null) {
            return Page.empty(pageable);
        }
        return new PageImpl<>(widenOptionList(page.getContent()), page.getPageable(), page.getTotalElements());
    }

    private static <ID> List<OptionDTO<Object>> widenOptionList(List<OptionDTO<ID>> options) {
        if (options == null || options.isEmpty()) {
            return List.of();
        }
        List<OptionDTO<Object>> widened = new ArrayList<>(options.size());
        for (OptionDTO<ID> option : options) {
            if (option != null) {
                widened.add(new OptionDTO<>(option.id(), option.label(), option.extra()));
            }
        }
        return Collections.unmodifiableList(widened);
    }

    private void enforcePaginationLimit(Pageable pageable) {
        if (pageable == null) {
            return;
        }
        if (pageable.isUnpaged()) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Unpaged option-source queries are not allowed; maximum page size is " + paginationMaxSize
            );
        }
        if (pageable.getPageSize() > paginationMaxSize) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Maximum page size exceeded: " + paginationMaxSize
            );
        }
    }

    private void enforceByIdsLimit(Collection<?> ids) {
        if (ids != null && ids.size() > byIdsMax) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Maximum number of IDs exceeded: " + byIdsMax
            );
        }
    }

    private void requireGovernanceAllowed(
            Class<?> controllerClass,
            Class<?> responseDtoClass,
            Class<?> filterDtoClass,
            OptionSourceDescriptor descriptor,
            Set<String> filterFields
    ) {
        if (!isGovernanceAllowedForOptionSource(
                controllerClass, responseDtoClass, filterDtoClass, descriptor, filterFields)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Option source access denied by domain governance policy"
            );
        }
    }

    private void requireResourceOptionsGovernanceAllowed(
            Class<?> controllerClass,
            Class<?> responseDtoClass,
            Class<?> filterDtoClass,
            Set<String> filterFields
    ) {
        if (!isGovernanceAllowedForResourceOptions(
                controllerClass, responseDtoClass, filterDtoClass, filterFields)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Resource options access denied by domain governance policy"
            );
        }
    }

    private boolean isGovernanceAllowedForOptionSource(
            Class<?> controllerClass,
            Class<?> responseDtoClass,
            Class<?> filterDtoClass,
            OptionSourceDescriptor descriptor,
            Set<String> filterFields
    ) {
        if (descriptor == null) {
            return false;
        }
        if (!isTypeGovernanceAiAllowed(controllerClass)
                || !isTypeGovernanceAiAllowed(responseDtoClass)
                || !isTypeGovernanceAiAllowed(filterDtoClass)) {
            return false;
        }
        Class<?> sourceDtoClass = descriptor.entityLookup() != null
                ? descriptor.entityLookup().sourceDtoClass()
                : null;
        if (!isTypeGovernanceAiAllowed(sourceDtoClass)) {
            return false;
        }
        for (String path : collectProjectedOptionSourcePaths(descriptor)) {
            if (!isPathGovernanceAiAllowed(responseDtoClass, path)
                    || !isPathGovernanceAiAllowed(sourceDtoClass, path)) {
                return false;
            }
        }
        return areFilterFieldsGovernanceAiAllowed(filterDtoClass, responseDtoClass, filterFields)
                && (sourceDtoClass == null
                        || areFilterFieldsGovernanceAiAllowed(filterDtoClass, sourceDtoClass, filterFields));
    }

    private boolean isGovernanceAllowedForResourceOptions(
            Class<?> controllerClass,
            Class<?> responseDtoClass,
            Class<?> filterDtoClass,
            Set<String> filterFields
    ) {
        if (!isTypeGovernanceAiAllowed(controllerClass)
                || !isTypeGovernanceAiAllowed(responseDtoClass)
                || !isTypeGovernanceAiAllowed(filterDtoClass)) {
            return false;
        }
        return areFilterFieldsGovernanceAiAllowed(filterDtoClass, responseDtoClass, filterFields);
    }

    private boolean areFilterFieldsGovernanceAiAllowed(
            Class<?> filterDtoClass,
            Class<?> responseDtoClass,
            Set<String> filterFields
    ) {
        if (filterFields == null || filterFields.isEmpty()) {
            return true;
        }
        for (String rawField : filterFields) {
            if (!StringUtils.hasText(rawField)) {
                continue;
            }
            String fieldName = rawField.trim();
            if (!isPathGovernanceAiAllowed(filterDtoClass, fieldName)
                    || !isPathGovernanceAiAllowed(responseDtoClass, fieldName)) {
                return false;
            }
            Field filterField = findDeclaredFieldInHierarchy(filterDtoClass, fieldName);
            if (filterField != null) {
                Filterable filterable = filterField.getAnnotation(Filterable.class);
                if (filterable != null) {
                    if (!isFilterRelationGovernanceAiAllowed(responseDtoClass, filterable.relation())) {
                        return false;
                    }
                    if (filterable.relations() != null) {
                        for (String relation : filterable.relations()) {
                            if (!isFilterRelationGovernanceAiAllowed(responseDtoClass, relation)) {
                                return false;
                            }
                        }
                    }
                }
            }
        }
        return true;
    }

    private boolean isFilterRelationGovernanceAiAllowed(Class<?> responseDtoClass, String rawRelation) {
        if (!StringUtils.hasText(rawRelation)) {
            return true;
        }
        String relation = rawRelation.trim();
        if (!isPathGovernanceAiAllowed(responseDtoClass, relation)) {
            return false;
        }
        int dotIdx = relation.lastIndexOf('.');
        if (dotIdx >= 0 && dotIdx + 1 < relation.length()) {
            String terminal = relation.substring(dotIdx + 1).trim();
            return isPathGovernanceAiAllowed(responseDtoClass, terminal);
        }
        return true;
    }

    private static Set<String> collectProjectedOptionSourcePaths(OptionSourceDescriptor descriptor) {
        Set<String> paths = new LinkedHashSet<>();
        addIfText(paths, descriptor.propertyPath());
        addIfText(paths, descriptor.labelPropertyPath());
        addIfText(paths, descriptor.valuePropertyPath());
        EntityLookupDescriptor lookup = descriptor.entityLookup();
        if (lookup != null) {
            addIfText(paths, lookup.codePropertyPath());
            addIfText(paths, lookup.statusPropertyPath());
            if (lookup.descriptionPropertyPaths() != null) {
                lookup.descriptionPropertyPaths().forEach(p -> addIfText(paths, p));
            }
            addIfText(paths, lookup.disabledPropertyPath());
            addIfText(paths, lookup.disabledReasonPropertyPath());
            if (lookup.selectionPolicy() != null) {
                addIfText(paths, lookup.selectionPolicy().selectablePropertyPath());
                addIfText(paths, lookup.selectionPolicy().statusPropertyPath());
            }
            LookupDisplayDescriptor display = lookup.display();
            if (display != null) {
                addIfText(paths, display.primaryPropertyPath());
                if (display.badgePropertyPaths() != null) {
                    display.badgePropertyPaths().forEach(p -> addIfText(paths, p));
                }
                if (display.fields() != null) {
                    for (LookupDisplayFieldDescriptor field : display.fields()) {
                        if (field != null) {
                            addIfText(paths, field.key());
                            addIfText(paths, field.propertyPath());
                        }
                    }
                }
            }
        }
        return paths;
    }

    private static void addIfText(Set<String> target, String value) {
        if (StringUtils.hasText(value)) {
            target.add(value.trim());
        }
    }

    private static boolean isTypeGovernanceAiAllowed(Class<?> type) {
        if (type == null || type == Object.class || type == Void.class) {
            return true;
        }
        ObjectNode node = DomainLineageResolver.resolveTypeGovernance(type);
        return isGovernanceNodeAiAllowed(node);
    }

    private static boolean isPathGovernanceAiAllowed(Class<?> rootClass, String dottedPath) {
        if (rootClass == null || rootClass == Object.class || rootClass == Void.class || !StringUtils.hasText(dottedPath)) {
            return true;
        }
        String[] segments = dottedPath.trim().split("\\.", -1);
        Class<?> currentClass = rootClass;
        ObjectNode accumulated = null;

        for (String rawSegment : segments) {
            String segment = rawSegment.trim();
            if (segment.isEmpty() || currentClass == null || currentClass == Object.class || currentClass == Void.class) {
                break;
            }
            ObjectNode typeGov = DomainLineageResolver.resolveTypeGovernance(currentClass);
            if (typeGov != null) {
                accumulated = DomainSchemaGovernance.mergeOrCopy(accumulated, typeGov);
            }
            MemberInfo member = findMemberInfo(currentClass, segment);
            if (member == null) {
                break;
            }
            ObjectNode resolvedMember = resolveMemberGovernance(member.lineage(), member.governance(), typeGov);
            if (resolvedMember != null) {
                accumulated = DomainSchemaGovernance.mergeOrCopy(accumulated, resolvedMember);
            }
            currentClass = member.memberType();
        }
        return isGovernanceNodeAiAllowed(accumulated);
    }

    private static boolean isGovernanceNodeAiAllowed(ObjectNode node) {
        if (node == null) {
            return true;
        }
        String visibility = node.path("aiUsage").path("visibility").asText("allow");
        String reasoningUse = node.path("aiUsage").path("reasoningUse").asText("allow");
        String dataCategory = node.path("dataCategory").asText("operational");
        return "allow".equalsIgnoreCase(visibility)
                && !"deny".equalsIgnoreCase(reasoningUse)
                && !"credential".equalsIgnoreCase(dataCategory);
    }

    private static ObjectNode resolveMemberGovernance(
            DomainLineage lineage,
            DomainGovernance governance,
            ObjectNode typeGov
    ) {
        if (lineage != null) {
            try {
                DomainLineageResolver.ResolvedLineage resolved =
                        DomainLineageResolver.resolve(lineage, governance, typeGov);
                if (resolved != null && resolved.effectiveGovernance() != null) {
                    return resolved.effectiveGovernance();
                }
            } catch (IllegalArgumentException ignored) {
                // Fall back to explicit local @DomainGovernance if external lineage cannot be resolved.
            }
        }
        ObjectNode memberNode = governance != null ? DomainLineageResolver.toGovernanceNode(governance) : null;
        if (memberNode == null) {
            return typeGov;
        }
        try {
            return DomainSchemaGovernance.mergeOrCopy(typeGov, memberNode);
        } catch (IllegalArgumentException ignored) {
            return memberNode;
        }
    }

    private static MemberInfo findMemberInfo(Class<?> ownerType, String propertyName) {
        Class<?> memberType = null;
        DomainGovernance governance = null;
        DomainLineage lineage = null;
        for (Class<?> cursor = ownerType; cursor != null && cursor != Object.class && cursor != Record.class;
             cursor = cursor.getSuperclass()) {
            if (cursor.isRecord() && cursor.getRecordComponents() != null) {
                for (RecordComponent rc : cursor.getRecordComponents()) {
                    if (propertyName.equals(rc.getName())) {
                        if (memberType == null) {
                            memberType = rc.getType();
                        }
                        if (governance == null) {
                            governance = AnnotatedElementUtils.findMergedAnnotation(rc, DomainGovernance.class);
                        }
                        if (lineage == null) {
                            lineage = AnnotatedElementUtils.findMergedAnnotation(rc, DomainLineage.class);
                        }
                    }
                }
            }
            Field field = findDeclaredFieldDirect(cursor, propertyName);
            if (field != null) {
                if (memberType == null) {
                    memberType = field.getType();
                }
                if (governance == null) {
                    governance = AnnotatedElementUtils.findMergedAnnotation(field, DomainGovernance.class);
                }
                if (lineage == null) {
                    lineage = AnnotatedElementUtils.findMergedAnnotation(field, DomainLineage.class);
                }
            }
            Method accessor = findAccessorDirect(cursor, propertyName);
            if (accessor != null) {
                if (memberType == null) {
                    memberType = accessor.getReturnType();
                }
                if (governance == null) {
                    governance = AnnotatedElementUtils.findMergedAnnotation(accessor, DomainGovernance.class);
                }
                if (lineage == null) {
                    lineage = AnnotatedElementUtils.findMergedAnnotation(accessor, DomainLineage.class);
                }
            }
        }
        return memberType == null && governance == null && lineage == null
                ? null
                : new MemberInfo(memberType, governance, lineage);
    }

    private static Field findDeclaredFieldDirect(Class<?> type, String fieldName) {
        try {
            return type.getDeclaredField(fieldName);
        } catch (NoSuchFieldException ignored) {
            return null;
        }
    }

    private static Field findDeclaredFieldInHierarchy(Class<?> type, String fieldName) {
        if (type == null || type == Void.class || !StringUtils.hasText(fieldName)) {
            return null;
        }
        for (Class<?> cursor = type; cursor != null && cursor != Object.class; cursor = cursor.getSuperclass()) {
            Field field = findDeclaredFieldDirect(cursor, fieldName);
            if (field != null) {
                return field;
            }
        }
        return null;
    }

    private static Method findAccessorDirect(Class<?> type, String propertyName) {
        String capitalized = Character.toUpperCase(propertyName.charAt(0))
                + (propertyName.length() > 1 ? propertyName.substring(1) : "");
        for (String candidate : List.of(propertyName, "get" + capitalized, "is" + capitalized)) {
            try {
                Method method = type.getDeclaredMethod(candidate);
                if (method.getParameterCount() == 0) {
                    return method;
                }
            } catch (NoSuchMethodException ignored) {
                // continue
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private <FD extends GenericFilterDTO> Class<FD> resolveControllerFilterDtoClass(
            AbstractResourceQueryController<?, ?, ?> controller
    ) {
        Class<?> targetClass = AopProxyUtils.ultimateTargetClass(controller);
        Class<?> resolved = ResolvableType.forClass(targetClass)
                .as(AbstractResourceQueryController.class)
                .getGeneric(2)
                .resolve();
        if (resolved != null && GenericFilterDTO.class.isAssignableFrom(resolved)) {
            return (Class<FD>) resolved;
        }
        return null;
    }

    private Class<?> resolveControllerResponseDtoClass(AbstractResourceQueryController<?, ?, ?> controller) {
        Class<?> targetClass = AopProxyUtils.ultimateTargetClass(controller);
        return ResolvableType.forClass(targetClass)
                .as(AbstractResourceQueryController.class)
                .getGeneric(0)
                .resolve();
    }

    private Class<?> resolveControllerIdClass(AbstractResourceQueryController<?, ?, ?> controller) {
        Class<?> targetClass = AopProxyUtils.ultimateTargetClass(controller);
        return ResolvableType.forClass(targetClass)
                .as(AbstractResourceQueryController.class)
                .getGeneric(1)
                .resolve();
    }

    @SuppressWarnings("unchecked")
    private <FD extends GenericFilterDTO> Class<FD> resolveServiceFilterDtoClass(
            BaseResourceQueryService<?, ?, ?> service
    ) {
        Class<?> targetClass = AopProxyUtils.ultimateTargetClass(service);
        Class<?> resolved = ResolvableType.forClass(targetClass)
                .as(BaseResourceQueryService.class)
                .getGeneric(2)
                .resolve();
        if (resolved != null && GenericFilterDTO.class.isAssignableFrom(resolved)) {
            return (Class<FD>) resolved;
        }
        return null;
    }

    private Class<?> resolveServiceResponseDtoClass(BaseResourceQueryService<?, ?, ?> service) {
        Class<?> targetClass = AopProxyUtils.ultimateTargetClass(service);
        return ResolvableType.forClass(targetClass)
                .as(BaseResourceQueryService.class)
                .getGeneric(0)
                .resolve();
    }

    private Class<?> resolveServiceIdClass(BaseResourceQueryService<?, ?, ?> service) {
        Class<?> targetClass = AopProxyUtils.ultimateTargetClass(service);
        return ResolvableType.forClass(targetClass)
                .as(BaseResourceQueryService.class)
                .getGeneric(1)
                .resolve();
    }

    private static boolean isConcreteFilterDtoClass(Class<?> candidate) {
        return candidate != null
                && GenericFilterDTO.class.isAssignableFrom(candidate)
                && !candidate.isInterface()
                && !Modifier.isAbstract(candidate.getModifiers());
    }

    private Set<String> optionSourceDependencyKeys(OptionSourceDescriptor descriptor) {
        Set<String> keys = new LinkedHashSet<>();
        if (descriptor == null || descriptor.executionMode() == OptionSourceExecutionMode.JPA) {
            return keys;
        }
        keys.addAll(descriptor.dependsOn());
        keys.addAll(descriptor.dependencyFilterMap().keySet());
        keys.addAll(descriptor.dependencyFilterMap().values());
        EntityLookupDescriptor lookup = descriptor.entityLookup();
        if (lookup != null) {
            keys.addAll(lookup.dependencyFilterMap().keySet());
            keys.addAll(lookup.dependencyFilterMap().values());
        }
        keys.removeIf(key -> key == null || key.isBlank());
        return keys;
    }

    private Optional<OptionSourceDescriptor> resolveRegistryDescriptor(
            PathMatchTiers tiers,
            String sourceKey
    ) {
        for (Set<String> tierPaths : tiers.tiers()) {
            Optional<OptionSourceDescriptor> resolved = resolveRegistryDescriptorInTier(tierPaths, sourceKey);
            if (resolved.isPresent()) {
                return resolved;
            }
        }
        return Optional.empty();
    }

    private Optional<OptionSourceDescriptor> resolveRegistryDescriptorInTier(
            Set<String> tierPaths,
            String sourceKey
    ) {
        for (String candidatePath : tierPaths) {
            Optional<OptionSourceDescriptor> resolved = optionSourceRegistry
                    .resolveByResourcePathAndKey(candidatePath, sourceKey);
            if (resolved.isPresent()) {
                return resolved;
            }
        }
        return Optional.empty();
    }

    private ResourceResolution resolveResourceOwner(PathMatchTiers tiers, String sourceKey) {
        for (Set<String> tierPaths : tiers.tiers()) {
            ControllerMatch controllerMatch = findMatchingControllerInTier(tierPaths, sourceKey);
            if (controllerMatch != null) {
                return new ResourceResolution(controllerMatch, null);
            }
            BaseResourceQueryService<?, ?, ?> service = findMatchingServiceInTier(tierPaths, sourceKey);
            if (service != null) {
                AbstractResourceQueryController<?, ?, ?> owningController = findOwningControllerForService(service);
                if (owningController != null) {
                    return new ResourceResolution(
                            new ControllerMatch(owningController, service.resolveOptionSource(sourceKey)),
                            null
                    );
                }
                return new ResourceResolution(null, service);
            }
        }
        return new ResourceResolution(null, null);
    }

    private ControllerMatch findMatchingControllerInTier(Set<String> tierPaths, String sourceKey) {
        List<AbstractResourceQueryController<?, ?, ?>> controllers = controllersSupplier.get();
        if (controllers == null || controllers.isEmpty()) {
            return null;
        }
        for (String candidatePath : tierPaths) {
            for (AbstractResourceQueryController<?, ?, ?> controller : controllers) {
                if (controller == null) {
                    continue;
                }
                Set<String> controllerPaths = resolveControllerBasePaths(controller);
                if (!controllerPaths.contains(candidatePath)) {
                    continue;
                }
                Optional<OptionSourceDescriptor> descriptor = unwrapForMetadataOnly(controller)
                        .resolveDeclaredOptionSource(sourceKey);
                if (descriptor != null && descriptor.isPresent()) {
                    return new ControllerMatch(controller, descriptor.get());
                }
            }
        }
        return null;
    }

    private AbstractResourceQueryController<?, ?, ?> findOwningControllerForService(
            BaseResourceQueryService<?, ?, ?> service
    ) {
        if (service == null) {
            return null;
        }
        List<AbstractResourceQueryController<?, ?, ?>> controllers = controllersSupplier.get();
        if (controllers == null || controllers.isEmpty()) {
            return null;
        }
        Object targetService = unwrapProxyTarget(service);
        for (AbstractResourceQueryController<?, ?, ?> controller : controllers) {
            if (controller == null) {
                continue;
            }
            BaseResourceQueryService<?, ?, ?> owned = unwrapForMetadataOnly(controller).resolveOwnedQueryService();
            if (owned == service || (targetService != null && unwrapProxyTarget(owned) == targetService)) {
                return controller;
            }
        }
        return null;
    }

    private static AbstractResourceQueryController<?, ?, ?> unwrapForMetadataOnly(
            AbstractResourceQueryController<?, ?, ?> controller
    ) {
        Object target = unwrapProxyTarget(controller);
        return target instanceof AbstractResourceQueryController<?, ?, ?> unwrapped ? unwrapped : controller;
    }

    private static Object unwrapProxyTarget(Object bean) {
        if (bean == null) {
            return null;
        }
        Object target = AopProxyUtils.getSingletonTarget(bean);
        return target != null ? target : bean;
    }

    private static Set<String> collectGovernedQueryFields(
            Set<String> resourceFilterFields,
            List<LookupFilterRequest> structuredFilters,
            String sortParam,
            Pageable pageable,
            OptionSourceDescriptor descriptor,
            Object dependencyPayload
    ) {
        Set<String> fields = new LinkedHashSet<>();
        if (resourceFilterFields != null) {
            resourceFilterFields.forEach(field -> addIfText(fields, field));
        }
        if (structuredFilters != null) {
            for (LookupFilterRequest item : structuredFilters) {
                if (item != null) {
                    addIfText(fields, item.field());
                }
            }
        }
        addSortFields(fields, sortParam);
        if (pageable != null && pageable.getSort().isSorted()) {
            for (Sort.Order order : pageable.getSort()) {
                if (order != null) {
                    addIfText(fields, order.getProperty());
                }
            }
        }
        if (dependencyPayload instanceof Map<?, ?> depMap && !depMap.isEmpty()) {
            Map<String, String> descriptorDepMap = descriptor != null ? descriptor.dependencyFilterMap() : Map.of();
            Map<String, String> lookupDepMap = descriptor != null && descriptor.entityLookup() != null
                    ? descriptor.entityLookup().dependencyFilterMap()
                    : Map.of();
            for (Object rawKey : depMap.keySet()) {
                if (rawKey instanceof String key && StringUtils.hasText(key)) {
                    String trimmed = key.trim();
                    fields.add(trimmed);
                    if (descriptorDepMap != null) {
                        addIfText(fields, descriptorDepMap.get(trimmed));
                    }
                    if (lookupDepMap != null) {
                        addIfText(fields, lookupDepMap.get(trimmed));
                    }
                }
            }
        }
        return fields;
    }

    private static void addSortFields(Set<String> target, String rawSort) {
        if (!StringUtils.hasText(rawSort)) {
            return;
        }
        for (String part : rawSort.split(";")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int commaIdx = trimmed.indexOf(',');
            String prop = commaIdx >= 0 ? trimmed.substring(0, commaIdx).trim() : trimmed;
            addIfText(target, prop);
        }
    }

    private BaseResourceQueryService<?, ?, ?> findMatchingServiceInTier(Set<String> tierPaths, String sourceKey) {
        List<BaseResourceQueryService<?, ?, ?>> services = queryServicesSupplier.get();
        if (services == null || services.isEmpty()) {
            return null;
        }
        for (String candidatePath : tierPaths) {
            for (BaseResourceQueryService<?, ?, ?> service : services) {
                if (service == null || !service.hasOptionSource(sourceKey)) {
                    continue;
                }
                OptionSourceDescriptor descriptor = service.resolveOptionSource(sourceKey);
                if (descriptor != null && candidatePath.equals(normalizePath(descriptor.resourcePath()))) {
                    return service;
                }
            }
        }
        return null;
    }

    private AbstractResourceQueryController<?, ?, ?> findMatchingControllerForResource(PathMatchTiers tiers) {
        List<AbstractResourceQueryController<?, ?, ?>> controllers = controllersSupplier.get();
        if (controllers == null || controllers.isEmpty()) {
            return null;
        }
        for (Set<String> tierPaths : tiers.tiers()) {
            for (String candidatePath : tierPaths) {
                for (AbstractResourceQueryController<?, ?, ?> controller : controllers) {
                    if (controller != null && resolveControllerBasePaths(controller).contains(candidatePath)) {
                        return controller;
                    }
                }
            }
        }
        return null;
    }

    private BaseResourceQueryService<?, ?, ?> findMatchingServiceForResource(PathMatchTiers tiers) {
        List<BaseResourceQueryService<?, ?, ?>> services = queryServicesSupplier.get();
        if (services == null || services.isEmpty()) {
            return null;
        }
        for (Set<String> tierPaths : tiers.tiers()) {
            for (String candidatePath : tierPaths) {
                for (BaseResourceQueryService<?, ?, ?> service : services) {
                    if (service == null) {
                        continue;
                    }
                    OptionSourceRegistry registry = service.getOptionSourceRegistry();
                    if (registry != null && registry.descriptors().stream()
                            .anyMatch(descriptor -> descriptor != null
                                    && candidatePath.equals(normalizePath(descriptor.resourcePath())))) {
                        return service;
                    }
                }
            }
        }
        return null;
    }

    private PathMatchTiers buildPathMatchTiers(String normalizedPath, OptionSourceInvocationContext context) {
        String rawContextBase = (context != null && StringUtils.hasText(context.basePath()))
                ? context.basePath()
                : this.contextBasePath;
        String effectiveBase = normalizePath(rawContextBase);

        LinkedHashSet<String> tier1 = new LinkedHashSet<>();
        if (StringUtils.hasText(normalizedPath)) {
            String stripped = stripContextBasePath(normalizedPath, effectiveBase);
            if (stripped != null) {
                tier1.add(stripped);
            }
            tier1.add(normalizedPath);
        }

        LinkedHashSet<String> tier2 = new LinkedHashSet<>();
        for (String path : tier1) {
            String toggled = toggleApiPrefix(path);
            if (StringUtils.hasText(toggled) && !tier1.contains(toggled)) {
                tier2.add(toggled);
            }
        }

        List<Set<String>> tiers = new ArrayList<>(2);
        if (!tier1.isEmpty()) {
            tiers.add(Collections.unmodifiableSet(tier1));
        }
        if (!tier2.isEmpty()) {
            tiers.add(Collections.unmodifiableSet(tier2));
        }
        return new PathMatchTiers(Collections.unmodifiableList(tiers));
    }

    private static String stripContextBasePath(String normalizedPath, String effectiveBase) {
        if (!StringUtils.hasText(effectiveBase) || "/".equals(effectiveBase)) {
            return null;
        }
        if (normalizedPath.equals(effectiveBase)) {
            return "/";
        }
        if (normalizedPath.startsWith(effectiveBase + "/")) {
            return normalizedPath.substring(effectiveBase.length());
        }
        return null;
    }

    private static String toggleApiPrefix(String path) {
        if (!StringUtils.hasText(path)) {
            return null;
        }
        if ("/api".equals(path)) {
            return "/";
        }
        if (path.startsWith("/api/")) {
            return path.substring(4);
        }
        if ("/".equals(path)) {
            return "/api";
        }
        return "/api" + path;
    }

    private Set<String> resolveControllerBasePaths(AbstractResourceQueryController<?, ?, ?> controller) {
        Class<?> targetClass = AopProxyUtils.ultimateTargetClass(controller);
        Set<String> paths = new LinkedHashSet<>();
        ApiResource apiResource = AnnotatedElementUtils.findMergedAnnotation(targetClass, ApiResource.class);
        if (apiResource != null) {
            addNormalizedPaths(paths, apiResource.value());
            addNormalizedPaths(paths, apiResource.path());
        }
        RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(targetClass, RequestMapping.class);
        if (mapping != null) {
            addNormalizedPaths(paths, mapping.value());
            addNormalizedPaths(paths, mapping.path());
        }
        return paths.isEmpty() ? Set.of() : Collections.unmodifiableSet(paths);
    }

    private static void addNormalizedPaths(Set<String> target, String[] rawPaths) {
        if (rawPaths == null) {
            return;
        }
        for (String candidate : rawPaths) {
            if (StringUtils.hasText(candidate)) {
                String normalized = normalizePath(candidate);
                if (StringUtils.hasText(normalized)) {
                    target.add(normalized);
                }
            }
        }
    }

    private static String stripStandardOptionsSuffix(String normalizedPath) {
        if (normalizedPath.endsWith(STANDARD_FILTER_SUFFIX)) {
            String stripped = normalizedPath.substring(0, normalizedPath.length() - STANDARD_FILTER_SUFFIX.length());
            return stripped.isEmpty() ? "/" : stripped;
        }
        if (normalizedPath.endsWith(STANDARD_BY_IDS_SUFFIX)) {
            String stripped = normalizedPath.substring(0, normalizedPath.length() - STANDARD_BY_IDS_SUFFIX.length());
            return stripped.isEmpty() ? "/" : stripped;
        }
        return normalizedPath;
    }

    private <T> T withInvocationScope(OptionSourceInvocationContext context, Supplier<T> action) {
        LocaleContext previousLocaleContext = null;
        boolean localeOverridden = false;
        if (context != null && context.locale() != null) {
            previousLocaleContext = LocaleContextHolder.getLocaleContext();
            LocaleContextHolder.setLocale(context.locale());
            localeOverridden = true;
        }
        try (OptionSourceExecutionScope ignored = OptionSourceExecutionScope.open(context)) {
            return action.get();
        } finally {
            if (localeOverridden) {
                if (previousLocaleContext == null) {
                    LocaleContextHolder.resetLocaleContext();
                } else {
                    LocaleContextHolder.setLocaleContext(previousLocaleContext);
                }
            }
        }
    }

    private static String requireResourcePath(String resourcePath) {
        if (!StringUtils.hasText(resourcePath)) {
            throw new IllegalArgumentException("Parameter 'resourcePath' is required.");
        }
        return normalizePath(resourcePath);
    }

    private static String requireSourceKey(String sourceKey) {
        if (!StringUtils.hasText(sourceKey)) {
            throw new IllegalArgumentException("Parameter 'sourceKey' is required.");
        }
        return sourceKey.trim();
    }

    private static String normalizePath(String path) {
        if (path == null || path.isBlank()) {
            return "";
        }
        String normalized = path.trim();
        while (normalized.contains("//")) {
            normalized = normalized.replace("//", "/");
        }
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private record PathMatchTiers(List<Set<String>> tiers) {
    }

    private record ControllerMatch(
            AbstractResourceQueryController<?, ?, ?> controller,
            OptionSourceDescriptor descriptor
    ) {
    }

    private record ResourceResolution(
            ControllerMatch controller,
            BaseResourceQueryService<?, ?, ?> service
    ) {
    }

    private record SplitFilterNodes(
            ObjectNode resourceFilterNode,
            ObjectNode combinedFilterNode,
            Object dependencyPayload,
            Set<String> resourceFilterFields
    ) {
    }

    private record MemberInfo(
            Class<?> memberType,
            DomainGovernance governance,
            DomainLineage lineage
    ) {
    }
}
