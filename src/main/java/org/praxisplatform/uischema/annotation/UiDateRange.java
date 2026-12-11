package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara metadados tipados para controles de intervalo de datas ({@code dateRange},
 * {@code inlineDateRange} e variantes temporais): catalogo {@code x-ui.shortcuts},
 * composicao {@code x-ui.inlineQuickPresets} e acoes/commit {@code x-ui.inlineOverlay}.
 *
 * <p>Suporta composicao por meta-anotacoes ({@link ElementType#ANNOTATION_TYPE}) e pode ser
 * complementada por periodos moveis resolvidos por requisicao via
 * {@code DateRangeShortcutProvider} SPI.</p>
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
public @interface UiDateRange {

    /** Atalhos nativos reconhecidos pelo runtime Angular. */
    DateRangeBuiltInShortcut[] builtInShortcuts() default {};

    /** Presets estaticos fechados com intervalo ISO explicito. */
    UiDateRangePreset[] presets() default {};

    /** Ordem de composicao entre {@link #presets()} e {@link #builtInShortcuts()}. */
    DateRangePresetPlacement presetPlacement() default DateRangePresetPlacement.AFTER_BUILT_INS;

    /** Habilita ou desabilita explicitamente {@code x-ui.inlineQuickPresets.enabled}. */
    UiBoolean quickPresetsEnabled() default UiBoolean.AUTO;

    /** Quantidade maxima de atalhos visiveis ({@code x-ui.inlineQuickPresets.maxVisible}; {@code -1} = omitido). */
    int quickPresetsMaxVisible() default -1;

    /** Posicao logica de exibicao dos atalhos ({@code x-ui.inlineQuickPresets.position}). */
    DateRangePresetsPosition quickPresetsPosition() default DateRangePresetsPosition.UNSPECIFIED;

    /**
     * Estrategia de aplicacao do overlay inline ({@code x-ui.inlineOverlay.applyMode}).
     * <p>Para novos contratos ou qualquer controle {@code INLINE_*} fora de intervalos de data,
     * prefira {@link UiInlineOverlay#applyMode()}.</p>
     */
    DateRangeOverlayApplyMode overlayApplyMode() default DateRangeOverlayApplyMode.UNSPECIFIED;

    /**
     * Configuracao da acao {@code apply} no overlay inline.
     * <p>Prefira {@link UiInlineOverlay#applyAction()} quando configurar overlays inline de forma ortogonal.</p>
     */
    UiOverlayAction applyAction() default @UiOverlayAction;

    /**
     * Configuracao da acao {@code cancel} no overlay inline.
     * <p>Prefira {@link UiInlineOverlay#cancelAction()} quando configurar overlays inline de forma ortogonal.</p>
     */
    UiOverlayAction cancelAction() default @UiOverlayAction;

    /**
     * Configuracao da acao {@code clear} no overlay inline.
     * <p>Prefira {@link UiInlineOverlay#clearAction()} quando configurar overlays inline de forma ortogonal.</p>
     */
    UiOverlayAction clearAction() default @UiOverlayAction;
}
