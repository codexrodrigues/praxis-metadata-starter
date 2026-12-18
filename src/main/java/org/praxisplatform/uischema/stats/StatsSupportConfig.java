package org.praxisplatform.uischema.stats;

import java.util.Objects;

/**
 * Configuracao estruturada dos modos de suporte estatistico e analitico de um recurso.
 *
 * <p>
 * Consolida os oito modos antes passados posicionalmente em {@code CapabilityService} e
 * {@link StatsCapability}, preservando os defaults historicos da plataforma quando o construtor
 * canonicamente recebe {@code null} em algum componente:
 * </p>
 * <ul>
 *   <li>{@code groupBy}, {@code timeSeries}, {@code distribution} e {@code comparison}: {@link StatsSupportMode#AUTO};</li>
 *   <li>{@code inference}, {@code anomaly}, {@code simulation} e {@code counterfactual}: {@link StatsSupportMode#DISABLED}.</li>
 * </ul>
 *
 * <p>
 * O eixo {@code comparison} governa a publicacao da operacao comparativa em
 * {@code CapabilityService} (e exige que {@code groupBy} e {@code timeSeries} tambem possuam
 * campos elegiveis em runtime, incluindo ao menos um campo temporal de periodo nao intervalar).
 * Em {@link org.praxisplatform.uischema.service.base.BaseResourceQueryService#getStatsSupportConfig()},
 * esta configuracao exerce precedencia canonica sobre os getters legados por eixo; retornos
 * {@code null} em camadas de servico/controller ou em getters individuais legados falham
 * fechados para {@link StatsSupportMode#DISABLED} / {@link #disabled()}. A propriedade global
 * {@code praxis.stats.default-mode} ({@link StatsProperties#defaultMode()}) controla apenas o
 * default de {@link StatsProperties} quando nao configurado no ambiente, enquanto
 * {@code praxis.stats.enabled=false} desliga todos os endpoints {@code /stats/*}
 * independentemente desta configuracao por recurso.
 * </p>
 *
 * @param groupBy suporte a agregacoes {@code /stats/group-by}
 * @param timeSeries suporte a series temporais {@code /stats/timeseries}
 * @param distribution suporte a distribuicoes/histogramas {@code /stats/distribution}
 * @param comparison suporte a comparativos cruzados {@code /stats/comparison} e publicacao em {@code CapabilityService}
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
        StatsSupportMode counterfactual,
        StatsSupportMode hierarchy,
        StatsSupportMode flow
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
        hierarchy = hierarchy == null ? StatsSupportMode.DISABLED : hierarchy;
        flow = flow == null ? StatsSupportMode.DISABLED : flow;
    }

    /**
     * Construtor retrocompativel de 8 eixos (preserva {@code hierarchy=DISABLED} e {@code flow=DISABLED}).
     */
    public StatsSupportConfig(
            StatsSupportMode groupBy,
            StatsSupportMode timeSeries,
            StatsSupportMode distribution,
            StatsSupportMode comparison,
            StatsSupportMode inference,
            StatsSupportMode anomaly,
            StatsSupportMode simulation,
            StatsSupportMode counterfactual
    ) {
        this(
                groupBy,
                timeSeries,
                distribution,
                comparison,
                inference,
                anomaly,
                simulation,
                counterfactual,
                StatsSupportMode.DISABLED,
                StatsSupportMode.DISABLED
        );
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
     * Cria um builder inicializado com {@link #disabled()} para opt-in explicito eixo a eixo.
     */
    public static Builder disabledBuilder() {
        return new Builder(disabled());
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
        private StatsSupportMode hierarchy;
        private StatsSupportMode flow;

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
            this.hierarchy = normalized.hierarchy();
            this.flow = normalized.flow();
        }

        public Builder groupBy(StatsSupportMode groupBy) {
            this.groupBy = Objects.requireNonNull(groupBy, "groupBy must not be null");
            return this;
        }

        public Builder timeSeries(StatsSupportMode timeSeries) {
            this.timeSeries = Objects.requireNonNull(timeSeries, "timeSeries must not be null");
            return this;
        }

        public Builder distribution(StatsSupportMode distribution) {
            this.distribution = Objects.requireNonNull(distribution, "distribution must not be null");
            return this;
        }

        public Builder comparison(StatsSupportMode comparison) {
            this.comparison = Objects.requireNonNull(comparison, "comparison must not be null");
            return this;
        }

        public Builder inference(StatsSupportMode inference) {
            this.inference = Objects.requireNonNull(inference, "inference must not be null");
            return this;
        }

        public Builder anomaly(StatsSupportMode anomaly) {
            this.anomaly = Objects.requireNonNull(anomaly, "anomaly must not be null");
            return this;
        }

        public Builder simulation(StatsSupportMode simulation) {
            this.simulation = Objects.requireNonNull(simulation, "simulation must not be null");
            return this;
        }

        public Builder counterfactual(StatsSupportMode counterfactual) {
            this.counterfactual = Objects.requireNonNull(counterfactual, "counterfactual must not be null");
            return this;
        }

        public Builder hierarchy(StatsSupportMode hierarchy) {
            this.hierarchy = Objects.requireNonNull(hierarchy, "hierarchy must not be null");
            return this;
        }

        public Builder flow(StatsSupportMode flow) {
            this.flow = Objects.requireNonNull(flow, "flow must not be null");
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
                    counterfactual,
                    hierarchy,
                    flow
            );
        }
    }
}
