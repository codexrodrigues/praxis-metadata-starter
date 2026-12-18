package org.praxisplatform.uischema.capability;

import com.fasterxml.jackson.databind.JsonNode;
import org.praxisplatform.uischema.openapi.OpenApiDocumentReaders;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolve o mapa canonicamente publicado de operacoes a partir do OpenAPI agrupado.
 *
 * <p>
 * A implementacao interpreta o baseline resource-oriented diretamente do documento OpenAPI do
 * grupo, convertendo paths e metodos publicados em um mapa normalizado de capacidades. Ela
 * ignora paths de workflow item-level quando esses paths nao pertencem ao baseline de ciclo de vida e consulta do recurso.
 * </p>
 */
public class OpenApiCanonicalCapabilityResolver implements CanonicalCapabilityResolver {

    private static final String PATHS = "paths";

    private final OpenApiDocumentService openApiDocumentService;
    private final ResourceStructuralCapabilityResolver structuralCapabilityResolver;
    private final Map<String, CachedPathCapabilities> capabilitiesByPath = new ConcurrentHashMap<>();

    private record CachedPathCapabilities(
            Object token,
            ResourceStructuralCapabilities structural,
            Map<String, Boolean> indicators,
            Map<String, CapabilityOperation> crudOperations,
            Map<String, CapabilityOperation> allOperations
    ) {}

    public OpenApiCanonicalCapabilityResolver(OpenApiDocumentService openApiDocumentService) {
        this(openApiDocumentService, new NoOpResourceStructuralCapabilityResolver());
    }

    public OpenApiCanonicalCapabilityResolver(
            OpenApiDocumentService openApiDocumentService,
            ResourceStructuralCapabilityResolver structuralCapabilityResolver
    ) {
        this.openApiDocumentService = openApiDocumentService;
        this.structuralCapabilityResolver = structuralCapabilityResolver == null
                ? new NoOpResourceStructuralCapabilityResolver()
                : structuralCapabilityResolver;
    }

    @Override
    public Map<String, Boolean> resolve(String resourcePath) {
        return resolveCachedOrCompute(resourcePath).indicators();
    }

    @Override
    public Map<String, Boolean> resolve(JsonNode openApiDocument, String resourcePath) {
        String basePath = normalizePath(resourcePath);
        JsonNode pathsNode = openApiDocument == null ? null : openApiDocument.path(PATHS);
        ResourceStructuralCapabilities structural = structuralCapabilityResolver.resolve(basePath);
        return resolveIndicators(pathsNode, basePath, structural);
    }

    /**
     * Resolve o mapa canonico de indicadores de capacidade diretamente a partir dos caminhos e
     * metodos HTTP registrados no Spring MVC, preservando paridade exata com a projecao OpenAPI.
     *
     * @param methodsByPath mapa de path normalizado para metodos HTTP (em qualquer caixa)
     * @param resourcePath path base do recurso
     * @param structural capacidades estruturais declaradas pelo service/controller
     * @return mapa imutavel de indicadores canonicos
     */
    public static Map<String, Boolean> resolveIndicatorsFromOperations(
            Map<String, Set<String>> methodsByPath,
            String resourcePath,
            ResourceStructuralCapabilities structural
    ) {
        String basePath = normalizeStaticPath(resourcePath);
        ResourceStructuralCapabilities effectiveStructural = structural == null
                ? ResourceStructuralCapabilities.unsupported()
                : structural;
        Map<String, Set<String>> normalized = new LinkedHashMap<>();
        if (methodsByPath != null) {
            for (Map.Entry<String, Set<String>> entry : methodsByPath.entrySet()) {
                if (!StringUtils.hasText(entry.getKey()) || entry.getValue() == null || entry.getValue().isEmpty()) {
                    continue;
                }
                String pathKey = normalizeStaticPath(entry.getKey());
                Set<String> lowerMethods = normalized.computeIfAbsent(pathKey, ignored -> new java.util.HashSet<>());
                for (String method : entry.getValue()) {
                    if (StringUtils.hasText(method)) {
                        lowerMethods.add(method.trim().toLowerCase(Locale.ROOT));
                    }
                }
            }
        }
        return resolveIndicatorsInternal(
                new MapOperationLookup(normalized),
                basePath,
                effectiveStructural
        );
    }

