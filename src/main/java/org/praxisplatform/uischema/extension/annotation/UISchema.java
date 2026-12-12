package org.praxisplatform.uischema.extension.annotation;

import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import org.praxisplatform.uischema.*;
import org.praxisplatform.uischema.annotation.UiOption;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import static java.lang.annotation.ElementType.*;

/**
 * Anotação usada para definir metadata para renderização de UI e geração de formulários.
 *
 * <p>
 * This is the field-level input for Java annotations for UI metadata.
 * {@link org.praxisplatform.uischema.extension.CustomOpenApiResolver} combines
 * it with OpenAPI and Jakarta Bean Validation to publish {@code x-ui}, and
 * {@code /schemas/filtered} exposes the resulting structural contract.
 * It describes presentation and input intent; keep domain meaning in
 * {@link Schema#description()} and enforce authorization in the host.
 * </p>
 *
 * <h3>Option sources canonicas em DTOs</h3>
 * <p>Para campos que exibem opcoes dinamicas (combos, autocomplete, entity lookup,
 * multi-select), prefira declarar a fonte no {@code OptionSourceRegistry} do host com
 * {@code OptionSourceDescriptor}. O starter materializa esse contrato em
 * {@code x-ui.optionSource}, incluindo chave, tipo, dependencias, politicas, endpoints
 * canonicos de filtro e recarga por IDs.</p>
 *
 * <p>{@link #endpoint()}, {@link #valueField()} e {@link #displayField()} continuam
 * existindo para compatibilidade e para apontar explicitamente um endpoint ja publicado,
 * mas nao devem substituir o contrato governado de option-source quando a fonte precisar
 * ser consumida por IA, Page Builder, formularios metadata-driven ou runtimes corporativos.</p>
 *
 * <p>Centralize os caminhos reutilizados em constantes de compilação do {@code ApiPaths}
 * do host e compartilhe recurso/chave com o registry. Origem e porta são configuração de
 * ambiente. Opções estáticas não exigem endpoint.</p>
 *
 * <h4>Padrões suportados</h4>
 * <ol>
 *   <li><strong>Lookup dinâmico governado ({@link FieldControlType#ENTITY_LOOKUP} + {@code OptionSourceDescriptor})</strong>
 *   <pre>{@code
 * // No DTO:
 * @UISchema(
 *   label = "Departamento",
 *   controlType = FieldControlType.ENTITY_LOOKUP,
 *   icon = "apartment"
 * )
 * private Long departmentId;
 *
 * // No OptionSourceRegistry do host (com cascata opcional):
 * OptionSourceDescriptor.resourceEntity(
 *     "departments",
 *     ApiPaths.DEPARTMENTS,
 *     List.of("companyId"),
 *     Map.of("companyId", "companyId"),
 *     EntityLookupDescriptor.directoryBuilderFromDto("departments", DepartmentResponseDTO.class)
 *         .detailSurface("detail", "preview")
 *         .build()
 * );
 * }</pre>
 *   <p>O starter materializa automaticamente {@code x-ui.optionSource} com {@code filterEndpoint},
 *   {@code byIdsEndpoint}, {@code dependsOn}, {@code dependencyFilterMap}, política de seleção e
 *   superfície de detalhe 360°, dispensando interpolação manual de URL ou {@code endpoint}/{@code valueField}/{@code displayField} no DTO.</p>
 *   </li>
 *   <li><strong>Domínio estático fechado ({@link FieldControlType#SELECT} + {@link #optionItems()} ou {@link #optionEnum()})</strong>
 *   <pre>{@code
 * @UISchema(
 *   label = "Modalidade",
 *   controlType = FieldControlType.SELECT,
 *   optionItems = {
 *     @UiOption(value = "FULL_TIME", label = "Tempo integral", icon = "schedule", tone = QuickFilterTone.INFO),
 *     @UiOption(value = "PART_TIME", label = "Tempo parcial", icon = "timelapse", tone = QuickFilterTone.NEUTRAL)
 *   }
 * )
 * private String modality;
 *
 * // Ou diretamente via enum implementando PraxisUiOptionEnum:
 * @UISchema(label = "Status", controlType = FieldControlType.SELECT, optionEnum = ContractStatus.class)
 * private ContractStatus status;
 * }</pre>
 *   <p>{@link #optionItems()} e {@link #optionEnum()} são mutuamente exclusivos e substituem o
 *   legado {@link #options()} em string/JSON ({@code @Deprecated(since = "2.1.0")}).</p>
 *   </li>
 * </ol>
 *
 * <p><strong>Nota de compatibilidade legada:</strong> {@link #endpoint()}, {@link #valueField()} e
 * {@link #displayField()} permanecem suportados para endpoints {@code OptionDTO} preexistentes, mas
 * recursos novos devem usar {@code OptionSourceDescriptor} ({@code ENTITY_LOOKUP}) ou
 * {@link #optionItems()}/{@link #optionEnum()}.</p>
 *
 * <h4>Combos dependentes</h4>
 * <p>Declare dependências em cascata preferencialmente em {@code OptionSourceDescriptor.dependsOn()}
 * junto de {@code dependencyFilterMap} (ou em {@link #dependsOn()} quando usar endpoints legados).
 * O resolver publica isso como {@code x-ui.optionSource.dependsOn}; a UI não deve inferir cascata
 * por interpolação local de URL.</p>
 *
 * <h4>Reidratação inicial</h4>
 * <p>Para preencher seletores com valores previamente salvos, use o endpoint canônico publicado em
 * {@code x-ui.optionSource.byIdsEndpoint} ({@code {resourcePath}/option-sources/{sourceKey}/options/by-ids}).</p>
 *
 * @see org.praxisplatform.uischema.FieldConfigProperties
 * @see org.praxisplatform.uischema.ValidationProperties
 * @since 1.0.0
 */
