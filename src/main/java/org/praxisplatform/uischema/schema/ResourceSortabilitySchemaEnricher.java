package org.praxisplatform.uischema.schema;

import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationContext;
import org.springframework.data.domain.Sort;
import org.springframework.util.StringUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Authoritatively aligns {@code x-ui.sortable} and {@code x-ui.resource.defaultSort} in
 * {@code /schemas/filtered} response schemas with the backing resource's structural sort contract
 * ({@code ResourceSortRegistry}, {@code @DefaultSortColumn} and {@code getDefaultSort()}).
 *
 * <p>Operates strictly on static structural metadata ({@code Entity} + {@code ResponseDTO} +
 * {@code FilterDTO} + service sort aliases) so responses remain deterministic and safe for
 * {@code Cache-Control: public} and strong {@code ETag} caching. Dynamic per-principal
 * authorization sort restrictions belong to {@link FilteredSchemaAuthorizationEnricher} (which
 * switches to {@code Cache-Control: private}) and runtime {@code verifySortProperties}.</p>
 */
public class ResourceSortabilitySchemaEnricher {

    private static final Pattern TRAILING_SLASHES = Pattern.compile("/+$");
    private static final Pattern PATH_VARIABLE_SEGMENT = Pattern.compile("/\\{[^/}]+\\}");
    private static final String PROPERTIES = "properties";
    private static final String X_UI = "x-ui";
    private static final String RESOURCE = "resource";
    private static final String SORTABLE = "sortable";
    private static final String DEFAULT_SORT = "defaultSort";

    private final RequestMappingHandlerMapping handlerMapping;
    private final ApplicationContext applicationContext;
    private volatile Map<String, AbstractResourceQueryController<?, ?, ?>> controllersByBasePath;

    public ResourceSortabilitySchemaEnricher(
            @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping handlerMapping,
            ApplicationContext applicationContext
    ) {
        this.handlerMapping = handlerMapping;
        this.applicationContext = applicationContext;
    }

    @SuppressWarnings("unchecked")
    public void enrich(Map<String, Object> schemaMap, String basePath, String schemaType) {
        if (schemaMap == null || !"response".equalsIgnoreCase(schemaType) || !StringUtils.hasText(basePath)) {
            return;
        }
        AbstractResourceQueryController<?, ?, ?> controller = resolveController(basePath);
        if (controller == null) {
            return;
        }
        Object rawProperties = schemaMap.get(PROPERTIES);
        if (rawProperties instanceof Map<?, ?> propertiesMap) {
            for (Map.Entry<?, ?> entry : propertiesMap.entrySet()) {
                if (!(entry.getKey() instanceof String propName) || !StringUtils.hasText(propName)) {
                    continue;
                }
                if (!(entry.getValue() instanceof Map<?, ?> rawPropertySchema)) {
                    continue;
                }
                Optional<Boolean> sortableOpt = controller.resolvePropertySortability(propName);
                Map<String, Object> propertySchema = (Map<String, Object>) rawPropertySchema;
                Object rawXUi = propertySchema.get(X_UI);
                Map<String, Object> xUi;
                if (rawXUi instanceof Map<?, ?> existingXUi) {
                    xUi = new LinkedHashMap<>((Map<String, Object>) existingXUi);
                } else {
                    xUi = new LinkedHashMap<>();
                }
                if (sortableOpt.isPresent()) {
                    xUi.put(SORTABLE, sortableOpt.get());
                    propertySchema.put(X_UI, xUi);
                } else if (Boolean.TRUE.equals(xUi.get("customField"))) {
                    // Dynamic custom fields are not registered in ResourceSortRegistry; keep schema aligned with runtime
                    xUi.put(SORTABLE, false);
                    propertySchema.put(X_UI, xUi);
                }
            }
        }
        enrichDefaultSort(schemaMap, controller);
    }

    @SuppressWarnings("unchecked")
    private void enrichDefaultSort(Map<String, Object> schemaMap, AbstractResourceQueryController<?, ?, ?> controller) {
        Sort defaultSort = controller.resolveDefaultSort();
        if (defaultSort == null || defaultSort.isUnsorted()) {
            return;
        }
        List<Map<String, Object>> sortEntries = new ArrayList<>();
        for (Sort.Order order : defaultSort) {
            if (order == null || !StringUtils.hasText(order.getProperty())) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("field", order.getProperty().trim());
            item.put("direction", order.getDirection() == null
                    ? "asc"
                    : order.getDirection().name().toLowerCase(Locale.ROOT));
            sortEntries.add(item);
        }
        if (sortEntries.isEmpty()) {
            return;
        }
        Map<String, Object> rootXUi;
        Object rawRootXUi = schemaMap.get(X_UI);
        if (rawRootXUi instanceof Map<?, ?> existingRootXUi) {
            rootXUi = (Map<String, Object>) existingRootXUi;
        } else {
            rootXUi = new LinkedHashMap<>();
            schemaMap.put(X_UI, rootXUi);
        }
        Map<String, Object> resourceMeta;
        Object rawResource = rootXUi.get(RESOURCE);
        if (rawResource instanceof Map<?, ?> existingResource) {
            resourceMeta = (Map<String, Object>) existingResource;
        } else {
            resourceMeta = new LinkedHashMap<>();
            rootXUi.put(RESOURCE, resourceMeta);
        }
        resourceMeta.put(DEFAULT_SORT, List.copyOf(sortEntries));
    }

