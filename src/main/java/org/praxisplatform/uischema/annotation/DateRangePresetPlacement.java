package org.praxisplatform.uischema.annotation;

/**
 * Ordenacao relativa entre presets estaticos declarados e atalhos nativos em {@code x-ui.shortcuts}.
 *
 * @since 8.0.0
 */
public enum DateRangePresetPlacement {
    /** Emite primeiro os atalhos nativos ({@code builtInShortcuts}) seguidos pelos {@code presets}. */
    AFTER_BUILT_INS,
    /** Emite primeiro os {@code presets} estaticos seguidos pelos atalhos nativos ({@code builtInShortcuts}). */
    BEFORE_BUILT_INS
}
