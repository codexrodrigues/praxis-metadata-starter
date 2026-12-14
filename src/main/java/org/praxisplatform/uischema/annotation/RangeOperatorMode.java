package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Modos de operador suportados por seletores inline de faixa monetaria
 * ({@code x-ui.operatorModes}, {@code x-ui.defaultOperatorMode} e {@code x-ui.quickPresets[].mode}).
 *
 * @since 8.0.0
 */
public enum RangeOperatorMode {
    /** Sentinela padrao: nao especificado explicitamente. */
    UNSPECIFIED(""),
    /** Faixa entre limite inferior e superior ({@code "between"}). */
    BETWEEN("between"),
    /** Maior ou igual ao limite inferior ({@code "gte"}). */
    GTE("gte"),
    /** Menor ou igual ao limite superior ({@code "lte"}). */
    LTE("lte"),
    /** Igual a um valor exato ({@code "eq"}). */
    EQ("eq");

    private final String wireValue;

    RangeOperatorMode(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Token serializado em {@code x-ui}, ou string vazia quando {@link #UNSPECIFIED}.
     *
     * @return token wire do operador
     */
    public String wireValue() {
        return wireValue;
    }

    /**
     * Indica se o modo foi declarado explicitamente (diferente de {@link #UNSPECIFIED}).
     *
     * @return {@code true} quando explicito
     */
    public boolean isExplicit() {
        return this != UNSPECIFIED;
    }

    /**
     * Resolve um token wire ({@code "between"}, {@code "gte"}, {@code "lte"} ou {@code "eq"})
     * para a respectiva constante explicita.
     *
     * @param raw valor textual bruto
     * @return constante correspondente, ou {@link Optional#empty()} se nulo, vazio ou invalido
     */
    public static Optional<RangeOperatorMode> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "between" -> Optional.of(BETWEEN);
            case "gte" -> Optional.of(GTE);
            case "lte" -> Optional.of(LTE);
            case "eq" -> Optional.of(EQ);
            default -> Optional.empty();
        };
    }
}
