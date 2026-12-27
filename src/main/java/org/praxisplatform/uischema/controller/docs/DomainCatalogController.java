package org.praxisplatform.uischema.controller.docs;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.tags.Tags;
import org.praxisplatform.uischema.annotation.ApiGroup;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.capability.CanonicalCapabilityResolver;
import org.praxisplatform.uischema.capability.OpenApiCanonicalCapabilityResolver;
import org.praxisplatform.uischema.capability.ResourceStructuralCapabilities;
import org.praxisplatform.uischema.capability.ResourceStructuralCapabilityResolver;
import org.praxisplatform.uischema.configuration.PraxisRequestMappingHandlerMappingResolver;
import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.praxisplatform.uischema.customfields.ResourceTenantContextResolver;
import org.praxisplatform.uischema.domain.DomainRuleSetCatalogProvider;
import org.praxisplatform.uischema.openapi.CanonicalOperationResolver;
import org.praxisplatform.uischema.openapi.OpenApiDocumentReaders;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.schema.FilteredSchemaProjection;
import org.praxisplatform.uischema.schema.SchemaReferenceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.ResponseEntity;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Exporta um catalogo enxuto de dominios e endpoints do OpenAPI.
 *
 * <p>
 * Esta superficie foi desenhada para consumo operacional e semantico por clientes que nao precisam
 * do documento OpenAPI completo, como pipelines de RAG, indexadores documentais e discovery
 * incremental. O controller resume operacoes, tags, parametros, exemplos e links para os schemas
 * filtrados correspondentes.
 * </p>
 *
 * <p>
 * A resolucao de grupo, documento OpenAPI e schema links canonicos e delegada a
 * {@link OpenApiDocumentService}, {@link CanonicalOperationResolver} e
 * {@link SchemaReferenceResolver}.
 * </p>
 *
 * <p>
 * O catalogo existe como superficie derivada para consulta, indexacao e navegacao operacional.
 * Ele nao substitui o documento OpenAPI completo nem o endpoint estrutural
 * {@code /schemas/filtered}; apenas resume e conecta essas fontes canonicas.
 * </p>
 */
@RestController
@RequestMapping("/schemas/catalog")
public class DomainCatalogController {

    private static final Logger LOGGER = LoggerFactory.getLogger(DomainCatalogController.class);
    private static final Set<String> HTTP_METHODS = Set.of(
            "GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS"
    );

    @Value("${praxis.catalog.exclude-paths:/api/praxis/config/ui}")
    private String excludedPathsRaw;

    @Value("${praxis.openapi.application-group.enabled:true}")
    private boolean applicationGroupEnabled = true;

    private Set<String> excludedPaths = Set.of();

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private OpenApiDocsSupport openApiDocsSupport;

    @Autowired
    private OpenApiDocumentService openApiDocumentService;

    @Autowired
    private CanonicalOperationResolver canonicalOperationResolver;

    @Autowired
    private SchemaReferenceResolver schemaReferenceResolver;

    @Autowired(required = false)
    private CanonicalCapabilityResolver canonicalCapabilityResolver;

    @Autowired(required = false)
    private ResourceStructuralCapabilityResolver structuralCapabilityResolver;

    // Retained for direct field injection in unit tests via ReflectionTestUtils.
    private RequestMappingHandlerMapping handlerMapping;

    @Autowired(required = false)
    private PraxisRequestMappingHandlerMappingResolver handlerMappingResolver;

    @Autowired(required = false)
    @Qualifier("requestMappingHandlerMapping")
    private ObjectProvider<RequestMappingHandlerMapping> fallbackHandlerMappingProvider;

    @Autowired(required = false)
    private DomainRuleSetCatalogProvider domainRuleSetCatalogProvider;

    @Autowired(required = false)
    private ResourceTenantContextResolver resourceTenantContextResolver;

    private volatile ResourceDiscoverySnapshot resourceDiscoverySnapshot;

