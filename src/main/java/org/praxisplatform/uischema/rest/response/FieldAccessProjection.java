package org.praxisplatform.uischema.rest.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Projecao canonica por campo para o canal row-level {@code _fieldAccess} de {@link RestApiResponse}.
 *
 * <p>Representa restricoes condicionais ou dependentes do registro avaliadas atomicamente durante
 * a leitura do recurso (visibilidade, gravabilidade, mascaramento e usos interditados), mantendo
 * propriedades ausentes omitidas na serializacao JSON.</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FieldAccessProjection(
        Boolean visible,
        Boolean writable,
        Boolean creatable,
        Boolean updatable,
        Boolean masked,
        String maskStrategy,
        Boolean revealable,
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        List<String> forbiddenFieldUses,
        String reason
) {

    public FieldAccessProjection {
        maskStrategy = trimToNull(maskStrategy);
        reason = trimToNull(reason);
        forbiddenFieldUses = normalizeForbiddenFieldUses(forbiddenFieldUses);
    }

    /** Cria projecao de campo mascarado somente leitura para o registro atual. */
    public static FieldAccessProjection masked(String maskStrategy, boolean revealable, String reason) {
        return new FieldAccessProjection(
                Boolean.TRUE,
                Boolean.FALSE,
                null,
                null,
                Boolean.TRUE,
                maskStrategy,
                revealable,
                null,
                reason
        );
    }

    /** Cria projecao de campo visivel porem somente leitura no registro atual. */
    public static FieldAccessProjection readOnly(String reason) {
        return new FieldAccessProjection(
                Boolean.TRUE,
                Boolean.FALSE,
                null,
                null,
                Boolean.FALSE,
                null,
                null,
                null,
                reason
        );
    }

    /** Cria projecao de campo oculto e nao gravavel no registro atual. */
    public static FieldAccessProjection hidden(String reason) {
        return new FieldAccessProjection(
                Boolean.FALSE,
                Boolean.FALSE,
                null,
                null,
                Boolean.FALSE,
                null,
                null,
                null,
                reason
        );
    }

    public static Builder builder() {
        return new Builder();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static List<String> normalizeForbiddenFieldUses(List<String> uses) {
        if (uses == null || uses.isEmpty()) {
            return null;
        }
        List<String> cleaned = uses.stream()
                .map(FieldAccessProjection::trimToNull)
                .filter(java.util.Objects::nonNull)
                .toList();
        return cleaned.isEmpty() ? null : List.copyOf(cleaned);
    }

    /** Builder fluente para combinacoes personalizadas de metadados {@code _fieldAccess}. */
    public static final class Builder {
        private Boolean visible;
        private Boolean writable;
        private Boolean creatable;
        private Boolean updatable;
        private Boolean masked;
        private String maskStrategy;
        private Boolean revealable;
        private List<String> forbiddenFieldUses;
        private String reason;

        private Builder() {
        }

        public Builder visible(Boolean visible) {
            this.visible = visible;
            return this;
        }

        public Builder writable(Boolean writable) {
            this.writable = writable;
            return this;
        }

        public Builder creatable(Boolean creatable) {
            this.creatable = creatable;
            return this;
        }

        public Builder updatable(Boolean updatable) {
            this.updatable = updatable;
            return this;
        }

        public Builder masked(Boolean masked) {
            this.masked = masked;
            return this;
        }

        public Builder maskStrategy(String maskStrategy) {
            this.maskStrategy = maskStrategy;
            return this;
        }

        public Builder revealable(Boolean revealable) {
            this.revealable = revealable;
            return this;
        }

        public Builder forbiddenFieldUses(List<String> forbiddenFieldUses) {
            this.forbiddenFieldUses = forbiddenFieldUses;
            return this;
        }

        public Builder reason(String reason) {
            this.reason = reason;
            return this;
        }

        public FieldAccessProjection build() {
            return new FieldAccessProjection(
                    visible,
                    writable,
                    creatable,
                    updatable,
                    masked,
                    maskStrategy,
                    revealable,
                    forbiddenFieldUses,
                    reason
            );
        }
    }
}
