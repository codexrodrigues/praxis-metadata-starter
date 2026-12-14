package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Posicionamento logico de atalhos rapidos em {@code x-ui.inlineQuickPresets.position}.
 *
 * @since 8.0.0
 */
public enum DateRangePresetsPosition {
    /** Sentinela padrao: nao emite {@code position}. */
    UNSPECIFIED(""),
    /** Resolucao automatica com fallback responsivo ({@code "auto"}). */
    AUTO("auto"),
    /** Rodape do popover ou calendario ({@code "footer"}). */
    FOOTER("footer"),
    /** Inicio logico respeitando direcao RTL ({@code "start"}). */
    START("start"),
    /** Fim logico respeitando direcao RTL ({@code "end"}). */
    END("end");

    private final String wireValue;

    DateRangePresetsPosition(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Token serializado em {@code x-ui.inlineQuickPresets.position}, ou string vazia quando {@link #UNSPECIFIED}.
     *
     * @return valor wire da posicao
     */
    public String wireValue() {
        return wireValue;
    }

    /**
     * Indica se a posicao foi declarada explicitamente (diferente de {@link #UNSPECIFIED}).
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
    public static Optional<DateRangePresetsPosition> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "auto" -> Optional.of(AUTO);
            case "footer" -> Optional.of(FOOTER);
            case "start" -> Optional.of(START);
            case "end" -> Optional.of(END);
            default -> Optional.empty();
        };
    }
}
