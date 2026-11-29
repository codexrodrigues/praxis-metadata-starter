package org.praxisplatform.uischema.openapi;

import java.util.Locale;

/**
 * Configures which OpenAPI groups {@link OpenApiCanonicalOperationResolver} inspects when
 * verifying declared bulk operation identities.
 *
 * <ul>
 *   <li>{@link #ALL_PUBLISHED_GROUPS}: Inspects every registered OpenAPI group (default), ensuring
 *       cross-group collision checks even when host customizers rewrite {@code operationId} across
 *       groups.</li>
 *   <li>{@link #TARGET_GROUP}: Inspects only the resolved target resource group when no governed
 *       bulk OpenAPI publication is installed, avoiding cold startup cascades across unrelated or
 *       aggregated {@code @ApiGroup} documents. When a governed publication is active, all
 *       published groups remain verified.</li>
 * </ul>
 */
public enum BulkIdentityVerificationScope {
    ALL_PUBLISHED_GROUPS,
    TARGET_GROUP;

    /**
     * Parses a configuration value (case-insensitive, allowing {@code -} or {@code _}), defaulting
     * {@code null}/blank values to {@link #ALL_PUBLISHED_GROUPS}.
     */
    public static BulkIdentityVerificationScope fromProperty(String raw) {
        if (raw == null || raw.isBlank()) {
            return ALL_PUBLISHED_GROUPS;
        }
        String normalized = raw.trim().replace('-', '_').toUpperCase(Locale.ROOT);
        try {
            return valueOf(normalized);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException(
                    "Invalid praxis.openapi.bulk-identity-verification-scope '" + raw
                            + "'; expected ALL_PUBLISHED_GROUPS or TARGET_GROUP",
                    invalid);
        }
    }
}
