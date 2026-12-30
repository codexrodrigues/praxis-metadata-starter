package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Formato do valor emitido no formulario para campos e anexos de arquivo em
 * {@code x-ui.fileAttachment.valueMode} e {@code x-ui.fileBinding.valueMode}.
 *
 * @since 8.0.0
 */
public enum FileValueMode {
    /**
     * Sentinela padrao: omite {@code valueMode} quando nao resolvido pelo contexto.
     * Para campos {@code String} anotados com {@link UiFileBinding}, resolve para {@link #ID}.
     */
    AUTO(""),
    /** Identificador unico do arquivo ({@code "id"}). */
    ID("id"),
    /** Objeto de metadados do arquivo ({@code "metadata"}). */
    METADATA("metadata"),
    /** Lista de identificadores de arquivo ({@code "id[]"}). */
    ID_LIST("id[]"),
    /** Lista de objetos de metadados de arquivo ({@code "metadata[]"}). */
    METADATA_LIST("metadata[]");

    private final String wireValue;

    FileValueMode(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Token serializado em {@code x-ui}, ou string vazia quando {@link #AUTO}.
     *
     * @return valor wire do modo de valor
     */
    public String wireValue() {
        return wireValue;
    }

    /**
     * Indica se o modo foi declarado explicitamente (diferente de {@link #AUTO}).
     *
     * @return {@code true} quando explicito
     */
    public boolean isExplicit() {
        return this != AUTO;
    }

    /**
     * Resolve uma string declarada em metadados para a constante explicita correspondente.
     *
     * @param raw valor textual bruto
     * @return constante correspondente, ou {@link Optional#empty()} se nulo, vazio ou invalido
     */
    public static Optional<FileValueMode> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "id" -> Optional.of(ID);
            case "metadata" -> Optional.of(METADATA);
            case "id[]" -> Optional.of(ID_LIST);
            case "metadata[]" -> Optional.of(METADATA_LIST);
            default -> Optional.empty();
        };
    }
}
