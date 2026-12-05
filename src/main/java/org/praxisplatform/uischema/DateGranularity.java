package org.praxisplatform.uischema;

import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;
import java.util.Optional;

/**
 * Granularidade inicial de selecao para controles temporais ({@code date}, {@code dateRange},
 * {@code inlineDate}, {@code inlineDateRange}) publicados em {@code x-ui.defaultGranularity}.
 *
 * <p>
 * Quando diferente de {@link #AUTO}, orienta a UI a abrir o seletor diretamente na escala mensal
 * ou anual preservando payloads ISO de data ({@code YYYY-MM-DD}).
 * </p>
 *
 * @since 8.0.0
 */
public enum DateGranularity {
    /** Sentinela padrao: nao emite {@code x-ui.defaultGranularity}, preservando o comportamento padrao do controle. */
    AUTO(""),
    /** Abre e seleciona na granularidade diaria. */
    DAY("day"),
    /** Abre diretamente no seletor de mes/ano ({@code MM/yyyy}). */
    MONTH("month"),
    /** Abre diretamente no seletor anual ({@code yyyy}). */
    YEAR("year");

    private final String value;

    DateGranularity(String value) {
        this.value = value;
    }

    /**
     * Valor de contrato serializado em {@code x-ui.defaultGranularity}.
     *
     * @return valor wire ({@code "day"}, {@code "month"}, {@code "year"} ou string vazia para {@link #AUTO})
     */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * Indica se a granularidade foi declarada explicitamente (diferente de {@link #AUTO}).
     *
     * @return {@code true} quando diferente de {@link #AUTO}
     */
    public boolean isExplicit() {
        return this != AUTO;
    }

    /**
     * Resolve uma string declarada em metadados ({@code "day"}, {@code "month"} ou {@code "year"})
     * para a respectiva constante explicita.
     *
     * @param raw valor textual bruto
     * @return constante correspondente, ou {@link Optional#empty()} se nulo, vazio ou invalido
     */
    public static Optional<DateGranularity> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "day" -> Optional.of(DAY);
            case "month" -> Optional.of(MONTH);
            case "year" -> Optional.of(YEAR);
            default -> Optional.empty();
        };
    }
}
