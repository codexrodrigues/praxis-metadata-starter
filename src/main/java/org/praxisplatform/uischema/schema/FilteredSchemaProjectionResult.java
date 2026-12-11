package org.praxisplatform.uischema.schema;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;

/**
 * Materialized result of {@link FilteredSchemaProjectionService}, carrying both the structural
 * schema payload and its conditional-cache / identity evidence.
 *
 * <p>
 * When {@code notModified} is {@code true}, {@code schema} is {@code null} while {@code eTag},
 * {@code schemaHash}, {@code schemaId}, {@code schemaUrl}, and {@code publicationRevision} remain
 * populated so HTTP and in-process callers observe the exact same structural evidence.
 * </p>
 */
public record FilteredSchemaProjectionResult(
        Map<String, Object> schema,
        String schemaId,
        String schemaUrl,
        String schemaHash,
        String eTag,
        String publicationRevision,
        boolean notModified,
        boolean privateCache,
        String resolvedTenant,
        String canonicalPath,
        String normalizedOperation,
        String normalizedSchemaType,
        String resolvedIdField,
        boolean readOnly
) {

    /** Converts {@link #schema()} to a Jackson {@link JsonNode}, returning {@code null} when not modified. */
    public JsonNode toJsonNode(ObjectMapper objectMapper) {
        if (schema == null) {
            return null;
        }
        return objectMapper.valueToTree(schema);
    }
}
