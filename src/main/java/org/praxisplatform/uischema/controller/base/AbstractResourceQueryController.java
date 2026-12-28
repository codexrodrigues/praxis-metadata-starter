package org.praxisplatform.uischema.controller.base;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.annotation.PostConstruct;
import org.praxisplatform.uischema.analytics.ResolvedVerifiedAnalyticalRecipe;
import org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeAuthorizationFilter;
import org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeDescriptor;
import org.praxisplatform.uischema.analytics.VerifiedAnalyticalRecipeResolver;
import org.praxisplatform.uischema.annotation.AnalyticsOperation;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainLineage;
import org.praxisplatform.uischema.annotation.VerifiedAnalyticalRecipe;
import org.praxisplatform.uischema.annotation.VerifiedAnalyticalRecipes;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.schema.DomainLineageResolver;
import org.praxisplatform.uischema.schema.DomainSchemaGovernance;
import org.praxisplatform.uischema.capability.AvailabilityDecision;
import org.praxisplatform.uischema.capability.CapabilityService;
import org.praxisplatform.uischema.concurrency.PraxisConcurrencyProperties;
import org.praxisplatform.uischema.concurrency.ResourceVersionEtagService;
import org.praxisplatform.uischema.concurrency.ResourceRepresentationResult;
import org.praxisplatform.uischema.concurrency.ResourceVersionPreconditionException;
import org.praxisplatform.uischema.concurrency.ResourceVersionPreconditions;
import org.praxisplatform.uischema.concurrency.ResourceVersionUpdatePrecondition;
import org.praxisplatform.uischema.concurrency.ResourceVersionScope;
import org.praxisplatform.uischema.concurrency.ResourceVersionScopeProvider;
import org.praxisplatform.uischema.capability.CapabilitySnapshot;
import org.praxisplatform.uischema.capability.ResourceStructuralCapabilities;
import org.praxisplatform.uischema.capability.ResourceOperationAvailabilityContext;
import org.praxisplatform.uischema.command.GovernedResourceCommandExecutor;
import org.praxisplatform.uischema.command.ResourceCommandIdempotencyStore;
import org.praxisplatform.uischema.command.ResourceCommandFingerprint;
import org.praxisplatform.uischema.command.ResourceCommandExecutionResult;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.BiConsumer;
import org.praxisplatform.uischema.command.ResourceCommandEvidenceSanitizer;
import org.praxisplatform.uischema.command.ResourceCommandExecutionProvider;
import org.praxisplatform.uischema.command.ResourceCommandExecutionRequest;
import org.praxisplatform.uischema.command.ResourceCommandHttpResponseAdapter;
import org.praxisplatform.uischema.command.ResourceCommandResponsePolicy;
import org.praxisplatform.uischema.command.ResourceCommandScope;
import org.praxisplatform.uischema.dto.CursorPage;
import org.praxisplatform.uischema.dto.LocateResponse;
import org.praxisplatform.uischema.dto.OptionDTO;
import org.praxisplatform.uischema.exporting.CollectionExportRequest;
import org.praxisplatform.uischema.exporting.CollectionExportResult;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.options.EntityLookupDescriptor;
import org.praxisplatform.uischema.options.LookupFilterRequest;
import org.praxisplatform.uischema.options.OptionSourceByIdsRequest;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.OptionSourceExecutionMode;
import org.praxisplatform.uischema.options.OptionSourceFilterRequest;
import org.praxisplatform.uischema.options.UnknownOptionSourceException;
import org.praxisplatform.uischema.rest.response.RestApiResource;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import org.praxisplatform.uischema.schema.QuickFilterDescriptor;
import org.praxisplatform.uischema.rest.response.RestApiResponseDistributionStatsResponse;
import org.praxisplatform.uischema.rest.response.RestApiResponseFlowStatsResponse;
import org.praxisplatform.uischema.rest.response.RestApiResponseGroupByStatsResponse;
import org.praxisplatform.uischema.rest.response.RestApiResponseHierarchyStatsResponse;
import org.praxisplatform.uischema.rest.response.RestApiResponseTimeSeriesStatsResponse;
import org.praxisplatform.intelligence.contracts.anomaly.AnomalyScanResponse;
import org.praxisplatform.intelligence.contracts.counterfactual.CounterfactualResponse;
import org.praxisplatform.intelligence.contracts.inference.InferenceResponse;
import org.praxisplatform.intelligence.contracts.jobs.IntelligenceJobReceipt;
import org.praxisplatform.intelligence.contracts.simulation.StochasticSimulationResponse;
import org.praxisplatform.uischema.rest.response.RestApiResponseAnomalyScanResponse;
import org.praxisplatform.uischema.rest.response.RestApiResponseComparisonStatsResponse;
import org.praxisplatform.uischema.rest.response.RestApiResponseCounterfactualResponse;
import org.praxisplatform.uischema.rest.response.RestApiResponseInferenceResponse;
import org.praxisplatform.uischema.rest.response.RestApiResponseIntelligenceJobReceipt;
import org.praxisplatform.uischema.rest.response.RestApiResponseStochasticSimulationResponse;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.praxisplatform.uischema.service.base.VersionedCreateUpdateResourceService;
import org.praxisplatform.uischema.stats.StatsCapability;
import org.praxisplatform.uischema.stats.StatsFieldRegistry;
import org.praxisplatform.uischema.stats.StatsSupportConfig;
import org.praxisplatform.uischema.stats.dto.DistributionStatsRequest;
import org.praxisplatform.uischema.stats.dto.DistributionStatsResponse;
import org.praxisplatform.uischema.stats.dto.FlowStatsRequest;
import org.praxisplatform.uischema.stats.dto.FlowStatsResponse;
import org.praxisplatform.uischema.stats.dto.AnomalyScanStatsRequest;
import org.praxisplatform.uischema.stats.dto.ComparisonStatsRequest;
import org.praxisplatform.uischema.stats.dto.CounterfactualStatsRequest;
import org.praxisplatform.uischema.stats.dto.InferenceStatsRequest;
import org.praxisplatform.uischema.stats.dto.ComparisonStatsResponse;
import org.praxisplatform.uischema.stats.dto.GroupByStatsRequest;
import org.praxisplatform.uischema.stats.dto.GroupByStatsResponse;
import org.praxisplatform.uischema.stats.dto.HierarchyStatsRequest;
import org.praxisplatform.uischema.stats.dto.HierarchyStatsResponse;
import org.praxisplatform.uischema.stats.dto.StochasticSimulationStatsRequest;
import org.praxisplatform.uischema.stats.dto.TimeSeriesStatsRequest;
import org.praxisplatform.uischema.stats.dto.TimeSeriesStatsResponse;
import org.praxisplatform.uischema.stats.dto.VerifiedRecipeExecutionRequest;
import org.praxisplatform.uischema.stats.dto.VerifiedRecipeExecutionResponse;
import org.praxisplatform.uischema.action.ActionDefinitionRegistry;
import org.praxisplatform.uischema.action.ActionScope;
import org.praxisplatform.uischema.action.ActionCatalogResponse;
import org.praxisplatform.uischema.action.ActionCatalogService;
import org.praxisplatform.uischema.surface.SurfaceCatalogResponse;
import org.praxisplatform.uischema.surface.SurfaceCatalogService;
import org.praxisplatform.uischema.util.PageableBuilder;
import org.praxisplatform.uischema.util.SortBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.Links;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import java.lang.reflect.Field;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Base canonica de leitura do novo core resource-oriented.
 *
 * <p>
 * Esta classe concentra a superficie HTTP de query, options, option-sources, stats e schema
 * discovery. A partir da Fase 4/5, ela tambem publica discovery contextual em
 * `GET /surfaces`, `GET /{id}/surfaces`, `GET /actions` e `GET /{id}/actions` a partir dos
 * catalogos canonicos de surfaces/actions. Recursos mutantes devem subir para
 * {@link AbstractResourceController}; recursos somente leitura devem herdar diretamente desta base.
 * </p>
 *
 * <p>
 * Ela tambem concentra a deteccao do base path do recurso, a composicao de links HATEOAS e a
 * exposicao do schema canonicalmente resolvido pelo starter. Por isso, qualquer extensao desta
 * base deve preservar a regra de que discovery e links sempre apontam para operacoes HTTP reais,
 * e nao para aliases ou contratos paralelos.
 * </p>
 */
public abstract class AbstractResourceQueryController<ResponseDTO, ID, FD extends GenericFilterDTO> {

    @Autowired(required = false)
    private ResourceCommandIdempotencyStore resourceCommandIdempotencyStore;

    private static final Logger logger = LoggerFactory.getLogger(AbstractResourceQueryController.class);
    private static final String SCHEMAS_PATH = "/schemas";
    private static final String SCHEMAS_FILTERED_PATH = "/schemas/filtered";
    private static final String HDR = "X-Data-Version";
    private static final ObjectMapper FALLBACK_OBJECT_MAPPER = new ObjectMapper().findAndRegisterModules();
    private static final String MISSING_BASE_PATH = "/__unconfigured-resource__";
    private static final String GROUP_BY_STATS_REQUEST_EXAMPLE = """
            {
              "filter": {},
              "field": "status",
              "metrics": [
                { "metric": "count" }
              ],
              "includeNullBucket": false,
              "limit": 10
            }
            """;
    private static final String GROUP_BY_STATS_RESPONSE_EXAMPLE = """
            {
              "success": true,
              "data": {
                "field": "status",
                "buckets": [
                  { "key": "ATIVO", "label": "ATIVO", "count": 42, "metrics": { "count": 42 } },
                  { "key": "INATIVO", "label": "INATIVO", "count": 8, "metrics": { "count": 8 } }
                ],
                "totalBuckets": 2,
                "truncated": false
              }
            }
            """;
    private static final String TIME_SERIES_STATS_REQUEST_EXAMPLE = """
            {
              "filter": {},
              "field": "createdAt",
              "granularity": "day",
              "metrics": [
                { "metric": "sum", "field": "amount" }
              ],
              "from": "2026-01-01T00:00:00Z",
              "to": "2026-01-31T23:59:59Z",
              "fillGaps": true
            }
            """;
    private static final String TIME_SERIES_STATS_RESPONSE_EXAMPLE = """
            {
              "success": true,
              "data": {
                "field": "createdAt",
                "granularity": "day",
                "points": [
                  { "key": "2026-01-01", "label": "2026-01-01", "count": 3, "metrics": { "sum_amount": 1250.00 } },
                  { "key": "2026-01-02", "label": "2026-01-02", "count": 0, "metrics": { "sum_amount": 0.00 } }
                ]
              }
            }
            """;
    private static final String DISTRIBUTION_STATS_REQUEST_EXAMPLE = """
            {
              "filter": {},
              "field": "amount",
              "mode": "histogram",
              "interval": 1000,
              "metrics": [
                { "metric": "count" }
              ]
            }
            """;
    private static final String DISTRIBUTION_STATS_RESPONSE_EXAMPLE = """
            {
              "success": true,
              "data": {
                "field": "amount",
                "mode": "histogram",
                "buckets": [
                  { "key": "0", "label": "0-1000", "count": 5, "metrics": { "count": 5 } },
                  { "key": "1000", "label": "1000-2000", "count": 7, "metrics": { "count": 7 } }
                ]
              }
            }
            """;

    @Value("${springdoc.api-docs.path:/v3/api-docs}")
    private String openApiBasePath;

    @Value("${server.servlet.context-path:}")
    private String contextPath;

    @Value("${praxis.query.by-ids.max:200}")
    private int byIdsMax = 200;

    @Value("${praxis.pagination.max-size:200}")
    private int paginationMaxSize = 200;

    @Autowired
    private Environment environment;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired(required = false)
    private SurfaceCatalogService surfaceCatalogService;

    @Autowired(required = false)
    private ActionCatalogService actionCatalogService;

    @Autowired(required = false)
    private ActionDefinitionRegistry actionDefinitionRegistry;

    @Autowired(required = false)
    private CapabilityService capabilityService;

    @Autowired(required = false)
    private ResourceVersionEtagService resourceVersionEtagService;

    @Autowired(required = false)
    private ResourceVersionScopeProvider resourceVersionScopeProvider;

    @Autowired(required = false)
    private PraxisConcurrencyProperties praxisConcurrencyProperties;

    @Autowired(required = false)
    private VerifiedAnalyticalRecipeResolver verifiedAnalyticalRecipeResolver;

    @Autowired(required = false)
    private VerifiedAnalyticalRecipeAuthorizationFilter verifiedAnalyticalRecipeAuthorizationFilter;

    /** Optional constructor wiring for hosts; the same services are otherwise supplied by Spring. */
    protected final void configureResourceVersioning(ResourceVersionEtagService etags, ResourceVersionScopeProvider scopes) {
        this.resourceVersionEtagService = Objects.requireNonNull(etags, "etags");
        this.resourceVersionScopeProvider = Objects.requireNonNull(scopes, "scopes");
    }


    private String detectedBasePath;

    @PostConstruct
    protected void initializeBasePath() {
        Class<?> idType = ResolvableType.forClass(getClass())
                .as(AbstractResourceQueryController.class)
                .getGeneric(1)
                .resolve();
        if (idType != null) {
            org.praxisplatform.uischema.id.CompositeIdSupport.registerCompositeIdType(idType);
        }
        if (detectedBasePath != null) {
            return;
        }

        ApiResource apiResource = AnnotationUtils.findAnnotation(getClass(), ApiResource.class);
        if (apiResource != null) {
            detectedBasePath = extractBasePath(apiResource.value(), apiResource.path());
        }

        if (detectedBasePath == null) {
            RequestMapping requestMapping = AnnotationUtils.findAnnotation(getClass(), RequestMapping.class);
            if (requestMapping != null) {
                detectedBasePath = extractBasePath(requestMapping.value(), requestMapping.path());
            }
        }

        if (detectedBasePath == null) {
            detectedBasePath = MISSING_BASE_PATH;
            logger.warn(
                    "Controller {} nao declarou @ApiResource nem @RequestMapping; usando placeholder de base path.",
                    getClass().getName()
            );
        }
    }

    protected abstract BaseResourceQueryService<ResponseDTO, ID, FD> getService();

    /** Ponte Java usada pelo registry canônico; não publica um endpoint adicional. */
    public final ResourceStructuralCapabilities getStructuralCapabilities() {
        BaseResourceQueryService<ResponseDTO, ID, FD> service = getService();
        if (service == null) {
            return ResourceStructuralCapabilities.unsupported();
        }
        ResourceStructuralCapabilities capabilities = service.getStructuralCapabilities();
        return capabilities == null ? ResourceStructuralCapabilities.unsupported() : capabilities;
    }

    /** Ponte Java usada pelo enriquecedor estrutural de sortabilidade em {@code /schemas/filtered}. */
    public java.util.Optional<Boolean> resolvePropertySortability(String propertyName) {
        BaseResourceQueryService<ResponseDTO, ID, FD> service = getService();
        return service == null ? java.util.Optional.empty() : service.isPropertySortable(propertyName);
    }

