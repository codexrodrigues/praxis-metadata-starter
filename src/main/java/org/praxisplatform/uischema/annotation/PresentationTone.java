package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Tom semantico canonico para {@code x-ui.presentation.tone}, {@code toneTrue} e {@code toneFalse},
 * cobrindo os 11 tokens aceitos por {@code x-ui-field.schema.json} e pelo {@code CustomOpenApiResolver}.
 *
 * @since 8.0.0
 */
public enum PresentationTone {
    /** Sentinela padrao: nao emite {@code tone}. */
    UNSPECIFIED(""),
    /** Tom neutro padrao ({@code "neutral"}). */
    NEUTRAL("neutral"),
    /** Tom atenuado de baixa enfase ({@code "muted"}). */
    MUTED("muted"),
    /** Tom primario da marca ({@code "primary"}). */
    PRIMARY("primary"),
    /** Tom secundario de apoio ({@code "secondary"}). */
    SECONDARY("secondary"),
    /** Tom informativo ({@code "info"}). */
    INFO("info"),
    /** Tom de sucesso ({@code "success"}). */
    SUCCESS("success"),
    /** Tom de alerta ({@code "warning"}). */
    WARNING("warning"),
    /** Tom de erro ou risco ({@code "danger"}). */
    DANGER("danger"),
    /** Tom critico de alta severidade ({@code "critical"}). */
    CRITICAL("critical"),
    /** Tom positivo de variacao favoravel ({@code "positive"}). */
    POSITIVE("positive"),
    /** Tom negativo de variacao desfavoravel ({@code "negative"}). */
    NEGATIVE("negative");

    private final String wireValue;

    PresentationTone(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Token serializado em {@code x-ui.presentation}, ou string vazia quando {@link #UNSPECIFIED}.
     *
     * @return valor wire do tom semantico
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
     * Resolve uma string declarada em metadados para a respectiva constante explicita.
     *
     * @param raw valor textual bruto
     * @return constante correspondente, ou {@link Optional#empty()} se nulo, vazio ou invalido
     */
    public static Optional<PresentationTone> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "neutral" -> Optional.of(NEUTRAL);
            case "muted" -> Optional.of(MUTED);
            case "primary" -> Optional.of(PRIMARY);
            case "secondary" -> Optional.of(SECONDARY);
            case "info" -> Optional.of(INFO);
            case "success" -> Optional.of(SUCCESS);
            case "warning" -> Optional.of(WARNING);
            case "danger" -> Optional.of(DANGER);
            case "critical" -> Optional.of(CRITICAL);
            case "positive" -> Optional.of(POSITIVE);
            case "negative" -> Optional.of(NEGATIVE);
            default -> Optional.empty();
        };
    }
}