    @PostConstruct
    void initExcludedPaths() {
        if (!StringUtils.hasText(excludedPathsRaw)) {
            excludedPaths = Set.of();
            return;
        }
        excludedPaths = Arrays.stream(excludedPathsRaw.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(this::normalizePath)
                .collect(Collectors.toSet());
    }

    /**
     * Gera um catalogo resumido das operacoes publicadas em um grupo OpenAPI.
     *
     * <p>
     * Cada item do catalogo inclui path, metodo HTTP, resumo, descricao, {@code operationId},
     * parametros, exemplos e {@code schemaLinks} canonicos de request/response quando existirem.
     * Esses links passam pelo {@link SchemaReferenceResolver} e ficam alinhados ao mesmo contrato
     * estrutural usado por {@code /schemas/filtered}.
     * </p>
     *
     * <p>
     * Quando {@code group} nao e informado, o controller pode derivar o grupo a partir de
     * {@code path}. Se nenhum dos dois estiver presente, a resposta cai no grupo default
     * {@code application}, coerente com a organizacao documental atual do starter.
     * </p>
     */
    @GetMapping
    public ResponseEntity<CatalogResponse> getCatalog(@RequestParam(name = "group", required = false) String group,
                                                      @RequestParam(name = "path", required = false) String pathFilter,
                                                      @RequestParam(name = "operation", required = false) String operationFilter) {
        String groupToUse = resolveGroup(group, pathFilter);
        JsonNode doc = fetchOpenApiDocument(groupToUse);

        JsonNode pathsNode = doc.path("paths");
        JsonNode components = doc.path("components").path("schemas");
        FilteredSchemaProjection schemaProjection = objectMapper != null
                ? new FilteredSchemaProjection(objectMapper)
                : null;
        List<ResourceMetadata> resourceMetadata = resourceMetadata();
        Map<String, ResourceVisual> groupVisuals = groupVisuals(resourceMetadata);
        Map<String, Map<String, Boolean>> capabilitiesByResourcePath = new LinkedHashMap<>();
        List<EndpointSummary> endpoints = new ArrayList<>();

        if (!pathsNode.isObject()) {
            LOGGER.warn("OpenAPI document has no paths object; returning empty catalog");
            return ResponseEntity.ok(new CatalogResponse(groupToUse, groupVisuals.get(groupToUse), endpoints));
        }

        String normalizedPathFilter = StringUtils.hasText(pathFilter) ? normalizePath(pathFilter) : null;
        boolean hasExactPathMatch = normalizedPathFilter != null && hasExactNormalizedPath(pathsNode, normalizedPathFilter);

        Iterator<Map.Entry<String, JsonNode>> pathIt = pathsNode.fields();
        while (pathIt.hasNext()) {
            Map.Entry<String, JsonNode> pathEntry = pathIt.next();
            String path = pathEntry.getKey();
            JsonNode methodsNode = pathEntry.getValue();

            String normalizedPath = normalizePath(path);
            if (excludedPaths.contains(normalizedPath)) {
                LOGGER.debug("Skipping excluded path from catalog: {}", path);
                continue;
            }
            if (normalizedPathFilter != null && !matchesPathFilter(normalizedPath, normalizedPathFilter, hasExactPathMatch)) {
                continue;
            }

            if (methodsNode == null || !methodsNode.isObject()) {
                continue;
            }

            Iterator<Map.Entry<String, JsonNode>> methodIt = methodsNode.fields();
            while (methodIt.hasNext()) {
                Map.Entry<String, JsonNode> methodEntry = methodIt.next();
                String rawMethod = methodEntry.getKey();
                String method = rawMethod == null ? "" : rawMethod.toUpperCase(Locale.ROOT);
                JsonNode op = methodEntry.getValue();

                if (!HTTP_METHODS.contains(method)) {
                    continue;
                }
                if (StringUtils.hasText(operationFilter)
                        && !method.equalsIgnoreCase(operationFilter)) {
                    continue;
                }

                if (op == null || !op.isObject()) {
                    LOGGER.debug("Skipping non-object operation: {} {}", method, path);
                    continue;
                }

                try {
                    SchemaRef request = extractRequestSchema(op, components, schemaProjection);
                    SchemaRef response = extractResponseSchema(op, components, doc, rawMethod, path, schemaProjection);
                    String rawSummary = op.path("summary").asText(null);
                    String rawDescription = op.path("description").asText(null);
                    String resourceLabel = inferResourceLabel(path);
                    ResourceMetadata resource = resolveResourceMetadata(resourceMetadata, path);
                    Map<String, Boolean> resourceCapabilities = resolveResourceCapabilities(
                            doc,
                            resource,
                            capabilitiesByResourcePath
                    );
                    Boolean resourceReadOnly = resourceCapabilities != null && !resourceCapabilities.isEmpty()
                            ? FilteredSchemaProjection.readOnly(null, resourceCapabilities)
                            : null;
                    String summary = firstNonBlank(rawSummary, rawDescription, buildFallbackSummary(method, path, resourceLabel));
                    String description = StringUtils.hasText(rawDescription)
                            ? rawDescription
                            : buildFallbackDescription(summary, path, resourceLabel);

                    EndpointSummary endpointSummary = new EndpointSummary(
                            path,
                            method,
                            toStringList(op.path("tags")),
                            summary,
                            description,
                            op.path("operationId").asText(null),
                            resource != null ? resource.resourceKey() : null,
                            resource != null ? resource.resourcePath() : null,
                            resource != null ? resource.visual() : null,
                            resourceReadOnly,
                            resourceCapabilities,
                            request,
                            response,
                            extractParameters(op),
                            extractOperationExamples(op),
                            buildSchemaLinks(path, rawMethod, request, response)
                    );

                    endpoints.add(endpointSummary);
                } catch (Exception ex) {
                    LOGGER.warn("Skipping operation {} {} due to error: {}", method, path, ex.getMessage());
                }
            }
        }

        CatalogResponse response = new CatalogResponse(groupToUse, groupVisuals.get(groupToUse), endpoints);

        return ResponseEntity.ok(response);
    }

    /**
     * Projecao leve de discovery de recursos diretamente a partir de {@link RequestMappingHandlerMapping},
     * {@link ApiResource}, {@link ApiGroup} e {@link ResourceStructuralCapabilityResolver}, sem gerar
     * documentos OpenAPI.
     *
     * <p>
     * Projetada para seletores de recursos e editores de authoring/analytics (como Quick Connect,
     * Chart Editor e KPI Editor) em hosts com dezenas ou centenas de recursos ou com
     * {@code praxis.openapi.application-group.enabled=false}. Preserva o envelope {@link CatalogResponse}
     * e a paridade exata de {@code resourceCapabilities} e {@code resourceReadOnly}.
     * </p>
     */
    @GetMapping("/resources")
    public ResponseEntity<CatalogResponse> getResourceCatalog(
            @RequestParam(name = "group", required = false) String group
    ) {
        String normalizedGroupFilter = StringUtils.hasText(group) ? group.trim() : null;
        RequestMappingHandlerMapping effectiveMapping = effectiveHandlerMapping();
        if (effectiveMapping == null) {
            return ResponseEntity.ok(new CatalogResponse(
                    normalizedGroupFilter != null ? normalizedGroupFilter : "resources",
                    null,
                    List.of(),
                    List.of()
            ));
        }

        ResourceDiscoverySnapshot snapshot = getResourceDiscoverySnapshot(effectiveMapping);
        Map<String, ResourceDiscoveryEntry> resourcesByPath = snapshot.resourcesByPath();
        Map<String, ResourceVisual> groupVisuals = snapshot.groupVisuals();

        List<ResourceDiscoveryEntry> orderedResources = resourcesByPath.values().stream()
                .filter(entry -> matchesResourceGroupFilter(entry, normalizedGroupFilter))
                .sorted(Comparator.comparing(ResourceDiscoveryEntry::resourcePath))
                .toList();

        String tenantId = resourceTenantContextResolver != null
                ? resourceTenantContextResolver.resolveTenant().orElse(null)
                : null;
        Set<String> preloadedRuleSetKeys = preloadRuleSetResourceKeys(tenantId);
        List<EndpointSummary> endpoints = new ArrayList<>();
        List<ResourceManifest> manifests = new ArrayList<>(orderedResources.size());
        for (ResourceDiscoveryEntry entry : orderedResources) {
            ResourceStructuralCapabilities structural = resolveStructuralCapabilities(entry);
            Map<String, Boolean> capabilities = OpenApiCanonicalCapabilityResolver.resolveIndicatorsFromOperations(
                    entry.methodsByPath(),
                    entry.resourcePath(),
                    structural
            );
            Boolean readOnly = !capabilities.isEmpty()
                    ? FilteredSchemaProjection.readOnly(null, capabilities)
                    : null;
            endpoints.addAll(projectLightweightResourceEndpoints(entry, capabilities, readOnly));
            boolean hasRuleSets = resolveHasRuleSets(entry, tenantId, preloadedRuleSetKeys);
            manifests.add(new ResourceManifest(
                    entry.resourceKey(),
                    entry.resourcePath(),
                    entry.groupName(),
                    entry.visual(),
                    entry.groupVisual(),
                    readOnly,
                    capabilities,
                    hasRuleSets,
                    entry.governedByResourceKey()
            ));
        }

        String responseGroup = normalizedGroupFilter != null ? normalizedGroupFilter : "resources";
        ResourceVisual responseVisual = normalizedGroupFilter != null ? groupVisuals.get(normalizedGroupFilter) : null;
        CatalogResponse responseBody = new CatalogResponse(responseGroup, responseVisual, endpoints, manifests);
        if (domainRuleSetCatalogProvider != null || tenantId != null) {
            return ResponseEntity.ok()
                    .cacheControl(org.springframework.http.CacheControl.noCache().cachePrivate())
                    .varyBy("X-Tenant", "X-Tenant-ID", "X-Tenant-Realm", "X-Organization-ID")
                    .body(responseBody);
        }
        return ResponseEntity.ok(responseBody);
    }

    private Set<String> preloadRuleSetResourceKeys(String tenantId) {
        if (domainRuleSetCatalogProvider == null) {
            return null;
        }
        var all = domainRuleSetCatalogProvider.findAllRuleSets(tenantId);
        if (all == null || all.isEmpty()) {
            return null;
        }
        Set<String> keys = new LinkedHashSet<>();
        for (var descriptor : all) {
            if (descriptor != null && StringUtils.hasText(descriptor.resourceKey())) {
                keys.add(descriptor.resourceKey().trim());
            }
        }
        return keys;
    }

    private boolean resolveHasRuleSets(
            ResourceDiscoveryEntry entry,
            String tenantId,
            Set<String> preloadedRuleSetKeys
    ) {
        if (domainRuleSetCatalogProvider == null || entry == null) {
            return false;
        }
        if (preloadedRuleSetKeys != null) {
            if (StringUtils.hasText(entry.resourceKey()) && preloadedRuleSetKeys.contains(entry.resourceKey())) {
                return true;
            }
            return StringUtils.hasText(entry.governedByResourceKey())
                    && preloadedRuleSetKeys.contains(entry.governedByResourceKey());
        }
        if (StringUtils.hasText(entry.resourceKey())) {
            var direct = domainRuleSetCatalogProvider.findRuleSets(entry.resourceKey(), tenantId);
            if (direct != null && !direct.isEmpty()) {
                return true;
            }
        }
        if (StringUtils.hasText(entry.governedByResourceKey())) {
            var governed = domainRuleSetCatalogProvider.findRuleSets(entry.governedByResourceKey(), tenantId);
            return governed != null && !governed.isEmpty();
        }
        return false;
    }

    private RequestMappingHandlerMapping effectiveHandlerMapping() {
        if (handlerMapping != null) {
            return handlerMapping;
        }
        if (handlerMappingResolver != null) {
            return handlerMappingResolver.resolveOptional();
        }
        return fallbackHandlerMappingProvider != null ? fallbackHandlerMappingProvider.getIfAvailable() : null;
    }

    private ResourceDiscoverySnapshot getResourceDiscoverySnapshot(RequestMappingHandlerMapping effectiveMapping) {
        Map<RequestMappingInfo, HandlerMethod> handlerMethods = effectiveMapping.getHandlerMethods();
        int mappingCount = handlerMethods.size();
        Set<String> currentExcluded = excludedPaths;
        ResourceDiscoverySnapshot cached = resourceDiscoverySnapshot;
        if (cached != null
                && cached.handlerMappingRef() == effectiveMapping
                && cached.mappingCount() == mappingCount
                && cached.excludedPathsSnapshot().equals(currentExcluded)) {
            return cached;
        }
        Map<String, ResourceDiscoveryEntry> resourcesByPath = collectResourceDiscoveryEntries(handlerMethods, currentExcluded);
        Map<String, ResourceVisual> groupVisuals = new LinkedHashMap<>();
        for (ResourceDiscoveryEntry entry : resourcesByPath.values()) {
            if (StringUtils.hasText(entry.groupName()) && entry.groupVisual() != null) {
                ResourceVisual current = groupVisuals.get(entry.groupName());
                if (current == null || entry.groupVisual().isMoreCanonicalThan(current)) {
                    groupVisuals.put(entry.groupName(), entry.groupVisual());
                }
            }
        }
        ResourceDiscoverySnapshot built = new ResourceDiscoverySnapshot(
                effectiveMapping,
                mappingCount,
                Set.copyOf(currentExcluded),
                Map.copyOf(resourcesByPath),
                Map.copyOf(groupVisuals)
        );
        resourceDiscoverySnapshot = built;
        return built;
    }

    private Map<String, ResourceDiscoveryEntry> collectResourceDiscoveryEntries(
            Map<RequestMappingInfo, HandlerMethod> handlerMethods,
            Set<String> currentExcluded
    ) {
        Map<String, ResourceDiscoveryEntry> byBasePath = new LinkedHashMap<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> mappingEntry : handlerMethods.entrySet()) {
            HandlerMethod handlerMethod = mappingEntry.getValue();
            if (handlerMethod == null) {
                continue;
            }
            Class<?> controllerClass = ClassUtils.getUserClass(handlerMethod.getBeanType());
            if (AnnotatedElementUtils.hasAnnotation(controllerClass, Hidden.class)
                    || AnnotatedElementUtils.hasAnnotation(handlerMethod.getMethod(), Hidden.class)) {
                continue;
            }
            ApiResource apiResource = org.springframework.core.annotation.AnnotationUtils.findAnnotation(
                    controllerClass,
                    ApiResource.class
            );
            if (apiResource == null) {
                continue;
            }
            String rawBasePath = firstNonBlank(first(apiResource.value()), first(apiResource.path()));
            if (!StringUtils.hasText(rawBasePath)) {
                continue;
            }
            String basePath = normalizePath(rawBasePath);
            if (currentExcluded.contains(basePath)) {
                continue;
            }

            ApiGroup apiGroup = org.springframework.core.annotation.AnnotationUtils.findAnnotation(
                    controllerClass,
                    ApiGroup.class
            );
            ResourceDiscoveryEntry resourceEntry = byBasePath.computeIfAbsent(basePath, ignored -> {
                String resourceKey = blankToNull(apiResource.resourceKey());
                String apiGroupValue = apiGroup != null ? blankToNull(apiGroup.value()) : null;
                String groupName = firstNonBlank(apiGroupValue, domainFromResourceKey(resourceKey));
                ResourceVisual visual = new ResourceVisual(
                        blankToNull(apiResource.title()),
                        blankToNull(apiResource.description()),
                        blankToNull(apiResource.icon()),
                        blankToNull(apiResource.visualTone()),
                        "api-resource"
                );
                Set<String> classTags = extractSwaggerTags(controllerClass);
                if (StringUtils.hasText(groupName)) {
                    classTags.add(groupName);
                }
                return new ResourceDiscoveryEntry(
                        basePath,
                        resourceKey,
                        groupName,
                        visual,
                        groupVisual(apiGroup, apiResource),
                        blankToNull(apiResource.governedByResourceKey()),
                        handlerMethod.getBean(),
                        Set.copyOf(classTags),
                        new LinkedHashMap<>(),
                        new LinkedHashMap<>()
                );
            });

            Set<RequestMethod> requestMethods = mappingEntry.getKey().getMethodsCondition().getMethods();
            Set<String> patterns = mappingEntry.getKey().getPatternValues();
            if (requestMethods.isEmpty() || patterns.isEmpty()) {
                continue;
            }

            Operation operationAnn = AnnotatedElementUtils.findMergedAnnotation(
                    handlerMethod.getMethod(),
                    Operation.class
            );
            String rawSummary = operationAnn != null ? blankToNull(operationAnn.summary()) : null;
            String rawDescription = operationAnn != null ? blankToNull(operationAnn.description()) : null;
            String operationId = operationAnn != null
                    ? firstNonBlank(blankToNull(operationAnn.operationId()), handlerMethod.getMethod().getName())
                    : handlerMethod.getMethod().getName();
            List<String> tags = mergeOperationTags(resourceEntry.classTags(), handlerMethod, operationAnn);

            for (String pattern : patterns) {
                if (!StringUtils.hasText(pattern)) {
                    continue;
                }
                String normalizedEndpointPath = normalizePath(pattern);
                if (currentExcluded.contains(normalizedEndpointPath)) {
                    continue;
                }
                for (RequestMethod requestMethod : requestMethods) {
                    String method = requestMethod.name().toUpperCase(Locale.ROOT);
                    if (!HTTP_METHODS.contains(method)) {
                        continue;
                    }
                    resourceEntry.methodsByPath()
                            .computeIfAbsent(normalizedEndpointPath, ignored -> new LinkedHashSet<>())
                            .add(method);
                    String opKey = method + "::" + normalizedEndpointPath;
                    resourceEntry.operationsByKey().putIfAbsent(
                            opKey,
                            new DiscoveredMvcOperation(
                                    normalizedEndpointPath,
                                    method,
                                    rawSummary,
                                    rawDescription,
                                    operationId,
                                    tags
                            )
                    );
                }
            }
        }
        Map<String, ResourceDiscoveryEntry> frozen = new LinkedHashMap<>(byBasePath.size());
        for (Map.Entry<String, ResourceDiscoveryEntry> entry : byBasePath.entrySet()) {
            ResourceDiscoveryEntry raw = entry.getValue();
            Map<String, Set<String>> frozenMethodsByPath = new LinkedHashMap<>(raw.methodsByPath().size());
            for (Map.Entry<String, Set<String>> mEntry : raw.methodsByPath().entrySet()) {
                frozenMethodsByPath.put(mEntry.getKey(), Set.copyOf(mEntry.getValue()));
            }
            frozen.put(entry.getKey(), new ResourceDiscoveryEntry(
                    raw.resourcePath(),
                    raw.resourceKey(),
                    raw.groupName(),
                    raw.visual(),
                    raw.groupVisual(),
                    raw.governedByResourceKey(),
                    raw.controllerBean(),
                    raw.classTags(),
                    Map.copyOf(frozenMethodsByPath),
                    Map.copyOf(raw.operationsByKey())
            ));
        }
        return frozen;
    }

