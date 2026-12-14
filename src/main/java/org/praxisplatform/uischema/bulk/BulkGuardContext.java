package org.praxisplatform.uischema.bulk;

import com.fasterxml.jackson.annotation.JsonIgnoreType;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Trusted server-side context passed to {@link BulkAuthorizationGuard} during proposal admission,
 * cohort selection, confirmation, and per-item execution.
 *
 * <p>Instances are immutable and annotated with {@link JsonIgnoreType} so internal authorization
 * contexts never serialize into public HTTP responses.</p>
 */
@JsonIgnoreType
public record BulkGuardContext(
        String resourceKey,
        String operationId,
        BulkMode mode,
        String proposalId,
        Set<String> targetFields,
        int targetCount,
        List<Object> targetIdentities,
        Map<String, Object> proposalGuardAttributes
) {
    static final int MAX_GUARD_ATTRIBUTES = 64;
    static final int MAX_GUARD_ATTRIBUTE_KEY_LENGTH = 128;
    static final int MAX_GUARD_ATTRIBUTE_STRING_LENGTH = 1024;
    private static final Pattern ALLOWED_KEY_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");
    private static final List<String> FORBIDDEN_KEY_SUBSTRINGS = List.of(
            "password",
            "passwd",
            "secret",
            "token",
            "credential",
            "apikey",
            "privatekey",
            "cookie",
            "bearer",
            "jwt",
            "rawheader",
            "sessionid",
            "accesskey",
            "signingkey",
            "authheader"
    );

    public BulkGuardContext(
            String resourceKey,
            String operationId,
            BulkMode mode,
            String proposalId,
            Set<String> targetFields,
            int targetCount
    ) {
        this(resourceKey, operationId, mode, proposalId, targetFields, targetCount, List.of(), Map.of());
    }

    public BulkGuardContext {
        BulkContractChecks.text(resourceKey, "resourceKey");
        BulkContractChecks.text(operationId, "operationId");
        Objects.requireNonNull(mode, "mode is required");
        resourceKey = resourceKey.trim();
        operationId = operationId.trim();
        proposalId = normalizeProposalId(proposalId);
        targetFields = normalizeTargetFields(targetFields);
        if (targetCount < 0) {
            throw new IllegalArgumentException("targetCount must be >= 0");
        }
        targetIdentities = normalizeTargetIdentities(targetIdentities);
        proposalGuardAttributes = sanitizeProposalGuardAttributes(proposalGuardAttributes);
    }

    private static String normalizeProposalId(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static Set<String> normalizeTargetFields(Set<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return Set.of();
        }
        Set<String> normalized = new LinkedHashSet<>(raw.size());
        for (String field : raw) {
            if (field != null) {
                String trimmed = field.trim();
                if (!trimmed.isEmpty()) {
                    normalized.add(trimmed);
                }
            }
        }
        return normalized.isEmpty() ? Set.of() : Collections.unmodifiableSet(normalized);
    }

    private static List<Object> normalizeTargetIdentities(List<Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<Object> normalized = new ArrayList<>(raw.size());
        for (Object identity : raw) {
            if (identity != null) {
                normalized.add(identity);
            }
        }
        return normalized.isEmpty() ? List.of() : List.copyOf(normalized);
    }

    static boolean isAllowedGuardAttributeKey(String key) {
        if (key == null) {
            return false;
        }
        String trimmed = key.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_GUARD_ATTRIBUTE_KEY_LENGTH) {
            return false;
        }
        if (!ALLOWED_KEY_PATTERN.matcher(trimmed).matches()) {
            return false;
        }
        String compact = trimmed.toLowerCase(Locale.ROOT).replaceAll("[_.:-]", "");
        for (String forbidden : FORBIDDEN_KEY_SUBSTRINGS) {
            if (compact.contains(forbidden)) {
                return false;
            }
        }
        return true;
    }

    static boolean isAllowedGuardAttributeString(String value) {
        if (value == null || value.length() > MAX_GUARD_ATTRIBUTE_STRING_LENGTH) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\0' || Character.isISOControl(c)) {
                return false;
            }
            if (Character.isHighSurrogate(c)) {
                if (++i >= value.length() || !Character.isLowSurrogate(value.charAt(i))) {
                    return false;
                }
            } else if (Character.isLowSurrogate(c)) {
                return false;
            }
        }
        return true;
    }

    static Map<String, Object> sanitizeProposalGuardAttributes(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> sanitized = new TreeMap<>();
        for (Map.Entry<String, Object> entry : raw.entrySet()) {
            String rawKey = entry.getKey();
            if (!isAllowedGuardAttributeKey(rawKey)) {
                continue;
            }
            Object normalizedValue = normalizeGuardAttributeValue(entry.getValue());
            if (normalizedValue == null) {
                continue;
            }
            String key = rawKey.trim();
            if (!sanitized.containsKey(key) && sanitized.size() >= MAX_GUARD_ATTRIBUTES) {
                continue;
            }
            sanitized.put(key, normalizedValue);
        }
        return sanitized.isEmpty() ? Map.of() : Collections.unmodifiableMap(sanitized);
    }

    private static Object normalizeGuardAttributeValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String text) {
            return isAllowedGuardAttributeString(text) ? text : null;
        }
        if (value instanceof Boolean || value instanceof Integer || value instanceof Long) {
            return value;
        }
        if (value instanceof Short || value instanceof Byte) {
            return ((Number) value).intValue();
        }
        if (value instanceof BigInteger bigInt) {
            return bigInt.abs().toString().length() <= 256 ? bigInt : null;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.precision() <= 256 && Math.abs((long) decimal.scale()) <= BulkJsonValues.MAX_DECIMAL_SCALE
                    ? decimal
                    : null;
        }
        return null;
    }

    @Override
    public String toString() {
        return "BulkGuardContext[protected, mode=" + mode + ", targetCount=" + targetCount + "]";
    }
}