    private interface OperationLookup {
        boolean hasOperation(String path, String method);
        boolean hasItemLevelWriteOperation(String basePath, String... methods);
        boolean hasDirectItemOperation(String basePath, String method);
    }

    private static final class MapOperationLookup implements OperationLookup {
        private final Map<String, Set<String>> methodsByPath;

        private MapOperationLookup(Map<String, Set<String>> methodsByPath) {
            this.methodsByPath = methodsByPath;
        }

        @Override
        public boolean hasOperation(String path, String method) {
            if (!StringUtils.hasText(path) || !StringUtils.hasText(method)) {
                return false;
            }
            Set<String> methods = methodsByPath.get(normalizeStaticPath(path));
            return methods != null && methods.contains(method.toLowerCase(Locale.ROOT));
        }

        @Override
        public boolean hasItemLevelWriteOperation(String basePath, String... methods) {
            if (!StringUtils.hasText(basePath) || methods == null || methods.length == 0) {
                return false;
            }
            String normalizedBasePath = normalizeStaticPath(basePath);
            String itemPrefix = normalizedBasePath + "/{";
            for (Map.Entry<String, Set<String>> entry : methodsByPath.entrySet()) {
                String candidatePath = entry.getKey();
                if (!StringUtils.hasText(candidatePath)
                        || !candidatePath.startsWith(itemPrefix)
                        || isWorkflowLikeItemPathStatic(normalizedBasePath, candidatePath)) {
                    continue;
                }
                Set<String> candidateMethods = entry.getValue();
                for (String method : methods) {
                    if (StringUtils.hasText(method) && candidateMethods.contains(method.toLowerCase(Locale.ROOT))) {
                        return true;
                    }
                }
            }
            return false;
        }

        @Override
        public boolean hasDirectItemOperation(String basePath, String method) {
            if (!StringUtils.hasText(basePath) || !StringUtils.hasText(method)) {
                return false;
            }
            String itemPrefix = normalizeStaticPath(basePath) + "/{";
            String normalizedMethod = method.toLowerCase(Locale.ROOT);
            for (Map.Entry<String, Set<String>> entry : methodsByPath.entrySet()) {
                String candidatePath = entry.getKey();
                if (!StringUtils.hasText(candidatePath) || !candidatePath.startsWith(itemPrefix)) {
                    continue;
                }
                int itemMarkerEnd = candidatePath.indexOf('}', itemPrefix.length());
                if (itemMarkerEnd >= 0
                        && itemMarkerEnd == candidatePath.length() - 1
                        && entry.getValue().contains(normalizedMethod)) {
                    return true;
                }
            }
            return false;
        }
    }

    private Map<String, Boolean> resolveIndicators(
            JsonNode pathsNode,
            String basePath,
            ResourceStructuralCapabilities structural
    ) {
        return resolveIndicatorsInternal(new OperationLookup() {
            @Override
            public boolean hasOperation(String path, String method) {
                return OpenApiCanonicalCapabilityResolver.this.hasOperation(pathsNode, path, method);
            }

            @Override
            public boolean hasItemLevelWriteOperation(String bp, String... methods) {
                return OpenApiCanonicalCapabilityResolver.this.hasItemLevelWriteOperation(pathsNode, bp, methods);
            }

            @Override
            public boolean hasDirectItemOperation(String bp, String method) {
                return OpenApiCanonicalCapabilityResolver.this.hasDirectItemOperation(pathsNode, bp, method);
            }
        }, basePath, structural);
    }

