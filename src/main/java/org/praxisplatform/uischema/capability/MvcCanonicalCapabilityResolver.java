package org.praxisplatform.uischema.capability;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fast-path {@link CanonicalCapabilityResolver} backed by Spring MVC handler mappings.
 *
 * <p>Avoids compiling cold OpenAPI group documents solely to determine canonical operation
 * presence for {@code /capabilities} requests on dense resources with many related surfaces.
 * Resolution delegates to the shared {@link OpenApiCanonicalCapabilityResolver.OperationLookup}
 * rules to guarantee exact parity with OpenAPI-based resolution.
 *
 * <p>Overloads accepting a {@link JsonNode} OpenAPI document always delegate directly to
 * {@link OpenApiCanonicalCapabilityResolver} to preserve governed-publication parity.
 *
 * <p>Mappings annotated with {@link Hidden} (on the handler method, inherited method, or its
 * controller class), mappings with {@link Operation#hidden()} set to {@code true}, excluded paths,
 * and mappings without explicit {@link RequestMethod} declarations are excluded from the MVC
 * snapshot. The snapshot automatically refreshes whenever the handler mapping size changes.
 * If the handler mapping yields no operations (for example, an unpopulated mock in tests), calls
 * fall back to {@link OpenApiCanonicalCapabilityResolver} without caching the empty snapshot.
 */
public final class MvcCanonicalCapabilityResolver implements CanonicalCapabilityResolver {

    private static final int MAX_CACHE_ENTRIES = 4096;

    private final RequestMappingHandlerMapping handlerMapping;
    private final ResourceStructuralCapabilityResolver structuralCapabilityResolver;
    private final OpenApiCanonicalCapabilityResolver openApiFallback;
    private final Set<String> excludedPaths;
    private final Map<String, CachedPathCapabilities> cacheByPath = new ConcurrentHashMap<>();
    private volatile MethodsSnapshot methodsSnapshot;

    private record MethodsSnapshot(
            int rawMappingCount,
            Map<String, Set<String>> methodsByPath
    ) {}

    private record CachedPathCapabilities(
            ResourceStructuralCapabilities structural,
            Map<String, Boolean> indicators,
            Map<String, CapabilityOperation> crudOperations,
            Map<String, CapabilityOperation> allOperations
    ) {}

    public MvcCanonicalCapabilityResolver(
            RequestMappingHandlerMapping handlerMapping,
            OpenApiDocumentService openApiDocumentService,
            ResourceStructuralCapabilityResolver structuralCapabilityResolver
    ) {
        this(handlerMapping, openApiDocumentService, structuralCapabilityResolver, Set.of());
    }

    public MvcCanonicalCapabilityResolver(
            RequestMappingHandlerMapping handlerMapping,
            OpenApiDocumentService openApiDocumentService,
            ResourceStructuralCapabilityResolver structuralCapabilityResolver,
            Set<String> excludedPaths
    ) {
        this.handlerMapping = Objects.requireNonNull(handlerMapping, "handlerMapping");
        this.structuralCapabilityResolver = structuralCapabilityResolver == null
                ? new NoOpResourceStructuralCapabilityResolver()
                : structuralCapabilityResolver;
        this.openApiFallback = new OpenApiCanonicalCapabilityResolver(
                openApiDocumentService,
                this.structuralCapabilityResolver
        );
        if (excludedPaths == null || excludedPaths.isEmpty()) {
            this.excludedPaths = Set.of();
        } else {
            Set<String> normalized = new HashSet<>();
            for (String path : excludedPaths) {
                if (StringUtils.hasText(path)) {
                    normalized.add(OpenApiCanonicalCapabilityResolver.normalizeStaticPath(path));
                }
            }
            this.excludedPaths = Set.copyOf(normalized);
        }
    }

    @Override
    public Map<String, Boolean> resolve(String resourcePath) {
        CachedPathCapabilities cached = resolveCachedOrCompute(resourcePath);
        return cached != null ? cached.indicators() : openApiFallback.resolve(resourcePath);
    }

    @Override
    public Map<String, Boolean> resolve(JsonNode openApiDocument, String resourcePath) {
        return openApiFallback.resolve(openApiDocument, resourcePath);
    }

    @Override
    public Map<String, CapabilityOperation> resolveCrudOperations(String resourcePath) {
        CachedPathCapabilities cached = resolveCachedOrCompute(resourcePath);
        return cached != null ? cached.crudOperations() : openApiFallback.resolveCrudOperations(resourcePath);
    }

    @Override
    public Map<String, CapabilityOperation> resolveCrudOperations(JsonNode openApiDocument, String resourcePath) {
        return openApiFallback.resolveCrudOperations(openApiDocument, resourcePath);
    }

    @Override
    public Map<String, CapabilityOperation> resolveOperations(String resourcePath) {
        CachedPathCapabilities cached = resolveCachedOrCompute(resourcePath);
        return cached != null ? cached.allOperations() : openApiFallback.resolveOperations(resourcePath);
    }

    @Override
    public Map<String, CapabilityOperation> resolveOperations(JsonNode openApiDocument, String resourcePath) {
        return openApiFallback.resolveOperations(openApiDocument, resourcePath);
    }

    private CachedPathCapabilities resolveCachedOrCompute(String resourcePath) {
        String basePath = OpenApiCanonicalCapabilityResolver.normalizeStaticPath(resourcePath);
        Map<String, Set<String>> methodsByPath = resolveMethodsByPath();
        if (methodsByPath.isEmpty()) {
            return null;
        }
        ResourceStructuralCapabilities structural = structuralCapabilityResolver.resolve(basePath);
        CachedPathCapabilities cached = cacheByPath.get(basePath);
        if (cached != null && Objects.equals(structural, cached.structural())) {
            return cached;
        }

        OpenApiCanonicalCapabilityResolver.OperationLookup lookup =
                new OpenApiCanonicalCapabilityResolver.MapOperationLookup(methodsByPath);
        Map<String, Boolean> indicators =
                OpenApiCanonicalCapabilityResolver.resolveIndicators(lookup, basePath, structural);
        Map<String, CapabilityOperation> crudOperations =
                OpenApiCanonicalCapabilityResolver.resolveCrudOperations(lookup, basePath, structural);
        Map<String, CapabilityOperation> allOperations =
                OpenApiCanonicalCapabilityResolver.resolveAllOperations(lookup, basePath, structural, crudOperations);
        CachedPathCapabilities computed = new CachedPathCapabilities(
                structural,
                indicators,
                crudOperations,
                allOperations
        );
        if (cacheByPath.size() >= MAX_CACHE_ENTRIES) {
            cacheByPath.clear();
        }
        cacheByPath.put(basePath, computed);
        return computed;
    }

    private Map<String, Set<String>> resolveMethodsByPath() {
        Map<RequestMappingInfo, HandlerMethod> handlerMethods = handlerMapping.getHandlerMethods();
        if (handlerMethods == null || handlerMethods.isEmpty()) {
            return Map.of();
        }
        int mappingCount = handlerMethods.size();
        MethodsSnapshot existing = methodsSnapshot;
        if (existing != null && existing.rawMappingCount() == mappingCount) {
            return existing.methodsByPath();
        }
        synchronized (this) {
            handlerMethods = handlerMapping.getHandlerMethods();
            if (handlerMethods == null || handlerMethods.isEmpty()) {
                return Map.of();
            }
            mappingCount = handlerMethods.size();
            MethodsSnapshot current = methodsSnapshot;
            if (current != null && current.rawMappingCount() == mappingCount) {
                return current.methodsByPath();
            }
            Map<String, Set<String>> built = new LinkedHashMap<>();
            for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMethods.entrySet()) {
                RequestMappingInfo info = entry.getKey();
                HandlerMethod handlerMethod = entry.getValue();
                if (info == null || isHidden(handlerMethod)) {
                    continue;
                }
                Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
                if (methods == null || methods.isEmpty()) {
                    continue;
                }
                Set<String> patterns = info.getPatternValues();
                if (patterns == null || patterns.isEmpty()) {
                    continue;
                }
                for (String pattern : patterns) {
                    if (!StringUtils.hasText(pattern)) {
                        continue;
                    }
                    String normalized = OpenApiCanonicalCapabilityResolver.normalizeStaticPath(
                            normalizeMvcPattern(pattern)
                    );
                    if (isExcluded(normalized)) {
                        continue;
                    }
                    Set<String> target = built.computeIfAbsent(normalized, ignored -> new HashSet<>());
                    for (RequestMethod method : methods) {
                        if (method != null) {
                            target.add(method.name().toLowerCase(Locale.ROOT));
                        }
                    }
                }
            }
            if (built.isEmpty()) {
                return Map.of();
            }
            Map<String, Set<String>> immutable = new LinkedHashMap<>(built.size());
            for (Map.Entry<String, Set<String>> entry : built.entrySet()) {
                immutable.put(entry.getKey(), Set.copyOf(entry.getValue()));
            }
            Map<String, Set<String>> snapshot = Collections.unmodifiableMap(immutable);
            if (current != null) {
                cacheByPath.clear();
            }
            methodsSnapshot = new MethodsSnapshot(mappingCount, snapshot);
            return snapshot;
        }
    }

    private boolean isExcluded(String normalizedPath) {
        if (excludedPaths.isEmpty()) {
            return false;
        }
        for (String excluded : excludedPaths) {
            if (normalizedPath.equals(excluded) || normalizedPath.startsWith(excluded + "/")) {
                return true;
            }
        }
        return false;
    }

    static String normalizeMvcPattern(String pattern) {
        if (!StringUtils.hasText(pattern) || pattern.indexOf(':') < 0) {
            return pattern;
        }
        StringBuilder out = new StringBuilder(pattern.length());
        int i = 0;
        int len = pattern.length();
        while (i < len) {
            char ch = pattern.charAt(i);
            if (ch == '{') {
                int depth = 1;
                int colonIndex = -1;
                int j = i + 1;
                while (j < len && depth > 0) {
                    char inner = pattern.charAt(j);
                    if (inner == '{') {
                        depth++;
                    } else if (inner == '}') {
                        depth--;
                    } else if (inner == ':' && depth == 1 && colonIndex < 0) {
                        colonIndex = j;
                    }
                    j++;
                }
                if (depth == 0 && colonIndex > i + 1) {
                    out.append(pattern, i, colonIndex).append('}');
                } else {
                    out.append(pattern, i, j);
                }
                i = j;
            } else {
                out.append(ch);
                i++;
            }
        }
        return out.toString();
    }

    private static boolean isHidden(HandlerMethod handlerMethod) {
        if (handlerMethod == null) {
            return false;
        }
        if (AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getMethod(), Hidden.class) != null) {
            return true;
        }
        Operation operation = AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getMethod(), Operation.class);
        if (operation != null && operation.hidden()) {
            return true;
        }
        Class<?> beanType = handlerMethod.getBeanType();
        if (beanType == null) {
            return false;
        }
        return AnnotatedElementUtils.findMergedAnnotation(ClassUtils.getUserClass(beanType), Hidden.class) != null;
    }
}
