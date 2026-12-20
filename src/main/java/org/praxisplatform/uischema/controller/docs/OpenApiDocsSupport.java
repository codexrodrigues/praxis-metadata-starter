package org.praxisplatform.uischema.controller.docs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletConnection;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletMapping;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpUpgradeHandler;
import jakarta.servlet.http.Part;
import org.praxisplatform.uischema.openapi.OpenApiContentSupport;
import org.praxisplatform.uischema.openapi.OpenApiDocumentCapture;
import org.praxisplatform.uischema.openapi.OpenApiInternalRestTemplate;
import org.praxisplatform.uischema.openapi.OpenApiJsonMemberOrder;
import org.praxisplatform.uischema.openapi.OrderedOpenApiJsonResponse;
import org.praxisplatform.uischema.util.OpenApiGroupResolver;
import org.slf4j.Logger;
import org.springdoc.api.OpenApiResourceNotFoundException;
import org.springdoc.webmvc.api.MultipleOpenApiWebMvcResource;
import org.springdoc.webmvc.api.OpenApiWebMvcResource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Semaphore;

/**
 * Componente de suporte para resolucao e leitura de documentos OpenAPI do starter.
 *
 * <p>
 * Quando {@code app.openapi.internal-base-url} nao esta configurado e os recursos Springdoc
 * WebMVC estao disponiveis no {@link ApplicationContext}, a leitura ordinaria e estrita de grupos
 * OpenAPI ocorre diretamente in-process sem chamadas HTTP loopback via {@link RestTemplate} e sem
 * exigir {@code RequestContextHolder}. Quando {@code app.openapi.internal-base-url} aponta para
 * uma URL externa ou quando o transporte HTTP e explicitamente necessario (como na captura de
 * publicacao governada), o transporte HTTP preservado respeita o esquema real ({@code http} ou
 * {@code https}).
 * </p>
 */
@Component
public class OpenApiDocsSupport {

    private static final ObjectMapper FALLBACK_OBJECT_MAPPER = new ObjectMapper();

    @Value("${app.openapi.internal-base-url:}")
    private String openApiInternalBaseUrl;

    @Value("${praxis.openapi.application-group.enabled:true}")
    private boolean applicationGroupEnabled = true;

    @Value("${praxis.openapi.in-process.enabled:true}")
    private boolean inProcessEnabled = true;

    @Value("${praxis.openapi.in-process.max-concurrent-generations:1}")
    private int inProcessMaxConcurrentGenerations = 1;

    private final Object inProcessGateMonitor = new Object();
    private volatile int configuredInProcessPermits = 1;
    private volatile Semaphore inProcessGenerationSemaphore = new Semaphore(1, true);
    private final ThreadLocal<Integer> inProcessGenerationDepth = ThreadLocal.withInitial(() -> 0);

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    @Autowired(required = false)
    private OpenApiGroupResolver openApiGroupResolver;

    @Autowired(required = false)
    private ApplicationContext applicationContext;

    @Autowired(required = false)
    private ObjectMapper objectMapper;

    /**
     * Indica se o grupo {@code "application"} esta disponivel para leitura fallback, seja pela
     * habilitacao padrao do starter ({@code praxis.openapi.application-group.enabled=true}) ou por
     * um bean {@code GroupedOpenApi} explicitamente registrado com nome {@code "application"}.
     */
    public boolean isApplicationGroupAvailable() {
        if (openApiGroupResolver != null) {
            if (openApiGroupResolver.hasRegisteredGroup("application")) {
                return true;
            }
            if (openApiGroupResolver.hasRegisteredGroups()) {
                return false;
            }
        }
        return applicationGroupEnabled;
    }

    /**
     * Indicates whether Springdoc OpenAPI documents can be resolved directly in-process without
     * local HTTP loopback calls.
     */
    public boolean isInProcessResolutionAvailable() {
        return inProcessEnabled
                && !usesConfiguredInternalBaseUrl()
                && (findOptionalBean(MultipleOpenApiWebMvcResource.class) != null
                        || findOptionalBean(OpenApiWebMvcResource.class) != null);
    }

    private boolean shouldResolveInProcess(RestTemplate restTemplate) {
        return isInProcessResolutionAvailable()
                && !(restTemplate instanceof OpenApiInternalRestTemplate internal && internal.hasActiveDeadline());
    }

    /**
     * Resolve o grupo OpenAPI mais adequado a partir do path do recurso.
     */
    public String resolveGroupFromPath(String path) {
        if (!StringUtils.hasText(path)) {
            return "application";
        }
        String normalizedPath = decodePath(path).trim().replaceAll("/+", "/");
        if (!normalizedPath.startsWith("/")) {
            normalizedPath = "/" + normalizedPath;
        }
        if (openApiGroupResolver != null) {
            String resolved = openApiGroupResolver.resolveGroup(normalizedPath);
            if (StringUtils.hasText(resolved)) {
                return resolved;
            }
        }

        String fallbackPath = truncateAtFirstPathVariable(normalizedPath);
        String[] segments = fallbackPath.split("/");
        if (segments.length >= 4) {
            return String.join("-", java.util.Arrays.copyOfRange(segments, 1, 4));
        }
        if (segments.length >= 2 && StringUtils.hasText(segments[1])) {
            return segments[1];
        }
        return "application";
    }