    /** Ponte Java usada pelo enriquecedor estrutural para emitir {@code x-ui.resource.defaultSort} em {@code /schemas/filtered}. */
    public Sort resolveDefaultSort() {
        BaseResourceQueryService<ResponseDTO, ID, FD> service = getService();
        if (service == null) {
            return Sort.unsorted();
        }
        Sort defaultSort = service.getDefaultSort();
        return defaultSort == null ? Sort.unsorted() : defaultSort;
    }

    protected abstract ID getResponseId(ResponseDTO dto);

    @SuppressWarnings("unchecked")
    protected Class<? extends AbstractResourceQueryController<ResponseDTO, ID, FD>> getControllerClass() {
        return (Class<? extends AbstractResourceQueryController<ResponseDTO, ID, FD>>) getClass();
    }

    protected boolean isReadOnlyResource() {
        return false;
    }

    protected String getIdFieldName() {
        return getService().getIdFieldName();
    }

    protected String getBasePath() {
        return detectedBasePath;
    }

    /** Returns the configured contextual availability facade, or null when it is absent. */
    protected final CapabilityService getCapabilityService() {
        return capabilityService;
    }

    /**
     * Scopes canonical operation availability checks to a single OpenAPI operation photograph
     * and resource state snapshot scope when backed by the canonical capability service.
     */
    protected final <T> T withOperationAvailabilityScope(java.util.function.Supplier<T> action) {
        if (capabilityService instanceof org.praxisplatform.uischema.capability.DefaultCapabilityService
                && StringUtils.hasText(getResourceKeyOrNull())
                && StringUtils.hasText(getBasePath())) {
            return capabilityService.withOperationAvailabilityScope(getBasePath(), action);
        }
        try (var ignored = org.praxisplatform.uischema.capability.ResourceStateSnapshotScope.open()) {
            return action.get();
        }
    }

    protected String getResourceKey() {
        String resourceKey = getResourceKeyOrNull();
        if (StringUtils.hasText(resourceKey)) {
            return resourceKey;
        }
        throw new IllegalStateException(
                "Contextual surface discovery requires @ApiResource(resourceKey=...) on " + getClass().getName()
        );
    }

    protected String getResourceKeyOrNull() {
        ApiResource apiResource = AnnotationUtils.findAnnotation(getClass(), ApiResource.class);
        if (apiResource != null && StringUtils.hasText(apiResource.resourceKey())) {
            return apiResource.resourceKey().trim();
        }
        return null;
    }

    protected EntityModel<ResponseDTO> toEntityModel(ResponseDTO dto) {
        if (!isHateoasEnabled()) {
            return EntityModel.of(dto);
        }

        return withOperationAvailabilityScope(() -> {
            ID id = getResponseId(dto);
            List<Link> links = new ArrayList<>();
            links.add(linkToSelf(id));
            links.addAll(buildEntityActionLinks(id));
            links.addAll(buildItemDiscoveryLinks(id));
            return EntityModel.of(dto, links);
        });
    }

    protected RestApiResource<ResponseDTO> toResourceModel(ResponseDTO dto) {
        if (!isHateoasEnabled()) {
            return RestApiResource.of(dto);
        }

        return withOperationAvailabilityScope(() -> {
            ID id = getResponseId(dto);
            List<Link> links = new ArrayList<>();
            links.add(linkToSelf(id));
            links.addAll(buildEntityActionLinks(id));
            links.addAll(buildItemDiscoveryLinks(id));
            return RestApiResource.of(dto, links);
        });
    }

    /**
     * Internal bridge used by the canonical cross-resource materializer.
     *
     * <p>The bridge deliberately remains package-private: hosts resolve representations by
     * {@code resourceKey} through {@link ResourceRepresentationMaterializer}, rather than
     * coupling parent controllers to child controller instances.</p>
     */
    @SuppressWarnings("unchecked")
    final RestApiResource<?> materializeResourceRepresentation(Object dto) {
        Objects.requireNonNull(dto, "Resource representation DTO must not be null");
        Class<?> responseType = resolveResponseDtoClass();
        if (!responseType.isInstance(dto)) {
            throw new IllegalArgumentException(
                    "Resource " + getResourceKey() + " expects DTO " + responseType.getName()
                            + " but received " + dto.getClass().getName()
            );
        }
        return toResourceModel((ResponseDTO) responseType.cast(dto));
    }

    protected List<Link> buildItemActionLinks(ID id) {
        return List.of();
    }

    protected List<Link> buildEntityActionLinks(ID id) {
        return List.of();
    }

    protected List<Link> buildCollectionActionLinks() {
        return supportsCollectionExport() && isCollectionOperationAvailable("export")
                ? List.of(linkToExport())
                : List.of();
    }

    protected List<Link> buildItemDiscoveryLinks(ID id) {
        List<Link> links = new ArrayList<>();
        Link surfacesLink = linkToItemSurfacesIfAvailable(id);
        if (surfacesLink != null) {
            links.add(surfacesLink);
        }
        Link actionsLink = linkToItemActionsIfAvailable(id);
        if (actionsLink != null) {
            links.add(actionsLink);
        }
        Link capabilitiesLink = linkToItemCapabilitiesIfAvailable(id);
        if (capabilitiesLink != null) {
            links.add(capabilitiesLink);
        }
        return links;
    }

    protected List<Link> buildCollectionDiscoveryLinks() {
        List<Link> links = new ArrayList<>();
        Link surfacesLink = linkToCollectionSurfacesIfAvailable();
        if (surfacesLink != null) {
            links.add(surfacesLink);
        }
        Link actionsLink = linkToCollectionActionsIfAvailable();
        if (actionsLink != null) {
            links.add(actionsLink);
        }
        Link capabilitiesLink = linkToCollectionCapabilitiesIfAvailable();
        if (capabilitiesLink != null) {
            links.add(capabilitiesLink);
        }
        Link statsLink = linkToCollectionStatsIfAvailable();
        if (statsLink != null) {
            links.add(statsLink);
        }
        Link statsRecipesLink = linkToCollectionStatsRecipesIfAvailable();
        if (statsRecipesLink != null) {
            links.add(statsRecipesLink);
        }
        return links;
    }

