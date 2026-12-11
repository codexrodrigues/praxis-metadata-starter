package org.praxisplatform.uischema.schema;

import org.springframework.util.StringUtils;

/**
 * Parameters for resolving and projecting a canonical filtered schema via
 * {@link FilteredSchemaProjectionService}.
 */
public record FilteredSchemaProjectionRequest(
        String path,
        String resourcePath,
        String operation,
        boolean includeInternalSchemas,
        String schemaType,
        String idField,
        Boolean readOnly,
        String ifNoneMatch
) {

    private static final String DEFAULT_OPERATION = "get";
    private static final String DEFAULT_SCHEMA_TYPE = "response";

    public FilteredSchemaProjectionRequest {
        operation = StringUtils.hasText(operation) ? operation.trim() : DEFAULT_OPERATION;
        schemaType = StringUtils.hasText(schemaType) ? schemaType.trim() : DEFAULT_SCHEMA_TYPE;
    }

    /** Creates a minimal projection request for {@code path}, {@code operation}, and {@code schemaType}. */
    public static FilteredSchemaProjectionRequest of(String path, String operation, String schemaType) {
        return new FilteredSchemaProjectionRequest(path, null, operation, false, schemaType, null, null, null);
    }

    /** Creates a fluent builder for {@link FilteredSchemaProjectionRequest}. */
    public static Builder builder() {
        return new Builder();
    }

    /** Returns {@code path} when non-blank, falling back to {@code resourcePath}. */
    public String effectivePath() {
        return StringUtils.hasText(path) ? path : resourcePath;
    }

    public static final class Builder {
        private String path;
        private String resourcePath;
        private String operation = DEFAULT_OPERATION;
        private boolean includeInternalSchemas;
        private String schemaType = DEFAULT_SCHEMA_TYPE;
        private String idField;
        private Boolean readOnly;
        private String ifNoneMatch;

        private Builder() {
        }

        public Builder path(String path) {
            this.path = path;
            return this;
        }

        public Builder resourcePath(String resourcePath) {
            this.resourcePath = resourcePath;
            return this;
        }

        public Builder operation(String operation) {
            this.operation = operation;
            return this;
        }

        public Builder includeInternalSchemas(boolean includeInternalSchemas) {
            this.includeInternalSchemas = includeInternalSchemas;
            return this;
        }

        public Builder schemaType(String schemaType) {
            this.schemaType = schemaType;
            return this;
        }

        public Builder idField(String idField) {
            this.idField = idField;
            return this;
        }

        public Builder readOnly(Boolean readOnly) {
            this.readOnly = readOnly;
            return this;
        }

        public Builder ifNoneMatch(String ifNoneMatch) {
            this.ifNoneMatch = ifNoneMatch;
            return this;
        }

        public FilteredSchemaProjectionRequest build() {
            return new FilteredSchemaProjectionRequest(
                    path,
                    resourcePath,
                    operation,
                    includeInternalSchemas,
                    schemaType,
                    idField,
                    readOnly,
                    ifNoneMatch
            );
        }
    }
}