    private boolean matchesResourceGroupFilter(ResourceDiscoveryEntry entry, String groupFilter) {
        if (!StringUtils.hasText(groupFilter)) {
            return true;
        }
        if (groupFilter.equals(entry.groupName())) {
            return true;
        }
        String derivedDomain = domainFromResourceKey(entry.resourceKey());
        if (groupFilter.equals(derivedDomain)) {
            return true;
        }
        String individualGroup = entry.resourcePath().replaceAll("^/|/$", "").replace("/", "-");
        return groupFilter.equals(individualGroup);
    }

    private ResourceStructuralCapabilities resolveStructuralCapabilities(ResourceDiscoveryEntry entry) {
        if (structuralCapabilityResolver != null) {
            return structuralCapabilityResolver.resolve(entry.resourcePath());
        }
        if (entry.controllerBean() instanceof AbstractResourceQueryController<?, ?, ?> queryController) {
            return queryController.getStructuralCapabilities();
        }
        return ResourceStructuralCapabilities.unsupported();
    }

    private List<EndpointSummary> projectLightweightResourceEndpoints(
            ResourceDiscoveryEntry entry,
            Map<String, Boolean> capabilities,
            Boolean readOnly
    ) {
        List<DiscoveredMvcOperation> selected = new ArrayList<>();
        String basePath = entry.resourcePath();

        for (DiscoveredMvcOperation op : entry.operationsByKey().values()) {
            if (isLightweightDiscoveryOperation(basePath, op.path(), op.method(), capabilities)) {
                selected.add(op);
            }
        }

        if (selected.isEmpty() && !entry.operationsByKey().isEmpty()) {
            selected.add(entry.operationsByKey().values().iterator().next());
        }

        selected.sort(Comparator
                .comparingInt((DiscoveredMvcOperation op) -> lightweightOperationOrder(basePath, op.path(), op.method()))
                .thenComparing(DiscoveredMvcOperation::path)
                .thenComparing(DiscoveredMvcOperation::method));

        boolean hasCapabilitiesEndpoint = selected.stream()
                .anyMatch(op -> "GET".equals(op.method()) && op.path().equals(basePath + "/capabilities"));

        List<EndpointSummary> result = new ArrayList<>(selected.size());
        for (int i = 0; i < selected.size(); i++) {
            DiscoveredMvcOperation op = selected.get(i);
            boolean isPrimaryMetaEndpoint = hasCapabilitiesEndpoint
                    ? ("GET".equals(op.method()) && op.path().equals(basePath + "/capabilities"))
                    : (i == 0);

            String rawSummary = op.rawSummary();
            String rawDescription = op.rawDescription();
            String operationId = op.operationId();
            String resourceLabel = firstNonBlank(
                    entry.visual() != null ? entry.visual().getTitle() : null,
                    inferResourceLabel(op.path())
            );
            String summary = firstNonBlank(rawSummary, rawDescription, buildFallbackSummary(op.method(), op.path(), resourceLabel));
            String description = StringUtils.hasText(rawDescription)
                    ? rawDescription
                    : buildFallbackDescription(summary, op.path(), resourceLabel);

            List<String> tags = op.tags();
            SchemaLinks schemaLinks = buildLightweightSchemaLinks(basePath, op.path(), op.method());

            result.add(new EndpointSummary(
                    op.path(),
                    op.method(),
                    tags,
                    summary,
                    description,
                    operationId,
                    entry.resourceKey(),
                    entry.resourcePath(),
                    entry.groupName(),
                    isPrimaryMetaEndpoint ? entry.visual() : null,
                    isPrimaryMetaEndpoint ? readOnly : null,
                    isPrimaryMetaEndpoint ? capabilities : null,
                    null,
                    null,
                    List.of(),
                    Map.of(),
                    schemaLinks
            ));
        }
        return result;
    }

