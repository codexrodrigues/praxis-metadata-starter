package org.praxisplatform.uischema.capability;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.springframework.core.BridgeMethodResolver;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Method;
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
 * <p>Mappings annotated with {@link Hidden} (on the handler method, inherited/bridged/interface
 * method, meta-annotation, controller class, or package via a {@link Hidden} meta-annotation), mappings with {@link Operation#hidden()}
 * set to {@code true}, excluded paths (exact prefixes or Ant wildcards), and mappings without
 * explicit {@link RequestMethod} declarations are excluded from the MVC snapshot. The snapshot
 * automatically refreshes whenever the handler mapping keys or values change.
 * If the handler mapping itself is empty (for example, an unpopulated mock in tests), calls fall
 * back to {@link OpenApiCanonicalCapabilityResolver} without caching. If the handler mapping is
 * non-empty but every route is hidden or excluded, an empty MVC snapshot is cached so excluded
 * operations never leak through OpenAPI fallback.
 */
public final class MvcCanonicalCapabilityResolver implements CanonicalCapabilityResolver {

    private static final int MAX_CACHE_ENTRIES = 4096;
    private static final AntPathMatcher ANT_PATH_MATCHER = new AntPathMatcher();

    private final RequestMappingHandlerMapping handlerMapping;
    private final ResourceStructuralCapabilityResolver structuralCapabilityResolver;
    private final OpenApiCanonicalCapabilityResolver openApiFallback;
    private final Set<String> excludedPaths;
    private volatile MethodsSnapshot methodsSnapshot;

    private record MethodsSnapshot(
            RequestMappingInfo[] rawKeys,
            HandlerMethod[] rawValues,
            Map<String, Set<String>> methodsByPath,
            Map<String, CachedPathCapabilities> cacheByPath
    ) {
        boolean matches(Map<RequestMappingInfo, HandlerMethod> current) {
            if (rawKeys.length != current.size()) {
                return false;
            }
            int index = 0;
            for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : current.entrySet()) {
                if (!Objects.equals(rawKeys[index], entry.getKey())
                        || !Objects.equals(rawValues[index], entry.getValue())) {
                    return false;
                }
                index++;
            }
            return true;
        }
    }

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
        MethodsSnapshot snapshot = resolveMethodsSnapshot();
        if (snapshot == null) {
            return null;
        }
        Map<String, CachedPathCapabilities> cacheByPath = snapshot.cacheByPath();
        ResourceStructuralCapabilities structural = structuralCapabilityResolver.resolve(basePath);
        CachedPathCapabilities cached = cacheByPath.get(basePath);
        if (cached != null && Objects.equals(structural, cached.structural())) {
            return cached;
        }

        OpenApiCanonicalCapabilityResolver.OperationLookup lookup =
                new OpenApiCanonicalCapabilityResolver.MapOperationLookup(snapshot.methodsByPath());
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

    private MethodsSnapshot resolveMethodsSnapshot() {
        Map<RequestMappingInfo, HandlerMethod> handlerMethods = handlerMapping.getHandlerMethods();
        if (handlerMethods == null || handlerMethods.isEmpty()) {
            if (methodsSnapshot != null) {
                synchronized (this) {
                    Map<RequestMappingInfo, HandlerMethod> rechecked = handlerMapping.getHandlerMethods();
                    if (rechecked == null || rechecked.isEmpty()) {
                        methodsSnapshot = null;
                        return null;
                    }
                    handlerMethods = rechecked;
                }
            } else {
                return null;
            }
        }
        MethodsSnapshot existing = methodsSnapshot;
        if (existing != null && existing.matches(handlerMethods)) {
            return existing;
        }
        synchronized (this) {
            handlerMethods = handlerMapping.getHandlerMethods();
            if (handlerMethods == null || handlerMethods.isEmpty()) {
                methodsSnapshot = null;
                return null;
            }
            MethodsSnapshot current = methodsSnapshot;
            if (current != null && current.matches(handlerMethods)) {
                return current;
            }
            int size = handlerMethods.size();
            RequestMappingInfo[] rawKeys = new RequestMappingInfo[size];
            HandlerMethod[] rawValues = new HandlerMethod[size];
            Map<String, Set<String>> built = new LinkedHashMap<>();
            int index = 0;
            for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMethods.entrySet()) {
                RequestMappingInfo info = entry.getKey();
                HandlerMethod handlerMethod = entry.getValue();
                rawKeys[index] = info;
                rawValues[index] = handlerMethod;
                index++;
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
            Map<String, Set<String>> immutable = new LinkedHashMap<>(built.size());
            for (Map.Entry<String, Set<String>> entry : built.entrySet()) {
                immutable.put(entry.getKey(), Set.copyOf(entry.getValue()));
            }
            Map<String, Set<String>> snapshotMap = Collections.unmodifiableMap(immutable);
            MethodsSnapshot next = new MethodsSnapshot(
                    rawKeys,
                    rawValues,
                    snapshotMap,
                    new ConcurrentHashMap<>()
            );
            methodsSnapshot = next;
            return next;
        }
    }

    private boolean isExcluded(String normalizedPath) {
        if (excludedPaths.isEmpty()) {
            return false;
        }
        for (String excluded : excludedPaths) {
            if ("/".equals(excluded)) {
                return true;
            }
            if (excluded.indexOf('*') >= 0 || excluded.indexOf('?') >= 0) {
                if (ANT_PATH_MATCHER.match(excluded, normalizedPath)) {
                    return true;
                }
                if (excluded.endsWith("/**")) {
                    String prefix = excluded.substring(0, excluded.length() - 3);
                    if (prefix.isEmpty() || normalizedPath.equals(prefix)) {
                        return true;
                    }
                }
            } else if (normalizedPath.equals(excluded) || normalizedPath.startsWith(excluded + "/")) {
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
                    if (inner == '\\' && j + 1 < len) {
                        j += 2;
                        continue;
                    }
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
                    String varName = pattern.substring(i + 1, colonIndex).trim();
                    if (!varName.isEmpty()) {
                        out.append('{').append(varName).append('}');
                    } else {
                        out.append(pattern, i, j);
                    }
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
        Method method = handlerMethod.getMethod();
        if (isMethodHidden(method)) {
            return true;
        }
        Method bridged = BridgeMethodResolver.findBridgedMethod(method);
        if (bridged != method && isMethodHidden(bridged)) {
            return true;
        }
        Class<?> beanType = handlerMethod.getBeanType();
        if (beanType == null) {
            return false;
        }
        Class<?> userClass = ClassUtils.getUserClass(beanType);
        Method specific = ClassUtils.getMostSpecificMethod(bridged, userClass);
        if (specific != method && specific != bridged && isMethodHidden(specific)) {
            return true;
        }
        if (AnnotatedElementUtils.findMergedAnnotation(userClass, Hidden.class) != null) {
            return true;
        }
        Package pkg = userClass.getPackage();
        return pkg != null && AnnotatedElementUtils.findMergedAnnotation(pkg, Hidden.class) != null;
    }

    private static boolean isMethodHidden(Method method) {
        if (method == null) {
            return false;
        }
        if (AnnotatedElementUtils.findMergedAnnotation(method, Hidden.class) != null) {
            return true;
        }
        Operation operation = AnnotatedElementUtils.findMergedAnnotation(method, Operation.class);
        return operation != null && operation.hidden();
    }
}
