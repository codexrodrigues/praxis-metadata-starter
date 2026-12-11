package org.praxisplatform.uischema.options.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.praxisplatform.uischema.dto.OptionDTO;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.options.EntityLookupDescriptor;
import org.praxisplatform.uischema.options.OptionSourceByIdsRequest;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.OptionSourceExecutionMode;
import org.praxisplatform.uischema.options.OptionSourceFilterRequest;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.options.UnknownOptionSourceException;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.util.ReflectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * In-process facade for executing governed option-source {@code filter} and {@code by-ids}
 * lookups without HTTP loopback calls or {@code RequestContextHolder}.
 *
 * <p>
 * When the option source is owned by a {@link BaseResourceQueryService}, invocations route through
 * that service so resource access scopes, filter normalization, and read-only transaction
 * boundaries remain identical to HTTP requests. For standalone contributor/provider-only sources,
 * invocations route directly through {@link OptionSourceQueryExecutor} with the supplied
 * {@link OptionSourceInvocationContext}.
 * </p>
 */
public class InProcessOptionSourceService {

    private static final int DEFAULT_PAGE_SIZE = 20;

    private final OptionSourceRegistry optionSourceRegistry;
    private final OptionSourceQueryExecutor optionSourceQueryExecutor;
    private final Supplier<List<BaseResourceQueryService<?, ?, ?>>> queryServicesSupplier;
    private final Supplier<List<AbstractResourceQueryController<?, ?, ?>>> controllersSupplier;
    private final ObjectMapper objectMapper;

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
                queryServicesProvider != null
                        ? () -> queryServicesProvider.orderedStream().toList()
                        : List::of,
                controllersProvider != null
                        ? () -> controllersProvider.orderedStream().toList()
                        : List::of,
                objectMapper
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
                objectMapper
        );
    }

    private InProcessOptionSourceService(
            OptionSourceRegistry optionSourceRegistry,
            OptionSourceQueryExecutor optionSourceQueryExecutor,
            Supplier<List<BaseResourceQueryService<?, ?, ?>>> queryServicesSupplier,
            Supplier<List<AbstractResourceQueryController<?, ?, ?>>> controllersSupplier,
            ObjectMapper objectMapper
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
    }

    /** Resolves an {@link OptionSourceDescriptor} by normalized {@code resourcePath} and {@code sourceKey}. */
    public Optional<OptionSourceDescriptor> resolveDescriptor(String resourcePath, String sourceKey) {
        if (!StringUtils.hasText(resourcePath) || !StringUtils.hasText(sourceKey)) {
            return Optional.empty();
        }
        String normalizedPath = normalizePath(resourcePath);
        String trimmedKey = sourceKey.trim();
        for (String candidatePath : pathCandidates(normalizedPath)) {
            Optional<OptionSourceDescriptor> fromRegistry = optionSourceRegistry
                    .resolveByResourcePathAndKey(candidatePath, trimmedKey);
            if (fromRegistry.isPresent()) {
                return fromRegistry;
            }
        }
        BaseResourceQueryService<?, ?, ?> service = findMatchingService(normalizedPath, trimmedKey);
        if (service != null) {
            return Optional.ofNullable(service.resolveOptionSource(trimmedKey));
        }
        return Optional.empty();
    }

    /**
     * Executes an option-source {@code filter} lookup in-process using the explicit
     * {@link OptionSourceInvocationContext}.
     */
    public Page<OptionDTO<Object>> filterOptions(
            String resourcePath,
            String sourceKey,
            InProcessOptionSourceFilterRequest request,
            Pageable pageable,
            OptionSourceInvocationContext context
    ) {
        String normalizedPath = requireResourcePath(resourcePath);
        String trimmedKey = requireSourceKey(sourceKey);
        InProcessOptionSourceFilterRequest effectiveRequest = request != null
                ? request
                : InProcessOptionSourceFilterRequest.empty();
        Pageable effectivePageable = pageable != null ? pageable : PageRequest.of(0, DEFAULT_PAGE_SIZE);
        OptionSourceInvocationContext effectiveContext = context != null
                ? context
                : OptionSourceInvocationContext.empty();

        return withInvocationScope(effectiveContext, () -> {
            BaseResourceQueryService<?, ?, ?> service = findMatchingService(normalizedPath, trimmedKey);
            if (service != null) {
                return executeServiceFilter(service, trimmedKey, effectiveRequest, effectivePageable);
            }
            OptionSourceDescriptor descriptor = resolveRegistryDescriptor(normalizedPath, trimmedKey)
                    .orElseThrow(() -> new UnknownOptionSourceException(null, trimmedKey));
            Object filterPayload = effectiveRequest.filter().isEmpty() ? null : effectiveRequest.filter();
            return optionSourceQueryExecutor.filterOptions(
                    null,
                    null,
                    null,
                    filterPayload,
                    descriptor,
                    effectiveRequest.search(),
                    effectiveRequest.searchStrategy(),
                    effectiveRequest.filters(),
                    effectiveRequest.sort(),
                    effectivePageable,
                    effectiveRequest.includeIds(),
                    effectiveContext
            );
        });
    }

    /**
     * Executes an option-source {@code by-ids} reload lookup in-process using the explicit
     * {@link OptionSourceInvocationContext}.
     */
    public List<OptionDTO<Object>> byIdsOptions(
            String resourcePath,
            String sourceKey,
            InProcessOptionSourceByIdsRequest request,
            OptionSourceInvocationContext context
    ) {
        String normalizedPath = requireResourcePath(resourcePath);
        String trimmedKey = requireSourceKey(sourceKey);
        InProcessOptionSourceByIdsRequest effectiveRequest = request != null
                ? request
                : InProcessOptionSourceByIdsRequest.ofIds(List.of());
        OptionSourceInvocationContext effectiveContext = context != null
                ? context
                : OptionSourceInvocationContext.empty();

        return withInvocationScope(effectiveContext, () -> {
            BaseResourceQueryService<?, ?, ?> service = findMatchingService(normalizedPath, trimmedKey);
            if (service != null) {
                return executeServiceByIds(service, trimmedKey, effectiveRequest);
            }
            OptionSourceDescriptor descriptor = resolveRegistryDescriptor(normalizedPath, trimmedKey)
                    .orElseThrow(() -> new UnknownOptionSourceException(null, trimmedKey));
            Object filterPayload = effectiveRequest.filter().isEmpty() ? null : effectiveRequest.filter();
            return optionSourceQueryExecutor.byIdsOptions(
                    null,
                    null,
                    null,
                    filterPayload,
                    descriptor,
                    effectiveRequest.filters(),
                    effectiveRequest.ids(),
                    effectiveContext
            );
        });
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
        FilterParts<FD> parts = splitFilterParts(request.filter(), descriptor, service);
        OptionSourceFilterRequest<FD> filterRequest = new OptionSourceFilterRequest<>(
                parts.filterDto(),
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
                parts.providerFilterPayload()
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
        FilterParts<FD> parts = splitFilterParts(request.filter(), descriptor, service);
        OptionSourceByIdsRequest<FD> byIdsRequest = new OptionSourceByIdsRequest<>(
                parts.filterDto(),
                request.filters(),
                request.ids()
        );
        return service.byIdsOptionSourceOptions(
                sourceKey,
                byIdsRequest,
                parts.providerFilterPayload()
        );
    }

    @SuppressWarnings("unchecked")
    private <FD extends GenericFilterDTO> FilterParts<FD> splitFilterParts(
            Map<String, Object> rawFilter,
            OptionSourceDescriptor descriptor,
            BaseResourceQueryService<?, ?, FD> service
    ) {
        if (rawFilter == null || rawFilter.isEmpty()) {
            return new FilterParts<>(null, null);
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

        FD filterDto = null;
        if (!resourceFilterMap.isEmpty()) {
            Class<FD> filterDtoClass = resolveFilterDtoClass(service);
            filterDto = filterDtoClass != null
                    ? objectMapper.convertValue(resourceFilterMap, filterDtoClass)
                    : null;
        }
        Object providerPayload = dependencyPayload.isEmpty()
                ? null
                : Collections.unmodifiableMap(dependencyPayload);
        return new FilterParts<>(filterDto, providerPayload);
    }

    @SuppressWarnings("unchecked")
    private <FD extends GenericFilterDTO> Class<FD> resolveFilterDtoClass(
            BaseResourceQueryService<?, ?, FD> service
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

    private Optional<OptionSourceDescriptor> resolveRegistryDescriptor(String normalizedResourcePath, String sourceKey) {
        for (String candidatePath : pathCandidates(normalizedResourcePath)) {
            Optional<OptionSourceDescriptor> resolved = optionSourceRegistry
                    .resolveByResourcePathAndKey(candidatePath, sourceKey);
            if (resolved.isPresent()) {
                return resolved;
            }
        }
        return Optional.empty();
    }

    private BaseResourceQueryService<?, ?, ?> findMatchingService(String normalizedResourcePath, String sourceKey) {
        Set<String> candidates = pathCandidates(normalizedResourcePath);
        List<BaseResourceQueryService<?, ?, ?>> services = queryServicesSupplier.get();
        if (services != null && !services.isEmpty()) {
            for (BaseResourceQueryService<?, ?, ?> service : services) {
                if (service == null || !service.hasOptionSource(sourceKey)) {
                    continue;
                }
                OptionSourceDescriptor descriptor = service.resolveOptionSource(sourceKey);
                if (descriptor != null && candidates.contains(normalizePath(descriptor.resourcePath()))) {
                    return service;
                }
            }
        }
        List<AbstractResourceQueryController<?, ?, ?>> controllers = controllersSupplier.get();
        if (controllers != null && !controllers.isEmpty()) {
            for (AbstractResourceQueryController<?, ?, ?> controller : controllers) {
                if (controller == null) {
                    continue;
                }
                String controllerPath = resolveControllerBasePath(controller);
                if (!StringUtils.hasText(controllerPath) || !candidates.contains(controllerPath)) {
                    continue;
                }
                BaseResourceQueryService<?, ?, ?> service = extractControllerService(controller);
                if (service != null && service.hasOptionSource(sourceKey)) {
                    return service;
                }
            }
        }
        return null;
    }

    private Set<String> pathCandidates(String normalizedPath) {
        Set<String> candidates = new LinkedHashSet<>();
        if (StringUtils.hasText(normalizedPath)) {
            candidates.add(normalizedPath);
            if (normalizedPath.startsWith("/api/")) {
                candidates.add(normalizedPath.substring(4));
            } else if (!"/api".equals(normalizedPath)) {
                candidates.add("/api" + normalizedPath);
            }
        }
        return candidates;
    }

    private String resolveControllerBasePath(AbstractResourceQueryController<?, ?, ?> controller) {
        Class<?> targetClass = AopProxyUtils.ultimateTargetClass(controller);
        ApiResource apiResource = AnnotatedElementUtils.findMergedAnnotation(targetClass, ApiResource.class);
        if (apiResource != null) {
            for (String candidate : apiResource.value()) {
                if (StringUtils.hasText(candidate)) {
                    return normalizePath(candidate);
                }
            }
            for (String candidate : apiResource.path()) {
                if (StringUtils.hasText(candidate)) {
                    return normalizePath(candidate);
                }
            }
        }
        RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(targetClass, RequestMapping.class);
        if (mapping != null) {
            for (String candidate : mapping.value()) {
                if (StringUtils.hasText(candidate)) {
                    return normalizePath(candidate);
                }
            }
            for (String candidate : mapping.path()) {
                if (StringUtils.hasText(candidate)) {
                    return normalizePath(candidate);
                }
            }
        }
        return "";
    }

    private BaseResourceQueryService<?, ?, ?> extractControllerService(AbstractResourceQueryController<?, ?, ?> controller) {
        Object unwrapped = AopProxyUtils.getSingletonTarget(controller);
        Object target = unwrapped != null ? unwrapped : controller;
        Method method = ReflectionUtils.findMethod(target.getClass(), "getService");
        if (method == null) {
            return null;
        }
        try {
            ReflectionUtils.makeAccessible(method);
            Object result = method.invoke(target);
            return result instanceof BaseResourceQueryService<?, ?, ?> service ? service : null;
        } catch (Exception ex) {
            return null;
        }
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

    private record FilterParts<FD extends GenericFilterDTO>(FD filterDto, Object providerFilterPayload) {
    }
}