    private static Map<String, Boolean> resolveIndicatorsInternal(
            OperationLookup lookup,
            String basePath,
            ResourceStructuralCapabilities structural
    ) {
        Map<String, Boolean> capabilities = new LinkedHashMap<>();
        capabilities.put("create", lookup.hasOperation(basePath, "post"));
        capabilities.put("update", lookup.hasOperation(basePath + "/{id}", "put")
                || lookup.hasOperation(basePath + "/{id}", "patch")
                || lookup.hasItemLevelWriteOperation(basePath, "put", "patch"));
        capabilities.put("delete", lookup.hasDirectItemOperation(basePath, "delete")
                || lookup.hasOperation(basePath + "/batch", "delete"));
        capabilities.put("duplicate-draft", structural.duplicateDraft()
                && lookup.hasOperation(basePath + "/{id}/duplicate-draft", "post"));
        capabilities.put("options", structural.options() && (lookup.hasOperation(basePath + "/options/filter", "post")
                || lookup.hasOperation(basePath + "/options/by-ids", "get")));
        capabilities.put("optionSources", structural.optionSources()
                && (lookup.hasOperation(basePath + "/option-sources/{sourceKey}/options/filter", "post")
                || lookup.hasOperation(basePath + "/option-sources/{sourceKey}/options/by-ids", "get")));
        capabilities.put("byId", lookup.hasOperation(basePath + "/{id}", "get"));
        capabilities.put("all", lookup.hasOperation(basePath, "get")
                || lookup.hasOperation(basePath + "/all", "get"));
        capabilities.put("filter", lookup.hasOperation(basePath + "/filter", "post"));
        // Compound query expressions require an explicit platform contract. Flat /filter
        // presence alone must not imply support for OR or nested boolean groups.
        capabilities.put("filterExpression", false);
        capabilities.put("cursor", lookup.hasOperation(basePath + "/filter/cursor", "post"));
        // Export is service opt-in. The base mapping can exist for every resource,
        // so path presence alone must not advertise runtime availability.
        capabilities.put("export", structural.export()
                && lookup.hasOperation(basePath + "/export", "post"));
        capabilities.put("statsGroupBy", structural.statsGroupBy()
                && lookup.hasOperation(basePath + "/stats/group-by", "post"));
        capabilities.put("statsTimeSeries", structural.statsTimeSeries()
                && lookup.hasOperation(basePath + "/stats/timeseries", "post"));
        capabilities.put("statsDistribution", structural.statsDistribution()
                && lookup.hasOperation(basePath + "/stats/distribution", "post"));
        capabilities.put("statsComparison", structural.statsComparison()
                && lookup.hasOperation(basePath + "/stats/comparison", "post"));
        capabilities.put("statsInference", structural.statsInference()
                && lookup.hasOperation(basePath + "/stats/inference", "post"));
        capabilities.put("statsAnomalies", structural.statsAnomalies()
                && lookup.hasOperation(basePath + "/stats/anomalies", "post"));
        capabilities.put("statsSimulation", structural.statsSimulation()
                && lookup.hasOperation(basePath + "/stats/simulation", "post"));
        capabilities.put("statsCounterfactual", structural.statsCounterfactual()
                && lookup.hasOperation(basePath + "/stats/counterfactual", "post"));
        capabilities.put("statsHierarchy", structural.statsHierarchy()
                && lookup.hasOperation(basePath + "/stats/hierarchy", "post"));
        capabilities.put("statsFlow", structural.statsFlow()
                && lookup.hasOperation(basePath + "/stats/flow", "post"));
        return Map.copyOf(capabilities);
    }

    @Override
    public Map<String, CapabilityOperation> resolveCrudOperations(String resourcePath) {
        return resolveCachedOrCompute(resourcePath).crudOperations();
    }

    @Override
    public Map<String, CapabilityOperation> resolveOperations(String resourcePath) {
        return resolveCachedOrCompute(resourcePath).allOperations();
    }

    private CachedPathCapabilities resolveCachedOrCompute(String resourcePath) {
        String basePath = normalizePath(resourcePath);
        String group = openApiDocumentService.resolveGroupFromPath(resourcePath);
        ResourceStructuralCapabilities structural = structuralCapabilityResolver.resolve(basePath);
        Object token = openApiDocumentService.groupDocumentCacheToken(group);
        if (token != null) {
            CachedPathCapabilities cached = capabilitiesByPath.get(basePath);
            if (cached != null && token.equals(cached.token()) && Objects.equals(structural, cached.structural())) {
                return cached;
            }
        }
        JsonNode openApiDocument = OpenApiDocumentReaders.readOnlyGroupDocument(openApiDocumentService, group, false);
        if (token == null) {
            token = openApiDocumentService.groupDocumentCacheToken(group);
        }
        JsonNode pathsNode = openApiDocument == null ? null : openApiDocument.path(PATHS);
        Map<String, Boolean> indicators = resolveIndicators(pathsNode, basePath, structural);
        Map<String, CapabilityOperation> crudOperations = resolveCrudOperations(pathsNode, basePath, structural);
        Map<String, CapabilityOperation> allOperations = resolveAllOperations(pathsNode, basePath, structural, crudOperations);
        CachedPathCapabilities computed = new CachedPathCapabilities(
                token,
                structural,
                indicators,
                crudOperations,
                allOperations
        );
        if (token != null) {
            capabilitiesByPath.put(basePath, computed);
        }
        return computed;
    }

