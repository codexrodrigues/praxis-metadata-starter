package org.praxisplatform.uischema.annotation;

/**
 * Operacoes de agregacao suportadas por {@link UiKpiBand} / {@link UiKpiBandItem}.
 *
 * @since 8.0.0
 */
public enum KpiAggregation {
    COUNT("COUNT"),
    SUM("SUM");

    private final String wireValue;

    KpiAggregation(String wireValue) {
        this.wireValue = wireValue;
    }

    public String wireValue() {
        return wireValue;
    }
}
