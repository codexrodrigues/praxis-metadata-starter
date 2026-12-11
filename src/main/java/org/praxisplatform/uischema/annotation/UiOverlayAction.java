package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Configuracao declarativa de uma acao ({@code apply}, {@code cancel} ou {@code clear})
 * no overlay de filtros inline ({@code x-ui.inlineOverlay.actions.*}).
 *
 * @since 8.0.0
 */
@Documented
@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiOverlayAction {

    /** Rotulo visivel do botao (omitido quando em branco). */
    String label() default "";

    /** Rotulo acessivel ({@code aria-label}) alternativo (omitido quando em branco). */
    String ariaLabel() default "";

    /** Ligadura Material Icons em {@code snake_case} minusculo (omitida quando em branco). */
    String icon() default "";

    /** Visibilidade explicita da acao; {@link UiBoolean#AUTO} preserva o padrao do componente. */
    UiBoolean visible() default UiBoolean.AUTO;

    /** Aparencia visual da acao. */
    OverlayActionAppearance appearance() default OverlayActionAppearance.UNSPECIFIED;

    /** Papel semantico de cor da acao. */
    OverlayActionColorRole colorRole() default OverlayActionColorRole.UNSPECIFIED;
}
