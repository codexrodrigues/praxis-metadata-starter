package org.praxisplatform.uischema.stats;

/**
 * Configuracao estruturada dos modos de suporte estatistico e analitico de um recurso.
 *
 * <p>
 * Consolida os oito modos antes passados posicionalmente em {@code CapabilityService} e
 * {@link StatsCapability}, preservando os defaults historicos da plataforma quando algum
 * componente for omitido ou {@code null}:
 * </p>
 * <ul>
 *   <li>{@code groupBy}, {@code timeSeries}, {@code distribution} e {@code comparison}: {@link StatsSupportMode#AUTO};</li>
 *   <li>{@code inference}, {@code anomaly}, {@code simulation} e {@code counterfactual}: {@link StatsSupportMode#DISABLED}.</li>
 * </ul>
 *
 * @param groupBy suporte a agregacoes {@code /stats/group-by}
 * @param timeSeries suporte a series temporais {@code /stats/timeseries}
 * @param distribution suporte a distribuicoes/histogramas {@code /stats/distribution}
 * @param comparison suporte a comparativos cruzados
 * @param inference suporte a inferencia estatistica {@code /stats/inference}
 * @param anomaly suporte a deteccao de anomalias {@code /stats/anomalies}
 * @param simulation suporte a simulacoes estocasticas {@code /stats/simulation}
 * @param counterfactual suporte a busca contrafactual {@code /stats/counterfactual}
 */
public record StatsSupportConfig(
        StatsSupportMode groupBy,
        StatsSupportMode timeSeries,
        StatsSupportMode distribution,
        StatsSupportMode comparison,
        StatsSupportMode inference,
        StatsSupportMode anomaly,
        StatsSupportMode simulation,
        StatsSupportMode counterfactual
) {

    public StatsSupportConfig {
        groupBy = groupBy == null ? StatsSupportMode.AUTO : groupBy;
        timeSeries = timeSeries == null ? StatsSupportMode.AUTO : timeSeries;
        distribution = distribution == null ? StatsSupportMode.AUTO : distribution;
        comparison = comparison == null ? StatsSupportMode.AUTO : comparison;
        inference = inference == null ? StatsSupportMode.DISABLED : inference;
        anomaly = anomaly == null ? StatsSupportMode.DISABLED : anomaly;
        simulation = simulation == null ? StatsSupportMode.DISABLED : simulation;
        counterfactual = counterfactual == null ? StatsSupportMode.DISABLED : counterfactual;
    }

    /**
     * Retorna a configuracao padrao da plataforma ({@code AUTO} para eixos descritivos e
     * {@code DISABLED} para endpoints opt-in de inteligencia estatistica).
     */
    public static StatsSupportConfig defaults() {
        return new StatsSupportConfig(
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO,
                StatsSupportMode.AUTO,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED
        );
    }

    /**
     * Retorna uma configuracao com todos os eixos estatisticos e analiticos desabilitados.
     */
    public static StatsSupportConfig disabled() {
        return new StatsSupportConfig(
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED
        );
    }

    /**
     * Cria um builder inicializado com {@link #defaults()}.
     */
    public static Builder builder() {
        return new Builder(defaults());
    }

    /**
     * Cria um builder inicializado a partir desta instancia.
     */
    public Builder toBuilder() {
        return new Builder(this);
    }

    /**
     * Builder fluente para {@link StatsSupportConfig}.
     */
    public static final class Builder {

        private StatsSupportMode groupBy;
        private StatsSupportMode timeSeries;
        private StatsSupportMode distribution;
        private StatsSupportMode comparison;
        private StatsSupportMode inference;
        private StatsSupportMode anomaly;
        private StatsSupportMode simulation;
        private StatsSupportMode counterfactual;

        private Builder(StatsSupportConfig source) {
            StatsSupportConfig normalized = source == null ? defaults() : source;
            this.groupBy = normalized.groupBy();
            this.timeSeries = normalized.timeSeries();
            this.distribution = normalized.distribution();
            this.comparison = normalized.comparison();
            this.inference = normalized.inference();
            this.anomaly = normalized.anomaly();
            this.simulation = normalized.simulation();
            this.counterfactual = normalized.counterfactual();
        }

        public Builder groupBy(StatsSupportMode groupBy) {
            this.groupBy = groupBy;
            return this;
        }

        public Builder timeSeries(StatsSupportMode timeSeries) {
            this.timeSeries = timeSeries;
            return this;
        }

        public Builder distribution(StatsSupportMode distribution) {
            this.distribution = distribution;
            return this;
        }

        public Builder comparison(StatsSupportMode comparison) {
            this.comparison = comparison;
            return this;
        }

        public Builder inference(StatsSupportMode inference) {
            this.inference = inference;
            return this;
        }

        public Builder anomaly(StatsSupportMode anomaly) {
            this.anomaly = anomaly;
            return this;
        }

        public Builder simulation(StatsSupportMode simulation) {
            this.simulation = simulation;
            return this;
        }

        public Builder counterfactual(StatsSupportMode counterfactual) {
            this.counterfactual = counterfactual;
            return this;
        }

        public StatsSupportConfig build() {
            return new StatsSupportConfig(
                    groupBy,
                    timeSeries,
                    distribution,
                    comparison,
                    inference,
                    anomaly,
                    simulation,
                    counterfactual
            );
        }
    }
}
