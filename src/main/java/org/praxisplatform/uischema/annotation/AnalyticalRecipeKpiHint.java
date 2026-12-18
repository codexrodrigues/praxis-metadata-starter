package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Dica declarativa de apresentacao KPI em {@link VerifiedAnalyticalRecipe#kpiHint()}, espelhando
 * integralmente {@code VerifiedAnalyticalRecipeDescriptor.KpiHint}.
 */
@Documented
@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface AnalyticalRecipeKpiHint {

    /** Polaridade do indicador (ex.: {@code "higher-is-better"}, {@code "lower-is-better"}, {@code "neutral"}). */
    String polarity() default "";

    /** Unidade no singular (ex.: {@code "servidor"}, {@code "pedido"}). */
    String unitSingular() default "";

    /** Unidade no plural (ex.: {@code "servidores"}, {@code "pedidos"}). */
    String unitPlural() default "";

    /** Derivacao sugerida (ex.: {@code "scalar"}, {@code "delta"}, {@code "ratio"}). */
    String suggestedDerivationKind() default "";

    /** Visualizacao KPI sugerida (ex.: {@code "number"}, {@code "sparkline"}, {@code "gauge"}). */
    String suggestedVisualizationKind() default "";

    /** Meta ou valor de referencia numerico em formato decimal textual (ex.: {@code "100.0"}). */
    String referenceTarget() default "";

    /** Faixas de limiar sugeridas para o indicador. */
    AnalyticalRecipeKpiThreshold[] suggestedThresholds() default {};
}
