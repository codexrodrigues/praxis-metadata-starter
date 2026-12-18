package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Faixa de limiar sugerida em {@link AnalyticalRecipeKpiHint#suggestedThresholds()}.
 */
@Documented
@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface AnalyticalRecipeKpiThreshold {

    /** Limite superior canonico da faixa de limiar (ex.: {@code "90.0"}), alinhado a {@code PraxisKpiThresholdBand.max}. */
    String max() default "";

    /** Limite inferior opcional da faixa de limiar (ex.: {@code "0.0"}), alinhado a {@code PraxisKpiThresholdBand.min}. */
    String min() default "";

    /** Valor numerico alternativo de ponto unico (ex.: {@code "90.0"}), mantido para cenarios com operador comparativo. */
    String value() default "";

    /** Tom semantico sugerido (ex.: {@code "success"}, {@code "warning"}, {@code "danger"}, {@code "neutral"}). */
    String tone() default "";

    /** Rotulo humano curto da faixa de limiar. */
    String label() default "";

    /** Operador comparativo opcional (ex.: {@code ">="}, {@code "<="}, {@code ">"}, {@code "<"}). */
    String operator() default "";
}