    private boolean isLightweightDiscoveryOperation(
            String basePath,
            String path,
            String method,
            Map<String, Boolean> capabilities
    ) {
        if (path.equals(basePath + "/capabilities") && "GET".equals(method)) {
            return true;
        }
        if (path.equals(basePath + "/filter") && "POST".equals(method)) {
            return true;
        }
        if ((path.equals(basePath) || path.equals(basePath + "/all")) && "GET".equals(method)) {
            return true;
        }
        if (path.equals(basePath) && "POST".equals(method)) {
            return true;
        }
        if (isDirectSingleItemPath(basePath, path)
                && ("GET".equals(method) || "PUT".equals(method) || "PATCH".equals(method) || "DELETE".equals(method))) {
            return true;
        }
        if (path.equals(basePath + "/export") && "POST".equals(method)) {
            return Boolean.TRUE.equals(capabilities.get("export"));
        }
        if ((path.equals(basePath + "/options/filter") && "POST".equals(method))
                || (path.equals(basePath + "/options/by-ids") && "GET".equals(method))) {
            return Boolean.TRUE.equals(capabilities.get("options"));
        }
        if (path.endsWith("/duplicate-draft") && "POST".equals(method) && path.startsWith(basePath + "/{")) {
            return Boolean.TRUE.equals(capabilities.get("duplicate-draft"));
        }
        if ("POST".equals(method) && path.startsWith(basePath + "/stats/")) {
            String statSuffix = path.substring((basePath + "/stats/").length());
            return switch (statSuffix) {
                case "group-by" -> Boolean.TRUE.equals(capabilities.get("statsGroupBy"));
                case "timeseries" -> Boolean.TRUE.equals(capabilities.get("statsTimeSeries"));
                case "distribution" -> Boolean.TRUE.equals(capabilities.get("statsDistribution"));
                case "comparison" -> Boolean.TRUE.equals(capabilities.get("statsComparison"));
                case "hierarchy" -> Boolean.TRUE.equals(capabilities.get("statsHierarchy"));
                case "flow" -> Boolean.TRUE.equals(capabilities.get("statsFlow"));
                case "inference" -> Boolean.TRUE.equals(capabilities.get("statsInference"));
                case "anomalies" -> Boolean.TRUE.equals(capabilities.get("statsAnomalies"));
                case "simulation" -> Boolean.TRUE.equals(capabilities.get("statsSimulation"));
                case "counterfactual" -> Boolean.TRUE.equals(capabilities.get("statsCounterfactual"));
                default -> false;
            };
        }
        if (path.equals(basePath + "/stats/recipes") && "GET".equals(method)) {
            return hasAnyStatsCapability(capabilities);
        }
        return false;
    }

    private boolean isDirectSingleItemPath(String basePath, String path) {
        String itemPrefix = basePath + "/{";
        if (!path.startsWith(itemPrefix)) {
            return false;
        }
        int end = path.indexOf('}', itemPrefix.length());
        return end >= 0 && end == path.length() - 1;
    }

    private boolean hasAnyStatsCapability(Map<String, Boolean> capabilities) {
        if (capabilities == null || capabilities.isEmpty()) {
            return false;
        }
        return Boolean.TRUE.equals(capabilities.get("statsGroupBy"))
                || Boolean.TRUE.equals(capabilities.get("statsTimeSeries"))
                || Boolean.TRUE.equals(capabilities.get("statsDistribution"))
                || Boolean.TRUE.equals(capabilities.get("statsComparison"))
                || Boolean.TRUE.equals(capabilities.get("statsHierarchy"))
                || Boolean.TRUE.equals(capabilities.get("statsFlow"))
                || Boolean.TRUE.equals(capabilities.get("statsInference"))
                || Boolean.TRUE.equals(capabilities.get("statsAnomalies"))
                || Boolean.TRUE.equals(capabilities.get("statsSimulation"))
                || Boolean.TRUE.equals(capabilities.get("statsCounterfactual"));
    }

    private int lightweightOperationOrder(String basePath, String path, String method) {
        if (path.equals(basePath + "/capabilities") && "GET".equals(method)) return 0;
        if (path.equals(basePath + "/filter") && "POST".equals(method)) return 1;
        if (path.equals(basePath + "/all") && "GET".equals(method)) return 2;
        if (path.equals(basePath) && "GET".equals(method)) return 3;
        if (path.equals(basePath) && "POST".equals(method)) return 4;
        if (isDirectSingleItemPath(basePath, path)) return 5;
        if (path.startsWith(basePath + "/stats/")) return 6;
        if (path.startsWith(basePath + "/options/")) return 7;
        return 8;
    }

    private SchemaLinks buildLightweightSchemaLinks(String basePath, String path, String method) {
        if (schemaReferenceResolver == null) {
            return new SchemaLinks(null, null);
        }
        String lowerMethod = method.toLowerCase(Locale.ROOT);
        boolean includeRequest = ("POST".equals(method) && (path.equals(basePath + "/filter") || path.equals(basePath)))
                || (("PUT".equals(method) || "PATCH".equals(method)) && isDirectSingleItemPath(basePath, path));
        boolean includeResponse = path.equals(basePath + "/filter")
                || path.equals(basePath + "/all")
                || path.equals(basePath)
                || (isDirectSingleItemPath(basePath, path) && !"DELETE".equals(method));
        String requestLink = includeRequest
                ? schemaReferenceResolver.resolve(path, lowerMethod, "request", false, null, null, null, null).url()
                : null;
        String responseLink = includeResponse
                ? schemaReferenceResolver.resolve(path, lowerMethod, "response", false, null, null, null, null).url()
                : null;
        return new SchemaLinks(requestLink, responseLink);
    }

    private Set<String> extractSwaggerTags(Class<?> controllerClass) {
        Set<String> tags = new LinkedHashSet<>();
        Tag single = AnnotatedElementUtils.findMergedAnnotation(controllerClass, Tag.class);
        if (single != null && StringUtils.hasText(single.name())) {
            tags.add(single.name().trim());
        }
        Tags repeatable = AnnotatedElementUtils.findMergedAnnotation(controllerClass, Tags.class);
        if (repeatable != null) {
            for (Tag tag : repeatable.value()) {
                if (tag != null && StringUtils.hasText(tag.name())) {
                    tags.add(tag.name().trim());
                }
            }
        }
        return tags;
    }