@Target({FIELD, METHOD, PARAMETER, TYPE, ANNOTATION_TYPE, RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface UISchema {
    /**
     * Presentation-only preset for repetitive enterprise field metadata.
     *
     * <p>
     * Presets may set {@code x-ui} presentation keys such as type, control,
     * width, icon and numeric format. They never generate domain descriptions.
     * Keep {@code @Schema(description = ...)} explicit and business-specific.
     * </p>
     */
    UISchemaPreset preset() default UISchemaPreset.NONE;

    // Propriedades básicas do Schema
    String description() default "";
    String example() default "";

    // 1. Identificação e Rótulo
    String name() default "";
    String label() default "";

    // 2. Tipo e Componente
    FieldDataType type() default FieldDataType.TEXT;

    /**
     * Tipo de controle de UI desejado.
     *
     * Padrão: {@link FieldControlType#AUTO} (sentinela, indica que não houve escolha explícita pelo desenvolvedor).
     *
     * - Quando {@code AUTO}: o {@code CustomOpenApiResolver} aplicará detecção automática (type/format/enum) e
     *   heurísticas por nome do campo para determinar o controlType efetivo.
     * - Quando diferente de {@code AUTO} (inclusive {@code INPUT}): é tratado como valor explícito e terá precedência
     *   sobre a detecção/heurística.
     */
    FieldControlType controlType() default FieldControlType.AUTO;
    String placeholder() default "";
    String defaultValue() default "";

    // 3. Layout e Estilo
    String group() default "";
    int order() default 0;
    String width() default "";
    boolean isFlex() default false;
    String displayOrientation() default "";

    // 4. Comportamento e Validação
    boolean disabled() default false;
    /**
     * Marca o campo como somente leitura na UI gerada.
     *
     * <p>O padrão é permissivo ({@code false}) para formulários de criação/edição.
     * Use este atributo canônico em vez de {@code extraProperties} com chaves legadas
     * como {@code readonly}. Campos calculados, espelhos de relacionamento e payloads
     * de resposta podem declará-lo explicitamente como {@code true}.</p>
     */
    boolean readOnly() default false;
    boolean multiple() default false;
    boolean editable() default true;
    String validationMode() default "";
    boolean unique() default false;
    String mask() default "";
    boolean sortable() default true;
    /**
     * Caminho interno da entidade JPA usado exclusivamente no servidor para traduzir
     * ordenações recebidas pelo nome público deste campo no DTO (ex.: {@code "manager.person.fullName"}).
     * Nunca é publicado no documento OpenAPI nem em {@code x-ui}.
     */
    String sortPath() default "";
    String conditionalRequired() default "";
    String viewOnlyStyle() default "";
    String validationTriggers() default "";

    // 5. Visibilidade
    /**
     * Oculta o campo em todas as superfícies metadata-driven.
     *
     * <p>Prefira {@link #formHidden()} ou {@link #tableHidden()} quando a intenção
     * for contextual. O padrão é {@code false}; filtros anotados com
     * {@code @Filterable} não devem redefinir por si só a semântica de criação/edição.</p>
     */
    boolean hidden() default false;
    /**
     * Oculta o campo em tabelas/listagens, preservando seu uso em formulários quando aplicável.
     */
    boolean tableHidden() default false;
    /**
     * Oculta o campo em formulários de criação/edição, preservando seu uso em tabelas,
     * filtros ou payloads quando aplicável.
     */
    boolean formHidden() default false;
    boolean filterable() default false;

    /**
     * Destaca o campo para exibição no corpo de cartões de inspeção rápida (Quick View / 360),
     * permitindo curadoria explícita de atributos além do cabeçalho de identidade.
     */
    boolean quickViewVisible() default false;

    /**
     * Ordem de prioridade do campo dentro do cartão de inspeção rápida (Quick View).
     * Quando zero, preserva a ordem canônica do campo ({@link #order()}).
     */
    int quickViewOrder() default 0;

    // 5.1. Acesso contextual de campo
    String[] visibleForAuthorities() default {};
    String[] editableForAuthorities() default {};
    String fieldAccessReason() default "";

    // 6. Dependências e Ações Dinâmicas
    String conditionalDisplay() default "";
    /** Expressao Json Logic que torna o campo somente leitura quando avaliada como verdadeira. */
    String conditionalReadOnly() default "";
    String dependsOn() default "";
    String dependentField() default "";
    boolean resetOnDependentChange() default false;

    // 7. Outras Propriedades de Configuração
    boolean inlineEditing() default false;
    String transformValueFunction() default "";
    int debounceTime() default 0;
    String helpText() default "";
    String hint() default "";
    String hiddenCondition() default "";
    String tooltipOnHover() default "";

    // 8. Ícones e Representação Visual
    String icon() default "";
    IconPosition iconPosition() default IconPosition.LEFT;
    String iconSize() default "";
    String iconColor() default "";
    String iconClass() default "";
    String iconStyle() default "";
    String iconFontSize() default "";
    String iconTrue() default "";
    String iconFalse() default "";
    String tone() default "";
    String toneTrue() default "";
    String toneFalse() default "";
    String labelTrue() default "";
    String labelFalse() default "";

    // 9. Opções e Mapeamento
    String valueField() default "";
    String displayField() default "";
    String endpoint() default "";
    String emptyOptionText() default "";

    /**
     * Lista tipada de opcoes estaticas para campos com dominio fechado.
     *
     * <p>Substitui o atributo legado {@link #options()}, garantindo seguranca de tipos em
     * compilacao e materializando o mesmo formato canonico {@code x-ui.options}.</p>
     *
     * @return opcoes estaticas declaradas via {@link UiOption}
     */
    UiOption[] optionItems() default {};

    /**
     * Classe {@code Enum} cujo catalogo de constantes deve ser materializado em
     * {@code x-ui.options} (respeitando {@code @JsonValue}, {@code @UISchema(label, icon)} e
     * acessores como {@code getLabel()} ou {@code getDescricao()}).
     *
     * @return classe enum ou {@code Void.class} quando nao utilizado
     */
    Class<?> optionEnum() default Void.class;

    /**
     * String JSON legada de opcoes estaticas.
     *
     * @return string JSON legada
     * @deprecated Prefira {@link #optionItems()} com {@link UiOption} ou {@link #optionEnum()}.
     */
    @Deprecated(since = "2.1.0")
    String options() default "";

    // 10. Propriedades Específicas para Filtros
    String filter() default "";
    String filterOptions() default "";

    // 11. Propriedades Específicas para Input Numérico, Temporal e Layout
    NumericFormat numericFormat() default NumericFormat.AUTO;

    /**
     * Granularidade inicial de selecao para controles temporais ({@code date}, {@code dateRange},
     * {@code inlineDate}, {@code inlineDateRange}).
     *
     * <p>Valores suportados: {@link DateGranularity#DAY}, {@link DateGranularity#MONTH},
     * {@link DateGranularity#YEAR} e o sentinela padrao {@link DateGranularity#AUTO}.
     * Prefira este atributo tipado a {@code @ExtensionProperty(name = "defaultGranularity", ...)}.</p>
     */
    DateGranularity defaultGranularity() default DateGranularity.AUTO;

    /** Largura em colunas (1..12) do campo no grid de formulario; 0 indica automatico. */
    int colSpan() default 0;
    String numericStep() default "";
    String numericMin() default "";
    String numericMax() default "";
    String numericMaxLength() default "";

    // 12. Propriedades de Validação (ValidationProperties)
    boolean required() default false;
    int minLength() default 0;
    int maxLength() default 0;
    String min() default "";
    String max() default "";
    ValidationPattern pattern() default ValidationPattern.CUSTOM;
    String requiredMessage() default "";
    String minLengthMessage() default "";
    String maxLengthMessage() default "";
    String patternMessage() default "";
    String rangeMessage() default "";
    String customValidator() default "";
    String asyncValidator() default "";
    int minWords() default 0;
    AllowedFileTypes allowedFileTypes() default AllowedFileTypes.ALL;
    String maxFileSize() default "";

    ExtensionProperty[] extraProperties() default {};

}
