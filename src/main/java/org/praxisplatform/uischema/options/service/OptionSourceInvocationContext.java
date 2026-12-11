package org.praxisplatform.uischema.options.service;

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
 * Explicit invocation context for in-process option-source execution.
 *
 * <p>
 * Enables background and async agent/SSE threads (without {@code ServletRequestAttributes} or
 * {@code RequestContextHolder}) to supply tenant, locale, principal, authorities, headers, and
 * private execution attributes explicitly.
 * </p>
 */
public record OptionSourceInvocationContext(
        String tenant,
        Locale locale,
        Principal principal,
        Set<String> authorities,
        Map<String, String> headers,
        Map<String, Object> attributes,
        String basePath
) {

    private static final OptionSourceInvocationContext EMPTY = new OptionSourceInvocationContext(
            null,
            null,
            null,
            Set.of(),
            Map.of(),
            Map.of(),
            null
    );

    public OptionSourceInvocationContext(
            String tenant,
            Locale locale,
            Principal principal,
            Set<String> authorities,
            Map<String, String> headers,
            Map<String, Object> attributes
    ) {
        this(tenant, locale, principal, authorities, headers, attributes, null);
    }

    public OptionSourceInvocationContext {
        tenant = normalizeBlankToNull(tenant);
        basePath = normalizeBlankToNull(basePath);
        authorities = authorities == null || authorities.isEmpty() ? Set.of() : Set.copyOf(authorities);
        headers = normalizeHeaders(headers);
        attributes = normalizeAttributes(attributes);
    }

    /** Returns an empty invocation context. */
    public static OptionSourceInvocationContext empty() {
        return EMPTY;
    }

    /** Creates a fluent builder for {@link OptionSourceInvocationContext}. */
    public static Builder builder() {
        return new Builder();
    }

    /** Returns {@code true} when no contextual values or attributes are present. */
    public boolean isEmpty() {
        return tenant == null
                && locale == null
                && principal == null
                && authorities.isEmpty()
                && headers.isEmpty()
                && attributes.isEmpty()
                && basePath == null;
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
     * Resolves the effective tenant identifier from {@link #tenant()} or {@code X-Tenant}/
     * {@code X-Tenant-ID} headers, validating format and header consistency. Explicit
     * {@link #tenant()} intentionally takes precedence over raw forwarded headers.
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

    /** Converts this invocation context into private {@link OptionSourceExecutionContext} attributes. */
    public Map<String, Object> toExecutionAttributes() {
        if (isEmpty()) {
            return Map.of();
        }
        Map<String, Object> merged = new LinkedHashMap<>(attributes);
        String effectiveTenant = resolveEffectiveTenant();
        if (effectiveTenant != null) {
            merged.putIfAbsent(OptionSourceExecutionContext.ATTR_TENANT, effectiveTenant);
        }
        if (locale != null) {
            merged.putIfAbsent(OptionSourceExecutionContext.ATTR_LOCALE, locale);
        }
        if (principal != null) {
            merged.putIfAbsent(OptionSourceExecutionContext.ATTR_PRINCIPAL, principal);
            if (StringUtils.hasText(principal.getName())) {
                merged.putIfAbsent(OptionSourceExecutionContext.ATTR_PRINCIPAL_NAME, principal.getName());
            }
        }
        if (!authorities.isEmpty()) {
            merged.putIfAbsent(OptionSourceExecutionContext.ATTR_AUTHORITIES, authorities);
        }
        if (!headers.isEmpty()) {
            merged.putIfAbsent(OptionSourceExecutionContext.ATTR_HEADERS, headers);
        }
        return Collections.unmodifiableMap(merged);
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

    private static Map<String, Object> normalizeAttributes(Map<String, Object> rawAttributes) {
        if (rawAttributes == null || rawAttributes.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> normalized = new LinkedHashMap<>();
        rawAttributes.forEach((rawKey, value) -> {
            if (StringUtils.hasText(rawKey) && value != null) {
                normalized.put(rawKey.trim(), value);
            }
        });
        return normalized.isEmpty() ? Map.of() : Collections.unmodifiableMap(normalized);
    }

    public static final class Builder {
        private String tenant;
        private Locale locale;
        private Principal principal;
        private Set<String> authorities = Set.of();
        private final Map<String, String> headers = new LinkedHashMap<>();
        private final Map<String, Object> attributes = new LinkedHashMap<>();
        private String basePath;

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

        public Builder attribute(String name, Object value) {
            if (StringUtils.hasText(name) && value != null) {
                this.attributes.put(name.trim(), value);
            }
            return this;
        }

        public Builder attributes(Map<String, Object> attributes) {
            if (attributes != null) {
                attributes.forEach(this::attribute);
            }
            return this;
        }

        public Builder basePath(String basePath) {
            this.basePath = basePath;
            return this;
        }

        public OptionSourceInvocationContext build() {
            return new OptionSourceInvocationContext(tenant, locale, principal, authorities, headers, attributes, basePath);
        }
    }
}
