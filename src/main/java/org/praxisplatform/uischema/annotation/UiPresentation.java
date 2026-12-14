package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara metadados tipados de apresentacao visual para superficies somente leitura,
 * celulas de tabela, listas e Quick View ({@code x-ui.presentation.*}), substituindo entradas
 * nao tipadas em {@code @UISchema(extraProperties = @ExtensionProperty(name = "presentation.*", ...))}.
 *
 * <p>Suporta composicao por meta-anotacoes ({@link ElementType#ANNOTATION_TYPE}) e faz merge
 * nao-destrutivo com {@code x-ui.presentation} quando combinado a {@link MicroVisualization}
 * ou {@code presentation.interactions.quickView}.</p>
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
public @interface UiPresentation {

    /** Estrategia semantica de apresentacao ({@code x-ui.presentation.presenter}). */
    PresentationPresenter presenter() default PresentationPresenter.AUTO;

    /** Densidade visual/enfase ({@code x-ui.presentation.appearance}). */
    PresentationAppearance appearance() default PresentationAppearance.AUTO;

    /** Tom semantico ({@code x-ui.presentation.tone}). */
    PresentationTone tone() default PresentationTone.UNSPECIFIED;

    /** Ligadura Material Icons em {@code snake_case} minusculo ({@code x-ui.presentation.icon}). */
    String icon() default "";

    /** Rotulo semantico opcional para apresentacoes badge/chip/status ({@code x-ui.presentation.label}). */
    String label() default "";

    /** Prefixo visual somente leitura; preserva espacamento intencional ({@code x-ui.presentation.prefix}). */
    String prefix() default "";

    /** Sufixo visual somente leitura; preserva espacamento intencional ({@code x-ui.presentation.suffix}). */
    String suffix() default "";

    /** Marcador secundario opcional ({@code x-ui.presentation.badge}). */
    String badge() default "";

    /** Texto de tooltip exibido na superficie de leitura ({@code x-ui.presentation.tooltip}). */
    String tooltip() default "";

    /** Icone para estado booleano verdadeiro ({@code x-ui.presentation.iconTrue}). */
    String iconTrue() default "";

    /** Icone para estado booleano falso ({@code x-ui.presentation.iconFalse}). */
    String iconFalse() default "";

    /** Rotulo para estado booleano verdadeiro ({@code x-ui.presentation.labelTrue}). */
    String labelTrue() default "";

    /** Rotulo para estado booleano falso ({@code x-ui.presentation.labelFalse}). */
    String labelFalse() default "";

    /** Tom semantico para estado booleano verdadeiro ({@code x-ui.presentation.toneTrue}). */
    PresentationTone toneTrue() default PresentationTone.UNSPECIFIED;

    /** Tom semantico para estado booleano falso ({@code x-ui.presentation.toneFalse}). */
    PresentationTone toneFalse() default PresentationTone.UNSPECIFIED;

    /** Habilita acao de copiar valor em leitura ({@code x-ui.presentation.interactions.copy}). */
    UiBoolean copyable() default UiBoolean.AUTO;

    /** Habilita expansao contextual de detalhes ({@code x-ui.presentation.interactions.details}). */
    UiBoolean details() default UiBoolean.AUTO;

    /** Habilita expansao inline para textos longos ({@code x-ui.presentation.interactions.expand}). */
    UiBoolean expandable() default UiBoolean.AUTO;

    /** Habilita affordance de link navegavel ({@code x-ui.presentation.interactions.link}). */
    UiBoolean linkable() default UiBoolean.AUTO;
}
