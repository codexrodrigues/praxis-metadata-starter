package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara metadados opt-in para materializacao do drawer contextual de detalhe e relacoes
 * de um recurso em {@code x-ui.drawer} (apenas em {@code schemaType=response}).
 *
 * <p>Pode ser aplicada na classe do controller {@link ApiResource} ou no {@code ResponseDTO}.
 * Quando {@link #includeRelatedSurfaces()} estiver ativo (padrao), surfaces do mesmo controller
 * anotadas com {@link UiSurface#relatedChildResourcePath()} tambem sao projetadas
 * automaticamente em {@code x-ui.drawer.relations} sem duplicar relacoes explicitas.</p>
 *
 * @since 8.0.0
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface UiDrawer {

    /**
     * Titulo opcional exibido no cabecalho do drawer.
     */
    String title() default "";

    /**
     * Campo do {@code ResponseDTO} usado como subtitulo contextual do drawer.
     */
    String subtitleField() default "";

    /**
     * Largura sugerida opcional do drawer (ex.: {@code "md"}, {@code "lg"}, {@code "xl"} ou valor CSS).
     */
    String width() default "";

    /**
     * Controla se a secao de Quick View / resumo do registro deve ser exibida no drawer.
     */
    UiBoolean showQuickView() default UiBoolean.AUTO;

    /**
     * Quando {@code true}, projeta automaticamente metodos {@link UiSurface} com
     * {@link UiSurface#relatedChildResourcePath()} do mesmo controller em {@code x-ui.drawer.relations}.
     */
    boolean includeRelatedSurfaces() default true;

    /**
     * Relacoes explicitas exibidas no drawer contextual.
     */
    DrawerRelation[] relations() default {};
}