    private List<String> mergeOperationTags(Set<String> classTags, HandlerMethod handlerMethod, Operation operationAnn) {
        Set<String> tags = new LinkedHashSet<>(classTags);
        if (operationAnn != null && operationAnn.tags() != null) {
            for (String tag : operationAnn.tags()) {
                if (StringUtils.hasText(tag)) {
                    tags.add(tag.trim());
                }
            }
        }
        Tag methodTag = AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getMethod(), Tag.class);
        if (methodTag != null && StringUtils.hasText(methodTag.name())) {
            tags.add(methodTag.name().trim());
        }
        return List.copyOf(tags);
    }

    private record DiscoveredMvcOperation(
            String path,
            String method,
            String rawSummary,
            String rawDescription,
            String operationId,
            List<String> tags
    ) {}

    private record ResourceDiscoverySnapshot(
            RequestMappingHandlerMapping handlerMappingRef,
            int mappingCount,
            Set<String> excludedPathsSnapshot,
            Map<String, ResourceDiscoveryEntry> resourcesByPath,
            Map<String, ResourceVisual> groupVisuals
    ) {}

    private record ResourceDiscoveryEntry(
            String resourcePath,
            String resourceKey,
            String groupName,
            ResourceVisual visual,
            ResourceVisual groupVisual,
            String governedByResourceKey,
            Object controllerBean,
            Set<String> classTags,
            Map<String, Set<String>> methodsByPath,
            Map<String, DiscoveredMvcOperation> operationsByKey
    ) {}

    private Map<String, Boolean> resolveResourceCapabilities(
            JsonNode doc,
            ResourceMetadata resource,
            Map<String, Map<String, Boolean>> cache
    ) {
        if (resource == null || !StringUtils.hasText(resource.resourcePath()) || canonicalCapabilityResolver == null) {
            return null;
        }
        return cache.computeIfAbsent(
                resource.resourcePath(),
                basePath -> canonicalCapabilityResolver.resolve(doc, basePath)
        );
    }

    private String resolveGroup(String group, String pathFilter) {
        String resolvedGroup;
        if (StringUtils.hasText(group)) {
            resolvedGroup = group.trim();
        } else if (StringUtils.hasText(pathFilter)) {
            resolvedGroup = openApiDocumentService.resolveGroupFromPath(pathFilter);
        } else {
            resolvedGroup = "application";
        }
        boolean applicationAvailable = openApiDocsSupport != null
                ? openApiDocsSupport.isApplicationGroupAvailable()
                : applicationGroupEnabled;
        if ("application".equals(resolvedGroup) && !applicationAvailable) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "OpenAPI group 'application' is disabled (praxis.openapi.application-group.enabled=false); "
                            + "specify an explicit published 'group' or a 'path' mapped to a published group.");
        }
        return resolvedGroup;
    }

    private JsonNode fetchOpenApiDocument(String group) {
        LOGGER.info("Fetching OpenAPI doc for group {}", group);
        return OpenApiDocumentReaders.readOnlyGroupDocument(openApiDocumentService, group, false);
    }

    private List<ResourceMetadata> resourceMetadata() {
        RequestMappingHandlerMapping effectiveMapping = effectiveHandlerMapping();
        if (effectiveMapping == null) {
            return List.of();
        }
        Map<String, ResourceMetadata> byPath = new LinkedHashMap<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : effectiveMapping.getHandlerMethods().entrySet()) {
            Class<?> controllerClass = entry.getValue().getBeanType();
            ApiResource apiResource = org.springframework.core.annotation.AnnotationUtils.findAnnotation(controllerClass, ApiResource.class);
            if (apiResource == null) {
                continue;
            }
            ApiGroup apiGroup = org.springframework.core.annotation.AnnotationUtils.findAnnotation(controllerClass, ApiGroup.class);
            String basePath = firstNonBlank(first(apiResource.value()), first(apiResource.path()));
            if (!StringUtils.hasText(basePath)) {
                continue;
            }
            String normalizedPath = normalizePath(basePath);
            byPath.putIfAbsent(normalizedPath, new ResourceMetadata(
                    normalizedPath,
                    blankToNull(apiResource.resourceKey()),
                    new ResourceVisual(
                            blankToNull(apiResource.title()),
                            blankToNull(apiResource.description()),
                            blankToNull(apiResource.icon()),
                            blankToNull(apiResource.visualTone()),
                            "api-resource"
                    ),
                    groupVisual(apiGroup, apiResource)
            ));
        }
        return new ArrayList<>(byPath.values());
    }

    private ResourceVisual groupVisual(ApiGroup apiGroup, ApiResource apiResource) {
        if (apiGroup != null) {
            ResourceVisual visual = new ResourceVisual(
                    blankToNull(apiGroup.title()),
                    blankToNull(apiGroup.description()),
                    blankToNull(apiGroup.icon()),
                    blankToNull(apiGroup.visualTone()),
                    "api-group"
            );
            if (!visual.isEmpty()) {
                return visual;
            }
        }
        String domainKey = domainFromResourceKey(apiResource.resourceKey());
        if (!StringUtils.hasText(domainKey)) {
            return null;
        }
        return new ResourceVisual(null, null, null, domainKey, "resource-key");
    }

    private Map<String, ResourceVisual> groupVisuals(List<ResourceMetadata> metadata) {
        Map<String, ResourceVisual> visuals = new LinkedHashMap<>();
        for (ResourceMetadata resource : metadata) {
            String group = domainFromResourceKey(resource.resourceKey());
            if (StringUtils.hasText(group)) {
                ResourceVisual current = visuals.get(group);
                if (current == null || resource.groupVisual().isMoreCanonicalThan(current)) {
                    visuals.put(group, resource.groupVisual());
                }
            }
        }
        return visuals;
    }

    private String domainFromResourceKey(String resourceKey) {
        if (!StringUtils.hasText(resourceKey)) {
            return null;
        }
        int idx = resourceKey.indexOf('.');
        return idx > 0 ? resourceKey.substring(0, idx) : null;
    }

    private ResourceMetadata resolveResourceMetadata(List<ResourceMetadata> metadata, String path) {
        String normalizedPath = normalizePath(path);
        ResourceMetadata best = null;
        for (ResourceMetadata candidate : metadata) {
            if (normalizedPath.equals(candidate.resourcePath())
                    || normalizedPath.startsWith(candidate.resourcePath() + "/")) {
                if (best == null || candidate.resourcePath().length() > best.resourcePath().length()) {
                    best = candidate;
                }
            }
        }
        return best;
    }

    private String first(String[] values) {
        return values != null && values.length > 0 ? values[0] : null;
    }

    private String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private List<String> toStringList(JsonNode node) {
        List<String> result = new ArrayList<>();
        if (node != null && node.isArray()) {
            node.forEach(n -> result.add(n.asText()));
        }
        return result;
    }

    private Map<String, Map<String, Object>> extractOperationExamples(JsonNode operationNode) {
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();

        Map<String, Object> requestExamples = extractExamplesFromContentNode(
                openApiDocsSupport.selectPreferredContentNode(operationNode.path("requestBody").path("content"))
        );
        if (!requestExamples.isEmpty()) {
            result.put("request", requestExamples);
        }

        JsonNode responses = operationNode.path("responses");
        JsonNode responseContent = responses.path("200").path("content");
        if (responseContent.isMissingNode()) {
            responseContent = responses.path("201").path("content");
        }
        Map<String, Object> responseExamples = extractExamplesFromContentNode(
                openApiDocsSupport.selectPreferredContentNode(responseContent)
        );
        if (!responseExamples.isEmpty()) {
            result.put("response", responseExamples);
        }

        return result;
    }

    private Map<String, Object> extractExamplesFromContentNode(JsonNode contentNode) {
        Map<String, Object> examples = new LinkedHashMap<>();
        if (contentNode == null || contentNode.isMissingNode()) {
            return examples;
        }

        JsonNode examplesNode = contentNode.path("examples");
        if (!examplesNode.isMissingNode() && examplesNode.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = examplesNode.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                JsonNode exampleNode = entry.getValue();
                Map<String, Object> exampleMeta = new LinkedHashMap<>();
                if (exampleNode.has("summary")) {
                    exampleMeta.put("summary", exampleNode.path("summary").asText());
                }
                if (exampleNode.has("description")) {
                    exampleMeta.put("description", exampleNode.path("description").asText());
                }
                if (exampleNode.has("value")) {
                    exampleMeta.put("value", objectMapper.convertValue(exampleNode.path("value"), Object.class));
                }
                if (exampleNode.has("externalValue")) {
                    exampleMeta.put("externalValue", exampleNode.path("externalValue").asText());
                }
                if (!exampleMeta.isEmpty()) {
                    examples.put(entry.getKey(), exampleMeta);
                }
            }
        }

        JsonNode singleExampleNode = contentNode.path("example");
        if (!singleExampleNode.isMissingNode()) {
            Map<String, Object> defaultExample = new LinkedHashMap<>();
            defaultExample.put("value", objectMapper.convertValue(singleExampleNode, Object.class));
            examples.putIfAbsent("default", defaultExample);
        }

        return examples;
    }

    private SchemaLinks buildSchemaLinks(String path, String operation, SchemaRef requestSchema, SchemaRef responseSchema) {
        var operationRef = canonicalOperationResolver.resolve(path, operation);
        String requestLink = requestSchema != null
                ? schemaReferenceResolver.requestSchema(operationRef).url()
                : null;
        String responseLink = responseSchema != null
                ? schemaReferenceResolver.responseSchema(operationRef).url()
                : null;
        return new SchemaLinks(
                requestLink,
                responseLink
        );
    }

    private String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (StringUtils.hasText(value)) {
                return value;
            }
        }
        return null;
    }

    private String inferResourceLabel(String path) {
        if (!StringUtils.hasText(path)) {
            return "recurso";
        }
        String trimmed = normalizePath(path);
        String[] parts = trimmed.split("/");
        for (int i = parts.length - 1; i >= 0; i--) {
            String part = parts[i];
            if (!StringUtils.hasText(part)) {
                continue;
            }
            if (part.startsWith("{") && part.endsWith("}")) {
                continue;
            }
            String cleaned = part.replace('-', ' ').replace('_', ' ').trim();
            if (!StringUtils.hasText(cleaned)) {
                continue;
            }
            return cleaned.substring(0, 1).toUpperCase(Locale.ROOT) + cleaned.substring(1);
        }
        return "recurso";
    }

    private String normalizePath(String path) {
        if (!StringUtils.hasText(path)) {
            return "";
        }
        String trimmed = path.trim();
        if (trimmed.length() > 1 && trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private String buildFallbackSummary(String method, String path, String resourceLabel) {
        String action = resolveActionVerb(method, path);
        return action + " " + resourceLabel;
    }

    private String buildFallbackDescription(String summary, String path, String resourceLabel) {
        if (StringUtils.hasText(summary)) {
            return "Endpoint para " + summary.toLowerCase(Locale.ROOT);
        }
        return "Endpoint do recurso " + resourceLabel.toLowerCase(Locale.ROOT);
    }

    private String resolveActionVerb(String method, String path) {
        String normalizedMethod = method != null ? method.toUpperCase(Locale.ROOT) : "GET";
        String normalizedPath = path != null ? path.toLowerCase(Locale.ROOT) : "";
        if (normalizedPath.endsWith("/options/filter")) {
            return "Listar opcoes de";
        }
        if (normalizedPath.endsWith("/filter")) {
            return "Filtrar";
        }
        boolean isItemPath = normalizedPath.contains("/{");
        return switch (normalizedMethod) {
            case "POST" -> isItemPath ? "Criar" : "Criar";
            case "PUT", "PATCH" -> "Atualizar";
            case "DELETE" -> "Remover";
            default -> isItemPath ? "Detalhar" : "Listar";
        };
    }

    private boolean hasExactNormalizedPath(JsonNode pathsNode, String normalizedPathFilter) {
        Iterator<String> names = pathsNode.fieldNames();
        while (names.hasNext()) {
            if (normalizedPathFilter.equals(normalizePath(names.next()))) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesPathFilter(String normalizedPath, String normalizedPathFilter, boolean hasExactPathMatch) {
        if (normalizedPath.equals(normalizedPathFilter)) {
            return true;
        }
        return !hasExactPathMatch && normalizedPath.startsWith(normalizedPathFilter + "/");
    }

    private SchemaRef extractRequestSchema(JsonNode op, JsonNode components, FilteredSchemaProjection schemaProjection) {
        JsonNode schema = openApiDocsSupport.selectPreferredContentNode(
                op.path("requestBody").path("content")
        ).path("schema");
        if (schema.isMissingNode()) return null;
        if (schema.has("$ref")) {
            String name = extractRefName(schema.path("$ref").asText());
            JsonNode refSchema = name != null ? components.path(name) : null;
            JsonNode unwrappedFilter = schemaProjection != null && refSchema != null && !refSchema.isMissingNode()
                    ? schemaProjection.tryExtractFilterSchemaFromInline(refSchema, components)
                    : null;
            JsonNode targetSchema = unwrappedFilter != null ? unwrappedFilter : refSchema;
            return new SchemaRef(
                    name,
                    null,
                    openApiDocsSupport.inferMediaType(op.path("requestBody").path("content")),
                    extractFields(targetSchema, components),
                    extractRelations(targetSchema, components)
            );
        }
        JsonNode unwrappedFilter = schemaProjection != null
                ? schemaProjection.tryExtractFilterSchemaFromInline(schema, components)
                : null;
        JsonNode targetSchema = unwrappedFilter != null ? unwrappedFilter : schema;
        return new SchemaRef(null, schema, openApiDocsSupport.inferMediaType(op.path("requestBody").path("content")), extractFields(targetSchema, components), extractRelations(targetSchema, components));
    }

    private SchemaRef extractResponseSchema(JsonNode op, JsonNode components, JsonNode doc, String method, String path, FilteredSchemaProjection schemaProjection) {
        JsonNode responses = op.path("responses");
        if (responses.isMissingNode()) return null;
        String projectedSchemaName = doc != null && schemaProjection != null
                ? schemaProjection.findResponseSchema(op, doc, method, path)
                : null;
        String[] preferred = {"200", "201", "default"};
        for (String code : preferred) {
            JsonNode r = responses.path(code);
            if (!r.isMissingNode()) {
                JsonNode content = r.path("content");
                JsonNode schema = openApiDocsSupport.selectPreferredContentNode(content).path("schema");
                if (schema.isMissingNode()) continue;
                if (schema.has("$ref")) {
                    String name = extractRefName(schema.path("$ref").asText());
                    String effectiveName = StringUtils.hasText(projectedSchemaName) ? projectedSchemaName : name;
                    return new SchemaRef(name, null, openApiDocsSupport.inferMediaType(content), extractFieldsFromRef(effectiveName, components), extractRelationsFromRef(effectiveName, components));
                }
                JsonNode targetSchema = StringUtils.hasText(projectedSchemaName) && !components.path(projectedSchemaName).isMissingNode()
                        ? components.path(projectedSchemaName)
                        : schema;
                return new SchemaRef(null, schema, openApiDocsSupport.inferMediaType(content), extractFields(targetSchema, components), extractRelations(targetSchema, components));
            }
        }
        Iterator<Map.Entry<String, JsonNode>> it = responses.fields();
        while (it.hasNext()) {
            JsonNode r = it.next().getValue();
            JsonNode content = r.path("content");
            JsonNode schema = openApiDocsSupport.selectPreferredContentNode(content).path("schema");
            if (schema.isMissingNode()) continue;
            if (schema.has("$ref")) {
                String name = extractRefName(schema.path("$ref").asText());
                String effectiveName = StringUtils.hasText(projectedSchemaName) ? projectedSchemaName : name;
                return new SchemaRef(name, null, openApiDocsSupport.inferMediaType(content), extractFieldsFromRef(effectiveName, components), extractRelationsFromRef(effectiveName, components));
            }
            JsonNode targetSchema = StringUtils.hasText(projectedSchemaName) && !components.path(projectedSchemaName).isMissingNode()
                    ? components.path(projectedSchemaName)
                    : schema;
            return new SchemaRef(null, schema, openApiDocsSupport.inferMediaType(content), extractFields(targetSchema, components), extractRelations(targetSchema, components));
        }
        return null;
    }

    private List<FieldSummary> extractFieldsFromRef(String name, JsonNode components) {
        if (name == null) return List.of();
        JsonNode schema = components.path(name);
        if (schema.isMissingNode()) return List.of();
        return extractFields(schema, components);
    }

    private List<RelationSummary> extractRelationsFromRef(String name, JsonNode components) {
        if (name == null) return List.of();
        JsonNode schema = components.path(name);
        if (schema.isMissingNode()) return List.of();
        return extractRelations(schema, components);
    }

    private List<FieldSummary> extractFields(JsonNode schema, JsonNode components) {
        Map<String, FieldSummary> fieldsByName = new LinkedHashMap<>();
        collectFields(schema, components, new java.util.LinkedHashSet<>(), fieldsByName);
        return new ArrayList<>(fieldsByName.values());
    }

    private void collectFields(
            JsonNode schema,
            JsonNode components,
            Set<String> visitedRefs,
            Map<String, FieldSummary> out
    ) {
        if (schema == null || schema.isMissingNode() || schema.isNull()) {
            return;
        }
        if (schema.has("$ref")) {
            String refName = extractRefName(schema.path("$ref").asText());
            if (StringUtils.hasText(refName) && visitedRefs.add(refName) && components != null) {
                collectFields(components.path(refName), components, visitedRefs, out);
            }
            return;
        }
        if ("array".equals(schema.path("type").asText()) && schema.has("items")) {
            collectFields(schema.path("items"), components, visitedRefs, out);
            return;
        }
        JsonNode allOf = schema.path("allOf");
        if (allOf.isArray()) {
            for (JsonNode child : allOf) {
                collectFields(child, components, visitedRefs, out);
            }
        }
        if (!schema.has("properties")) {
            return;
        }
        JsonNode props = schema.path("properties");
        Set<String> requiredNames = extractRequiredFieldNames(schema.path("required"));
        Iterator<Map.Entry<String, JsonNode>> it = props.fields();
        while (it.hasNext()) {
            Map.Entry<String, JsonNode> entry = it.next();
            String name = entry.getKey();
            JsonNode prop = entry.getValue();
            boolean isRequired = requiredNames.contains(name);
            out.put(name, new FieldSummary(
                    name,
                    prop.path("type").asText(null),
                    prop.path("format").asText(null),
                    isRequired,
                    prop.path("description").asText(null),
                    extractEnum(prop),
                    extractNumberConstraint(prop, "minimum"),
                    extractNumberConstraint(prop, "maximum"),
                    extractStringConstraint(prop, "minLength"),
                    extractStringConstraint(prop, "maxLength"),
                    prop.path("pattern").asText(null)
            ));
        }
    }

    private Set<String> extractRequiredFieldNames(JsonNode requiredNode) {
        if (requiredNode == null || !requiredNode.isArray() || requiredNode.isEmpty()) {
            return Set.of();
        }
        Set<String> names = new java.util.LinkedHashSet<>();
        for (JsonNode item : requiredNode) {
            String text = item.asText(null);
            if (StringUtils.hasText(text)) {
                names.add(text);
            }
        }
        return names;
    }

    private List<RelationSummary> extractRelations(JsonNode schema, JsonNode components) {
        Map<String, RelationSummary> relationsByField = new LinkedHashMap<>();
        collectRelations(schema, components, new java.util.LinkedHashSet<>(), relationsByField);
        return new ArrayList<>(relationsByField.values());
    }

    private void collectRelations(
            JsonNode schema,
            JsonNode components,
            Set<String> visitedRefs,
            Map<String, RelationSummary> out
    ) {
        if (schema == null || schema.isMissingNode() || schema.isNull()) {
            return;
        }
        if (schema.has("$ref")) {
            String refName = extractRefName(schema.path("$ref").asText());
            if (StringUtils.hasText(refName) && visitedRefs.add(refName) && components != null) {
                collectRelations(components.path(refName), components, visitedRefs, out);
            }
            return;
        }
        if ("array".equals(schema.path("type").asText()) && schema.has("items")) {
            collectRelations(schema.path("items"), components, visitedRefs, out);
            return;
        }
        JsonNode allOf = schema.path("allOf");
        if (allOf.isArray()) {
            for (JsonNode child : allOf) {
                collectRelations(child, components, visitedRefs, out);
            }
        }
        if (!schema.has("properties")) {
            return;
        }
        JsonNode props = schema.path("properties");
        Iterator<Map.Entry<String, JsonNode>> it = props.fields();
        while (it.hasNext()) {
            Map.Entry<String, JsonNode> entry = it.next();
            String name = entry.getKey();
            JsonNode prop = entry.getValue();
            RelationSummary rel = buildRelation(name, prop, components);
            if (rel != null) {
                out.put(name, rel);
            }
        }
    }

    private RelationSummary buildRelation(String fieldName, JsonNode prop, JsonNode components) {
        if (prop == null) return null;
        String type = prop.path("type").asText(null);
        boolean isArray = "array".equals(type);
        JsonNode targetNode = isArray ? prop.path("items") : prop;

        // Caso 0: x-ui.resource com schemaId/targetSchema
        JsonNode xui = prop.path("x-ui").path("resource");
        if (xui != null && !xui.isMissingNode()) {
            String target = cleanSchemaName(xui.path("schemaId").asText(null));
            if (target == null) {
                target = cleanSchemaName(xui.path("targetSchema").asText(null));
            }
            if (target != null) {
                return new RelationSummary(fieldName, target, isArray ? "one-to-many" : "many-to-one");
            }
        }

        // Caso 1: referencia explicita
        if (targetNode != null && targetNode.has("$ref")) {
            String target = extractRefName(targetNode.path("$ref").asText());
            return new RelationSummary(fieldName, target, isArray ? "one-to-many" : "many-to-one");
        }

        // Caso 2: heuristica *_id ou *_ref com tipo string/integer -> assume FK
        if (fieldName != null && (fieldName.endsWith("_id") || fieldName.endsWith("Id") || fieldName.endsWith("_ref") || fieldName.endsWith("Ref"))) {
            String target = guessTargetFromField(fieldName);
            String cardinality = isArray ? "one-to-many" : "many-to-one";
            return new RelationSummary(fieldName, target, cardinality);
        }

        return null;
    }

    private String guessTargetFromField(String fieldName) {
        String cleaned = fieldName;
        if (cleaned.endsWith("_id")) cleaned = cleaned.substring(0, cleaned.length() - 3);
        if (cleaned.endsWith("_ref")) cleaned = cleaned.substring(0, cleaned.length() - 4);
        if (cleaned.endsWith("Id")) cleaned = cleaned.substring(0, cleaned.length() - 2);
        if (cleaned.endsWith("Ref")) cleaned = cleaned.substring(0, cleaned.length() - 3);
        // normalize camel/snake to schema-like name
        if (cleaned.contains("_")) {
            String[] parts = cleaned.split("_");
            StringBuilder sb = new StringBuilder();
            for (String p : parts) {
                if (p.isEmpty()) continue;
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
            cleaned = sb.toString();
        } else if (!cleaned.isEmpty()) {
            cleaned = Character.toUpperCase(cleaned.charAt(0)) + cleaned.substring(1);
        }
        return cleaned;
    }

    private String cleanSchemaName(String raw) {
        if (raw == null || raw.isBlank()) return null;
        // se for path ou id composto, pegar ultima parte apos "/" ou "."
        String cleaned = raw;
        if (cleaned.contains("/")) {
            cleaned = cleaned.substring(cleaned.lastIndexOf('/') + 1);
        }
        if (cleaned.contains(".")) {
            cleaned = cleaned.substring(cleaned.lastIndexOf('.') + 1);
        }
        if (!cleaned.isEmpty()) {
            cleaned = Character.toUpperCase(cleaned.charAt(0)) + cleaned.substring(1);
        }
        return cleaned;
    }

    private List<String> extractEnum(JsonNode prop) {
        if (prop == null || !prop.has("enum")) return List.of();
        List<String> values = new ArrayList<>();
        prop.path("enum").forEach(v -> values.add(v.asText()));
        return values;
    }

    private Integer extractNumberConstraint(JsonNode prop, String key) {
        if (prop == null || !prop.has(key)) return null;
        try {
            return prop.path(key).isNumber() ? prop.path(key).asInt() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private Integer extractStringConstraint(JsonNode prop, String key) {
        if (prop == null || !prop.has(key)) return null;
        try {
            return prop.path(key).isNumber() ? prop.path(key).asInt() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private List<ParameterSummary> extractParameters(JsonNode op) {
        List<ParameterSummary> params = new ArrayList<>();
        JsonNode array = op.path("parameters");
        if (array.isArray()) {
            for (JsonNode p : array) {
                params.add(new ParameterSummary(
                        p.path("name").asText(null),
                        p.path("in").asText(null),
                        p.path("required").asBoolean(false),
                        p.path("schema").path("type").asText(null)
                ));
            }
        }
        return params;
    }

    private String extractRefName(String ref) {
        if (ref == null) return null;
        int idx = ref.lastIndexOf('/');
        return idx >= 0 ? ref.substring(idx + 1) : ref;
    }

    public static class CatalogResponse {
        private final String group;
        private final ResourceVisual groupVisual;
        private final List<EndpointSummary> endpoints;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private final List<ResourceManifest> resources;

        public CatalogResponse(String group, ResourceVisual groupVisual, List<EndpointSummary> endpoints) {
            this(group, groupVisual, endpoints, null);
        }

        public CatalogResponse(
                String group,
                ResourceVisual groupVisual,
                List<EndpointSummary> endpoints,
                List<ResourceManifest> resources
        ) {
            this.group = group;
            this.groupVisual = groupVisual;
            this.endpoints = endpoints;
            this.resources = resources != null ? List.copyOf(resources) : null;
        }

        public String getGroup() {
            return group;
        }

        public ResourceVisual getGroupVisual() {
            return groupVisual != null && groupVisual.isEmpty() ? null : groupVisual;
        }

        public List<EndpointSummary> getEndpoints() {
            return endpoints;
        }

        public List<ResourceManifest> getResources() {
            return resources;
        }
    }

    /**
     * Manifesto compacto por recurso publicado aditivamente em {@code GET /schemas/catalog/resources}.
     */
    public static class ResourceManifest {
        private final String resourceKey;
        private final String resourcePath;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private final String resourceGroup;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private final ResourceVisual visual;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private final ResourceVisual groupVisual;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private final Boolean readOnly;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private final Map<String, Boolean> capabilities;
        private final boolean hasRuleSets;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private final String governedByResourceKey;

        public ResourceManifest(
                String resourceKey,
                String resourcePath,
                String resourceGroup,
                ResourceVisual visual,
                ResourceVisual groupVisual,
                Boolean readOnly,
                Map<String, Boolean> capabilities,
                boolean hasRuleSets,
                String governedByResourceKey
        ) {
            this.resourceKey = resourceKey;
            this.resourcePath = resourcePath;
            this.resourceGroup = resourceGroup;
            this.visual = visual;
            this.groupVisual = groupVisual;
            this.readOnly = readOnly;
            this.capabilities = capabilities != null && !capabilities.isEmpty()
                    ? Map.copyOf(capabilities)
                    : null;
            this.hasRuleSets = hasRuleSets;
            this.governedByResourceKey = governedByResourceKey;
        }

        public String getResourceKey() {
            return resourceKey;
        }

        public String getResourcePath() {
            return resourcePath;
        }

        public String getResourceGroup() {
            return resourceGroup;
        }

        public ResourceVisual getVisual() {
            return visual != null && visual.isEmpty() ? null : visual;
        }

        public ResourceVisual getGroupVisual() {
            return groupVisual != null && groupVisual.isEmpty() ? null : groupVisual;
        }

        public Boolean getReadOnly() {
            return readOnly;
        }

        public Map<String, Boolean> getCapabilities() {
            return capabilities;
        }

        @com.fasterxml.jackson.annotation.JsonProperty("hasRuleSets")
        public boolean isHasRuleSets() {
            return hasRuleSets;
        }

        public String getGovernedByResourceKey() {
            return governedByResourceKey;
        }
    }

    public static class EndpointSummary {
        private final String path;
        private final String method;
        private final List<String> tags;
        private final String summary;
        private final String description;
        private final String operationId;
        private final String resourceKey;
        private final String resourcePath;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private final String resourceGroup;
        private final ResourceVisual resourceVisual;
        private final Boolean resourceReadOnly;
        private final Map<String, Boolean> resourceCapabilities;
        private final SchemaRef requestSchema;
        private final SchemaRef responseSchema;
        private final List<ParameterSummary> parameters;
        private final Map<String, Map<String, Object>> operationExamples;
        private final SchemaLinks schemaLinks;

        public EndpointSummary(String path, String method, List<String> tags, String summary, String description,
                               String operationId, String resourceKey, ResourceVisual resourceVisual,
                               SchemaRef requestSchema, SchemaRef responseSchema,
                               List<ParameterSummary> parameters,
                               Map<String, Map<String, Object>> operationExamples,
                               SchemaLinks schemaLinks) {
            this(path, method, tags, summary, description, operationId, resourceKey, null, null, resourceVisual,
                    null, null, requestSchema, responseSchema, parameters, operationExamples, schemaLinks);
        }

        public EndpointSummary(String path, String method, List<String> tags, String summary, String description,
                               String operationId, String resourceKey, String resourcePath,
                               ResourceVisual resourceVisual, Boolean resourceReadOnly,
                               Map<String, Boolean> resourceCapabilities,
                               SchemaRef requestSchema, SchemaRef responseSchema,
                               List<ParameterSummary> parameters,
                               Map<String, Map<String, Object>> operationExamples,
                               SchemaLinks schemaLinks) {
            this(path, method, tags, summary, description, operationId, resourceKey, resourcePath, null, resourceVisual,
                    resourceReadOnly, resourceCapabilities, requestSchema, responseSchema, parameters,
                    operationExamples, schemaLinks);
        }

        public EndpointSummary(String path, String method, List<String> tags, String summary, String description,
                               String operationId, String resourceKey, String resourcePath,
                               String resourceGroup,
                               ResourceVisual resourceVisual, Boolean resourceReadOnly,
                               Map<String, Boolean> resourceCapabilities,
                               SchemaRef requestSchema, SchemaRef responseSchema,
                               List<ParameterSummary> parameters,
                               Map<String, Map<String, Object>> operationExamples,
                               SchemaLinks schemaLinks) {
            this.path = path;
            this.method = method;
            this.tags = tags;
            this.summary = summary;
            this.description = description;
            this.operationId = operationId;
            this.resourceKey = resourceKey;
            this.resourcePath = resourcePath;
            this.resourceGroup = resourceGroup;
            this.resourceVisual = resourceVisual;
            this.resourceReadOnly = resourceReadOnly;
            this.resourceCapabilities = resourceCapabilities != null && !resourceCapabilities.isEmpty()
                    ? Map.copyOf(resourceCapabilities)
                    : null;
            this.requestSchema = requestSchema;
            this.responseSchema = responseSchema;
            this.parameters = parameters;
            this.operationExamples = operationExamples;
            this.schemaLinks = schemaLinks;
        }

        public String getPath() {
            return path;
        }

        public String getMethod() {
            return method;
        }

        public List<String> getTags() {
            return tags;
        }

        public String getSummary() {
            return summary;
        }

        public String getDescription() {
            return description;
        }

        public String getOperationId() {
            return operationId;
        }

        public String getResourceKey() {
            return resourceKey;
        }

        public String getResourcePath() {
            return resourcePath;
        }

        public String getResourceGroup() {
            return resourceGroup;
        }

        public ResourceVisual getResourceVisual() {
            return resourceVisual != null && resourceVisual.isEmpty() ? null : resourceVisual;
        }

        public Boolean getResourceReadOnly() {
            return resourceReadOnly;
        }

        public Map<String, Boolean> getResourceCapabilities() {
            return resourceCapabilities;
        }

        public SchemaRef getRequestSchema() {
            return requestSchema;
        }

        public SchemaRef getResponseSchema() {
            return responseSchema;
        }

        public List<ParameterSummary> getParameters() {
            return parameters;
        }

        public Map<String, Map<String, Object>> getOperationExamples() {
            return operationExamples;
        }

        public SchemaLinks getSchemaLinks() {
            return schemaLinks;
        }
    }

    private record ResourceMetadata(String resourcePath, String resourceKey, ResourceVisual visual,
                                    ResourceVisual groupVisual) {
    }

    public static class ResourceVisual {
        private final String title;
        private final String description;
        private final String icon;
        private final String tone;
        private final String source;

        public ResourceVisual(String title, String description, String icon, String tone, String source) {
            this.title = title;
            this.description = description;
            this.icon = icon;
            this.tone = tone;
            this.source = source;
        }

        public String getTitle() {
            return title;
        }

        public String getDescription() {
            return description;
        }

        public String getIcon() {
            return icon;
        }

        public String getTone() {
            return tone;
        }

        public String getSource() {
            return source;
        }

        private boolean isEmpty() {
            return !StringUtils.hasText(title)
                    && !StringUtils.hasText(description)
                    && !StringUtils.hasText(icon)
                    && !StringUtils.hasText(tone);
        }

        private boolean isMoreCanonicalThan(ResourceVisual other) {
            if (other == null) {
                return true;
            }
            if ("api-group".equals(source) && !"api-group".equals(other.source)) {
                return true;
            }
            if ("api-resource".equals(source) && "resource-key".equals(other.source)) {
                return true;
            }
            return !other.hasHumanMetadata() && hasHumanMetadata();
        }

        private boolean hasHumanMetadata() {
            return StringUtils.hasText(title)
                    || StringUtils.hasText(description)
                    || StringUtils.hasText(icon);
        }
    }

    public static class SchemaLinks {
        private final String request;
        private final String response;

        public SchemaLinks(String request, String response) {
            this.request = request;
            this.response = response;
        }

        public String getRequest() {
            return request;
        }

        public String getResponse() {
            return response;
        }
    }

    public static class SchemaRef {
        private final String name;
        private final JsonNode inlineSchema;
        private final String mediaType;
        private final List<FieldSummary> fields;
        private final List<RelationSummary> relations;

        public SchemaRef(String name, JsonNode inlineSchema, String mediaType, List<FieldSummary> fields,
                         List<RelationSummary> relations) {
            this.name = name;
            this.inlineSchema = inlineSchema;
            this.mediaType = mediaType;
            this.fields = fields;
            this.relations = relations;
        }

        public String getName() {
            return name;
        }

        public JsonNode getInlineSchema() {
            return inlineSchema;
        }

        public String getMediaType() {
            return mediaType;
        }

        public List<FieldSummary> getFields() {
            return fields;
        }

        public List<RelationSummary> getRelations() {
            return relations;
        }
    }

    public static class ParameterSummary {
        private final String name;
        private final String in;
        private final boolean required;
        private final String type;

        public ParameterSummary(String name, String in, boolean required, String type) {
            this.name = name;
            this.in = in;
            this.required = required;
            this.type = type;
        }

        public String getName() {
            return name;
        }

        public String getIn() {
            return in;
        }

        public boolean isRequired() {
            return required;
        }

        public String getType() {
            return type;
        }
    }

    public static class FieldSummary {
        private final String name;
        private final String type;
        private final String format;
        private final boolean required;
        private final String description;
        private final List<String> enumValues;
        private final Integer minimum;
        private final Integer maximum;
        private final Integer minLength;
        private final Integer maxLength;
        private final String pattern;

        public FieldSummary(String name, String type, String format, boolean required, String description,
                            List<String> enumValues, Integer minimum, Integer maximum,
                            Integer minLength, Integer maxLength, String pattern) {
            this.name = name;
            this.type = type;
            this.format = format;
            this.required = required;
            this.description = description;
            this.enumValues = enumValues;
            this.minimum = minimum;
            this.maximum = maximum;
            this.minLength = minLength;
            this.maxLength = maxLength;
            this.pattern = pattern;
        }

        public String getName() {
            return name;
        }

        public String getType() {
            return type;
        }

        public String getFormat() {
            return format;
        }

        public boolean isRequired() {
            return required;
        }

        public String getDescription() {
            return description;
        }

        public List<String> getEnumValues() {
            return enumValues;
        }

        public Integer getMinimum() {
            return minimum;
        }

        public Integer getMaximum() {
            return maximum;
        }

        public Integer getMinLength() {
            return minLength;
        }

        public Integer getMaxLength() {
            return maxLength;
        }

        public String getPattern() {
            return pattern;
        }
    }

    public static class RelationSummary {
        private final String field;
        private final String targetSchema;
        private final String cardinality;

        public RelationSummary(String field, String targetSchema, String cardinality) {
            this.field = field;
            this.targetSchema = targetSchema;
            this.cardinality = cardinality;
        }

        public String getField() {
            return field;
        }

        public String getTargetSchema() {
            return targetSchema;
        }

        public String getCardinality() {
            return cardinality;
        }
    }
}
