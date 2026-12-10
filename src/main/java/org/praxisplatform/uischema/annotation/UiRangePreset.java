package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Define um atalho rapido tipado para {@link UiRange#presets()}, serializado em
 * {@code x-ui.quickPresets[]} usando os campos canonicos {@code min}, {@code max},
 * {@code value} e {@code mode}.
 *
 * @since 8.0.0
 */
@Documented
@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiRangePreset {

    /** Identificador opcional estavel do atalho (omitido quando em branco). */
    String id() default "";

    /** Rotulo curto exibido no chip de atalho rapido. */
    String label();

    /** Ligadura Material Icons em {@code snake_case} minusculo (omitida quando em branco). */
    String icon() default "";

    /** Limite inferior decimal representado como string exata (ex.: {@code "5000"}). */
    String min() default "";

    /** Limite superior decimal representado como string exata (ex.: {@code "15000"}). */
    String max() default "";

    /** Valor exato para modo {@link RangeOperatorMode#EQ}; mutuo exclusivo com {@link #min()} e {@link #max()}. */
    String value() default "";

    /** Operador explicito do atalho; quando {@link RangeOperatorMode#UNSPECIFIED}, e inferido pelos limites. */
    RangeOperatorMode mode() default RangeOperatorMode.UNSPECIFIED;
}
