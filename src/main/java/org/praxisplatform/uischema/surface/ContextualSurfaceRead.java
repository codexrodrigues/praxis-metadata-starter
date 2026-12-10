package org.praxisplatform.uischema.surface;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Authorized values, optional row-level field access projection, and destination availability from the same item read. */
@Schema(
        name = "ContextualSurfaceRead",
        description = "Resposta enxuta de leitura contextual de uma surface de item, reunindo apenas os "
                + "valores resumidos permitidos pela politica do host, a revisao estrutural corrente, "
                + "as restricoes row-level opcionais por campo (_fieldAccess) e "
                + "as surfaces de destino autorizadas para o registro."
)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContextualSurfaceRead(
        @Schema(description = "Identificador canonico da surface de item consultada.")
        String surfaceId,
        @Schema(description = "Revisao da publicacao OpenAPI sob a qual a leitura contextual foi admitida.")
        String schemaPublication,
        @Schema(description = "Mapa enxuto e sanitizado com os campos selecionados pelo contrato de Quick View / Visao 360.")
        Map<String, Object> data,
        @Schema(description = "Catalogo contextual filtrado das surfaces de destino permitidas para o item e usuario atuais.")
        SurfaceCatalogResponse destinations,
        @JsonProperty("_fieldAccess")
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        @Schema(description = "Projecao condicional ou row-level de acesso/mascaramento por campo (omitida quando nula ou vazia).")
        Map<String, Object> fieldAccess
) {

    public ContextualSurfaceRead {
        fieldAccess = normalizeFieldAccess(fieldAccess);
    }

    /**
     * Construtor retrocompativel sem projecao {@code _fieldAccess}.
     */
    public ContextualSurfaceRead(
            String surfaceId,
            String schemaPublication,
            Map<String, Object> data,
            SurfaceCatalogResponse destinations
    ) {
        this(surfaceId, schemaPublication, data, destinations, null);
    }

    /**
     * Retorna uma copia imutavel quanto a {@code _fieldAccess} mantendo os demais campos da leitura contextual.
     */
    public ContextualSurfaceRead withFieldAccess(Map<String, ?> fieldAccess) {
        return new ContextualSurfaceRead(surfaceId, schemaPublication, data, destinations, normalizeFieldAccess(fieldAccess));
    }

    private static Map<String, Object> normalizeFieldAccess(Map<String, ?> fieldAccess) {
        if (fieldAccess == null || fieldAccess.isEmpty()) {
            return null;
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        fieldAccess.forEach((key, value) -> {
            if (key != null && !key.isBlank() && value != null) {
                copy.put(key.trim(), value);
            }
        });
        return copy.isEmpty() ? null : Collections.unmodifiableMap(copy);
    }
}
