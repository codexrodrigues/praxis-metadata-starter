package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara uma aba/secao relacionada exibida dentro do drawer contextual ({@link UiDrawer})
 * de um recurso, conectando o registro pai a um recurso filho canonico.
 *
 * @since 8.0.0
 */
@Documented
@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface DrawerRelation {

    /**
     * Identificador estavel opcional da relacao dentro do drawer. Quando vazio, pode ser
     * derivado do {@link #resourceKey()} ou {@link #resourcePath()}.
     */
    String id() default "";

    /**
     * Titulo exibido na aba/secao do drawer.
     */
    String title();

    /**
     * Identidade semantica ({@code resourceKey}) opcional do recurso filho.
     */
    String resourceKey() default "";

    /**
     * Caminho REST canonico do recurso filho (ex.: {@code "/api/workforce/assignments"}).
     */
    String resourcePath();

    /**
     * Campo publico no recurso filho que referencia o identificador do registro pai.
     */
    String parentField() default "";

    /**
     * Vinculos declarativos de filtragem entre campos do pai e o {@code FilterDTO} do filho.
     */
    FilterBinding[] filterBindings() default {};

    /**
     * Icone Material em {@code snake_case} opcional para a aba/secao.
     */
    String icon() default "";

    /**
     * Ordem de exibicao da relacao no drawer.
     */
    int order() default 0;

    /**
     * Indica se esta relacao deve ser tratada como principal/inicial no drawer.
     */
    boolean primary() default false;
}
