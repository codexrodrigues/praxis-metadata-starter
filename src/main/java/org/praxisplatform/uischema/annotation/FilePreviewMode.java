package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Modo de pre-visualizacao para campos e anexos de arquivo em
 * {@code x-ui.fileAttachment.previewMode} e {@code x-ui.fileBinding.previewMode}.
 *
 * @since 8.0.0
 */
public enum FilePreviewMode {
    /** Sentinela padrao: nao emite {@code previewMode}. */
    AUTO(""),
    /** Pre-visualizacao circular/identitaria de avatar ({@code "avatar"}). */
    AVATAR("avatar"),
    /** Pre-visualizacao retangular de imagem ({@code "image"}). */
    IMAGE("image"),
    /** Pre-visualizacao documental ({@code "document"}). */
    DOCUMENT("document");

    private final String wireValue;

    FilePreviewMode(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Token serializado em {@code x-ui}, ou string vazia quando {@link #AUTO}.
     *
     * @return valor wire do modo de pre-visualizacao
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
    public static Optional<FilePreviewMode> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "avatar" -> Optional.of(AVATAR);
            case "image" -> Optional.of(IMAGE);
            case "document" -> Optional.of(DOCUMENT);
            default -> Optional.empty();
        };
    }
}
