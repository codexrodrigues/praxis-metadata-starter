package org.praxisplatform.uischema.schema;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.capability.CanonicalCapabilityResolver;
import org.praxisplatform.uischema.controller.docs.OpenApiDocsSupport;
import org.praxisplatform.uischema.customfields.CustomFieldSchemaEnricher;
import org.praxisplatform.uischema.customfields.RequestHeaderResourceTenantContextResolver;
import org.praxisplatform.uischema.customfields.ResourceTenantContextResolver;
import org.praxisplatform.uischema.determination.ReactiveDeterminationMetadataCompiler;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.hash.SchemaHashUtil;
import org.praxisplatform.uischema.http.IfNoneMatchUtils;
import org.praxisplatform.uischema.openapi.CanonicalOperationRef;
import org.praxisplatform.uischema.openapi.CanonicalOperationResolver;
import org.praxisplatform.uischema.openapi.OpenApiContentSupport;
import org.praxisplatform.uischema.openapi.OpenApiDocumentReaders;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.util.OpenApiUiUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriUtils;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Canonical in-process service for {@code /schemas/filtered} structural resolution and projection.
 *
 * <p>
 * Executes canonical operation resolution, OpenAPI document lookup, {@code x-ui} enrichment,
 * custom-field tenant isolation, reactive determinations compilation, and structural hashing under
 * the shared cache read lock. Accepts an explicit {@link FilteredSchemaProjectionContext} so both
 * synchronous Servlet requests (delegated from {@code ApiDocsController}) and asynchronous SSE or
 * agent threads (without {@code RequestContextHolder}) produce identical structural schemas.
 * </p>
 */
public class FilteredSchemaProjectionService {

    private static final Logger LOGGER = LoggerFactory.getLogger(FilteredSchemaProjectionService.class);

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

    private static final Set<String> UNTYPED_RELATED_SCHEMA_NAMES = Set.of(
            "PageObject",
            "CursorPageObject",
            "Object",
            "Page",
            "ListObject",
            "CollectionObject"
    );

    private final ObjectMapper objectMapper;
    private final OpenApiDocsSupport openApiDocsSupport;
    private final OpenApiDocumentService openApiDocumentService;
    private final CanonicalOperationResolver canonicalOperationResolver;
    private final SchemaReferenceResolver schemaReferenceResolver;
    private final CanonicalCapabilityResolver canonicalCapabilityResolver;
    private final Supplier<OptionSourceRegistry> optionSourceRegistrySupplier;
    private final ReactiveDeterminationMetadataCompiler reactiveDeterminationMetadataCompiler;
    private final CustomFieldSchemaEnricher customFieldSchemaEnricher;
    private final ResourceTenantContextResolver resourceTenantContextResolver;
    private final ApiResourceIdentityResolver apiResourceIdentityResolver;
    private final ApiResourceQuickFilterResolver apiResourceQuickFilterResolver;
    private final DateRangeShortcutSchemaEnricher dateRangeShortcutSchemaEnricher;
    private final ResourceSortabilitySchemaEnricher resourceSortabilitySchemaEnricher;
    private final FilteredSchemaAuthorizationEnricher filteredSchemaAuthorizationEnricher;

    public FilteredSchemaProjectionService(
            ObjectMapper objectMapper,
            OpenApiDocsSupport openApiDocsSupport,
            OpenApiDocumentService openApiDocumentService,
            CanonicalOperationResolver canonicalOperationResolver,
            SchemaReferenceResolver schemaReferenceResolver,
            CanonicalCapabilityResolver canonicalCapabilityResolver,
            ObjectProvider<OptionSourceRegistry> optionSourceRegistryProvider,
            ReactiveDeterminationMetadataCompiler reactiveDeterminationMetadataCompiler,
            CustomFieldSchemaEnricher customFieldSchemaEnricher,
            ResourceTenantContextResolver resourceTenantContextResolver,
            ApiResourceIdentityResolver apiResourceIdentityResolver,
            ApiResourceQuickFilterResolver apiResourceQuickFilterResolver
    ) {
        this(
                objectMapper,
                openApiDocsSupport,
                openApiDocumentService,
                canonicalOperationResolver,
                schemaReferenceResolver,
                canonicalCapabilityResolver,
                optionSourceRegistryProvider != null ? optionSourceRegistryProvider::getIfAvailable : () -> null,
                reactiveDeterminationMetadataCompiler,
                customFieldSchemaEnricher,
                resourceTenantContextResolver,
                apiResourceIdentityResolver,
                apiResourceQuickFilterResolver,
                null,
                null,
                null
        );
    }

