package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara configuracoes de confirmacao e acoes de overlay ({@code x-ui.inlineOverlay.*})
 * de forma ortogonal para qualquer controle inline da plataforma (ex.: {@code inlineCurrencyRange},
 * {@code inlineEntityLookup}, {@code inlineMultiSelect}, {@code inlineRangeSlider},
 * {@code inlineRating}, {@code inlineDate}, {@code inlineDateRange}, {@code inlineTimeRange}, etc.).
 *
 * <p>Suporta composicao por meta-anotacoes ({@link ElementType#ANNOTATION_TYPE}) com merge
 * atributo-a-atributo do estereotipo base para a anotacao direta, e combina de forma nao
 * destrutiva com {@link UiDateRange}.</p>
 *
 * @since 8.0.0
 */
@Documented
@Target({
        ElementType.FIELD,
        ElementType.METHOD,
        ElementType.RECORD_COMPONENT,
        ElementType.ANNOTATION_TYPE
})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiInlineOverlay {

    /** Estrategia de confirmacao do overlay inline ({@code x-ui.inlineOverlay.applyMode}). */
    DateRangeOverlayApplyMode applyMode() default DateRangeOverlayApplyMode.UNSPECIFIED;

    /** Configuracao da acao {@code apply} ({@code x-ui.inlineOverlay.actions.apply}). */
    UiOverlayAction applyAction() default @UiOverlayAction;

    /** Configuracao da acao {@code cancel} ({@code x-ui.inlineOverlay.actions.cancel}). */
    UiOverlayAction cancelAction() default @UiOverlayAction;

    /** Configuracao da acao {@code clear} ({@code x-ui.inlineOverlay.actions.clear}). */
    UiOverlayAction clearAction() default @UiOverlayAction;
}