    private AbstractResourceQueryController<?, ?, ?> resolveController(String basePath) {
        String normalized = normalizeTemplatePath(basePath);
        if (normalized == null) {
            return null;
        }
        Map<String, AbstractResourceQueryController<?, ?, ?>> index = currentIndex();
        AbstractResourceQueryController<?, ?, ?> exact = index.get(normalized);
        if (exact != null) {
            return exact;
        }
        String withoutTrailingParam = stripTrailingPathVariable(normalized);
        if (!withoutTrailingParam.equals(normalized)) {
            AbstractResourceQueryController<?, ?, ?> stripped = index.get(withoutTrailingParam);
            if (stripped != null) {
                return stripped;
            }
        }
        String alternate = normalized.startsWith("/api/")
                ? normalized.substring(4)
                : "/api" + normalized;
        AbstractResourceQueryController<?, ?, ?> altMatch = index.get(alternate);
        if (altMatch != null) {
            return altMatch;
        }
        // Fallback: strip a leading servlet context-path segment if present (e.g. /ctx/api/items -> /api/items)
        int secondSlash = normalized.indexOf('/', 1);
        if (secondSlash > 1) {
            String withoutFirstSegment = normalized.substring(secondSlash);
            AbstractResourceQueryController<?, ?, ?> ctxMatch = index.get(withoutFirstSegment);
            if (ctxMatch != null) {
                return ctxMatch;
            }
        }
        return null;
    }

    private Map<String, AbstractResourceQueryController<?, ?, ?>> currentIndex() {
        Map<String, AbstractResourceQueryController<?, ?, ?>> cached = controllersByBasePath;
        if (cached != null && !cached.isEmpty()) {
            return cached;
        }
        Map<String, AbstractResourceQueryController<?, ?, ?>> built = new LinkedHashMap<>();
        if (handlerMapping != null) {
            for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
                Object bean = resolveBean(entry.getValue());
                if (!(bean instanceof AbstractResourceQueryController<?, ?, ?> controller)) {
                    continue;
                }
                for (String pattern : extractPatterns(entry.getKey())) {
                    String base = deriveBasePath(pattern);
                    if (base != null) {
                        built.putIfAbsent(base, controller);
                    }
                }
            }
        }
        if (!built.isEmpty()) {
            controllersByBasePath = Map.copyOf(built);
            return controllersByBasePath;
        }
        return built;
    }

    private Object resolveBean(HandlerMethod handlerMethod) {
        if (handlerMethod == null) {
            return null;
        }
        Object bean = handlerMethod.getBean();
        if (bean instanceof String beanName && applicationContext != null) {
            try {
                return applicationContext.getBean(beanName);
            } catch (RuntimeException ignored) {
                return null;
            }
        }
        return bean;
    }

    private static Set<String> extractPatterns(RequestMappingInfo info) {
        if (info == null) {
            return Set.of();
        }
        if (info.getPathPatternsCondition() != null && !info.getPathPatternsCondition().getPatternValues().isEmpty()) {
            return info.getPathPatternsCondition().getPatternValues();
        }
        if (info.getPatternsCondition() != null && !info.getPatternsCondition().getPatterns().isEmpty()) {
            return info.getPatternsCondition().getPatterns();
        }
        return Set.of();
    }

    private static String deriveBasePath(String pattern) {
        String normalized = normalizeTemplatePath(pattern);
        if (normalized == null) {
            return null;
        }
        if (normalized.contains("/options/") || normalized.contains("/option-sources/") || normalized.contains("/stats/")) {
            return null;
        }
        for (String suffix : new String[]{
                "/filter/cursor", "/filter", "/all", "/by-ids", "/locate", "/export", "/capabilities", "/schemas", "/actions", "/surfaces"
        }) {
            if (normalized.endsWith(suffix)) {
                return normalizeTemplatePath(normalized.substring(0, normalized.length() - suffix.length()));
            }
        }
        return stripTrailingPathVariable(normalized);
    }

    private static String stripTrailingPathVariable(String normalizedTemplate) {
        if (normalizedTemplate != null && normalizedTemplate.endsWith("/{}")) {
            String trimmed = normalizedTemplate.substring(0, normalizedTemplate.length() - 3);
            return trimmed.isEmpty() ? "/" : trimmed;
        }
        return normalizedTemplate;
    }

    private static String normalizeTemplatePath(String path) {
        String normalized = normalizePath(path);
        if (normalized == null) {
            return null;
        }
        return PATH_VARIABLE_SEGMENT.matcher(normalized).replaceAll("/{}");
    }

    private static String normalizePath(String path) {
        if (!StringUtils.hasText(path)) {
            return null;
        }
        String trimmed = path.trim();
        if (!trimmed.startsWith("/")) {
            trimmed = "/" + trimmed;
        }
        trimmed = TRAILING_SLASHES.matcher(trimmed).replaceAll("");
        return trimmed.isEmpty() ? "/" : trimmed;
    }
}
