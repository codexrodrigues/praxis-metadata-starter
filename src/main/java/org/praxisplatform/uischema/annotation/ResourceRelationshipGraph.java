package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara metadados neutros de grafo de relacionamentos para um DTO de recurso, publicados em
 * {@code x-ui.relationshipGraph} no schema de resposta.
 *
 * <p>
 * Os nomes de atributos preservam paridade 1:1 com {@code PraxisSchemaRelationshipGraphMetadata}
 * consumido por {@code @praxisui/core} e {@code <praxis-relationship-graph>}.
 * </p>
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ResourceRelationshipGraph {

    String title() default "";

    String nodesPath() default "";

    String edgesPath() default "";

    String groupsPath() default "";

    String sourcesPath() default "";

    String nodeIdField() default "";

    String nodeTypeField() default "";

    String nodeLabelField() default "";

    String nodeSubtitleField() default "";

    String nodeStatusField() default "";

    String nodeGroupIdField() default "";

    String edgeIdField() default "";

    String edgeSourceField() default "";

    String edgeTargetField() default "";

    String edgeRelationField() default "";

    String edgeLabelField() default "";

    String edgeEvidenceField() default "";

    String edgeTimestampField() default "";

    String edgeConfidenceField() default "";

    String edgeSourceRefsField() default "";

    /**
     * Algoritmo de layout padrao: {@code "layered-dag"}, {@code "ego-radial"} ou {@code "force-spring"}.
     */
    String defaultAlgorithm() default "";

    /**
     * Orientacao padrao do grafo: {@code "LR"} ou {@code "TB"}.
     */
    String defaultOrientation() default "";

    String anchorNodeId() default "";
}
