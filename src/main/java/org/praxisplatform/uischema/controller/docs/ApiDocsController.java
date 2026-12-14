package org.praxisplatform.uischema.controller.docs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.praxisplatform.uischema.capability.CanonicalCapabilityResolver;
import org.praxisplatform.uischema.customfields.CustomFieldSchemaEnricher;
import org.praxisplatform.uischema.customfields.ResourceTenantContextResolver;
import org.praxisplatform.uischema.determination.ReactiveDeterminationMetadataCompiler;
import org.praxisplatform.uischema.openapi.CanonicalOperationResolver;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.schema.ApiResourceIdentityResolver;
import org.praxisplatform.uischema.schema.ApiResourceQuickFilterResolver;
import org.praxisplatform.uischema.schema.DateRangeShortcutSchemaEnricher;
import org.praxisplatform.uischema.schema.FilteredSchemaAuthorizationEnricher;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionRequest;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionResult;
import org.praxisplatform.uischema.schema.FilteredSchemaProjectionService;
import org.praxisplatform.uischema.schema.ResourceSortabilitySchemaEnricher;
import org.praxisplatform.uischema.schema.SchemaReferenceResolver;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Expoe o endpoint canonico {@code /schemas/filtered}.
 *
 * <p>
 * Esta e a superficie estrutural central do starter para consumo metadata-driven. A partir de
 * {@code path + operation + schemaType}, o controller delega a resolucao canonica, a selecao do
 * schema de request/response, o enriquecimento {@code x-ui} e o hashing estrutural ao
 * {@link FilteredSchemaProjectionService}.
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

    private static final String DEFAULT_OPERATION = "get";

    @Autowired(required = false)
    private FilteredSchemaProjectionService filteredSchemaProjectionService;

    @Autowired(required = false)
    private CustomFieldSchemaEnricher customFieldSchemaEnricher;

    @Autowired(required = false)
    private DateRangeShortcutSchemaEnricher dateRangeShortcutSchemaEnricher;

    @Autowired(required = false)
    private ResourceSortabilitySchemaEnricher resourceSortabilitySchemaEnricher;

    @Autowired(required = false)
    private ResourceTenantContextResolver resourceTenantContextResolver;

    @Autowired(required = false)
    private ApiResourceIdentityResolver apiResourceIdentityResolver;

    @Autowired(required = false)
    private ApiResourceQuickFilterResolver apiResourceQuickFilterResolver;

    @Autowired(required = false)
    private ObjectMapper objectMapper;

    @Autowired(required = false)
    private OpenApiDocsSupport openApiDocsSupport;

    @Autowired(required = false)
    private OpenApiDocumentService openApiDocumentService;

    @Autowired(required = false)
    private CanonicalOperationResolver canonicalOperationResolver;

    @Autowired(required = false)
    private SchemaReferenceResolver schemaReferenceResolver;

    @Autowired(required = false)
    private CanonicalCapabilityResolver canonicalCapabilityResolver;

    @Autowired(required = false)
    private ObjectProvider<OptionSourceRegistry> optionSourceRegistryProvider;

    @Autowired(required = false)
    private ReactiveDeterminationMetadataCompiler reactiveDeterminationMetadataCompiler;

    @Autowired(required = false)
    private FilteredSchemaAuthorizationEnricher filteredSchemaAuthorizationEnricher;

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
     * {@code includeInternalSchemas}, {@code idField} e {@code readOnly}. O parametro
     * {@code tenant} seleciona as definicoes de custom fields pelo resolver do host; {@code locale}
     * permanece neutro. O cache interno vincula tenant e fingerprint da projecao, preservando
     * a identidade historica do seletor de schema.
     * </p>
     *
     * <p>
     * A operacao tambem respeita validacao por ETag via {@code If-None-Match}, emitindo a mesma
     * identidade estrutural observada por consumidores runtime e documentais.
     * </p>
     */
    @GetMapping
    public ResponseEntity<Map<String, Object>> getFilteredSchema(
            @RequestParam(required = false) String path,
            @RequestParam(required = false) String resourcePath,
            @RequestParam(required = false, defaultValue = DEFAULT_OPERATION) String operation,
            @RequestParam(required = false, defaultValue = "false") boolean includeInternalSchemas,
            @RequestParam(required = false, defaultValue = "response") String schemaType,
            @RequestParam(required = false) String idField,
            @RequestParam(required = false) Boolean readOnly,
            @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch,
            @RequestHeader(value = "X-Tenant", required = false) String tenant,
            Locale locale) {

        FilteredSchemaProjectionRequest request = new FilteredSchemaProjectionRequest(
                path,
                resourcePath,
                operation,
                includeInternalSchemas,
                schemaType,
                idField,
                readOnly,
                ifNoneMatch
        );

        FilteredSchemaProjectionResult result = resolveProjectionService().projectForHttp(request, tenant, locale);

        CacheControl responseCache = CacheControl.maxAge(0, TimeUnit.SECONDS).mustRevalidate();
        responseCache = result.privateCache() ? responseCache.cachePrivate() : responseCache.cachePublic();
        String[] varyHeaders = result.varyHeaders().toArray(String[]::new);

        if (result.notModified()) {
            return ResponseEntity
                    .status(HttpStatus.NOT_MODIFIED)
                    .eTag(result.eTag())
                    .header("X-Schema-Hash", result.schemaHash())
                    .header("X-Praxis-Schema-Publication", result.publicationRevision())
                    .header("Access-Control-Expose-Headers", "ETag,X-Schema-Hash,X-Praxis-Schema-Publication")
                    .cacheControl(responseCache)
                    .varyBy(varyHeaders)
                    .build();
        }

        return ResponseEntity
                .ok()
                .eTag(result.eTag())
                .header("X-Schema-Hash", result.schemaHash())
                .header("X-Praxis-Schema-Publication", result.publicationRevision())
                .header("Access-Control-Expose-Headers", "ETag,X-Schema-Hash,X-Praxis-Schema-Publication")
                .cacheControl(responseCache)
                .varyBy(varyHeaders)
                .body(result.schema());
    }

    // Convenience overload preserving 9-parameter signature (without resourcePath)
    public ResponseEntity<Map<String, Object>> getFilteredSchema(
            String path,
            String operation,
            boolean includeInternalSchemas,
            String schemaType,
            String idField,
            Boolean readOnly,
            String ifNoneMatch,
            String tenant,
            Locale locale) {
        return getFilteredSchema(path, null, operation, includeInternalSchemas, schemaType, idField, readOnly, ifNoneMatch, tenant, locale);
    }

    // Convenience overload used by unit tests and callers without idField param.
    public ResponseEntity<Map<String, Object>> getFilteredSchema(
            String path,
            String operation,
            boolean includeInternalSchemas,
            String schemaType,
            String ifNoneMatch,
            String tenant,
            Locale locale) {
        return getFilteredSchema(path, null, operation, includeInternalSchemas, schemaType, null, null, ifNoneMatch, tenant, locale);
    }

    /**
     * Localiza o schema do corpo de requisicao para a operacao informada.
     */
    protected String findRequestSchema(JsonNode pathsNode) {
        if (filteredSchemaProjectionService != null) {
            return filteredSchemaProjectionService.findRequestSchema(pathsNode);
        }
        if (pathsNode == null) {
            return null;
        }
        JsonNode schemaNode = pathsNode
                .path("requestBody")
                .path("content")
                .path("application/json")
                .path("schema");
        if (!schemaNode.isMissingNode() && schemaNode.has("$ref")) {
            String ref = schemaNode.path("$ref").asText();
            return ref.substring(ref.lastIndexOf('/') + 1);
        }
        return null;
    }

    /**
     * Limpa os caches estruturais compartilhados de documento OpenAPI e hash de schema.
     */
    public void clearDocumentCache() {
        if (filteredSchemaProjectionService != null) {
            filteredSchemaProjectionService.clearDocumentCache();
            return;
        }
        if (openApiDocumentService != null) {
            openApiDocumentService.clearCaches();
        }
    }

    private FilteredSchemaProjectionService resolveProjectionService() {
        if (filteredSchemaProjectionService != null) {
            return filteredSchemaProjectionService;
        }
        return new FilteredSchemaProjectionService(
                objectMapper,
                openApiDocsSupport,
                openApiDocumentService,
                canonicalOperationResolver,
                schemaReferenceResolver,
                canonicalCapabilityResolver,
                optionSourceRegistryProvider,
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
}
