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

    /** Valor numerico limite em formato decimal textual (ex.: {@code "90.0"}). */
    String value();

    /** Tom semantico sugerido (ex.: {@code "success"}, {@code "warning"}, {@code "danger"}, {@code "neutral"}). */
    String tone() default "";

    /** Rotulo humano curto da faixa de limiar. */
    String label() default "";

    /** Operador comparativo opcional (ex.: {@code ">="}, {@code "<="}, {@code ">"}, {@code "<"}). */
    String operator() default "";
}
