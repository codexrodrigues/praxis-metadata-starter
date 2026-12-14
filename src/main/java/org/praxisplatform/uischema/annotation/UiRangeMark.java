package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Define um marco visual declarativo ao longo da trilha de um slider de faixa
 * ({@link UiRange#marks()}), serializado em {@code x-ui.marks[]}.
 *
 * @since 8.0.0
 */
@Documented
@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiRangeMark {

    /** Valor numerico exato do marco representado como string decimal. */
    String value();

    /** Rotulo opcional exibido junto ao marco. */
    String label() default "";

    /** Tom semantico opcional do marco ({@code neutral}, {@code info}, {@code success}, {@code warning}, {@code danger}). */
    RangeSemanticTone tone() default RangeSemanticTone.UNSPECIFIED;

    /** Indica marco desabilitado para selecao; emitido apenas quando {@code true}. */
    boolean disabled() default false;
}
