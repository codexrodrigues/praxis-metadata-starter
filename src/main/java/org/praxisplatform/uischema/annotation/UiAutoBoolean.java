package org.praxisplatform.uischema.annotation;

/**
 * Booleano quadri-estado para propriedades {@code x-ui} que aceitam {@code boolean | "auto"}
 * (como {@code showAnchors} e {@code showTicks}), diferenciando omissao explicita ({@link #UNSPECIFIED})
 * da emissao literal {@code "auto"} ({@link #AUTO}).
 *
 * @since 8.0.0
 */
public enum UiAutoBoolean {
    /** Nao emite a chave no {@code x-ui}; preserva o comportamento padrao do runtime. */
    UNSPECIFIED(null),
    /** Emite a string literal {@code "auto"} no {@code x-ui}. */
    AUTO("auto"),
    /** Emite o booleano {@code true} no {@code x-ui}. */
    TRUE(Boolean.TRUE),
    /** Emite o booleano {@code false} no {@code x-ui}. */
    FALSE(Boolean.FALSE);

    private final Object wireValue;

    UiAutoBoolean(Object wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * Retorna {@code null}, {@code "auto"}, {@link Boolean#TRUE} ou {@link Boolean#FALSE}.
     *
     * @return valor wire a serializar quando explicito
     */
    public Object wireValue() {
        return wireValue;
    }

    /**
     * Indica se o valor deve ser serializado no {@code x-ui} (diferente de {@link #UNSPECIFIED}).
     *
     * @return {@code true} quando diferente de {@link #UNSPECIFIED}
     */
    public boolean isExplicit() {
        return this != UNSPECIFIED;
    }
}
