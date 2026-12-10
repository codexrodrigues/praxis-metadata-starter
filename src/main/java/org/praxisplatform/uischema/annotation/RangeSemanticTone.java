package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Tom semantico canonico para marcos ({@link UiRangeMark}) e bandas ({@link UiRangeBand})
 * em controles de faixa, aderente aos 5 tokens aceitos por {@code x-ui-field.schema.json}
 * ({@code neutral}, {@code info}, {@code success}, {@code warning}, {@code danger}).
 *
 * @since 8.0.0
 */
public enum RangeSemanticTone {
    /** Sentinela padrao: nao emite {@code tone}. */
    UNSPECIFIED(""),
    /** Tom neutro de referencia ({@code "neutral"}). */
    NEUTRAL("neutral"),
    /** Tom informativo ({@code "info"}). */
    INFO("info"),
    /** Tom positivo / dentro da meta ({@code "success"}). */
    SUCCESS("success"),
    /** Tom de alerta ({@code "warning"}). */
    WARNING("warning"),
    /** Tom critico / fora da faixa segura ({@code "danger"}). */
    DANGER("danger");

    private final String wireValue;

    RangeSemanticTone(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Token serializado em {@code x-ui.marks[].tone} e {@code x-ui.semanticBands[].tone},
     * ou string vazia quando {@link #UNSPECIFIED}.
     *
     * @return token semantico de tom
     */
    public String wireValue() {
        return wireValue;
    }

    /**
     * Indica se o tom foi declarado explicitamente (diferente de {@link #UNSPECIFIED}).
     *
     * @return {@code true} quando explicito
     */
    public boolean isExplicit() {
        return this != UNSPECIFIED;
    }

    /**
     * Resolve um token wire ({@code "neutral"}, {@code "info"}, {@code "success"},
     * {@code "warning"} ou {@code "danger"}) para a respectiva constante explicita.
     *
     * @param raw valor textual bruto
     * @return constante correspondente, ou {@link Optional#empty()} se nulo, vazio ou invalido
     */
    public static Optional<RangeSemanticTone> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "neutral" -> Optional.of(NEUTRAL);
            case "info" -> Optional.of(INFO);
            case "success" -> Optional.of(SUCCESS);
            case "warning" -> Optional.of(WARNING);
            case "danger" -> Optional.of(DANGER);
            default -> Optional.empty();
        };
    }
}
