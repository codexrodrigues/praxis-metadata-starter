package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara a chave semantica canonica de dimensao de um campo de DTO ou filtro,
 * publicando {@code x-ui.semanticDimensionKey} no schema OpenAPI.
 *
 * <p>Este contrato e extensivel e ortogonal a {@link ContextScopeBinding}
 * ({@code x-ui.contextBinding}), que permanece restrito ao enum fechado
 * {@link ScopeDimension} de contexto operacional de sessao. Pode ser aplicado
 * diretamente em propriedades/accessors ou como meta-anotacao em estereotipos
 * de dominio (ex.: {@code @CostCenterDimension}).</p>
 *
 * <p>O token deve seguir o padrao canonico {@value #CANONICAL_TOKEN_PATTERN}
 * (ex.: {@code "finance.cost_center"}, {@code "calendar.competence_period"},
 * {@code "workforce.employment_regime"}).</p>
 */
@Documented
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface SemanticDimension {

    /** Padrao regex canonico aceito para {@code x-ui.semanticDimensionKey}. */
    String CANONICAL_TOKEN_PATTERN = "^[a-z][a-z0-9._:-]*$";

    /** Chave semantica canonica da dimensao (ex.: {@code "finance.cost_center"}). */
    String value();
}
