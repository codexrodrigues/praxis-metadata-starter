package org.praxisplatform.uischema.annotation;

/**
 * Operacoes analiticas canonicas atualmente suportadas sobre {@code praxis.stats}.
 */
public enum AnalyticsOperation {
    GROUP_BY("group-by"),
    TIMESERIES("timeseries"),
    DISTRIBUTION("distribution"),
    COMPARISON("comparison"),
    INFERENCE("inference"),
    ANOMALIES("anomalies"),
    SIMULATION("simulation"),
    COUNTERFACTUAL("counterfactual"),
    HIERARCHY("hierarchy"),
    FLOW("flow");

    private final String wireValue;

    AnalyticsOperation(String wireValue) {
        this.wireValue = wireValue;
    }

    public String wireValue() {
        return wireValue;
    }
}
