package org.praxisplatform.uischema.controller.docs;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.capability.CanonicalCapabilityResolver;
import org.praxisplatform.uischema.determination.ReactiveDeterminationMetadataCompiler;
import org.praxisplatform.uischema.openapi.CanonicalOperationRef;
import org.praxisplatform.uischema.openapi.CanonicalOperationResolver;
import org.praxisplatform.uischema.openapi.OpenApiDocumentReaders;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.schema.CanonicalSchemaRef;
import org.praxisplatform.uischema.schema.FilteredSchemaProjection;
import org.praxisplatform.uischema.schema.ApiResourceIdentityResolver;
import org.praxisplatform.uischema.schema.ApiResourceQuickFilterResolver;
import org.praxisplatform.uischema.schema.SchemaReferenceResolver;
import org.praxisplatform.uischema.util.OpenApiUiUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriUtils;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.Map.Entry;

/**
 * Expoe o endpoint canonico {@code /schemas/filtered}.
 *
 * <p>
 * Esta e a superficie estrutural central do starter para consumo metadata-driven. A partir de
 * {@code path + operation + schemaType}, o controller resolve a operacao canonica, delega a
 * leitura do documento OpenAPI ao servico apropriado e devolve apenas o fragmento estrutural
 * relevante, enriquecido com metadados {@code x-ui}.
 * </p>
 *
 * <p>
 * A classe nao concentra mais logica de grupo, cache de documento ou hashing estrutural. Essas
 * responsabilidades pertencem a {@link CanonicalOperationResolver},
 * {@link OpenApiDocumentService} e {@link SchemaReferenceResolver}. O papel deste controller agora
 * e orquestrar a resolucao canonica, selecionar o schema de request/response e aplicar os
 * enriquecimentos finais visiveis para consumidores do contrato.
 * </p>
 *
 * <p>
 * Em termos de plataforma, esta e a superficie estrutural de verdade. Catalogos documentais,
 * surfaces, actions e capabilities podem referenciar schemas, mas nao devem substituir o payload
 * produzido por este endpoint como fonte canonica do shape filtrado.
 * </p>
 */
