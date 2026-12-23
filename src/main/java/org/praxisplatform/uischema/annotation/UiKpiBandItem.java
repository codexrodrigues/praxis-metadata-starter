package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara um card/indicador dentro de {@link UiKpiBand}.
 *
 * @since 8.0.0
 */
@Documented
@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiKpiBandItem {

    /**
     * Identificador estavel do card KPI.
     */
    String id();

    /**
     * Rotulo exibido no card KPI.
     */
    String label();

    /**
     * Agregacao executada para calcular o indicador ({@link KpiAggregation#COUNT} ou {@link KpiAggregation#SUM}).
     */
    KpiAggregation aggregation() default KpiAggregation.COUNT;

    /**
     * Campo numerico/agregavel alvo. Obrigatorio quando {@link #aggregation()} for {@link KpiAggregation#SUM}.
     */
    String field() default "";

    /**
     * Campo publico no {@code FilterDTO} vinculado ao indicador para filtragem interativa/recorte.
     */
    String keyFilterField() default "";

    /**
     * Valor de filtro opcional aplicado ao recorte do card (ex.: {@code "ACTIVE"}).
     */
    String filterValue() default "";

    /**
     * Icone Material em {@code snake_case} opcional.
     */
    String icon() default "";

    /**
     * Tom semantico opcional (ex.: {@code "primary"}, {@code "success"}, {@code "warning"}, {@code "danger"}).
     */
    String tone() default "";

    /**
     * Dica de formatacao opcional (ex.: {@code "currency"}, {@code "integer"}, {@code "number"}).
     */
    String format() default "";

    /**
     * Ordem de exibicao do card na faixa KPI.
     */
    int order() default 0;
}
