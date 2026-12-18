package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara metadados neutros de visualizacao em raias temporais paralelas (Gantt / timeline lanes)
 * para um DTO de recurso, publicados em {@code x-ui.timelineLanes} no schema de resposta.
 *
 * <p>
 * Os nomes de atributos preservam paridade 1:1 com {@code PraxisSchemaTimelineLanesMetadata}
 * consumido por {@code @praxisui/core} e {@code <praxis-timeline-lanes>}.
 * </p>
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ResourceTimelineLanes {

    String title() default "";

    String subtitle() default "";

    String laneKeyField() default "";

    String laneLabelField() default "";

    String groupField() default "";

    String titleField() default "";

    String subtitleField() default "";

    String startDateField() default "";

    String endDateField() default "";

    String kindField() default "";

    String statusField() default "";

    String categoryField() default "";

    String toneField() default "";

    String iconField() default "";

    String badgeField() default "";

    String referenceDateField() default "";

    /**
     * Politica para intervalos sem data fim: {@code "project-to-reference"}, {@code "cap-at-today"}
     * ou {@code "open-cap"}.
     */
    String openEndedPolicy() default "";

    String mutuallyExclusiveGroupField() default "";
}
