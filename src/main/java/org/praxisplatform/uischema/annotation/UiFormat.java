package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara formatacao e localizacao tipadas para campos escalares (moeda, data, data/hora)
 * e campos de faixa que compartilham o mesmo contrato ({@code locale}, {@code displayFormat},
 * {@code currency}, {@code currencyPosition}, {@code showCurrencySymbol}, {@code decimalPlaces},
 * {@code allowNegative}).
 *
 * <p>Suporta composicao por meta-anotacoes ({@link ElementType#ANNOTATION_TYPE}) para que
 * hosts criem estereotipos reutilizaveis como {@code @BrlCurrency} ou {@code @BrDate} em conjunto
 * com {@code @UISchema}, {@link UiRange} ou filtros temporais.</p>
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
public @interface UiFormat {

    /**
     * Tag BCP-47 de localidade usada para formatacao e parsing (ex.: {@code "pt-BR"}, {@code "en-US"}).
     * Publicada em {@code x-ui.locale}.
     */
    String locale() default "";

    /**
     * Padrao ou preset de exibicao para controles temporais/periodo
     * (ex.: {@code "dd/MM/yyyy"}, {@code "dd/MM/yyyy HH:mm"}, {@code "month-short-range"}).
     * Publicado em {@code x-ui.displayFormat}.
     */
    String displayFormat() default "";

    /**
     * Codigo ISO-4217 da moeda (ex.: {@code "BRL"}, {@code "USD"}, {@code "EUR"}).
     * Publicado em {@code x-ui.currency}.
     */
    String currency() default "";

    /**
     * Posicao do simbolo monetario em relacao ao numero.
     * Publicado em {@code x-ui.currencyPosition}.
     */
    CurrencyPosition currencyPosition() default CurrencyPosition.AUTO;

    /**
     * Controla a exibicao do simbolo/badge da moeda nos inputs e cabecalhos.
     * Publicado em {@code x-ui.showCurrencySymbol}.
     */
    UiBoolean showCurrencySymbol() default UiBoolean.AUTO;

    /**
     * Quantidade explicita de casas decimais ({@code >= 0}); {@code -1} omite a chave.
     * Publicado em {@code x-ui.decimalPlaces}.
     */
    int decimalPlaces() default -1;

    /**
     * Indica se valores negativos sao permitidos.
     * Publicado em {@code x-ui.allowNegative}.
     */
    UiBoolean allowNegative() default UiBoolean.AUTO;

    /**
     * Controla o uso de separador de milhares na formatacao numerica.
     * Quando {@code false} (ex.: anos, codigos numericos, matriculas), publica
     * {@code x-ui.useGrouping = false} (e alinha {@code valuePresentation.number.useGrouping = false}
     * em campos numericos). Quando {@code true} (padrao), a chave e omitida para retrocompatibilidade.
     */
    boolean useGrouping() default true;
}