    @PostMapping("/filter")
    @Operation(summary = "Filtrar registros", description = "Aplica filtros aos registros com paginacao.")
    public ResponseEntity<RestApiResponse<Page<EntityModel<ResponseDTO>>>> filter(
            @RequestBody FD filterDTO,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "includeIds", required = false) List<ID> includeIds,
            @RequestParam MultiValueMap<String, String> queryParams
    ) {
        if (size > paginationMaxSize) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Maximum page size exceeded: " + paginationMaxSize);
        }

        List<String> sort = queryParams.get("sort");
        Pageable pageable = buildPageable(page, size, sort, getService().getDefaultSort());
        Page<ResponseDTO> result = getService().filter(filterDTO, pageable, includeIds);
        if (!isHateoasEnabled()) {
            return successEnvelope(ResponseEntity.ok(), result, null);
        }
        return withOperationAvailabilityScope(() -> {
            Page<RestApiResource<ResponseDTO>> entityModels = result.map(this::toResourceModel);

            List<Link> links = new ArrayList<>();
            addCollectionOperationLink(links, "all", linkToAll());
            links.add(linkToUiSchema("/filter", "post", "request"));
            links.add(linkToUiSchema("/filter", "post", "response"));
            links.addAll(buildCollectionActionLinks());
            links.addAll(buildCollectionDiscoveryLinks());

            return successEnvelope(ResponseEntity.ok(), entityModels, Links.of(links));
        });
    }

    @PostMapping("/filter/cursor")
    @Operation(summary = "Filtrar com paginacao por cursor")
    public ResponseEntity<RestApiResponse<CursorPage<EntityModel<ResponseDTO>>>> filterByCursor(
            @RequestBody FD filterDTO,
            @RequestParam(name = "after", required = false) String after,
            @RequestParam(name = "before", required = false) String before,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam MultiValueMap<String, String> queryParams
    ) {
        if (size > paginationMaxSize) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Maximum page size exceeded: " + paginationMaxSize);
        }

        List<String> sort = queryParams.get("sort");
        Sort sortObj = buildSort(sort, getService().getDefaultSort());

        CursorPage<ResponseDTO> result;
        try {
            result = getService().filterByCursor(filterDTO, sortObj, after, before, size);
        } catch (UnsupportedOperationException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Not implemented.");
        }
        if (!isHateoasEnabled()) {
            return successEnvelope(ResponseEntity.ok(), result, null);
        }

        return withOperationAvailabilityScope(() -> {
            CursorPage<RestApiResource<ResponseDTO>> mapped = new CursorPage<>(
                    result.content().stream().map(this::toResourceModel).toList(),
                    result.next(),
                    result.prev(),
                    result.size()
            );

            List<Link> links = new ArrayList<>();
            addCollectionOperationLink(links, "all", linkToAll());
            links.add(linkToUiSchema("/filter/cursor", "post", "request"));
            links.add(linkToUiSchema("/filter/cursor", "post", "response"));
            links.addAll(buildCollectionActionLinks());
            links.addAll(buildCollectionDiscoveryLinks());

            return successEnvelope(ResponseEntity.ok(), mapped, Links.of(links));
        });
    }

    @PostMapping("/locate")
    @Operation(summary = "Localizar posicao de registro")
    public ResponseEntity<LocateResponse> locate(
            @RequestBody FD filterDTO,
            @RequestParam("id") ID id,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam MultiValueMap<String, String> queryParams
    ) {
        if (size > paginationMaxSize) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Maximum page size exceeded: " + paginationMaxSize);
        }

        List<String> sort = queryParams.get("sort");
        Sort sortObj = buildSort(sort, getService().getDefaultSort());
        OptionalLong position = getService().locate(filterDTO, sortObj, id);
        if (position.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Not implemented.");
        }

        long index = position.getAsLong();
        long page = size > 0 ? index / size : 0;
        return withVersion(ResponseEntity.ok(), new LocateResponse(index, page));
    }

    @PostMapping("/stats/group-by")
    @Operation(
            summary = "Group-by stats sobre o conjunto filtrado",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(
                            examples = @ExampleObject(
                                    name = "groupByCount",
                                    summary = "Agrupamento por status com COUNT",
                                    value = GROUP_BY_STATS_REQUEST_EXAMPLE
                            )
                    )
            ),
            responses = {
                    @ApiResponse(
                            responseCode = "200",
                            description = "Group-by calculado com sucesso",
                            content = @Content(
                                    mediaType = "application/json",
                                    schema = @io.swagger.v3.oas.annotations.media.Schema(
                                            implementation = RestApiResponseGroupByStatsResponse.class
                                    ),
                                    examples = @ExampleObject(
                                            name = "groupByCountResponse",
                                            summary = "Buckets agregados por status",
                                            value = GROUP_BY_STATS_RESPONSE_EXAMPLE
                                    )
                            )
                    ),
                    @ApiResponse(responseCode = "400", description = "Request de stats invalido"),
                    @ApiResponse(responseCode = "501", description = "Stats nao suportado pelo recurso")
            }
    )
    public ResponseEntity<RestApiResponse<GroupByStatsResponse>> groupByStats(
            @RequestBody GroupByStatsRequest<FD> request
    ) {
        return withOperationAvailabilityScope(() -> {
            assertCollectionOperationAvailable("statsGroupBy");
            try {
                GroupByStatsResponse result = getService().groupByStats(request);
                List<Link> links = new ArrayList<>();
                addCollectionOperationLink(links, "filter", linkToFilter());
                links.add(linkToUiSchema("/stats/group-by", "post", "request"));
                links.add(linkToUiSchema("/stats/group-by", "post", "response"));
                return withVersion(ResponseEntity.ok(), RestApiResponse.success(result, hateoasOrNull(Links.of(links))));
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            } catch (UnsupportedOperationException ex) {
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Not implemented.");
            }
        });
    }

    @PostMapping("/stats/comparison")
    @Operation(summary = "Comparacao de stats entre dois periodos governados")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Comparacao calculada com sucesso",
                    content = @Content(schema = @Schema(implementation = RestApiResponseComparisonStatsResponse.class))
            ),
            @ApiResponse(responseCode = "400", description = "Request de comparacao invalido"),
            @ApiResponse(responseCode = "501", description = "Comparacao nao suportada pelo recurso")
    })
    public ResponseEntity<RestApiResponse<ComparisonStatsResponse>> comparisonStats(
            @RequestBody ComparisonStatsRequest<FD> request
    ) {
        return withOperationAvailabilityScope(() -> {
            assertCollectionOperationAvailable("statsComparison");
            try {
                ComparisonStatsResponse result = getService().comparisonStats(request);
                List<Link> links = new ArrayList<>();
                addCollectionOperationLink(links, "filter", linkToFilter());
                links.add(linkToUiSchema("/stats/comparison", "post", "request"));
                links.add(linkToUiSchema("/stats/comparison", "post", "response"));
                return withVersion(ResponseEntity.ok(), RestApiResponse.success(result, hateoasOrNull(Links.of(links))));
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            } catch (UnsupportedOperationException ex) {
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Not implemented.");
            }
        });
    }

    @PostMapping("/stats/hierarchy")
    @Operation(summary = "Agregacao hierarquica single-resource com rollup e SDC bottom-up")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Hierarquia calculada com sucesso",
                    content = @Content(schema = @Schema(implementation = RestApiResponseHierarchyStatsResponse.class))
            ),
            @ApiResponse(responseCode = "400", description = "Request de hierarquia invalido"),
            @ApiResponse(responseCode = "501", description = "Hierarquia nao suportada pelo recurso")
    })
    public ResponseEntity<RestApiResponse<HierarchyStatsResponse>> hierarchyStats(
            @RequestBody HierarchyStatsRequest<FD> request
    ) {
        return withOperationAvailabilityScope(() -> {
            assertCollectionOperationAvailable("statsHierarchy");
            try {
                HierarchyStatsResponse result = getService().hierarchyStats(request);
                List<Link> links = new ArrayList<>();
                addCollectionOperationLink(links, "filter", linkToFilter());
                links.add(linkToUiSchema("/stats/hierarchy", "post", "request"));
                links.add(linkToUiSchema("/stats/hierarchy", "post", "response"));
                return withVersion(ResponseEntity.ok(), RestApiResponse.success(result, hateoasOrNull(Links.of(links))));
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            } catch (UnsupportedOperationException ex) {
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Not implemented.");
            }
        });
    }

    @PostMapping("/stats/flow")
    @Operation(summary = "Agregacao de fluxo single-resource (Sankey/Chord) com SDC complementar")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Fluxo calculado com sucesso",
                    content = @Content(schema = @Schema(implementation = RestApiResponseFlowStatsResponse.class))
            ),
            @ApiResponse(responseCode = "400", description = "Request de fluxo invalido"),
            @ApiResponse(responseCode = "501", description = "Fluxo nao suportado pelo recurso")
    })
    public ResponseEntity<RestApiResponse<FlowStatsResponse>> flowStats(
            @RequestBody FlowStatsRequest<FD> request
    ) {
        return withOperationAvailabilityScope(() -> {
            assertCollectionOperationAvailable("statsFlow");
            try {
                FlowStatsResponse result = getService().flowStats(request);
                List<Link> links = new ArrayList<>();
                addCollectionOperationLink(links, "filter", linkToFilter());
                links.add(linkToUiSchema("/stats/flow", "post", "request"));
                links.add(linkToUiSchema("/stats/flow", "post", "response"));
                return withVersion(ResponseEntity.ok(), RestApiResponse.success(result, hateoasOrNull(Links.of(links))));
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            } catch (UnsupportedOperationException ex) {
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Not implemented.");
            }
        });
    }

    @PostMapping("/stats/inference")
    @Operation(summary = "Inferencia estatistica sobre conjunto filtrado do recurso")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Inferencia estatistica executada com sucesso",
                    content = @Content(schema = @Schema(implementation = RestApiResponseInferenceResponse.class))
            ),
            @ApiResponse(responseCode = "400", description = "Request de inferencia invalido ou campo nao elegivel"),
            @ApiResponse(responseCode = "403", description = "Operacao de inferencia indisponivel para o contexto atual"),
            @ApiResponse(responseCode = "413", description = "Volume de registros filtrados excede o limite maximo em memoria"),
            @ApiResponse(responseCode = "501", description = "Inferencia estatistica nao habilitada para este recurso"),
            @ApiResponse(responseCode = "503", description = "Motor de inteligencia estatistica indisponivel")
    })
    public ResponseEntity<RestApiResponse<InferenceResponse>> inferenceStats(
            @RequestBody InferenceStatsRequest<FD> request
    ) {
        return withOperationAvailabilityScope(() -> {
            assertCollectionOperationAvailable("statsInference");
            try {
                InferenceResponse result = getService().inferenceStats(request);
                List<Link> links = new ArrayList<>();
                addCollectionOperationLink(links, "filter", linkToFilter());
                links.add(linkToUiSchema("/stats/inference", "post", "request"));
                links.add(linkToUiSchema("/stats/inference", "post", "response"));
                return withVersion(ResponseEntity.ok(), RestApiResponse.success(result, hateoasOrNull(Links.of(links))));
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            } catch (UnsupportedOperationException ex) {
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Not implemented.");
            }
        });
    }

    @PostMapping("/stats/anomalies")
    @Operation(summary = "Varredura estatistica de anomalias sobre conjunto filtrado do recurso")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Varredura de anomalias executada com sucesso",
                    content = @Content(schema = @Schema(implementation = RestApiResponseAnomalyScanResponse.class))
            ),
            @ApiResponse(responseCode = "400", description = "Request de anomalias invalido ou campo nao elegivel"),
            @ApiResponse(responseCode = "403", description = "Operacao de anomalias indisponivel para o contexto atual"),
            @ApiResponse(responseCode = "413", description = "Volume de registros filtrados excede o limite maximo em memoria"),
            @ApiResponse(responseCode = "501", description = "Varredura de anomalias nao habilitada para este recurso"),
            @ApiResponse(responseCode = "503", description = "Motor de inteligencia estatistica indisponivel")
    })
    public ResponseEntity<RestApiResponse<AnomalyScanResponse>> anomalyScanStats(
            @RequestBody AnomalyScanStatsRequest<FD> request
    ) {
        return withOperationAvailabilityScope(() -> {
            assertCollectionOperationAvailable("statsAnomalies");
            try {
                AnomalyScanResponse result = getService().anomalyScanStats(request);
                List<Link> links = new ArrayList<>();
                addCollectionOperationLink(links, "filter", linkToFilter());
                links.add(linkToUiSchema("/stats/anomalies", "post", "request"));
                links.add(linkToUiSchema("/stats/anomalies", "post", "response"));
                return withVersion(ResponseEntity.ok(), RestApiResponse.success(result, hateoasOrNull(Links.of(links))));
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            } catch (UnsupportedOperationException ex) {
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Not implemented.");
            }
        });
    }

    @PostMapping("/stats/simulation")
    @Operation(summary = "Simulacao estocastica em duas camadas sobre o conjunto filtrado do recurso")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Simulacao estocastica executada com sucesso",
                    content = @Content(schema = @Schema(implementation = RestApiResponseStochasticSimulationResponse.class))
            ),
            @ApiResponse(responseCode = "400", description = "Request de simulacao invalido ou premissas inconsistentes"),
            @ApiResponse(responseCode = "403", description = "Operacao de simulacao indisponivel para o contexto atual"),
            @ApiResponse(responseCode = "409", description = "Circuito de deriva deterministica aberto durante a revalidacao das ancoras"),
            @ApiResponse(responseCode = "413", description = "Volume de dados ou cenarios excede o limite suportado"),
            @ApiResponse(responseCode = "422", description = "Simulacao degradada ou incapaz de satisfazer premissas numericas"),
            @ApiResponse(responseCode = "501", description = "Simulacao estocastica nao habilitada para este recurso"),
            @ApiResponse(responseCode = "503", description = "Motor de inteligencia estatistica indisponivel"),
            @ApiResponse(responseCode = "504", description = "Tempo limite excedido na execucao da simulacao estocastica")
    })
    public ResponseEntity<RestApiResponse<StochasticSimulationResponse>> stochasticSimulationStats(
            @RequestBody StochasticSimulationStatsRequest<FD> request
    ) {
        return withOperationAvailabilityScope(() -> {
            assertCollectionOperationAvailable("statsSimulation");
            try {
                StochasticSimulationResponse result = getService().stochasticSimulationStats(request);
                List<Link> links = new ArrayList<>();
                addCollectionOperationLink(links, "filter", linkToFilter());
                links.add(linkToUiSchema("/stats/simulation", "post", "request"));
                links.add(linkToUiSchema("/stats/simulation", "post", "response"));
                return withVersion(ResponseEntity.ok(), RestApiResponse.success(result, hateoasOrNull(Links.of(links))));
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            } catch (UnsupportedOperationException ex) {
                String message = StringUtils.hasText(ex.getMessage()) ? ex.getMessage() : "Not implemented.";
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, message);
            }
        });
    }

    @PostMapping("/stats/simulation/jobs")
    @Operation(summary = "Submeter job assincrono de simulacao estocastica sobre o conjunto filtrado do recurso")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "202",
                    description = "Job de simulacao estocastica aceito para execucao assincrona",
                    content = @Content(schema = @Schema(implementation = RestApiResponseIntelligenceJobReceipt.class))
            ),
            @ApiResponse(responseCode = "400", description = "Request de simulacao invalido"),
            @ApiResponse(responseCode = "403", description = "Operacao de simulacao indisponivel para o contexto atual"),
            @ApiResponse(responseCode = "413", description = "Volume de dados ou cenarios excede o limite suportado"),
            @ApiResponse(responseCode = "422", description = "Premissas do escopo filtrado insuficientes para simulacao"),
            @ApiResponse(responseCode = "501", description = "Simulacao estocastica assincrona nao habilitada para este recurso"),
            @ApiResponse(responseCode = "503", description = "Motor de inteligencia estatistica indisponivel")
    })
    public ResponseEntity<RestApiResponse<IntelligenceJobReceipt>> submitStochasticSimulationJob(
            @RequestBody StochasticSimulationStatsRequest<FD> request
    ) {
        return withOperationAvailabilityScope(() -> {
            assertCollectionOperationAvailable("statsSimulation");
            try {
                IntelligenceJobReceipt receipt = getService().submitStochasticSimulationJob(request);
                String jobHref = intelligenceJobPath(receipt.jobId());
                List<Link> links = new ArrayList<>();
                links.add(Link.of(jobHref).withSelfRel());
                links.add(Link.of(intelligenceJobCancelPath(receipt.jobId()), "cancel"));
                addCollectionOperationLink(links, "filter", linkToFilter());
                links.add(linkToUiSchema("/stats/simulation", "post", "request"));
                links.add(linkToUiSchema("/stats/simulation", "post", "response"));
                return withVersion(
                        ResponseEntity.accepted().location(URI.create(jobHref)),
                        RestApiResponse.success(receipt, hateoasOrNull(Links.of(links)))
                );
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            } catch (UnsupportedOperationException ex) {
                String message = StringUtils.hasText(ex.getMessage()) ? ex.getMessage() : "Not implemented.";
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, message);
            }
        });
    }

    @PostMapping("/stats/counterfactual")
    @Operation(summary = "Busca contrafactual esparsa filtrada por regras deterministicas sobre o recurso")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Busca contrafactual executada com validacao deterministica",
                    content = @Content(schema = @Schema(implementation = RestApiResponseCounterfactualResponse.class))
            ),
            @ApiResponse(responseCode = "400", description = "Request contrafactual invalido ou alavancas inconsistentes"),
            @ApiResponse(responseCode = "403", description = "Busca contrafactual indisponivel para o contexto atual"),
            @ApiResponse(responseCode = "413", description = "Espaco de busca contrafactual excede o limite suportado"),
            @ApiResponse(responseCode = "422", description = "Otimizador contrafactual nao convergiu dentro dos limites"),
            @ApiResponse(responseCode = "501", description = "Busca contrafactual nao habilitada para este recurso"),
            @ApiResponse(responseCode = "503", description = "Motor de inteligencia ou validador de regras indisponivel"),
            @ApiResponse(responseCode = "504", description = "Tempo limite excedido na execucao da busca contrafactual")
    })
    public ResponseEntity<RestApiResponse<CounterfactualResponse>> counterfactualStats(
            @RequestBody CounterfactualStatsRequest<FD> request
    ) {
        return withOperationAvailabilityScope(() -> {
            assertCollectionOperationAvailable("statsCounterfactual");
            try {
                CounterfactualResponse result = getService().counterfactualStats(request);
                List<Link> links = new ArrayList<>();
                addCollectionOperationLink(links, "filter", linkToFilter());
                links.add(linkToUiSchema("/stats/counterfactual", "post", "request"));
                links.add(linkToUiSchema("/stats/counterfactual", "post", "response"));
                return withVersion(ResponseEntity.ok(), RestApiResponse.success(result, hateoasOrNull(Links.of(links))));
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            } catch (UnsupportedOperationException ex) {
                String message = StringUtils.hasText(ex.getMessage()) ? ex.getMessage() : "Not implemented.";
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, message);
            }
        });
    }

    @PostMapping("/stats/counterfactual/jobs")
    @Operation(summary = "Submeter job assincrono de busca contrafactual governada por regras")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "202",
                    description = "Job de busca contrafactual aceito para execucao assincrona",
                    content = @Content(schema = @Schema(implementation = RestApiResponseIntelligenceJobReceipt.class))
            ),
            @ApiResponse(responseCode = "400", description = "Request contrafactual invalido"),
            @ApiResponse(responseCode = "403", description = "Busca contrafactual indisponivel para o contexto atual"),
            @ApiResponse(responseCode = "413", description = "Espaco de busca contrafactual excede o limite suportado"),
            @ApiResponse(responseCode = "422", description = "Premissas contrafactuais insuficientes ou nao satisfativeis"),
            @ApiResponse(responseCode = "501", description = "Busca contrafactual assincrona nao habilitada para este recurso"),
            @ApiResponse(responseCode = "503", description = "Orquestrador ou motor de inteligencia indisponivel")
    })
    public ResponseEntity<RestApiResponse<IntelligenceJobReceipt>> submitCounterfactualJob(
            @RequestBody CounterfactualStatsRequest<FD> request
    ) {
        return withOperationAvailabilityScope(() -> {
            assertCollectionOperationAvailable("statsCounterfactual");
            try {
                IntelligenceJobReceipt receipt = getService().submitCounterfactualJob(request);
                String jobHref = intelligenceJobPath(receipt.jobId());
                List<Link> links = new ArrayList<>();
                links.add(Link.of(jobHref).withSelfRel());
                links.add(Link.of(intelligenceJobCancelPath(receipt.jobId()), "cancel"));
                addCollectionOperationLink(links, "filter", linkToFilter());
                links.add(linkToUiSchema("/stats/counterfactual", "post", "request"));
                links.add(linkToUiSchema("/stats/counterfactual", "post", "response"));
                return withVersion(
                        ResponseEntity.accepted().location(URI.create(jobHref)),
                        RestApiResponse.success(receipt, hateoasOrNull(Links.of(links)))
                );
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            } catch (UnsupportedOperationException ex) {
                String message = StringUtils.hasText(ex.getMessage()) ? ex.getMessage() : "Not implemented.";
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, message);
            }
        });
    }

    private String normalizedContextPrefix() {
        if (!StringUtils.hasText(contextPath)) {
            return "";
        }
        String prefix = contextPath.trim();
        while (prefix.endsWith("/")) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        if (!prefix.isEmpty() && !prefix.startsWith("/")) {
            prefix = "/" + prefix;
        }
        return prefix;
    }

    private String intelligenceJobPath(String jobId) {
        return UriComponentsBuilder.fromPath(normalizedContextPrefix() + "/api/praxis/intelligence/jobs")
                .pathSegment(jobId)
                .build()
                .encode()
                .toUriString();
    }

    private String intelligenceJobCancelPath(String jobId) {
        return UriComponentsBuilder.fromPath(normalizedContextPrefix() + "/api/praxis/intelligence/jobs")
                .pathSegment(jobId, "cancel")
                .build()
                .encode()
                .toUriString();
    }

    @PostMapping("/stats/timeseries")
    @Operation(
            summary = "Time-series stats sobre o conjunto filtrado",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(
                            examples = @ExampleObject(
                                    name = "timeSeriesSum",
                                    summary = "Serie diaria com SUM e fillGaps",
                                    value = TIME_SERIES_STATS_REQUEST_EXAMPLE
                            )
                    )
            ),
            responses = {
                    @ApiResponse(
                            responseCode = "200",
                            description = "Serie temporal calculada com sucesso",
                            content = @Content(
                                    mediaType = "application/json",
                                    schema = @io.swagger.v3.oas.annotations.media.Schema(
                                            implementation = RestApiResponseTimeSeriesStatsResponse.class
                                    ),
                                    examples = @ExampleObject(
                                            name = "timeSeriesSumResponse",
                                            summary = "Pontos de serie temporal com datas ISO",
                                            value = TIME_SERIES_STATS_RESPONSE_EXAMPLE
                                    )
                            )
                    ),
                    @ApiResponse(responseCode = "400", description = "Request de stats invalido"),
                    @ApiResponse(responseCode = "501", description = "Stats nao suportado pelo recurso")
            }
    )
    public ResponseEntity<RestApiResponse<TimeSeriesStatsResponse>> timeSeriesStats(
            @RequestBody TimeSeriesStatsRequest<FD> request
    ) {
        return withOperationAvailabilityScope(() -> {
            assertCollectionOperationAvailable("statsTimeSeries");
            try {
                TimeSeriesStatsResponse result = getService().timeSeriesStats(request);
                List<Link> links = new ArrayList<>();
                addCollectionOperationLink(links, "filter", linkToFilter());
                links.add(linkToUiSchema("/stats/timeseries", "post", "request"));
                links.add(linkToUiSchema("/stats/timeseries", "post", "response"));
                return withVersion(ResponseEntity.ok(), RestApiResponse.success(result, hateoasOrNull(Links.of(links))));
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            } catch (UnsupportedOperationException ex) {
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Not implemented.");
            }
        });
    }

    @PostMapping("/stats/distribution")
    @Operation(
            summary = "Distribution stats sobre o conjunto filtrado",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(
                            examples = @ExampleObject(
                                    name = "distributionHistogram",
                                    summary = "Distribuicao por histograma com COUNT",
                                    value = DISTRIBUTION_STATS_REQUEST_EXAMPLE
                            )
                    )
            ),
            responses = {
                    @ApiResponse(
                            responseCode = "200",
                            description = "Distribuicao calculada com sucesso",
                            content = @Content(
                                    mediaType = "application/json",
                                    schema = @io.swagger.v3.oas.annotations.media.Schema(
                                            implementation = RestApiResponseDistributionStatsResponse.class
                                    ),
                                    examples = @ExampleObject(
                                            name = "distributionHistogramResponse",
                                            summary = "Buckets de histograma canonicos",
                                            value = DISTRIBUTION_STATS_RESPONSE_EXAMPLE
                                    )
                            )
                    ),
                    @ApiResponse(responseCode = "400", description = "Request de stats invalido"),
                    @ApiResponse(responseCode = "501", description = "Stats nao suportado pelo recurso")
            }
    )
    public ResponseEntity<RestApiResponse<DistributionStatsResponse>> distributionStats(
            @RequestBody DistributionStatsRequest<FD> request
    ) {
        return withOperationAvailabilityScope(() -> {
            assertCollectionOperationAvailable("statsDistribution");
            try {
                DistributionStatsResponse result = getService().distributionStats(request);
                List<Link> links = new ArrayList<>();
                addCollectionOperationLink(links, "all", linkToAll());
                links.add(linkToUiSchema("/stats/distribution", "post", "request"));
                links.add(linkToUiSchema("/stats/distribution", "post", "response"));
                return withVersion(ResponseEntity.ok(), RestApiResponse.success(result, hateoasOrNull(Links.of(links))));
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            } catch (UnsupportedOperationException ex) {
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Not implemented.");
            }
        });
    }

    @GetMapping("/stats/capabilities")
    @Operation(summary = "Descobrir capabilities estatisticas da colecao")
    public ResponseEntity<StatsCapability> getStatsCapabilities() {
        if (capabilityService == null) {
            throw new IllegalStateException("CapabilityService is not configured for contextual discovery.");
        }
        CapabilitySnapshot snapshot = capabilityService.collectionCapabilities(getResourceKey(), getBasePath());
        return withVersion(
                ResponseEntity.ok(),
                snapshot.stats()
        );
    }

    @GetMapping("/stats/recipes")
    @Operation(summary = "Listar receitas analiticas verificadas do recurso")
    public ResponseEntity<RestApiResponse<List<Map<String, Object>>>> listVerifiedAnalyticalRecipes() {
        return withOperationAvailabilityScope(() -> {
            List<ResolvedVerifiedAnalyticalRecipe> available = resolveVerifiedAnalyticalRecipesForDiscovery().stream()
                    .filter(recipe -> isCollectionOperationAvailable(resolveRecipeOperationId(recipe.operation())))
                    .toList();
            List<ResolvedVerifiedAnalyticalRecipe> authorized = verifiedAnalyticalRecipeAuthorizationFilter == null
                    ? available
                    : verifiedAnalyticalRecipeAuthorizationFilter.filterAuthorizedRecipes(
                            this,
                            getResourceKey(),
                            getBasePath(),
                            available
                    );
            List<Map<String, Object>> payload = (authorized == null ? List.<ResolvedVerifiedAnalyticalRecipe>of() : authorized).stream()
                    .map(ResolvedVerifiedAnalyticalRecipe::toMetadataMap)
                    .toList();
            List<Link> links = new ArrayList<>();
            addCollectionOperationLink(links, "filter", linkToFilter());
            links.add(Link.of(resourcePath("stats", "recipes"), "stats-recipes"));
            return withVersion(ResponseEntity.ok(), RestApiResponse.success(payload, hateoasOrNull(Links.of(links))));
        });
    }

    @PostMapping("/stats/recipes/{recipeId}")
    @Operation(summary = "Executar receita analitica verificada com parametros governados (fail-closed)")
    public ResponseEntity<RestApiResponse<VerifiedRecipeExecutionResponse>> executeVerifiedAnalyticalRecipe(
            @PathVariable String recipeId,
            @RequestBody(required = false) VerifiedRecipeExecutionRequest request
    ) {
        return withOperationAvailabilityScope(() -> {
            ResolvedVerifiedAnalyticalRecipe recipe = resolveControllerAnalyticalRecipes().stream()
                    .filter(candidate -> candidate.id().equals(recipeId))
                    .findFirst()
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "Verified analytical recipe not found: " + recipeId
                    ));
            assertCollectionOperationAvailable(resolveRecipeOperationId(recipe.operation()));
            enforceVerifiedRecipeGovernance(recipe);
            enforceContextFilterGovernance(recipe, request);
            VerifiedAnalyticalRecipeResolver resolver = effectiveRecipeResolver();
            VerifiedAnalyticalRecipeResolver.CompiledRecipeExecution<FD> compiled;
            try {
                compiled = resolver.compileExecution(
                        recipe,
                        resolveFilterDtoClass(),
                        resolveStatsFieldRegistry(),
                        request
                );
            } catch (IllegalArgumentException | IllegalStateException | java.time.format.DateTimeParseException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            }
            try {
                VerifiedRecipeExecutionResponse result = switch (recipe.operation()) {
                    case GROUP_BY -> new VerifiedRecipeExecutionResponse(
                            compiled.provenance(),
                            getService().groupByStats(compiled.groupByRequest()),
                            null,
                            null,
                            null
                    );
                    case TIMESERIES -> new VerifiedRecipeExecutionResponse(
                            compiled.provenance(),
                            null,
                            getService().timeSeriesStats(compiled.timeSeriesRequest()),
                            null,
                            null
                    );
                    case DISTRIBUTION -> new VerifiedRecipeExecutionResponse(
                            compiled.provenance(),
                            null,
                            null,
                            getService().distributionStats(compiled.distributionRequest()),
                            null
                    );
                    case COMPARISON -> new VerifiedRecipeExecutionResponse(
                            compiled.provenance(),
                            null,
                            null,
                            null,
                            getService().comparisonStats(compiled.comparisonRequest())
                    );
                    case INFERENCE, ANOMALIES, SIMULATION, COUNTERFACTUAL, HIERARCHY, FLOW -> throw new UnsupportedOperationException(
                            "Verified analytical recipes do not support operation: " + recipe.operation()
                    );
                };
                List<Link> links = new ArrayList<>();
                addCollectionOperationLink(links, "filter", linkToFilter());
                links.add(Link.of(resourcePath("stats", "recipes"), "stats-recipes"));
                return withVersion(ResponseEntity.ok(), RestApiResponse.success(result, hateoasOrNull(Links.of(links))));
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
            } catch (UnsupportedOperationException ex) {
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Not implemented.");
            }
        });
    }

    protected Link linkToCollectionStatsRecipesIfAvailable() {
        boolean hasAnnotatedRecipes = AnnotationUtils.findAnnotation(getClass(), VerifiedAnalyticalRecipe.class) != null
                || AnnotationUtils.findAnnotation(getClass(), VerifiedAnalyticalRecipes.class) != null;
        List<VerifiedAnalyticalRecipeDescriptor<FD>> descriptors = resolvedAnalyticalRecipeDescriptors();
        boolean hasProviderRecipes = verifiedAnalyticalRecipeResolver != null
                && !resolveControllerAnalyticalRecipes().isEmpty();
        if (!hasAnnotatedRecipes && (descriptors == null || descriptors.isEmpty()) && !hasProviderRecipes) {
            return null;
        }
        return Link.of(resourcePath("stats", "recipes"), "stats-recipes");
    }

    private static String resolveRecipeOperationId(AnalyticsOperation operation) {
        if (operation == null) {
            return "statsGroupBy";
        }
        return switch (operation) {
            case GROUP_BY -> "statsGroupBy";
            case TIMESERIES -> "statsTimeSeries";
            case DISTRIBUTION -> "statsDistribution";
            case COMPARISON -> "statsComparison";
            case INFERENCE -> "statsInference";
            case ANOMALIES -> "statsAnomalies";
            case SIMULATION -> "statsSimulation";
            case COUNTERFACTUAL -> "statsCounterfactual";
            case HIERARCHY -> "statsHierarchy";
            case FLOW -> "statsFlow";
        };
    }

    /**
     * Resolve receitas verificadas do controller filtradas pela governanca estatica do DTO
     * para consumo seguro por {@code CapabilityService} e {@code GET /stats/recipes}.
     */
    public List<ResolvedVerifiedAnalyticalRecipe> resolveVerifiedAnalyticalRecipesForDiscovery() {
        List<ResolvedVerifiedAnalyticalRecipe> resolved = resolveControllerAnalyticalRecipes();
        if (resolved == null || resolved.isEmpty()) {
            return List.of();
        }
        return resolved.stream()
                .filter(this::isVerifiedRecipeGovernanceAllowed)
                .toList();
    }

    private boolean isVerifiedRecipeGovernanceAllowed(ResolvedVerifiedAnalyticalRecipe recipe) {
        try {
            enforceVerifiedRecipeGovernance(recipe);
            return true;
        } catch (ResponseStatusException | SecurityException ex) {
            return false;
        }
    }

    protected void enforceVerifiedRecipeGovernance(ResolvedVerifiedAnalyticalRecipe recipe) {
        if (recipe == null) {
            return;
        }
        Set<String> referencedFields = new LinkedHashSet<>();
        if (StringUtils.hasText(recipe.field())) {
            referencedFields.add(recipe.field().trim());
        }
        if (StringUtils.hasText(recipe.periodField())) {
            referencedFields.add(recipe.periodField().trim());
        }
        for (VerifiedAnalyticalRecipeDescriptor.DimensionSpec dim : recipe.dimensions()) {
            if (dim != null && StringUtils.hasText(dim.field())) {
                referencedFields.add(dim.field().trim());
            }
        }
        for (VerifiedAnalyticalRecipeDescriptor.MetricSpec metric : recipe.metrics()) {
            if (metric != null && StringUtils.hasText(metric.field())) {
                referencedFields.add(metric.field().trim());
            }
        }
        for (String lockedKey : recipe.lockedFilters().keySet()) {
            if (StringUtils.hasText(lockedKey)) {
                referencedFields.add(lockedKey.trim());
            }
        }
        Set<String> reservedParams = Set.of(
                "limit", "granularity", "timezone", "from", "to", "fillGaps",
                "bucketCount", "bucketSize", "periodPreset", "periodMode");
        for (VerifiedAnalyticalRecipeDescriptor.ParameterSpec param : recipe.adjustableParams()) {
            if (param == null) {
                continue;
            }
            if (StringUtils.hasText(param.filterField())) {
                referencedFields.add(param.filterField().trim());
            } else if (StringUtils.hasText(param.name()) && !reservedParams.contains(param.name().trim())) {
                referencedFields.add(param.name().trim());
            }
        }
        assertReferencedFieldsGovernanceAllowed(recipe.id(), referencedFields);
    }

    protected void enforceContextFilterGovernance(
            ResolvedVerifiedAnalyticalRecipe recipe,
            VerifiedRecipeExecutionRequest request
    ) {
        if (recipe == null || request == null || request.contextFilters().isEmpty()) {
            return;
        }
        Set<String> candidateFields = new LinkedHashSet<>();
        for (String key : request.contextFilters().keySet()) {
            if (StringUtils.hasText(key)) {
                candidateFields.add(key.trim());
            }
        }
        assertReferencedFieldsGovernanceAllowed(recipe.id(), candidateFields);
    }

    private void assertReferencedFieldsGovernanceAllowed(String recipeId, Set<String> referencedFields) {
        if (referencedFields == null || referencedFields.isEmpty()) {
            return;
        }

        Class<?> responseDtoClass = resolveResponseDtoClass();
        Class<?> filterDtoClass = resolveFilterDtoClass();
        ObjectNode responseOwnerGov = DomainLineageResolver.resolveTypeGovernance(responseDtoClass);
        ObjectNode filterOwnerGov = DomainLineageResolver.resolveTypeGovernance(filterDtoClass);

        for (String fieldName : referencedFields) {
            if (isFieldGovernanceRestricted(responseDtoClass, fieldName, responseOwnerGov)
                    || isFieldGovernanceRestricted(filterDtoClass, fieldName, filterOwnerGov)) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Verified analytical recipe '" + recipeId
                                + "' references governance-restricted field: " + fieldName
                );
            }
            Field filterField = findDeclaredFieldInHierarchy(filterDtoClass, fieldName);
            if (filterField != null) {
                Filterable filterable = filterField.getAnnotation(Filterable.class);
                if (filterable != null) {
                    assertFilterRelationGovernanceAllowed(
                            recipeId, fieldName, filterable.relation(), responseDtoClass, responseOwnerGov);
                    if (filterable.relations() != null) {
                        for (String rel : filterable.relations()) {
                            assertFilterRelationGovernanceAllowed(
                                    recipeId, fieldName, rel, responseDtoClass, responseOwnerGov);
                        }
                    }
                }
            }
        }
    }

    private static void assertFilterRelationGovernanceAllowed(
            String recipeId,
            String fieldName,
            String rawRelation,
            Class<?> responseDtoClass,
            ObjectNode responseOwnerGov) {
        if (!StringUtils.hasText(rawRelation)) {
            return;
        }
        String relation = rawRelation.trim();
        if (isFieldGovernanceRestricted(responseDtoClass, relation, responseOwnerGov)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Verified analytical recipe '" + recipeId
                            + "' references governance-restricted field: " + fieldName
            );
        }
        int dotIdx = relation.lastIndexOf('.');
        if (dotIdx >= 0 && dotIdx + 1 < relation.length()) {
            String terminal = relation.substring(dotIdx + 1).trim();
            if (isFieldGovernanceRestricted(responseDtoClass, terminal, responseOwnerGov)) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Verified analytical recipe '" + recipeId
                                + "' references governance-restricted field: " + fieldName
                );
            }
        }
    }

    private static boolean isFieldGovernanceRestricted(Class<?> type, String fieldName, ObjectNode ownerGovernance) {
        if (type == null || type == Void.class || !StringUtils.hasText(fieldName)) {
            return false;
        }
        Field field = findDeclaredFieldInHierarchy(type, fieldName);
        java.lang.reflect.Method getter = findAccessorInHierarchy(type, fieldName);
        if (field == null && getter == null) {
            return false;
        }
        DomainLineage lineage = field != null ? field.getAnnotation(DomainLineage.class) : null;
        if (lineage == null && getter != null) {
            lineage = getter.getAnnotation(DomainLineage.class);
        }
        DomainGovernance governance = field != null ? field.getAnnotation(DomainGovernance.class) : null;
        if (governance == null && getter != null) {
            governance = getter.getAnnotation(DomainGovernance.class);
        }

        ObjectNode effective = null;
        if (lineage != null) {
            effective = DomainLineageResolver.resolve(lineage, governance, ownerGovernance).effectiveGovernance();
        } else if (governance != null) {
            effective = DomainSchemaGovernance.mergeOrCopy(ownerGovernance, DomainLineageResolver.toGovernanceNode(governance));
        } else if (ownerGovernance != null) {
            effective = ownerGovernance;
        }
        if (effective == null) {
            return false;
        }
        String visibility = effective.path("aiUsage").path("visibility").asText("allow");
        String reasoningUse = effective.path("aiUsage").path("reasoningUse").asText("allow");
        return "deny".equalsIgnoreCase(visibility)
                || "mask".equalsIgnoreCase(visibility)
                || "deny".equalsIgnoreCase(reasoningUse);
    }

    private static Field findDeclaredFieldInHierarchy(Class<?> type, String fieldName) {
        for (Class<?> cursor = type; cursor != null && cursor != Object.class; cursor = cursor.getSuperclass()) {
            try {
                return cursor.getDeclaredField(fieldName);
            } catch (NoSuchFieldException ignored) {
                // continue
            }
        }
        return null;
    }

    private static java.lang.reflect.Method findAccessorInHierarchy(Class<?> type, String propertyName) {
        if (!StringUtils.hasText(propertyName)) {
            return null;
        }
        String capitalized = Character.toUpperCase(propertyName.charAt(0))
                + (propertyName.length() > 1 ? propertyName.substring(1) : "");
        for (Class<?> cursor = type; cursor != null && cursor != Object.class; cursor = cursor.getSuperclass()) {
            for (String candidate : List.of(propertyName, "get" + capitalized, "is" + capitalized)) {
                try {
                    java.lang.reflect.Method m = cursor.getDeclaredMethod(candidate);
                    if (m.getParameterCount() == 0) {
                        return m;
                    }
                } catch (NoSuchMethodException ignored) {
                    // continue
                }
            }
        }
        return null;
    }

    @PostMapping("/export")
    @Operation(summary = "Exportar colecao", description = "Exporta dados da colecao preservando escopo, selecao, filtros, ordenacao e campos.")
    public ResponseEntity<?> exportCollection(@RequestBody CollectionExportRequest<FD> request) {
        try {
            CollectionExportResult result = getService().exportCollection(request);
            if (result == null) {
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Not implemented.");
            }

            if (result.deferredStatus()) {
                return withVersion(
                        ResponseEntity.accepted().contentType(MediaType.APPLICATION_JSON),
                        exportResultBody(result)
                );
            }

            if (StringUtils.hasText(result.downloadUrl()) && result.content().length == 0) {
                return withVersion(
                        ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON),
                        exportResultBody(result)
                );
            }

            ResponseEntity.BodyBuilder builder = ResponseEntity.ok()
                    .contentType(resolveExportContentType(result))
                    .header(
                            org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                            ContentDisposition.attachment()
                                    .filename(resolveExportFileName(result, request))
                                    .build()
                                    .toString()
                    );
            if (result.rowCount() != null) {
                builder.header("X-Export-Row-Count", result.rowCount().toString());
            }
            appendExportMetadataHeaders(builder, result);
            return withVersion(builder, result.content());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        } catch (UnsupportedOperationException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Not implemented.", ex);
        }
    }

    @GetMapping("/all")
    @Operation(summary = "Listar itens")
    public ResponseEntity<RestApiResponse<List<EntityModel<ResponseDTO>>>> getAll() {
        List<ResponseDTO> dtos = getService().findAll();
        if (!isHateoasEnabled()) {
            return successEnvelope(ResponseEntity.ok(), dtos, null);
        }

        return withOperationAvailabilityScope(() -> {
            List<RestApiResource<ResponseDTO>> entityModels = dtos.stream()
                    .map(this::toResourceModel)
                    .toList();

            List<Link> links = new ArrayList<>();
            addCollectionOperationLink(links, "filter", linkToFilter());
            addCollectionOperationLink(links, "cursor", linkToFilterCursor());
            links.add(linkToUiSchema("/all", "get", "response"));
            links.addAll(buildCollectionActionLinks());
            links.addAll(buildCollectionDiscoveryLinks());

            return successEnvelope(ResponseEntity.ok(), entityModels, Links.of(links));
        });
    }

    @GetMapping("/by-ids")
    @Operation(summary = "Buscar registros por IDs")
    public ResponseEntity<List<ResponseDTO>> getByIds(@RequestParam(name = "ids", required = false) List<ID> ids) {
        if (ids == null || ids.isEmpty()) {
            return withVersion(ResponseEntity.ok(), List.of());
        }
        if (ids.size() > byIdsMax) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Maximum number of IDs exceeded: " + byIdsMax);
        }
        return withVersion(ResponseEntity.ok(), getService().findAllById(ids));
    }

    public final java.util.Optional<OptionSourceDescriptor> resolveDeclaredOptionSource(String sourceKey) {
        if (!StringUtils.hasText(sourceKey)) {
            return java.util.Optional.empty();
        }
        BaseResourceQueryService<ResponseDTO, ID, FD> service = getService();
        if (service == null || !service.hasOptionSource(sourceKey)) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.ofNullable(service.resolveOptionSource(sourceKey));
    }

    public final BaseResourceQueryService<ResponseDTO, ID, FD> resolveOwnedQueryService() {
        return getService();
    }

    @PostMapping("/options/filter")
    @Operation(summary = "Listar opcoes filtradas")
    public ResponseEntity<Page<OptionDTO<ID>>> filterOptions(
            @RequestBody FD filterDTO,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam MultiValueMap<String, String> queryParams
    ) {
        if (size > paginationMaxSize) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Maximum page size exceeded: " + paginationMaxSize);
        }

        List<String> sort = queryParams != null ? queryParams.get("sort") : null;
        Pageable pageable = buildPageable(page, size, sort, getService().getDefaultSort());
        return withVersion(ResponseEntity.ok(), getService().filterOptions(filterDTO, pageable));
    }

    @PostMapping("/option-sources/{sourceKey}/options/filter")
    @Operation(summary = "Listar opcoes filtradas por fonte derivada")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = false,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = OptionSourceFilterRequest.class)
            )
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Opcoes retornadas sem envelope."),
            @ApiResponse(responseCode = "404", description = "Option-source inexistente."),
            @ApiResponse(responseCode = "422", description = "Payload, policy ou filtros invalidos."),
            @ApiResponse(responseCode = "501", description = "Capability ou provider nao implementado.")
    })
    public ResponseEntity<Page<OptionDTO<Object>>> filterOptionSourceOptions(
            @PathVariable String sourceKey,
            @RequestBody(required = false) JsonNode request,
            @RequestParam(name = "search", required = false) String search,
            @RequestParam(name = "searchStrategy", required = false) String searchStrategy,
            @RequestParam(name = "includeIds", required = false) List<String> includeIds,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam MultiValueMap<String, String> queryParams
    ) {
        if (size > paginationMaxSize) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Maximum page size exceeded: " + paginationMaxSize);
        }

        try {
            List<String> sort = queryParams != null ? queryParams.get("sort") : null;
            OptionSourceDescriptor descriptor = getService().resolveOptionSource(sourceKey);
            OptionSourceFilterEnvelope<FD> envelope = parseOptionSourceFilterRequest(
                    request,
                    descriptor,
                    search,
                    searchStrategy,
                    includeIds,
                    sort
            );
            Pageable pageable = buildPageable(page, size, sort, Sort.unsorted());
            return withOptionSourceVersion(
                    ResponseEntity.ok(),
                    sourceKey,
                    getService().filterOptionSourceOptions(
                            sourceKey,
                            envelope.request(),
                            pageable,
                            envelope.providerFilterPayload()
                    )
            );
        } catch (UnknownOptionSourceException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, ex.getMessage(), ex);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage(), ex);
        } catch (UnsupportedOperationException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, ex.getMessage(), ex);
        }
    }

    private OptionSourceFilterEnvelope<FD> parseOptionSourceFilterRequest(
            JsonNode request,
            OptionSourceDescriptor descriptor,
            String search,
            String searchStrategy,
            List<String> includeIds,
            List<String> sort
    ) {
        JsonNode body = request == null || request.isNull() ? effectiveObjectMapper().createObjectNode() : request;
        if (!body.isObject()) {
            throw new IllegalArgumentException("Option source filter request must be a JSON object.");
        }

        boolean envelopeBody = hasOptionSourceEnvelopeShape(body);
        JsonNode filterNode = envelopeBody ? body.get("filter") : body;
        OptionSourceFilterParts<FD> filterParts = parseOptionSourceFilterParts(filterNode, descriptor);
        List<LookupFilterRequest> filters = parseLookupFilters(body.get("filters"));
        String bodySearch = textOrNull(body.get("search"));
        String bodySearchStrategy = textOrNull(body.get("searchStrategy"));
        String bodySort = textOrNull(body.get("sort"));
        Collection<Object> bodyIncludeIds = parseIncludeIds(body.get("includeIds"));

        String effectiveSearch = StringUtils.hasText(bodySearch) ? bodySearch : search;
        String effectiveSearchStrategy = StringUtils.hasText(bodySearchStrategy) ? bodySearchStrategy : searchStrategy;
        String effectiveSort = StringUtils.hasText(bodySort)
                ? bodySort
                : firstLegacySortKey(sort);
        Collection<Object> effectiveIncludeIds = !bodyIncludeIds.isEmpty()
                ? bodyIncludeIds
                : (includeIds == null ? List.of() : List.copyOf(includeIds));

        OptionSourceFilterRequest<FD> effectiveRequest = new OptionSourceFilterRequest<>(
                filterParts.filter(),
                filters,
                effectiveSearch,
                effectiveSearchStrategy,
                effectiveSort,
                effectiveIncludeIds
        );
        return new OptionSourceFilterEnvelope<>(effectiveRequest, filterParts.providerFilterPayload());
    }

    private boolean hasOptionSourceEnvelopeShape(JsonNode body) {
        if (body.has("filter")) {
            return true;
        }
        Set<String> bodyFields = fieldNames(body);
        Set<String> envelopeFields = Set.of("filters", "search", "searchStrategy", "sort", "includeIds");
        boolean hasEnvelopeField = bodyFields.stream().anyMatch(envelopeFields::contains);
        if (!hasEnvelopeField) {
            return false;
        }
        Set<String> filterFields = filterDtoFieldNames();
        return !filterFields.containsAll(bodyFields);
    }

    private OptionSourceFilterParts<FD> parseOptionSourceFilterParts(
            JsonNode filterNode,
            OptionSourceDescriptor descriptor
    ) {
        if (filterNode == null || filterNode.isNull()) {
            return new OptionSourceFilterParts<>(null, null);
        }
        if (!filterNode.isObject()) {
            throw new IllegalArgumentException("Option source filter must be a JSON object.");
        }

        Set<String> dependencyKeys = optionSourceDependencyKeys(descriptor);
        ObjectMapper mapper = effectiveObjectMapper();
        ObjectNode resourceFilterNode = mapper.createObjectNode();
        Map<String, Object> dependencyPayload = new LinkedHashMap<>();
        filterNode.fields().forEachRemaining(entry -> {
            String field = entry.getKey();
            JsonNode value = entry.getValue();
            if (dependencyKeys.contains(field)) {
                dependencyPayload.put(field, mapper.convertValue(value, Object.class));
            } else {
                resourceFilterNode.set(field, value);
            }
        });

        FD filter = resourceFilterNode.isEmpty()
                ? null
                : mapper.convertValue(resourceFilterNode, resolveFilterDtoClass());
        Object providerPayload = dependencyPayload.isEmpty()
                ? null
                : Collections.unmodifiableMap(new LinkedHashMap<>(dependencyPayload));
        return new OptionSourceFilterParts<>(filter, providerPayload);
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

    private List<LookupFilterRequest> parseLookupFilters(JsonNode filtersNode) {
        if (filtersNode == null || filtersNode.isNull()) {
            return List.of();
        }
        if (!filtersNode.isArray()) {
            throw new IllegalArgumentException("Option source structured filters must be a JSON array.");
        }
        return effectiveObjectMapper().convertValue(filtersNode, new TypeReference<>() {});
    }

    private Collection<Object> parseIncludeIds(JsonNode includeIdsNode) {
        if (includeIdsNode == null || includeIdsNode.isNull()) {
            return List.of();
        }
        if (!includeIdsNode.isArray()) {
            throw new IllegalArgumentException("Option source includeIds must be a JSON array.");
        }
        return effectiveObjectMapper().convertValue(includeIdsNode, new TypeReference<>() {});
    }

    private Collection<Object> parseIds(JsonNode idsNode) {
        if (idsNode == null || idsNode.isNull()) {
            return List.of();
        }
        if (!idsNode.isArray()) {
            throw new IllegalArgumentException("Option source ids must be a JSON array.");
        }
        return effectiveObjectMapper().convertValue(idsNode, new TypeReference<>() {});
    }

    private String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        return node.asText(null);
    }

    @SuppressWarnings("unchecked")
    private Class<FD> resolveFilterDtoClass() {
        Class<?> targetClass = AopProxyUtils.ultimateTargetClass(this);
        Class<?> filterType = ResolvableType.forClass(targetClass)
                .as(AbstractResourceQueryController.class)
                .getGeneric(2)
                .resolve();
        if (filterType == null || !GenericFilterDTO.class.isAssignableFrom(filterType)) {
            throw new IllegalStateException("Unable to resolve resource FilterDTO type.");
        }
        return (Class<FD>) filterType;
    }

    private Class<?> resolveResponseDtoClass() {
        Class<?> targetClass = AopProxyUtils.ultimateTargetClass(this);
        Class<?> responseType = ResolvableType.forClass(targetClass)
                .as(AbstractResourceQueryController.class)
                .getGeneric(0)
                .resolve();
        if (responseType == null) {
            throw new IllegalStateException(
                    "Unable to resolve resource ResponseDTO type for " + getClass().getName()
            );
        }
        return responseType;
    }

    private ObjectMapper effectiveObjectMapper() {
        return objectMapper != null ? objectMapper : FALLBACK_OBJECT_MAPPER;
    }

    private Set<String> fieldNames(JsonNode node) {
        Set<String> names = new LinkedHashSet<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private Set<String> filterDtoFieldNames() {
        List<Field> fields = new ArrayList<>();
        Class<?> current = resolveFilterDtoClass();
        while (current != null && current != Object.class) {
            fields.addAll(List.of(current.getDeclaredFields()));
            current = current.getSuperclass();
        }
        return fields.stream().map(Field::getName).collect(Collectors.toUnmodifiableSet());
    }

    private record OptionSourceFilterEnvelope<FD extends GenericFilterDTO>(
            OptionSourceFilterRequest<FD> request,
            Object providerFilterPayload
    ) {
    }

    private record OptionSourceByIdsEnvelope<FD extends GenericFilterDTO>(
            OptionSourceByIdsRequest<FD> request,
            Object providerFilterPayload
    ) {
    }

    private record OptionSourceFilterParts<FD extends GenericFilterDTO>(
            FD filter,
            Object providerFilterPayload
    ) {
    }

    private String firstLegacySortKey(List<String> sort) {
        if (sort == null || sort.isEmpty()) {
            return null;
        }
        return sort.stream()
                .filter(StringUtils::hasText)
                .map(entry -> entry.split(",", 2)[0].trim())
                .filter(StringUtils::hasText)
                .findFirst()
                .orElse(null);
    }

    private Pageable buildPageable(int page, int size, List<String> sort, Sort fallback) {
        try {
            return PageableBuilder.from(page, size, sort, fallback);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage(), ex);
        }
    }

    private Sort buildSort(List<String> sort, Sort fallback) {
        try {
            return SortBuilder.from(sort, fallback);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage(), ex);
        }
    }

    @GetMapping("/options/by-ids")
    @Operation(summary = "Buscar opcoes por IDs")
    public ResponseEntity<List<OptionDTO<ID>>> getOptionsByIds(
            @RequestParam(name = "ids", required = false) List<ID> ids
    ) {
        if (ids == null || ids.isEmpty()) {
            return withVersion(ResponseEntity.ok(), List.of());
        }
        if (ids.size() > byIdsMax) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Maximum number of IDs exceeded: " + byIdsMax);
        }
        return withVersion(ResponseEntity.ok(), getService().byIdsOptions(ids));
    }

    @GetMapping("/option-sources/{sourceKey}/options/by-ids")
    @Operation(summary = "Buscar opcoes derivadas por IDs")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Opcoes retornadas sem envelope."),
            @ApiResponse(responseCode = "404", description = "Option-source inexistente."),
            @ApiResponse(responseCode = "422", description = "Payload ou IDs invalidos."),
            @ApiResponse(responseCode = "501", description = "Capability ou provider nao implementado.")
    })
    public ResponseEntity<List<OptionDTO<Object>>> getOptionSourceOptionsByIds(
            @PathVariable String sourceKey,
            @RequestParam(name = "ids", required = false) List<String> ids
    ) {
        try {
            if (ids != null && ids.size() > byIdsMax) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Maximum number of IDs exceeded: " + byIdsMax);
            }
            return withOptionSourceVersion(
                    ResponseEntity.ok(),
                    sourceKey,
                    getService().byIdsOptionSourceOptions(sourceKey, ids == null ? List.of() : List.copyOf(ids))
            );
        } catch (UnknownOptionSourceException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, ex.getMessage(), ex);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage(), ex);
        } catch (UnsupportedOperationException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, ex.getMessage(), ex);
        }
    }

    @PostMapping("/option-sources/{sourceKey}/options/by-ids")
    @Operation(summary = "Buscar opcoes derivadas por IDs com contexto")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = false,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = OptionSourceByIdsRequest.class)
            )
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Opcoes retornadas sem envelope."),
            @ApiResponse(responseCode = "404", description = "Option-source inexistente."),
            @ApiResponse(responseCode = "422", description = "Payload ou IDs invalidos."),
            @ApiResponse(responseCode = "501", description = "Capability ou provider nao implementado.")
    })
    public ResponseEntity<List<OptionDTO<Object>>> postOptionSourceOptionsByIds(
            @PathVariable String sourceKey,
            @RequestBody(required = false) JsonNode request
    ) {
        try {
            OptionSourceDescriptor descriptor = getService().resolveOptionSource(sourceKey);
            OptionSourceByIdsEnvelope<FD> envelope = parseOptionSourceByIdsRequest(request, descriptor);
            Collection<Object> ids = envelope.request().ids();
            if (ids.size() > byIdsMax) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Maximum number of IDs exceeded: " + byIdsMax);
            }
            return withOptionSourceVersion(
                    ResponseEntity.ok(),
                    sourceKey,
                    getService().byIdsOptionSourceOptions(
                            sourceKey,
                            envelope.request(),
                            envelope.providerFilterPayload()
                    )
            );
        } catch (UnknownOptionSourceException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, ex.getMessage(), ex);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage(), ex);
        } catch (UnsupportedOperationException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, ex.getMessage(), ex);
        }
    }

    private OptionSourceByIdsEnvelope<FD> parseOptionSourceByIdsRequest(
            JsonNode request,
            OptionSourceDescriptor descriptor
    ) {
        JsonNode body = request == null || request.isNull() ? effectiveObjectMapper().createObjectNode() : request;
        if (!body.isObject()) {
            throw new IllegalArgumentException("Option source by-ids request must be a JSON object.");
        }
        OptionSourceFilterParts<FD> filterParts = parseOptionSourceFilterParts(body.get("filter"), descriptor);
        List<LookupFilterRequest> filters = parseLookupFilters(body.get("filters"));
        OptionSourceByIdsRequest<FD> effectiveRequest = new OptionSourceByIdsRequest<>(
                filterParts.filter(),
                filters,
                parseIds(body.get("ids"))
        );
        return new OptionSourceByIdsEnvelope<>(effectiveRequest, filterParts.providerFilterPayload());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Abrir item")
    public ResponseEntity<RestApiResponse<ResponseDTO>> getById(@PathVariable ID id) {
        return withOperationAvailabilityScope(() -> {
            ResourceRepresentationResult<ResponseDTO> result = getService().findById(id);
            if (getService() instanceof VersionedCreateUpdateResourceService<?, ?, ?, ?, ?>) {
                result.requirePersistedVersion();
            }

            List<Link> links = new ArrayList<>();
            links.add(linkToSelf(id));
            links.add(linkToAll());
            links.add(linkToFilter());
            links.add(linkToFilterCursor());
            links.addAll(buildItemActionLinks(id));
            links.addAll(buildItemDiscoveryLinks(id));
            links.add(linkToUiSchema("/{id}", "get", "response"));

            return withResourceVersion(
                    ResponseEntity.ok(),
                    id,
                    new ResourceRepresentationResult<>(
                            RestApiResponse.success(result.body(), hateoasOrNull(Links.of(links))),
                            result.persistedVersion())
            );
        });
    }

    public static final String ITEM_SURFACE_SUMMARY_SUBPATH = "/{id}/surfaces/{surfaceId}/summary";

    /**
     * Builds the compact response for a host-authorized reader. The reader must enforce
     * item access and project permitted values before returning them.
     */
    protected final ResponseEntity<org.praxisplatform.uischema.surface.ContextualSurfaceRead> contextualSurfaceRead(
            ID id, String surfaceId, java.util.function.Supplier<Map<String, Object>> authorizedRead) {
        if (surfaceCatalogService == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Surface discovery unavailable");
        }
        try (var ignored = org.praxisplatform.uischema.capability.ResourceStateSnapshotScope.open()) {
            var response = surfaceCatalogService.readContextualSurface(getResourceKey(), id, surfaceId, authorizedRead);
            return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore()).body(response);
        }
    }

    @GetMapping(ITEM_SURFACE_SUMMARY_SUBPATH)
    @Operation(
            summary = "Consultar resumo contextual compacto de uma surface de item",
            description = "Retorna os campos projetados e sanitizados para visualizacao rapida/contextual de um item "
                    + "da colecao, validando antes da consulta a existencia e disponibilidade estatica da surface, "
                    + "a revisao estrutural da publicacao OpenAPI e as permissoes de acesso ao registro."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Resumo contextual e destinos permitidos retornados com sucesso.",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = org.praxisplatform.uischema.surface.ContextualSurfaceRead.class)
                    )
            ),
            @ApiResponse(responseCode = "403", description = "Acesso negado ao registro, ao escopo atual ou a surface solicitada."),
            @ApiResponse(responseCode = "404", description = "Registro ou recurso nao encontrado."),
            @ApiResponse(responseCode = "503", description = "Descoberta contextual ou publicacao OpenAPI indisponivel no momento.")
    })
    public ResponseEntity<org.praxisplatform.uischema.surface.ContextualSurfaceRead> getContextualSurfaceSummary(
            @Parameter(description = "Identificador canonico do registro consultado (numerico, textual ou chave composta).")
            @PathVariable ID id,
            @Parameter(description = "Identificador canonico da surface de item habilitada para leitura contextual (ex.: detail).")
            @PathVariable String surfaceId) {
        return contextualSurfaceRead(id, surfaceId, () -> readDefaultContextualSurfaceSummary(id, surfaceId));
    }

    protected Map<String, Object> readDefaultContextualSurfaceSummary(ID id, String surfaceId) {
        getService().assertContextualSurfaceReadScope(surfaceId);
        org.praxisplatform.uischema.surface.ContextualSurfaceSummaryProjector.ProjectionPlan plan =
                org.praxisplatform.uischema.surface.ContextualSurfaceSummaryProjector.planFor(
                        getControllerClass(),
                        resolveResponseDtoClass(),
                        getIdFieldName()
                );
        java.util.Set<String> principalAuthorities =
                org.praxisplatform.uischema.surface.DefaultSurfaceAvailabilityContextResolver
                        .currentPrincipalAuthorities();
        return getService().readContextualSurfaceSummary(id, plan, principalAuthorities);
    }

    @GetMapping("/{id}/surfaces")
    @Operation(summary = "Descobrir surfaces contextuais do registro")
    public ResponseEntity<SurfaceCatalogResponse> getItemSurfaces(@PathVariable ID id) {
        try (var ignored = org.praxisplatform.uischema.capability.ResourceStateSnapshotScope.open()) {
        if (surfaceCatalogService == null) {
            throw new IllegalStateException("SurfaceCatalogService is not configured for contextual discovery.");
        }

        assertItemAccessible(id);
            return withVersion(ResponseEntity.ok(), surfaceCatalogService.findItemSurfaces(getResourceKey(), id));
        }
    }

    @GetMapping("/{id}/actions")
    @Operation(summary = "Descobrir workflow actions contextuais do registro")
    public ResponseEntity<ActionCatalogResponse> getItemActions(@PathVariable ID id) {
        try (var ignored = org.praxisplatform.uischema.capability.ResourceStateSnapshotScope.open()) {
        if (actionCatalogService == null) {
            throw new IllegalStateException("ActionCatalogService is not configured for contextual discovery.");
        }

        assertItemAccessible(id);
            return withVersion(ResponseEntity.ok(), actionCatalogService.findItemActions(getResourceKey(), id));
        }
    }

    @GetMapping("/actions")
    @Operation(summary = "Descobrir workflow actions contextuais da colecao")
    public ResponseEntity<ActionCatalogResponse> getCollectionActions() {
        if (actionCatalogService == null) {
            throw new IllegalStateException("ActionCatalogService is not configured for contextual discovery.");
        }
        return withVersion(ResponseEntity.ok(), actionCatalogService.findCollectionActions(getResourceKey()));
    }

    @GetMapping("/capabilities")
    @Operation(summary = "Descobrir capabilities unificadas da colecao")
    public ResponseEntity<CapabilitySnapshot> getCollectionCapabilities() {
        if (capabilityService == null) {
            throw new IllegalStateException("CapabilityService is not configured for contextual discovery.");
        }
        CapabilitySnapshot snapshot = capabilityService.collectionCapabilities(getResourceKey(), getBasePath());
        return withVersion(
                ResponseEntity.ok(),
                snapshot
        );
    }

    @GetMapping("/{id}/capabilities")
    @Operation(summary = "Descobrir capabilities unificadas do registro")
    public ResponseEntity<CapabilitySnapshot> getItemCapabilities(@PathVariable ID id) {
        return withOperationAvailabilityScope(() -> executeGetItemCapabilities(id));
    }

    private ResponseEntity<CapabilitySnapshot> executeGetItemCapabilities(ID id) {
        if (capabilityService == null) {
            throw new IllegalStateException("CapabilityService is not configured for contextual discovery.");
        }
        try (var ignored = org.praxisplatform.uischema.capability.ResourceStateSnapshotScope.open()) {
            assertItemAccessible(id);
            return withVersion(
                    ResponseEntity.ok(),
                    capabilityService.itemCapabilities(getResourceKey(), getBasePath(), id)
            );
        }
    }

    private void assertItemAccessible(ID id) {
        BaseResourceQueryService<ResponseDTO, ID, FD> service = getService();
        if (org.praxisplatform.uischema.service.base.AbstractBaseQueryResourceService.class.isAssignableFrom(
                org.springframework.aop.support.AopUtils.getTargetClass(service))) {
            service.assertItemAccessible(id);
            return;
        }
        service.findById(id);
    }

    @GetMapping(SCHEMAS_PATH)
    @Operation(summary = "Redirecionar para o schema filtrado do recurso")
    public ResponseEntity<Void> getSchema() {
        Link metadataLink = linkToUiSchema("/all", "get", "response");
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(metadataLink.getHref()))
                .build();
    }

    protected Link linkToSelf(ID id) {
        return Link.of(resourcePath(id)).withSelfRel();
    }

    protected Link linkToAll() {
        return Link.of(resourcePath("all"), "all");
    }

    protected Link linkToFilter() {
        return Link.of(resourcePath("filter"), "filter");
    }

    protected Link linkToFilterCursor() {
        return Link.of(resourcePath("filter", "cursor"), "filter-cursor");
    }

    protected Link linkToExport() {
        return Link.of(resourcePath("export"), "export");
    }

    protected void addCollectionOperationLink(List<Link> links, String operationId, Link link) {
        if (isCollectionOperationAvailable(operationId)) {
            links.add(link);
        }
    }

    protected boolean isCollectionOperationAvailable(String operationId) {
        String resourceKey = getResourceKeyOrNull();
        if (!StringUtils.hasText(resourceKey) || capabilityService == null) {
            return true;
        }
        AvailabilityDecision decision = capabilityService.collectionOperationAvailability(resourceKey, getBasePath(), operationId);
        return decision == null || decision.allowed();
    }

    protected boolean isItemOperationAvailable(String operationId, ID id) {
        String resourceKey = getResourceKeyOrNull();
        if (!StringUtils.hasText(resourceKey) || capabilityService == null) {
            return true;
        }
        AvailabilityDecision decision = capabilityService.itemOperationAvailability(resourceKey, getBasePath(), operationId, id);
        return decision == null || decision.allowed();
    }

    protected void assertCollectionOperationAvailable(String operationId) {
        String resourceKey = getResourceKeyOrNull();
        if (!StringUtils.hasText(resourceKey) || capabilityService == null) {
            return;
        }
        AvailabilityDecision decision = capabilityService.collectionOperationAvailability(resourceKey, getBasePath(), operationId);
        if (decision != null && !decision.allowed()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, decision.reason());
        }
    }

    protected void assertItemOperationAvailable(String operationId, ID id) {
        String resourceKey = getResourceKeyOrNull();
        if (!StringUtils.hasText(resourceKey) || capabilityService == null) {
            return;
        }
        AvailabilityDecision decision = capabilityService.itemOperationAvailability(resourceKey, getBasePath(), operationId, id);
        if (decision != null && !decision.allowed()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, decision.reason());
        }
    }

    protected ResponseEntity<?> executeCollectionCommand(
            String commandId,
            Object payload,
            ResourceCommandResponsePolicy responsePolicy,
            ResourceCommandExecutionProvider provider
    ) {
        return executeCollectionCommand(commandId, payload, responsePolicy, provider, Map.of());
    }

    protected ResponseEntity<?> executeCollectionCommand(
            String commandId,
            Object payload,
            ResourceCommandResponsePolicy responsePolicy,
            ResourceCommandExecutionProvider provider,
            Map<String, Object> publicMetadata
    ) {
        ResourceCommandExecutionRequest request = new ResourceCommandExecutionRequest(
                getResourceKey(),
                getBasePath(),
                commandId,
                ResourceCommandScope.COLLECTION,
                null,
                payload,
                responsePolicy,
                publicMetadata
        );
        return executeGovernedCommand(request, provider, collectionCommandLinks(commandId));
    }

    protected ResponseEntity<?> executeItemCommand(
            String commandId,
            ID id,
            Object payload,
            ResourceCommandResponsePolicy responsePolicy,
            ResourceCommandExecutionProvider provider
    ) {
        return executeItemCommand(commandId, id, payload, responsePolicy, provider, Map.of());
    }

    protected ResponseEntity<?> executeItemCommand(
            String commandId,
            ID id,
            Object payload,
            ResourceCommandResponsePolicy responsePolicy,
            ResourceCommandExecutionProvider provider,
            Map<String, Object> publicMetadata
    ) {
        ResourceCommandExecutionRequest request = new ResourceCommandExecutionRequest(
                getResourceKey(),
                getBasePath(),
                commandId,
                ResourceCommandScope.ITEM,
                id,
                payload,
                responsePolicy,
                publicMetadata
        );
        return executeGovernedCommand(request, provider, itemCommandLinks(commandId, id));
    }

    /** Versioned item command with optional, transactionally durable idempotency receipts. */
    protected ResponseEntity<?> executeVersionedItemCommand(String actionId, ID id, String ifMatch,
            String idempotencyKey, Object payload,
            Function<ResourceVersionUpdatePrecondition<ID>, ResourceRepresentationResult<ResponseDTO>> mutation) {
        @SuppressWarnings("unchecked")
        Class<ResponseDTO> responseType = (Class<ResponseDTO>) ResolvableType.forClass(getClass())
                .as(AbstractResourceQueryController.class).getGeneric(0).resolve();
        return withOperationAvailabilityScope(() -> {
            try {
                ResourceRepresentationResult<ResponseDTO> result = executeVersionedItemCore(
                        actionId, id, ifMatch, idempotencyKey, payload, responseType, mutation);
                return withResourceVersion(ResponseEntity.ok(), id, new ResourceRepresentationResult<>(
                        RestApiResponse.success(result.body(), hateoasOrNull(Links.of(linkToSelf(id), linkToAll()))),
                        result.persistedVersion()));
            } catch (VersionedCommandRejected rejected) {
                return withCommandDatasetVersion(new ResourceCommandHttpResponseAdapter().toResponse(rejected.result));
            }
        });
    }

    /**
     * Direct-body variant of {@link #executeVersionedItemCommand(String, Object, String, String, Object, Function)}
     * returning an unwrapped response DTO (for example custom command outputs) on 2xx with ETag headers.
     */
    protected <B> ResponseEntity<B> executeVersionedItemCommandDirect(
            String actionId,
            ID id,
            String ifMatch,
            String idempotencyKey,
            Object payload,
            Class<B> responseType,
            Function<ResourceVersionUpdatePrecondition<ID>, ResourceRepresentationResult<B>> mutation
    ) {
        Objects.requireNonNull(responseType, "responseType");
        return withOperationAvailabilityScope(() -> {
            try {
                ResourceRepresentationResult<B> result = executeVersionedItemCore(
                        actionId, id, ifMatch, idempotencyKey, payload, responseType, mutation);
                return withResourceVersion(ResponseEntity.ok(), id, result);
            } catch (VersionedCommandRejected rejected) {
                throw mapVersionedCommandRejection(rejected.result);
            }
        });
    }

    /** Direct-body convenience overload inferring {@code ResponseDTO} as the response body type. */
    protected ResponseEntity<ResponseDTO> executeVersionedItemCommandDirect(
            String actionId,
            ID id,
            String ifMatch,
            String idempotencyKey,
            Object payload,
            Function<ResourceVersionUpdatePrecondition<ID>, ResourceRepresentationResult<ResponseDTO>> mutation
    ) {
        @SuppressWarnings("unchecked")
        Class<ResponseDTO> responseType = (Class<ResponseDTO>) ResolvableType.forClass(getClass())
                .as(AbstractResourceQueryController.class).getGeneric(0).resolve();
        if (responseType == null) {
            throw new IllegalStateException("Versioned command response type is unresolved");
        }
        return executeVersionedItemCommandDirect(actionId, id, ifMatch, idempotencyKey, payload, responseType, mutation);
    }

    private <B> ResourceRepresentationResult<B> executeVersionedItemCore(
            String actionId,
            ID id,
            String ifMatch,
            String idempotencyKey,
            Object payload,
            Class<B> responseType,
            Function<ResourceVersionUpdatePrecondition<ID>, ResourceRepresentationResult<B>> mutation
    ) {
        Objects.requireNonNull(mutation, "mutation");
        if (idempotencyKey != null && !StringUtils.hasText(idempotencyKey)) {
            throw new IllegalArgumentException("Idempotency-Key must not be blank");
        }
        var precondition = resourceVersionUpdatePrecondition(id, ifMatch);
        var request = new ResourceCommandExecutionRequest(getResourceKey(), getBasePath(), actionId,
                ResourceCommandScope.ITEM, id, payload, ResourceCommandResponsePolicy.RETURN_COMMAND_RESULT, Map.of());
        Supplier<ResourceRepresentationResult<B>> execute = () -> {
            var executor = new GovernedResourceCommandExecutor(command -> {
                var result = Objects.requireNonNull(mutation.apply(precondition));
                result.requirePersistedVersion();
                return ResourceCommandExecutionResult.success(command, id, result, Map.of());
            }, this::evaluateResourceCommandAvailability, ResourceCommandEvidenceSanitizer.defaults());
            ResourceCommandExecutionResult result = executor.execute(request);
            if (!result.successful()) {
                throw new VersionedCommandRejected(result);
            }
            @SuppressWarnings("unchecked")
            ResourceRepresentationResult<B> representation = (ResourceRepresentationResult<B>) result.body();
            return representation;
        };
        if (StringUtils.hasText(idempotencyKey)) {
            if (resourceCommandIdempotencyStore == null) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Idempotent resource commands are not configured");
            }
            if (responseType == null) {
                throw new IllegalStateException("Versioned command response type is unresolved");
            }
            var identity = new ResourceCommandIdempotencyStore.Identity(resourceVersionScope().value(),
                    resourceCommandActor(), getResourceKey(), org.praxisplatform.uischema.id.CompositeIdSupport.stringify(id), actionId, idempotencyKey);
            ObjectMapper mapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
            Map<String, Object> fingerprint = new LinkedHashMap<>();
            fingerprint.put("payload", payload);
            fingerprint.put("ifMatch", normalizeIfMatchForFingerprint(ifMatch));
            return resourceCommandIdempotencyStore.execute(identity, ResourceCommandFingerprint.of(mapper, fingerprint),
                    responseType, () -> getService().findById(id), execute);
        }
        return execute.get();
    }

    private ResponseStatusException mapVersionedCommandRejection(ResourceCommandExecutionResult result) {
        ResponseEntity<?> adapted = new ResourceCommandHttpResponseAdapter().toResponse(result);
        String message = adapted.getBody() instanceof RestApiResponse<?> body && StringUtils.hasText(body.getMessage())
                ? body.getMessage()
                : "Command execution failed.";
        return new ResponseStatusException(adapted.getStatusCode(), message);
    }

    /** Trusted actor identity; hosts with non-servlet authentication may override this hook. */
    protected String resourceCommandActor() {
        var attributes = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        if (attributes instanceof org.springframework.web.context.request.ServletRequestAttributes servlet) {
            var principal = servlet.getRequest().getUserPrincipal();
            if (principal != null) return principal.getName();
        }
        return "anonymous";
    }

    protected ResponseEntity<?> executeVersionedItemPatch(String intentId, ID id, String ifMatch,
            Function<ResourceVersionUpdatePrecondition<ID>, ResourceRepresentationResult<ResponseDTO>> mutation) {
        return executeVersionedItemCommand(intentId, id, ifMatch, null, null, mutation);
    }

    /** Direct-body partial intent patch helper returning unwrapped {@code ResponseDTO} with ETag headers. */
    protected ResponseEntity<ResponseDTO> executeVersionedItemPatchDirect(String intentId, ID id, String ifMatch,
            Function<ResourceVersionUpdatePrecondition<ID>, ResourceRepresentationResult<ResponseDTO>> mutation) {
        return executeVersionedItemCommandDirect(intentId, id, ifMatch, null, null, mutation);
    }

    private static final class VersionedCommandRejected extends RuntimeException {
        private final ResourceCommandExecutionResult result;
        private VersionedCommandRejected(ResourceCommandExecutionResult result) { this.result = result; }
    }

    /** Shared master-detail query boundary. The child service retains its own mandatory scope. */
    protected <ChildDTO, ChildID, ChildFilter extends GenericFilterDTO>
    ResponseEntity<RestApiResponse<Page<ChildDTO>>> filterRelatedChildResource(ID parentId,
            BaseResourceQueryService<ChildDTO, ChildID, ChildFilter> childService, String childPath,
            Supplier<ChildFilter> filterFactory, BiConsumer<ChildFilter, ID> parentBinder, int page, int size) {
        assertItemAccessible(parentId);
        if (page < 0 || size < 1 || size > 200) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid child resource pagination");
        if (!StringUtils.hasText(childPath) || !childPath.startsWith("/") || childPath.startsWith("//")
                || childPath.contains("?") || childPath.contains("#")) throw new IllegalArgumentException("Child collection path must be absolute and local");
        ChildFilter filter = Objects.requireNonNull(filterFactory.get(), "child filter");
        parentBinder.accept(filter, parentId);
        Page<ChildDTO> children = childService.filter(filter,
                org.springframework.data.domain.PageRequest.of(page, size, childService.getDefaultSort()), List.of());
        ResponseEntity.BodyBuilder response = ResponseEntity.ok();
        childService.getDatasetVersion().ifPresent(version -> response.header(HDR, version));
        return response.body(RestApiResponse.success(children, hateoasOrNull(Links.of(Link.of(childPath, "collection")))));
    }

    private ResponseEntity<?> executeGovernedCommand(
            ResourceCommandExecutionRequest request,
            ResourceCommandExecutionProvider provider,
            Links successLinks
    ) {
        return withOperationAvailabilityScope(() -> {
            GovernedResourceCommandExecutor executor = new GovernedResourceCommandExecutor(
                    provider,
                    this::evaluateResourceCommandAvailability,
                    ResourceCommandEvidenceSanitizer.defaults()
            );
            return withCommandDatasetVersion(new ResourceCommandHttpResponseAdapter().toResponse(
                    executor.execute(request),
                    hateoasOrNull(successLinks)
            ));
        });
    }

    private AvailabilityDecision evaluateResourceCommandAvailability(ResourceOperationAvailabilityContext context) {
        if (context == null || capabilityService == null || !StringUtils.hasText(context.resourceKey())) {
            return AvailabilityDecision.allowAll();
        }
        if (ResourceCommandScope.ITEM.name().equals(context.scope())) {
            return capabilityService.itemOperationAvailability(
                    context.resourceKey(),
                    context.resourcePath(),
                    context.operationId(),
                    context.resourceId()
            );
        }
        return capabilityService.collectionOperationAvailability(
                context.resourceKey(),
                context.resourcePath(),
                context.operationId()
        );
    }

    private ResponseEntity<?> withCommandDatasetVersion(ResponseEntity<?> response) {
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(response.getStatusCode());
        builder.headers(response.getHeaders());
        getService().getDatasetVersion().ifPresent(v -> builder.header(HDR, v));
        return response.getBody() == null ? builder.build() : builder.body(response.getBody());
    }

    private Links collectionCommandLinks(String commandId) {
        String operationPath = "/actions/" + commandId;
        return Links.of(
                linkToAll(),
                linkToFilter(),
                linkToFilterCursor(),
                linkToUiSchema(operationPath, "post", "request"),
                linkToUiSchema(operationPath, "post", "response")
        );
    }

    private Links itemCommandLinks(String commandId, ID id) {
        String operationPath = "/{id}/actions/" + commandId;
        return Links.of(
                linkToSelf(id),
                linkToAll(),
                linkToFilter(),
                linkToFilterCursor(),
                linkToUiSchema(operationPath, "post", "request"),
                linkToUiSchema(operationPath, "post", "response")
        );
    }

    protected boolean supportsCollectionExport() {
        return getService().supportsCollectionExport();
    }

    protected Link linkToCollectionSurfacesIfAvailable() {
        String resourceKey = getResourceKeyOrNull();
        if (!StringUtils.hasText(resourceKey) || surfaceCatalogService == null) {
            return null;
        }
        String href = UriComponentsBuilder.fromPath(StringUtils.hasText(contextPath) ? contextPath : "")
                .path("/schemas/surfaces")
                .queryParam("resource", resourceKey)
                .build()
                .toUriString();
        return Link.of(href, "surfaces");
    }

    protected Link linkToItemSurfacesIfAvailable(ID id) {
        if (!StringUtils.hasText(getResourceKeyOrNull()) || surfaceCatalogService == null) {
            return null;
        }
        return Link.of(resourceDiscoveryPath(id, "surfaces"), "surfaces");
    }

    protected Link linkToCollectionActionsIfAvailable() {
        if (!hasWorkflowActions(ActionScope.COLLECTION) || actionCatalogService == null) {
            return null;
        }
        return Link.of(resourceDiscoveryPath("actions"), "actions");
    }

    protected Link linkToItemActionsIfAvailable(ID id) {
        if (!hasWorkflowActions(ActionScope.ITEM) || actionCatalogService == null) {
            return null;
        }
        return Link.of(resourceDiscoveryPath(id, "actions"), "actions");
    }

    protected Link linkToCollectionCapabilitiesIfAvailable() {
        if (!StringUtils.hasText(getResourceKeyOrNull()) || capabilityService == null) {
            return null;
        }
        return Link.of(resourceDiscoveryPath("capabilities"), "capabilities");
    }

    protected Link linkToCollectionStatsIfAvailable() {
        if (!StringUtils.hasText(getResourceKeyOrNull()) || capabilityService == null) {
            return null;
        }
        ResourceStructuralCapabilities caps = getStructuralCapabilities();
        if (caps != null && caps.stats() != null
                && (!caps.stats().fields().isEmpty()
                        || caps.stats().inference()
                        || caps.stats().anomalies()
                        || caps.stats().simulation()
                        || caps.stats().counterfactual())) {
            return Link.of(resourcePath("stats", "capabilities"), "stats");
        }
        return null;
    }

    protected Link linkToItemCapabilitiesIfAvailable(ID id) {
        if (!StringUtils.hasText(getResourceKeyOrNull()) || capabilityService == null) {
            return null;
        }
        return Link.of(resourceDiscoveryPath(id, "capabilities"), "capabilities");
    }

    private String resourceDiscoveryPath(String discoverySegment) {
        return resourcePath(discoverySegment);
    }

    private String resourceDiscoveryPath(ID id, String discoverySegment) {
        return resourcePath(id, discoverySegment);
    }

    protected String resourcePath(Object... segments) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath(StringUtils.hasText(contextPath) ? contextPath : "")
                .path(getBasePath());
        if (segments != null) {
            for (Object segment : segments) {
                if (segment != null) {
                    builder.pathSegment(org.praxisplatform.uischema.id.CompositeIdSupport.stringify(segment));
                }
            }
        }
        return builder.build().toUriString();
    }

    protected Link linkToDocs() {
        String docsUrl = String.format("%s%s", openApiBasePath, getBasePath());
        return Link.of(docsUrl, "docs");
    }

    private MediaType resolveExportContentType(CollectionExportResult result) {
        if (StringUtils.hasText(result.contentType())) {
            return MediaType.parseMediaType(result.contentType());
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }

    private String resolveExportFileName(CollectionExportResult result, CollectionExportRequest<FD> request) {
        if (StringUtils.hasText(result.fileName())) {
            return result.fileName().trim();
        }
        if (request != null && StringUtils.hasText(request.fileName())) {
            return request.fileName().trim();
        }
        return "export";
    }

    private Map<String, Object> exportResultBody(CollectionExportResult result) {
        return Map.of(
                "status", result.status().value(),
                "format", result.format().value(),
                "scope", result.scope().value(),
                "fileName", result.fileName() == null ? "" : result.fileName(),
                "downloadUrl", result.downloadUrl() == null ? "" : result.downloadUrl(),
                "jobId", result.jobId() == null ? "" : result.jobId(),
                "rowCount", result.rowCount() == null ? 0 : result.rowCount(),
                "warnings", result.warnings(),
                "metadata", result.metadata()
        );
    }

    private void appendExportMetadataHeaders(ResponseEntity.BodyBuilder builder, CollectionExportResult result) {
        Map<String, Object> metadata = result.metadata();
        addExportHeader(builder, "X-Export-Truncated", metadata.get("truncated"));
        addExportHeader(builder, "X-Export-Max-Rows", metadata.get("maxRows"));
        addExportHeader(builder, "X-Export-Candidate-Row-Count", metadata.get("candidateRows"));
        if (!result.warnings().isEmpty()) {
            builder.header("X-Export-Warnings", String.join(" | ", result.warnings()));
        }
    }

    private void addExportHeader(ResponseEntity.BodyBuilder builder, String headerName, Object value) {
        if (value != null) {
            builder.header(headerName, value.toString());
        }
    }

    protected Link linkToUiSchema(String methodPath, String operation, String schemaType) {
        if (methodPath == null || methodPath.trim().isEmpty()) {
            throw new IllegalArgumentException("Parameter 'methodPath' must not be null or blank.");
        }
        if (operation == null || operation.trim().isEmpty()) {
            throw new IllegalArgumentException("Parameter 'operation' must not be null or blank.");
        }

        String resolvedSchemaType = (schemaType == null || schemaType.trim().isEmpty())
                ? "response"
                : schemaType.toLowerCase();

        String fullPath = resolveSchemaMethodPath(methodPath);
        try {
            String docsPath = UriComponentsBuilder.fromPath(contextPath + SCHEMAS_FILTERED_PATH)
                    .queryParam("path", fullPath)
                    .queryParam("operation", operation.toLowerCase())
                    .queryParam("schemaType", resolvedSchemaType)
                    .queryParam("idField", getIdFieldName())
                    .queryParam("readOnly", Boolean.toString(isReadOnlyResource()))
                    .build()
                    .toUriString();
            return Link.of(docsPath, "schema");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to build the filtered schema link.", e);
        }
    }

    protected <T> ResponseEntity<T> withVersion(ResponseEntity.BodyBuilder builder, T body) {
        getService().getDatasetVersion().ifPresent(v -> builder.headers(headers -> headers.set(HDR, v)));
        return builder.body(body);
    }

    /**
     * Adds an item ETag from the revision captured with this body, without rereading the item.
     * A replay must supply its historical revision or an empty revision, never the current one.
     * Emitted strong validators disallow intermediary transformations while retaining cache policy.
     * This is intentionally distinct from {@code X-Data-Version}, which describes collection data.
     */
    protected <T> ResponseEntity<T> withResourceVersion(
            ResponseEntity.BodyBuilder builder, ID id, ResourceRepresentationResult<T> result) {
        if (resourceVersionEtagService != null) {
            result.persistedVersion().ifPresent(version -> {
                builder.eTag(resourceVersionEtagService.create(resourceVersionScope(), getResourceKey(), id, version));
                builder.headers(headers -> {
                    List<String> policies = headers.get(org.springframework.http.HttpHeaders.CACHE_CONTROL);
                    if (policies == null || policies.stream().noneMatch(StringUtils::hasText)) {
                        // An explicit header suppresses Spring Security's cache defaults: retain their safety.
                        headers.setCacheControl("no-cache, no-store, max-age=0, must-revalidate, no-transform");
                    } else if (policies.stream().noneMatch(AbstractResourceQueryController::hasNoTransformDirective)) {
                        var protectedPolicies = new ArrayList<>(policies);
                        protectedPolicies.add("no-transform");
                        headers.put(org.springframework.http.HttpHeaders.CACHE_CONTROL, protectedPolicies);
                    }
                });
            });
        }
        return withVersion(builder, result.body());
    }

    /** Checks directive boundaries without interpreting or rewriting quoted extension values. */
    private static boolean hasNoTransformDirective(String policy) {
        if (policy == null) return false;
        boolean quoted = false;
        int start = 0;
        for (int i = 0; i <= policy.length(); i++) {
            if (i == policy.length() || policy.charAt(i) == ',' && !quoted) {
                if (policy.substring(start, i).trim().equalsIgnoreCase("no-transform")) return true;
                start = i + 1;
            } else if (policy.charAt(i) == '\\' && quoted && i + 1 < policy.length()) {
                i++; // A quoted-pair does not terminate the quoted value.
            } else if (policy.charAt(i) == '"') {
                quoted = !quoted;
            }
        }
        return false;
    }

    /**
     * Enforces the canonical record-version precondition for a business action.
     * Controllers call this after resolving the item and before changing domain state.
     */
    protected void requireMatchingResourceVersion(ID id, String ifMatch) {
        if (resourceVersionEtagService == null) {
            throw new IllegalStateException(
                    "Resource version ETag support is not configured. Set praxis.resource-version.etag.secret."
            );
        }
        OptionalLong version = getService().findById(id).persistedVersion();
        if (version.isEmpty()) {
            throw new IllegalStateException(
                    "Resource " + getResourceKey() + " does not expose a persisted record version."
            );
        }
        ResourceVersionPreconditions.requireMatch(
                resourceVersionEtagService,
                ifMatch,
                resourceVersionScope(),
                getResourceKey(),
                id,
                version.getAsLong(),
                acceptEdgeWeakenedStrongEtag());
    }

    /**
     * Binds an update precondition without reading the current version. The command service must
     * validate it against the locked persisted version inside its update transaction.
     */
    protected ResourceVersionUpdatePrecondition<ID> resourceVersionUpdatePrecondition(ID id, String ifMatch) {
        if (resourceVersionEtagService == null) {
            throw new IllegalStateException(
                    "Resource version ETag support is not configured. Set praxis.resource-version.etag.secret."
            );
        }
        return new ResourceVersionUpdatePrecondition<>(
                resourceVersionEtagService,
                ifMatch,
                resourceVersionScope(),
                getResourceKey(),
                id,
                acceptEdgeWeakenedStrongEtag());
    }

    private boolean acceptEdgeWeakenedStrongEtag() {
        return (resourceVersionEtagService != null && resourceVersionEtagService.isAcceptEdgeWeakenedStrongEtag())
                || (praxisConcurrencyProperties != null && praxisConcurrencyProperties.isAcceptEdgeWeakenedStrongEtag());
    }

    private String normalizeIfMatchForFingerprint(String ifMatch) {
        if (!acceptEdgeWeakenedStrongEtag()) {
            return ifMatch;
        }
        try {
            return ResourceVersionPreconditions.normalizeCandidate(ifMatch, true);
        } catch (ResourceVersionPreconditionException invalid) {
            return ifMatch;
        }
    }

    private ResourceVersionScope resourceVersionScope() {
        ResourceVersionScope scope = resourceVersionScopeProvider != null
                ? resourceVersionScopeProvider.currentScope()
                : ResourceVersionScope.GLOBAL;
        if (scope == null) {
            throw new IllegalStateException("ResourceVersionScopeProvider returned null.");
        }
        return scope;
    }

    protected <T> ResponseEntity<T> withOptionSourceVersion(
            ResponseEntity.BodyBuilder builder,
            String sourceKey,
            T body
    ) {
        getService().getOptionSourceDatasetVersion(sourceKey).ifPresent(v -> builder.header(HDR, v));
        return builder.body(body);
    }

    protected Links hateoasOrNull(Links links) {
        return isHateoasEnabled() ? links : null;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    protected <T> ResponseEntity<RestApiResponse<T>> successEnvelope(
            ResponseEntity.BodyBuilder builder,
            Object data,
            Links links
    ) {
        return (ResponseEntity) withVersion(builder, RestApiResponse.success(data, hateoasOrNull(links)));
    }

    private boolean isHateoasEnabled() {
        String configured = environment != null
                ? environment.getProperty("praxis.hateoas.enabled", "true")
                : "true";
        return Boolean.parseBoolean(configured);
    }

    private boolean hasWorkflowActions(ActionScope scope) {
        String resourceKey = getResourceKeyOrNull();
        if (!StringUtils.hasText(resourceKey) || actionDefinitionRegistry == null) {
            return false;
        }
        return actionDefinitionRegistry.findByResourceKey(resourceKey).stream()
                .anyMatch(definition -> definition.scope() == scope);
    }

    private String resolveSchemaMethodPath(String methodPath) {
        String normalizedBasePath = normalizePath(getBasePath());
        String trimmedMethodPath = methodPath.trim();
        if ("/".equals(trimmedMethodPath)) {
            return normalizedBasePath;
        }

        String combined = trimmedMethodPath.startsWith("/")
                ? normalizedBasePath + trimmedMethodPath
                : normalizedBasePath + "/" + trimmedMethodPath;
        return normalizePath(combined);
    }

    private String normalizePath(String path) {
        if (path == null || path.isBlank()) {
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

    /**
     * Hook programatico e type-safe opcional para declarar filtros rapidos do recurso sem literais
     * de nome de campo, complementando {@code @ApiResource(quickFilters = ...)}.
     *
     * @return lista ordenada de descritores programaticos de filtro rapido
     */
    protected List<QuickFilterDescriptor<FD>> defineQuickFilters() {
        return Collections.emptyList();
    }

    /**
     * Exposicao somente leitura dos filtros rapidos programaticos declarados pelo controller para o
     * {@link org.praxisplatform.uischema.schema.ApiResourceQuickFilterResolver}.
     */
    public List<QuickFilterDescriptor<FD>> resolvedQuickFilterDescriptors() {
        List<QuickFilterDescriptor<FD>> defined = defineQuickFilters();
        return defined == null || defined.isEmpty() ? Collections.emptyList() : List.copyOf(defined);
    }

    /**
     * Hook programatico e type-safe opcional para declarar receitas analiticas verificadas
     * do recurso sem literais de nome de campo, complementando {@code @VerifiedAnalyticalRecipe}.
     *
     * @return lista ordenada de descritores programaticos de receitas analiticas verificadas
     */
    protected List<VerifiedAnalyticalRecipeDescriptor<FD>> defineAnalyticalRecipes() {
        return Collections.emptyList();
    }

    /**
     * Exposicao somente leitura das receitas analiticas programaticas declaradas pelo controller.
     */
    public List<VerifiedAnalyticalRecipeDescriptor<FD>> resolvedAnalyticalRecipeDescriptors() {
        List<VerifiedAnalyticalRecipeDescriptor<FD>> defined = defineAnalyticalRecipes();
        return defined == null || defined.isEmpty() ? Collections.emptyList() : List.copyOf(defined);
    }

    /**
     * Exposicao segura do {@link StatsFieldRegistry} configurado no service do recurso para
     * validacao fail-fast de receitas analiticas verificadas.
     */
    public StatsFieldRegistry resolveStatsFieldRegistry() {
        BaseResourceQueryService<ResponseDTO, ID, FD> service = getService();
        return service != null ? service.getStatsFieldRegistry() : StatsFieldRegistry.empty();
    }

    /**
     * Exposicao segura da {@link StatsSupportConfig} consolidada no service do recurso.
     */
    public StatsSupportConfig resolveStatsSupportConfig() {
        BaseResourceQueryService<ResponseDTO, ID, FD> service = getService();
        StatsSupportConfig config = service != null ? service.getStatsSupportConfig() : null;
        return config != null ? config : StatsSupportConfig.disabled();
    }

    private VerifiedAnalyticalRecipeResolver effectiveRecipeResolver() {
        return verifiedAnalyticalRecipeResolver != null
                ? verifiedAnalyticalRecipeResolver
                : new VerifiedAnalyticalRecipeResolver(null, objectMapper, null, List.of());
    }

    private List<ResolvedVerifiedAnalyticalRecipe> resolveControllerAnalyticalRecipes() {
        return effectiveRecipeResolver().resolveByController(getClass(), this);
    }

    private String extractBasePath(String[] values, String[] paths) {
        if (values != null && values.length > 0) {
            return values[0];
        }
        if (paths != null && paths.length > 0) {
            return paths[0];
        }
        return null;
    }
}
