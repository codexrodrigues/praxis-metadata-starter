package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Posicao do simbolo monetario em controles de moeda e faixas monetarias
 * ({@code x-ui.currencyPosition}).
 *
 * @since 8.0.0
 */
public enum CurrencyPosition {
    /** Sentinela padrao: nao emite {@code x-ui.currencyPosition}, preservando o padrao da UI. */
    AUTO(""),
    /** Exibe o simbolo monetario antes do valor numerico ({@code "before"}). */
    BEFORE("before"),
    /** Exibe o simbolo monetario apos o valor numerico ({@code "after"}). */
    AFTER("after");

    private final String wireValue;

    CurrencyPosition(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Valor serializado em {@code x-ui.currencyPosition}, ou string vazia quando {@link #AUTO}.
     *
     * @return valor wire ({@code "before"}, {@code "after"} ou {@code ""})
     */
    public String wireValue() {
        return wireValue;
    }

    /**
     * Indica se houve escolha explicita diferente de {@link #AUTO}.
     *
     * @return {@code true} quando explicito
     */
    public boolean isExplicit() {
        return this != AUTO;
    }

    /**
     * Resolve uma string declarada em metadados ({@code "before"} ou {@code "after"})
     * para a respectiva constante explicita.
     *
     * @param raw valor textual bruto
     * @return constante correspondente, ou {@link Optional#empty()} se nulo, vazio ou invalido
     */
    public static Optional<CurrencyPosition> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "before" -> Optional.of(BEFORE);
            case "after" -> Optional.of(AFTER);
            default -> Optional.empty();
        };
    }
}
