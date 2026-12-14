package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Modo de confirmacao e aplicacao do overlay em {@code x-ui.inlineOverlay.applyMode}.
 *
 * @since 8.0.0
 */
public enum DateRangeOverlayApplyMode {
    /** Sentinela padrao: nao emite {@code applyMode}. */
    UNSPECIFIED(""),
    /** Resolucao automatica pelo componente ({@code "auto"}). */
    AUTO("auto"),
    /** Exige acionamento explicito de confirmacao ({@code "explicit"}). */
    EXPLICIT("explicit"),
    /** Aplica imediatamente ao selecionar o intervalo ({@code "immediate"}). */
    IMMEDIATE("immediate"),
    /** Aplica ao concluir/fechar o overlay ({@code "onDone"}). */
    ON_DONE("onDone"),
    /** Exige confirmacao dedicada ({@code "confirm"}). */
    CONFIRM("confirm");

    private final String wireValue;

    DateRangeOverlayApplyMode(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Token serializado em {@code x-ui.inlineOverlay.applyMode}, ou string vazia quando {@link #UNSPECIFIED}.
     *
     * @return valor wire do modo de aplicacao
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
     * Resolve uma string declarada em metadados para a constante explicita correspondente.
     *
     * @param raw valor textual bruto
     * @return constante correspondente, ou {@link Optional#empty()} se nulo, vazio ou invalido
     */
    public static Optional<DateRangeOverlayApplyMode> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "auto" -> Optional.of(AUTO);
            case "explicit" -> Optional.of(EXPLICIT);
            case "immediate" -> Optional.of(IMMEDIATE);
            case "ondone" -> Optional.of(ON_DONE);
            case "confirm" -> Optional.of(CONFIRM);
            default -> Optional.empty();
        };
    }
}