    @Override
    public Map<String, CapabilityOperation> resolveOperations(JsonNode openApiDocument, String resourcePath) {
        String basePath = normalizePath(resourcePath);
        JsonNode pathsNode = openApiDocument == null ? null : openApiDocument.path(PATHS);
        ResourceStructuralCapabilities structural = structuralCapabilityResolver.resolve(basePath);
        Map<String, CapabilityOperation> crudOperations = resolveCrudOperations(pathsNode, basePath, structural);
        return resolveAllOperations(pathsNode, basePath, structural, crudOperations);
    }

    private Map<String, CapabilityOperation> resolveAllOperations(
            JsonNode pathsNode,
            String basePath,
            ResourceStructuralCapabilities structural,
            Map<String, CapabilityOperation> crudOperations
    ) {
        Map<String, CapabilityOperation> operations = new LinkedHashMap<>(crudOperations);

        boolean byId = hasOperation(pathsNode, basePath + "/{id}", "get");
        operations.put("byId", operation("byId", byId, "ITEM", byId ? "GET" : null, "self"));

        boolean update = resolveEditSupported(pathsNode, basePath);
        operations.put("update", operation(
                "update",
                update,
                "ITEM",
                resolveEditPreferredMethod(pathsNode, basePath),
                "update"
        ));

        boolean all = hasOperation(pathsNode, basePath, "get")
                || hasOperation(pathsNode, basePath + "/all", "get");
        operations.put("all", operation("all", all, "COLLECTION", all ? "GET" : null, "all"));

        boolean filter = hasOperation(pathsNode, basePath + "/filter", "post");
        operations.put("filter", operation("filter", filter, "COLLECTION", filter ? "POST" : null, "filter"));

        boolean cursor = hasOperation(pathsNode, basePath + "/filter/cursor", "post");
        operations.put("cursor", operation(
                "cursor",
                cursor,
                "COLLECTION",
                cursor ? "POST" : null,
                "filter-cursor"
        ));

        boolean optionsFilter = structural.options()
                && hasOperation(pathsNode, basePath + "/options/filter", "post");
        boolean optionsByIds = structural.options()
                && hasOperation(pathsNode, basePath + "/options/by-ids", "get");
        operations.put("options", operation(
                "options",
                optionsFilter || optionsByIds,
                "COLLECTION",
                optionsFilter ? "POST" : optionsByIds ? "GET" : null,
                "options"
        ));

        boolean optionSourcesFilter = structural.optionSources() && hasOperation(
                pathsNode,
                basePath + "/option-sources/{sourceKey}/options/filter",
                "post"
        );
        boolean optionSourcesByIds = structural.optionSources() && hasOperation(
                pathsNode,
                basePath + "/option-sources/{sourceKey}/options/by-ids",
                "get"
        );
        operations.put("optionSources", operation(
                "optionSources",
                optionSourcesFilter || optionSourcesByIds,
                "COLLECTION",
                optionSourcesFilter ? "POST" : optionSourcesByIds ? "GET" : null,
                "option-sources"
        ));

        operations.put("export", collectionPostOperation(
                "export",
                pathsNode,
                basePath + "/export",
                "export",
                structural.export()
        ));
        operations.put("statsGroupBy", collectionPostOperation(
                "statsGroupBy",
                pathsNode,
                basePath + "/stats/group-by",
                "stats-group-by",
                structural.statsGroupBy()
        ));
        operations.put("statsTimeSeries", collectionPostOperation(
                "statsTimeSeries",
                pathsNode,
                basePath + "/stats/timeseries",
                "stats-timeseries",
                structural.statsTimeSeries()
        ));
        operations.put("statsDistribution", collectionPostOperation(
                "statsDistribution",
                pathsNode,
                basePath + "/stats/distribution",
                "stats-distribution",
                structural.statsDistribution()
        ));
        operations.put("statsComparison", collectionPostOperation(
                "statsComparison",
                pathsNode,
                basePath + "/stats/comparison",
                "stats-comparison",
                structural.statsComparison()
        ));
        operations.put("statsInference", collectionPostOperation(
                "statsInference",
                pathsNode,
                basePath + "/stats/inference",
                "stats-inference",
                structural.statsInference()
        ));
        operations.put("statsAnomalies", collectionPostOperation(
                "statsAnomalies",
                pathsNode,
                basePath + "/stats/anomalies",
                "stats-anomalies",
                structural.statsAnomalies()
        ));
        operations.put("statsSimulation", collectionPostOperation(
                "statsSimulation",
                pathsNode,
                basePath + "/stats/simulation",
                "stats-simulation",
                structural.statsSimulation()
        ));
        operations.put("statsCounterfactual", collectionPostOperation(
                "statsCounterfactual",
                pathsNode,
                basePath + "/stats/counterfactual",
                "stats-counterfactual",
                structural.statsCounterfactual()
        ));
        operations.put("statsHierarchy", collectionPostOperation(
                "statsHierarchy",
                pathsNode,
                basePath + "/stats/hierarchy",
                "stats-hierarchy",
                structural.statsHierarchy()
        ));
        operations.put("statsFlow", collectionPostOperation(
                "statsFlow",
                pathsNode,
                basePath + "/stats/flow",
                "stats-flow",
                structural.statsFlow()
        ));
        return Map.copyOf(operations);
    }

