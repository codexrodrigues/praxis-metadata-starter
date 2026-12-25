package org.praxisplatform.uischema.surface;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Representacao serializavel de um vinculo de filtragem pai -> filho declarado em
 * {@link org.praxisplatform.uischema.annotation.FilterBinding}.
 *
 * @since 8.0.0
 */
public record RelatedFilterBinding(
        String sourceField,
        String targetFilterField,
        @JsonInclude(JsonInclude.Include.NON_NULL) String operator,
        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean required
) {
    public RelatedFilterBinding {
        sourceField = normalize(sourceField);
        targetFilterField = normalize(targetFilterField);
        operator = normalize(operator);
        if (sourceField == null || targetFilterField == null) {
            throw new IllegalArgumentException(
                    "Related filter binding requires non-blank sourceField and targetFilterField.");
        }
        required = Boolean.TRUE.equals(required) ? Boolean.TRUE : null;
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
