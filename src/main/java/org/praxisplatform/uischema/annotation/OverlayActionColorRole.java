package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Papel semantico de cor para acoes de overlay em {@code x-ui.inlineOverlay.actions.*.colorRole}.
 *
 * @since 8.0.0
 */
public enum OverlayActionColorRole {
    /** Sentinela padrao: nao emite {@code colorRole}. */
    UNSPECIFIED(""),
    /** Destaque primario ({@code "primary"}). */
    PRIMARY("primary"),
    /** Acao neutra ({@code "neutral"}). */
    NEUTRAL("neutral"),
    /** Acao de cautela ({@code "warning"}). */
    WARNING("warning"),
    /** Acao destrutiva ou de limpeza ({@code "danger"}). */
    DANGER("danger");

    private final String wireValue;

    OverlayActionColorRole(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Token serializado em {@code x-ui.inlineOverlay.actions.*.colorRole}, ou string vazia quando {@link #UNSPECIFIED}.
     *
     * @return valor wire do papel de cor
     */
    public String wireValue() {
        return wireValue;
    }

    /**
     * Indica se o papel de cor foi declarado explicitamente (diferente de {@link #UNSPECIFIED}).
     *
     * @return {@code true} quando explicito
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
    public static Optional<OverlayActionColorRole> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "primary" -> Optional.of(PRIMARY);
            case "neutral" -> Optional.of(NEUTRAL);
            case "warning" -> Optional.of(WARNING);
            case "danger" -> Optional.of(DANGER);
            default -> Optional.empty();
        };
    }
}
