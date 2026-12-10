package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Estrategia visual de densidade e enfase para {@code x-ui.presentation.appearance}.
 *
 * @since 8.0.0
 */
public enum PresentationAppearance {
    /** Sentinela padrao: nao emite {@code x-ui.presentation.appearance}. */
    AUTO(""),
    /** Superficie discreta sem preenchimento ({@code "plain"}). */
    PLAIN("plain"),
    /** Preenchimento suave com baixo contraste ({@code "soft"}). */
    SOFT("soft"),
    /** Contorno delimitado sem fundo solido ({@code "outlined"}). */
    OUTLINED("outlined"),
    /** Preenchimento solido de maior destaque ({@code "filled"}). */
    FILLED("filled");

    private final String wireValue;

    PresentationAppearance(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Token serializado em {@code x-ui.presentation.appearance}, ou string vazia quando {@link #AUTO}.
     *
     * @return valor wire da aparencia
     */
    public String wireValue() {
        return wireValue;
    }

    /**
     * Indica se a aparencia foi declarada explicitamente (diferente de {@link #AUTO}).
     *
     * @return {@code true} quando explicita
     */
    public boolean isExplicit() {
        return this != AUTO;
    }

    /**
     * Resolve uma string declarada em metadados para a respectiva constante explicita.
     *
     * @param raw valor textual bruto
     * @return constante correspondente, ou {@link Optional#empty()} se nulo, vazio ou invalido
     */
    public static Optional<PresentationAppearance> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "plain" -> Optional.of(PLAIN);
            case "soft" -> Optional.of(SOFT);
            case "outlined" -> Optional.of(OUTLINED);
            case "filled" -> Optional.of(FILLED);
            default -> Optional.empty();
        };
    }
}
