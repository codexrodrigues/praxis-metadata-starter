package org.praxisplatform.uischema.schema;

import java.util.Map;

/**
 * Optional SPI for projecting unconditional resource-level authorization metadata
 * ({@code x-ui.fieldAccess}) into {@code /schemas/filtered} responses and contributing an
 * authorization fingerprint to {@code ETag} and {@code X-Schema-Hash}.
 *
 * <p>Implementations must evaluate only resource-level and caller-level policies without reading
 * or leaking record-level rules dependent on a specific {@code resourceId}.</p>
 */
@FunctionalInterface
public interface FilteredSchemaAuthorizationEnricher {

    /**
     * Enriches the filtered schema map with resource-level {@code x-ui.fieldAccess} metadata and
     * returns a deterministic authorization fingerprint incorporating the active policy set digest
     * and effective caller authorization scope.
     *
     * @param schemaMap mutable filtered schema map for the current request
     * @param resourceKey canonical resource key, if resolved
     * @param canonicalPath canonical OpenAPI operation path
     * @param operation normalized lowercase HTTP operation
     * @param schemaType normalized schema type ({@code request} or {@code response})
     * @return non-blank deterministic authorization fingerprint when active, or {@code null}/blank when inactive
     */
    String enrich(
            Map<String, Object> schemaMap,
            String resourceKey,
            String canonicalPath,
            String operation,
            String schemaType
    );
}
