package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Estrategia de staging do upload para campos e anexos de arquivo em
 * {@code x-ui.fileAttachment.stagingMode} e {@code x-ui.fileBinding.stagingMode}.
 *
 * @since 8.0.0
 */
public enum FileStagingMode {
    /** Sentinela padrao: nao emite {@code stagingMode}. */
    AUTO(""),
    /** Envia o arquivo imediatamente ao selecionar ({@code "on-select"}). */
    ON_SELECT("on-select"),
    /** Adia o envio para o momento de submissao do formulario ({@code "on-submit"}). */
    ON_SUBMIT("on-submit");

    private final String wireValue;

    FileStagingMode(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Token serializado em {@code x-ui}, ou string vazia quando {@link #AUTO}.
     *
     * @return valor wire do modo de staging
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
    public static Optional<FileStagingMode> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "on-select" -> Optional.of(ON_SELECT);
            case "on-submit" -> Optional.of(ON_SUBMIT);
            default -> Optional.empty();
        };
    }
}
