package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Opt-in explicito para publicar uma faixa de KPIs de listagem em {@code x-ui.kpiBand}
 * (apenas em {@code schemaType=response}).
 *
 * <p>Suporta agregacoes {@link KpiAggregation#COUNT} e {@link KpiAggregation#SUM} e
 * vinculacao declarativa com {@code keyFilterField} do {@code FilterDTO}. Quando ausente,
 * {@code x-ui.kpiBand} nao e emitido.</p>
 *
 * @since 8.0.0
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface UiKpiBand {

    /**
     * Titulo opcional da faixa de KPIs.
     */
    String title() default "";

    /**
     * Itens/cards da faixa de KPIs.
     */
    UiKpiBandItem[] items();
}