    public FilteredSchemaProjectionService(
            ObjectMapper objectMapper,
            OpenApiDocsSupport openApiDocsSupport,
            OpenApiDocumentService openApiDocumentService,
            CanonicalOperationResolver canonicalOperationResolver,
            SchemaReferenceResolver schemaReferenceResolver,
            CanonicalCapabilityResolver canonicalCapabilityResolver,
            ObjectProvider<OptionSourceRegistry> optionSourceRegistryProvider,
            ReactiveDeterminationMetadataCompiler reactiveDeterminationMetadataCompiler,
            CustomFieldSchemaEnricher customFieldSchemaEnricher,
            ResourceTenantContextResolver resourceTenantContextResolver,
            ApiResourceIdentityResolver apiResourceIdentityResolver,
            ApiResourceQuickFilterResolver apiResourceQuickFilterResolver,
            DateRangeShortcutSchemaEnricher dateRangeShortcutSchemaEnricher,
            ResourceSortabilitySchemaEnricher resourceSortabilitySchemaEnricher,
            FilteredSchemaAuthorizationEnricher filteredSchemaAuthorizationEnricher
    ) {
        this(
                objectMapper,
                openApiDocsSupport,
                openApiDocumentService,
                canonicalOperationResolver,
                schemaReferenceResolver,
                canonicalCapabilityResolver,
                optionSourceRegistryProvider != null ? optionSourceRegistryProvider::getIfAvailable : () -> null,
                reactiveDeterminationMetadataCompiler,
                customFieldSchemaEnricher,
                resourceTenantContextResolver,
                apiResourceIdentityResolver,
                apiResourceQuickFilterResolver,
                dateRangeShortcutSchemaEnricher,
                resourceSortabilitySchemaEnricher,
                filteredSchemaAuthorizationEnricher
        );
    }

    public FilteredSchemaProjectionService(
            ObjectMapper objectMapper,
            OpenApiDocsSupport openApiDocsSupport,
            OpenApiDocumentService openApiDocumentService,
            CanonicalOperationResolver canonicalOperationResolver,
            SchemaReferenceResolver schemaReferenceResolver,
            CanonicalCapabilityResolver canonicalCapabilityResolver,
            Supplier<OptionSourceRegistry> optionSourceRegistrySupplier,
            ReactiveDeterminationMetadataCompiler reactiveDeterminationMetadataCompiler,
            CustomFieldSchemaEnricher customFieldSchemaEnricher,
            ResourceTenantContextResolver resourceTenantContextResolver,
            ApiResourceIdentityResolver apiResourceIdentityResolver,
            ApiResourceQuickFilterResolver apiResourceQuickFilterResolver
    ) {
        this(
                objectMapper,
                openApiDocsSupport,
                openApiDocumentService,
                canonicalOperationResolver,
                schemaReferenceResolver,
                canonicalCapabilityResolver,
                optionSourceRegistrySupplier,
                reactiveDeterminationMetadataCompiler,
                customFieldSchemaEnricher,
                resourceTenantContextResolver,
                apiResourceIdentityResolver,
                apiResourceQuickFilterResolver,
                null,
                null,
                null
        );
    }

