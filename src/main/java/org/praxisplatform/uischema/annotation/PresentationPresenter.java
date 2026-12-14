package org.praxisplatform.uischema.annotation;

import java.util.Locale;
import java.util.Optional;

/**
 * Estrategia semantica de renderizacao em superficies somente leitura, tabelas e listas
 * ({@code x-ui.presentation.presenter}).
 *
 * @since 8.0.0
 */
public enum PresentationPresenter {
    /** Sentinela padrao: nao emite {@code x-ui.presentation.presenter}. */
    AUTO(""),
    /** Texto simples com suporte a prefixo/sufixo/tooltip ({@code "text"}). */
    TEXT("text"),
    /** Selo semantico compacto ({@code "badge"}). */
    BADGE("badge"),
    /** Chip de rotulo ou categoria ({@code "chip"}). */
    CHIP("chip"),
    /** Indicador de estado operacional ({@code "status"}). */
    STATUS("status"),
    /** Valor acompanhado de icone Material ({@code "iconValue"}). */
    ICON_VALUE("iconValue"),
    /** Barra/indicador de progresso ({@code "progress"}). */
    PROGRESS("progress"),
    /** Avaliacao em estrelas/escala ({@code "rating"}). */
    RATING("rating"),
    /** Micro-visualizacao in-cell declarada via {@link MicroVisualization} ({@code "microVisualization"}). */
    MICRO_VISUALIZATION("microVisualization");

    private final String wireValue;

    PresentationPresenter(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Token serializado em {@code x-ui.presentation.presenter}, ou string vazia quando {@link #AUTO}.
     *
     * @return valor wire do presenter
     */
    public String wireValue() {
        return wireValue;
    }

    /**
     * Indica se o presenter foi declarado explicitamente (diferente de {@link #AUTO}).
     *
     * @return {@code true} quando explicito
     */
    public boolean isExplicit() {
        return this != AUTO;
    }

    /**
     * Resolve uma string declarada em metadados para a respectiva constante explicita.
     *
     * @param raw valor textual bruto
     * @return constante correspondente, ou {@link Optional#empty()} se nulo, vazio ou invalido
     */
    public static Optional<PresentationPresenter> fromWireValue(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return switch (normalized) {
            case "text" -> Optional.of(TEXT);
            case "badge" -> Optional.of(BADGE);
            case "chip" -> Optional.of(CHIP);
            case "status" -> Optional.of(STATUS);
            case "iconvalue" -> Optional.of(ICON_VALUE);
            case "progress" -> Optional.of(PROGRESS);
            case "rating" -> Optional.of(RATING);
            case "microvisualization" -> Optional.of(MICRO_VISUALIZATION);
            default -> Optional.empty();
        };
    }
}