@RestController
@RequestMapping("/schemas/filtered")
public class ApiDocsController {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiDocsController.class);

    // ------------------------------------------------------------------------
    // Base Path do OpenAPI
    // ------------------------------------------------------------------------
    // Constantes para chaves do JSON
    private static final String PATHS = "paths";
    private static final String COMPONENTS = "components";
    private static final String SCHEMAS = "schemas";
    private static final String X_UI = "x-ui";
    private static final String PROPERTIES = "properties";
    private static final String REF = "$ref";
    private static final String ITEMS = "items";
    private static final String OPERATION_EXAMPLES = "operationExamples";
    private static final String REACTIVE_DETERMINATIONS = "reactiveDeterminations";
    private static final String LEGACY_FORM_EFFECTS = "formEffects";
    private static final Set<String> DOCUMENTATION_X_UI_KEYS = Set.of(OPERATION_EXAMPLES);
    private static final Set<String> OPTION_SOURCE_PUBLIC_KEYS = Set.of(
            "key",
            "type",
            "resourcePath",
            "filterField",
            "propertyPath",
            "labelPropertyPath",
            "valuePropertyPath",
            "dependsOn",
            "entityKey",
            "codePropertyPath",
            "descriptionPropertyPaths",
            "statusPropertyPath",
            "disabledPropertyPath",
            "disabledReasonPropertyPath",
            "searchPropertyPaths",
            "dependencyFilterMap",
            "selectionPolicy",
            "capabilities",
            "detail",
            "create",
            "display",
            "filtering",
            "dialog",
            "excludeSelfField",
            "searchMode",
            "pageSize",
            "includeIds",
            "cachePolicy",
            "filterEndpoint",
            "byIdsEndpoint",
            "selectedReloadPolicy",
            "invalidSortPolicy"
    );
    private static final Map<String, Set<String>> OPTION_SOURCE_PUBLIC_NESTED_KEYS = Map.of(
            "selectionPolicy", Set.of(
                    "selectablePropertyPath",
                    "statusPropertyPath",
                    "allowedStatuses",
                    "blockedStatuses",
                    "allowRetainInvalidExistingValue",
                    "disabledReasonTemplate",
                    "validationMessageTemplate"
            ),
            "capabilities", Set.of(
                    "filter",
                    "byIds",
                    "detail",
                    "create",
                    "edit",
                    "navigateToDetail",
                    "multiSelect",
                    "recent",
                    "favorites",
                    "auditSnapshot"
            ),
            "detail", Set.of(
                    "hrefTemplate",
                    "routeTemplate",
                    "openDetailMode",
                    "kind",
                    "surfaceId",
                    "presentation",
                    "preferredWidget",
                    "mode",
                    "resourceKey",
                    "previewSurfaceId"
            ),
            "create", Set.of(
                    "hrefTemplate",
                    "routeTemplate",
                    "openMode"
            ),
            "display", Set.of(
                    "preset",
                    "usage",
                    "density",
                    "selectedLayout",
                    "resultLayout",
                    "primaryPropertyPath",
                    "fields",
                    "secondaryPropertyPaths",
                    "badgePropertyPaths",
                    "avatarPropertyPath",
                    "showAvatar",
                    "showCode",
                    "showDescription",
                    "showStatus",
                    "showBadges",
                    "showDisabledReason",
                    "showResultCount",
                    "statusLabelMap",
                    "statusToneMap",
                    "badgeKeys",
                    "maxVisibleBadges",
                    "detailActionLabel",
                    "quickViewActionLabel",
                    "changeActionLabel",
                    "copyCodeActionLabel",
                    "copyIdActionLabel",
                    "createActionLabel",
                    "clearActionLabel",
                    "actions"
            ),
            "filtering", Set.of(
                    "availableFilters",
                    "defaultFilters",
                    "sortOptions",
                    "defaultSort",
                    "quickFilterFields",
                    "searchPlaceholder",
                    "searchStrategies",
                    "defaultSearchStrategy"
            ),
            "dialog", Set.of(
                    "enabled",
                    "title",
                    "size",
                    "previewPanel",
                    "allowColumnChooser",
                    "allowSavedViews",
                    "resultColumns",
                    "openActionLabel",
                    "applyActionLabel",
                    "cancelActionLabel"
            )
    );

    @Autowired(required = false)
    private org.praxisplatform.uischema.customfields.CustomFieldSchemaEnricher customFieldSchemaEnricher;

    @Autowired(required = false)
    private org.praxisplatform.uischema.schema.DateRangeShortcutSchemaEnricher dateRangeShortcutSchemaEnricher;

    @Autowired(required = false)
    private org.praxisplatform.uischema.schema.ResourceSortabilitySchemaEnricher resourceSortabilitySchemaEnricher;

    @Autowired(required = false)
    private org.praxisplatform.uischema.customfields.ResourceTenantContextResolver resourceTenantContextResolver;

    @Autowired(required = false)
    private ApiResourceIdentityResolver apiResourceIdentityResolver;

    @Autowired(required = false)
    private ApiResourceQuickFilterResolver apiResourceQuickFilterResolver;
    private static final Map<String, Set<String>> OPTION_SOURCE_PUBLIC_DEEP_KEYS = Map.of(
            "display.actions", Set.of(
                    "showDetail",
                    "showQuickView",
                    "showChange",
                    "showCopyCode",
                    "showCopyId",
                    "showCreate",
                    "showClear"
            ),
            "display.fields", Set.of(
                    "key",
                    "propertyPath",
                    "label",
                    "icon",
                    "presentation",
                    "tone",
                    "format",
                    "labelTrue",
                    "labelFalse",
                    "toneTrue",
                    "toneFalse"
            ),
            "filtering.availableFilters", Set.of(
                    "field",
                    "label",
                    "type",
                    "operators",
                    "defaultOperator",
                    "optionsSource",
                    "options",
                    "optionSource",
                    "dependsOn",
                    "dependencyFilterMap",
                    "required",
                    "hidden"
            ),
            "filtering.availableFilters.options", Set.of(
                    "value",
                    "label",
                    "disabled",
                    "group",
                    "icon",
                    "color",
                    "tone",
                    "description",
                    "subtitle",
                    "badge",
                    "emoji",
                    "weight"
            ),
            "dialog.resultColumns", Set.of(
                    "field",
                    "label",
                    "kind",
                    "width"
            ),
            "filtering.sortOptions", Set.of(
                    "key",
                    "field",
                    "direction",
                    "label"
            ),
            "filtering.searchStrategies", Set.of(
                    "key", "kind", "minSearchChars", "inputFormat"
            )
    );
    private static final Set<String> OPTION_SOURCE_PRIVATE_KEYS = Set.of(
            "attributes",
            "bindParameters",
            "context",
            "function",
            "hostContext",
            "package",
            "providerConfig",
            "rawEndpoint",
            "sql",
            "tenant",
            "user"
    );

    // Constantes para valores padrao
    private static final String DEFAULT_OPERATION = "get";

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

    @Autowired
    private CanonicalCapabilityResolver canonicalCapabilityResolver;

    @Autowired
    private ObjectProvider<OptionSourceRegistry> optionSourceRegistryProvider;

    @Autowired(required = false)
    private ReactiveDeterminationMetadataCompiler reactiveDeterminationMetadataCompiler;

    @Autowired(required = false)
    private org.praxisplatform.uischema.schema.FilteredSchemaAuthorizationEnricher filteredSchemaAuthorizationEnricher;

    /**
     * Resolve e devolve o fragmento estrutural de schema para uma operacao OpenAPI concreta.
     *
     * <p>
     * O fluxo canonico desta operacao e: resolver {@code group + path + method}, carregar o
     * documento OpenAPI do grupo, localizar o schema de {@code request} ou {@code response},
     * aplicar enriquecimentos {@code x-ui} e emitir o payload com {@code schemaId}/{@code schemaUrl}
     * consistentes com a variante estrutural solicitada.
     * </p>
     *
     * <p>
     * Nesta lane, variacoes estruturais relevantes para o resultado incluem
     * {@code includeInternalSchemas}, {@code idField} e {@code readOnly}. Os parametros
     * {@code tenant} seleciona as definições de custom fields pelo resolver do host; {@code locale}
     * permanece neutro. O cache interno vincula tenant e fingerprint da projeção, preservando
     * a identidade histórica do seletor de schema.
     * </p>
     *
     * <p>
     * A operacao tambem respeita validacao por ETag via {@code If-None-Match}, emitindo a mesma
     * identidade estrutural observada por consumidores runtime e documentais.
     * </p>
     */
    @GetMapping
    public org.springframework.http.ResponseEntity<Map<String, Object>> getFilteredSchema(
            @RequestParam(required = false) String path,
            @RequestParam(required = false) String resourcePath,
            @RequestParam(required = false, defaultValue = DEFAULT_OPERATION) String operation,
            @RequestParam(required = false, defaultValue = "false") boolean includeInternalSchemas,
            @RequestParam(required = false, defaultValue = "response") String schemaType,
            @RequestParam(required = false) String idField,
            @RequestParam(required = false) Boolean readOnly,
            @org.springframework.web.bind.annotation.RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Tenant", required = false) String tenant,
            java.util.Locale locale) {

        String effectivePath = StringUtils.hasText(path) ? path : resourcePath;
        if (!StringUtils.hasText(effectivePath)) {
            throw new IllegalArgumentException("Parameter 'path' or 'resourcePath' is required.");
        }

        if (!"response".equalsIgnoreCase(schemaType) && !"request".equalsIgnoreCase(schemaType)) {
            throw new IllegalArgumentException("Parameter 'schemaType' must be 'response' or 'request'.");
        }
        String normalizedSchemaType = schemaType.toLowerCase(Locale.ROOT);

        // An authenticated host resolver is authoritative, including an empty result.
        String resolvedTenant = resourceTenantContextResolver == null
                ? org.praxisplatform.uischema.customfields.RequestHeaderResourceTenantContextResolver.normalize(tenant)
                : resourceTenantContextResolver.resolveTenant().orElse(null);
        return openApiDocumentService.withSchemaCacheReadLock(() -> getFilteredSchemaWithStableCache(
                effectivePath, operation, includeInternalSchemas, normalizedSchemaType, idField, readOnly, ifNoneMatch, resolvedTenant, locale));
    }

    private org.springframework.http.ResponseEntity<Map<String, Object>> getFilteredSchemaWithStableCache(
            String path, String operation, boolean includeInternalSchemas, String schemaType,
            String idField, Boolean readOnly, String ifNoneMatch, String tenant, java.util.Locale locale) {

        if (!"response".equalsIgnoreCase(schemaType) && !"request".equalsIgnoreCase(schemaType)) {
            throw new IllegalArgumentException("Parameter 'schemaType' must be 'response' or 'request'.");
        }

        String decodedPath = UriUtils.decode(path, StandardCharsets.UTF_8).trim();
        if (!decodedPath.startsWith("/")) {
            decodedPath = "/" + decodedPath;
        }

        // 1. Resolver grupo automaticamente baseado no path
        CanonicalOperationRef operationRef = canonicalOperationResolver.resolve(decodedPath, operation);
        String normalizedOperation = operationRef.method().toLowerCase(Locale.ROOT);
        String groupName = operationRef.group();
        LOGGER.info("Path '{}' -> grupo resolvido: '{}'", decodedPath, groupName);

        // 2. Obter documento especifico do cache (leitura somente leitura; nunca mutar rootNode)
        JsonNode rootNode = OpenApiDocumentReaders.readOnlyGroupDocument(openApiDocumentService, groupName, false);

        if (rootNode == null) {
            throw new IllegalStateException("Failed to retrieve the OpenAPI document for group: " + groupName);
        }

        String canonicalPath = openApiDocumentService.resolveDocumentPath(
                rootNode.path(PATHS),
                decodedPath,
                normalizedOperation
        );

        // Procura o caminho especificado no JSON
        JsonNode pathsNode = rootNode.path(PATHS).path(canonicalPath).path(normalizedOperation);

        if (pathsNode.isMissingNode()) {
            String alternatePath = decodedPath.startsWith("/api/")
                    ? decodedPath.substring(4)
                    : "/api" + decodedPath;

            CanonicalOperationRef alternateOperationRef = canonicalOperationResolver.resolve(alternatePath, operation);
            String alternateGroup = alternateOperationRef.group();
            JsonNode alternateRootNode = (alternateGroup != null && !alternateGroup.equals(groupName))
                    ? OpenApiDocumentReaders.readOnlyGroupDocument(openApiDocumentService, alternateGroup, false)
                    : rootNode;

            if (alternateRootNode != null) {
                String alternateCanonicalPath = openApiDocumentService.resolveDocumentPath(
                        alternateRootNode.path(PATHS),
                        alternatePath,
                        normalizedOperation
                );
                JsonNode alternatePathsNode = alternateRootNode.path(PATHS).path(alternateCanonicalPath).path(normalizedOperation);
                if (!alternatePathsNode.isMissingNode()) {
                    rootNode = alternateRootNode;
                    if (alternateGroup != null) {
                        groupName = alternateGroup;
                    }
                    canonicalPath = alternateCanonicalPath;
                    pathsNode = alternatePathsNode;
                }
            }
        }

        if (pathsNode.isMissingNode()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "The specified path or operation was not found in the documentation."
            );
        }

        LOGGER.info("Path and operation node retrieved successfully");

        FilteredSchemaProjection projection = new FilteredSchemaProjection(objectMapper);
        FilteredSchemaProjection.Selection selected = projection.select(rootNode, canonicalPath, normalizedOperation, schemaType);
        JsonNode schemaRootNode = rootNode;
        String schemaBasePath = null;
        if ("response".equalsIgnoreCase(schemaType)
                && apiResourceIdentityResolver != null
                && isUntypedRelatedChildSchema(selected.schemaName(), selected.schema())) {
            Optional<String> childResourcePath = apiResourceIdentityResolver.resolveRelatedChildResourcePath(
                    canonicalPath,
                    normalizedOperation
            );
            if (childResourcePath.isPresent()) {
                RelatedChildSchemaFallback fallback = resolveRelatedChildResponseSelection(
                        childResourcePath.get(),
                        projection,
                        groupName,
                        rootNode
                );
                if (fallback != null) {
                    selected = fallback.selection();
                    schemaRootNode = fallback.rootNode();
                    schemaBasePath = fallback.basePath();
                }
            }
        }
        String schemaName = selected.schemaName();
        JsonNode schemasNode = selected.schema();
        JsonNode allSchemas = schemaRootNode.path(COMPONENTS).path(SCHEMAS);

        LOGGER.info("Schema node retrieved successfully");

        // Selection already owns a detached copy, including for inline request schemas.
        JsonNode schemaNodeForResponse = schemasNode;
        if ("request".equalsIgnoreCase(schemaType) && schemaNodeForResponse.isObject()) {
            materializeStatsFilterSchema(
                    (ObjectNode) schemaNodeForResponse,
                    rootNode,
                    canonicalPath
            );
        }
        // Se includeInternalSchemas for verdadeiro, substitui schemas internos em uma copia
        // profunda para nao contaminar o documento OpenAPI compartilhado em cache.
        if (includeInternalSchemas && schemaNodeForResponse.isObject()) {
            Set<String> activeRefs = new LinkedHashSet<>();
            if (StringUtils.hasText(schemaName) && !schemaNodeForResponse.has(REF)) {
                activeRefs.add(schemaName);
            }
            replaceInternalSchemas((ObjectNode) schemaNodeForResponse, allSchemas, activeRefs);
        }

        // Converte o esquema para um Map
        Map<String, Object> schemaMap = objectMapper.convertValue(schemaNodeForResponse, new TypeReference<Map<String, Object>>() { });
        normalizeEmptyObjectProperties(schemaMap);
        Object componentCalculationMemory = schemaMap.get(X_UI) instanceof Map<?, ?> componentXUi
                ? componentXUi.get("calculationMemory")
                : null;
        Map<String, Object> componentXUiMap = schemaMap.get(X_UI) instanceof Map<?, ?> cXui
                ? (Map<String, Object>) cXui
                : Map.of();
        Object componentFormLayout = componentXUiMap.get("formLayout");

        String basePath = deriveBasePathFrom(canonicalPath);

        // Copia os valores de xUiNode para o "x-ui" do objeto retornado
        JsonNode xUiNode = pathsNode.path(X_UI);
        Map<String, Object> xUiMap = objectMapper.convertValue(xUiNode, new TypeReference<Map<String, Object>>() { });
        if (xUiMap == null) {
            xUiMap = new java.util.HashMap<>();
        }
        // A operacao OpenAPI nao e uma superficie autoravel para callbacks, raw paths ou uma
        // segunda copia do contrato. Apenas o compiler canonico pode publicar determinacoes.
        xUiMap.remove(LEGACY_FORM_EFFECTS);
        xUiMap.remove(REACTIVE_DETERMINATIONS);
        if (componentXUiMap.containsKey("formLayout")) {
            xUiMap.putIfAbsent("formLayout", componentXUiMap.get("formLayout"));
        }
        if (componentXUiMap.containsKey("contextBinding")) {
            xUiMap.putIfAbsent("contextBinding", componentXUiMap.get("contextBinding"));
        }
        if (!"response".equalsIgnoreCase(schemaType)) {
            xUiMap.remove("hierarchy");
            xUiMap.remove("calculationMemory");
            xUiMap.remove("progression");
            xUiMap.remove("timeline");
            xUiMap.remove("schedule");
        } else {
            if (componentCalculationMemory != null) {
                xUiMap.putIfAbsent("calculationMemory", componentCalculationMemory);
            }
            if (componentXUiMap.containsKey("progression")) {
                xUiMap.putIfAbsent("progression", componentXUiMap.get("progression"));
            }
            if (componentXUiMap.containsKey("timeline")) {
                xUiMap.putIfAbsent("timeline", componentXUiMap.get("timeline"));
            }
            if (componentXUiMap.containsKey("schedule")) {
                xUiMap.putIfAbsent("schedule", componentXUiMap.get("schedule"));
            }
        }

        // Anotar x-ui.resource.idField para o frontend
        String effectiveSchemaBasePath = schemaBasePath != null ? schemaBasePath : basePath;
        String resolvedIdField = resolveIdField(idField, schemaMap, schemaRootNode, effectiveSchemaBasePath, schemaType);
        Map<String, Boolean> caps = computeCapabilities(rootNode, basePath);
        boolean computedReadOnly = FilteredSchemaProjection.readOnly(readOnly, caps);
        @SuppressWarnings("unchecked")
        Map<String, Object> resourceMeta = (Map<String, Object>) xUiMap.get("resource");
        if (resourceMeta == null) {
            resourceMeta = new java.util.LinkedHashMap<>();
            xUiMap.put("resource", resourceMeta);
        }
        if (resolvedIdField != null && !resolvedIdField.isBlank()) {
            resourceMeta.put("idField", resolvedIdField);

            boolean valid = hasSchemaProperty(schemaMap, resolvedIdField);
            resourceMeta.put("idFieldValid", valid);
            if (!valid) {
                resourceMeta.put("idFieldMessage", "idField not found in schema properties");
                logMissingIdField(schemaType, resolvedIdField, schemaName);
            }

            resourceMeta.put("readOnly", computedReadOnly);
            resourceMeta.put("capabilities", caps);
        }

        if (apiResourceIdentityResolver != null) {
            Optional<Map<String, Object>> resolvedMetadata = apiResourceIdentityResolver.resolveResourceMetadata(
                    basePath,
                    canonicalPath,
                    normalizedOperation
            );
            if (resolvedMetadata.isEmpty()) {
                resolvedMetadata = apiResourceIdentityResolver.resolveResourceMetadata(basePath);
            }
            if (resolvedMetadata.isPresent()) {
                for (Map.Entry<String, Object> entry : resolvedMetadata.get().entrySet()) {
                    resourceMeta.putIfAbsent(entry.getKey(), entry.getValue());
                }
            }
        }

        // Record identity describes materialized resources. Request schemas model
        // filters and commands, and must not publish an identity their DTO cannot satisfy.
        if ("response".equalsIgnoreCase(schemaType) && apiResourceIdentityResolver != null) {
            var hierarchy = apiResourceIdentityResolver.resolveHierarchy(canonicalPath, normalizedOperation);
            if (hierarchy.isPresent()) {
                xUiMap.put("hierarchy", hierarchy.get());
            }
            var calculationMemory = apiResourceIdentityResolver.resolveCalculationMemory(canonicalPath, normalizedOperation);
            if (calculationMemory.isPresent()) {
                xUiMap.put("calculationMemory", calculationMemory.get());
            }
            var progression = apiResourceIdentityResolver.resolveProgression(canonicalPath, normalizedOperation);
            if (progression.isPresent()) {
                xUiMap.put("progression", progression.get());
            }
            var timeline = apiResourceIdentityResolver.resolveTimeline(canonicalPath, normalizedOperation);
            if (timeline.isPresent()) {
                xUiMap.put("timeline", timeline.get());
            }
            var schedule = apiResourceIdentityResolver.resolveSchedule(canonicalPath, normalizedOperation);
            if (schedule.isPresent()) {
                xUiMap.put("schedule", schedule.get());
            }
            Optional<Map<String, Object>> resolvedIdentity = apiResourceIdentityResolver.resolve(
                    basePath,
                    canonicalPath,
                    normalizedOperation
            );
            if (resolvedIdentity.isEmpty()) {
                resolvedIdentity = apiResourceIdentityResolver.resolve(basePath);
            }
            if (resolvedIdentity.isPresent()) {
                Map<String, Object> identity = resolvedIdentity.get();
                Map<String, Object> publishedIdentity = new java.util.LinkedHashMap<>(identity);
                java.util.List<String> invalidFields = identity.values().stream()
                        .flatMap(value -> value instanceof java.util.Collection<?> collection
                                ? collection.stream()
                                : java.util.stream.Stream.of(value))
                        .map(String::valueOf)
                        .filter(field -> !hasSchemaProperty(schemaMap, field))
                        .distinct()
                        .toList();
                publishedIdentity.put("valid", invalidFields.isEmpty());
                if (!invalidFields.isEmpty()) {
                    publishedIdentity.put("invalidFields", invalidFields);
                    publishedIdentity.put("message", "Resource identity references fields not found in schema properties");
                }
                resourceMeta.put("identity", publishedIdentity);
            }
        }

        String customFieldResourceKey = resourceMeta.get("resourceKey") instanceof String key ? key : null;
        if (apiResourceIdentityResolver != null) {
            customFieldResourceKey = apiResourceIdentityResolver.resolveResourceKey(basePath, canonicalPath, normalizedOperation)
                    .orElse(customFieldResourceKey);
            customFieldResourceKey = apiResourceIdentityResolver
                    .resolveDtoCustomFieldResourceKey(canonicalPath, normalizedOperation, schemaType)
                    .orElse(customFieldResourceKey);
        }
        boolean hasFilterRequestBody = canonicalOperationResolver != null
                && canonicalOperationResolver.resolveRequestBodyType(canonicalPath, normalizedOperation)
                        .map(org.praxisplatform.uischema.filter.dto.GenericFilterDTO.class::isAssignableFrom)
                        .orElse(false);
        boolean isFilterOperationPath = "post".equalsIgnoreCase(normalizedOperation)
                && canonicalPath != null
                && (canonicalPath.endsWith("/filter")
                        || canonicalPath.endsWith("/filter/cursor")
                        || canonicalPath.endsWith("/by-ids"));
        boolean isFilterRequestSchema = "request".equalsIgnoreCase(schemaType)
                && (hasFilterRequestBody || isFilterOperationPath);
        boolean isCollectionGetResponse = "response".equalsIgnoreCase(schemaType)
                && "get".equalsIgnoreCase(normalizedOperation)
                && canonicalPath != null
                && !canonicalPath.contains("/{")
                && !canonicalPath.endsWith("/schemas")
                && !canonicalPath.endsWith("/actions")
                && !canonicalPath.endsWith("/surfaces")
                && !canonicalPath.endsWith("/capabilities")
                && !canonicalPath.contains("/options/")
                && !canonicalPath.contains("/stats/");
        boolean isCollectionFilterResponse = "response".equalsIgnoreCase(schemaType)
                && (hasFilterRequestBody || isFilterOperationPath);
        if (apiResourceQuickFilterResolver != null
                && (isFilterRequestSchema || isCollectionGetResponse || isCollectionFilterResponse)) {
            List<Map<String, Object>> quickFilters = apiResourceQuickFilterResolver.resolve(basePath);
            if (!quickFilters.isEmpty()) {
                resourceMeta.put("quickFilters", quickFilters);
            }
        }
        boolean isNonFormEndpoint = isFilterRequestSchema
                || isCollectionGetResponse
                || isCollectionFilterResponse
                || isStatsOperationPath(canonicalPath)
                || (canonicalPath != null && (canonicalPath.contains("/options/") || canonicalPath.endsWith("/export")));
        if (isNonFormEndpoint) {
            xUiMap.remove("formLayout");
        } else {
            Optional<Map<String, Object>> methodFormLayout = apiResourceIdentityResolver == null
                    ? Optional.empty()
                    : apiResourceIdentityResolver.resolveMethodFormLayout(canonicalPath, normalizedOperation, schemaType);
            if (methodFormLayout.isPresent()) {
                xUiMap.put("formLayout", methodFormLayout.get());
            } else if (xUiMap.get("formLayout") == null) {
                if (componentFormLayout != null) {
                    xUiMap.put("formLayout", componentFormLayout);
                } else if (apiResourceIdentityResolver != null) {
                    Optional<Map<String, Object>> dtoFormLayout = apiResourceIdentityResolver.resolveDtoFormLayout(
                            canonicalPath,
                            normalizedOperation,
                            schemaType
                    );
                    if (dtoFormLayout.isPresent()) {
                        xUiMap.put("formLayout", dtoFormLayout.get());
                    }
                }
            }
        }
        boolean customFieldFilterRequest = customFieldSchemaEnricher != null && isFilterRequestSchema;
        String customFieldFingerprint = customFieldSchemaEnricher == null ? ""
                : customFieldSchemaEnricher.enrich(schemaMap, customFieldResourceKey, tenant, schemaType, customFieldFilterRequest);
        enrichPropertyOptionSources(schemaMap, effectiveSchemaBasePath);
        if (isFilterRequestSchema && apiResourceIdentityResolver != null) {
            inheritFilterMetadataFromResourceResponse(schemaMap, canonicalPath, normalizedOperation, pathsNode, allSchemas);
        }
        enrichArrayItemSchemasInline(schemaMap, allSchemas);
        enrichReferencedComponentSchemas(schemaMap, allSchemas);
        String dateRangeShortcutFingerprint = dateRangeShortcutSchemaEnricher == null ? ""
                : dateRangeShortcutSchemaEnricher.enrich(schemaMap, customFieldResourceKey, tenant, locale, schemaType);
        propagateArrayEnumOptionsRecursive(schemaMap, allSchemas);
        boolean isResourceItemOrCollectionResponse = "response".equalsIgnoreCase(schemaType)
                && canonicalPath != null
                && !canonicalPath.endsWith("/schemas")
                && !canonicalPath.endsWith("/actions")
                && !canonicalPath.endsWith("/surfaces")
                && !canonicalPath.endsWith("/capabilities")
                && !canonicalPath.contains("/options/")
                && !canonicalPath.contains("/option-sources/")
                && !canonicalPath.contains("/stats/")
                && (isCollectionGetResponse
                        || isCollectionFilterResponse
                        || "get".equalsIgnoreCase(normalizedOperation));
        if (resourceSortabilitySchemaEnricher != null && isResourceItemOrCollectionResponse) {
            resourceSortabilitySchemaEnricher.enrich(schemaMap, effectiveSchemaBasePath, schemaType);
        }
        String authorizationFingerprint = "";
        if (filteredSchemaAuthorizationEnricher != null) {
            String rawAuthzFp = filteredSchemaAuthorizationEnricher.enrich(
                    schemaMap,
                    customFieldResourceKey,
                    canonicalPath,
                    normalizedOperation,
                    schemaType
            );
            if (StringUtils.hasText(rawAuthzFp)) {
                authorizationFingerprint = rawAuthzFp.trim();
            }
        }
        if (reactiveDeterminationMetadataCompiler != null && "request".equalsIgnoreCase(schemaType)) {
            String schemaOperationId = pathsNode.path("operationId").asText(null);
            CanonicalOperationRef exactSchemaOperation = new CanonicalOperationRef(
                    operationRef.group(),
                    schemaOperationId,
                    canonicalPath,
                    operationRef.method()
            );
            JsonNode enrichedSchemaNode = objectMapper.valueToTree(schemaMap);
            List<Map<String, Object>> determinations = reactiveDeterminationMetadataCompiler.compile(
                    exactSchemaOperation,
                    schemaType,
                    rootNode,
                    enrichedSchemaNode
            );
            if (!determinations.isEmpty()) {
                xUiMap.put(REACTIVE_DETERMINATIONS, determinations);
            }
        }
        schemaMap.put(X_UI, xUiMap);

        // 4) Canonicalize and hash the final payload (com cache por schemaId)
        CanonicalSchemaRef schemaRef = schemaReferenceResolver.resolve(
                canonicalPath,
                normalizedOperation,
                schemaType,
                includeInternalSchemas,
                tenant,
                locale,
                resolvedIdField,
                computedReadOnly
        );

        final String finalAuthzFingerprint = authorizationFingerprint;
        boolean hasDynamicContext = tenant != null
                || !customFieldFingerprint.isEmpty()
                || !dateRangeShortcutFingerprint.isEmpty()
                || !finalAuthzFingerprint.isEmpty();
        java.util.List<Object> cacheContextItems = new java.util.ArrayList<>();
        cacheContextItems.add(tenant);
        cacheContextItems.add(customFieldFingerprint);
        if (!dateRangeShortcutFingerprint.isEmpty()) {
            cacheContextItems.add(dateRangeShortcutFingerprint);
        }
        if (!finalAuthzFingerprint.isEmpty()) {
            cacheContextItems.add(finalAuthzFingerprint);
        }
        String hashCacheKey = !hasDynamicContext
                ? schemaRef.schemaId()
                : schemaRef.schemaId() + "|custom-context:" + org.praxisplatform.uischema.hash.SchemaHashUtil.sha256Hex(
                        objectMapper.valueToTree(cacheContextItems));
        String schemaHash = openApiDocumentService.getOrComputeSchemaHash(
                hashCacheKey,
                () -> {
                    Map<String, Object> structural = buildStructuralSchemaPayload(schemaMap);
                    if (finalAuthzFingerprint.isEmpty()) {
                        return objectMapper.valueToTree(structural);
                    }
                    ObjectNode envelope = objectMapper.createObjectNode();
                    envelope.set("schema", objectMapper.valueToTree(structural));
                    envelope.put("authorizationFingerprint", finalAuthzFingerprint);
                    return envelope;
                }
        );
        String eTag = "\"" + schemaHash + "\""; // strong ETag
        org.springframework.http.CacheControl responseCache = org.springframework.http.CacheControl
                .maxAge(0, java.util.concurrent.TimeUnit.SECONDS).mustRevalidate();
        responseCache = hasDynamicContext
                ? responseCache.cachePrivate() : responseCache.cachePublic();
        String[] varyHeaders = (filteredSchemaAuthorizationEnricher != null || !finalAuthzFingerprint.isEmpty())
                ? new String[]{"Accept-Encoding", "Accept-Language", "Authorization", "Cookie", "X-Tenant", "X-Tenant-ID", "X-Tenant-Realm", "X-Organization-ID"}
                : dateRangeShortcutFingerprint.isEmpty()
                        ? new String[]{"Accept-Encoding", "X-Tenant", "X-Tenant-ID", "X-Tenant-Realm", "X-Organization-ID"}
                        : new String[]{"Accept-Encoding", "Accept-Language", "X-Tenant", "X-Tenant-ID", "X-Tenant-Realm", "X-Organization-ID"};

        // 5) Conditional request handling (If-None-Match)
        if (org.praxisplatform.uischema.http.IfNoneMatchUtils.matches(ifNoneMatch, eTag)) {
            return org.springframework.http.ResponseEntity
                    .status(org.springframework.http.HttpStatus.NOT_MODIFIED)
                    .eTag(eTag)
                    .header("X-Schema-Hash", schemaHash)
                    .header("X-Praxis-Schema-Publication", java.util.Objects.toString(openApiDocumentService.admittedPublicationRevision(), ""))
                    .header("Access-Control-Expose-Headers", "ETag,X-Schema-Hash,X-Praxis-Schema-Publication")
                    .cacheControl(responseCache)
                    .varyBy(varyHeaders)
                    .build();
        }

        // Examples are excluded from the structural validator and only needed on 200.
        Map<String, Object> operationExamples = resolveOperationExamples(pathsNode, xUiMap, schemaType);
        if (!operationExamples.isEmpty()) {
            xUiMap.put(OPERATION_EXAMPLES, operationExamples);
        }

        return org.springframework.http.ResponseEntity
                .ok()
                .eTag(eTag)
                .header("X-Schema-Hash", schemaHash)
                .header("X-Praxis-Schema-Publication", java.util.Objects.toString(openApiDocumentService.admittedPublicationRevision(), ""))
                    .header("Access-Control-Expose-Headers", "ETag,X-Schema-Hash,X-Praxis-Schema-Publication")
                .cacheControl(responseCache)
                .varyBy(varyHeaders)
                .body(schemaMap);
    }

    // Convenience overload preserving 9-parameter signature (without resourcePath)
    public org.springframework.http.ResponseEntity<Map<String, Object>> getFilteredSchema(
            String path,
            String operation,
            boolean includeInternalSchemas,
            String schemaType,
            String idField,
            Boolean readOnly,
            String ifNoneMatch,
            String tenant,
            java.util.Locale locale) {
        return getFilteredSchema(path, null, operation, includeInternalSchemas, schemaType, idField, readOnly, ifNoneMatch, tenant, locale);
    }

    // Convenience overload used by unit tests and callers without idField param.
    public org.springframework.http.ResponseEntity<Map<String, Object>> getFilteredSchema(
            String path,
            String operation,
            boolean includeInternalSchemas,
            String schemaType,
            String ifNoneMatch,
            String tenant,
            java.util.Locale locale) {
        return getFilteredSchema(path, null, operation, includeInternalSchemas, schemaType, null, null, ifNoneMatch, tenant, locale);
    }

    /**
     * Resolve o {@code idField} final a ser exposto em {@code x-ui.resource.idField}.
     *
     * <p>
     * A prioridade atual e: parametro explicito da requisicao; identificador canonico do recurso
     * quando presente no schema materializado (ou em schemas de request); identidade propria da
     * resposta derivada via {@code id} ou {@code *Id}; e, por fim, fallback conservador.
     * </p>
     */
    private String resolveIdField(String requestedIdField,
                                  Map<String, Object> schemaMap,
                                  JsonNode rootNode,
                                  String basePath,
                                  String schemaType) {
        return new FilteredSchemaProjection(objectMapper).resolveIdField(requestedIdField, schemaMap, rootNode, basePath, schemaType);
    }

    /**
     * Deriva o path base do recurso a partir de um path de operacao.
     *
     * <p>
     * Remove sufixos conhecidos de operacoes do recurso, filtro, options e stats para permitir calculo de
     * capacidades e metadados em {@code x-ui.resource}.
     * </p>
     */
    private String deriveBasePathFrom(String fullPath) {
        return new FilteredSchemaProjection(objectMapper).deriveBasePathFrom(fullPath);
    }

    private static final Set<String> UNTYPED_RELATED_SCHEMA_NAMES = Set.of(
            "PageObject",
            "CursorPageObject",
            "Object",
            "Page",
            "ListObject",
            "CollectionObject"
    );

    private record RelatedChildSchemaFallback(
            FilteredSchemaProjection.Selection selection,
            JsonNode rootNode,
            String basePath
    ) {
    }

    private static boolean isUntypedRelatedChildSchema(String schemaName, JsonNode schemaNode) {
        if (schemaNode == null || schemaNode.isMissingNode()) {
            return true;
        }
        if (StringUtils.hasText(schemaName) && UNTYPED_RELATED_SCHEMA_NAMES.contains(schemaName)) {
            return true;
        }
        if (schemaNode.isObject()) {
            JsonNode propertiesNode = schemaNode.path(PROPERTIES);
            return propertiesNode.isMissingNode() || !propertiesNode.isObject() || !propertiesNode.fieldNames().hasNext();
        }
        return false;
    }

    private RelatedChildSchemaFallback resolveRelatedChildResponseSelection(
            String childResourcePath,
            FilteredSchemaProjection projection,
            String currentGroupName,
            JsonNode currentRootNode
    ) {
        String normalizedChildPath = normalizeChildResourceBasePath(childResourcePath);
        if (!StringUtils.hasText(normalizedChildPath)) {
            return null;
        }
        Map<String, JsonNode> loadedDocs = new HashMap<>();
        if (StringUtils.hasText(currentGroupName) && currentRootNode != null) {
            loadedDocs.put(currentGroupName, currentRootNode);
        }
        RelatedChildSchemaFallback direct = resolveRelatedChildFromBasePath(normalizedChildPath, projection, loadedDocs);
        if (direct != null) {
            return direct;
        }
        String alternateBasePath = normalizedChildPath.startsWith("/api/")
                ? normalizedChildPath.substring(4)
                : ("/api".equals(normalizedChildPath) ? "/" : "/api" + normalizedChildPath);
        return resolveRelatedChildFromBasePath(alternateBasePath, projection, loadedDocs);
    }

    private RelatedChildSchemaFallback resolveRelatedChildFromBasePath(
            String childBasePath,
            FilteredSchemaProjection projection,
            Map<String, JsonNode> loadedDocs
    ) {
        String prefix = "/".equals(childBasePath) ? "" : childBasePath;
        String[][] candidates = new String[][]{
                {prefix + "/{id}", "get"},
                {prefix + "/all", "get"},
                {prefix + "/filter", "post"},
                {"/".equals(childBasePath) ? "/" : prefix, "get"}
        };
        for (String[] candidate : candidates) {
            String candidatePath = candidate[0];
            String candidateMethod = candidate[1];
            CanonicalOperationRef candidateRef = canonicalOperationResolver.resolve(candidatePath, candidateMethod);
            String candidateGroup = candidateRef.group();
            JsonNode candidateRoot = candidateGroup == null ? null : loadedDocs.computeIfAbsent(
                    candidateGroup,
                    group -> OpenApiDocumentReaders.readOnlyGroupDocument(openApiDocumentService, group, false)
            );
            if (candidateRoot == null) {
                continue;
            }
            String resolvedPath = openApiDocumentService.resolveDocumentPath(
                    candidateRoot.path(PATHS),
                    candidatePath,
                    candidateMethod
            );
            if (!StringUtils.hasText(resolvedPath)) {
                continue;
            }
            JsonNode opNode = candidateRoot.path(PATHS).path(resolvedPath).path(candidateMethod);
            if (opNode.isMissingNode()) {
                continue;
            }
            try {
                FilteredSchemaProjection.Selection selection = projection.select(
                        candidateRoot,
                        resolvedPath,
                        candidateMethod,
                        "response"
                );
                if (!isUntypedRelatedChildSchema(selection.schemaName(), selection.schema())) {
                    return new RelatedChildSchemaFallback(selection, candidateRoot, deriveBasePathFrom(resolvedPath));
                }
            } catch (ResponseStatusException ignored) {
                // Keep probing remaining canonical child endpoints.
            }
        }
        return null;
    }

    private static String normalizeChildResourceBasePath(String rawPath) {
        if (!StringUtils.hasText(rawPath)) {
            return null;
        }
        String normalized = rawPath.trim().replaceAll("/+", "/");
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        while (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    /**
     * Materializa no request de stats o schema concreto de filtro do mesmo recurso.
     *
     * <p>O Springdoc preserva o envelope de {@code GroupByStatsRequest<FD>} e
     * {@code TimeSeriesStatsRequest<FD>}, mas pode apagar o tipo parametrico {@code FD}, publicando
     * {@code filter} apenas como {@code object}. O endpoint irmao {@code /filter} continua contendo
     * o {@code FilterDTO} concreto. Esta etapa reutiliza essa evidencia OpenAPI canonica para que
     * {@code /schemas/filtered} nao perca a conformidade de campos nas operacoes analiticas.</p>
     */
    private void materializeStatsFilterSchema(
            ObjectNode statsRequestSchema,
            JsonNode rootNode,
            String canonicalPath
    ) {
        if (!isStatsOperationPath(canonicalPath)) {
            return;
        }

        JsonNode propertiesNode = statsRequestSchema.path(PROPERTIES);
        JsonNode currentFilterSchema = propertiesNode.path("filter");
        JsonNode allSchemas = rootNode.path(COMPONENTS).path(SCHEMAS);
        if (!(propertiesNode instanceof ObjectNode properties)
                || currentFilterSchema.isMissingNode()
                || hasDeclaredSchemaProperties(currentFilterSchema, allSchemas)) {
            return;
        }

        String filterPath = deriveBasePathFrom(canonicalPath) + "/filter";
        JsonNode filterOperation = rootNode.path(PATHS).path(filterPath).path("post");
        if (filterOperation.isMissingNode()) {
            return;
        }

        JsonNode filterRequestSchema = openApiDocsSupport.selectPreferredContentNode(
                filterOperation.path("requestBody").path("content")
        ).path("schema");
        JsonNode concreteFilterSchema = resolveRequestSchemaNode(
                filterRequestSchema,
                allSchemas
        );
        if (concreteFilterSchema == null || !concreteFilterSchema.isObject()) {
            return;
        }

        properties.set("filter", concreteFilterSchema.deepCopy());
        LOGGER.info(
                "Schema concreto de filtro materializado em request de stats '{}' a partir de '{}'",
                canonicalPath,
                filterPath
        );
    }

    private boolean isStatsOperationPath(String path) {
        return path != null && (
                path.endsWith("/stats/group-by")
                        || path.endsWith("/stats/timeseries")
                        || path.endsWith("/stats/distribution")
                        || path.endsWith("/stats/comparison")
        );
    }

    private JsonNode resolveRequestSchemaNode(JsonNode requestSchema, JsonNode allSchemas) {
        if (requestSchema == null || requestSchema.isMissingNode()) {
            return null;
        }
        if (requestSchema.has(REF)) {
            JsonNode referenced = allSchemas.path(extractSchemaNameFromRef(requestSchema.path(REF).asText()));
            return referenced.isMissingNode() ? null : referenced;
        }
        JsonNode extracted = tryExtractFilterSchemaFromInline(requestSchema, allSchemas);
        return extracted != null ? extracted : requestSchema;
    }

    private boolean hasDeclaredSchemaProperties(JsonNode schema, JsonNode allSchemas) {
        JsonNode candidate = schema;
        if (schema.has(REF)) {
            candidate = allSchemas.path(extractSchemaNameFromRef(schema.path(REF).asText()));
        }
        return candidate != null
                && !candidate.isMissingNode()
                && candidate.path(PROPERTIES).fieldNames().hasNext();
    }

    /**
     * Calcula capacidades canonicas do recurso a partir da presenca de operacoes no OpenAPI.
     *
     * <p>
     * O resultado alimenta {@code x-ui.resource.capabilities} e resume se o recurso expoe
     * operacoes como create, update, delete, filter, options e stats.
     *
     * <p>
     * {@code update} considera tanto {@code PUT/PATCH /{id}} quanto operacoes item-level de
     * manutencao parcial orientadas a recurso, por exemplo {@code PATCH /{id}/profile}.
     * </p>
     */
    private Map<String, Boolean> computeCapabilities(JsonNode rootNode, String basePath) {
        return canonicalCapabilityResolver.resolve(rootNode, basePath);
    }

    @SuppressWarnings("unchecked")
    private void enrichPropertyOptionSources(Map<String, Object> schemaMap, String basePath) {
        OptionSourceRegistry optionSourceRegistry = optionSourceRegistryProvider != null
                ? optionSourceRegistryProvider.getIfAvailable()
                : null;
        Object rawProperties = schemaMap.get(PROPERTIES);
        if (!(rawProperties instanceof Map<?, ?> properties)) {
            return;
        }
        for (Map.Entry<?, ?> entry : properties.entrySet()) {
            if (!(entry.getKey() instanceof String fieldName) || !(entry.getValue() instanceof Map<?, ?> rawFieldSchema)) {
                continue;
            }
            Map<String, Object> fieldSchema = (Map<String, Object>) rawFieldSchema;
            OptionSourceDescriptor descriptor = optionSourceRegistry == null || basePath == null || basePath.isBlank()
                    ? null
                    : resolveFieldOptionSource(optionSourceRegistry, basePath, fieldName, fieldSchema);
            Map<String, Object> fieldXUi = existingNestedMap(fieldSchema, X_UI);
            Map<String, Object> optionSourceMeta = fieldXUi == null ? null : existingNestedMap(fieldXUi, "optionSource");
            if (descriptor == null && optionSourceMeta == null) {
                continue;
            }
            fieldXUi = ensureNestedMap(fieldSchema, X_UI);
            optionSourceMeta = ensureNestedMap(fieldXUi, "optionSource");
            Map<String, Object> mergedOptionSourceMeta = descriptor == null
                    ? new LinkedHashMap<>()
                    : new LinkedHashMap<>(descriptor.toMetadataMap());
            mergeMissingPublicOptionSourceMetadata(mergedOptionSourceMeta, optionSourceMeta);
            Map<String, Object> sanitized = sanitizeOptionSourceMetadata(mergedOptionSourceMeta);
            if (sanitized.isEmpty()) {
                fieldXUi.remove("optionSource");
                continue;
            }
            optionSourceMeta.clear();
            optionSourceMeta.putAll(sanitized);
        }
    }

    @SuppressWarnings("unchecked")
    private void mergeMissingPublicOptionSourceMetadata(
            Map<String, Object> target,
            Map<String, Object> candidate
    ) {
        if (candidate == null || candidate.isEmpty()) {
            return;
        }
        candidate.forEach((key, value) -> {
            if (!OPTION_SOURCE_PUBLIC_KEYS.contains(key)) {
                return;
            }
            Set<String> nestedAllowedKeys = OPTION_SOURCE_PUBLIC_NESTED_KEYS.get(key);
            if (nestedAllowedKeys != null && value instanceof Map<?, ?> nestedCandidate) {
                Map<String, Object> sanitizedNested = sanitizeNestedOptionSourceMetadata(key, nestedCandidate, nestedAllowedKeys);
                Object existing = target.get(key);
                if (existing instanceof Map<?, ?> existingMap) {
                    Map<String, Object> mergedNested = new LinkedHashMap<>((Map<String, Object>) existingMap);
                    sanitizedNested.forEach(mergedNested::putIfAbsent);
                    target.put(key, mergedNested);
                } else if (!sanitizedNested.isEmpty()) {
                    target.putIfAbsent(key, sanitizedNested);
                }
                return;
            }
            target.putIfAbsent(key, value);
        });
    }

    private Map<String, Object> sanitizeOptionSourceMetadata(Map<?, ?> candidate) {
        return sanitizeOptionSourceMetadata(candidate, 0);
    }

    private Map<String, Object> sanitizeOptionSourceMetadata(Map<?, ?> candidate, int nestedOptionSourceDepth) {
        Map<String, Object> sanitized = new LinkedHashMap<>();
        if (candidate == null || candidate.isEmpty()) {
            return sanitized;
        }
        candidate.forEach((rawKey, value) -> {
            if (rawKey instanceof String key
                    && OPTION_SOURCE_PUBLIC_KEYS.contains(key)
                    && !OPTION_SOURCE_PRIVATE_KEYS.contains(key)) {
                if (nestedOptionSourceDepth > 0 && "filtering".equals(key)) {
                    return;
                }
                sanitized.put(key, sanitizeOptionSourceValue(
                        key, value, OPTION_SOURCE_PUBLIC_NESTED_KEYS.get(key), nestedOptionSourceDepth));
            }
        });
        sanitized.values().removeIf(Objects::isNull);
        return sanitized;
    }

    private Map<String, Object> sanitizeNestedOptionSourceMetadata(
            String parentKey,
            Map<?, ?> candidate,
            Set<String> allowedKeys
    ) {
        Map<String, Object> sanitized = new LinkedHashMap<>();
        candidate.forEach((rawKey, value) -> {
            if (rawKey instanceof String key
                    && allowedKeys.contains(key)
                    && !OPTION_SOURCE_PRIVATE_KEYS.contains(key)) {
                sanitized.put(key, sanitizeOptionSourceValue(parentKey + "." + key, value, null, 0));
            }
        });
        sanitized.values().removeIf(Objects::isNull);
        return sanitized;
    }

    private Object sanitizeOptionSourceValue(
            String path,
            Object value,
            Set<String> allowedMapKeys,
            int nestedOptionSourceDepth
    ) {
        if ("filtering.availableFilters.optionSource".equals(path) && value instanceof Map<?, ?> nestedOptionSource) {
            if (nestedOptionSourceDepth >= 1) {
                return null;
            }
            Map<String, Object> sanitizedNested = sanitizeOptionSourceMetadata(nestedOptionSource, nestedOptionSourceDepth + 1);
            return sanitizedNested.isEmpty() ? null : sanitizedNested;
        }
        if (value instanceof Map<?, ?> mapValue) {
            Set<String> effectiveAllowedKeys = allowedMapKeys != null ? allowedMapKeys : OPTION_SOURCE_PUBLIC_DEEP_KEYS.get(path);
            if (effectiveAllowedKeys == null) {
                Map<String, Object> sanitized = new LinkedHashMap<>();
                mapValue.forEach((rawKey, nestedValue) -> {
                    if (rawKey instanceof String key && !OPTION_SOURCE_PRIVATE_KEYS.contains(key)) {
                        sanitized.put(key, sanitizeOptionSourceValue(
                                path + "." + key, nestedValue, null, nestedOptionSourceDepth));
                    }
                });
                sanitized.values().removeIf(Objects::isNull);
                return sanitized;
            }
            Map<String, Object> sanitized = new LinkedHashMap<>();
            mapValue.forEach((rawKey, nestedValue) -> {
                if (rawKey instanceof String key
                        && effectiveAllowedKeys.contains(key)
                        && !OPTION_SOURCE_PRIVATE_KEYS.contains(key)) {
                    sanitized.put(key, sanitizeOptionSourceValue(
                            path + "." + key, nestedValue, null, nestedOptionSourceDepth));
                }
            });
            sanitized.values().removeIf(Objects::isNull);
            return sanitized;
        }
        if (value instanceof List<?> listValue) {
            List<Object> sanitized = listValue.stream()
                    .map(item -> sanitizeOptionSourceValue(
                            path, item, OPTION_SOURCE_PUBLIC_DEEP_KEYS.get(path), nestedOptionSourceDepth))
                    .filter(Objects::nonNull)
                    .toList();
            return sanitized;
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    private OptionSourceDescriptor resolveFieldOptionSource(
            OptionSourceRegistry optionSourceRegistry,
            String basePath,
            String fieldName,
            Map<String, Object> fieldSchema
    ) {
        Object rawXUi = fieldSchema.get(X_UI);
        if (rawXUi instanceof Map<?, ?> xUi) {
            Object endpoint = ((Map<String, Object>) xUi).get(FieldConfigProperties.ENDPOINT.getValue());
            OptionSourceEndpointRef endpointRef = parseOptionSourceEndpoint(endpoint);
            if (endpointRef != null) {
                OptionSourceDescriptor descriptor = optionSourceRegistry
                        .resolveByResourcePathAndKey(endpointRef.resourcePath(), endpointRef.sourceKey())
                        .orElse(null);
                if (descriptor != null) {
                    return descriptor;
                }
            }
        }
        return optionSourceRegistry
                .resolveByResourcePathAndField(basePath, fieldName)
                .orElse(null);
    }

    private OptionSourceEndpointRef parseOptionSourceEndpoint(Object endpoint) {
        if (!(endpoint instanceof String rawEndpoint) || rawEndpoint.isBlank()) {
            return null;
        }
        String path = endpointPath(rawEndpoint);
        int marker = path.indexOf("/option-sources/");
        if (marker <= 0) {
            return null;
        }
        String resourcePath = normalizePath(path.substring(0, marker));
        String suffix = path.substring(marker + "/option-sources/".length());
        int nextSlash = suffix.indexOf('/');
        if (nextSlash <= 0) {
            return null;
        }
        String sourceKey = suffix.substring(0, nextSlash);
        String operationPath = suffix.substring(nextSlash);
        if (!operationPath.startsWith("/options/")) {
            return null;
        }
        return new OptionSourceEndpointRef(resourcePath, sourceKey);
    }

    private String endpointPath(String rawEndpoint) {
        String candidate = rawEndpoint.trim();
        int queryIndex = candidate.indexOf('?');
        if (queryIndex >= 0) {
            candidate = candidate.substring(0, queryIndex);
        }
        int hashIndex = candidate.indexOf('#');
        if (hashIndex >= 0) {
            candidate = candidate.substring(0, hashIndex);
        }
        try {
            URI uri = URI.create(candidate);
            if (uri.getPath() != null && !uri.getPath().isBlank()) {
                candidate = uri.getPath();
            }
        } catch (IllegalArgumentException ignored) {
            // Keep the literal path when the endpoint is not an absolute URI.
        }
        return normalizePath(candidate);
    }

    private String normalizePath(String path) {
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

    private record OptionSourceEndpointRef(String resourcePath, String sourceKey) {
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> ensureNestedMap(Map<String, Object> parent, String key) {
        Object existing = parent.get(key);
        if (existing instanceof Map<?, ?> existingMap) {
            return (Map<String, Object>) existingMap;
        }
        Map<String, Object> created = new LinkedHashMap<>();
        parent.put(key, created);
        return created;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> existingNestedMap(Map<String, Object> parent, String key) {
        Object existing = parent.get(key);
        return existing instanceof Map<?, ?> existingMap ? (Map<String, Object>) existingMap : null;
    }

    /**
     * Retorna {@code true} quando o schema ja contem a propriedade informada.
     */
    @SuppressWarnings("unchecked")
    private boolean hasSchemaProperty(Map<String, Object> schemaMap, String prop) {
        return new FilteredSchemaProjection(objectMapper).hasSchemaProperty(schemaMap, prop);
    }

    /** Reads one non-null type from either OpenAPI dialect without rewriting the published value. */
    private String singleNonNullSchemaType(Object typeValue) {
        if (typeValue instanceof JsonNode node) {
            return singleNonNullSchemaType(objectMapper.convertValue(node, Object.class));
        }
        if (typeValue instanceof String type) {
            return type.isBlank() || "null".equals(type) ? null : type;
        }
        if (!(typeValue instanceof Collection<?> types)) {
            return null;
        }
        String resolved = null;
        for (Object value : types) {
            if (!(value instanceof String type) || type.isBlank()) return null;
            if ("null".equals(type)) continue;
            if (resolved != null && !resolved.equals(type)) return null;
            resolved = type;
        }
        return resolved;
    }

    private void normalizeEmptyObjectProperties(Map<String, Object> schemaMap) {
        if (schemaMap == null || schemaMap.containsKey(PROPERTIES)) {
            return;
        }
        if ("object".equals(singleNonNullSchemaType(schemaMap.get("type")))) {
            schemaMap.put(PROPERTIES, new LinkedHashMap<>());
        }
    }

    private void logMissingIdField(String schemaType, String resolvedIdField, String schemaName) {
        if ("request".equalsIgnoreCase(schemaType)) {
            LOGGER.debug(
                    "x-ui.resource.idField='{}' derivado do recurso canonico nao esta presente no request schema '{}'",
                    resolvedIdField,
                    schemaName
            );
            return;
        }
        if (isStatsAggregateResponseSchema(schemaName)) {
            LOGGER.debug(
                    "x-ui.resource.idField='{}' derivado do recurso canonico nao esta presente no schema agregado de stats '{}'",
                    resolvedIdField,
                    schemaName
            );
            return;
        }
        LOGGER.warn(
                "x-ui.resource.idField='{}' nao encontrado nas propriedades do schema '{}'",
                resolvedIdField,
                schemaName
        );
    }

    private boolean isStatsAggregateResponseSchema(String schemaName) {
        return schemaName != null && schemaName.endsWith("StatsResponse");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> resolveOperationExamples(JsonNode operationNode, Map<String, Object> xUiMap, String schemaType) {
        Map<String, Object> derivedExamples = extractOperationExamples(operationNode, schemaType);
        Object explicitExamplesObj = xUiMap.get(OPERATION_EXAMPLES);
        if (!(explicitExamplesObj instanceof Map<?, ?> explicitExamplesMap)) {
            return derivedExamples;
        }

        Map<String, Object> explicitExamples = filterOperationExamplesBySchemaType((Map<String, Object>) explicitExamplesMap, schemaType);
        if (explicitExamples.isEmpty()) {
            return derivedExamples;
        }

        Map<String, Object> merged = new LinkedHashMap<>(derivedExamples);
        explicitExamples.forEach((side, value) -> {
            if (value instanceof Map<?, ?> explicitCollection) {
                Map<String, Object> mergedCollection = new LinkedHashMap<>();
                Object derivedCollectionObj = derivedExamples.get(side);
                if (derivedCollectionObj instanceof Map<?, ?> derivedCollection) {
                    mergedCollection.putAll((Map<String, Object>) derivedCollection);
                }
                mergedCollection.putAll((Map<String, Object>) explicitCollection);
                merged.put(side, mergedCollection);
            }
        });
        return merged;
    }

    private Map<String, Object> filterOperationExamplesBySchemaType(Map<String, Object> operationExamples, String schemaType) {
        Map<String, Object> filtered = new LinkedHashMap<>();
        if ("request".equalsIgnoreCase(schemaType) && operationExamples.containsKey("request")) {
            filtered.put("request", operationExamples.get("request"));
        }
        if ("response".equalsIgnoreCase(schemaType) && operationExamples.containsKey("response")) {
            filtered.put("response", operationExamples.get("response"));
        }
        return filtered;
    }

    @SuppressWarnings("unchecked")
    private void enrichArrayItemSchemasInline(Map<String, Object> schemaMap, JsonNode allSchemas) {
        if (schemaMap == null || allSchemas == null || allSchemas.isMissingNode() || !allSchemas.isObject()) {
            return;
        }

        enrichArrayItemSchemasInlineRecursive(schemaMap, allSchemas);
    }

    @SuppressWarnings("unchecked")
    private void enrichArrayItemSchemasInlineRecursive(Object schemaNode, JsonNode allSchemas) {
        enrichArrayItemSchemasInlineRecursive(schemaNode, allSchemas, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    @SuppressWarnings("unchecked")
    private void enrichArrayItemSchemasInlineRecursive(Object schemaNode, JsonNode allSchemas, Set<Object> visited) {
        if (schemaNode == null || !visited.add(schemaNode)) {
            return;
        }
        if (schemaNode instanceof Map<?, ?> rawSchemaNode) {
            Map<String, Object> typedSchemaNode = (Map<String, Object>) rawSchemaNode;
            enrichArrayItemSchemaInline(typedSchemaNode, allSchemas);
            typedSchemaNode.values().forEach(value -> enrichArrayItemSchemasInlineRecursive(value, allSchemas, visited));
            return;
        }

        if (schemaNode instanceof Collection<?> values) {
            values.forEach(value -> enrichArrayItemSchemasInlineRecursive(value, allSchemas, visited));
        }
    }

    @SuppressWarnings("unchecked")
    private void enrichArrayItemSchemaInline(Map<String, Object> propertySchema, JsonNode allSchemas) {
        Object rawXUi = propertySchema.get(X_UI);
        if (!(rawXUi instanceof Map<?, ?> xUi)) {
            return;
        }
        Object rawArray = xUi.get("array");
        if (!(rawArray instanceof Map<?, ?> array)) {
            return;
        }

        Map<String, Object> arrayConfig = (Map<String, Object>) array;
        if (arrayConfig.get("itemSchema") instanceof Map<?, ?>) {
            return;
        }

        Object rawRef = arrayConfig.get("itemSchemaRef");
        String ref = rawRef instanceof String refText ? refText : null;
        if (ref == null || ref.isBlank()) {
            ref = refFromItems(propertySchema);
        }
        if (ref == null || ref.isBlank()) {
            return;
        }

        Map<String, Object> itemSchema = buildInlineItemSchema(ref, allSchemas);
        if (!itemSchema.isEmpty()) {
            arrayConfig.put("itemSchema", itemSchema);
        }
    }

    @SuppressWarnings("unchecked")
    private String refFromItems(Map<String, Object> propertySchema) {
        Object rawItems = propertySchema.get(ITEMS);
        if (!(rawItems instanceof Map<?, ?> items)) {
            return null;
        }
        Object rawRef = ((Map<String, Object>) items).get(REF);
        return rawRef instanceof String ref ? ref : null;
    }

    private Map<String, Object> buildInlineItemSchema(String ref, JsonNode allSchemas) {
        String schemaName = extractSchemaNameFromRef(ref);
        if (schemaName == null || schemaName.isBlank()) {
            return Collections.emptyMap();
        }

        JsonNode componentSchema = allSchemas.path(schemaName);
        JsonNode properties = componentSchema.path(PROPERTIES);
        if (properties.isMissingNode() || !properties.isObject()) {
            return Collections.emptyMap();
        }

        Set<String> requiredFields = requiredFields(componentSchema.path("required"));
        List<Map<String, Object>> fields = new ArrayList<>();
        Iterator<Entry<String, JsonNode>> iterator = properties.fields();
        while (iterator.hasNext()) {
            Entry<String, JsonNode> property = iterator.next();
            Map<String, Object> field = objectMapper.convertValue(
                    property.getValue(),
                    new TypeReference<Map<String, Object>>() { }
            );
            field.putIfAbsent("name", property.getKey());
            if (requiredFields.contains(property.getKey())) {
                markInlineFieldRequired(field);
            }
            fields.add(field);
        }

        Map<String, Object> itemSchema = new LinkedHashMap<>();
        itemSchema.put("type", componentSchema.has("type")
                ? objectMapper.convertValue(componentSchema.get("type"), Object.class)
                : "object");
        itemSchema.put("fields", fields);
        return itemSchema;
    }

    private Set<String> requiredFields(JsonNode requiredNode) {
        if (requiredNode == null || !requiredNode.isArray()) {
            return Collections.emptySet();
        }

        Set<String> required = new LinkedHashSet<>();
        requiredNode.forEach(item -> {
            if (item.isTextual() && StringUtils.hasText(item.asText())) {
                required.add(item.asText());
            }
        });
        return required;
    }

    @SuppressWarnings("unchecked")
    private void markInlineFieldRequired(Map<String, Object> field) {
        field.put("required", true);
        Object rawXUi = field.get(X_UI);
        Map<String, Object> xUi;
        if (rawXUi instanceof Map<?, ?> existingXUi) {
            xUi = (Map<String, Object>) existingXUi;
        } else {
            xUi = new LinkedHashMap<>();
            field.put(X_UI, xUi);
        }
        xUi.put("required", true);
    }

    private void enrichReferencedComponentSchemas(Map<String, Object> schemaMap, JsonNode allSchemas) {
        if (schemaMap == null || allSchemas == null || allSchemas.isMissingNode() || !allSchemas.isObject()) {
            return;
        }

        Map<String, Object> referencedSchemas = new LinkedHashMap<>();
        collectReferencedComponentSchemasFromValue(
                schemaMap,
                allSchemas,
                referencedSchemas,
                new LinkedHashSet<>(),
                Collections.newSetFromMap(new IdentityHashMap<>())
        );
        if (referencedSchemas.isEmpty()) {
            return;
        }

        Map<String, Object> components = new LinkedHashMap<>();
        components.put(SCHEMAS, referencedSchemas);
        schemaMap.put(COMPONENTS, components);
    }

    private void collectReferencedComponentSchemasFromValue(Object value,
                                                            JsonNode allSchemas,
                                                            Map<String, Object> referencedSchemas,
                                                            Set<String> visitedSchemaNames,
                                                            Set<Object> visitedValues) {
        if (value == null) {
            return;
        }
        if (value instanceof JsonNode jsonNode) {
            collectReferencedComponentSchemas(jsonNode, allSchemas, referencedSchemas, visitedSchemaNames);
            return;
        }
        if (value instanceof Map<?, ?> map) {
            if (!visitedValues.add(map)) {
                return;
            }
            String ref = refText(map.get(REF));
            if (ref != null) {
                addReferencedComponentSchema(ref, allSchemas, referencedSchemas, visitedSchemaNames);
            }
            String itemSchemaRef = refText(map.get("itemSchemaRef"));
            if (itemSchemaRef != null && !itemSchemaRef.equals(ref)) {
                addReferencedComponentSchema(itemSchemaRef, allSchemas, referencedSchemas, visitedSchemaNames);
            }
            for (Object child : map.values()) {
                collectReferencedComponentSchemasFromValue(
                        child, allSchemas, referencedSchemas, visitedSchemaNames, visitedValues);
            }
            return;
        }
        if (value instanceof Collection<?> collection) {
            if (!visitedValues.add(collection)) {
                return;
            }
            for (Object item : collection) {
                collectReferencedComponentSchemasFromValue(
                        item, allSchemas, referencedSchemas, visitedSchemaNames, visitedValues);
            }
        }
    }

    private void collectReferencedComponentSchemas(JsonNode node,
                                                   JsonNode allSchemas,
                                                   Map<String, Object> referencedSchemas,
                                                   Set<String> visitedSchemaNames) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return;
        }

        if (node.isObject()) {
            String ref = refText(node.path(REF));
            if (ref == null) {
                ref = refText(node.path("itemSchemaRef"));
            }
            if (ref != null) {
                addReferencedComponentSchema(ref, allSchemas, referencedSchemas, visitedSchemaNames);
            }

            Iterator<Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Entry<String, JsonNode> field = fields.next();
                collectReferencedComponentSchemas(field.getValue(), allSchemas, referencedSchemas, visitedSchemaNames);
            }
            return;
        }

        if (node.isArray()) {
            for (JsonNode item : node) {
                collectReferencedComponentSchemas(item, allSchemas, referencedSchemas, visitedSchemaNames);
            }
        }
    }

    private String refText(Object value) {
        if (!(value instanceof String ref)) {
            return null;
        }
        return ref.startsWith("#/components/schemas/") ? ref : null;
    }

    private String refText(JsonNode node) {
        if (node == null || !node.isTextual()) {
            return null;
        }
        String ref = node.asText();
        return ref != null && ref.startsWith("#/components/schemas/") ? ref : null;
    }

    private void addReferencedComponentSchema(String ref,
                                              JsonNode allSchemas,
                                              Map<String, Object> referencedSchemas,
                                              Set<String> visitedSchemaNames) {
        String schemaName = extractSchemaNameFromRef(ref);
        if (schemaName == null || schemaName.isBlank() || !visitedSchemaNames.add(schemaName)) {
            return;
        }

        JsonNode componentSchema = allSchemas.path(schemaName);
        if (componentSchema.isMissingNode() || !componentSchema.isObject()) {
            return;
        }

        referencedSchemas.put(schemaName, objectMapper.convertValue(componentSchema, new TypeReference<Map<String, Object>>() { }));
        collectReferencedComponentSchemas(componentSchema, allSchemas, referencedSchemas, visitedSchemaNames);
    }

    private Map<String, Object> extractOperationExamples(JsonNode operationNode, String schemaType) {
        Map<String, Object> result = new LinkedHashMap<>();

        if ("request".equalsIgnoreCase(schemaType)) {
            Map<String, Object> requestExamples = extractExamplesFromContentNode(
                    openApiDocsSupport.selectPreferredContentNode(operationNode.path("requestBody").path("content"))
            );
            if (!requestExamples.isEmpty()) {
                result.put("request", requestExamples);
            }
        }

        if ("response".equalsIgnoreCase(schemaType)) {
            Map<String, Object> responseExamples = extractExamplesFromContentNode(
                    openApiDocsSupport.selectPreferredContentNode(operationNode.path("responses").path("200").path("content"))
            );
            if (!responseExamples.isEmpty()) {
                result.put("response", responseExamples);
            }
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
            Iterator<Entry<String, JsonNode>> fields = examplesNode.fields();
            while (fields.hasNext()) {
                Entry<String, JsonNode> entry = fields.next();
                Map<String, Object> exampleMeta = new LinkedHashMap<>();
                JsonNode exampleNode = entry.getValue();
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

    @SuppressWarnings("unchecked")
    private Map<String, Object> buildStructuralSchemaPayload(Map<String, Object> schemaMap) {
        Map<String, Object> structuralPayload = new LinkedHashMap<>(schemaMap);
        Object xUiObj = structuralPayload.get(X_UI);
        if (xUiObj instanceof Map<?, ?> xUiMap) {
            Map<String, Object> xUiCopy = new LinkedHashMap<>((Map<String, Object>) xUiMap);
            DOCUMENTATION_X_UI_KEYS.forEach(xUiCopy::remove);
            structuralPayload.put(X_UI, xUiCopy);
        }
        return structuralPayload;
    }

    /**
     * Tenta isolar o {@code FilterDTO} real a partir de um request inline que o encapsula.
     *
     * <p>
     * A heuristica prioriza a propriedade {@code filterDTO}. Na falta dela, procura a primeira
     * referencia cujo schema termine com {@code FilterDTO}. Se nada disso existir, o inline
     * original e preservado.
     * </p>
     */
    private JsonNode tryExtractFilterSchemaFromInline(JsonNode inlineSchema, JsonNode allSchemas) {
        return new FilteredSchemaProjection(objectMapper).tryExtractFilterSchemaFromInline(inlineSchema, allSchemas);
    }

    /**
     * Expande referencias internas {@code $ref} dentro do schema quando solicitado pelo cliente.
     *
     * <p>
     * Essa expansao atua apenas sobre referencias internas do mesmo documento OpenAPI e preserva a
     * semantica do schema filtrado para consumidores que preferem payload estrutural inline.
     * </p>
     */
    private void replaceInternalSchemas(ObjectNode schemaNode, JsonNode allSchemas) {
        replaceInternalSchemas(schemaNode, allSchemas, new LinkedHashSet<>());
    }

    private void replaceInternalSchemas(ObjectNode schemaNode, JsonNode allSchemas, Set<String> activeRefs) {
        if (schemaNode == null || allSchemas == null || allSchemas.isMissingNode() || !allSchemas.isObject()) {
            return;
        }
        List<String> pushedRefs = null;
        try {
            while (true) {
                JsonNode refNode = schemaNode.get(REF);
                if (refNode == null || !refNode.isTextual()) {
                    break;
                }
                String ref = refNode.asText();
                String refSchemaName = extractSchemaNameFromRef(ref);
                if (!StringUtils.hasText(refSchemaName)) {
                    break;
                }
                JsonNode refSchemaNode = allSchemas.path(refSchemaName);
                if (refSchemaNode.isMissingNode() || !refSchemaNode.isObject()) {
                    LOGGER.warn("Schema {} not found or not object", refSchemaName);
                    break;
                }
                if (!activeRefs.add(refSchemaName)) {
                    break;
                }
                if (pushedRefs == null) {
                    pushedRefs = new ArrayList<>(2);
                }
                pushedRefs.add(refSchemaName);
                LOGGER.info("Replacing $ref {} with full schema {}", ref, refSchemaName);
                inlineReferencedObject(schemaNode, (ObjectNode) refSchemaNode);
            }

            Iterator<Entry<String, JsonNode>> fields = schemaNode.fields();
            while (fields.hasNext()) {
                Entry<String, JsonNode> entry = fields.next();
                if (X_UI.equals(entry.getKey())) {
                    continue;
                }
                JsonNode val = entry.getValue();
                if (val instanceof ObjectNode childObj) {
                    replaceInternalSchemas(childObj, allSchemas, activeRefs);
                } else if (val != null && val.isArray()) {
                    for (JsonNode element : val) {
                        if (element instanceof ObjectNode elementObj) {
                            replaceInternalSchemas(elementObj, allSchemas, activeRefs);
                        }
                    }
                }
            }
        } finally {
            if (pushedRefs != null) {
                for (int i = pushedRefs.size() - 1; i >= 0; i--) {
                    activeRefs.remove(pushedRefs.get(i));
                }
            }
        }
    }

    private void inlineReferencedObject(ObjectNode target, ObjectNode refSchemaNode) {
        Map<String, JsonNode> siblings = null;
        Iterator<Entry<String, JsonNode>> existingFields = target.fields();
        while (existingFields.hasNext()) {
            Entry<String, JsonNode> entry = existingFields.next();
            if (!REF.equals(entry.getKey())) {
                if (siblings == null) {
                    siblings = new LinkedHashMap<>();
                }
                siblings.put(entry.getKey(), entry.getValue());
            }
        }
        target.removeAll();
        target.setAll(refSchemaNode.deepCopy());
        if (siblings != null) {
            for (Entry<String, JsonNode> sibling : siblings.entrySet()) {
                if (X_UI.equals(sibling.getKey())
                        && target.get(X_UI) instanceof ObjectNode targetXUi
                        && sibling.getValue() instanceof ObjectNode siblingXUi) {
                    mergeObjectNodesApplyingOverrides(targetXUi, siblingXUi);
                } else {
                    target.set(sibling.getKey(), sibling.getValue());
                }
            }
        }
    }

    private void mergeObjectNodesApplyingOverrides(ObjectNode target, ObjectNode overrides) {
        Iterator<Entry<String, JsonNode>> fields = overrides.fields();
        while (fields.hasNext()) {
            Entry<String, JsonNode> entry = fields.next();
            String key = entry.getKey();
            JsonNode overrideVal = entry.getValue();
            JsonNode existingVal = target.get(key);
            if (existingVal instanceof ObjectNode existingObj && overrideVal instanceof ObjectNode overrideObj) {
                mergeObjectNodesApplyingOverrides(existingObj, overrideObj);
            } else {
                target.set(key, overrideVal);
            }
        }
    }

    // processControlTypes method is now removed as its logic is integrated into processSpecialFields
    // and OpenApiUiUtils.determineSmartControlTypeByFieldName

    /**
     * Localiza o schema do corpo de requisicao para a operacao informada.
     */
    protected String findRequestSchema(JsonNode pathsNode) {
        JsonNode schemaNode = pathsNode
                .path("requestBody")
                .path("content")
                .path("application/json")
                .path("schema");

        if (!schemaNode.isMissingNode() && schemaNode.has(REF)) {
            return extractSchemaNameFromRef(schemaNode.path(REF).asText());
        }
        return null;
    }

    /**
     * Extrai apenas o nome do schema a partir de um {@code $ref}.
     */
    private String extractSchemaNameFromRef(String ref) {
        return new FilteredSchemaProjection(objectMapper).extractSchemaNameFromRef(ref);
    }

    // ------------------------------------------------------------------------
    // Metodos de resolucao automatica de grupos e cache
    // ------------------------------------------------------------------------

    /**
     * Delega a leitura do documento OpenAPI ao servico canonico de documentos.
     *
     * <p>
     * O controller nao mantem mais cache local nem fallback proprio. Toda a politica de fetch,
     * cache e erro estrutural pertence a {@link OpenApiDocumentService}.
     * </p>
     */
    private JsonNode getDocumentForGroup(String groupName) {
        return OpenApiDocumentReaders.readOnlyGroupDocument(openApiDocumentService, groupName, false);
    }

    /**
     * Limpa os caches estruturais compartilhados de documento OpenAPI e hash de schema.
     */
    public void clearDocumentCache() {
        openApiDocumentService.clearCaches();
    }

    @SuppressWarnings("unchecked")
    private void propagateArrayEnumOptionsRecursive(Object schemaNode, JsonNode allSchemas) {
        propagateArrayEnumOptionsRecursive(schemaNode, allSchemas, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    @SuppressWarnings("unchecked")
    private void propagateArrayEnumOptionsRecursive(Object schemaNode, JsonNode allSchemas, Set<Object> visited) {
        if (schemaNode == null || !visited.add(schemaNode)) {
            return;
        }
        if (schemaNode instanceof Map<?, ?> rawSchemaNode) {
            Map<String, Object> propSchema = (Map<String, Object>) rawSchemaNode;

            String type = singleNonNullSchemaType(propSchema.get("type"));
            if ("array".equals(type)) {
                Object rawItems = propSchema.get(ITEMS);
                if (rawItems instanceof Map<?, ?> itemsSchemaMap) {
                    Map<String, Object> itemsSchema = (Map<String, Object>) itemsSchemaMap;
                    List<Object> enumValues = null;

                    Object itemsEnum = itemsSchema.get("enum");
                    if (itemsEnum instanceof List<?> list && !list.isEmpty()) {
                        enumValues = (List<Object>) list;
                    }

                    if (enumValues == null && itemsSchema.containsKey(REF)) {
                        String ref = (String) itemsSchema.get(REF);
                        String refName = extractSchemaNameFromRef(ref);
                        if (refName != null && allSchemas != null && !allSchemas.isMissingNode()) {
                            JsonNode refSchema = allSchemas.path(refName);
                            if (refSchema != null && !refSchema.isMissingNode()) {
                                JsonNode enumNode = refSchema.path("enum");
                                if (enumNode != null && enumNode.isArray() && enumNode.size() > 0) {
                                    enumValues = new ArrayList<>();
                                    for (JsonNode val : enumNode) {
                                        if (val.isNull()) continue;
                                        if (val.isTextual()) {
                                            enumValues.add(val.asText());
                                        } else {
                                            enumValues.add(val.toString());
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (enumValues != null && !enumValues.isEmpty()) {
                        enumValues = enumValues.stream().filter(value -> value != null
                                && !(value instanceof JsonNode node && node.isNull())).toList();
                        Map<String, Object> parentXui = ensureNestedMap(propSchema, X_UI);
                        if (!parentXui.containsKey("options")) {
                            OpenApiUiUtils.populateUiOptionsFromEnum(parentXui, enumValues, this.objectMapper);
                        }
                        applyArrayEnumUiContract(parentXui, enumValues.size());
                    }
                }
            }

            new ArrayList<>(propSchema.values()).forEach(value -> propagateArrayEnumOptionsRecursive(value, allSchemas, visited));
            return;
        }

        if (schemaNode instanceof Collection<?> values) {
            new ArrayList<>(values).forEach(value -> propagateArrayEnumOptionsRecursive(value, allSchemas, visited));
        }
    }

    private void applyArrayEnumUiContract(Map<String, Object> xUi, int optionCount) {
        Object controlType = xUi.get(FieldConfigProperties.CONTROL_TYPE.getValue());
        if (controlType == null || FieldControlType.ARRAY.getValue().equals(controlType)) {
            xUi.put(
                    FieldConfigProperties.CONTROL_TYPE.getValue(),
                    OpenApiUiUtils.determineArrayEnumControlBySize(optionCount)
            );
        }
        xUi.remove("array");
    }

    @SuppressWarnings("unchecked")
    private void inheritFilterMetadataFromResourceResponse(
            Map<String, Object> filterSchemaMap,
            String canonicalPath,
            String normalizedOperation,
            JsonNode pathsNode,
            JsonNode allSchemas
    ) {
        if (filterSchemaMap == null || apiResourceIdentityResolver == null) {
            return;
        }
        var pairOpt = apiResourceIdentityResolver.resolveResourceDtoPair(canonicalPath, normalizedOperation);
        if (pairOpt.isEmpty()) {
            return;
        }
        var pair = pairOpt.get();
        Class<?> filterClass = pair.filterDtoClass();
        Class<?> responseClass = pair.responseDtoClass();
        if (filterClass == null || responseClass == null) {
            return;
        }

        Map<String, Object> allSchemasMap = allSchemas != null && allSchemas.isObject()
                ? new LazyJsonObjectMap(allSchemas, objectMapper)
                : Map.of();

        Map<String, Object> responseSchemaMap = null;
        JsonNode directResponseSchemaNode = allSchemas != null && allSchemas.isObject()
                ? allSchemas.path(responseClass.getSimpleName())
                : null;
        if (directResponseSchemaNode != null && directResponseSchemaNode.isObject()) {
            if (allSchemasMap.get(responseClass.getSimpleName()) instanceof Map<?, ?> rawResponseMap) {
                responseSchemaMap = (Map<String, Object>) rawResponseMap;
            }
        } else {
            JsonNode responseSchemaNode = pathsNode != null
                    ? pathsNode.path("responses").path("200").path("content").path("application/json").path("schema")
                    : null;
            if (responseSchemaNode != null && !responseSchemaNode.isMissingNode()) {
                Map<String, Object> candidate = objectMapper.convertValue(
                        responseSchemaNode, new TypeReference<Map<String, Object>>() { });
                responseSchemaMap = extractItemOrRootSchemaMap(candidate, allSchemasMap);
            }
        }
        if (responseSchemaMap == null) {
            io.swagger.v3.core.converter.ModelConverters converters = new io.swagger.v3.core.converter.ModelConverters();
            converters.addConverter(new org.praxisplatform.uischema.extension.CustomOpenApiResolver(objectMapper));
            io.swagger.v3.core.converter.ResolvedSchema resolved = converters.resolveAsResolvedSchema(
                    new io.swagger.v3.core.converter.AnnotatedType(responseClass).resolveAsRef(false)
            );
            if (resolved != null && resolved.schema != null) {
                responseSchemaMap = objectMapper.convertValue(
                        io.swagger.v3.core.util.Json.mapper().valueToTree(resolved.schema),
                        new TypeReference<Map<String, Object>>() { }
                );
            }
        }
        if (responseSchemaMap != null) {
            org.praxisplatform.uischema.extension.FilterFieldMetadataInheritanceSupport.inheritToSchemaMap(
                    filterSchemaMap,
                    filterClass,
                    responseSchemaMap,
                    allSchemasMap
            );
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractItemOrRootSchemaMap(
            Map<String, Object> schemaMap,
            Map<String, Object> allSchemasMap
    ) {
        if (schemaMap == null) {
            return null;
        }
        Object refObj = schemaMap.get(REF);
        if (refObj instanceof String ref && ref.startsWith("#/components/schemas/")) {
            String name = ref.substring("#/components/schemas/".length());
            if (allSchemasMap.get(name) instanceof Map<?, ?> resolved) {
                return extractItemOrRootSchemaMap((Map<String, Object>) resolved, allSchemasMap);
            }
        }
        Object propsObj = schemaMap.get(PROPERTIES);
        if (propsObj instanceof Map<?, ?> props) {
            if (props.get("data") instanceof Map<?, ?> dataMap) {
                return extractItemOrRootSchemaMap((Map<String, Object>) dataMap, allSchemasMap);
            }
            if (props.get("content") instanceof Map<?, ?> contentMap
                    && contentMap.get(ITEMS) instanceof Map<?, ?> itemMap) {
                return extractItemOrRootSchemaMap((Map<String, Object>) itemMap, allSchemasMap);
            }
        }
        return schemaMap;
    }

    private static final class LazyJsonObjectMap extends AbstractMap<String, Object> {
        private final JsonNode sourceObject;
        private final ObjectMapper objectMapper;
        private final Map<String, Object> memoized = new HashMap<>();

        private LazyJsonObjectMap(JsonNode sourceObject, ObjectMapper objectMapper) {
            this.sourceObject = sourceObject;
            this.objectMapper = objectMapper;
        }

        @Override
        public boolean containsKey(Object key) {
            return key instanceof String name && sourceObject.has(name);
        }

        @Override
        public Object get(Object key) {
            if (!(key instanceof String name)) {
                return null;
            }
            if (memoized.containsKey(name)) {
                return memoized.get(name);
            }
            JsonNode child = sourceObject.get(name);
            if (child == null || child.isMissingNode() || child.isNull()) {
                memoized.put(name, null);
                return null;
            }
            Object converted = objectMapper.convertValue(child, Object.class);
            memoized.put(name, converted);
            return converted;
        }

        @Override
        public int size() {
            return sourceObject.size();
        }

        @Override
        public Set<Entry<String, Object>> entrySet() {
            Set<Entry<String, Object>> entries = new LinkedHashSet<>(sourceObject.size());
            Iterator<String> fieldNames = sourceObject.fieldNames();
            while (fieldNames.hasNext()) {
                String name = fieldNames.next();
                entries.add(new SimpleImmutableEntry<>(name, get(name)));
            }
            return Collections.unmodifiableSet(entries);
        }
    }

}
