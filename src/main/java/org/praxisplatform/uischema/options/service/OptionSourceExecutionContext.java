package org.praxisplatform.uischema.options.service;

import org.praxisplatform.uischema.options.OptionSourceType;

import java.security.Principal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Private execution context passed to option-source providers.
 *
 * <p>
 * The structural fields identify the public source and operation being executed. The
 * {@code attributes} map is reserved for host-private data resolved by
 * {@link OptionSourceContextResolver}; it must not be copied to schemas, OpenAPI,
 * response payloads, examples, logs intended for clients, or error messages.
 * </p>
 */
public record OptionSourceExecutionContext(
        String sourceKey,
        OptionSourceType sourceType,
        String resourcePath,
        OptionSourceOperation operation,
        Map<String, Object> attributes
) {

    public static final String ATTR_TENANT = "praxis.tenant";
    public static final String ATTR_LOCALE = "praxis.locale";
    public static final String ATTR_PRINCIPAL = "praxis.principal";
    public static final String ATTR_PRINCIPAL_NAME = "praxis.principalName";
    public static final String ATTR_AUTHORITIES = "praxis.authorities";
    public static final String ATTR_HEADERS = "praxis.headers";

    public OptionSourceExecutionContext {
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }

    /**
     * Merges explicit invocation-context attributes without overwriting host-private attributes
     * already resolved by {@link OptionSourceContextResolver}.
     */
    public OptionSourceExecutionContext withInvocationContext(OptionSourceInvocationContext invocationContext) {
        if (invocationContext == null || invocationContext.isEmpty()) {
            return this;
        }
        Map<String, Object> merged = new LinkedHashMap<>(attributes);
        invocationContext.toExecutionAttributes().forEach(merged::putIfAbsent);
        return new OptionSourceExecutionContext(sourceKey, sourceType, resourcePath, operation, merged);
    }

    /** Returns the resolved tenant identifier, if present in private execution attributes. */
    public Optional<String> tenant() {
        Object value = attributes.get(ATTR_TENANT);
        if (value == null) {
            value = attributes.get("tenant");
        }
        return value instanceof String s && !s.isBlank() ? Optional.of(s.trim()) : Optional.empty();
    }

    /** Returns the resolved invocation locale, if present in private execution attributes. */
    public Optional<Locale> locale() {
        Object value = attributes.get(ATTR_LOCALE);
        return value instanceof Locale loc ? Optional.of(loc) : Optional.empty();
    }

    /** Returns the resolved invocation principal, if present in private execution attributes. */
    public Optional<Principal> principal() {
        Object value = attributes.get(ATTR_PRINCIPAL);
        return value instanceof Principal p ? Optional.of(p) : Optional.empty();
    }

    /** Returns granted authority names present in private execution attributes, if any. */
    public Set<String> authorities() {
        Object value = attributes.get(ATTR_AUTHORITIES);
        if (!(value instanceof Collection<?> raw)) {
            return Set.of();
        }
        Set<String> resolved = new LinkedHashSet<>();
        for (Object item : raw) {
            if (item != null) {
                String text = item.toString().trim();
                if (!text.isEmpty()) {
                    resolved.add(text);
                }
            }
        }
        return Set.copyOf(resolved);
    }
}
