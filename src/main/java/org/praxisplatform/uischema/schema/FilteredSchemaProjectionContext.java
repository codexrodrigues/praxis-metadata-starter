package org.praxisplatform.uischema.schema;

import org.praxisplatform.uischema.customfields.RequestHeaderResourceTenantContextResolver;
import org.springframework.util.StringUtils;

import java.security.Principal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Explicit request and security context for in-process {@link FilteredSchemaProjectionService}
 * invocations.
 *
 * <p>
 * Allows synchronous HTTP calls and asynchronous background or SSE threads (without
 * {@code RequestContextHolder}) to supply tenant, locale, principal, authorities, servlet
 * base-path, and request headers explicitly without relying on thread-bound Servlet state.
 * </p>
 */
public record FilteredSchemaProjectionContext(
        String tenant,
        Locale locale,
        Principal principal,
        Set<String> authorities,
        String basePath,
        Map<String, String> headers,
        String env
) {

    private static final FilteredSchemaProjectionContext EMPTY = new FilteredSchemaProjectionContext(
            null,
            null,
            null,
            Set.of(),
            null,
            Map.of(),
            null
    );

    public FilteredSchemaProjectionContext(
            String tenant,
            Locale locale,
            Principal principal,
            Set<String> authorities,
            String basePath,
            Map<String, String> headers
    ) {
        this(tenant, locale, principal, authorities, basePath, headers, null);
    }

    public FilteredSchemaProjectionContext {
        tenant = normalizeBlankToNull(tenant);
        basePath = normalizeBlankToNull(basePath);
        env = normalizeBlankToNull(env);
        authorities = authorities == null || authorities.isEmpty() ? Set.of() : Set.copyOf(authorities);
        headers = normalizeHeaders(headers);
    }

    /** Returns an empty projection context with no tenant, locale, principal, or headers. */
    public static FilteredSchemaProjectionContext empty() {
        return EMPTY;
    }

    /** Creates a minimal context carrying an explicit tenant identifier and locale. */
    public static FilteredSchemaProjectionContext ofTenant(String tenant, Locale locale) {
        return new FilteredSchemaProjectionContext(tenant, locale, null, Set.of(), null, Map.of(), null);
    }

    /** Returns {@code true} when no contextual values or headers are present. */
    public boolean isEmpty() {
        return tenant == null
                && locale == null
                && principal == null
                && authorities.isEmpty()
                && basePath == null
                && headers.isEmpty()
                && env == null;
    }

    /** Creates a fluent builder for {@link FilteredSchemaProjectionContext}. */
    public static Builder builder() {
        return new Builder();
    }

    /** Looks up a header value case-insensitively. */
    public Optional<String> header(String name) {
        if (!StringUtils.hasText(name) || headers.isEmpty()) {
            return Optional.empty();
        }
        String direct = headers.get(name);
        if (direct != null) {
            return Optional.of(direct);
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name)) {
                return Optional.ofNullable(entry.getValue());
            }
        }
        return Optional.empty();
    }

    /**
     * Resolves the effective tenant identifier from the explicit {@code tenant} field or
     * {@code X-Tenant}/{@code X-Tenant-ID} headers, validating format and header consistency.
     * Explicit {@code tenant} (populated by a trusted host resolver) intentionally takes
     * precedence over raw forwarded headers.
     */
    public String resolveEffectiveTenant() {
        if (tenant != null) {
            return RequestHeaderResourceTenantContextResolver.normalize(tenant);
        }
        String primary = RequestHeaderResourceTenantContextResolver.normalize(header("X-Tenant").orElse(null));
        String alternate = RequestHeaderResourceTenantContextResolver.normalize(header("X-Tenant-ID").orElse(null));
        if (primary != null && alternate != null && !primary.equals(alternate)) {
            throw new IllegalArgumentException("Conflicting tenant headers");
        }
        return primary != null ? primary : alternate;
    }

    /** Returns {@code true} when an explicit tenant or tenant header is present in this context. */
    public boolean hasExplicitTenantContext() {
        return tenant != null || header("X-Tenant").isPresent() || header("X-Tenant-ID").isPresent();
    }

    /** Returns the non-null locale, defaulting to {@link Locale#ROOT}. */
    public Locale effectiveLocale() {
        return locale != null ? locale : Locale.ROOT;
    }

    /** Resolves the effective environment identifier from {@link #env()} or {@code X-Env} header. */
    public String resolveEffectiveEnv() {
        if (env != null) {
            return env;
        }
        return normalizeBlankToNull(header("X-Env").orElse(null));
    }

    private static String normalizeBlankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private static Map<String, String> normalizeHeaders(Map<String, String> rawHeaders) {
        if (rawHeaders == null || rawHeaders.isEmpty()) {
            return Map.of();
        }
        Map<String, String> normalized = new LinkedHashMap<>();
        rawHeaders.forEach((rawKey, rawValue) -> {
            if (StringUtils.hasText(rawKey) && rawValue != null) {
                normalized.put(rawKey.trim(), rawValue.trim());
            }
        });
        return normalized.isEmpty() ? Map.of() : Collections.unmodifiableMap(normalized);
    }

    public static final class Builder {
        private String tenant;
        private Locale locale;
        private Principal principal;
        private Set<String> authorities = Set.of();
        private String basePath;
        private String env;
        private final Map<String, String> headers = new LinkedHashMap<>();

        private Builder() {
        }

        public Builder tenant(String tenant) {
            this.tenant = tenant;
            return this;
        }

        public Builder locale(Locale locale) {
            this.locale = locale;
            return this;
        }

        public Builder principal(Principal principal) {
            this.principal = principal;
            return this;
        }

        public Builder authorities(Set<String> authorities) {
            this.authorities = authorities == null ? Set.of() : Set.copyOf(authorities);
            return this;
        }

        public Builder basePath(String basePath) {
            this.basePath = basePath;
            return this;
        }

        public Builder env(String env) {
            this.env = env;
            return this;
        }

        public Builder header(String name, String value) {
            if (StringUtils.hasText(name) && value != null) {
                this.headers.put(name.trim(), value.trim());
            }
            return this;
        }

        public Builder headers(Map<String, String> headers) {
            if (headers != null) {
                headers.forEach(this::header);
            }
            return this;
        }

        public FilteredSchemaProjectionContext build() {
            return new FilteredSchemaProjectionContext(tenant, locale, principal, authorities, basePath, headers, env);
        }
    }
}