    @Override
    public Map<String, CapabilityOperation> resolveCrudOperations(JsonNode openApiDocument, String resourcePath) {
        String basePath = normalizePath(resourcePath);
        JsonNode pathsNode = openApiDocument == null ? null : openApiDocument.path(PATHS);
        return resolveCrudOperations(pathsNode, basePath, structuralCapabilityResolver.resolve(basePath));
    }

    private Map<String, CapabilityOperation> resolveCrudOperations(
            JsonNode pathsNode, String basePath, ResourceStructuralCapabilities structural
    ) {
        Map<String, CapabilityOperation> operations = new LinkedHashMap<>();
        operations.put("create", new CapabilityOperation(
                "create",
                hasOperation(pathsNode, basePath, "post"),
                "COLLECTION",
                hasOperation(pathsNode, basePath, "post") ? "POST" : null,
                "create",
                AvailabilityDecision.allowAll()
        ));
        operations.put("view", new CapabilityOperation(
                "view",
                hasOperation(pathsNode, basePath + "/{id}", "get"),
                "ITEM",
                hasOperation(pathsNode, basePath + "/{id}", "get") ? "GET" : null,
                "self",
                AvailabilityDecision.allowAll()
        ));
        operations.put("edit", new CapabilityOperation(
                "edit",
                resolveEditSupported(pathsNode, basePath),
                "ITEM",
                resolveEditPreferredMethod(pathsNode, basePath),
                "edit",
                AvailabilityDecision.allowAll()
        ));
        operations.put("delete", new CapabilityOperation(
                "delete",
                resolveDeleteSupported(pathsNode, basePath),
                "ITEM",
                resolveDeleteSupported(pathsNode, basePath) ? "DELETE" : null,
                "delete",
                AvailabilityDecision.allowAll()
        ));
        boolean duplicateDraft = structural.duplicateDraft()
                && hasOperation(pathsNode, basePath + "/{id}/duplicate-draft", "post");
        operations.put("duplicate-draft", new CapabilityOperation(
                "duplicate-draft",
                duplicateDraft,
                "ITEM",
                duplicateDraft ? "POST" : null,
                "duplicate-draft",
                AvailabilityDecision.allowAll()
        ));
        return Map.copyOf(operations);
    }

    private CapabilityOperation collectionPostOperation(
            String id,
            JsonNode pathsNode,
            String path,
            String preferredRel,
            boolean structurallySupported
    ) {
        boolean supported = structurallySupported && hasOperation(pathsNode, path, "post");
        return operation(id, supported, "COLLECTION", supported ? "POST" : null, preferredRel);
    }