    public FilteredSchemaProjectionService(
            ObjectMapper objectMapper,
            OpenApiDocsSupport openApiDocsSupport,
            OpenApiDocumentService openApiDocumentService,
            CanonicalOperationResolver canonicalOperationResolver,
            SchemaReferenceResolver schemaReferenceResolver,
            CanonicalCapabilityResolver canonicalCapabilityResolver,
            Supplier<OptionSourceRegistry> optionSourceRegistrySupplier,
            ReactiveDeterminationMetadataCompiler reactiveDeterminationMetadataCompiler,
            CustomFieldSchemaEnricher customFieldSchemaEnricher,
            ResourceTenantContextResolver resourceTenantContextResolver,
            ApiResourceIdentityResolver apiResourceIdentityResolver,
            ApiResourceQuickFilterResolver apiResourceQuickFilterResolver,
            DateRangeShortcutSchemaEnricher dateRangeShortcutSchemaEnricher,
            ResourceSortabilitySchemaEnricher resourceSortabilitySchemaEnricher,
            FilteredSchemaAuthorizationEnricher filteredSchemaAuthorizationEnricher
    ) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
        this.openApiDocsSupport = openApiDocsSupport;
        this.openApiDocumentService = Objects.requireNonNull(openApiDocumentService, "openApiDocumentService");
        this.canonicalOperationResolver = Objects.requireNonNull(canonicalOperationResolver, "canonicalOperationResolver");
        this.schemaReferenceResolver = Objects.requireNonNull(schemaReferenceResolver, "schemaReferenceResolver");
        this.canonicalCapabilityResolver = Objects.requireNonNull(canonicalCapabilityResolver, "canonicalCapabilityResolver");
        this.optionSourceRegistrySupplier = optionSourceRegistrySupplier != null ? optionSourceRegistrySupplier : () -> null;
        this.reactiveDeterminationMetadataCompiler = reactiveDeterminationMetadataCompiler;
        this.customFieldSchemaEnricher = customFieldSchemaEnricher;
        this.resourceTenantContextResolver = resourceTenantContextResolver;
        this.apiResourceIdentityResolver = apiResourceIdentityResolver;
        this.apiResourceQuickFilterResolver = apiResourceQuickFilterResolver;
        this.dateRangeShortcutSchemaEnricher = dateRangeShortcutSchemaEnricher;
        this.resourceSortabilitySchemaEnricher = resourceSortabilitySchemaEnricher;
        this.filteredSchemaAuthorizationEnricher = filteredSchemaAuthorizationEnricher;
    }

    /**
     * Resolves and projects a canonical filtered schema in-process using an empty projection
     * context (falling back to the configured {@link ResourceTenantContextResolver} if active).
     */
    public FilteredSchemaProjectionResult project(FilteredSchemaProjectionRequest request) {
        return project(request, FilteredSchemaProjectionContext.empty());
    }

    /**
     * Resolves and projects a canonical filtered schema in-process using an explicit
     * {@link FilteredSchemaProjectionContext}. Safe to invoke from asynchronous threads without
     * {@code RequestContextHolder}.
     */
    public FilteredSchemaProjectionResult project(
            FilteredSchemaProjectionRequest request,
            FilteredSchemaProjectionContext context
    ) {
        ValidatedRequest validated = validateRequest(request);
        FilteredSchemaProjectionContext effectiveContext = context != null
                ? context
                : FilteredSchemaProjectionContext.empty();
        LocaleContext previousLocaleContext = null;
        boolean localeOverridden = false;
        if (effectiveContext.locale() != null) {
            previousLocaleContext = LocaleContextHolder.getLocaleContext();
            LocaleContextHolder.setLocale(effectiveContext.locale());
            localeOverridden = true;
        }
        try (FilteredSchemaProjectionScope ignored = FilteredSchemaProjectionScope.open(effectiveContext)) {
            String resolvedTenant = resolveTenantForInProcess(effectiveContext);
            String env = effectiveContext.resolveEffectiveEnv();
            String principalName = effectiveContext.principal() != null
                    ? effectiveContext.principal().getName()
                    : null;
            Set<String> authorities = effectiveContext.authorities();
            return openApiDocumentService.withReadOnlyDocumentProjection(() -> projectWithStableCache(
                    validated.effectivePath(),
                    validated.operation(),
                    validated.includeInternalSchemas(),
                    validated.normalizedSchemaType(),
                    validated.idField(),
                    validated.readOnly(),
                    validated.ifNoneMatch(),
                    resolvedTenant,
                    effectiveContext.effectiveLocale(),
                    effectiveContext.basePath(),
                    env,
                    principalName,
                    authorities
            ));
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

    /**
     * Resolves and projects a canonical filtered schema for an active HTTP Servlet request,
     * preserving the authoritative precedence of an authenticated {@link ResourceTenantContextResolver}.
     */
    public FilteredSchemaProjectionResult projectForHttp(
            FilteredSchemaProjectionRequest request,
            String headerTenant,
            Locale locale
    ) {
        ValidatedRequest validated = validateRequest(request);
        // An authenticated host resolver is authoritative, including an empty result.
        String resolvedTenant = resourceTenantContextResolver == null
                ? RequestHeaderResourceTenantContextResolver.normalize(headerTenant)
                : resourceTenantContextResolver.resolveTenant().orElse(null);
        try (FilteredSchemaProjectionScope ignored = FilteredSchemaProjectionScope.open(null)) {
            return openApiDocumentService.withReadOnlyDocumentProjection(() -> projectWithStableCache(
                    validated.effectivePath(),
                    validated.operation(),
                    validated.includeInternalSchemas(),
                    validated.normalizedSchemaType(),
                    validated.idField(),
                    validated.readOnly(),
                    validated.ifNoneMatch(),
                    resolvedTenant,
                    locale,
                    null,
                    null,
                    null,
                    Set.of()
            ));
        }
    }

    private String resolveTenantForInProcess(FilteredSchemaProjectionContext context) {
        if (context.tenant() != null) {
            return RequestHeaderResourceTenantContextResolver.normalize(context.tenant());
        }
        // Custom host resolvers (authenticated/tenant-claims) take precedence over raw headers,
        // whereas the default header-only resolver must not read RequestContextHolder in async scopes.
        if (resourceTenantContextResolver != null
                && !(resourceTenantContextResolver instanceof RequestHeaderResourceTenantContextResolver)) {
            return resourceTenantContextResolver.resolveTenant().orElse(null);
        }
        return context.resolveEffectiveTenant();
    }

    /** Clears shared OpenAPI document and structural schema-hash caches. */
    public void clearDocumentCache() {
        openApiDocumentService.clearCaches();
    }

    /** Extracts the referenced request schema name from an OpenAPI operation node, if present. */
    public String findRequestSchema(JsonNode operationNode) {
        if (operationNode == null) {
            return null;
        }
        JsonNode schemaNode = operationNode
                .path("requestBody")
                .path("content")
                .path("application/json")
                .path("schema");

        if (!schemaNode.isMissingNode() && schemaNode.has(REF)) {
            return extractSchemaNameFromRef(schemaNode.path(REF).asText());
        }
        return null;
    }

    private ValidatedRequest validateRequest(FilteredSchemaProjectionRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("FilteredSchemaProjectionRequest must not be null.");
        }
        String effectivePath = request.effectivePath();
        if (!StringUtils.hasText(effectivePath)) {
            throw new IllegalArgumentException("Parameter 'path' or 'resourcePath' is required.");
        }
        String schemaType = request.schemaType();
        if (!"response".equalsIgnoreCase(schemaType) && !"request".equalsIgnoreCase(schemaType)) {
            throw new IllegalArgumentException("Parameter 'schemaType' must be 'response' or 'request'.");
        }
        return new ValidatedRequest(
                effectivePath,
                request.operation(),
                request.includeInternalSchemas(),
                schemaType.toLowerCase(Locale.ROOT),
                request.idField(),
                request.readOnly(),
                request.ifNoneMatch()
        );
    }

    private FilteredSchemaProjectionResult projectWithStableCache(
            String path,
            String operation,
            boolean includeInternalSchemas,
            String schemaType,
            String idField,
            Boolean readOnly,
            String ifNoneMatch,
            String tenant,
            Locale locale,
            String contextBasePath,
            String env,
            String principalName,
            Set<String> authorities
    ) {
        if (!"response".equalsIgnoreCase(schemaType) && !"request".equalsIgnoreCase(schemaType)) {
            throw new IllegalArgumentException("Parameter 'schemaType' must be 'response' or 'request'.");
        }

        String decodedPath = UriUtils.decode(path, StandardCharsets.UTF_8).trim();
        if (!decodedPath.startsWith("/")) {
            decodedPath = "/" + decodedPath;
        }

        ResolvedOperation resolvedOperation = resolveOperation(decodedPath, operation, contextBasePath);
        CanonicalOperationRef operationRef = resolvedOperation.operationRef();
        String normalizedOperation = resolvedOperation.normalizedOperation();
        String groupName = resolvedOperation.groupName();
        JsonNode rootNode = resolvedOperation.rootNode();
        String canonicalPath = resolvedOperation.canonicalPath();
        JsonNode pathsNode = resolvedOperation.operationNode();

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

        Map<String, Object> schemaMap = objectMapper.convertValue(schemaNodeForResponse, new TypeReference<Map<String, Object>>() { });
        normalizeEmptyObjectProperties(schemaMap);
        Object componentCalculationMemory = schemaMap.get(X_UI) instanceof Map<?, ?> componentXUi
                ? componentXUi.get("calculationMemory")
                : null;
        @SuppressWarnings("unchecked")
        Map<String, Object> componentXUiMap = schemaMap.get(X_UI) instanceof Map<?, ?> cXui
                ? (Map<String, Object>) cXui
                : Map.of();
        Object componentFormLayout = componentXUiMap.get("formLayout");

        String basePath = deriveBasePathFrom(canonicalPath);

        JsonNode xUiNode = pathsNode.path(X_UI);
        Map<String, Object> xUiMap = objectMapper.convertValue(xUiNode, new TypeReference<Map<String, Object>>() { });
        if (xUiMap == null) {
            xUiMap = new HashMap<>();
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
        if (componentXUiMap.containsKey("fileAttachment")) {
            xUiMap.putIfAbsent("fileAttachment", componentXUiMap.get("fileAttachment"));
        }
        if (!"response".equalsIgnoreCase(schemaType)) {
            xUiMap.remove("hierarchy");
            xUiMap.remove("calculationMemory");
            xUiMap.remove("progression");
            xUiMap.remove("timeline");
            xUiMap.remove("schedule");
            xUiMap.remove("drawer");
            xUiMap.remove("kpiBand");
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
            if (componentXUiMap.containsKey("drawer")) {
                xUiMap.putIfAbsent("drawer", componentXUiMap.get("drawer"));
            }
            if (componentXUiMap.containsKey("kpiBand")) {
                xUiMap.putIfAbsent("kpiBand", componentXUiMap.get("kpiBand"));
            }
        }

        String effectiveSchemaBasePath = schemaBasePath != null ? schemaBasePath : basePath;
        String resolvedIdField = resolveIdField(idField, schemaMap, schemaRootNode, effectiveSchemaBasePath, schemaType);
        Map<String, Boolean> caps = computeCapabilities(rootNode, basePath);
        boolean computedReadOnly = FilteredSchemaProjection.readOnly(readOnly, caps);
        @SuppressWarnings("unchecked")
        Map<String, Object> resourceMeta = (Map<String, Object>) xUiMap.get("resource");
        if (resourceMeta == null) {
            resourceMeta = new LinkedHashMap<>();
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
            var timelineLanes = apiResourceIdentityResolver.resolveTimelineLanes(canonicalPath, normalizedOperation);
            if (timelineLanes.isPresent()) {
                xUiMap.put("timelineLanes", timelineLanes.get());
            }
            var schedule = apiResourceIdentityResolver.resolveSchedule(canonicalPath, normalizedOperation);
            if (schedule.isPresent()) {
                xUiMap.put("schedule", schedule.get());
            }
            var relationshipGraph = apiResourceIdentityResolver.resolveRelationshipGraph(canonicalPath, normalizedOperation);
            if (relationshipGraph.isPresent()) {
                xUiMap.put("relationshipGraph", relationshipGraph.get());
            }
            var drawer = apiResourceIdentityResolver.resolveDrawer(canonicalPath, normalizedOperation);
            if (drawer.isPresent()) {
                xUiMap.put("drawer", drawer.get());
            }
            var kpiBand = apiResourceIdentityResolver.resolveKpiBand(canonicalPath, normalizedOperation);
            if (kpiBand.isPresent()) {
                xUiMap.put("kpiBand", kpiBand.get());
            }
            var fileAttachment = apiResourceIdentityResolver.resolveFileAttachment(canonicalPath, normalizedOperation);
            if (fileAttachment.isPresent()) {
                xUiMap.put("fileAttachment", fileAttachment.get());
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
                Map<String, Object> publishedIdentity = new LinkedHashMap<>(identity);
                List<String> invalidFields = identity.values().stream()
                        .flatMap(value -> value instanceof Collection<?> collection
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
        boolean hasFilterRequestBody = canonicalOperationResolver.resolveRequestBodyType(canonicalPath, normalizedOperation)
                .map(GenericFilterDTO.class::isAssignableFrom)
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
            if ("request".equalsIgnoreCase(schemaType) && apiResourceIdentityResolver != null && !xUiMap.containsKey("fileAttachment")) {
                var requestFileAttachment = apiResourceIdentityResolver.resolveFileAttachment(canonicalPath, normalizedOperation);
                if (requestFileAttachment.isPresent()) {
                    xUiMap.put("fileAttachment", requestFileAttachment.get());
                }
            }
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
        schemaMap.put(X_UI, xUiMap);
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
        boolean hasAdditionalContext = env != null
                || StringUtils.hasText(principalName)
                || (authorities != null && !authorities.isEmpty());
        boolean hasContextualIsolation = tenant != null
                || !customFieldFingerprint.isEmpty()
                || !dateRangeShortcutFingerprint.isEmpty()
                || !finalAuthzFingerprint.isEmpty()
                || hasAdditionalContext;
        List<Object> cacheContextItems = new ArrayList<>();
        cacheContextItems.add(tenant);
        cacheContextItems.add(customFieldFingerprint);
        if (!dateRangeShortcutFingerprint.isEmpty()) {
            cacheContextItems.add(dateRangeShortcutFingerprint);
        }
        if (!finalAuthzFingerprint.isEmpty()) {
            cacheContextItems.add(finalAuthzFingerprint);
        }
        if (hasAdditionalContext) {
            List<String> sortedAuthorities = authorities == null || authorities.isEmpty()
                    ? List.of()
                    : authorities.stream().sorted().toList();
            cacheContextItems.add(env);
            cacheContextItems.add(StringUtils.hasText(principalName) ? principalName.trim() : null);
            cacheContextItems.add(sortedAuthorities);
        }
        String schemaHashKey = !hasContextualIsolation
                ? schemaRef.schemaId()
                : schemaRef.schemaId() + "|custom-context:" + SchemaHashUtil.sha256Hex(
                        objectMapper.valueToTree(cacheContextItems));
        String schemaHash = openApiDocumentService.getOrComputeSchemaHash(
                schemaHashKey,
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
        String eTag = "\"" + schemaHash + "\"";
        boolean privateCache = hasContextualIsolation;
        List<String> varyHeaders = (filteredSchemaAuthorizationEnricher != null || !finalAuthzFingerprint.isEmpty())
                ? List.of("Accept-Encoding", "Accept-Language", "Authorization", "Cookie", "X-Tenant", "X-Tenant-ID", "X-Tenant-Realm", "X-Organization-ID")
                : dateRangeShortcutFingerprint.isEmpty()
                        ? FilteredSchemaProjectionResult.DEFAULT_VARY_HEADERS
                        : List.of("Accept-Encoding", "Accept-Language", "X-Tenant", "X-Tenant-ID", "X-Tenant-Realm", "X-Organization-ID");
        String publicationRevision = Objects.toString(openApiDocumentService.admittedPublicationRevision(), "");

        if (IfNoneMatchUtils.matches(ifNoneMatch, eTag)) {
            return new FilteredSchemaProjectionResult(
                    null,
                    schemaRef.schemaId(),
                    schemaRef.url(),
                    schemaHash,
                    eTag,
                    publicationRevision,
                    true,
                    privateCache,
                    tenant,
                    canonicalPath,
                    normalizedOperation,
                    schemaType,
                    resolvedIdField,
                    computedReadOnly,
                    varyHeaders
            );
        }

        // Examples are excluded from the structural validator and only needed on 200.
        Map<String, Object> operationExamples = resolveOperationExamples(pathsNode, xUiMap, schemaType);
        if (!operationExamples.isEmpty()) {
            xUiMap.put(OPERATION_EXAMPLES, operationExamples);
        }

        return new FilteredSchemaProjectionResult(
                schemaMap,
                schemaRef.schemaId(),
                schemaRef.url(),
                schemaHash,
                eTag,
                publicationRevision,
                false,
                privateCache,
                tenant,
                canonicalPath,
                normalizedOperation,
                schemaType,
                resolvedIdField,
                computedReadOnly,
                varyHeaders
        );
    }

    private ResolvedOperation resolveOperation(String decodedPath, String operation, String contextBasePath) {
        List<String> pathCandidates = buildPathCandidates(decodedPath, contextBasePath);
        String primaryPath = pathCandidates.get(0);
        CanonicalOperationRef primaryRef = canonicalOperationResolver.resolve(primaryPath, operation);
        String primaryGroup = primaryRef.group();
        LOGGER.info("Path '{}' -> grupo resolvido: '{}'", decodedPath, primaryGroup);

        JsonNode primaryRoot = OpenApiDocumentReaders.readOnlyGroupDocument(openApiDocumentService, primaryGroup, false);
        if (primaryRoot == null) {
            throw new IllegalStateException("Failed to retrieve the OpenAPI document for group: " + primaryGroup);
        }

        Map<String, JsonNode> loadedDocs = new HashMap<>();
        if (primaryGroup != null) {
            loadedDocs.put(primaryGroup, primaryRoot);
        }

        String primaryOperation = primaryRef.method().toLowerCase(Locale.ROOT);
        String primaryCanonicalPath = openApiDocumentService.resolveDocumentPath(
                primaryRoot.path(PATHS),
                primaryPath,
                primaryOperation
        );
        JsonNode primaryNode = primaryRoot.path(PATHS).path(primaryCanonicalPath).path(primaryOperation);
        if (!primaryNode.isMissingNode()) {
            return new ResolvedOperation(primaryRef, primaryOperation, primaryGroup, primaryRoot, primaryCanonicalPath, primaryNode);
        }

        for (int i = 1; i < pathCandidates.size(); i++) {
            String candidatePath = pathCandidates.get(i);
            CanonicalOperationRef candidateRef = canonicalOperationResolver.resolve(candidatePath, operation);
            String candidateGroup = candidateRef.group();
            String candidateOp = candidateRef.method().toLowerCase(Locale.ROOT);
            JsonNode candidateRoot = candidateGroup == null
                    ? primaryRoot
                    : loadedDocs.computeIfAbsent(candidateGroup,
                            group -> OpenApiDocumentReaders.readOnlyGroupDocument(openApiDocumentService, group, false));
            if (candidateRoot == null) {
                continue;
            }
            String candidateCanonicalPath = openApiDocumentService.resolveDocumentPath(
                    candidateRoot.path(PATHS),
                    candidatePath,
                    candidateOp
            );
            JsonNode candidateNode = candidateRoot.path(PATHS).path(candidateCanonicalPath).path(candidateOp);
            if (!candidateNode.isMissingNode()) {
                return new ResolvedOperation(
                        candidateRef,
                        candidateOp,
                        candidateGroup != null ? candidateGroup : primaryGroup,
                        candidateRoot,
                        candidateCanonicalPath,
                        candidateNode
                );
            }
        }

        throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "The specified path or operation was not found in the documentation."
        );
    }

    List<String> buildPathCandidates(String decodedPath, String contextBasePath) {
        String normalizedDecoded = normalizePath(decodedPath);
        LinkedHashSet<String> tier1 = new LinkedHashSet<>();
        String strippedBase = stripContextBasePath(
                StringUtils.hasText(normalizedDecoded) ? normalizedDecoded : decodedPath,
                contextBasePath
        );
        if (StringUtils.hasText(strippedBase)) {
            tier1.add(strippedBase);
        }
        if (StringUtils.hasText(normalizedDecoded)) {
            tier1.add(normalizedDecoded);
        } else if (StringUtils.hasText(decodedPath)) {
            tier1.add(decodedPath);
        }
        LinkedHashSet<String> candidates = new LinkedHashSet<>(tier1);
        for (String candidate : tier1) {
            String toggled = toggleApiPrefix(candidate);
            if (StringUtils.hasText(toggled)) {
                candidates.add(toggled);
            }
        }
        return List.copyOf(candidates);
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

    private String stripContextBasePath(String decodedPath, String contextBasePath) {
        String normalizedBase = normalizePath(contextBasePath);
        if (!StringUtils.hasText(normalizedBase) || "/".equals(normalizedBase)) {
            return null;
        }
        if (decodedPath.equals(normalizedBase)) {
            return "/";
        }
        if (decodedPath.startsWith(normalizedBase + "/")) {
            return decodedPath.substring(normalizedBase.length());
        }
        return null;
    }

    private JsonNode selectPreferredContentNode(JsonNode contentRoot) {
        return openApiDocsSupport != null
                ? openApiDocsSupport.selectPreferredContentNode(contentRoot)
                : OpenApiContentSupport.preferredContent(contentRoot);
    }

    private String resolveIdField(
            String requestedIdField,
            Map<String, Object> schemaMap,
            JsonNode rootNode,
            String basePath,
            String schemaType
    ) {
        return new FilteredSchemaProjection(objectMapper)
                .resolveIdField(requestedIdField, schemaMap, rootNode, basePath, schemaType);
    }

    private String deriveBasePathFrom(String fullPath) {
        return new FilteredSchemaProjection(objectMapper).deriveBasePathFrom(fullPath);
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

        JsonNode filterRequestSchema = selectPreferredContentNode(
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
                        || path.endsWith("/stats/hierarchy")
                        || path.endsWith("/stats/flow")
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

    private Map<String, Boolean> computeCapabilities(JsonNode rootNode, String basePath) {
        return canonicalCapabilityResolver.resolve(rootNode, basePath);
    }

    @SuppressWarnings("unchecked")
    private void enrichPropertyOptionSources(Map<String, Object> schemaMap, String basePath) {
        OptionSourceRegistry optionSourceRegistry = optionSourceRegistrySupplier.get();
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
            return listValue.stream()
                    .map(item -> sanitizeOptionSourceValue(
                            path, item, OPTION_SOURCE_PUBLIC_DEEP_KEYS.get(path), nestedOptionSourceDepth))
                    .filter(Objects::nonNull)
                    .toList();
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

    private boolean hasSchemaProperty(Map<String, Object> schemaMap, String prop) {
        return new FilteredSchemaProjection(objectMapper).hasSchemaProperty(schemaMap, prop);
    }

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

    private void enrichArrayItemSchemasInline(Map<String, Object> schemaMap, JsonNode allSchemas) {
        if (schemaMap == null || allSchemas == null || allSchemas.isMissingNode() || !allSchemas.isObject()) {
            return;
        }
        enrichArrayItemSchemasInlineRecursive(schemaMap, allSchemas, Collections.newSetFromMap(new IdentityHashMap<>()));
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

    private void collectReferencedComponentSchemasFromValue(
            Object value,
            JsonNode allSchemas,
            Map<String, Object> referencedSchemas,
            Set<String> visitedSchemaNames,
            Set<Object> visitedValues
    ) {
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

    private void collectReferencedComponentSchemas(
            JsonNode node,
            JsonNode allSchemas,
            Map<String, Object> referencedSchemas,
            Set<String> visitedSchemaNames
    ) {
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

    private void addReferencedComponentSchema(
            String ref,
            JsonNode allSchemas,
            Map<String, Object> referencedSchemas,
            Set<String> visitedSchemaNames
    ) {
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
                    selectPreferredContentNode(operationNode.path("requestBody").path("content"))
            );
            if (!requestExamples.isEmpty()) {
                result.put("request", requestExamples);
            }
        }

        if ("response".equalsIgnoreCase(schemaType)) {
            Map<String, Object> responseExamples = extractExamplesFromContentNode(
                    selectPreferredContentNode(operationNode.path("responses").path("200").path("content"))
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

    private JsonNode tryExtractFilterSchemaFromInline(JsonNode inlineSchema, JsonNode allSchemas) {
        return new FilteredSchemaProjection(objectMapper).tryExtractFilterSchemaFromInline(inlineSchema, allSchemas);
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

    private String extractSchemaNameFromRef(String ref) {
        return new FilteredSchemaProjection(objectMapper).extractSchemaNameFromRef(ref);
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
                    responseClass,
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

    private record ValidatedRequest(
            String effectivePath,
            String operation,
            boolean includeInternalSchemas,
            String normalizedSchemaType,
            String idField,
            Boolean readOnly,
            String ifNoneMatch
    ) {
    }

    private record ResolvedOperation(
            CanonicalOperationRef operationRef,
            String normalizedOperation,
            String groupName,
            JsonNode rootNode,
            String canonicalPath,
            JsonNode operationNode
    ) {
    }

    private record RelatedChildSchemaFallback(
            FilteredSchemaProjection.Selection selection,
            JsonNode rootNode,
            String basePath
    ) {
    }

    private record OptionSourceEndpointRef(String resourcePath, String sourceKey) {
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
