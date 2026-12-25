package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara um vinculo de filtragem entre um campo do registro pai (ou contexto de origem)
 * e um campo publico do {@code FilterDTO} de um recurso relacionado.
 *
 * <p>Permite que surfaces relacionadas ({@link UiSurface#relatedFilterBindings()}) e
 * relacoes de drawer ({@link DrawerRelation#filterBindings()}) expressem bindings compostos
 * ou com nomes distintos sem logica ad-hoc no frontend.</p>
 *
 * @since 8.0.0
 */
@Documented
@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface FilterBinding {

    /**
     * Nome do campo no registro pai ou contexto de origem (ex.: {@code "id"}, {@code "departmentId"}).
     */
    String sourceField();

    /**
     * Nome do campo publico no {@code FilterDTO} do recurso filho/destino (ex.: {@code "employeeId"}).
     */
    String targetFilterField();

    /**
     * Operador semantico opcional (ex.: {@code "eq"}, {@code "in"}). Omitido quando vazio.
     */
    String operator() default "";

    /**
     * Indica se o valor de origem e obrigatorio para disparar a consulta do recurso relacionado.
     */
    boolean required() default false;
}
