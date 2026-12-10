package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Define uma banda semantica de referencia ao longo da trilha de um slider de faixa
 * ({@link UiRange#semanticBands()}), serializada em {@code x-ui.semanticBands[]}.
 *
 * @since 8.0.0
 */
@Documented
@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiRangeBand {

    /** Limite inicial inclusivo da banda representado como string decimal. */
    String start();

    /** Limite final inclusivo da banda representado como string decimal. */
    String end();

    /** Rotulo opcional da banda semantica. */
    String label() default "";

    /** Tom semantico opcional da banda ({@code neutral}, {@code info}, {@code success}, {@code warning}, {@code danger}). */
    RangeSemanticTone tone() default RangeSemanticTone.UNSPECIFIED;

    /** Cor CSS ou token explicito opcional quando necessario alem do tom semantico. */
    String color() default "";
}
