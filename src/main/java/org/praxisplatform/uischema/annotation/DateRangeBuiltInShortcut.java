package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Identificadores nativos de atalhos temporais reconhecidos pelo runtime Angular para
 * {@code x-ui.shortcuts} em controles {@code dateRange} e {@code inlineDateRange}.
 *
 * @since 8.0.0
 */
public enum DateRangeBuiltInShortcut {
    /** Dia corrente ({@code "today"}). */
    TODAY("today"),
    /** Dia anterior ({@code "yesterday"}). */
    YESTERDAY("yesterday"),
    /** Semana corrente ({@code "thisWeek"}). */
    THIS_WEEK("thisWeek"),
    /** Semana anterior ({@code "lastWeek"}). */
    LAST_WEEK("lastWeek"),
    /** Mes corrente ({@code "thisMonth"}). */
    THIS_MONTH("thisMonth"),
    /** Mes anterior ({@code "lastMonth"}). */
    LAST_MONTH("lastMonth"),
    /** Ano corrente ({@code "thisYear"}). */
    THIS_YEAR("thisYear"),
    /** Ano anterior ({@code "lastYear"}). */
    LAST_YEAR("lastYear");

    private final String wireValue;

    DateRangeBuiltInShortcut(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Token serializado em {@code x-ui.shortcuts}.
     *
     * @return identificador wire do atalho nativo
     */
    public String wireValue() {
        return wireValue;
    }

    /**
     * Resolve uma string declarada em metadados para a constante correspondente.
     *
     * @param raw valor textual bruto
     * @return constante correspondente, ou {@link Optional#empty()} se nulo, vazio ou invalido
     */
    public static Optional<DateRangeBuiltInShortcut> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "today" -> Optional.of(TODAY);
            case "yesterday" -> Optional.of(YESTERDAY);
            case "thisweek" -> Optional.of(THIS_WEEK);
            case "lastweek" -> Optional.of(LAST_WEEK);
            case "thismonth" -> Optional.of(THIS_MONTH);
            case "lastmonth" -> Optional.of(LAST_MONTH);
            case "thisyear" -> Optional.of(THIS_YEAR);
            case "lastyear" -> Optional.of(LAST_YEAR);
            default -> Optional.empty();
        };
    }
}