    private String decodePath(String path) {
        try {
            return UriUtils.decode(path, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return path;
        }
    }

    /** Documento OpenAPI obtido junto com a proveniencia exata do grupo ou fallback. */
    public record FetchedOpenApiDocument(JsonNode document, boolean exactGroupDocument) { }

    /**
     * Busca o documento OpenAPI de um grupo especifico, com fallback para o documento base.
     */
    public JsonNode fetchOpenApiDocument(RestTemplate restTemplate, String openApiBasePath, String group, Logger logger) {
        return fetchOpenApiDocumentWithProvenance(restTemplate, openApiBasePath, group, logger).document();
    }

    /**
     * Busca o documento OpenAPI de um grupo especifico preservando se a resposta veio exatamente do
     * grupo solicitado (sem fallback para o documento base).
     */
    public FetchedOpenApiDocument fetchOpenApiDocumentWithProvenance(
            RestTemplate restTemplate, String openApiBasePath, String group, Logger logger) {
        if ("application".equals(group) && !isApplicationGroupAvailable()) {
            throw new IllegalStateException(
                    "OpenAPI group 'application' is disabled (praxis.openapi.application-group.enabled=false); "
                            + "specify an explicit published group or register a custom 'application' GroupedOpenApi bean.");
        }
        if (shouldResolveInProcess(restTemplate)) {
            return fetchOpenApiDocumentWithProvenanceInProcess(openApiBasePath, group, logger);
        }
        String baseUrl = resolveOpenApiBaseUrl();
        String baseDocUrl = baseUrl + openApiBasePath;
        boolean hasGroup = StringUtils.hasText(group);
        boolean exactGroupCandidate = hasGroup && group.equals(group.strip());
        String groupDocUrl = hasGroup
                ? baseDocUrl + "/" + UriUtils.encodePathSegment(group, StandardCharsets.UTF_8)
                : baseDocUrl;

        try {
            JsonNode groupDoc = restTemplate.getForObject(groupDocUrl, JsonNode.class);
            if (groupDoc != null) {
                return new FetchedOpenApiDocument(groupDoc, exactGroupCandidate && groupDoc.isObject());
            }
            logger.warn("OpenAPI group document {} returned null; falling back to {}", groupDocUrl, baseDocUrl);
        } catch (HttpStatusCodeException ex) {
            if (ex.getStatusCode() == HttpStatus.NOT_FOUND) {
                logger.warn("OpenAPI group document {} not found (group={}); falling back to {}",
                        groupDocUrl, group, baseDocUrl);
            } else {
                throw new IllegalStateException(
                        "Failed to fetch OpenAPI group document " + groupDocUrl + " (status " + ex.getStatusCode() + ")",
                        ex
                );
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to fetch OpenAPI group document " + groupDocUrl, ex);
        }

        JsonNode fallbackDoc = restTemplate.getForObject(baseDocUrl, JsonNode.class);
        if (fallbackDoc == null) {
            throw new IllegalStateException("OpenAPI document is null for group " + group + " and fallback " + baseDocUrl);
        }
        return new FetchedOpenApiDocument(fallbackDoc, false);
    }

    /**
     * Fetches only the named group document. Unlike {@link #fetchOpenApiDocument}, this method
     * never substitutes the ungrouped document: callers using group identity as evidence must
     * fail closed when that exact publication is absent.
     */
    public JsonNode fetchOpenApiGroupDocument(RestTemplate restTemplate, String openApiBasePath,
                                               String group, Logger logger) {
        if (!StringUtils.hasText(group)) {
            throw new IllegalArgumentException("OpenAPI group name must not be blank");
        }
        if ("application".equals(group) && !isApplicationGroupAvailable()) {
            throw new IllegalStateException(
                    "OpenAPI group 'application' is disabled (praxis.openapi.application-group.enabled=false); "
                            + "specify an explicit published group or register a custom 'application' GroupedOpenApi bean.");
        }
        if (shouldResolveInProcess(restTemplate)) {
            return fetchExactOpenApiGroupDocumentInProcess(openApiBasePath, group, logger);
        }
        String groupDocUrl = resolveOpenApiBaseUrl() + openApiBasePath + "/"
                + UriUtils.encodePathSegment(group, StandardCharsets.UTF_8);
        try {
            JsonNode document = restTemplate.getForObject(groupDocUrl, JsonNode.class);
            if (document == null) {
                throw new IllegalStateException("OpenAPI group document is null: " + groupDocUrl);
            }
            return document;
        } catch (HttpStatusCodeException ex) {
            logger.error("Exact OpenAPI group document {} failed with status {}", groupDocUrl, ex.getStatusCode());
            throw new IllegalStateException("Failed to fetch exact OpenAPI group document " + groupDocUrl
                    + " (status " + ex.getStatusCode() + ")", ex);
        } catch (Exception ex) {
            if (ex instanceof IllegalStateException illegalStateException) {
                throw illegalStateException;
            }
            logger.error("Failed to fetch exact OpenAPI group document {}", groupDocUrl, ex);
            throw new IllegalStateException("Failed to fetch exact OpenAPI group document " + groupDocUrl, ex);
        }
    }

    /**
     * Fetches the exact named group with request cache revalidation directives. Lifecycle
     * publication uses this method after durable suspension so a process-local or compliant HTTP
     * cache cannot silently provide an old OpenAPI representation. It never falls back to the
     * ungrouped document.
     */
    public JsonNode fetchFreshOpenApiGroupDocument(RestTemplate restTemplate, String openApiBasePath,
                                                   String group, Logger logger) {
        if (!StringUtils.hasText(group)) throw new IllegalArgumentException("OpenAPI group name must not be blank");
        if ("application".equals(group) && !isApplicationGroupAvailable()) {
            throw new IllegalStateException(
                    "OpenAPI group 'application' is disabled (praxis.openapi.application-group.enabled=false); "
                            + "specify an explicit published group or register a custom 'application' GroupedOpenApi bean.");
        }
        String groupDocUrl = resolveOpenApiBaseUrl() + openApiBasePath + "/"
                + UriUtils.encodePathSegment(group, StandardCharsets.UTF_8);
        try {
            var request = RequestEntity.get(java.net.URI.create(groupDocUrl))
                    .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store")
                    .accept(MediaType.APPLICATION_JSON)
                    .build();
            ResponseEntity<JsonNode> response = restTemplate.exchange(request, JsonNode.class);
            JsonNode document = response.getBody();
            if (document == null) throw new IllegalStateException("Fresh OpenAPI group document is null: " + groupDocUrl);
            return document;
        } catch (Exception ex) {
            logger.error("Failed to fetch fresh exact OpenAPI group document {}", groupDocUrl, ex);
            if (ex instanceof IllegalStateException illegalStateException) throw illegalStateException;
            throw new IllegalStateException("Failed to fetch fresh exact OpenAPI group document " + groupDocUrl, ex);
        }
    }

    /**
     * Captures one exact group response using the publication owner's configured mapper.
     * The caller must govern mapper changes through the publication lifecycle.
     */
    public OpenApiDocumentCapture fetchFreshOpenApiGroupCapture(
            RestTemplate restTemplate, String openApiBasePath, String group, Logger logger,
            ObjectMapper publicationMapper) {
        Objects.requireNonNull(publicationMapper, "publicationMapper");
        if (!StringUtils.hasText(group)) throw new IllegalArgumentException("OpenAPI group name must not be blank");
        return fetchFreshOpenApiResponseCapture(restTemplate,
                openApiBasePath + "/" + UriUtils.encodePathSegment(group, StandardCharsets.UTF_8), logger, publicationMapper);
    }

    /** Captures one exact local producer route: HTTP 200 application/json, never a redirect or fallback. */
    public OpenApiDocumentCapture fetchFreshOpenApiResponseCapture(
            RestTemplate restTemplate, String exactPath, Logger logger,
            ObjectMapper publicationMapper) {
        Objects.requireNonNull(publicationMapper, "publicationMapper");
        if (exactPath == null || !exactPath.startsWith("/") || exactPath.contains("?") || exactPath.contains("#")
                || exactPath.contains("\\") || exactPath.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Exact OpenAPI source path is required");
        String groupDocUrl = resolveOpenApiBaseUrl() + exactPath;
        try {
            var builder = RequestEntity.get(java.net.URI.create(groupDocUrl))
                    .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store")
                    .accept(MediaType.APPLICATION_JSON);
            if (restTemplate instanceof OpenApiInternalRestTemplate internal) {
                String token = internal.producerCaptureToken(exactPath);
                if (token != null) builder.header(
                        OpenApiInternalRestTemplate.PRODUCER_CAPTURE_HEADER, token);
            }
            var request = builder.build();
            ResponseEntity<byte[]> response = restTemplate.exchange(request, byte[].class);
            MediaType contentType = response.getHeaders().getContentType();
            if (response.getStatusCode().value() != HttpStatus.OK.value()
                    || contentType == null || !"application".equalsIgnoreCase(contentType.getType())
                    || !"json".equalsIgnoreCase(contentType.getSubtype())
                    || (contentType.getCharset() != null && !StandardCharsets.UTF_8.equals(contentType.getCharset())))
                throw new IllegalStateException("Fresh OpenAPI producer requires HTTP 200 application/json UTF-8: " + groupDocUrl);
            byte[] document = response.getBody();
            if (document == null) throw new IllegalStateException("Fresh OpenAPI group document is null: " + groupDocUrl);
            return OpenApiDocumentCapture.parse(document, publicationMapper);
        } catch (Exception ex) {
            logger.error("Failed to fetch fresh exact OpenAPI group document {}", groupDocUrl, ex);
            if (ex instanceof IllegalStateException illegalStateException) throw illegalStateException;
            throw new IllegalStateException("Failed to fetch fresh exact OpenAPI group document " + groupDocUrl, ex);
        }
    }

    private FetchedOpenApiDocument fetchOpenApiDocumentWithProvenanceInProcess(
            String openApiBasePath,
            String group,
            Logger logger
    ) {
        String normalizedBasePath = normalizeApiDocsBasePath(openApiBasePath);
        MultipleOpenApiWebMvcResource multipleResource = findOptionalBean(MultipleOpenApiWebMvcResource.class);
        OpenApiWebMvcResource singleResource = findOptionalBean(OpenApiWebMvcResource.class);
        boolean hasGroup = StringUtils.hasText(group);
        boolean exactGroupCandidate = hasGroup && group.equals(group.strip());

        if (hasGroup && multipleResource != null) {
            String exactPath = normalizedBasePath + "/" + group;
            try {
                byte[] bytes = withInProcessGenerationPermit(() -> multipleResource.openapiJson(
                        createInProcessServletRequest(exactPath, Locale.ROOT),
                        normalizedBasePath,
                        group,
                        Locale.ROOT
                ));
                if (bytes != null) {
                    JsonNode groupDoc = parseOpenApiBytes(bytes);
                    if (groupDoc != null) {
                        return new FetchedOpenApiDocument(groupDoc, exactGroupCandidate && groupDoc.isObject());
                    }
                }
                if (logger != null) {
                    logger.warn("In-process OpenAPI group '{}' returned null; falling back to {}", group, normalizedBasePath);
                }
            } catch (OpenApiResourceNotFoundException ex) {
                if (logger != null) {
                    logger.warn("In-process OpenAPI group '{}' not found; falling back to {}", group, normalizedBasePath);
                }
            } catch (Exception ex) {
                throw new IllegalStateException("Failed to resolve in-process OpenAPI group document: " + group, ex);
            }
        }

        if (singleResource != null) {
            try {
                byte[] bytes = withInProcessGenerationPermit(() -> singleResource.openapiJson(
                        createInProcessServletRequest(normalizedBasePath, Locale.ROOT),
                        normalizedBasePath,
                        Locale.ROOT
                ));
                if (bytes != null) {
                    JsonNode fallbackDoc = parseOpenApiBytes(bytes);
                    if (fallbackDoc != null) {
                        return new FetchedOpenApiDocument(fallbackDoc, false);
                    }
                }
            } catch (Exception ex) {
                throw new IllegalStateException(
                        "Failed to resolve in-process base OpenAPI document for group " + group,
                        ex
                );
            }
        }

        throw new IllegalStateException(
                "In-process OpenAPI document is unavailable for group " + group + " and fallback " + normalizedBasePath);
    }

    private JsonNode fetchExactOpenApiGroupDocumentInProcess(
            String openApiBasePath,
            String group,
            Logger logger
    ) {
        String normalizedBasePath = normalizeApiDocsBasePath(openApiBasePath);
        MultipleOpenApiWebMvcResource multipleResource = findOptionalBean(MultipleOpenApiWebMvcResource.class);
        if (multipleResource == null) {
            throw new IllegalStateException(
                    "In-process exact OpenAPI group resolution requires MultipleOpenApiWebMvcResource for group: " + group);
        }
        String exactPath = normalizedBasePath + "/" + group;
        try {
            byte[] bytes = withInProcessGenerationPermit(() -> multipleResource.openapiJson(
                    createInProcessServletRequest(exactPath, Locale.ROOT),
                    normalizedBasePath,
                    group,
                    Locale.ROOT
            ));
            if (bytes == null) {
                throw new IllegalStateException("In-process OpenAPI group document is null: " + exactPath);
            }
            JsonNode document = parseOpenApiBytes(bytes);
            if (document == null) {
                throw new IllegalStateException("In-process OpenAPI group document is null: " + exactPath);
            }
            return document;
        } catch (OpenApiResourceNotFoundException ex) {
            if (logger != null) {
                logger.error("Exact in-process OpenAPI group document {} was not found", exactPath);
            }
            throw new IllegalStateException("Failed to fetch exact OpenAPI group document " + exactPath, ex);
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            if (logger != null) {
                logger.error("Failed to fetch exact in-process OpenAPI group document {}", exactPath, ex);
            }
            throw new IllegalStateException("Failed to fetch exact OpenAPI group document " + exactPath, ex);
        }
    }

    private <T> T withInProcessGenerationPermit(ThrowingSupplier<T> action) throws Exception {
        int depth = inProcessGenerationDepth.get();
        if (depth > 0) {
            inProcessGenerationDepth.set(depth + 1);
            try {
                return action.get();
            } finally {
                inProcessGenerationDepth.set(depth);
            }
        }
        Semaphore gate = resolveInProcessGenerationSemaphore();
        try {
            gate.acquire();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "Interrupted while waiting for in-process OpenAPI generation permit",
                    interrupted
            );
        }
        inProcessGenerationDepth.set(1);
        try {
            return action.get();
        } finally {
            inProcessGenerationDepth.remove();
            gate.release();
        }
    }

    private Semaphore resolveInProcessGenerationSemaphore() {
        int desiredPermits = Math.max(1, inProcessMaxConcurrentGenerations);
        Semaphore current = inProcessGenerationSemaphore;
        if (desiredPermits == configuredInProcessPermits) {
            return current;
        }
        synchronized (inProcessGateMonitor) {
            if (desiredPermits != configuredInProcessPermits) {
                configuredInProcessPermits = desiredPermits;
                inProcessGenerationSemaphore = new Semaphore(desiredPermits, true);
            }
            return inProcessGenerationSemaphore;
        }
    }

    private JsonNode parseOpenApiBytes(byte[] bytes) throws IOException {
        byte[] effectiveBytes = shouldOrderOpenApiJsonKeys() ? OpenApiJsonMemberOrder.sort(bytes) : bytes;
        ObjectMapper mapper = this.objectMapper != null ? this.objectMapper : FALLBACK_OBJECT_MAPPER;
        return mapper.readTree(effectiveBytes);
    }

    private boolean shouldOrderOpenApiJsonKeys() {
        if (findOptionalBean(OrderedOpenApiJsonResponse.class) != null) {
            return true;
        }
        Environment env = applicationContext != null ? applicationContext.getEnvironment() : null;
        return env != null && Boolean.parseBoolean(env.getProperty("springdoc.writer-with-order-by-keys", "false"));
    }

    private String normalizeApiDocsBasePath(String openApiBasePath) {
        if (!StringUtils.hasText(openApiBasePath)) {
            return "/v3/api-docs";
        }
        String normalized = openApiBasePath.trim().replaceAll("/+", "/");
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private <T> T findOptionalBean(Class<T> type) {
        if (applicationContext == null) {
            return null;
        }
        try {
            var provider = applicationContext.getBeanProvider(type);
            if (provider != null) {
                T bean = provider.getIfAvailable();
                if (bean != null) {
                    return bean;
                }
            }
        } catch (Exception ignored) {
            // Fall through when mocked or partially initialized ApplicationContext rejects getBeanProvider.
        }
        try {
            Map<String, T> beans = applicationContext.getBeansOfType(type);
            if (beans != null && !beans.isEmpty()) {
                return beans.values().iterator().next();
            }
        } catch (Exception ignored) {
            // Ignore when context cannot supply beans of this type.
        }
        return null;
    }

    private HttpServletRequest createInProcessServletRequest(String exactApiDocsPath, Locale locale) {
        InProcessTargetOrigin origin = resolveInProcessTargetOrigin();
        Environment env = applicationContext != null ? applicationContext.getEnvironment() : null;
        String servletPrefix = normalizeServletPrefix(env);
        String contextPath = origin.contextPath();
        String fullPath = contextPath + servletPrefix + exactApiDocsPath;
        String fullUrl = buildLocalOpenApiBaseUrl(origin.scheme(), origin.host(), origin.port(), "") + fullPath;
        Locale effectiveLocale = locale != null ? locale : Locale.ROOT;
        return new InProcessHttpServletRequest(
                origin.scheme(),
                origin.host(),
                origin.port(),
                contextPath,
                servletPrefix + exactApiDocsPath,
                fullPath,
                fullUrl,
                effectiveLocale
        );
    }

    private InProcessTargetOrigin resolveInProcessTargetOrigin() {
        var attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servlet) {
            HttpServletRequest request = servlet.getRequest();
            Environment env = applicationContext != null ? applicationContext.getEnvironment() : null;
            int localPort = resolveRequestLocalPort(request);
            String scheme = resolveLocalScheme(request, env);
            String host = resolveLocalHost(request);
            String contextPath = normalizeContextPath(request.getContextPath());
            return new InProcessTargetOrigin(scheme, host, localPort, contextPath);
        }
        if (applicationContext instanceof ServletWebServerApplicationContext webCtx
                && webCtx.getWebServer() != null
                && webCtx.getWebServer().getPort() > 0) {
            Environment env = webCtx.getEnvironment();
            String contextPath = webCtx.getServletContext() != null
                    ? normalizeContextPath(webCtx.getServletContext().getContextPath())
                    : "";
            return new InProcessTargetOrigin(
                    resolveLocalScheme(null, env),
                    resolveLoopbackHost(webCtx),
                    webCtx.getWebServer().getPort(),
                    contextPath
            );
        }
        Environment env = applicationContext != null ? applicationContext.getEnvironment() : null;
        String scheme = resolveLocalScheme(null, env);
        int defaultPort = "https".equalsIgnoreCase(scheme) ? 443 : 80;
        String contextPath = env != null
                ? normalizeContextPath(env.getProperty("server.servlet.context-path", ""))
                : "";
        return new InProcessTargetOrigin(scheme, "localhost", defaultPort, contextPath);
    }

    private String normalizeServletPrefix(Environment env) {
        if (env == null) {
            return "";
        }
        String servletPath = env.getProperty("spring.mvc.servlet.path", "");
        if (!StringUtils.hasText(servletPath) || "/".equals(servletPath.trim())) {
            return "";
        }
        String normalized = servletPath.trim().replaceAll("/+", "/");
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private String normalizeContextPath(String contextPath) {
        if (!StringUtils.hasText(contextPath) || "/".equals(contextPath.trim())) {
            return "";
        }
        String normalized = contextPath.trim();
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    /**
     * Seleciona o content node preferencial dentro de um bloco OpenAPI {@code content}.
     */
    public JsonNode selectPreferredContentNode(JsonNode contentRoot) {
        return OpenApiContentSupport.preferredContent(contentRoot);
    }

    /**
     * Infere o media type preferencial a partir de um bloco OpenAPI {@code content}.
     */
    public String inferMediaType(JsonNode contentRoot) {
        return OpenApiContentSupport.preferredMediaType(contentRoot);
    }

    private String truncateAtFirstPathVariable(String path) {
        String[] segments = path.split("/");
        StringBuilder builder = new StringBuilder();
        for (String segment : segments) {
            if (!StringUtils.hasText(segment)) {
                continue;
            }
            if (segment.startsWith("{") && segment.endsWith("}")) {
                break;
            }
            builder.append('/').append(segment);
        }
        return builder.length() == 0 ? "/" : builder.toString();
    }

    /** Local publication uses this exact Servlet context, never a guessed origin or remote bridge. */
    public String localPublicationContextPath() {
        if (usesConfiguredInternalBaseUrl())
            throw new IllegalStateException("Local publication cannot use a configured remote OpenAPI origin");
        var attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servlet) {
            var request = servlet.getRequest();
            String containerContext = request.getServletContext().getContextPath();
            if (!Objects.equals(containerContext, request.getContextPath()))
                throw new IllegalStateException("Publication request context differs from the Servlet container context");
            return containerContext;
        }
        if (attributes != null)
            throw new IllegalStateException("Local publication requires an active Servlet request context");
        return runningServletWebServerContext().getServletContext().getContextPath();
    }

    private String resolveOpenApiBaseUrl() {
        if (StringUtils.hasText(openApiInternalBaseUrl)) {
            return openApiInternalBaseUrl.replaceAll("/+$", "");
        }
        var attributes = RequestContextHolder.getRequestAttributes();
        Environment env = applicationContext != null ? applicationContext.getEnvironment() : null;
        if (attributes instanceof ServletRequestAttributes servlet) {
            HttpServletRequest request = servlet.getRequest();
            int localPort = resolveRequestLocalPort(request);
            return buildLocalOpenApiBaseUrl(
                    resolveLocalScheme(request, env),
                    resolveLocalHost(request),
                    localPort,
                    request.getContextPath()
            );
        }
        if (attributes != null) {
            throw new IllegalStateException("Local OpenAPI resolution requires an active Servlet request context");
        }
        // Async background jobs run without RequestContextHolder; resolve the in-process embedded web server directly.
        ServletWebServerApplicationContext webCtx = runningServletWebServerContext();
        return buildLocalOpenApiBaseUrl(
                resolveLocalScheme(null, webCtx.getEnvironment()),
                resolveLoopbackHost(webCtx),
                webCtx.getWebServer().getPort(),
                webCtx.getServletContext().getContextPath()
        );
    }

    private int resolveRequestLocalPort(HttpServletRequest request) {
        int localPort = request.getLocalPort() > 0 ? request.getLocalPort() : request.getServerPort();
        if (localPort == 80
                && isMockHttpServletRequest(request)
                && applicationContext instanceof ServletWebServerApplicationContext webCtx
                && webCtx.getWebServer() != null
                && webCtx.getWebServer().getPort() > 0) {
            localPort = webCtx.getWebServer().getPort();
        }
        return localPort;
    }

    private ServletWebServerApplicationContext runningServletWebServerContext() {
        if (!(applicationContext instanceof ServletWebServerApplicationContext webCtx)) {
            throw new IllegalStateException("Local publication requires an active Servlet request context");
        }
        ServletContext servletContext = webCtx.getServletContext();
        var webServer = webCtx.getWebServer();
        if (servletContext == null || servletContext.getContextPath() == null
                || webServer == null || webServer.getPort() <= 0) {
            throw new IllegalStateException("Local publication requires an active Servlet request context");
        }
        return webCtx;
    }

    private String resolveLocalScheme(HttpServletRequest request, Environment env) {
        if (isLocalSslEnabled(env)) {
            return "https";
        }
        if (request != null
                && "https".equalsIgnoreCase(request.getScheme())
                && !hasReverseProxyHttpsHeader(request)) {
            return "https";
        }
        return "http";
    }

    private boolean isLocalSslEnabled(Environment env) {
        if (env == null) {
            return false;
        }
        String explicitSsl = env.getProperty("server.ssl.enabled");
        if (StringUtils.hasText(explicitSsl)) {
            return Boolean.parseBoolean(explicitSsl.trim());
        }
        return StringUtils.hasText(env.getProperty("server.ssl.key-store"))
                || StringUtils.hasText(env.getProperty("server.ssl.bundle"))
                || StringUtils.hasText(env.getProperty("server.ssl.certificate"));
    }

    private boolean hasReverseProxyHttpsHeader(HttpServletRequest request) {
        String forwardedProto = request.getHeader("X-Forwarded-Proto");
        if (StringUtils.hasText(forwardedProto)) {
            for (String token : forwardedProto.split(",")) {
                if ("https".equalsIgnoreCase(token.trim())) {
                    return true;
                }
            }
        }
        String forwarded = request.getHeader("Forwarded");
        return StringUtils.hasText(forwarded)
                && forwarded.toLowerCase(Locale.ROOT).contains("proto=https");
    }

    private String buildLocalOpenApiBaseUrl(String scheme, String host, int localPort, String contextPath) {
        String effectiveScheme = StringUtils.hasText(scheme) ? scheme.trim().toLowerCase(Locale.ROOT) : "http";
        int defaultPort = "https".equals(effectiveScheme) ? 443 : 80;
        UriComponentsBuilder builder = UriComponentsBuilder.newInstance()
                .scheme(effectiveScheme)
                .host(host);
        if (localPort > 0 && localPort != defaultPort) {
            builder.port(localPort);
        }
        if (StringUtils.hasText(contextPath)) {
            builder.path(contextPath);
        }
        return builder.build().toUriString();
    }

    private String resolveLoopbackHost(ServletWebServerApplicationContext webCtx) {
        Environment env = webCtx.getEnvironment();
        String configuredAddress = env != null ? env.getProperty("server.address") : null;
        if (!StringUtils.hasText(configuredAddress)) {
            return "127.0.0.1";
        }
        String trimmed = configuredAddress.trim();
        if ("0.0.0.0".equals(trimmed)
                || "::".equals(trimmed)
                || "[::]".equals(trimmed)
                || "0:0:0:0:0:0:0:0".equals(trimmed)
                || "::1".equals(trimmed)
                || "[::1]".equals(trimmed)
                || "0:0:0:0:0:0:0:1".equals(trimmed)) {
            return "127.0.0.1";
        }
        return trimmed;
    }

    /** Whether this helper was configured to fetch documentation from a different URL/process. */
    public boolean usesConfiguredInternalBaseUrl() {
        return StringUtils.hasText(openApiInternalBaseUrl);
    }

    private String resolveLocalHost(HttpServletRequest request) {
        String localAddress = request.getLocalAddr();
        if (StringUtils.hasText(localAddress) && !"0:0:0:0:0:0:0:1".equals(localAddress)) {
            return localAddress;
        }
        String localName = request.getLocalName();
        if (StringUtils.hasText(localName) && !"0:0:0:0:0:0:0:1".equals(localName)) {
            return localName;
        }
        return "localhost";
    }

    private static boolean isMockHttpServletRequest(HttpServletRequest request) {
        jakarta.servlet.ServletRequest current = request;
        for (int depth = 0; current != null && depth < 16; depth++) {
            if ("org.springframework.mock.web.MockHttpServletRequest".equals(current.getClass().getName())) {
                return true;
            }
            if (current instanceof jakarta.servlet.ServletRequestWrapper wrapper) {
                current = wrapper.getRequest();
            } else {
                break;
            }
        }
        return false;
    }

    private record InProcessTargetOrigin(String scheme, String host, int port, String contextPath) {
    }

    private static final class InProcessHttpServletRequest implements HttpServletRequest {
        private final String scheme;
        private final String serverName;
        private final int serverPort;
        private final String contextPath;
        private final String servletPath;
        private final String requestUri;
        private final String requestUrl;
        private final Locale locale;
        private final Map<String, Object> attributes = new HashMap<>();

        private InProcessHttpServletRequest(
                String scheme,
                String serverName,
                int serverPort,
                String contextPath,
                String servletPath,
                String requestUri,
                String requestUrl,
                Locale locale
        ) {
            this.scheme = scheme;
            this.serverName = serverName;
            this.serverPort = serverPort;
            this.contextPath = contextPath;
            this.servletPath = servletPath;
            this.requestUri = requestUri;
            this.requestUrl = requestUrl;
            this.locale = locale;
        }

        @Override public String getAuthType() { return null; }
        @Override public Cookie[] getCookies() { return new Cookie[0]; }
        @Override public long getDateHeader(String name) { return -1L; }
        @Override public String getHeader(String name) { return null; }
        @Override public Enumeration<String> getHeaders(String name) { return Collections.emptyEnumeration(); }
        @Override public Enumeration<String> getHeaderNames() { return Collections.emptyEnumeration(); }
        @Override public int getIntHeader(String name) { return -1; }
        @Override public String getMethod() { return "GET"; }
        @Override public String getPathInfo() { return null; }
        @Override public String getPathTranslated() { return null; }
        @Override public String getContextPath() { return contextPath; }
        @Override public String getQueryString() { return null; }
        @Override public String getRemoteUser() { return null; }
        @Override public boolean isUserInRole(String role) { return false; }
        @Override public Principal getUserPrincipal() { return null; }
        @Override public String getRequestedSessionId() { return null; }
        @Override public String getRequestURI() { return requestUri; }
        @Override public StringBuffer getRequestURL() { return new StringBuffer(requestUrl); }
        @Override public String getServletPath() { return servletPath; }
        @Override public HttpSession getSession(boolean create) { return null; }
        @Override public HttpSession getSession() { return null; }
        @Override public String changeSessionId() { return null; }
        @Override public boolean isRequestedSessionIdValid() { return false; }
        @Override public boolean isRequestedSessionIdFromCookie() { return false; }
        @Override public boolean isRequestedSessionIdFromURL() { return false; }
        @Override public boolean authenticate(HttpServletResponse response) { return false; }
        @Override public void login(String username, String password) { }
        @Override public void logout() { }
        @Override public Collection<Part> getParts() { return List.of(); }
        @Override public Part getPart(String name) { return null; }
        @Override public <T extends HttpUpgradeHandler> T upgrade(Class<T> handlerClass) { return null; }
        @Override public Object getAttribute(String name) { return attributes.get(name); }
        @Override public Enumeration<String> getAttributeNames() { return Collections.enumeration(attributes.keySet()); }
        @Override public String getCharacterEncoding() { return StandardCharsets.UTF_8.name(); }
        @Override public void setCharacterEncoding(String env) { }
        @Override public int getContentLength() { return 0; }
        @Override public long getContentLengthLong() { return 0L; }
        @Override public String getContentType() { return null; }
        @Override public ServletInputStream getInputStream() { throw new UnsupportedOperationException(); }
        @Override public String getParameter(String name) { return null; }
        @Override public Enumeration<String> getParameterNames() { return Collections.emptyEnumeration(); }
        @Override public String[] getParameterValues(String name) { return null; }
        @Override public Map<String, String[]> getParameterMap() { return Map.of(); }
        @Override public String getProtocol() { return "HTTP/1.1"; }
        @Override public String getScheme() { return scheme; }
        @Override public String getServerName() { return serverName; }
        @Override public int getServerPort() { return serverPort; }
        @Override public BufferedReader getReader() { return new BufferedReader(new StringReader("")); }
        @Override public String getRemoteAddr() { return serverName; }
        @Override public String getRemoteHost() { return serverName; }
        @Override public void setAttribute(String name, Object o) { attributes.put(name, o); }
        @Override public void removeAttribute(String name) { attributes.remove(name); }
        @Override public Locale getLocale() { return locale; }
        @Override public Enumeration<Locale> getLocales() { return Collections.enumeration(List.of(locale)); }
        @Override public boolean isSecure() { return "https".equalsIgnoreCase(scheme); }
        @Override public RequestDispatcher getRequestDispatcher(String path) { return null; }
        @Override public int getRemotePort() { return 0; }
        @Override public String getLocalName() { return serverName; }
        @Override public String getLocalAddr() { return serverName; }
        @Override public int getLocalPort() { return serverPort; }
        @Override public ServletContext getServletContext() { return null; }
        @Override public jakarta.servlet.AsyncContext startAsync() { throw new UnsupportedOperationException(); }
        @Override public jakarta.servlet.AsyncContext startAsync(jakarta.servlet.ServletRequest servletRequest, jakarta.servlet.ServletResponse servletResponse) { throw new UnsupportedOperationException(); }
        @Override public boolean isAsyncStarted() { return false; }
        @Override public boolean isAsyncSupported() { return false; }
        @Override public jakarta.servlet.AsyncContext getAsyncContext() { return null; }
        @Override public jakarta.servlet.DispatcherType getDispatcherType() { return jakarta.servlet.DispatcherType.REQUEST; }
        @Override public String getRequestId() { return "in-process-openapi"; }
        @Override public String getProtocolRequestId() { return "in-process-openapi"; }
        @Override public ServletConnection getServletConnection() { return null; }
        @Override public HttpServletMapping getHttpServletMapping() { return null; }
    }
}
