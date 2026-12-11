package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Preset estatico fechado de janela de datas ({@code staticDateRangePreset}) para
 * {@link UiDateRange#presets()} em {@code x-ui.shortcuts}.
 *
 * <p>Periodos moveis dependentes da data corrente ou do tenant devem ser fornecidos em
 * tempo de requisicao via {@code DateRangeShortcutProvider} SPI em {@code /schemas/filtered}.</p>
 *
 * @since 8.0.0
 */
@Documented
@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiDateRangePreset {

    /** Identificador unico e nao vazio do preset ({@code id}). */
    String id();

    /** Rotulo visivel do atalho ({@code label}). */
    String label();

    /** Data inicial inclusiva em formato ISO {@code YYYY-MM-DD} ({@code startDate}). */
    String startDate();

    /** Data final inclusiva em formato ISO {@code YYYY-MM-DD} ({@code endDate}). */
    String endDate();

    /** Fuso horario IANA usado pelo dominio (ex.: {@code "America/Sao_Paulo"}). */
    String timeZone() default "";

    /** Ligadura Material Icons em {@code snake_case} minusculo (omitida quando em branco). */
    String icon() default "";

    /** Descricao opcional do periodo (omitida quando em branco). */
    String description() default "";

    /** Tom semantico opcional associado ao atalho. */
    PresentationTone tone() default PresentationTone.UNSPECIFIED;

    /** Data inicial opcional de vigencia de exibicao do atalho em formato ISO {@code YYYY-MM-DD}. */
    String effectiveFrom() default "";

    /** Data final opcional de vigencia de exibicao do atalho em formato ISO {@code YYYY-MM-DD}. */
    String effectiveTo() default "";
}
