package org.praxisplatform.uischema.schema;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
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
        boolean readOnly,
        List<String> varyHeaders
) {

    public static final List<String> DEFAULT_VARY_HEADERS = List.of(
            "Accept-Encoding",
            "X-Tenant",
            "X-Tenant-ID",
            "X-Tenant-Realm",
            "X-Organization-ID"
    );

    public FilteredSchemaProjectionResult {
        varyHeaders = (varyHeaders == null || varyHeaders.isEmpty())
                ? DEFAULT_VARY_HEADERS
                : List.copyOf(varyHeaders);
    }

    public FilteredSchemaProjectionResult(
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
        this(
                schema,
                schemaId,
                schemaUrl,
                schemaHash,
                eTag,
                publicationRevision,
                notModified,
                privateCache,
                resolvedTenant,
                canonicalPath,
                normalizedOperation,
                normalizedSchemaType,
                resolvedIdField,
                readOnly,
                DEFAULT_VARY_HEADERS
        );
    }

    /** Converts {@link #schema()} to a Jackson {@link JsonNode}, returning {@code null} when not modified. */
    public JsonNode toJsonNode(ObjectMapper objectMapper) {
        if (schema == null) {
            return null;
        }
        return objectMapper.valueToTree(schema);
    }
}
