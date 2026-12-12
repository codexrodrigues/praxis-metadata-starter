package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Governança declarativa de microvisualizações ultraleves para campos e métodos de DTOs.
 *
 * <p>
 * O processador OpenAPI do {@code praxis-metadata-starter} traduz esta anotação para o contrato
 * canônico publicado em {@code x-ui.presentation = { presenter: "microVisualization", visualization: { ... } }}.
 * O {@code @praxisui/table} consome esse contrato para instanciar automaticamente o renderer de célula
 * correspondente (bullet, radial, comparison, etc.) sem exigir código TypeScript no cliente.
 * A anotação fornece a base após presets; {@code @UISchema.extraProperties} tem precedência final.
 * O contrato efetivo com presenter {@code microVisualization} exige fallback textual não vazio,
 * declarado aqui ou em {@code presentation.visualization.fallbackText} via {@code extraProperties}.
 * Todas as expressões {@code *Expr} são validadas estaticamente por
 * {@link org.praxisplatform.uischema.validation.PraxisExpressionStaticValidator}.
 * </p>
 *
 * <pre>{@code
 * @MicroVisualization(
 *     kind = MicroVisualizationKind.BULLET,
 *     valueExpr = "row.allocatedSeats",
 *     targetExpr = "row.plannedSeats",
 *     fallbackText = "Ocupação de vagas planejadas"
 * )
 * private Double occupancyRate;
 * }</pre>
 *
 * @see CalculationMemory
 * @see Threshold
 */
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface MicroVisualization {

    /**
     * Tipo da micro visualizacao.
     */
    MicroVisualizationKind kind() default MicroVisualizationKind.BULLET;

    /**
     * Superficie de renderizacao visada. Padrao: "table-cell".
     */
    String surface() default "table-cell";

    /**
     * Tamanho/densidade visual: "xs", "sm", "md", "lg" ou "responsive".
     */
    String size() default "sm";

    /**
     * Valor numerico estatico (quando aplicavel).
     */
    double value() default Double.NaN;

    /**
     * Expressao dinamica JsonLogic ou property path para obter o valor da linha.
     */
    String valueExpr() default "";

    /**
     * Meta ou target numerico estatico.
     */
    double target() default Double.NaN;

    /**
     * Expressao dinamica para obter o target da linha.
     */
    String targetExpr() default "";

    /**
     * Total ou teto numerico estatico.
     */
    double total() default Double.NaN;

    /**
     * Expressao dinamica para obter o total da linha.
     */
    String totalExpr() default "";

    /**
     * Linha de base estatica.
     */
    double baseline() default Double.NaN;

    /**
     * Expressao dinamica para obter a linha de base.
     */
    String baselineExpr() default "";

    /**
     * Tom semantico: "neutral", "info", "success", "warning", "danger", "critical".
     */
    String tone() default "";

    /**
     * Texto alternativo legivel / fallback caso o microchart nao renderize.
     * Obrigatorio e nao vazio no contrato efetivo de microVisualization. O valor pode ser
     * fornecido por extraProperties; o starter nao inventa texto de dominio.
     */
    String fallbackText() default "";

    /**
     * Se deve exibir valor compacto formatado junto da visualizacao (ex: em bullets).
     */
    boolean compactValue() default false;

    /**
     * Escopo de normalizacao de escala para series: "row" (local por linha) ou "page" (sincronizado na pagina visivel).
     */
    String scaleScope() default "";

    /**
     * Limite minimo numerico explicito da escala (quando aplicavel).
     */
    double min() default Double.NaN;

    /**
     * Expressao dinamica para obter o limite minimo da escala na linha.
     */
    String minExpr() default "";

    /**
     * Limite maximo numerico explicito da escala (quando aplicavel).
     */
    double max() default Double.NaN;

    /**
     * Expressao dinamica para obter o limite maximo da escala na linha.
     */
    String maxExpr() default "";

    /**
     * Sufixo do valor (ex: "%", " pts", " h").
     */
    String valueSuffix() default "";

    /**
     * Expressao dinamica para obter o sufixo do valor na linha.
     */
    String valueSuffixExpr() default "";

    /**
     * Expressao dinamica para obter a serie de pontos (line, area, column, comparison).
     */
    String pointsExpr() default "";

    /**
     * Expressao dinamica para obter os segmentos de barra empilhada (stackedBar).
     */
    String segmentsExpr() default "";

    /**
     * Expressao dinamica para obter as etapas do fluxo de processo (processFlow).
     */
    String itemsExpr() default "";

    /**
     * Expressao dinamica computada para obtencao do tom semantico (JsonLogic ou formula com prefixo "=").
     */
    String toneExpr() default "";

    /**
     * Conjunto ordenado de limiares / faixas semanticas declarativas para resolucao automatica de tom e bullets.
     */
    Threshold[] thresholds() default {};

    /**
     * Expressao dinamica para obter a lista de faixas semanticas (thresholds).
     */
    String thresholdsExpr() default "";

    /**
     * Rotulo acessivel estatico explicito (aria-label) para leitores de tela.
     */
    String ariaLabel() default "";

    /**
     * Expressao dinamica para obter o rotulo acessivel (aria-label) da linha.
     */
    String ariaLabelExpr() default "";

    /**
     * Expressao dinamica para obter o texto alternativo legivel (fallbackText) da linha.
     */
    String fallbackTextExpr() default "";

    /**
     * Texto semantico explicito exibido na celula quando o valor do campo for legitimamente
     * {@code null} no dominio (ex.: {@code "Sem prazo"} em vigencia aberta).
     * Nunca e exibido para celulas mascaradas/nulificadas por autorizacao.
     */
    String emptyText() default "";

    /**
     * Expressao dinamica para obter o texto semantico de vazio ({@link #emptyText()}) por linha.
     */
    String emptyTextExpr() default "";

    /**
     * Titulo contextual exibido pela micro-visualizacao (ex.: progress, bullet ou comparison).
     */
    String title() default "";

    /**
     * Expressao dinamica para obter o titulo contextual (title) da micro-visualizacao por linha.
     */
    String titleExpr() default "";

    /**
     * Quando {@code true}, exibe legenda compacta de segmentos em visualizacoes {@code stackedBar}.
     */
    boolean legend() default false;

    /**
     * Rotulo explicito exibido para o marcador de meta em {@code bullet}.
     */
    String targetLabel() default "";

    /**
     * Expressao dinamica para obter o rotulo da meta (targetLabel) por linha.
     */
    String targetLabelExpr() default "";

    /**
     * Largura maxima opcional dos rotulos de etapas em {@code processFlow} (numero em px ou CSS).
     */
    String stepLabelWidth() default "";

    /**
     * Maximo de linhas (1 ou 2) para rotulos de etapas em {@code processFlow}; {@code 0} usa o padrao do runtime.
     */
    int stepLabelLineClamp() default 0;
}
