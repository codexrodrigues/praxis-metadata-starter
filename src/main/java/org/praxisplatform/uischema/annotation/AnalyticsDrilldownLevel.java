package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara um nivel ordenado de drill-down analitico dentro de {@link AnalyticsProjection#drilldownLevels()}.
 *
 * <p>Publicado em {@code x-ui.analytics.projections[].interactions.drilldownLevels[]}.</p>
 *
 * @since 8.0.0
 */
@Documented
@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface AnalyticsDrilldownLevel {

    /**
     * Campo/dimensao agrupada neste nivel do drill-down.
     */
    String field();

    /**
     * Campo publico no {@code FilterDTO} que recebe o valor clicado ao descer para o proximo nivel.
     */
    String keyFilterField() default "";

    /**
     * Rotulo humano opcional exibido no breadcrumb/seletor de nivel.
     */
    String label() default "";

    /**
     * Operacao {@code praxis.stats} utilizada ao consultar este nivel (padrao: {@link AnalyticsOperation#GROUP_BY}).
     */
    AnalyticsOperation operation() default AnalyticsOperation.GROUP_BY;

    /**
     * Tipo visual sugerido opcional para este nivel (ex.: {@code "bar"}, {@code "donut"}, {@code "line"}).
     */
    String chartKind() default "";
}