    private CapabilityOperation operation(
            String id,
            boolean supported,
            String scope,
            String preferredMethod,
            String preferredRel
    ) {
        return new CapabilityOperation(
                id,
                supported,
                scope,
                preferredMethod,
                preferredRel,
                AvailabilityDecision.allowAll()
        );
    }

    private boolean hasOperation(JsonNode pathsNode, String path, String operation) {
        if (pathsNode == null || pathsNode.isMissingNode() || !StringUtils.hasText(path) || !StringUtils.hasText(operation)) {
            return false;
        }
        JsonNode pathNode = pathsNode.path(path);
        return pathNode != null && !pathNode.isMissingNode() && pathNode.has(operation);
    }

    private boolean hasItemLevelWriteOperation(JsonNode pathsNode, String basePath, String... methods) {
        if (pathsNode == null || pathsNode.isMissingNode() || !StringUtils.hasText(basePath) || methods == null || methods.length == 0) {
            return false;
        }

        String normalizedBasePath = normalizePath(basePath);
        String itemPrefix = normalizedBasePath + "/{";
        Iterator<String> pathIterator = pathsNode.fieldNames();
        while (pathIterator.hasNext()) {
            String candidatePath = pathIterator.next();
            if (!StringUtils.hasText(candidatePath)
                    || !candidatePath.startsWith(itemPrefix)
                    || isWorkflowLikeItemPath(normalizedBasePath, candidatePath)) {
                continue;
            }

            JsonNode candidateNode = pathsNode.path(candidatePath);
            for (String method : methods) {
                if (StringUtils.hasText(method) && candidateNode.has(method)) {
                    return true;
                }
            }
        }

        return false;
    }

    private boolean resolveEditSupported(JsonNode pathsNode, String basePath) {
        return resolveEditPreferredMethod(pathsNode, basePath) != null;
    }

    private boolean resolveDeleteSupported(JsonNode pathsNode, String basePath) {
        return hasDirectItemOperation(pathsNode, basePath, "delete");
    }

    private boolean hasDirectItemOperation(JsonNode pathsNode, String basePath, String method) {
        if (pathsNode == null || pathsNode.isMissingNode() || !StringUtils.hasText(basePath) || !StringUtils.hasText(method)) {
            return false;
        }
        String itemPrefix = normalizePath(basePath) + "/{";
        Iterator<String> pathIterator = pathsNode.fieldNames();
        while (pathIterator.hasNext()) {
            String candidatePath = pathIterator.next();
            if (!StringUtils.hasText(candidatePath) || !candidatePath.startsWith(itemPrefix)) {
                continue;
            }
            int itemMarkerEnd = candidatePath.indexOf('}', itemPrefix.length());
            if (itemMarkerEnd >= 0
                    && itemMarkerEnd == candidatePath.length() - 1
                    && pathsNode.path(candidatePath).has(method)) {
                return true;
            }
        }
        return false;
    }

    private String resolveEditPreferredMethod(JsonNode pathsNode, String basePath) {
        if (hasOperation(pathsNode, basePath + "/{id}", "patch")) {
            return "PATCH";
        }
        if (hasOperation(pathsNode, basePath + "/{id}", "put")) {
            return "PUT";
        }
        if (hasItemLevelWriteOperation(pathsNode, basePath, "patch")) {
            return "PATCH";
        }
        if (hasItemLevelWriteOperation(pathsNode, basePath, "put")) {
            return "PUT";
        }
        return null;
    }

    private boolean isWorkflowLikeItemPath(String normalizedBasePath, String candidatePath) {
        return isWorkflowLikeItemPathStatic(normalizedBasePath, candidatePath);
    }

    private static boolean isWorkflowLikeItemPathStatic(String normalizedBasePath, String candidatePath) {
        int itemMarkerStart = normalizedBasePath.length() + 1;
        int itemMarkerEnd = candidatePath.indexOf('}', itemMarkerStart);
        if (itemMarkerEnd < 0) {
            return false;
        }

        String remainder = candidatePath.substring(itemMarkerEnd + 1);
        return remainder.startsWith("/actions/") || remainder.startsWith(":");
    }

    private String normalizePath(String path) {
        return normalizeStaticPath(path);
    }

    private static String normalizeStaticPath(String path) {
        if (!StringUtils.hasText(path)) {
            return "/";
        }
        String normalized = path.trim().replaceAll("/+", "/");
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }
}
