package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Estilo visual de acoes de overlay em {@code x-ui.inlineOverlay.actions.*.appearance}.
 *
 * @since 8.0.0
 */
public enum OverlayActionAppearance {
    /** Sentinela padrao: nao emite {@code appearance}. */
    UNSPECIFIED(""),
    /** Botao textual discreto ({@code "text"}). */
    TEXT("text"),
    /** Botao com contorno ({@code "outlined"}). */
    OUTLINED("outlined"),
    /** Botao preenchido ({@code "filled"}). */
    FILLED("filled"),
    /** Botao elevado ({@code "elevated"}). */
    ELEVATED("elevated");

    private final String wireValue;

    OverlayActionAppearance(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Token serializado em {@code x-ui.inlineOverlay.actions.*.appearance}, ou string vazia quando {@link #UNSPECIFIED}.
     *
     * @return valor wire da aparencia
     */
    public String wireValue() {
        return wireValue;
    }

    /**
     * Indica se a aparencia foi declarada explicitamente (diferente de {@link #UNSPECIFIED}).
     *
     * @return {@code true} quando explicita
     */
    public boolean isExplicit() {
        return this != UNSPECIFIED;
    }

    /**
     * Resolve uma string declarada em metadados para a constante explicita correspondente.
     *
     * @param raw valor textual bruto
     * @return constante correspondente, ou {@link Optional#empty()} se nulo, vazio ou invalido
     */
    public static Optional<OverlayActionAppearance> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "text" -> Optional.of(TEXT);
            case "outlined" -> Optional.of(OUTLINED);
            case "filled" -> Optional.of(FILLED);
            case "elevated" -> Optional.of(ELEVATED);
            default -> Optional.empty();
        };
    }
}
