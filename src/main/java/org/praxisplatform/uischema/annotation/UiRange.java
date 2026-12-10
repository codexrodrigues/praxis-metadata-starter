package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Configura metadados tipados de controles de faixa numerica/monetaria e sliders inline
 * ({@code PRICE_RANGE}, {@code INLINE_CURRENCY_RANGE}, {@code RANGE_SLIDER}, {@code INLINE_RANGE},
 * {@code INLINE_RATING}, {@code INLINE_DISTANCE_RADIUS}, {@code INLINE_SCORE_PRIORITY}, etc.),
 * eliminando JSON escapado em {@code @UISchema(extraProperties = ...)}.
 *
 * <p>Formatação de moeda e localidade ({@code currency}, {@code locale}, {@code decimalPlaces},
 * {@code currencyPosition}, {@code showCurrencySymbol}, {@code allowNegative}) e declarada de forma
 * ortogonal via {@link UiFormat}.</p>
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
public @interface UiRange {

    // Inline popover chrome & track controls
    /** Titulo do cabecalho do popover inline ({@code x-ui.inlinePanelTitle}). */
    String panelTitle() default "";

    /** Ligadura Material Icons em {@code snake_case} minusculo do cabecalho ({@code x-ui.inlinePanelIcon}). */
    String panelIcon() default "";

    /** Cor CSS ou token de tema para o icone do cabecalho ({@code x-ui.inlinePanelIconColor}). */
    String panelIconColor() default "";

    /** Controle das ancoras clicaveis click-to-snap ({@code x-ui.showAnchors}). */
    UiAutoBoolean showAnchors() default UiAutoBoolean.UNSPECIFIED;

    /** Controle da guia de passos/ticks na trilha ({@code x-ui.showTicks}). */
    UiAutoBoolean showTicks() default UiAutoBoolean.UNSPECIFIED;

    /** Exibe inputs numericos editaveis dentro do popover inline ({@code x-ui.showInlineInputs}). */
    UiBoolean showInlineInputs() default UiBoolean.AUTO;

    /** Exibe indicador discreto do valor durante manipulacao ({@code x-ui.discrete}). */
    UiBoolean discrete() default UiBoolean.AUTO;

    // Steps & distance constraints
    /** Incremento especifico da trilha do slider ({@code x-ui.sliderStep}). */
    String sliderStep() default "";

    /** Incremento amplo usado com Shift+Setas e PageUp/PageDown ({@code x-ui.shiftStep}). */
    String shiftStep() default "";

    /** Distancia minima exigida entre os limites da faixa ({@code x-ui.minDistance}). */
    String minDistance() default "";

    /** Distancia maxima permitida entre os limites da faixa ({@code x-ui.maxDistance}). */
    String maxDistance() default "";

    /** Exige preenchimento simultaneo dos dois limites ({@code x-ui.requireTwoBounds}). */
    UiBoolean requireTwoBounds() default UiBoolean.AUTO;

    // Sub-input labels
    /** Rotulo do input de limite minimo em popovers inline ({@code x-ui.inputMinLabel}). */
    String inputMinLabel() default "";

    /** Rotulo do input de limite maximo em popovers inline ({@code x-ui.inputMaxLabel}). */
    String inputMaxLabel() default "";

    /** Rotulo do input quando o operador ativo e valor exato ({@code x-ui.inputExactLabel}). */
    String inputExactLabel() default "";

    /** Rotulo do sub-input inicial no controle de formulario {@code PRICE_RANGE} ({@code x-ui.startLabel}). */
    String startLabel() default "";

    /** Rotulo do sub-input final no controle de formulario {@code PRICE_RANGE} ({@code x-ui.endLabel}). */
    String endLabel() default "";

    // Operators
    /** Quando {@link UiBoolean#FALSE} e {@link #operatorModes()} vazio, serializa {@code operatorModes: false}. */
    UiBoolean showOperatorModes() default UiBoolean.AUTO;

    /** Operadores habilitados no seletor inline de faixa monetaria ({@code x-ui.operatorModes}). */
    RangeOperatorMode[] operatorModes() default {};

    /** Operador inicial quando nenhum valor esta selecionado ({@code x-ui.defaultOperatorMode}). */
    RangeOperatorMode defaultOperatorMode() default RangeOperatorMode.UNSPECIFIED;

    // Quick presets & visual guides
    /** Catalogo tipado de atalhos rapidos ({@code x-ui.quickPresets}). */
    UiRangePreset[] presets() default {};

    /** Habilita geracao automatica de atalhos pela UI ({@code x-ui.quickPresetsAuto}). */
    UiBoolean quickPresetsAuto() default UiBoolean.AUTO;

    /** Quando explicito e {@link #marks()} vazio, serializa {@code marks: true|false}. */
    UiBoolean showMarks() default UiBoolean.AUTO;

    /** Marcos visuais declarativos na trilha do slider ({@code x-ui.marks}). */
    UiRangeMark[] marks() default {};

    /** Bandas semanticas de referencia na trilha do slider ({@code x-ui.semanticBands}). */
    UiRangeBand[] semanticBands() default {};
}
