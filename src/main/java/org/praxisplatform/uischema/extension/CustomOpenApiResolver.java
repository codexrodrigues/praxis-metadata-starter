package org.praxisplatform.uischema.extension;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.core.jackson.ModelResolver;
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import org.praxisplatform.uischema.annotation.DateRangeBuiltInShortcut;
import org.praxisplatform.uischema.annotation.DateRangePresetPlacement;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.MicroVisualization;
import org.praxisplatform.uischema.annotation.MicroVisualizationKind;
import org.praxisplatform.uischema.annotation.PresentationAppearance;
import org.praxisplatform.uischema.annotation.PresentationPresenter;
import org.praxisplatform.uischema.annotation.PresentationTone;
import org.praxisplatform.uischema.annotation.RangeOperatorMode;
import org.praxisplatform.uischema.annotation.ResourceReference;
import org.praxisplatform.uischema.annotation.Threshold;
import org.praxisplatform.uischema.annotation.UiConditionEffect;
import org.praxisplatform.uischema.annotation.UiDateRange;
import org.praxisplatform.uischema.annotation.UiDateRangePreset;
import org.praxisplatform.uischema.annotation.UiFormat;
import org.praxisplatform.uischema.annotation.UiInlineOverlay;
import org.praxisplatform.uischema.annotation.UiOverlayAction;
import org.praxisplatform.uischema.annotation.UiPresentation;
import org.praxisplatform.uischema.annotation.UiRange;
import org.praxisplatform.uischema.annotation.UiRangeBand;
import org.praxisplatform.uischema.annotation.UiRangeMark;
import org.praxisplatform.uischema.annotation.UiRangePreset;
import org.praxisplatform.uischema.annotation.UiWhen;
import org.praxisplatform.uischema.annotation.UiWhens;
import org.praxisplatform.uischema.*;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;
import org.praxisplatform.uischema.id.CompositeIdSupport;
import org.praxisplatform.uischema.numeric.NumberFormatStyle;
import org.praxisplatform.uischema.util.OpenApiUiUtils;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.validation.JsonLogicExpressionValidator;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Resolver OpenAPI que enriquece schemas com a extensao {@code x-ui}.
 *
 * <p>
 * Esta e uma das classes mais centrais do starter: ela transforma anotacoes Java, tipos OpenAPI,
 * validacoes Jakarta e heuristicas de renderizacao em metadados estruturados que alimentam o
 * contrato metadata-driven consumido por {@code /schemas/filtered} e pelos frontends Praxis.
 * </p>
 *
 * <p>
 * A precedencia aplicada segue a semantica canônica da plataforma: defaults da anotacao
 * {@link org.praxisplatform.uischema.extension.annotation.UISchema}, deteccao heuristica baseada
 * no schema, overrides explicitos da anotacao, validacoes Jakarta e por fim {@code extraProperties}.
 * </p>
 *
 * @since 1.0.0
 */
public class CustomOpenApiResolver extends ModelResolver {

    // Cache para armazenar campos constantes das interfaces
    private static final Map<String, String> FIELD_PROPERTIES_MAP = new HashMap<>();
    private static final Map<String, String> VALIDATION_PROPERTIES_MAP = new HashMap<>();
    // Constante para o nome da extensão UI
    private static final String UI_EXTENSION_NAME = "x-ui";
    private static final String DOMAIN_GOVERNANCE_EXTENSION_NAME = "x-domain-governance";
    private static final JsonLogicExpressionValidator JSON_LOGIC_VALIDATOR = new JsonLogicExpressionValidator();
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(CustomOpenApiResolver.class);

    // Inicializar o cache estaticamente
    static {
        initializePropertiesMap(FieldConfigProperties.class, FIELD_PROPERTIES_MAP);
        initializePropertiesMap(ValidationProperties.class, VALIDATION_PROPERTIES_MAP);
    }

    private final Map<Class<?>, Class<?>> filterResponsePairs = new java.util.concurrent.ConcurrentHashMap<>();

    public CustomOpenApiResolver(ObjectMapper mapper) {
        super(mapper);
    }

    /**
     * Registra explicitamente o par {@code FilterDTO -> ResponseDTO} para heranca automatica de metadados
     * omitidos ({@code icon}, {@code endpoint}, {@code valueField}, {@code displayField}, {@code options})
     * quando o schema do filtro for resolvido diretamente por esta instancia.
     */
    public CustomOpenApiResolver registerFilterResponsePair(Class<?> filterDtoClass, Class<?> responseDtoClass) {
        if (filterDtoClass != null && responseDtoClass != null) {
            filterResponsePairs.put(filterDtoClass, responseDtoClass);
        }
        return this;
    }

    /** Materializes typed resource bulk requests in the same document consumed by filtered schemas and discovery. */
    public void synthesizeBulkEvaluationSchemas(io.swagger.v3.oas.models.OpenAPI document,
            org.praxisplatform.uischema.bulk.BulkResourceOperationBindings bindings) {
        org.praxisplatform.uischema.bulk.BulkEvaluationSchemaSynthesizer.synthesize(document, bindings, _mapper);
    }

    @Override
    public Schema resolve(io.swagger.v3.core.converter.AnnotatedType type, io.swagger.v3.core.converter.ModelConverterContext context, java.util.Iterator<io.swagger.v3.core.converter.ModelConverter> next) {
        Class<?> rawClass = extractRawClass(type);
        if (CompositeIdSupport.isCompositeIdType(rawClass)) {
            StringSchema primitive = new StringSchema();
            primitive.setFormat("composite-id");
            resolveSchemaMembers(primitive, type, context, next);
            applyBeanValidatorAnnotations(primitive, type.getCtxAnnotations(), type.getParent(), false);
            List<String> compNames = CompositeIdSupport.componentNames(rawClass);
            if (!compNames.isEmpty() && type.isSchemaProperty()) {
                Map<String, Object> uiExt = getUIExtensionMap(primitive);
                uiExt.putIfAbsent(FieldConfigProperties.COMPOSITE_ID_COMPONENTS.getValue(), compNames);
                uiExt.putIfAbsent(FieldConfigProperties.COMPOSITE_ID_SEPARATOR.getValue(), CompositeIdSupport.SEPARATOR);
            }
            return primitive;
        }
        Schema schema = super.resolve(type, context, next);
        // Swagger applies property-level schema siblings after resolving this intermediate type.
        // Propagate from the final model instead, so an eventual union cannot inherit an array control.
        if (!type.isSchemaProperty()) {
            applyTableView(schema, rawClass);
            applyRegisteredFilterInheritance(schema, rawClass, context);
            propagateOptionsInSchema(schema, context, java.util.Collections.newSetFromMap(new IdentityHashMap<>()));
        }
        return schema;
    }

    private Class<?> extractRawClass(io.swagger.v3.core.converter.AnnotatedType type) {
        if (type == null || type.getType() == null) {
            return null;
        }
        if (type.getType() instanceof Class<?> rawClass) {
            return rawClass;
        }
        try {
            return _mapper.constructType(type.getType()).getRawClass();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @Override
    protected void resolveSchemaMembers(Schema schema, io.swagger.v3.core.converter.AnnotatedType annotatedType,
                                        io.swagger.v3.core.converter.ModelConverterContext context,
                                        java.util.Iterator<io.swagger.v3.core.converter.ModelConverter> next) {
        super.resolveSchemaMembers(schema, annotatedType, context, next);
        Class<?> rawClass = extractRawClass(annotatedType);
        if (schema != null && annotatedType != null && !annotatedType.isSchemaProperty() && rawClass != null) {
            var typeGovernanceNode = org.praxisplatform.uischema.schema.DomainLineageResolver.resolveTypeGovernance(rawClass);
            if (typeGovernanceNode != null) {
                if (schema.getExtensions() == null) {
                    schema.setExtensions(new HashMap<>());
                }
                schema.getExtensions().put(
                        DOMAIN_GOVERNANCE_EXTENSION_NAME,
                        org.praxisplatform.uischema.schema.DomainLineageResolver.toExtensionMap(typeGovernanceNode)
                );
            }
            var hierarchy = rawClass.getAnnotation(org.praxisplatform.uischema.annotation.ResourceHierarchy.class);
            if (hierarchy != null) {
                getUIExtensionMap(schema).put("hierarchy",
                        org.praxisplatform.uischema.schema.ApiResourceIdentityResolver.hierarchyMetadata(hierarchy));
            }
            var calculationMemory = org.praxisplatform.uischema.schema.CalculationMemoryMetadataResolver.resolve(rawClass);
            if (calculationMemory != null) {
                getUIExtensionMap(schema).put("calculationMemory", calculationMemory);
            }
            var uiFormLayout = org.springframework.core.annotation.AnnotatedElementUtils.findMergedAnnotation(
                    rawClass, org.praxisplatform.uischema.annotation.UiFormLayout.class);
            if (uiFormLayout != null) {
                getUIExtensionMap(schema).put(
                        FieldConfigProperties.FORM_LAYOUT.getValue(),
                        serializeFormLayout(uiFormLayout)
                );
            }
            var formLayout = org.praxisplatform.uischema.schema.FormLayoutMetadataResolver.resolve(rawClass);
            if (formLayout != null) {
                getUIExtensionMap(schema).put("formLayout", formLayout);
            }
            var contextBinding = rawClass.getAnnotation(org.praxisplatform.uischema.annotation.ContextScopeBinding.class);
            if (contextBinding != null) {
                getUIExtensionMap(schema).put(
                        FieldConfigProperties.CONTEXT_BINDING.getValue(),
                        serializeContextScopeBinding(contextBinding)
                );
            }
            var progression = rawClass.getAnnotation(org.praxisplatform.uischema.annotation.ResourceProgression.class);
            if (progression != null) {
                Map<String, Object> progressionMap = serializeResourceProgression(progression);
                if (!progressionMap.isEmpty()) {
                    getUIExtensionMap(schema).put(FieldConfigProperties.PROGRESSION.getValue(), progressionMap);
                }
            }
            var timeline = rawClass.getAnnotation(org.praxisplatform.uischema.annotation.ResourceTimeline.class);
            if (timeline != null) {
                Map<String, Object> timelineMap = serializeResourceTimeline(timeline);
                if (!timelineMap.isEmpty()) {
                    getUIExtensionMap(schema).put(FieldConfigProperties.TIMELINE.getValue(), timelineMap);
                }
            }
            var timelineLanes = rawClass.getAnnotation(org.praxisplatform.uischema.annotation.ResourceTimelineLanes.class);
            if (timelineLanes != null) {
                Map<String, Object> timelineLanesMap = serializeResourceTimelineLanes(timelineLanes);
                if (!timelineLanesMap.isEmpty()) {
                    getUIExtensionMap(schema).put(FieldConfigProperties.TIMELINE_LANES.getValue(), timelineLanesMap);
                }
            }
            var schedule = rawClass.getAnnotation(org.praxisplatform.uischema.annotation.ResourceSchedule.class);
            if (schedule != null) {
                Map<String, Object> scheduleMap = serializeResourceSchedule(schedule);
                if (!scheduleMap.isEmpty()) {
                    getUIExtensionMap(schema).put(FieldConfigProperties.SCHEDULE.getValue(), scheduleMap);
                }
            }
            var relationshipGraph = rawClass.getAnnotation(org.praxisplatform.uischema.annotation.ResourceRelationshipGraph.class);
            if (relationshipGraph != null) {
                Map<String, Object> graphMap = serializeResourceRelationshipGraph(relationshipGraph);
                if (!graphMap.isEmpty()) {
                    getUIExtensionMap(schema).put(FieldConfigProperties.RELATIONSHIP_GRAPH.getValue(), graphMap);
                }
            }
            var uiDrawer = org.springframework.core.annotation.AnnotatedElementUtils.findMergedAnnotation(
                    rawClass, org.praxisplatform.uischema.annotation.UiDrawer.class);
            if (uiDrawer != null) {
                Map<String, Object> drawerMap = serializeUiDrawer(uiDrawer);
                if (!drawerMap.isEmpty()) {
                    getUIExtensionMap(schema).put("drawer", drawerMap);
                }
            }
            var uiKpiBand = org.springframework.core.annotation.AnnotatedElementUtils.findMergedAnnotation(
                    rawClass, org.praxisplatform.uischema.annotation.UiKpiBand.class);
            if (uiKpiBand != null) {
                Map<String, Object> kpiBandMap = serializeUiKpiBand(uiKpiBand);
                if (!kpiBandMap.isEmpty()) {
                    getUIExtensionMap(schema).put("kpiBand", kpiBandMap);
                }
            }
            var uiFileAttachment = org.springframework.core.annotation.AnnotatedElementUtils.findMergedAnnotation(
                    rawClass, org.praxisplatform.uischema.annotation.UiFileAttachment.class);
            if (uiFileAttachment != null) {
                Map<String, Object> fileAttachmentMap = serializeUiFileAttachment(uiFileAttachment);
                if (!fileAttachmentMap.isEmpty()) {
                    getUIExtensionMap(schema).put(FieldConfigProperties.FILE_ATTACHMENT.getValue(), fileAttachmentMap);
                }
            }
        }
        if (isOpenapi31() || schema == null || annotatedType == null || annotatedType.getType() == null
                || !Boolean.TRUE.equals(schema.getNullable()) || schema.get$ref() != null
                || schema.getEnum() == null || schema.getEnum().isEmpty()) return;
        var javaType = _mapper.constructType(annotatedType.getType());
        if (!javaType.isEnumType()) return;
        Annotation merged = io.swagger.v3.core.util.AnnotationsUtils.mergeSchemaAnnotations(
                annotatedType.getCtxAnnotations(), javaType);
        if (!(merged instanceof io.swagger.v3.oas.annotations.media.Schema declaration)
                || !declaration.nullable() || declaration.allowableValues().length != 0
                || !Void.class.equals(declaration.implementation()) || !declaration.ref().isEmpty()
                || declaration.enumAsRef() || ModelResolver.enumsAsRef
                || Boolean.TRUE.equals(schema.getReadOnly()) || declaration.readOnly()
                || declaration.accessMode() == io.swagger.v3.oas.annotations.media.Schema.AccessMode.READ_ONLY)
            return;
        Annotation[] annotations = annotatedType.getCtxAnnotations();
        if (annotations != null) {
            for (Annotation annotation : annotations) {
                if (annotation instanceof jakarta.validation.constraints.NotNull
                        || annotation instanceof jakarta.validation.constraints.NotBlank
                        || annotation instanceof jakarta.validation.constraints.NotEmpty) return;
            }
        }

        // Only the automatic inline Java enum is completed. Never widen a shared component
        // or an explicit domain enumeration. Required means presence, not non-null; null is
        // structural admissibility, not a UI choice.
        if (!schema.getEnum().contains(null)) {
            List<Object> values = new ArrayList<>(schema.getEnum());
            values.add(null);
            schema.setEnum(values);
        }
    }

    private static int enumOptionCount(List<?> values) {
        return values == null ? 0 : (int) values.stream().filter(value -> value != null
                && !(value instanceof com.fasterxml.jackson.databind.JsonNode node && node.isNull())).count();
    }

    private void propagateOptionsInSchema(Schema<?> schema, io.swagger.v3.core.converter.ModelConverterContext context, Set<Schema<?>> visited) {
        if (schema == null || !visited.add(schema)) {
            return;
        }

        String schemaRef = schema.get$ref();
        String localPrefix = "#/components/schemas/";
        if (schemaRef != null && schemaRef.startsWith(localPrefix) && context != null
                && context.getDefinedModels() != null) {
            Schema<?> defined = context.getDefinedModels().get(schemaRef.substring(localPrefix.length()));
            propagateOptionsInSchema(defined, context, visited);
        }

        if ("array".equals(schemaType(schema))) {
            Schema<?> items = schema.getItems();
            if (items != null) {
                Map<String, Object> parentUi = getExistingUIExtensionMap(schema);
                if (parentUi == null) {
                    parentUi = java.util.Collections.emptyMap();
                }
                if (!parentUi.containsKey("options")) {
                    List<?> enumValues = null;
                    Schema<?> targetSchema = items;

                    if (items.get$ref() != null && context != null) {
                        String ref = items.get$ref();
                        String refName = null;
                        if (ref.startsWith("#/components/schemas/")) {
                            refName = ref.substring("#/components/schemas/".length());
                        }
                        if (refName != null && context.getDefinedModels() != null) {
                            targetSchema = context.getDefinedModels().get(refName);
                        }
                    }

                    if (targetSchema != null && targetSchema.getEnum() != null && !targetSchema.getEnum().isEmpty()) {
                        enumValues = targetSchema.getEnum();
                    }
                    if (enumValues != null) {
                        parentUi = getUIExtensionMap(schema);
                        OpenApiUiUtils.populateUiOptionsFromEnum(parentUi, enumValues, this._mapper);
                        applyArrayEnumUiContract(parentUi, enumOptionCount(enumValues));
                    } else {
                        Map<String, Object> childUi = getExistingUIExtensionMap(targetSchema);
                        if (childUi != null && childUi.containsKey("options")) {
                            parentUi = getUIExtensionMap(schema);
                            parentUi.put("options", childUi.get("options"));
                        }
                    }
                }
            }
        }

        if (schema.getProperties() != null) {
            Object parentGovRaw = schema.getExtensions() != null ? schema.getExtensions().get(DOMAIN_GOVERNANCE_EXTENSION_NAME) : null;
            var parentGov = parentGovRaw != null ? _mapper.valueToTree(parentGovRaw) : null;
            for (Object propObj : schema.getProperties().values()) {
                if (propObj instanceof Schema<?> propGovTarget && parentGov != null && parentGov.isObject()) {
                    if (propGovTarget.getExtensions() == null) {
                        propGovTarget.setExtensions(new HashMap<>());
                    }
                    Object childGovRaw = propGovTarget.getExtensions().get(DOMAIN_GOVERNANCE_EXTENSION_NAME);
                    var childGov = childGovRaw != null ? _mapper.valueToTree(childGovRaw) : null;
                    var mergedGov = org.praxisplatform.uischema.schema.DomainSchemaGovernance.mergeOrCopy(parentGov, childGov);
                    if (mergedGov != null) {
                        propGovTarget.getExtensions().put(DOMAIN_GOVERNANCE_EXTENSION_NAME, _mapper.convertValue(mergedGov, Map.class));
                    }
                }
                if (propObj instanceof Schema<?> prop) {
                    propagateOptionsInSchema(prop, context, visited);
                }
            }
        }
    }

    @Override
    protected boolean applyBeanValidatorAnnotations(Schema property, Annotation[] annotations, Schema parent, boolean applyNotNullAnnotations) {
        boolean validatorUpdated = super.applyBeanValidatorAnnotations(property, annotations, parent, applyNotNullAnnotations);

        if (annotations != null && ResolverUtils.getAnnotation(UISchema.class, annotations) == null) {
            applyMicroVisualization(property, annotations);
            applyUiFormat(property, annotations);
            applyUiRange(property, annotations);
            applyUiPresentation(property, annotations);
            applyUiDateRange(property, annotations);
            applyUiInlineOverlay(property, annotations);
            applyUiFileAttachment(property, annotations);
            applyUiFileBinding(property, annotations);
            applyUiWhen(property, annotations, null);
            applyResourceReference(property, annotations);
        }

        if (annotations != null && ResolverUtils.getAnnotation(UISchema.class, annotations) != null) {
            // NOVA ORDEM DE PRECEDÊNCIA (do menor para o maior):
            // 1. Valores padrão da anotação @UISchema (base)
            // 2. Detecção automática baseada no OpenAPI Schema (sobrescreve padrões)
            // 3. Valores explícitos da anotação @UISchema (sobrescreve detecção automática)
            // 4. extraProperties (sobrescreve tudo)

            resolveSchemaWithPrecedence(property, annotations);

            // Centralized validation message population
            OpenApiUiUtils.populateDefaultValidationMessages(getUIExtensionMap(property));

            // Se o pai for um array e o filho (este schema de item) tiver opções geradas,
            // propaga as opções para o pai para que componentes como multiselect tenham acesso.
            if ("array".equals(schemaType(parent))) {
                Map<String, Object> parentUi = getUIExtensionMap(parent);
                Map<String, Object> childUi = getUIExtensionMap(property);
                if (childUi.containsKey("options") && !parentUi.containsKey("options")) {
                    parentUi.put("options", childUi.get("options"));
                    applyArrayEnumUiContract(parentUi, enumOptionCount(property.getEnum()));
                }
            }
        }

        if (annotations != null) {
            applyDomainGovernance(property, annotations);
            applyFilterableMetadata(property, annotations);
            applyContextScopeBinding(property, annotations);
            applySemanticDimension(property, annotations);
            applyDraftCleared(property, annotations);
            applyResourceState(property, annotations);
            validateEffectiveMicroVisualization(property, annotations);
            validateEffectivePresentation(property);
        }
        return validatorUpdated;
    }

    private void applyTextualPresentationOverrides(UISchema annotation, Map<String, Object> uiExtension) {
        if (annotation == null) {
            return;
        }

        String controlType = asTrimmedString(uiExtension.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
        boolean hasTextMask = annotation.mask() != null && !annotation.mask().isBlank();

        if (hasTextMask && isNumericInputControlType(controlType)) {
            uiExtension.put(FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.INPUT.getValue());
            controlType = FieldControlType.INPUT.getValue();
        }

        if (hasTextMask || (FieldDataType.TEXT.equals(annotation.type()) && annotation.preset() != UISchemaPreset.EMAIL_CONTACT && isTextualInputControlType(controlType))) {
            uiExtension.put(FieldConfigProperties.TYPE.getValue(), FieldDataType.TEXT.getValue());
        }
    }

    /**
     * Resolve UI Schema com ordem de precedência clara e bem definida
     */
    private void resolveSchemaWithPrecedence(Schema<?> property, Annotation[] annotations) {
        UISchema annotation = ResolverUtils.getAnnotation(UISchema.class, annotations);
        if (annotation == null) return;

        Map<String, Object> uiExtension = getUIExtensionMap(property);
        String fieldName = property.getName(); // Nome do campo para detecção inteligente

        // === ETAPA 1: Valores PADRÃO da anotação @UISchema ===
        // Aplica apenas valores padrão (não explícitos) da anotação
        applyUISchemaDefaults(annotation, uiExtension);

        // === ETAPA 2: Detecção AUTOMÁTICA baseada no OpenAPI Schema ===
        // Sobrescreve padrões com detecção inteligente baseada em type/format
        applySchemaBasedDetection(property, uiExtension, fieldName, annotations);

        // === ETAPA 2.5: Preset canônico de apresentação ===
        // Acelera metadata repetitiva sem gerar descrição de domínio.
        applyUISchemaPreset(annotation, uiExtension);

        // Annotation base follows presets; explicit extraProperties remain final.
        applyMicroVisualization(property, annotations);

        // === ETAPA 3: Valores EXPLÍCITOS da anotação @UISchema ===
        // Sobrescreve detecção automática com valores explicitamente definidos
        applyUISchemaExplicitValues(property, annotation, uiExtension);
        applyTextualPresentationOverrides(annotation, uiExtension);

        // === ETAPA 4: Anotações Jakarta Validation ===
        // Adiciona validações baseadas em @NotNull, @Size, etc.
        processJakartaValidationAnnotations(property, annotations, uiExtension);

        // === ETAPA 4.2: Anotações tipadas ortogonais (@UiFormat, @UiRange, @UiPresentation, @UiDateRange, @UiInlineOverlay, @UiWhen) ===
        applyUiFormat(property, annotations);
        applyUiRange(property, annotations);
        applyUiPresentation(property, annotations);
        applyUiDateRange(property, annotations);
        applyUiInlineOverlay(property, annotations);
        applyUiFileAttachment(property, annotations);
        applyUiFileBinding(property, annotations);
        Set<UiConditionEffect> uiWhenEffects = applyUiWhen(property, annotations, annotation);

        // === ETAPA 4.5: Semântica canônica de apresentação de valor ===
        // Publica `x-ui.valuePresentation` a partir do contrato efetivo resolvido.
        applyValuePresentation(property, annotation, uiExtension);

        // === ETAPA 4.6: Referência cruzada de recurso (@ResourceReference) ===
        applyResourceReference(property, annotations);

        // === ETAPA 5: extraProperties (precedência MÁXIMA) ===
        // Sobrescreve tudo com propriedades customizadas
        applyExtraProperties(annotation, uiExtension, uiWhenEffects, fieldName);
    }



    private String getExtensionPropertyName(String methodName) {
        // Primeiro verificar se o método corresponde a uma propriedade em FieldConfigProperties
        for (Map.Entry<String, String> entry : FIELD_PROPERTIES_MAP.entrySet()) {
            String constName = entry.getKey();
            String propertyValue = entry.getValue();

            // Converter de camelCase para CONSTANT_CASE para comparação aproximada
            String camelCasePropertyName = toCamelCase(constName);

            if (methodName.equalsIgnoreCase(camelCasePropertyName)) {
                return propertyValue;
            }
        }

        // Em seguida, verificar ValidationProperties
        for (Map.Entry<String, String> entry : VALIDATION_PROPERTIES_MAP.entrySet()) {
            String constName = entry.getKey();
            String propertyValue = entry.getValue();

            // Converter de camelCase para CONSTANT_CASE para comparação aproximada
            String camelCasePropertyName = toCamelCase(constName);

            if (methodName.equalsIgnoreCase(camelCasePropertyName)) {
                return propertyValue;
            }
        }

        // Se não encontrado, usar o próprio nome do método
        return methodName;
    }

    private static String toCamelCase(String constCase) {
        if (constCase == null || constCase.isEmpty()) {
            return constCase;
        }

        String[] parts = constCase.toLowerCase().split("_");
        StringBuilder camelCase = new StringBuilder(parts[0]);

        for (int i = 1; i < parts.length; i++) {
            if (parts[i].length() > 0) {
                camelCase.append(Character.toUpperCase(parts[i].charAt(0)))
                        .append(parts[i].substring(1));
            }
        }

        return camelCase.toString();
    }

    /**
     * Inicializa dinamicamente o mapa de propriedades a partir de uma interface de constantes
     */
    private static void initializePropertiesMap(Class<?> interfaceClass, Map<String, String> propertiesMap) {
        try {
            Field[] fields = interfaceClass.getDeclaredFields();
            for (Field field : fields) {
                if (field.getType() == String.class && java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                    String constName = field.getName();
                    String constValue = (String) field.get(null);
                    propertiesMap.put(constName, constValue);
                }
            }
        } catch (Exception e) {
            // Log error if needed
        }
    }

    private void resolveExtension(Schema<?> property, Annotation[] annotations) {
        UISchema annotation = ResolverUtils.getAnnotation(UISchema.class, annotations);
        if (annotation != null && annotation.extraProperties() != null) {
            Map<String, Object> uiExtension = getUIExtensionMap(property);
            setProperties(annotation, uiExtension);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> getUIExtensionMap(Schema<?> property) {
        if (property.getExtensions() == null) {
            property.setExtensions(new HashMap<>());
        }
        return (Map<String, Object>) property.getExtensions()
                .computeIfAbsent(UI_EXTENSION_NAME, k -> new HashMap<>());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> getExistingUIExtensionMap(Schema<?> property) {
        if (property == null || property.getExtensions() == null) {
            return null;
        }
        Object extension = property.getExtensions().get(UI_EXTENSION_NAME);
        return extension instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
    }

    private void applyArrayEnumUiContract(Map<String, Object> uiExtension, int optionCount) {
        if (uiExtension == null) {
            return;
        }
        Object currentControlType = uiExtension.get(FieldConfigProperties.CONTROL_TYPE.getValue());
        if (currentControlType == null || FieldControlType.ARRAY.getValue().equals(currentControlType)) {
            uiExtension.put(
                    FieldConfigProperties.CONTROL_TYPE.getValue(),
                    OpenApiUiUtils.determineArrayEnumControlBySize(optionCount)
            );
        }
        uiExtension.remove("array");
    }

    private void setProperties(UISchema annotation, Map<String, Object> uiExtension) {
        Arrays.stream(annotation.extraProperties())
                .forEach(extensionProperty ->
                        uiExtension.putIfAbsent(extensionProperty.name(), extensionProperty.value())
                );
    }

    /**
     * Processa anotações do Jakarta Validation e Schema OpenAPI, configurando
     * o x-ui automaticamente quando não definido explicitamente.
     */
    private void processStandardAnnotations(Schema<?> property, Annotation[] annotations) {
        Map<String, Object> uiExtension = getUIExtensionMap(property);
        String fieldName = null;

        // 1. Processar propriedades do Schema OpenAPI
        if (property != null) {
            // Tentar obter o nome do campo a partir do contexto
            try {
                // O nome do campo geralmente está disponível no contexto onde o schema é construído
                fieldName = property.getName();
            } catch (Exception e) {
                // Ignora erro se não conseguir obter o nome do campo
            }

            // Utilizar métodos centralizados de OpenApiUiUtils
            OpenApiUiUtils.populateUiName(uiExtension, fieldName); // Though not strictly used before, good for consistency
            OpenApiUiUtils.populateUiLabel(uiExtension, property.getTitle(), fieldName);
            OpenApiUiUtils.populateUiPlaceholder(uiExtension, property.getTitle());
            OpenApiUiUtils.populateUiDefaultValue(uiExtension, property.getExample()); // Already uses util, ensures it uses updated one
            OpenApiUiUtils.populateUiReadOnly(uiExtension, property.getReadOnly()); // Already uses util, ensures it uses updated one

            // ControlType e DataType baseados no OpenAPI Schema - priorizar sobre valores padrão da anotação
            String openApiType = schemaType(property);
            String openApiFormat = property.getFormat();
            boolean hasEnum = property.getEnum() != null && !property.getEnum().isEmpty();

            // Priorizar OpenAPI Schema para determinar controlType e dataType corretos
            String schemaBasedControlType = null;
            String schemaBasedDataType = null;

            if (openApiType != null) {
                switch (openApiType) {
                    case "string":
                        schemaBasedDataType = FieldDataType.TEXT.getValue();
                        schemaBasedControlType = FieldControlType.INPUT.getValue();

                        if (hasEnum) {
                            schemaBasedControlType = FieldControlType.SELECT.getValue();
                        } else if (openApiFormat != null) {
                            switch (openApiFormat) {
                                case "date":
                                    schemaBasedControlType = FieldControlType.DATE_PICKER.getValue();
                                    schemaBasedDataType = FieldDataType.DATE.getValue();
                                    break;
                                case "date-time":
                                    schemaBasedControlType = FieldControlType.DATE_TIME_PICKER.getValue();
                                    schemaBasedDataType = FieldDataType.DATE.getValue();
                                    break;
                                case "time":
                                    schemaBasedControlType = FieldControlType.TIME_PICKER.getValue();
                                    schemaBasedDataType = FieldDataType.DATE.getValue();
                                    break;
                                case "email":
                                    schemaBasedControlType = FieldControlType.EMAIL_INPUT.getValue();
                                    schemaBasedDataType = FieldDataType.EMAIL.getValue();
                                    break;
                                case "password":
                                    schemaBasedControlType = FieldControlType.PASSWORD.getValue();
                                    schemaBasedDataType = FieldDataType.PASSWORD.getValue();
                                    break;
                                case "uri":
                                case "url":
                                    schemaBasedControlType = FieldControlType.URL_INPUT.getValue();
                                    schemaBasedDataType = FieldDataType.URL.getValue();
                                    break;
                                case "binary":
                                case "byte":
                                    schemaBasedControlType = FieldControlType.FILE_UPLOAD.getValue();
                                    schemaBasedDataType = FieldDataType.FILE.getValue();
                                    break;
                                case "color":
                                    schemaBasedControlType = FieldControlType.COLOR_INPUT.getValue();
                                    break;
                                case "phone":
                                    schemaBasedControlType = FieldControlType.PHONE.getValue();
                                    break;
                                case "json":
                                    schemaBasedDataType = FieldDataType.JSON.getValue();
                                    break;
                            }
                        }

                        // Verificar maxLength para textarea
                        Integer maxLength = property.getMaxLength();
                        if (maxLength != null && maxLength > 100 &&
                            FieldControlType.INPUT.getValue().equals(schemaBasedControlType)) {
                            schemaBasedControlType = FieldControlType.TEXTAREA.getValue();
                        }
                        break;

                    case "number":
                    case "integer":
                        schemaBasedDataType = FieldDataType.NUMBER.getValue();
                        schemaBasedControlType = FieldControlType.NUMERIC_TEXT_BOX.getValue();

                        if (hasEnum) {
                            schemaBasedControlType = FieldControlType.SELECT.getValue();
                        } else if (openApiFormat != null) {
                            switch (openApiFormat) {
                                case "currency":
                                    schemaBasedControlType = FieldControlType.CURRENCY_INPUT.getValue();
                                    break;
                            }
                        }
                        break;

                    case "boolean":
                        schemaBasedDataType = FieldDataType.BOOLEAN.getValue();
                        schemaBasedControlType = hasEnum ? FieldControlType.SELECT.getValue() : FieldControlType.CHECKBOX.getValue();
                        break;

                    case "array":
                        schemaBasedDataType = FieldDataType.ARRAY.getValue();
                        if (isObjectArray(property)) {
                            schemaBasedControlType = FieldControlType.ARRAY.getValue();
                            publishArrayContract(property, uiExtension);
                        } else if (property.getItems() != null && property.getItems().getEnum() != null &&
                            !property.getItems().getEnum().isEmpty()) {
                            schemaBasedControlType = FieldControlType.MULTI_SELECT.getValue();
                        } else {
                            schemaBasedControlType = FieldControlType.CHIP_INPUT.getValue();
                        }
                        break;

                    case "object":
                        schemaBasedControlType = null;
                        break;
                }

                // Aplicar controlType baseado no schema (sobrescreve valor padrão da anotação)
                if (schemaBasedControlType != null) {
                    uiExtension.put(FieldConfigProperties.CONTROL_TYPE.getValue(), schemaBasedControlType);
                }

                // Aplicar dataType baseado no schema (sobrescreve valor padrão da anotação)
                if (schemaBasedDataType != null) {
                    uiExtension.put(FieldConfigProperties.TYPE.getValue(), schemaBasedDataType);
                }
            }

            // Fallback: usar lógica de detecção inteligente baseada no nome do campo se ainda não definido
            if (!uiExtension.containsKey(FieldConfigProperties.CONTROL_TYPE.getValue())) {
                String smartControlType = OpenApiUiUtils.determineSmartControlTypeByFieldName(fieldName);
                if (smartControlType != null) {
                    uiExtension.put(FieldConfigProperties.CONTROL_TYPE.getValue(), smartControlType);
                }
            }
            // Adicionar NUMERIC_FORMAT se o formato for "percent"
            // This specific logic might remain if not covered by a general numeric format population
            if ("number".equals(schemaType(property)) && "percent".equals(property.getFormat())) {
                if (!uiExtension.containsKey(FieldConfigProperties.NUMERIC_FORMAT.getValue())) {
                    uiExtension.put(FieldConfigProperties.NUMERIC_FORMAT.getValue(), NumberFormatStyle.PERCENT.getValue());
                }
            }

            OpenApiUiUtils.populateUiMinimum(uiExtension, property.getMinimum(), null);
            OpenApiUiUtils.populateUiMaximum(uiExtension, property.getMaximum(), null);
            OpenApiUiUtils.populateUiMinimum(uiExtension, property.getMinimum(), null); // Pass null for message
            OpenApiUiUtils.populateUiMaximum(uiExtension, property.getMaximum(), null); // Pass null for message
            OpenApiUiUtils.populateUiMinLength(uiExtension, property.getMinLength(), null); // Pass null for message
            OpenApiUiUtils.populateUiMaxLength(uiExtension, property.getMaxLength(), null); // Pass null for message
            OpenApiUiUtils.populateUiPattern(uiExtension, property.getPattern(), null); // Pass null for message
            // Ensure 'this.mapper' (ObjectMapper from ModelResolver) is passed to the updated method
            OpenApiUiUtils.populateUiOptionsFromEnum(uiExtension, resolveEnumValues(property), this._mapper);
            OpenApiUiUtils.populateUiRequired(uiExtension, property.getRequired() != null && !property.getRequired().isEmpty());
        }

        // 2. Processar anotações Jakarta Validation
        for (Annotation annotation : annotations) {
            String annotationType = annotation.annotationType().getSimpleName();

            switch (annotationType) {
                // Validações de obrigatoriedade
                case "NotNull":
                case "NotEmpty":
                case "NotBlank":
                    // Use the utility method. Message will be handled by processValidationMessages if not set by another source.
                    OpenApiUiUtils.populateUiRequired(uiExtension, true);
                    break;

                // Validações de tamanho
                case "Size":
                    processSizeAnnotation(annotation, uiExtension);
                    break;

                // Validações numéricas
                case "Min":
                    processMinAnnotation(annotation, uiExtension);
                    break;

                case "Max":
                    processMaxAnnotation(annotation, uiExtension);
                    break;

                case "DecimalMin":
                    processDecimalMinAnnotation(annotation, uiExtension);
                    break;

                case "DecimalMax":
                    processDecimalMaxAnnotation(annotation, uiExtension);
                    break;

                // Validações de padrão
                case "Pattern":
                    processPatternAnnotation(annotation, uiExtension);
                    break;

                // Validações de email
                case "Email":
                    if (!uiExtension.containsKey(FieldConfigProperties.CONTROL_TYPE.getValue())) {
                        // Assuming FieldControlType.EMAIL_INPUT is now available
                        uiExtension.put(FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.EMAIL_INPUT.getValue());
                    }
                    break;

                // Validações booleanas
                case "AssertTrue":
                case "AssertFalse":
                    if (!uiExtension.containsKey(FieldConfigProperties.CONTROL_TYPE.getValue())) {
                        uiExtension.put(FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.CHECKBOX.getValue());
                    }
                    break;

                // Validações de data
                case "Past":
                case "PastOrPresent":
                case "Future":
                case "FutureOrPresent":
                    processTemporal(annotation, annotationType, uiExtension);
                    break;

                // Validações numéricas adicionais
                case "Positive":
                case "PositiveOrZero":
                    processPositiveAnnotation(annotationType, uiExtension); // This method itself sets CONTROL_TYPE to "numeric"
                    break;

                case "Negative":
                case "NegativeOrZero":
                    processNegativeAnnotation(annotationType, uiExtension);
                    break;

                case "Digits":
                    processDigitsAnnotation(annotation, uiExtension);
                    break;

                default:
                    // Outras anotações não processadas
                    break;
            }
        }
    }

    // The determineControlType method is removed as its functionality is replaced by determineEffectiveControlType.

    /**
     * Processa a anotação @Size para definir minLength e maxLength
     */
    private void processSizeAnnotation(Annotation annotation, Map<String, Object> uiExtension) {
        try {
            Method minMethod = annotation.annotationType().getMethod("min");
            Integer min = (Integer) minMethod.invoke(annotation);

            Method maxMethod = annotation.annotationType().getMethod("max");
            Integer max = (Integer) maxMethod.invoke(annotation);

            Method messageMethod = annotation.annotationType().getMethod("message");
            String message = (String) messageMethod.invoke(annotation); // Generic message for @Size

            // populateUiMinLength and populateUiMaxLength will handle the Integer.MAX_VALUE check for max
            // Pass the generic @Size message; specific min/max messages will be generated by processValidationMessages if needed and if this message is not set
            OpenApiUiUtils.populateUiMinLength(uiExtension, (min > 0 ? min : null), !message.startsWith("{") ? message : null);
            OpenApiUiUtils.populateUiMaxLength(uiExtension, (max < Integer.MAX_VALUE ? max : null), !message.startsWith("{") ? message : null);

        } catch (Exception e) {
            // Ignorar erros de reflexão
        }
    }

    /**
     * Processa a anotação @Min para definir min
     */
    private void processMinAnnotation(Annotation annotation, Map<String, Object> uiExtension) {
        try {
            Method valueMethod = annotation.annotationType().getMethod("value");
            Long value = (Long) valueMethod.invoke(annotation);
            Method messageMethod = annotation.annotationType().getMethod("message");
            String message = (String) messageMethod.invoke(annotation);

            OpenApiUiUtils.populateUiMinimum(uiExtension, value, !message.startsWith("{") ? message : null);
        } catch (Exception e) {
            // Ignorar erros de reflexão
        }
    }

    /**
     * Processa a anotação @Max para definir max
     */
    private void processMaxAnnotation(Annotation annotation, Map<String, Object> uiExtension) {
        try {
            Method valueMethod = annotation.annotationType().getMethod("value");
            Long value = (Long) valueMethod.invoke(annotation);
            Method messageMethod = annotation.annotationType().getMethod("message");
            String message = (String) messageMethod.invoke(annotation);

            OpenApiUiUtils.populateUiMaximum(uiExtension, value, !message.startsWith("{") ? message : null);
        } catch (Exception e) {
            // Ignorar erros de reflexão
        }
    }

    /**
     * Processa a anotação @DecimalMin
     */
    private void processDecimalMinAnnotation(Annotation annotation, Map<String, Object> uiExtension) {
        try {
            Method valueMethod = annotation.annotationType().getMethod("value");
            String stringValue = (String) valueMethod.invoke(annotation);
            java.math.BigDecimal value = new java.math.BigDecimal(stringValue);
            Method messageMethod = annotation.annotationType().getMethod("message");
            String message = (String) messageMethod.invoke(annotation);

            OpenApiUiUtils.populateUiMinimum(uiExtension, value, !message.startsWith("{") ? message : null);
        } catch (Exception e) {
            // Ignorar erros de reflexão
        }
    }

    /**
     * Processa a anotação @DecimalMax
     */
    private void processDecimalMaxAnnotation(Annotation annotation, Map<String, Object> uiExtension) {
        try {
            Method valueMethod = annotation.annotationType().getMethod("value");
            String stringValue = (String) valueMethod.invoke(annotation);
            java.math.BigDecimal value = new java.math.BigDecimal(stringValue);
            Method messageMethod = annotation.annotationType().getMethod("message");
            String message = (String) messageMethod.invoke(annotation);

            OpenApiUiUtils.populateUiMaximum(uiExtension, value, !message.startsWith("{") ? message : null);
        } catch (Exception e) {
            // Ignorar erros de reflexão
        }
    }

    /**
     * Processa a anotação @Pattern
     */
    private void processPatternAnnotation(Annotation annotation, Map<String, Object> uiExtension) {
        try {
            Method regexpMethod = annotation.annotationType().getMethod("regexp");
            String patternValue = (String) regexpMethod.invoke(annotation);
            Method messageMethod = annotation.annotationType().getMethod("message");
            String message = (String) messageMethod.invoke(annotation);

            OpenApiUiUtils.populateUiPattern(uiExtension, patternValue, !message.startsWith("{") ? message : null);
        } catch (Exception e) {
            // Ignorar erros de reflexão
        }
    }

    /**
     * Processa anotações temporais (Past, Future, etc)
     */
    private void processTemporal(Annotation annotation, String annotationType, Map<String, Object> uiExtension) {
        if (!uiExtension.containsKey(FieldConfigProperties.CONTROL_TYPE.getValue())) {
            uiExtension.put(FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.DATE_PICKER.getValue());
        }

        // Configura validações adicionais com base no tipo de anotação
        switch (annotationType) {
            case "Past":
                if (!uiExtension.containsKey(ValidationProperties.MAX.getValue())) {
                    uiExtension.put(ValidationProperties.MAX.getValue(), "today");
                }
                break;
            case "Future":
                if (!uiExtension.containsKey(ValidationProperties.MIN.getValue())) {
                    uiExtension.put(ValidationProperties.MIN.getValue(), "tomorrow");
                }
                break;
            case "PastOrPresent":
                if (!uiExtension.containsKey(ValidationProperties.MAX.getValue())) {
                    uiExtension.put(ValidationProperties.MAX.getValue(), "today");
                }
                break;
            case "FutureOrPresent":
                if (!uiExtension.containsKey(ValidationProperties.MIN.getValue())) {
                    uiExtension.put(ValidationProperties.MIN.getValue(), "today");
                }
                break;
        }
    }

    /**
     * Processa anotações de positividade (@Positive, @PositiveOrZero)
     */
    private void processPositiveAnnotation(String annotationType, Map<String, Object> uiExtension) {
        if (!uiExtension.containsKey(FieldConfigProperties.CONTROL_TYPE.getValue())) {
            uiExtension.put(FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.NUMERIC_TEXT_BOX.getValue());
        }

        if (!uiExtension.containsKey(ValidationProperties.MIN.getValue())) {
            String minValue = "PositiveOrZero".equals(annotationType) ? "0" : "0.000001";
            uiExtension.put(ValidationProperties.MIN.getValue(), minValue);

            if (!uiExtension.containsKey(FieldConfigProperties.NUMERIC_MIN.getValue())) {
                uiExtension.put(FieldConfigProperties.NUMERIC_MIN.getValue(), minValue);
            }
        }
    }

    /**
     * Processa anotações de negatividade (@Negative, @NegativeOrZero)
     */
    private void processNegativeAnnotation(String annotationType, Map<String, Object> uiExtension) {
        if (!uiExtension.containsKey(FieldConfigProperties.CONTROL_TYPE.getValue())) {
            uiExtension.put(FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.NUMERIC_TEXT_BOX.getValue());
        }

        if (!uiExtension.containsKey(ValidationProperties.MAX.getValue())) {
            String maxValue = "NegativeOrZero".equals(annotationType) ? "0" : "-0.000001";
            uiExtension.put(ValidationProperties.MAX.getValue(), maxValue);

            if (!uiExtension.containsKey(FieldConfigProperties.NUMERIC_MAX.getValue())) {
                uiExtension.put(FieldConfigProperties.NUMERIC_MAX.getValue(), maxValue);
            }
        }
    }

    /**
     * Processa a anotação @Digits
     */
    private void processDigitsAnnotation(Annotation annotation, Map<String, Object> uiExtension) {
        try {
            Method integerMethod = annotation.annotationType().getMethod("integer");
            int integerDigits = (int) integerMethod.invoke(annotation);

            Method fractionMethod = annotation.annotationType().getMethod("fraction");
            int fractionDigits = (int) fractionMethod.invoke(annotation);

            // Configura formato numérico semântico baseado nos dígitos inteiros e fracionários
            if (!uiExtension.containsKey(FieldConfigProperties.NUMERIC_FORMAT.getValue())) {
                String numericFormat =
                        fractionDigits > 0
                                ? NumericFormat.DECIMAL.getValue()
                                : NumericFormat.INTEGER.getValue();
                uiExtension.put(FieldConfigProperties.NUMERIC_FORMAT.getValue(), numericFormat);
            }

            // Configura step para garantir precisão adequada (usar helper centralizado)
            if (!uiExtension.containsKey(FieldConfigProperties.NUMERIC_STEP.getValue())) {
                String step = org.praxisplatform.uischema.util.OpenApiUiUtils.numericStepFromDigits(fractionDigits);
                uiExtension.put(FieldConfigProperties.NUMERIC_STEP.getValue(), step);
            }

        } catch (Exception e) {
            // Ignorar erros de reflexão
        }
    }

    // ============================================================================
    // NOVOS MÉTODOS PARA PRECEDÊNCIA CLARA
    // ============================================================================

    /**
     * ETAPA 1: Aplica apenas valores PADRÃO da anotação @UISchema
     * (não valores explicitamente definidos pelo desenvolvedor)
     */
    private void applyUISchemaDefaults(UISchema annotation, Map<String, Object> uiExtension) {
        // Aplicar apenas os valores padrão que são "genéricos"
        // Valores específicos serão aplicados na ETAPA 3

        // Não define controlType quando no modo AUTO (sentinela)
        // controlType explícito é tratado na ETAPA 3

        if (annotation.type() == FieldDataType.TEXT) {
            uiExtension.put(FieldConfigProperties.TYPE.getValue(), FieldDataType.TEXT.getValue());
        }

        // Outros valores padrão seguros
        if (annotation.iconPosition() == IconPosition.LEFT) {
            uiExtension.put(FieldConfigProperties.ICON_POSITION.getValue(), IconPosition.LEFT.getValue());
        }

        // Valores booleanos padrão
        if (annotation.sortable()) {
            uiExtension.put(FieldConfigProperties.SORTABLE.getValue(), true);
        }

        if (annotation.editable()) {
            uiExtension.put(FieldConfigProperties.EDITABLE.getValue(), true);
        }
    }

    private void applyUISchemaPreset(UISchema annotation, Map<String, Object> uiExtension) {
        if (annotation == null || annotation.preset() == UISchemaPreset.NONE) {
            return;
        }
        UISchemaPreset preset = annotation.preset();
        uiExtension.put(FieldConfigProperties.PRESENTATION_PRESET.getValue(), preset.getValue());
        boolean isRangeArrayControl =
                FieldDataType.ARRAY.getValue().equals(uiExtension.get(FieldConfigProperties.TYPE.getValue()))
                        && (FieldControlType.PRICE_RANGE.getValue().equals(uiExtension.get(FieldConfigProperties.CONTROL_TYPE.getValue()))
                                || FieldControlType.RANGE_SLIDER.getValue().equals(uiExtension.get(FieldConfigProperties.CONTROL_TYPE.getValue())));

        switch (preset) {
            case ENTERPRISE_ID -> {
                putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.TEXT.getValue());
                putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.INPUT.getValue());
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "10rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "tag");
                putPreset(uiExtension, FieldConfigProperties.TABLE_HIDDEN.getValue(), true);
            }
            case ENTERPRISE_CODE -> {
                putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.TEXT.getValue());
                putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.INPUT.getValue());
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "12rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "tag");
                putPreset(uiExtension, FieldConfigProperties.PRESENTATION.getValue(), new LinkedHashMap<>(Map.of(
                        "presenter", "iconValue",
                        "prefix", "#",
                        "appearance", "soft"
                )));
            }
            case ENTERPRISE_NAME -> {
                putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.TEXT.getValue());
                putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.INPUT.getValue());
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "18rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "badge");
            }
            case ENTERPRISE_STATUS -> {
                putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.TEXT.getValue());
                putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.SELECT.getValue());
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "12rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "toggle_on");
                putPreset(uiExtension, FieldConfigProperties.PRESENTATION.getValue(), new LinkedHashMap<>(Map.of(
                        "presenter", "status",
                        "icon", "toggle_on",
                        "appearance", "soft"
                )));
            }
            case DATE_RANGE -> {
                putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.DATE.getValue());
                putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.DATE_RANGE.getValue());
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "16rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "event");
            }
            case MONETARY_AMOUNT -> {
                if (!isRangeArrayControl) {
                    putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.NUMBER.getValue());
                    putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.CURRENCY_INPUT.getValue());
                }
                putPreset(uiExtension, FieldConfigProperties.NUMERIC_FORMAT.getValue(), NumericFormat.CURRENCY.getValue());
                putPreset(uiExtension, FieldConfigProperties.NUMERIC_STEP.getValue(), "0.01");
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "12rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "payments");
            }
            case BOOLEAN_FLAG -> {
                putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.BOOLEAN.getValue());
                putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.TOGGLE.getValue());
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "8rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "toggle_on");
                putPreset(uiExtension, FieldConfigProperties.ICON_TRUE.getValue(), "toggle_on");
                putPreset(uiExtension, FieldConfigProperties.ICON_FALSE.getValue(), "toggle_off");
                putPreset(uiExtension, FieldConfigProperties.TONE_TRUE.getValue(), "success");
                putPreset(uiExtension, FieldConfigProperties.TONE_FALSE.getValue(), "neutral");
            }
            case LEGAL_DOCUMENT_REFERENCE -> {
                putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.TEXT.getValue());
                putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.INPUT.getValue());
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "14rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "gavel");
            }
            case TENANT_LABEL -> {
                putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.TEXT.getValue());
                putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.INPUT.getValue());
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "14rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "business");
                putPreset(uiExtension, FieldConfigProperties.READ_ONLY.getValue(), true);
            }
            case AUDIT_TIMESTAMP -> {
                putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.DATE.getValue());
                putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.DATE_TIME_PICKER.getValue());
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "14rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "history");
                putPreset(uiExtension, FieldConfigProperties.READ_ONLY.getValue(), true);
            }
            case CPF_CNPJ -> {
                putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.TEXT.getValue());
                putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.CPF_CNPJ_INPUT.getValue());
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "12rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "badge");
            }
            case EMAIL_CONTACT -> {
                putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.EMAIL.getValue());
                putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.EMAIL_INPUT.getValue());
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "16rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "mail");
            }
            case PHONE_CONTACT -> {
                putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.TEXT.getValue());
                putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.PHONE.getValue());
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "12rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "call");
            }
            case INTEGER_COUNTER -> {
                if (!isRangeArrayControl) {
                    putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.NUMBER.getValue());
                    putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.NUMERIC_TEXT_BOX.getValue());
                }
                putPreset(uiExtension, FieldConfigProperties.NUMERIC_FORMAT.getValue(), NumericFormat.INTEGER.getValue());
                putPreset(uiExtension, FieldConfigProperties.NUMERIC_STEP.getValue(), "1");
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "8rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "tag");
            }
            case PERCENTAGE_RATE -> {
                if (!isRangeArrayControl) {
                    putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.NUMBER.getValue());
                    putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.NUMERIC_TEXT_BOX.getValue());
                }
                putPreset(uiExtension, FieldConfigProperties.NUMERIC_FORMAT.getValue(), NumericFormat.PERCENT.getValue());
                putPreset(uiExtension, FieldConfigProperties.NUMERIC_STEP.getValue(), "0.01");
                putPreset(uiExtension, FieldConfigProperties.WIDTH.getValue(), "9rem");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "percent");
            }
            case LOCAL_DATE -> {
                if (!isRangeArrayControl) {
                    putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.DATE.getValue());
                    putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.DATE_PICKER.getValue());
                }
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "calendar_today");
            }
            case LOCAL_DATE_TIME -> {
                if (!isRangeArrayControl) {
                    putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.DATE.getValue());
                    putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.DATE_TIME_PICKER.getValue());
                }
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "schedule");
            }
            case ENTITY_LOOKUP -> {
                if (!isRangeArrayControl) {
                    putPreset(uiExtension, FieldConfigProperties.TYPE.getValue(), FieldDataType.NUMBER.getValue());
                    putPreset(uiExtension, FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.ENTITY_LOOKUP.getValue());
                }
                putPreset(uiExtension, FieldConfigProperties.VALUE_FIELD.getValue(), "id");
                putPreset(uiExtension, FieldConfigProperties.DISPLAY_FIELD.getValue(), "label");
                putPreset(uiExtension, FieldConfigProperties.ICON.getValue(), "link");
            }
            case NONE -> {
                // handled above
            }
        }
    }

    private void putPreset(Map<String, Object> uiExtension, String key, Object value) {
        if (value != null) {
            uiExtension.put(key, value);
        }
    }

    private String resolveOptionScalarSchemaType(Schema<?> property) {
        String openApiType = schemaType(property);
        if ("array".equals(openApiType) && property != null && property.getItems() != null) {
            return schemaType(property.getItems());
        }
        return openApiType;
    }

    /** Reads one effective non-null type without rewriting either OpenAPI dialect. */
    private String schemaType(Schema<?> schema) {
        if (schema == null) return null;
        String legacyType = asTrimmedString(schema.getType());
        Set<String> types = schema.getTypes();
        if (types == null || types.isEmpty()) {
            return "null".equals(legacyType) ? null : legacyType;
        }
        String effectiveType = null;
        for (String type : types) {
            String candidate = asTrimmedString(type);
            if (candidate == null) return null;
            if ("null".equals(candidate)) continue;
            if (effectiveType != null && !effectiveType.equals(candidate)) return null;
            effectiveType = candidate;
        }
        if (effectiveType == null || (legacyType != null && !"null".equals(legacyType)
                && !legacyType.equals(effectiveType))) {
            return null;
        }
        return effectiveType;
    }

    /**
     * ETAPA 2: Detecção AUTOMÁTICA baseada no OpenAPI Schema
     * Esta é nossa lógica principal de detecção inteligente
     */
    private void applySchemaBasedDetection(
            Schema<?> property,
            Map<String, Object> uiExtension,
            String fieldName,
            Annotation[] annotations) {
        String openApiType = schemaType(property);
        String openApiFormat = property.getFormat();
        boolean hasEnum = property.getEnum() != null && !property.getEnum().isEmpty();

        if (openApiType == null) return;

        // Determinar controlType e dataType baseado no schema
        String detectedControlType = null;
        String detectedDataType = null;

        switch (openApiType) {
            case "string":
                detectedDataType = FieldDataType.TEXT.getValue();
                detectedControlType = FieldControlType.INPUT.getValue();

                if (hasEnum) {
                    int count = enumOptionCount(property.getEnum());
                    detectedControlType = OpenApiUiUtils.determineEnumControlBySize(count);
                } else if (openApiFormat != null) {
                    switch (openApiFormat) {
                        case "date":
                            detectedControlType = FieldControlType.DATE_PICKER.getValue();
                            detectedDataType = FieldDataType.DATE.getValue();
                            break;
                        case "date-time":
                            detectedControlType = FieldControlType.DATE_TIME_PICKER.getValue();
                            detectedDataType = FieldDataType.DATE.getValue();
                            break;
                        case "time":
                            detectedControlType = FieldControlType.TIME_PICKER.getValue();
                            detectedDataType = FieldDataType.DATE.getValue();
                            break;
                        case "email":
                            detectedControlType = FieldControlType.EMAIL_INPUT.getValue();
                            detectedDataType = FieldDataType.EMAIL.getValue();
                            break;
                        case "password":
                            detectedControlType = FieldControlType.PASSWORD.getValue();
                            detectedDataType = FieldDataType.PASSWORD.getValue();
                            break;
                        case "uri":
                        case "url":
                            detectedControlType = FieldControlType.URL_INPUT.getValue();
                            detectedDataType = FieldDataType.URL.getValue();
                            break;
                        case "binary":
                        case "byte":
                            detectedControlType = FieldControlType.FILE_UPLOAD.getValue();
                            detectedDataType = FieldDataType.FILE.getValue();
                            break;
                        case "color":
                            detectedControlType = FieldControlType.COLOR_INPUT.getValue();
                            break;
                        case "phone":
                            detectedControlType = FieldControlType.PHONE.getValue();
                            break;
                        case "json":
                            detectedDataType = FieldDataType.JSON.getValue();
                            break;
                    }
                }

                // Verificar maxLength para textarea (threshold ajustado)
                Integer maxLength = property.getMaxLength();
                if (maxLength != null && maxLength > 300 &&
                    FieldControlType.INPUT.getValue().equals(detectedControlType)) {
                    detectedControlType = FieldControlType.TEXTAREA.getValue();
                }
                break;

            case "number":
            case "integer":
                detectedDataType = FieldDataType.NUMBER.getValue();
                detectedControlType = FieldControlType.NUMERIC_TEXT_BOX.getValue();

                if (hasEnum) {
                    detectedControlType = FieldControlType.SELECT.getValue();
                } else if ("currency".equals(openApiFormat)) {
                    detectedControlType = FieldControlType.CURRENCY_INPUT.getValue();
                }
                break;

            case "boolean":
                detectedDataType = FieldDataType.BOOLEAN.getValue();
                // Evitar SELECT por padrão. Se enum binário estiver presente, preferir RADIO; caso contrário, CHECKBOX.
                if (hasEnum) {
                    int size = enumOptionCount(property.getEnum());
                    detectedControlType = (size == 2) ? FieldControlType.RADIO.getValue() : FieldControlType.CHECKBOX.getValue();
                } else {
                    detectedControlType = FieldControlType.CHECKBOX.getValue();
                }
                break;

            case "array":
                detectedDataType = FieldDataType.ARRAY.getValue();
                if (isObjectArray(property)) {
                    detectedControlType = FieldControlType.ARRAY.getValue();
                    publishArrayContract(property, uiExtension);
                } else if (property.getItems() != null && property.getItems().getEnum() != null &&
                    !property.getItems().getEnum().isEmpty()) {
                    int c = enumOptionCount(property.getItems().getEnum());
                    detectedControlType = OpenApiUiUtils.determineArrayEnumControlBySize(c);
                } else {
                    detectedControlType = FieldControlType.CHIP_INPUT.getValue();
                }
                break;

            case "object":
                detectedControlType = null;
                break;
        }

        // Extra detection based on @Filterable annotation for array fields
        Filterable filterable = ResolverUtils.getAnnotation(Filterable.class, annotations);
        if (filterable != null
                && isRangeOperation(filterable.operation())
                && "array".equals(openApiType)
                && property.getItems() != null) {
            String itemType = schemaType(property.getItems());
            String itemFormat = property.getItems().getFormat();
            if ("string".equals(itemType)) {
                if ("date".equals(itemFormat)) {
                    detectedControlType = FieldControlType.DATE_RANGE.getValue();
                } else if ("date-time".equals(itemFormat)) {
                    detectedControlType = FieldControlType.DATE_TIME_RANGE.getValue();
                }
            } else if (isNumericItemType(itemType)) {
                boolean monetaryRange = isMonetaryRange(fieldName, itemFormat, annotations);
                boolean percentRange = !monetaryRange && isPercentRange(itemFormat, annotations);
                detectedControlType = monetaryRange
                        ? FieldControlType.PRICE_RANGE.getValue()
                        : FieldControlType.RANGE_SLIDER.getValue();
                if (!monetaryRange) {
                    // Numeric range filters should default to dual-thumb mode in consumers.
                    uiExtension.putIfAbsent(FieldConfigProperties.MODE.getValue(), "range");
                }
                if (percentRange) {
                    uiExtension.putIfAbsent(
                            FieldConfigProperties.NUMERIC_FORMAT.getValue(),
                            NumberFormatStyle.PERCENT.getValue()
                    );
                    OpenApiUiUtils.applyPercentDefaults(uiExtension);
                }
            }
            applyRangeOneOfContract(property, fieldName, itemType, itemFormat, annotations, filterable.operation());
        }

        // Aplicar detecções (sobrescreve valores padrão)
        if (detectedControlType != null) {
            uiExtension.put(FieldConfigProperties.CONTROL_TYPE.getValue(), detectedControlType);
        }

        if (detectedDataType != null) {
            uiExtension.put(FieldConfigProperties.TYPE.getValue(), detectedDataType);
        }

        // Detecção inteligente por nome do campo (precedência sobre INPUT/TEXTAREA gerados por schema)
        String smartControlType = OpenApiUiUtils.determineSmartControlTypeByFieldName(fieldName);
        if (smartControlType != null) {
            Object current = uiExtension.get(FieldConfigProperties.CONTROL_TYPE.getValue());
            if (current == null || FieldControlType.INPUT.getValue().equals(current) || FieldControlType.TEXTAREA.getValue().equals(current)) {
                uiExtension.put(FieldConfigProperties.CONTROL_TYPE.getValue(), smartControlType);
            }
        }

        // Aplicar outras propriedades do schema
        OpenApiUiUtils.populateUiName(uiExtension, fieldName);
        OpenApiUiUtils.populateUiLabel(uiExtension, property.getTitle(), fieldName);
        OpenApiUiUtils.populateUiPlaceholder(uiExtension, property.getTitle());
        OpenApiUiUtils.populateUiDefaultValue(uiExtension, property.getExample());
        OpenApiUiUtils.populateUiReadOnly(uiExtension, property.getReadOnly());
        OpenApiUiUtils.populateUiMinLength(uiExtension, property.getMinLength(), null);
        OpenApiUiUtils.populateUiMaxLength(uiExtension, property.getMaxLength(), null);
        OpenApiUiUtils.populateUiMinimum(uiExtension, property.getMinimum(), null);
        OpenApiUiUtils.populateUiMaximum(uiExtension, property.getMaximum(), null);
        OpenApiUiUtils.populateUiPattern(uiExtension, property.getPattern(), null);
        OpenApiUiUtils.populateUiOptionsFromEnum(uiExtension, resolveEnumValues(property), this._mapper);
        OpenApiUiUtils.populateUiRequired(uiExtension, property.getRequired() != null && !property.getRequired().isEmpty());

        // Adicionar NUMERIC_FORMAT e defaults se o formato for "percent"
        if ("number".equals(openApiType) && "percent".equals(openApiFormat)) {
            if (!uiExtension.containsKey(FieldConfigProperties.NUMERIC_FORMAT.getValue())) {
                uiExtension.put(FieldConfigProperties.NUMERIC_FORMAT.getValue(), NumberFormatStyle.PERCENT.getValue());
            }
            OpenApiUiUtils.applyPercentDefaults(uiExtension);
        }
    }

    @SuppressWarnings("unchecked")
    private void publishArrayContract(Schema<?> property, Map<String, Object> uiExtension) {
        if (property == null || !"array".equals(schemaType(property))) {
            return;
        }

        if (!isObjectArray(property)) {
            return;
        }

        Map<String, Object> arrayConfig;
        Object existing = uiExtension.get("array");
        if (existing instanceof Map<?, ?> existingMap) {
            arrayConfig = (Map<String, Object>) existingMap;
        } else {
            arrayConfig = new LinkedHashMap<>();
            uiExtension.put("array", arrayConfig);
        }

        arrayConfig.putIfAbsent("itemType", "object");
        arrayConfig.putIfAbsent("mode", "cards");
        arrayConfig.putIfAbsent("deleteMode", "removeFromPayload");

        Integer minItems = property.getMinItems();
        if (minItems != null) {
            arrayConfig.putIfAbsent("minItems", minItems);
        }
        Integer maxItems = property.getMaxItems();
        if (maxItems != null) {
            arrayConfig.putIfAbsent("maxItems", maxItems);
        }

        String itemSchemaRef = itemSchemaRef(property);
        if (itemSchemaRef != null) {
            arrayConfig.putIfAbsent("itemSchemaRef", itemSchemaRef);
        }
    }

    private boolean isObjectArray(Schema<?> property) {
        if (property == null || property.getItems() == null) {
            return false;
        }
        Schema<?> items = property.getItems();
        return "object".equals(schemaType(items)) || itemSchemaRef(property) != null;
    }

    private String itemSchemaRef(Schema<?> property) {
        if (property == null || property.getItems() == null) {
            return null;
        }
        String ref = property.getItems().get$ref();
        return ref == null || ref.isBlank() ? null : ref;
    }

    private boolean isNumericItemType(String itemType) {
        if (itemType == null) return false;
        String normalized = itemType.toLowerCase(Locale.ROOT);
        return "number".equals(normalized) || "integer".equals(normalized);
    }

    private void applyRangeOneOfContract(
            Schema<?> property,
            String fieldName,
            String itemType,
            String itemFormat,
            Annotation[] annotations,
            Filterable.FilterOperation operation
    ) {
        if (property == null || property.getItems() == null) {
            return;
        }
        if (property.getOneOf() != null && !property.getOneOf().isEmpty()) {
            return;
        }

        String normalizedItemType = itemType == null ? "" : itemType.toLowerCase(Locale.ROOT);
        boolean isDateLike = "string".equals(normalizedItemType)
                && ("date".equals(itemFormat) || "date-time".equals(itemFormat));
        boolean isNumeric = isNumericItemType(normalizedItemType);
        if (!isDateLike && !isNumeric) {
            return;
        }

        boolean requireTwoBounds = operation == Filterable.FilterOperation.BETWEEN_EXCLUSIVE;

        org.praxisplatform.uischema.filter.range.CanonicalRangeSchema.apply(
                property, isDateLike, isMonetaryRange(fieldName, itemFormat, annotations), requireTwoBounds);
    }

    private boolean isRangeOperation(Filterable.FilterOperation operation) {
        return operation == Filterable.FilterOperation.BETWEEN
                || operation == Filterable.FilterOperation.BETWEEN_EXCLUSIVE
                || operation == Filterable.FilterOperation.NOT_BETWEEN
                || operation == Filterable.FilterOperation.OUTSIDE_RANGE;
    }

    private boolean isMonetaryRange(String fieldName, String itemFormat, Annotation[] annotations) {
        if ("currency".equalsIgnoreCase(itemFormat)) {
            return true;
        }
        UISchema uiSchema = ResolverUtils.getAnnotation(UISchema.class, annotations);
        if (uiSchema != null && (uiSchema.numericFormat() == NumericFormat.CURRENCY
                || uiSchema.preset() == UISchemaPreset.MONETARY_AMOUNT)) {
            return true;
        }
        String smart = OpenApiUiUtils.determineSmartControlTypeByFieldName(fieldName);
        return FieldControlType.CURRENCY_INPUT.getValue().equals(smart);
    }

    private boolean isPercentRange(String itemFormat, Annotation[] annotations) {
        if ("percent".equalsIgnoreCase(itemFormat)) {
            return true;
        }
        UISchema uiSchema = ResolverUtils.getAnnotation(UISchema.class, annotations);
        return uiSchema != null && (uiSchema.numericFormat() == NumericFormat.PERCENT
                || uiSchema.preset() == UISchemaPreset.PERCENTAGE_RATE);
    }

    /**
     * ETAPA 3: Aplica valores EXPLÍCITOS da anotação @UISchema
     * (valores definidos explicitamente pelo desenvolvedor)
     */
    private void applyUISchemaExplicitValues(Schema<?> property, UISchema annotation, Map<String, Object> uiExtension) {
        // Processar apenas valores NÃO padrão (explicitamente definidos)

        // ControlType explícito (diferente do padrão)
        if (annotation.controlType() != FieldControlType.AUTO) {
            uiExtension.put(FieldConfigProperties.CONTROL_TYPE.getValue(), annotation.controlType().getValue());
        }

        // DataType explícito (diferente do padrão)
        if (annotation.type() != FieldDataType.TEXT) {
            uiExtension.put(FieldConfigProperties.TYPE.getValue(), annotation.type().getValue());
        }

        // Strings não vazias
        if (!annotation.name().isEmpty()) {
            uiExtension.put(FieldConfigProperties.NAME.getValue(), annotation.name());
        }
        if (!annotation.label().isEmpty()) {
            uiExtension.put(FieldConfigProperties.LABEL.getValue(), annotation.label());
        }
        if (!annotation.description().isEmpty()) {
            // Expõe também no x-ui, além do Schema description
            uiExtension.put(FieldConfigProperties.DESCRIPTION.getValue(), annotation.description());
            try { if (property.getDescription() == null || property.getDescription().isEmpty()) property.setDescription(annotation.description()); } catch (Exception ignored) {}
        }
        if (!annotation.example().isEmpty()) {
            try { if (property.getExample() == null) property.setExample(annotation.example()); } catch (Exception ignored) {}
        }
        if (!annotation.placeholder().isEmpty()) {
            uiExtension.put(FieldConfigProperties.PLACEHOLDER.getValue(), annotation.placeholder());
        }
        if (!annotation.defaultValue().isEmpty()) {
            uiExtension.put(FieldConfigProperties.DEFAULT_VALUE.getValue(), annotation.defaultValue());
        }
        if (!annotation.group().isEmpty()) {
            uiExtension.put(FieldConfigProperties.GROUP.getValue(), annotation.group());
        }
        if (!annotation.width().isEmpty()) {
            uiExtension.put(FieldConfigProperties.WIDTH.getValue(), annotation.width());
        }
        if (annotation.isFlex()) {
            uiExtension.put(FieldConfigProperties.IS_FLEX.getValue(), true);
        }
        if (!annotation.displayOrientation().isEmpty()) {
            uiExtension.put(FieldConfigProperties.DISPLAY_ORIENTATION.getValue(), annotation.displayOrientation());
        }
        if (!annotation.icon().isEmpty()) {
            uiExtension.put(FieldConfigProperties.ICON.getValue(), annotation.icon());
            if (annotation.preset() != UISchemaPreset.NONE) {
                Object existingPresentation = uiExtension.get(FieldConfigProperties.PRESENTATION.getValue());
                if (existingPresentation instanceof Map<?, ?> rawPresentation) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> presentationMap = (Map<String, Object>) rawPresentation;
                    presentationMap.put("icon", annotation.icon());
                }
            }
        }
        if (!annotation.iconSize().isEmpty()) {
            uiExtension.put(FieldConfigProperties.ICON_SIZE.getValue(), annotation.iconSize());
        }
        if (!annotation.iconColor().isEmpty()) {
            uiExtension.put(FieldConfigProperties.ICON_COLOR.getValue(), annotation.iconColor());
        }
        if (!annotation.iconClass().isEmpty()) {
            uiExtension.put(FieldConfigProperties.ICON_CLASS.getValue(), annotation.iconClass());
        }
        if (!annotation.iconStyle().isEmpty()) {
            uiExtension.put(FieldConfigProperties.ICON_STYLE.getValue(), annotation.iconStyle());
        }
        if (!annotation.iconFontSize().isEmpty()) {
            uiExtension.put(FieldConfigProperties.ICON_FONT_SIZE.getValue(), annotation.iconFontSize());
        }
        if (!annotation.iconTrue().isEmpty()) {
            uiExtension.put(FieldConfigProperties.ICON_TRUE.getValue(), annotation.iconTrue());
        }
        if (!annotation.iconFalse().isEmpty()) {
            uiExtension.put(FieldConfigProperties.ICON_FALSE.getValue(), annotation.iconFalse());
        }
        if (!annotation.tone().isEmpty()) {
            uiExtension.put(FieldConfigProperties.TONE.getValue(), annotation.tone());
        }
        if (!annotation.toneTrue().isEmpty()) {
            uiExtension.put(FieldConfigProperties.TONE_TRUE.getValue(), annotation.toneTrue());
        }
        if (!annotation.toneFalse().isEmpty()) {
            uiExtension.put(FieldConfigProperties.TONE_FALSE.getValue(), annotation.toneFalse());
        }
        if (!annotation.labelTrue().isEmpty()) {
            uiExtension.put(FieldConfigProperties.LABEL_TRUE.getValue(), annotation.labelTrue());
        }
        if (!annotation.labelFalse().isEmpty()) {
            uiExtension.put(FieldConfigProperties.LABEL_FALSE.getValue(), annotation.labelFalse());
        }
        if (!annotation.helpText().isEmpty()) {
            uiExtension.put(FieldConfigProperties.HELP_TEXT.getValue(), annotation.helpText());
        }
        if (!annotation.hint().isEmpty()) {
            uiExtension.put(FieldConfigProperties.HINT.getValue(), annotation.hint());
        }
        if (!annotation.hiddenCondition().isEmpty()) {
            uiExtension.put(FieldConfigProperties.HIDDEN_CONDITION.getValue(), annotation.hiddenCondition());
        }
        if (!annotation.tooltipOnHover().isEmpty()) {
            uiExtension.put(FieldConfigProperties.TOOLTIP_ON_HOVER.getValue(), annotation.tooltipOnHover());
        }
        if (!annotation.valueField().isEmpty()) {
            uiExtension.put(FieldConfigProperties.VALUE_FIELD.getValue(), annotation.valueField());
        }
        if (!annotation.displayField().isEmpty()) {
            uiExtension.put(FieldConfigProperties.DISPLAY_FIELD.getValue(), annotation.displayField());
        }
        if (!annotation.endpoint().isEmpty()) {
            uiExtension.put(FieldConfigProperties.ENDPOINT.getValue(), annotation.endpoint());
        }
        if (!annotation.emptyOptionText().isEmpty()) {
            uiExtension.put(FieldConfigProperties.EMPTY_OPTION_TEXT.getValue(), annotation.emptyOptionText());
        }
        if (annotation.optionEnum() != null && annotation.optionEnum() != Void.class) {
            OpenApiUiUtils.populateUiOptionsFromEnumClass(uiExtension, annotation.optionEnum(), this._mapper);
        }
        if (annotation.optionItems() != null && annotation.optionItems().length > 0) {
            OpenApiUiUtils.populateUiOptionsFromAnnotationItems(
                    uiExtension,
                    annotation.optionItems(),
                    resolveOptionScalarSchemaType(property),
                    this._mapper
            );
        }
        if (!annotation.options().isEmpty()) {
            OpenApiUiUtils.populateUiOptionsFromString(uiExtension, annotation.options(), this._mapper);
        }
        boolean hasExplicitStaticOptions = (annotation.optionEnum() != null && annotation.optionEnum() != Void.class)
                || (annotation.optionItems() != null && annotation.optionItems().length > 0)
                || !annotation.options().isEmpty();
        if ("array".equals(schemaType(property)) && annotation.controlType() == FieldControlType.AUTO) {
            promoteArrayMultiSelectIfDefaulted(uiExtension, false);
        } else if (annotation.controlType() == FieldControlType.AUTO && hasExplicitStaticOptions) {
            promoteScalarSelectIfDefaulted(uiExtension);
        }
        if (!annotation.filter().isEmpty()) {
            uiExtension.put(FieldConfigProperties.FILTER.getValue(), annotation.filter());
        }
        if (!annotation.filterOptions().isEmpty()) {
            // Sem parser dedicado, manter string bruta (frontend pode interpretar)
            uiExtension.put(FieldConfigProperties.FILTER_OPTIONS.getValue(), annotation.filterOptions());
        }
        // Inteiros não zero
        if (annotation.order() != 0) {
            uiExtension.put(FieldConfigProperties.ORDER.getValue(), String.valueOf(annotation.order()));
        }
        if (annotation.debounceTime() != 0) {
            uiExtension.put(FieldConfigProperties.DEBOUNCE_TIME.getValue(), String.valueOf(annotation.debounceTime()));
        }
        if (annotation.minLength() != 0) {
            uiExtension.put(ValidationProperties.MIN_LENGTH.getValue(), String.valueOf(annotation.minLength()));
        }
        if (annotation.maxLength() != 0) {
            uiExtension.put(ValidationProperties.MAX_LENGTH.getValue(), String.valueOf(annotation.maxLength()));
        }

        // Booleanos explícitos (diferentes do padrão)
        if (annotation.disabled()) {
            uiExtension.put(FieldConfigProperties.DISABLED.getValue(), true);
        }
        if (annotation.readOnly()) {
            uiExtension.put(FieldConfigProperties.READ_ONLY.getValue(), true);
        }
        if (annotation.hidden()) {
            uiExtension.put(FieldConfigProperties.HIDDEN.getValue(), true);
        }
        // Context-specific visibility flags
        if (annotation.tableHidden()) {
            uiExtension.put(FieldConfigProperties.TABLE_HIDDEN.getValue(), true);
        }
        if (annotation.formHidden()) {
            uiExtension.put(FieldConfigProperties.FORM_HIDDEN.getValue(), true);
        }
        if (annotation.quickViewVisible()) {
            uiExtension.put(FieldConfigProperties.QUICK_VIEW_VISIBLE.getValue(), true);
        }
        if (annotation.quickViewOrder() > 0) {
            uiExtension.put(FieldConfigProperties.QUICK_VIEW_ORDER.getValue(), annotation.quickViewOrder());
        }
        applyFieldAccess(annotation, uiExtension);
        if (!annotation.editable()) { // padrão é true
            uiExtension.put(FieldConfigProperties.EDITABLE.getValue(), false);
        }
        if (!annotation.sortable()) { // padrão é true
            uiExtension.put(FieldConfigProperties.SORTABLE.getValue(), false);
        }
        if (annotation.multiple()) {
            uiExtension.put(FieldConfigProperties.MULTIPLE.getValue(), true);
        }
        if (annotation.filterable()) { // padrão é false
            uiExtension.put(FieldConfigProperties.FILTERABLE.getValue(), true);
        }
        if (annotation.inlineEditing()) {
            uiExtension.put(FieldConfigProperties.INLINE_EDITING.getValue(), true);
        }
        if (!annotation.validationMode().isEmpty()) {
            uiExtension.put(FieldConfigProperties.VALIDATION_MODE.getValue(), annotation.validationMode());
        }
        if (annotation.unique()) {
            uiExtension.put(FieldConfigProperties.UNIQUE.getValue(), true);
        }
        if (!annotation.mask().isEmpty()) {
            uiExtension.put(FieldConfigProperties.MASK.getValue(), annotation.mask());
        }
        if (!annotation.conditionalRequired().isEmpty()) {
            // Publica conditionalRequired nos espacos reconhecidos pelo contrato atual.
            Object condition = parseJsonLogicCondition(
                    annotation.conditionalRequired(),
                    FieldConfigProperties.CONDITIONAL_REQUIRED.getValue(),
                    true);
            uiExtension.put(FieldConfigProperties.CONDITIONAL_REQUIRED.getValue(), condition);
            uiExtension.put(ValidationProperties.CONDITIONAL_REQUIRED.getValue(), condition);
        }
        if (!annotation.viewOnlyStyle().isEmpty()) {
            uiExtension.put(FieldConfigProperties.VIEW_ONLY_STYLE.getValue(), annotation.viewOnlyStyle());
        }
        if (!annotation.validationTriggers().isEmpty()) {
            uiExtension.put(FieldConfigProperties.VALIDATION_TRIGGERS.getValue(), annotation.validationTriggers());
        }
        if (!annotation.conditionalDisplay().isEmpty()) {
            uiExtension.put(
                    FieldConfigProperties.CONDITIONAL_DISPLAY.getValue(),
                    parseJsonLogicCondition(
                            annotation.conditionalDisplay(),
                            FieldConfigProperties.CONDITIONAL_DISPLAY.getValue(),
                            true));
        }
        if (!annotation.conditionalReadOnly().isEmpty()) {
            uiExtension.put(
                    FieldConfigProperties.CONDITIONAL_READ_ONLY.getValue(),
                    parseJsonLogicCondition(
                            annotation.conditionalReadOnly(),
                            FieldConfigProperties.CONDITIONAL_READ_ONLY.getValue(),
                            true));
        }
        if (annotation.colSpan() != 0) {
            if (annotation.colSpan() < 1 || annotation.colSpan() > 12) {
                throw new IllegalArgumentException(
                        "@UISchema.colSpan must be 0 or between 1 and 12 (got " + annotation.colSpan() + ")");
            }
            uiExtension.put(FieldConfigProperties.COL_SPAN.getValue(), annotation.colSpan());
        }
        if (!annotation.dependsOn().isEmpty()) {
            putNestedExtraProperty(uiExtension, "optionSource.dependsOn", parseDependsOn(annotation.dependsOn()));
        }
        if (!annotation.dependentField().isEmpty()) {
            uiExtension.put(FieldConfigProperties.DEPENDENT_FIELD.getValue(), annotation.dependentField());
        }
        if (annotation.resetOnDependentChange()) {
            uiExtension.put(FieldConfigProperties.RESET_ON_DEPENDENT_CHANGE.getValue(), true);
        }
        if (!annotation.transformValueFunction().isEmpty()) {
            uiExtension.put(FieldConfigProperties.TRANSFORM_VALUE_FUNCTION.getValue(), annotation.transformValueFunction());
        }
        if (annotation.required()) {
            uiExtension.put(ValidationProperties.REQUIRED.getValue(), true);
        }
        // Mensagens explícitas de validação (bloqueiam as default)
        if (!annotation.requiredMessage().isEmpty()) {
            uiExtension.put(ValidationProperties.REQUIRED_MESSAGE.getValue(), annotation.requiredMessage());
        }
        if (!annotation.minLengthMessage().isEmpty()) {
            uiExtension.put(ValidationProperties.MIN_LENGTH_MESSAGE.getValue(), annotation.minLengthMessage());
        }
        if (!annotation.maxLengthMessage().isEmpty()) {
            uiExtension.put(ValidationProperties.MAX_LENGTH_MESSAGE.getValue(), annotation.maxLengthMessage());
        }

        // Pattern explícito (diferente do padrão CUSTOM)
        if (annotation.pattern() != ValidationPattern.CUSTOM) {
            String patternValue = annotation.pattern().getPattern();
            if (patternValue != null && !patternValue.isEmpty()) {
                uiExtension.put(ValidationProperties.PATTERN.getValue(), patternValue);
            }
        }
        if (!annotation.patternMessage().isEmpty()) {
            uiExtension.put(ValidationProperties.PATTERN_MESSAGE.getValue(), annotation.patternMessage());
        }
        if (!annotation.rangeMessage().isEmpty()) {
            uiExtension.put(ValidationProperties.RANGE_MESSAGE.getValue(), annotation.rangeMessage());
        }
        if (!annotation.customValidator().isEmpty()) {
            uiExtension.put(ValidationProperties.CUSTOM_VALIDATOR.getValue(), annotation.customValidator());
        }
        if (!annotation.asyncValidator().isEmpty()) {
            uiExtension.put(ValidationProperties.ASYNC_VALIDATOR.getValue(), annotation.asyncValidator());
        }
        if (annotation.minWords() > 0) {
            uiExtension.put(ValidationProperties.MIN_WORDS.getValue(), String.valueOf(annotation.minWords()));
        }
        // min/max explícitos da anotação
        if (!annotation.min().isEmpty()) {
            uiExtension.put(ValidationProperties.MIN.getValue(), annotation.min());
            if (!uiExtension.containsKey(FieldConfigProperties.NUMERIC_MIN.getValue())) {
                uiExtension.put(FieldConfigProperties.NUMERIC_MIN.getValue(), annotation.min());
            }
        }
        if (!annotation.max().isEmpty()) {
            uiExtension.put(ValidationProperties.MAX.getValue(), annotation.max());
            if (!uiExtension.containsKey(FieldConfigProperties.NUMERIC_MAX.getValue())) {
                uiExtension.put(FieldConfigProperties.NUMERIC_MAX.getValue(), annotation.max());
            }
        }

        // IconPosition explícito (diferente do padrão LEFT)
        if (annotation.iconPosition() != IconPosition.LEFT) {
            uiExtension.put(FieldConfigProperties.ICON_POSITION.getValue(), annotation.iconPosition().getValue());
        }

        // NumericFormat explicito (diferente do sentinela AUTO)
        if (annotation.numericFormat() != NumericFormat.AUTO) {
            uiExtension.put(FieldConfigProperties.NUMERIC_FORMAT.getValue(), annotation.numericFormat().getValue());
        }
        // DateGranularity explicito (diferente do sentinela AUTO)
        if (annotation.defaultGranularity() != null && annotation.defaultGranularity().isExplicit()) {
            uiExtension.put(
                    FieldConfigProperties.DEFAULT_GRANULARITY.getValue(),
                    annotation.defaultGranularity().getValue());
        }
        if (!annotation.numericStep().isEmpty()) {
            uiExtension.put(FieldConfigProperties.NUMERIC_STEP.getValue(), annotation.numericStep());
        }
        if (!annotation.numericMin().isEmpty()) {
            uiExtension.put(FieldConfigProperties.NUMERIC_MIN.getValue(), annotation.numericMin());
        }
        if (!annotation.numericMax().isEmpty()) {
            uiExtension.put(FieldConfigProperties.NUMERIC_MAX.getValue(), annotation.numericMax());
        }
        if (!annotation.numericMaxLength().isEmpty()) {
            uiExtension.put(FieldConfigProperties.NUMERIC_MAX_LENGTH.getValue(), annotation.numericMaxLength());
        }

        // Arquivos: tipos permitidos e tamanho máximo
        if (annotation.allowedFileTypes() != null && annotation.allowedFileTypes() != AllowedFileTypes.ALL) {
            uiExtension.put(ValidationProperties.ALLOWED_FILE_TYPES.getValue(), annotation.allowedFileTypes().getValue());
        }
        if (!annotation.maxFileSize().isEmpty()) {
            // Tentar parsear para Long; se falhar, armazenar como string
            try {
                Long size = Long.parseLong(annotation.maxFileSize());
                uiExtension.put(ValidationProperties.MAX_FILE_SIZE.getValue(), size);
            } catch (NumberFormatException nfe) {
                uiExtension.put(ValidationProperties.MAX_FILE_SIZE.getValue(), annotation.maxFileSize());
            }
        }
    }

    private void applyFieldAccess(UISchema annotation, Map<String, Object> uiExtension) {
        List<String> visibleForAuthorities = normalizeAuthorityList(annotation.visibleForAuthorities());
        List<String> editableForAuthorities = normalizeAuthorityList(annotation.editableForAuthorities());
        String reason = annotation.fieldAccessReason() == null ? "" : annotation.fieldAccessReason().trim();

        if (visibleForAuthorities.isEmpty() && editableForAuthorities.isEmpty() && reason.isEmpty()) {
            return;
        }

        Map<String, Object> fieldAccess = new LinkedHashMap<>();
        if (!visibleForAuthorities.isEmpty()) {
            fieldAccess.put("visibleForAuthorities", visibleForAuthorities);
        }
        if (!editableForAuthorities.isEmpty()) {
            fieldAccess.put("editableForAuthorities", editableForAuthorities);
        }
        if (!reason.isEmpty()) {
            fieldAccess.put("reason", reason);
        }
        uiExtension.put(FieldConfigProperties.FIELD_ACCESS.getValue(), fieldAccess);
    }

    private List<String> normalizeAuthorityList(String[] authorities) {
        if (authorities == null || authorities.length == 0) {
            return List.of();
        }

        return Arrays.stream(authorities)
                .filter(authority -> authority != null && !authority.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
    }

    /**
     * ETAPA 4: Processa anotações Jakarta Validation
     */
    private void processJakartaValidationAnnotations(Schema<?> property, Annotation[] annotations, Map<String, Object> uiExtension) {
        // Reutilizar a lógica existente do processStandardAnnotations
        for (Annotation annotation : annotations) {
            String annotationType = annotation.annotationType().getSimpleName();

            switch (annotationType) {
                case "NotNull":
                case "NotEmpty":
                case "NotBlank":
                    OpenApiUiUtils.populateUiRequired(uiExtension, true);
                    break;

                case "Size":
                    processSizeAnnotation(annotation, uiExtension);
                    break;

                case "Min":
                    processMinAnnotation(annotation, uiExtension);
                    break;

                case "Max":
                    processMaxAnnotation(annotation, uiExtension);
                    break;

                case "DecimalMin":
                    processDecimalMinAnnotation(annotation, uiExtension);
                    break;

                case "DecimalMax":
                    processDecimalMaxAnnotation(annotation, uiExtension);
                    break;

                case "Pattern":
                    processPatternAnnotation(annotation, uiExtension);
                    break;

                case "Email":
                    if (!uiExtension.containsKey(FieldConfigProperties.CONTROL_TYPE.getValue())) {
                        uiExtension.put(FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.EMAIL_INPUT.getValue());
                    }
                    break;

                case "AssertTrue":
                case "AssertFalse":
                    if (!uiExtension.containsKey(FieldConfigProperties.CONTROL_TYPE.getValue())) {
                        uiExtension.put(FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.CHECKBOX.getValue());
                    }
                    break;

                case "Past":
                case "PastOrPresent":
                case "Future":
                case "FutureOrPresent":
                    processTemporal(annotation, annotationType, uiExtension);
                    break;

                case "Positive":
                case "PositiveOrZero":
                    processPositiveAnnotation(annotationType, uiExtension);
                    break;

                case "Negative":
                case "NegativeOrZero":
                    processNegativeAnnotation(annotationType, uiExtension);
                    break;

                case "Digits":
                    processDigitsAnnotation(annotation, uiExtension);
                    break;
                }
        }
    }

    private void applyValuePresentation(
            Schema<?> property,
            UISchema annotation,
            Map<String, Object> uiExtension
    ) {
        if (uiExtension.containsKey(FieldConfigProperties.VALUE_PRESENTATION.getValue())) {
            return;
        }

        String resolvedType = inferValuePresentationType(property, annotation, uiExtension);
        if (resolvedType == null || resolvedType.isBlank()) {
            return;
        }

        Map<String, Object> valuePresentation = new LinkedHashMap<>();
        valuePresentation.put(FieldConfigProperties.TYPE.getValue(), resolvedType);
        String numericFormat = asTrimmedString(uiExtension.get(FieldConfigProperties.NUMERIC_FORMAT.getValue()));
        boolean isYearFormat = "year".equalsIgnoreCase(numericFormat)
                || (annotation != null && annotation.numericFormat() == NumericFormat.YEAR);
        boolean useGroupingDisabled = Boolean.FALSE.equals(uiExtension.get(FieldConfigProperties.USE_GROUPING.getValue()));
        if ("number".equals(resolvedType) && (isYearFormat || useGroupingDisabled)) {
            Map<String, Object> numberConfig = new LinkedHashMap<>();
            numberConfig.put("useGrouping", false);
            if (isYearFormat) {
                numberConfig.put("defaultPrecision", 0);
            }
            valuePresentation.put("number", numberConfig);
        }
        uiExtension.put(FieldConfigProperties.VALUE_PRESENTATION.getValue(), valuePresentation);
    }

    private String inferValuePresentationType(
            Schema<?> property,
            UISchema annotation,
            Map<String, Object> uiExtension
    ) {
        String controlType = asTrimmedString(uiExtension.get(FieldConfigProperties.CONTROL_TYPE.getValue()));
        if (controlType != null && !isScalarPresentationControlType(controlType)) {
            return null;
        }

        String openApiType = schemaType(property);
        if ("array".equalsIgnoreCase(openApiType) || "object".equalsIgnoreCase(openApiType)) {
            return null;
        }

        String numericFormat = asTrimmedString(uiExtension.get(FieldConfigProperties.NUMERIC_FORMAT.getValue()));
        if ("percent".equalsIgnoreCase(numericFormat) || "fraction".equalsIgnoreCase(numericFormat)) {
            return "percentage";
        }
        if ("currency".equalsIgnoreCase(numericFormat)) {
            return "currency";
        }
        if (asTrimmedString(uiExtension.get(FieldConfigProperties.CURRENCY.getValue())) != null) {
            return "currency";
        }
        if ("year".equalsIgnoreCase(numericFormat)) {
            return "number";
        }
        if (Boolean.FALSE.equals(uiExtension.get(FieldConfigProperties.USE_GROUPING.getValue()))
                && ("integer".equalsIgnoreCase(openApiType) || "number".equalsIgnoreCase(openApiType))) {
            return "number";
        }

        if (isCurrencyControlType(controlType)) {
            return "currency";
        }
        if (isDateTimeControlType(controlType)) {
            return "datetime";
        }
        if (isDateControlType(controlType)) {
            return "date";
        }
        if (isTimeControlType(controlType)) {
            return "time";
        }

        String openApiFormat = property != null ? asTrimmedString(property.getFormat()) : null;
        if ("date-time".equalsIgnoreCase(openApiFormat)) {
            return "datetime";
        }
        if ("date".equalsIgnoreCase(openApiFormat)) {
            return "date";
        }
        if ("time".equalsIgnoreCase(openApiFormat)) {
            return "time";
        }
        if ("currency".equalsIgnoreCase(openApiFormat)) {
            return "currency";
        }
        if ("percent".equalsIgnoreCase(openApiFormat)) {
            return "percentage";
        }

        String dataType = asTrimmedString(uiExtension.get(FieldConfigProperties.TYPE.getValue()));
        if ("boolean".equalsIgnoreCase(dataType)) {
            return "boolean";
        }
        if ("number".equalsIgnoreCase(dataType)) {
            return "number";
        }
        if ("date".equalsIgnoreCase(dataType)) {
            return "date";
        }
        if ("text".equalsIgnoreCase(dataType)) {
            return null;
        }

        if ("boolean".equalsIgnoreCase(openApiType)) {
            return "boolean";
        }
        if ("number".equalsIgnoreCase(openApiType) || "integer".equalsIgnoreCase(openApiType)) {
            return "number";
        }

        if (annotation != null && (annotation.numericFormat() == NumericFormat.PERCENT
                || annotation.numericFormat() == NumericFormat.FRACTION
                || annotation.preset() == UISchemaPreset.PERCENTAGE_RATE)) {
            return "percentage";
        }
        if (annotation != null && annotation.numericFormat() == NumericFormat.YEAR) {
            return "number";
        }
        if (annotation != null && (annotation.numericFormat() == NumericFormat.CURRENCY
                || annotation.preset() == UISchemaPreset.MONETARY_AMOUNT)) {
            return "currency";
        }

        return null;
    }

    private String asTrimmedString(Object value) {
        if (value == null) {
            return null;
        }
        String token = String.valueOf(value).trim();
        return token.isEmpty() ? null : token;
    }

    private boolean isCurrencyControlType(String controlType) {
        return FieldControlType.CURRENCY_INPUT.getValue().equals(controlType)
                || FieldControlType.PRICE_RANGE.getValue().equals(controlType)
                || FieldControlType.INLINE_CURRENCY.getValue().equals(controlType)
                || FieldControlType.INLINE_CURRENCY_RANGE.getValue().equals(controlType);
    }

    private boolean isDateControlType(String controlType) {
        return FieldControlType.DATE_PICKER.getValue().equals(controlType)
                || "dateInput".equals(controlType)
                || "date".equals(controlType)
                || FieldControlType.DATE_RANGE.getValue().equals(controlType)
                || FieldControlType.INLINE_DATE.getValue().equals(controlType)
                || FieldControlType.INLINE_DATE_RANGE.getValue().equals(controlType)
                || FieldControlType.INLINE_PERIOD_RANGE.getValue().equals(controlType)
                || FieldControlType.INLINE_YEAR_RANGE.getValue().equals(controlType)
                || FieldControlType.INLINE_MONTH_RANGE.getValue().equals(controlType)
                || "month".equals(controlType)
                || "week".equals(controlType)
                || "year".equals(controlType);
    }

    private boolean isDateTimeControlType(String controlType) {
        return FieldControlType.DATE_TIME_PICKER.getValue().equals(controlType)
                || "dateTime".equals(controlType)
                || "dateTimeLocal".equals(controlType)
                || FieldControlType.DATE_TIME_RANGE.getValue().equals(controlType);
    }

    private boolean isTimeControlType(String controlType) {
        return FieldControlType.TIME_PICKER.getValue().equals(controlType)
                || FieldControlType.INLINE_TIME.getValue().equals(controlType)
                || FieldControlType.INLINE_TIME_RANGE.getValue().equals(controlType)
                || "time".equals(controlType)
                || "timeRange".equals(controlType);
    }

    private boolean isScalarPresentationControlType(String controlType) {
        if (controlType == null) {
            return true;
        }

        return FieldControlType.INPUT.getValue().equals(controlType)
                || FieldControlType.TEXTAREA.getValue().equals(controlType)
                || FieldControlType.NUMERIC_TEXT_BOX.getValue().equals(controlType)
                || FieldControlType.CURRENCY_INPUT.getValue().equals(controlType)
                || FieldControlType.DATE_INPUT.getValue().equals(controlType)
                || FieldControlType.DATE_PICKER.getValue().equals(controlType)
                || FieldControlType.DATE_TIME_PICKER.getValue().equals(controlType)
                || FieldControlType.DATETIME_LOCAL_INPUT.getValue().equals(controlType)
                || FieldControlType.TIME_PICKER.getValue().equals(controlType)
                || FieldControlType.MONTH_INPUT.getValue().equals(controlType)
                || FieldControlType.WEEK_INPUT.getValue().equals(controlType)
                || FieldControlType.YEAR_INPUT.getValue().equals(controlType)
                || FieldControlType.EMAIL_INPUT.getValue().equals(controlType)
                || FieldControlType.URL_INPUT.getValue().equals(controlType)
                || FieldControlType.PASSWORD.getValue().equals(controlType)
                || FieldControlType.PHONE.getValue().equals(controlType)
                || FieldControlType.CPF_CNPJ_INPUT.getValue().equals(controlType)
                || FieldControlType.COLOR_INPUT.getValue().equals(controlType)
                || FieldControlType.COLOR_PICKER.getValue().equals(controlType)
                || FieldControlType.CHECKBOX.getValue().equals(controlType)
                || FieldControlType.TOGGLE.getValue().equals(controlType)
                || FieldControlType.INLINE_INPUT.getValue().equals(controlType)
                || FieldControlType.INLINE_PHONE.getValue().equals(controlType)
                || FieldControlType.INLINE_NUMBER.getValue().equals(controlType)
                || FieldControlType.INLINE_CURRENCY.getValue().equals(controlType)
                || FieldControlType.INLINE_DATE.getValue().equals(controlType)
                || FieldControlType.INLINE_TIME.getValue().equals(controlType)
                || FieldControlType.INLINE_TOGGLE.getValue().equals(controlType);
    }

    private boolean isTextualInputControlType(String controlType) {
        if (controlType == null) {
            return false;
        }

        return FieldControlType.INPUT.getValue().equals(controlType)
                || FieldControlType.INLINE_INPUT.getValue().equals(controlType)
                || FieldControlType.INLINE_PHONE.getValue().equals(controlType)
                || FieldControlType.TEXTAREA.getValue().equals(controlType)
                || FieldControlType.SEARCH_INPUT.getValue().equals(controlType)
                || FieldControlType.EMAIL_INPUT.getValue().equals(controlType)
                || FieldControlType.URL_INPUT.getValue().equals(controlType)
                || FieldControlType.PASSWORD.getValue().equals(controlType)
                || FieldControlType.PHONE.getValue().equals(controlType)
                || FieldControlType.CPF_CNPJ_INPUT.getValue().equals(controlType)
                || FieldControlType.COLOR_INPUT.getValue().equals(controlType)
                || FieldControlType.COLOR_PICKER.getValue().equals(controlType);
    }

    private boolean isNumericInputControlType(String controlType) {
        if (controlType == null) {
            return false;
        }

        return FieldControlType.NUMERIC_TEXT_BOX.getValue().equals(controlType)
                || FieldControlType.INLINE_NUMBER.getValue().equals(controlType);
    }

    /**
     * ETAPA 5: Aplica extraProperties (precedência MÁXIMA)
     */
    private void applyExtraProperties(
            UISchema annotation,
            Map<String, Object> uiExtension,
            Set<UiConditionEffect> uiWhenEffects,
            String fieldName
    ) {
        if (annotation.extraProperties() != null && annotation.extraProperties().length > 0) {
            String fieldLabel = (fieldName == null || fieldName.isBlank()) ? "<unnamed>" : fieldName.trim();
            for (ExtensionProperty p : annotation.extraProperties()) {
                String rawKey = p.name() != null ? p.name().trim() : null;
                assertNoUiWhenExtraPropertyConflict(rawKey, uiWhenEffects, fieldLabel);
                Object parsedValue = parseXuiExtraPropertyValue(p.name(), p.value());
                String key = rawKey;
                // extraProperties sobrescreve TUDO (precedência máxima)
                if (key != null && key.contains(".")) {
                    putNestedExtraProperty(uiExtension, key, parsedValue);
                    continue;
                }
                if (FieldConfigProperties.PRESENTATION.getValue().equals(key)
                        && parsedValue instanceof Map<?, ?> incomingMap
                        && uiExtension.get(key) instanceof Map<?, ?> existingMap) {
                    uiExtension.put(key, mergePresentationMaps(existingMap, incomingMap));
                    continue;
                }
                if (FieldConfigProperties.INLINE_QUICK_PRESETS.getValue().equals(key)
                        && parsedValue instanceof Map<?, ?> incomingMap
                        && uiExtension.get(key) instanceof Map<?, ?> existingMap) {
                    uiExtension.put(key, mergeStringKeyMaps(existingMap, incomingMap));
                    continue;
                }
                if (FieldConfigProperties.INLINE_OVERLAY.getValue().equals(key)
                        && parsedValue instanceof Map<?, ?> incomingMap
                        && uiExtension.get(key) instanceof Map<?, ?> existingMap) {
                    uiExtension.put(key, mergeInlineOverlayMaps(existingMap, incomingMap));
                    continue;
                }
                uiExtension.put(key, parsedValue);
            }
        }
    }

    private void assertNoUiWhenExtraPropertyConflict(
            String rawKey,
            Set<UiConditionEffect> uiWhenEffects,
            String fieldLabel
    ) {
        if (rawKey == null || rawKey.isEmpty() || uiWhenEffects == null || uiWhenEffects.isEmpty()) {
            return;
        }
        UiConditionEffect conflicting = switch (rawKey) {
            case "conditionalDisplay" -> UiConditionEffect.DISPLAY;
            case "conditionalRequired", "validation.conditionalRequired" -> UiConditionEffect.REQUIRED;
            case "conditionalReadOnly" -> UiConditionEffect.READ_ONLY;
            default -> null;
        };
        if (conflicting != null && uiWhenEffects.contains(conflicting)) {
            throw new IllegalArgumentException(
                    "Field '" + fieldLabel + "' cannot declare both @UiWhen(effects = "
                            + conflicting + ") and @UISchema.extraProperties('" + rawKey + "').");
        }
    }

    private void applyDomainGovernance(Schema<?> property, Annotation[] annotations) {
        DomainGovernance governance = ResolverUtils.getAnnotation(DomainGovernance.class, annotations);
        org.praxisplatform.uischema.annotation.DomainLineage lineage =
                ResolverUtils.getAnnotation(org.praxisplatform.uischema.annotation.DomainLineage.class, annotations);
        if (governance == null && lineage == null) {
            return;
        }

        if (property.getExtensions() == null) {
            property.setExtensions(new HashMap<>());
        }
        com.fasterxml.jackson.databind.node.ObjectNode governanceNode = lineage != null
                ? org.praxisplatform.uischema.schema.DomainLineageResolver.resolve(lineage, governance, null).effectiveGovernance()
                : org.praxisplatform.uischema.schema.DomainLineageResolver.toGovernanceNode(governance);
        if (governanceNode != null) {
            property.getExtensions().put(
                    DOMAIN_GOVERNANCE_EXTENSION_NAME,
                    org.praxisplatform.uischema.schema.DomainLineageResolver.toExtensionMap(governanceNode)
            );
        }
    }

    private void applyUiFormat(Schema<?> property, Annotation[] annotations) {
        List<UiFormat> formats = ResolverUtils.getAnnotationsInPrecedenceOrder(UiFormat.class, annotations);
        if (formats.isEmpty()) {
            return;
        }

        Map<String, Object> formatUpdates = new LinkedHashMap<>();
        for (UiFormat format : formats) {
            String locale = asTrimmedString(format.locale());
            if (locale != null) {
                formatUpdates.put(FieldConfigProperties.LOCALE.getValue(), locale);
            }
            String displayFormat = asTrimmedString(format.displayFormat());
            if (displayFormat != null) {
                formatUpdates.put(FieldConfigProperties.DISPLAY_FORMAT.getValue(), displayFormat);
            }
            String currency = asTrimmedString(format.currency());
            if (currency != null) {
                formatUpdates.put(FieldConfigProperties.CURRENCY.getValue(), currency);
            }
            if (format.currencyPosition().isExplicit()) {
                formatUpdates.put(FieldConfigProperties.CURRENCY_POSITION.getValue(), format.currencyPosition().wireValue());
            }
            Boolean showCurrencySymbol = format.showCurrencySymbol().toBoolean();
            if (showCurrencySymbol != null) {
                formatUpdates.put(FieldConfigProperties.SHOW_CURRENCY_SYMBOL.getValue(), showCurrencySymbol);
            }
            int decimalPlaces = format.decimalPlaces();
            if (decimalPlaces < -1) {
                throw new IllegalArgumentException(
                        "@UiFormat.decimalPlaces must be -1 (unset) or >= 0 (got " + decimalPlaces + ").");
            }
            if (decimalPlaces >= 0) {
                formatUpdates.put(FieldConfigProperties.DECIMAL_PLACES.getValue(), decimalPlaces);
            }
            Boolean allowNegative = format.allowNegative().toBoolean();
            if (allowNegative != null) {
                formatUpdates.put(FieldConfigProperties.ALLOW_NEGATIVE.getValue(), allowNegative);
            }
            if (!format.useGrouping()) {
                formatUpdates.put(FieldConfigProperties.USE_GROUPING.getValue(), false);
            }
        }

        if (formatUpdates.isEmpty()) {
            return;
        }
        Map<String, Object> uiExtension = getUIExtensionMap(property);
        if (property.getName() != null) {
            OpenApiUiUtils.populateUiName(uiExtension, property.getName());
            OpenApiUiUtils.populateUiLabel(uiExtension, property.getTitle(), property.getName());
        }
        uiExtension.putAll(formatUpdates);
    }

    private void applyUiRange(Schema<?> property, Annotation[] annotations) {
        List<UiRange> ranges = ResolverUtils.getAnnotationsInPrecedenceOrder(UiRange.class, annotations);
        if (ranges.isEmpty()) {
            return;
        }

        Map<String, Object> rangeUpdates = new LinkedHashMap<>();
        BigDecimal effectiveMinDistance = null;
        BigDecimal effectiveMaxDistance = null;
        Set<String> effectiveOperatorModes = null;
        Boolean effectiveShowOperatorModes = null;
        List<Map<String, Object>> effectiveMarks = null;
        Boolean effectiveShowMarks = null;

        for (UiRange range : ranges) {
            String panelTitle = asTrimmedString(range.panelTitle());
            if (panelTitle != null) {
                rangeUpdates.put(FieldConfigProperties.INLINE_PANEL_TITLE.getValue(), panelTitle);
            }
            String panelIcon = asTrimmedString(range.panelIcon());
            if (panelIcon != null) {
                rangeUpdates.put(FieldConfigProperties.INLINE_PANEL_ICON.getValue(), panelIcon);
            }
            String panelIconColor = asTrimmedString(range.panelIconColor());
            if (panelIconColor != null) {
                rangeUpdates.put(FieldConfigProperties.INLINE_PANEL_ICON_COLOR.getValue(), panelIconColor);
            }
            if (range.showAnchors().isExplicit()) {
                rangeUpdates.put(FieldConfigProperties.SHOW_ANCHORS.getValue(), range.showAnchors().wireValue());
            }
            if (range.showTicks().isExplicit()) {
                rangeUpdates.put(FieldConfigProperties.SHOW_TICKS.getValue(), range.showTicks().wireValue());
            }
            Boolean showInlineInputs = range.showInlineInputs().toBoolean();
            if (showInlineInputs != null) {
                rangeUpdates.put(FieldConfigProperties.SHOW_INLINE_INPUTS.getValue(), showInlineInputs);
            }
            Boolean discrete = range.discrete().toBoolean();
            if (discrete != null) {
                rangeUpdates.put(FieldConfigProperties.DISCRETE.getValue(), discrete);
            }

            BigDecimal sliderStep = parseOptionalRangeNumber(range.sliderStep(), "@UiRange.sliderStep");
            if (sliderStep != null) {
                if (sliderStep.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new IllegalArgumentException("@UiRange.sliderStep must be > 0 (got " + sliderStep + ").");
                }
                rangeUpdates.put(FieldConfigProperties.SLIDER_STEP.getValue(), sliderStep);
            }
            BigDecimal shiftStep = parseOptionalRangeNumber(range.shiftStep(), "@UiRange.shiftStep");
            if (shiftStep != null) {
                if (shiftStep.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new IllegalArgumentException("@UiRange.shiftStep must be > 0 (got " + shiftStep + ").");
                }
                rangeUpdates.put(FieldConfigProperties.SHIFT_STEP.getValue(), shiftStep);
            }
            BigDecimal minDistance = parseOptionalRangeNumber(range.minDistance(), "@UiRange.minDistance");
            if (minDistance != null) {
                if (minDistance.compareTo(BigDecimal.ZERO) < 0) {
                    throw new IllegalArgumentException("@UiRange.minDistance must be >= 0 (got " + minDistance + ").");
                }
                effectiveMinDistance = minDistance;
                rangeUpdates.put(FieldConfigProperties.MIN_DISTANCE.getValue(), minDistance);
            }
            BigDecimal maxDistance = parseOptionalRangeNumber(range.maxDistance(), "@UiRange.maxDistance");
            if (maxDistance != null) {
                if (maxDistance.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new IllegalArgumentException("@UiRange.maxDistance must be > 0 (got " + maxDistance + ").");
                }
                effectiveMaxDistance = maxDistance;
                rangeUpdates.put(FieldConfigProperties.MAX_DISTANCE.getValue(), maxDistance);
            }
            Boolean requireTwoBounds = range.requireTwoBounds().toBoolean();
            if (requireTwoBounds != null) {
                rangeUpdates.put(FieldConfigProperties.REQUIRE_TWO_BOUNDS.getValue(), requireTwoBounds);
            }

            String inputMinLabel = asTrimmedString(range.inputMinLabel());
            if (inputMinLabel != null) {
                rangeUpdates.put(FieldConfigProperties.INPUT_MIN_LABEL.getValue(), inputMinLabel);
            }
            String inputMaxLabel = asTrimmedString(range.inputMaxLabel());
            if (inputMaxLabel != null) {
                rangeUpdates.put(FieldConfigProperties.INPUT_MAX_LABEL.getValue(), inputMaxLabel);
            }
            String inputExactLabel = asTrimmedString(range.inputExactLabel());
            if (inputExactLabel != null) {
                rangeUpdates.put(FieldConfigProperties.INPUT_EXACT_LABEL.getValue(), inputExactLabel);
            }
            String startLabel = asTrimmedString(range.startLabel());
            if (startLabel != null) {
                rangeUpdates.put(FieldConfigProperties.START_LABEL.getValue(), startLabel);
            }
            String endLabel = asTrimmedString(range.endLabel());
            if (endLabel != null) {
                rangeUpdates.put(FieldConfigProperties.END_LABEL.getValue(), endLabel);
            }

            Set<String> operatorModes = new LinkedHashSet<>();
            if (range.operatorModes() != null) {
                for (RangeOperatorMode mode : range.operatorModes()) {
                    if (mode != null && mode.isExplicit()) {
                        operatorModes.add(mode.wireValue());
                    }
                }
            }
            if (range.showOperatorModes() == org.praxisplatform.uischema.annotation.UiBoolean.FALSE && !operatorModes.isEmpty()) {
                throw new IllegalArgumentException(
                        "@UiRange cannot declare showOperatorModes = FALSE together with non-empty operatorModes.");
            }
            if (!operatorModes.isEmpty()) {
                effectiveOperatorModes = operatorModes;
                effectiveShowOperatorModes = null;
            } else if (range.showOperatorModes().toBoolean() != null) {
                effectiveShowOperatorModes = range.showOperatorModes().toBoolean();
                if (Boolean.FALSE.equals(effectiveShowOperatorModes)) {
                    effectiveOperatorModes = null;
                }
            }

            if (range.defaultOperatorMode() != null && range.defaultOperatorMode().isExplicit()) {
                rangeUpdates.put(FieldConfigProperties.DEFAULT_OPERATOR_MODE.getValue(), range.defaultOperatorMode().wireValue());
            }

            if (range.presets() != null && range.presets().length > 0) {
                List<Map<String, Object>> serializedPresets = new ArrayList<>();
                for (int index = 0; index < range.presets().length; index++) {
                    UiRangePreset preset = range.presets()[index];
                    String presetPath = "@UiRange.presets[" + index + "]";
                    String label = asTrimmedString(preset.label());
                    if (label == null) {
                        throw new IllegalArgumentException(presetPath + ".label must not be blank.");
                    }
                    BigDecimal min = parseOptionalRangeNumber(preset.min(), presetPath + ".min");
                    BigDecimal max = parseOptionalRangeNumber(preset.max(), presetPath + ".max");
                    BigDecimal value = parseOptionalRangeNumber(preset.value(), presetPath + ".value");
                    if (value != null && (min != null || max != null)) {
                        throw new IllegalArgumentException(
                                presetPath + ".value cannot be combined with min or max.");
                    }
                    if (min == null && max == null && value == null) {
                        throw new IllegalArgumentException(
                                presetPath + " must declare at least one bound (min, max, or value).");
                    }
                    if (min != null && max != null && min.compareTo(max) > 0) {
                        throw new IllegalArgumentException(
                                presetPath + ".min (" + min + ") cannot exceed max (" + max + ").");
                    }
                    Map<String, Object> presetMap = new LinkedHashMap<>();
                    String id = asTrimmedString(preset.id());
                    if (id != null) {
                        presetMap.put("id", id);
                    }
                    presetMap.put("label", label);
                    String icon = asTrimmedString(preset.icon());
                    if (icon != null) {
                        presetMap.put("icon", icon);
                    }
                    if (min != null) {
                        presetMap.put("min", min);
                    }
                    if (max != null) {
                        presetMap.put("max", max);
                    }
                    if (value != null) {
                        presetMap.put("value", value);
                    }
                    String resolvedMode = resolvePresetMode(preset.mode(), min, max, value);
                    if (resolvedMode != null) {
                        presetMap.put("mode", resolvedMode);
                    }
                    serializedPresets.add(presetMap);
                }
                rangeUpdates.put(FieldConfigProperties.QUICK_PRESETS.getValue(), serializedPresets);
            }

            Boolean quickPresetsAuto = range.quickPresetsAuto().toBoolean();
            if (quickPresetsAuto != null) {
                rangeUpdates.put(FieldConfigProperties.QUICK_PRESETS_AUTO.getValue(), quickPresetsAuto);
            }

            boolean hasMarks = range.marks() != null && range.marks().length > 0;
            if (range.showMarks() == org.praxisplatform.uischema.annotation.UiBoolean.FALSE && hasMarks) {
                throw new IllegalArgumentException(
                        "@UiRange cannot declare showMarks = FALSE together with non-empty marks.");
            }
            if (hasMarks) {
                List<Map<String, Object>> serializedMarks = new ArrayList<>();
                for (int index = 0; index < range.marks().length; index++) {
                    UiRangeMark mark = range.marks()[index];
                    String markPath = "@UiRange.marks[" + index + "]";
                    BigDecimal markValue = parseRequiredRangeNumber(mark.value(), markPath + ".value");
                    Map<String, Object> markMap = new LinkedHashMap<>();
                    markMap.put("value", markValue);
                    String markLabel = asTrimmedString(mark.label());
                    if (markLabel != null) {
                        markMap.put("label", markLabel);
                    }
                    if (mark.tone() != null && mark.tone().isExplicit()) {
                        markMap.put("tone", mark.tone().wireValue());
                    }
                    if (mark.disabled()) {
                        markMap.put("disabled", Boolean.TRUE);
                    }
                    serializedMarks.add(markMap);
                }
                effectiveMarks = serializedMarks;
                effectiveShowMarks = null;
            } else if (range.showMarks().toBoolean() != null) {
                effectiveShowMarks = range.showMarks().toBoolean();
                if (Boolean.FALSE.equals(effectiveShowMarks)) {
                    effectiveMarks = null;
                }
            }

            if (range.semanticBands() != null && range.semanticBands().length > 0) {
                List<Map<String, Object>> serializedBands = new ArrayList<>();
                for (int index = 0; index < range.semanticBands().length; index++) {
                    UiRangeBand band = range.semanticBands()[index];
                    String bandPath = "@UiRange.semanticBands[" + index + "]";
                    BigDecimal start = parseRequiredRangeNumber(band.start(), bandPath + ".start");
                    BigDecimal end = parseRequiredRangeNumber(band.end(), bandPath + ".end");
                    if (start.compareTo(end) >= 0) {
                        throw new IllegalArgumentException(
                                bandPath + ".start (" + start + ") must be strictly less than end (" + end + ").");
                    }
                    Map<String, Object> bandMap = new LinkedHashMap<>();
                    bandMap.put("start", start);
                    bandMap.put("end", end);
                    String bandLabel = asTrimmedString(band.label());
                    if (bandLabel != null) {
                        bandMap.put("label", bandLabel);
                    }
                    if (band.tone() != null && band.tone().isExplicit()) {
                        bandMap.put("tone", band.tone().wireValue());
                    }
                    String color = asTrimmedString(band.color());
                    if (color != null) {
                        bandMap.put("color", color);
                    }
                    serializedBands.add(bandMap);
                }
                rangeUpdates.put(FieldConfigProperties.SEMANTIC_BANDS.getValue(), serializedBands);
            }
        }

        if (effectiveMinDistance != null && effectiveMaxDistance != null
                && effectiveMinDistance.compareTo(effectiveMaxDistance) > 0) {
            throw new IllegalArgumentException(
                    "@UiRange.minDistance (" + effectiveMinDistance
                            + ") cannot exceed maxDistance (" + effectiveMaxDistance + ").");
        }
        if (effectiveOperatorModes != null && !effectiveOperatorModes.isEmpty()) {
            rangeUpdates.put(FieldConfigProperties.OPERATOR_MODES.getValue(), List.copyOf(effectiveOperatorModes));
        } else if (effectiveShowOperatorModes != null) {
            rangeUpdates.put(FieldConfigProperties.OPERATOR_MODES.getValue(), effectiveShowOperatorModes);
        }
        if (effectiveMarks != null && !effectiveMarks.isEmpty()) {
            rangeUpdates.put(FieldConfigProperties.MARKS.getValue(), effectiveMarks);
        } else if (effectiveShowMarks != null) {
            rangeUpdates.put(FieldConfigProperties.MARKS.getValue(), effectiveShowMarks);
        }

        if (rangeUpdates.isEmpty()) {
            return;
        }
        Map<String, Object> uiExtension = getUIExtensionMap(property);
        if (property.getName() != null) {
            OpenApiUiUtils.populateUiName(uiExtension, property.getName());
            OpenApiUiUtils.populateUiLabel(uiExtension, property.getTitle(), property.getName());
        }
        uiExtension.putAll(rangeUpdates);
    }

    private String resolvePresetMode(RangeOperatorMode explicitMode, BigDecimal min, BigDecimal max, BigDecimal value) {
        if (explicitMode != null && explicitMode.isExplicit()) {
            return explicitMode.wireValue();
        }
        if (min != null && max != null) {
            return min.compareTo(max) == 0 ? RangeOperatorMode.EQ.wireValue() : RangeOperatorMode.BETWEEN.wireValue();
        }
        if (min != null) {
            return RangeOperatorMode.GTE.wireValue();
        }
        if (max != null) {
            return RangeOperatorMode.LTE.wireValue();
        }
        if (value != null) {
            return RangeOperatorMode.EQ.wireValue();
        }
        return null;
    }

    private BigDecimal parseOptionalRangeNumber(String raw, String fieldPath) {
        String trimmed = asTrimmedString(raw);
        if (trimmed == null) {
            return null;
        }
        return parseRequiredRangeNumber(trimmed, fieldPath);
    }

    private BigDecimal parseRequiredRangeNumber(String raw, String fieldPath) {
        String trimmed = asTrimmedString(raw);
        if (trimmed == null) {
            throw new IllegalArgumentException(fieldPath + " must not be blank.");
        }
        try {
            BigDecimal parsed = new BigDecimal(trimmed);
            if (parsed.compareTo(BigDecimal.ZERO) == 0) {
                return BigDecimal.ZERO;
            }
            BigDecimal stripped = parsed.stripTrailingZeros();
            return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(fieldPath + " must be a finite decimal number (got '" + raw + "').", ex);
        }
    }

    @SuppressWarnings("unchecked")
    private void applyUiPresentation(Schema<?> property, Annotation[] annotations) {
        List<UiPresentation> presentations = ResolverUtils.getAnnotationsInPrecedenceOrder(UiPresentation.class, annotations);
        if (presentations.isEmpty()) {
            return;
        }

        Map<String, Object> presentationUpdates = new LinkedHashMap<>();
        Map<String, Object> interactionsUpdates = new LinkedHashMap<>();
        PresentationPresenter effectivePresenter = PresentationPresenter.AUTO;

        for (UiPresentation pres : presentations) {
            if (pres.presenter().isExplicit()) {
                effectivePresenter = pres.presenter();
                presentationUpdates.put("presenter", pres.presenter().wireValue());
            }
            if (pres.appearance().isExplicit()) {
                presentationUpdates.put("appearance", pres.appearance().wireValue());
            }
            if (pres.tone().isExplicit()) {
                presentationUpdates.put("tone", pres.tone().wireValue());
            }
            String icon = asTrimmedString(pres.icon());
            if (icon != null) {
                presentationUpdates.put("icon", icon);
            }
            String label = asTrimmedString(pres.label());
            if (label != null) {
                presentationUpdates.put("label", label);
            }
            if (pres.prefix() != null && !pres.prefix().isBlank()) {
                presentationUpdates.put("prefix", pres.prefix());
            }
            if (pres.suffix() != null && !pres.suffix().isBlank()) {
                presentationUpdates.put("suffix", pres.suffix());
            }
            String badge = asTrimmedString(pres.badge());
            if (badge != null) {
                presentationUpdates.put("badge", badge);
            }
            String tooltip = asTrimmedString(pres.tooltip());
            if (tooltip != null) {
                presentationUpdates.put("tooltip", tooltip);
            }
            String iconTrue = asTrimmedString(pres.iconTrue());
            if (iconTrue != null) {
                presentationUpdates.put("iconTrue", iconTrue);
            }
            String iconFalse = asTrimmedString(pres.iconFalse());
            if (iconFalse != null) {
                presentationUpdates.put("iconFalse", iconFalse);
            }
            String labelTrue = asTrimmedString(pres.labelTrue());
            if (labelTrue != null) {
                presentationUpdates.put("labelTrue", labelTrue);
            }
            String labelFalse = asTrimmedString(pres.labelFalse());
            if (labelFalse != null) {
                presentationUpdates.put("labelFalse", labelFalse);
            }
            if (pres.toneTrue().isExplicit()) {
                presentationUpdates.put("toneTrue", pres.toneTrue().wireValue());
            }
            if (pres.toneFalse().isExplicit()) {
                presentationUpdates.put("toneFalse", pres.toneFalse().wireValue());
            }

            Boolean copyable = pres.copyable().toBoolean();
            if (copyable != null) {
                interactionsUpdates.put("copy", copyable);
            }
            Boolean details = pres.details().toBoolean();
            if (details != null) {
                interactionsUpdates.put("details", details);
            }
            Boolean expandable = pres.expandable().toBoolean();
            if (expandable != null) {
                interactionsUpdates.put("expand", expandable);
            }
            Boolean linkable = pres.linkable().toBoolean();
            if (linkable != null) {
                interactionsUpdates.put("link", linkable);
            }
        }

        if (ResolverUtils.getAnnotation(MicroVisualization.class, annotations) != null
                && effectivePresenter.isExplicit()
                && effectivePresenter != PresentationPresenter.MICRO_VISUALIZATION) {
            throw new IllegalArgumentException(
                    "@UiPresentation(presenter='" + effectivePresenter.wireValue()
                            + "') conflicts with @MicroVisualization on property '" + property.getName() + "'.");
        }

        if (presentationUpdates.isEmpty() && interactionsUpdates.isEmpty()) {
            return;
        }

        Map<String, Object> uiExtension = getUIExtensionMap(property);
        if (property.getName() != null) {
            OpenApiUiUtils.populateUiName(uiExtension, property.getName());
            OpenApiUiUtils.populateUiLabel(uiExtension, property.getTitle(), property.getName());
        }

        Map<String, Object> presentation;
        Object existingPresentation = uiExtension.get(FieldConfigProperties.PRESENTATION.getValue());
        if (existingPresentation instanceof Map<?, ?> existingMap) {
            presentation = (Map<String, Object>) existingMap;
        } else {
            presentation = new LinkedHashMap<>();
            uiExtension.put(FieldConfigProperties.PRESENTATION.getValue(), presentation);
        }

        presentation.putAll(presentationUpdates);

        if (!interactionsUpdates.isEmpty()) {
            Map<String, Object> interactions;
            Object existingInteractions = presentation.get("interactions");
            if (existingInteractions instanceof Map<?, ?> existingInterMap) {
                interactions = (Map<String, Object>) existingInterMap;
            } else {
                interactions = new LinkedHashMap<>();
                presentation.put("interactions", interactions);
            }
            interactions.putAll(interactionsUpdates);
        }
    }

    private void applyUiDateRange(Schema<?> property, Annotation[] annotations) {
        List<UiDateRange> dateRanges = ResolverUtils.getAnnotationsInPrecedenceOrder(UiDateRange.class, annotations);
        if (dateRanges.isEmpty()) {
            return;
        }

        Set<String> builtInValues = new LinkedHashSet<>();
        List<Map<String, Object>> serializedPresets = new ArrayList<>();
        DateRangePresetPlacement placement = DateRangePresetPlacement.AFTER_BUILT_INS;
        Map<String, Object> inlineQuickPresets = new LinkedHashMap<>();
        Map<String, Object> inlineOverlay = new LinkedHashMap<>();
        Map<String, Object> overlayActions = new LinkedHashMap<>();

        for (UiDateRange dateRange : dateRanges) {
            if (dateRange.builtInShortcuts() != null && dateRange.builtInShortcuts().length > 0) {
                builtInValues = new LinkedHashSet<>();
                for (DateRangeBuiltInShortcut shortcut : dateRange.builtInShortcuts()) {
                    if (shortcut != null) {
                        builtInValues.add(shortcut.wireValue());
                    }
                }
            }

            if (dateRange.presets() != null && dateRange.presets().length > 0) {
                serializedPresets = new ArrayList<>();
                Set<String> seenPresetIds = new LinkedHashSet<>();
                for (int index = 0; index < dateRange.presets().length; index++) {
                    UiDateRangePreset preset = dateRange.presets()[index];
                    String presetPath = "@UiDateRange.presets[" + index + "]";
                    String id = asTrimmedString(preset.id());
                    if (id == null) {
                        throw new IllegalArgumentException(presetPath + ".id must not be blank.");
                    }
                    if (!seenPresetIds.add(id)) {
                        throw new IllegalArgumentException(presetPath + ".id '" + id + "' is duplicated.");
                    }
                    String label = asTrimmedString(preset.label());
                    if (label == null) {
                        throw new IllegalArgumentException(presetPath + ".label must not be blank.");
                    }
                    LocalDate startDate = parseStrictIsoDate(preset.startDate(), presetPath + ".startDate");
                    LocalDate endDate = parseStrictIsoDate(preset.endDate(), presetPath + ".endDate");
                    if (startDate.isAfter(endDate)) {
                        throw new IllegalArgumentException(
                                presetPath + ".startDate (" + startDate + ") cannot be after endDate (" + endDate + ").");
                    }
                    String timeZone = asTrimmedString(preset.timeZone());
                    if (timeZone != null) {
                        try {
                            ZoneId.of(timeZone);
                        } catch (Exception ex) {
                            throw new IllegalArgumentException(
                                    presetPath + ".timeZone '" + timeZone + "' is not a valid IANA time zone.", ex);
                        }
                    }
                    String effectiveFromRaw = asTrimmedString(preset.effectiveFrom());
                    String effectiveToRaw = asTrimmedString(preset.effectiveTo());
                    LocalDate effectiveFrom = effectiveFromRaw == null
                            ? null
                            : parseStrictIsoDate(effectiveFromRaw, presetPath + ".effectiveFrom");
                    LocalDate effectiveTo = effectiveToRaw == null
                            ? null
                            : parseStrictIsoDate(effectiveToRaw, presetPath + ".effectiveTo");
                    if (effectiveFrom != null && effectiveTo != null && effectiveFrom.isAfter(effectiveTo)) {
                        throw new IllegalArgumentException(
                                presetPath + ".effectiveFrom (" + effectiveFrom
                                        + ") cannot be after effectiveTo (" + effectiveTo + ").");
                    }

                    Map<String, Object> presetMap = new LinkedHashMap<>();
                    presetMap.put("id", id);
                    presetMap.put("label", label);
                    presetMap.put("startDate", startDate.toString());
                    presetMap.put("endDate", endDate.toString());
                    if (timeZone != null) {
                        presetMap.put("timeZone", timeZone);
                    }
                    String icon = asTrimmedString(preset.icon());
                    if (icon != null) {
                        presetMap.put("icon", icon);
                    }
                    String description = asTrimmedString(preset.description());
                    if (description != null) {
                        presetMap.put("description", description);
                    }
                    if (preset.tone() != null && preset.tone().isExplicit()) {
                        presetMap.put("tone", preset.tone().wireValue());
                    }
                    if (effectiveFrom != null) {
                        presetMap.put("effectiveFrom", effectiveFrom.toString());
                    }
                    if (effectiveTo != null) {
                        presetMap.put("effectiveTo", effectiveTo.toString());
                    }
                    serializedPresets.add(presetMap);
                }
            }

            if ((dateRange.presets() != null && dateRange.presets().length > 0)
                    || dateRange.presetPlacement() != DateRangePresetPlacement.AFTER_BUILT_INS) {
                placement = dateRange.presetPlacement();
            }

            Boolean enabled = dateRange.quickPresetsEnabled().toBoolean();
            if (enabled != null) {
                inlineQuickPresets.put("enabled", enabled);
            }
            int maxVisible = dateRange.quickPresetsMaxVisible();
            if (maxVisible != -1) {
                if (maxVisible < 1) {
                    throw new IllegalArgumentException(
                            "@UiDateRange.quickPresetsMaxVisible must be >= 1 (or -1 to omit), got " + maxVisible + ".");
                }
                inlineQuickPresets.put("maxVisible", maxVisible);
            }
            if (dateRange.quickPresetsPosition() != null && dateRange.quickPresetsPosition().isExplicit()) {
                inlineQuickPresets.put("position", dateRange.quickPresetsPosition().wireValue());
            }

            if (dateRange.overlayApplyMode() != null && dateRange.overlayApplyMode().isExplicit()) {
                inlineOverlay.put("applyMode", dateRange.overlayApplyMode().wireValue());
            }
            putOverlayActionIfNonEmpty(overlayActions, "apply", dateRange.applyAction());
            putOverlayActionIfNonEmpty(overlayActions, "cancel", dateRange.cancelAction());
            putOverlayActionIfNonEmpty(overlayActions, "clear", dateRange.clearAction());
        }

        if (!overlayActions.isEmpty()) {
            inlineOverlay.put("actions", overlayActions);
        }

        List<Object> shortcuts = new ArrayList<>();
        if (placement == DateRangePresetPlacement.BEFORE_BUILT_INS) {
            shortcuts.addAll(serializedPresets);
            shortcuts.addAll(builtInValues);
        } else {
            shortcuts.addAll(builtInValues);
            shortcuts.addAll(serializedPresets);
        }

        if (shortcuts.isEmpty() && inlineQuickPresets.isEmpty() && inlineOverlay.isEmpty()) {
            return;
        }

        Map<String, Object> uiExtension = getUIExtensionMap(property);
        if (property.getName() != null) {
            OpenApiUiUtils.populateUiName(uiExtension, property.getName());
            OpenApiUiUtils.populateUiLabel(uiExtension, property.getTitle(), property.getName());
        }
        if (!shortcuts.isEmpty()) {
            uiExtension.put(FieldConfigProperties.SHORTCUTS.getValue(), shortcuts);
        }
        if (!inlineQuickPresets.isEmpty()) {
            uiExtension.put(FieldConfigProperties.INLINE_QUICK_PRESETS.getValue(), inlineQuickPresets);
        }
        if (!inlineOverlay.isEmpty()) {
            Object existingOverlay = uiExtension.get(FieldConfigProperties.INLINE_OVERLAY.getValue());
            if (existingOverlay instanceof Map<?, ?> existingMap) {
                uiExtension.put(FieldConfigProperties.INLINE_OVERLAY.getValue(), mergeInlineOverlayMaps(existingMap, inlineOverlay));
            } else {
                uiExtension.put(FieldConfigProperties.INLINE_OVERLAY.getValue(), inlineOverlay);
            }
        }
    }

    private void applyUiInlineOverlay(Schema<?> property, Annotation[] annotations) {
        List<UiInlineOverlay> overlays = ResolverUtils.getAnnotationsInPrecedenceOrder(UiInlineOverlay.class, annotations);
        if (overlays.isEmpty()) {
            return;
        }

        Map<String, Object> inlineOverlay = new LinkedHashMap<>();
        Map<String, Object> overlayActions = new LinkedHashMap<>();
        for (UiInlineOverlay overlay : overlays) {
            if (overlay.applyMode() != null && overlay.applyMode().isExplicit()) {
                inlineOverlay.put("applyMode", overlay.applyMode().wireValue());
            }
            putOverlayActionIfNonEmpty(overlayActions, "apply", overlay.applyAction());
            putOverlayActionIfNonEmpty(overlayActions, "cancel", overlay.cancelAction());
            putOverlayActionIfNonEmpty(overlayActions, "clear", overlay.clearAction());
        }
        if (!overlayActions.isEmpty()) {
            inlineOverlay.put("actions", overlayActions);
        }
        if (inlineOverlay.isEmpty()) {
            return;
        }

        Map<String, Object> uiExtension = getUIExtensionMap(property);
        if (property.getName() != null) {
            OpenApiUiUtils.populateUiName(uiExtension, property.getName());
            OpenApiUiUtils.populateUiLabel(uiExtension, property.getTitle(), property.getName());
        }
        Object existingOverlay = uiExtension.get(FieldConfigProperties.INLINE_OVERLAY.getValue());
        if (existingOverlay instanceof Map<?, ?> existingMap) {
            uiExtension.put(FieldConfigProperties.INLINE_OVERLAY.getValue(), mergeInlineOverlayMaps(existingMap, inlineOverlay));
        } else {
            uiExtension.put(FieldConfigProperties.INLINE_OVERLAY.getValue(), inlineOverlay);
        }
    }

    private Set<UiConditionEffect> applyUiWhen(Schema<?> property, Annotation[] annotations, UISchema legacyUiSchema) {
        List<UiWhen> rules = ResolverUtils.getRepeatableAnnotationsInPrecedenceOrder(
                UiWhen.class, UiWhens.class, UiWhens::value, annotations);
        if (rules.isEmpty()) {
            return Set.of();
        }
        String fieldName = property != null ? property.getName() : null;
        String fieldLabel = (fieldName == null || fieldName.isBlank()) ? "<unnamed>" : fieldName.trim();
        Map<UiConditionEffect, Map<String, Object>> compiled =
                UiWhenConditionCompiler.compile(rules, fieldLabel, JSON_LOGIC_VALIDATOR);
        if (compiled.isEmpty()) {
            return Set.of();
        }

        if (legacyUiSchema != null) {
            if (compiled.containsKey(UiConditionEffect.DISPLAY) && !legacyUiSchema.conditionalDisplay().isEmpty()) {
                throw new IllegalArgumentException(
                        "Field '" + fieldLabel + "' cannot declare both @UISchema(conditionalDisplay) and @UiWhen(effects = DISPLAY).");
            }
            if (compiled.containsKey(UiConditionEffect.REQUIRED) && !legacyUiSchema.conditionalRequired().isEmpty()) {
                throw new IllegalArgumentException(
                        "Field '" + fieldLabel + "' cannot declare both @UISchema(conditionalRequired) and @UiWhen(effects = REQUIRED).");
            }
            if (compiled.containsKey(UiConditionEffect.READ_ONLY) && !legacyUiSchema.conditionalReadOnly().isEmpty()) {
                throw new IllegalArgumentException(
                        "Field '" + fieldLabel + "' cannot declare both @UISchema(conditionalReadOnly) and @UiWhen(effects = READ_ONLY).");
            }
        }

        Map<String, Object> uiExtension = getUIExtensionMap(property);
        if (fieldName != null) {
            OpenApiUiUtils.populateUiName(uiExtension, fieldName);
            OpenApiUiUtils.populateUiLabel(uiExtension, property.getTitle(), fieldName);
        }
        for (Map.Entry<UiConditionEffect, Map<String, Object>> entry : compiled.entrySet()) {
            uiExtension.put(entry.getKey().wireKey(), entry.getValue());
        }
        return Set.copyOf(compiled.keySet());
    }

    private LocalDate parseStrictIsoDate(String raw, String fieldPath) {
        String trimmed = asTrimmedString(raw);
        if (trimmed == null) {
            throw new IllegalArgumentException(fieldPath + " must be a non-blank ISO date (YYYY-MM-DD).");
        }
        try {
            return LocalDate.parse(trimmed);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(
                    fieldPath + " must be a valid ISO date YYYY-MM-DD (got '" + raw + "').", ex);
        }
    }

    private void putOverlayActionIfNonEmpty(
            Map<String, Object> targetActions,
            String key,
            UiOverlayAction action
    ) {
        if (action == null) {
            return;
        }
        Map<String, Object> serialized = new LinkedHashMap<>();
        String label = asTrimmedString(action.label());
        if (label != null) {
            serialized.put("label", label);
        }
        String ariaLabel = asTrimmedString(action.ariaLabel());
        if (ariaLabel != null) {
            serialized.put("ariaLabel", ariaLabel);
        }
        String icon = asTrimmedString(action.icon());
        if (icon != null) {
            serialized.put("icon", icon);
        }
        Boolean visible = action.visible().toBoolean();
        if (visible != null) {
            serialized.put("visible", visible);
        }
        if (action.appearance() != null && action.appearance().isExplicit()) {
            serialized.put("appearance", action.appearance().wireValue());
        }
        if (action.colorRole() != null && action.colorRole().isExplicit()) {
            serialized.put("colorRole", action.colorRole().wireValue());
        }
        if (!serialized.isEmpty()) {
            Object existing = targetActions.get(key);
            if (existing instanceof Map<?, ?> existingActionMap) {
                targetActions.put(key, mergeStringKeyMaps(existingActionMap, serialized));
            } else {
                targetActions.put(key, serialized);
            }
        }
    }

    private void applyResourceReference(Schema<?> property, Annotation[] annotations) {
        ResourceReference reference = ResolverUtils.getAnnotation(ResourceReference.class, annotations);
        if (reference == null) {
            return;
        }
        String resourceKey = asTrimmedString(reference.resourceKey());
        if (resourceKey == null) {
            return;
        }

        Map<String, Object> uiExtension = getUIExtensionMap(property);
        if (property.getName() != null) {
            OpenApiUiUtils.populateUiName(uiExtension, property.getName());
            OpenApiUiUtils.populateUiLabel(uiExtension, property.getTitle(), property.getName());
        }

        Map<String, Object> resourceRefMap = new LinkedHashMap<>();
        resourceRefMap.put("resourceKey", resourceKey);
        String valueField = asTrimmedString(reference.valueField());
        if (valueField != null) {
            resourceRefMap.put("valueField", valueField);
        }
        String surfaceId = asTrimmedString(reference.surfaceId());
        if (surfaceId != null) {
            resourceRefMap.put("surfaceId", surfaceId);
        }
        String previewSurfaceId = asTrimmedString(reference.previewSurfaceId());
        if (previewSurfaceId != null) {
            resourceRefMap.put("previewSurfaceId", previewSurfaceId);
        }
        String detailPresentation = asTrimmedString(reference.detailPresentation());
        if (detailPresentation != null) {
            String normalizedPresentation = detailPresentation.toLowerCase(Locale.ROOT);
            if (Set.of("drawer", "modal").contains(normalizedPresentation)) {
                resourceRefMap.put("detailPresentation", normalizedPresentation);
            } else {
                LOGGER.warn(
                        "Ignoring unsupported @ResourceReference.detailPresentation '{}' on property '{}'",
                        detailPresentation,
                        property.getName()
                );
            }
        }
        uiExtension.put(FieldConfigProperties.RESOURCE_REFERENCE.getValue(), resourceRefMap);
    }

    private void applyMicroVisualization(Schema<?> property, Annotation[] annotations) {
        MicroVisualization microViz = ResolverUtils.getAnnotation(MicroVisualization.class, annotations);
        if (microViz == null) {
            return;
        }

        Map<String, Object> uiExtension = getUIExtensionMap(property);
        if (property.getName() != null) {
            OpenApiUiUtils.populateUiName(uiExtension, property.getName());
            OpenApiUiUtils.populateUiLabel(uiExtension, property.getTitle(), property.getName());
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> presentation = (Map<String, Object>) uiExtension.computeIfAbsent("presentation", k -> new LinkedHashMap<>());
        presentation.put("presenter", "microVisualization");

        Map<String, Object> visualization = new LinkedHashMap<>();
        if (presentation.get("visualization") instanceof Map<?, ?> existing) {
            existing.forEach((key, value) -> visualization.put(String.valueOf(key), value));
        }
        visualization.put("kind", microViz.kind().wireValue());

        String surface = asTrimmedString(microViz.surface());
        if (surface != null) {
            visualization.put("surface", surface);
        }
        String size = asTrimmedString(microViz.size());
        if (size != null) {
            visualization.put("size", size);
        }
        String scaleScope = asTrimmedString(microViz.scaleScope());
        if (scaleScope != null) {
            visualization.put("scaleScope", scaleScope);
        }
        if (!Double.isNaN(microViz.value())) {
            visualization.put("value", microViz.value());
        }
        String valueExpr = asTrimmedString(microViz.valueExpr());
        if (valueExpr != null) {
            visualization.put("valueExpr", valueExpr);
        }
        if (!Double.isNaN(microViz.min())) {
            visualization.put("min", microViz.min());
        }
        String minExpr = asTrimmedString(microViz.minExpr());
        if (minExpr != null) {
            visualization.put("minExpr", minExpr);
        }
        if (!Double.isNaN(microViz.max())) {
            visualization.put("max", microViz.max());
        }
        String maxExpr = asTrimmedString(microViz.maxExpr());
        if (maxExpr != null) {
            visualization.put("maxExpr", maxExpr);
        }
        if (!Double.isNaN(microViz.target())) {
            visualization.put("target", microViz.target());
        }
        String targetExpr = asTrimmedString(microViz.targetExpr());
        if (targetExpr != null) {
            visualization.put("targetExpr", targetExpr);
        }
        if (!Double.isNaN(microViz.total())) {
            visualization.put("total", microViz.total());
        }
        String totalExpr = asTrimmedString(microViz.totalExpr());
        if (totalExpr != null) {
            visualization.put("totalExpr", totalExpr);
        }
        if (!Double.isNaN(microViz.baseline())) {
            visualization.put("baseline", microViz.baseline());
        }
        String baselineExpr = asTrimmedString(microViz.baselineExpr());
        if (baselineExpr != null) {
            visualization.put("baselineExpr", baselineExpr);
        }
        String pointsExpr = asTrimmedString(microViz.pointsExpr());
        if (pointsExpr != null) {
            visualization.put("pointsExpr", pointsExpr);
        }
        String segmentsExpr = asTrimmedString(microViz.segmentsExpr());
        if (segmentsExpr != null) {
            visualization.put("segmentsExpr", segmentsExpr);
        }
        String itemsExpr = asTrimmedString(microViz.itemsExpr());
        if (itemsExpr != null) {
            visualization.put("itemsExpr", itemsExpr);
        }
        String tone = asTrimmedString(microViz.tone());
        if (tone != null) {
            visualization.put("tone", tone);
        }
        String toneExpr = asTrimmedString(microViz.toneExpr());
        if (toneExpr != null) {
            visualization.put("toneExpr", toneExpr);
        }
        Threshold[] thresholds = microViz.thresholds();
        if (thresholds != null && thresholds.length > 0) {
            List<Map<String, Object>> thresholdList = new ArrayList<>();
            for (Threshold t : thresholds) {
                Map<String, Object> tMap = new LinkedHashMap<>();
                boolean hasCondition = false;
                if (!Double.isNaN(t.min())) {
                    tMap.put("min", t.min());
                    hasCondition = true;
                }
                if (!Double.isNaN(t.max())) {
                    tMap.put("max", t.max());
                    hasCondition = true;
                }
                if (!Double.isNaN(t.value())) {
                    tMap.put("value", t.value());
                    hasCondition = true;
                }
                String eq = asTrimmedString(t.equalsValue());
                if (eq != null) {
                    tMap.put("equals", parseNestedExtraPropertyValue(eq));
                    hasCondition = true;
                }
                if (!hasCondition) {
                    LOGGER.warn("Discarding @Threshold without activation condition (min, max, value, equalsValue) on property '{}'", property.getName());
                    continue;
                }
                if (!Double.isNaN(t.min()) && !Double.isNaN(t.max()) && t.min() > t.max()) {
                    LOGGER.warn("@Threshold declared with min ({}) > max ({}) on property '{}'", t.min(), t.max(), property.getName());
                }
                String thresholdTone = asTrimmedString(t.tone());
                if (thresholdTone != null) {
                    tMap.put("tone", thresholdTone);
                }
                String label = asTrimmedString(t.label());
                if (label != null) {
                    tMap.put("label", label);
                }
                thresholdList.add(tMap);
            }
            if (!thresholdList.isEmpty()) {
                visualization.put("thresholds", thresholdList);
            }
        }
        String thresholdsExpr = asTrimmedString(microViz.thresholdsExpr());
        if (thresholdsExpr != null) {
            visualization.put("thresholdsExpr", thresholdsExpr);
        }
        String ariaLabel = asTrimmedString(microViz.ariaLabel());
        if (ariaLabel != null) {
            visualization.put("ariaLabel", ariaLabel);
        }
        String ariaLabelExpr = asTrimmedString(microViz.ariaLabelExpr());
        if (ariaLabelExpr != null) {
            visualization.put("ariaLabelExpr", ariaLabelExpr);
        }
        String fallbackText = asTrimmedString(microViz.fallbackText());
        if (fallbackText != null) {
            visualization.put("fallbackText", fallbackText);
        }
        String fallbackTextExpr = asTrimmedString(microViz.fallbackTextExpr());
        if (fallbackTextExpr != null) {
            visualization.put("fallbackTextExpr", fallbackTextExpr);
        }
        String emptyText = asTrimmedString(microViz.emptyText());
        if (emptyText != null) {
            visualization.put("emptyText", emptyText);
        }
        String emptyTextExpr = asTrimmedString(microViz.emptyTextExpr());
        if (emptyTextExpr != null) {
            visualization.put("emptyTextExpr", emptyTextExpr);
        }
        if (microViz.compactValue()) {
            visualization.put("compactValue", true);
        }
        String rawValueSuffix = microViz.valueSuffix();
        if (rawValueSuffix != null && !rawValueSuffix.isBlank()) {
            visualization.put("valueSuffix", rawValueSuffix);
        }
        String valueSuffixExpr = asTrimmedString(microViz.valueSuffixExpr());
        if (valueSuffixExpr != null) {
            visualization.put("valueSuffixExpr", valueSuffixExpr);
        }
        String title = asTrimmedString(microViz.title());
        if (title != null) {
            visualization.put("title", title);
        }
        String titleExpr = asTrimmedString(microViz.titleExpr());
        if (titleExpr != null) {
            visualization.put("titleExpr", titleExpr);
        }
        if (microViz.legend()) {
            visualization.put("legend", true);
        }
        String targetLabel = asTrimmedString(microViz.targetLabel());
        if (targetLabel != null) {
            visualization.put("targetLabel", targetLabel);
        }
        String targetLabelExpr = asTrimmedString(microViz.targetLabelExpr());
        if (targetLabelExpr != null) {
            visualization.put("targetLabelExpr", targetLabelExpr);
        }
        String stepLabelWidth = asTrimmedString(microViz.stepLabelWidth());
        if (stepLabelWidth != null) {
            visualization.put(
                    "stepLabelWidth",
                    stepLabelWidth.matches("\\d+(?:\\.\\d+)?")
                            ? parseNestedExtraPropertyValue(stepLabelWidth)
                            : stepLabelWidth
            );
        }
        int stepLabelLineClamp = microViz.stepLabelLineClamp();
        if (stepLabelLineClamp != 0) {
            if (stepLabelLineClamp != 1 && stepLabelLineClamp != 2) {
                throw new IllegalStateException(
                        "@MicroVisualization.stepLabelLineClamp deve ser 1 ou 2 (ou 0 para padrao), recebido: "
                                + stepLabelLineClamp
                );
            }
            visualization.put("stepLabelLineClamp", stepLabelLineClamp);
        }

        presentation.put("visualization", visualization);
    }

    private void validateEffectiveMicroVisualization(Schema<?> property, Annotation[] annotations) {
        if (ResolverUtils.getAnnotation(MicroVisualization.class, annotations) == null) {
            return;
        }
        String path = "x-ui.presentation" + (property.getName() == null ? "" : " for field " + property.getName());
        Object rawPresentation = getUIExtensionMap(property).get("presentation");
        if (!(rawPresentation instanceof Map<?, ?> presentation)) {
            throw new IllegalArgumentException(path + " must be an object.");
        }
        Object presenter = presentation.get("presenter");
        if (!(presenter instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException(path + ".presenter must be a nonblank string.");
        }
        if (!"microVisualization".equals(text.trim())) {
            return;
        }
        if (!(presentation.get("visualization") instanceof Map<?, ?> visualization)) {
            throw new IllegalArgumentException(path + ".visualization must be an object.");
        }
        boolean hasFallbackText = visualization.get("fallbackText") instanceof String fallback && !fallback.isBlank();
        boolean hasFallbackTextExpr = (visualization.get("fallbackTextExpr") instanceof String expr && !expr.isBlank())
                || visualization.get("fallbackTextExpr") instanceof Map<?, ?>;
        if (!hasFallbackText && !hasFallbackTextExpr) {
            throw new IllegalArgumentException(path + ".visualization.fallbackText must be a nonblank string.");
        }
    }

    @SuppressWarnings("unchecked")
    private void putNestedExtraProperty(Map<String, Object> target, String dottedName, Object value) {
        String[] parts = dottedName.split("\\.");
        Map<String, Object> current = target;
        for (int i = 0; i < parts.length - 1; i++) {
            String part = parts[i];
            Object existing = current.get(part);
            if (!(existing instanceof Map<?, ?> existingMap)) {
                Map<String, Object> nested = new LinkedHashMap<>();
                current.put(part, nested);
                current = nested;
                continue;
            }
            current = (Map<String, Object>) existingMap;
        }
        if ("presentation.interactions".equals(dottedName)
                && value instanceof Map<?, ?> incomingInteractions
                && current.get("interactions") instanceof Map<?, ?> existingInteractions) {
            current.put("interactions", mergeStringKeyMaps(existingInteractions, incomingInteractions));
            return;
        }
        if ("inlineOverlay.actions".equals(dottedName)
                && value instanceof Map<?, ?> incomingActions
                && current.get("actions") instanceof Map<?, ?> existingActions) {
            current.put("actions", mergeInlineOverlayActionsMaps(existingActions, incomingActions));
            return;
        }
        current.put(parts[parts.length - 1], value);
    }

    private Map<String, Object> mergeInlineOverlayMaps(Map<?, ?> existingMap, Map<?, ?> incomingMap) {
        Map<String, Object> merged = new LinkedHashMap<>();
        existingMap.forEach((k, v) -> merged.put(String.valueOf(k), v));
        incomingMap.forEach((rawKey, rawVal) -> {
            String key = String.valueOf(rawKey);
            if ("actions".equals(key)
                    && rawVal instanceof Map<?, ?> incomingActions
                    && merged.get("actions") instanceof Map<?, ?> existingActions) {
                merged.put("actions", mergeInlineOverlayActionsMaps(existingActions, incomingActions));
            } else {
                merged.put(key, rawVal);
            }
        });
        return merged;
    }

    private Map<String, Object> mergeInlineOverlayActionsMaps(Map<?, ?> existingActions, Map<?, ?> incomingActions) {
        Map<String, Object> merged = new LinkedHashMap<>();
        existingActions.forEach((k, v) -> merged.put(String.valueOf(k), v));
        incomingActions.forEach((rawActionKey, rawActionVal) -> {
            String actionKey = String.valueOf(rawActionKey);
            if (rawActionVal instanceof Map<?, ?> incomingActionMap
                    && merged.get(actionKey) instanceof Map<?, ?> existingActionMap) {
                merged.put(actionKey, mergeStringKeyMaps(existingActionMap, incomingActionMap));
            } else {
                merged.put(actionKey, rawActionVal);
            }
        });
        return merged;
    }

    private Map<String, Object> mergePresentationMaps(Map<?, ?> existingMap, Map<?, ?> incomingMap) {
        Map<String, Object> merged = new LinkedHashMap<>();
        existingMap.forEach((k, v) -> merged.put(String.valueOf(k), v));
        incomingMap.forEach((rawKey, rawVal) -> {
            String key = String.valueOf(rawKey);
            if ("interactions".equals(key)
                    && rawVal instanceof Map<?, ?> incomingInteractions
                    && merged.get("interactions") instanceof Map<?, ?> existingInteractions) {
                merged.put("interactions", mergeStringKeyMaps(existingInteractions, incomingInteractions));
            } else {
                merged.put(key, rawVal);
            }
        });
        return merged;
    }

    private Map<String, Object> mergeStringKeyMaps(Map<?, ?> existingMap, Map<?, ?> incomingMap) {
        Map<String, Object> merged = new LinkedHashMap<>();
        existingMap.forEach((k, v) -> merged.put(String.valueOf(k), v));
        incomingMap.forEach((k, v) -> merged.put(String.valueOf(k), v));
        return merged;
    }

    private Object parseNestedExtraPropertyValue(String rawValue) {
        if (rawValue == null) {
            return null;
        }
        String trimmed = rawValue.trim();
        if (trimmed.isEmpty()) {
            return trimmed;
        }
        if (looksLikeStructuredLiteral(trimmed)) {
            try {
                return _mapper.readValue(trimmed, Object.class);
            } catch (Exception ignored) {
                // Fallback to the raw string when the literal is not valid JSON.
            }
        }
        if ("null".equalsIgnoreCase(trimmed)) {
            return null;
        }
        if ("true".equalsIgnoreCase(trimmed) || "false".equalsIgnoreCase(trimmed)) {
            return Boolean.parseBoolean(trimmed);
        }
        if (trimmed.matches("-?\\d+")) {
            try {
                return Integer.valueOf(trimmed);
            } catch (NumberFormatException ignored) {
                try {
                    return Long.valueOf(trimmed);
                } catch (NumberFormatException ignoredAgain) {
                    // Fallback to raw string below.
                }
            }
        }
        if (trimmed.matches("-?\\d+\\.\\d+")) {
            try {
                return Double.valueOf(trimmed);
            } catch (NumberFormatException ignored) {
                // Fallback to raw string below.
            }
        }
        return trimmed;
    }

    private Object parseJsonLogicCondition(String rawValue, String propertyPath, boolean allowNull) {
        Object parsed = parseStrictStructuredValue(rawValue, propertyPath);
        validateJsonLogicCondition(parsed, propertyPath, allowNull);
        return parsed;
    }

    private Object parseXuiExtraPropertyValue(String propertyName, String rawValue) {
        if (propertyName == null || propertyName.isBlank()) {
            return parseNestedExtraPropertyValue(rawValue);
        }

        String normalizedName = propertyName.trim();
        Object parsedValue;
        if (isJsonLogicConditionProperty(normalizedName)
                || isConditionalValidationProperty(normalizedName)
                || isPresentationRulesProperty(normalizedName)) {
            parsedValue = parseStrictStructuredValue(rawValue, normalizedName);
        } else if (isStrictStructuredRangeOrDateProperty(normalizedName)) {
            parsedValue = parseStrictRangeOrDateExtraProperty(normalizedName, rawValue);
        } else {
            parsedValue = parseNestedExtraPropertyValue(rawValue);
        }
        return normalizeXuiExtraProperty(normalizedName, parsedValue);
    }

    private boolean isStrictStructuredRangeOrDateProperty(String propertyName) {
        return FieldConfigProperties.QUICK_PRESETS.getValue().equals(propertyName)
                || FieldConfigProperties.OPERATOR_MODES.getValue().equals(propertyName)
                || FieldConfigProperties.MARKS.getValue().equals(propertyName)
                || FieldConfigProperties.SEMANTIC_BANDS.getValue().equals(propertyName)
                || FieldConfigProperties.INLINE_DISTRIBUTION.getValue().equals(propertyName)
                || FieldConfigProperties.SHORTCUTS.getValue().equals(propertyName)
                || FieldConfigProperties.INLINE_QUICK_PRESETS.getValue().equals(propertyName)
                || FieldConfigProperties.INLINE_OVERLAY.getValue().equals(propertyName)
                || FieldConfigProperties.RELATIVE_PERIOD_OPTIONS.getValue().equals(propertyName);
    }

    private Object parseStrictRangeOrDateExtraProperty(String propertyName, String rawValue) {
        if (FieldConfigProperties.SHORTCUTS.getValue().equals(propertyName)
                || FieldConfigProperties.SEMANTIC_BANDS.getValue().equals(propertyName)
                || FieldConfigProperties.RELATIVE_PERIOD_OPTIONS.getValue().equals(propertyName)) {
            return parseStrictTypedJsonValue(rawValue, propertyName, false, true, false);
        }
        if (FieldConfigProperties.INLINE_OVERLAY.getValue().equals(propertyName)) {
            return parseStrictTypedJsonValue(rawValue, propertyName, false, false, true);
        }
        if (FieldConfigProperties.INLINE_QUICK_PRESETS.getValue().equals(propertyName)) {
            return parseStrictTypedJsonValue(rawValue, propertyName, true, true, true);
        }
        if (FieldConfigProperties.OPERATOR_MODES.getValue().equals(propertyName)
                || FieldConfigProperties.MARKS.getValue().equals(propertyName)
                || FieldConfigProperties.QUICK_PRESETS.getValue().equals(propertyName)) {
            return parseStrictTypedJsonValue(rawValue, propertyName, true, true, false);
        }
        if (FieldConfigProperties.INLINE_DISTRIBUTION.getValue().equals(propertyName)) {
            return parseStrictTypedJsonValue(rawValue, propertyName, false, true, true);
        }
        return parseStrictStructuredValue(rawValue, propertyName);
    }

    private Object parseStrictTypedJsonValue(
            String rawValue,
            String propertyPath,
            boolean allowBoolean,
            boolean allowArray,
            boolean allowObject
    ) {
        if (rawValue == null) {
            return null;
        }
        String trimmed = rawValue.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(propertyPath + " must contain valid JSON and must not be blank.");
        }
        if (allowBoolean && ("true".equalsIgnoreCase(trimmed) || "false".equalsIgnoreCase(trimmed))) {
            return Boolean.parseBoolean(trimmed);
        }
        Object parsed;
        try {
            parsed = _mapper.readValue(trimmed, Object.class);
        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    propertyPath + " must contain valid JSON (got '" + trimmed + "').", ex);
        }
        boolean validType = (allowBoolean && parsed instanceof Boolean)
                || (allowArray && parsed instanceof List<?>)
                || (allowObject && parsed instanceof Map<?, ?>);
        if (!validType) {
            throw new IllegalArgumentException(
                    propertyPath + " must contain a compatible JSON structure (got "
                            + (parsed == null ? "null" : parsed.getClass().getSimpleName()) + ").");
        }
        return parsed;
    }

    private Object parseStrictStructuredValue(String rawValue, String propertyPath) {
        if (rawValue == null) {
            return null;
        }
        String trimmed = rawValue.trim();
        if (trimmed.isEmpty()) {
            return trimmed;
        }
        if ("null".equalsIgnoreCase(trimmed)) {
            return null;
        }
        if (startsLikeStructuredLiteral(trimmed)) {
            try {
                return _mapper.readValue(trimmed, Object.class);
            } catch (Exception ex) {
                throw new IllegalArgumentException(propertyPath
                        + " must contain valid JSON before it can be validated as canonical Json Logic.", ex);
            }
        }
        return parseNestedExtraPropertyValue(rawValue);
    }

    private boolean startsLikeStructuredLiteral(String value) {
        return value.startsWith("{") || value.startsWith("[") || value.startsWith("\"");
    }

    private Object normalizeXuiExtraProperty(String propertyName, Object parsedValue) {
        if (propertyName == null || propertyName.isBlank()) {
            return parsedValue;
        }

        String normalizedName = propertyName.trim();
        if (FieldConfigProperties.DEFAULT_GRANULARITY.getValue().equals(normalizedName)) {
            if (!(parsedValue instanceof String rawGranularity)) {
                throw new IllegalArgumentException(
                        "@UISchema.extraProperties('defaultGranularity') must be 'day', 'month', or 'year' (got "
                                + parsedValue + ")");
            }
            DateGranularity granularity = DateGranularity.fromWireValue(rawGranularity)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "@UISchema.extraProperties('defaultGranularity') must be 'day', 'month', or 'year' (got "
                                    + parsedValue + ")"));
            return granularity.getValue();
        }

        if (isJsonLogicConditionProperty(normalizedName)) {
            validateJsonLogicCondition(parsedValue, normalizedName, true);
            return parsedValue;
        }

        if (isConditionalValidationProperty(normalizedName)) {
            validateConditionalValidationRules(parsedValue, normalizedName);
        }

        if (isPresentationRulesProperty(normalizedName)) {
            validatePresentationRules(parsedValue, normalizedName);
        }
        return parsedValue;
    }

    private boolean isJsonLogicConditionProperty(String propertyName) {
        return FieldConfigProperties.CONDITIONAL_DISPLAY.getValue().equals(propertyName)
                || FieldConfigProperties.CONDITIONAL_REQUIRED.getValue().equals(propertyName)
                || FieldConfigProperties.CONDITIONAL_READ_ONLY.getValue().equals(propertyName)
                || ValidationProperties.CONDITIONAL_REQUIRED.getValue().equals(propertyName)
                || ("validation." + ValidationProperties.CONDITIONAL_REQUIRED.getValue()).equals(propertyName);
    }

    private boolean isConditionalValidationProperty(String propertyName) {
        return ValidationProperties.CONDITIONAL_VALIDATION.getValue().equals(propertyName);
    }

    private boolean isPresentationRulesProperty(String propertyName) {
        return FieldConfigProperties.PRESENTATION_RULES.getValue().equals(propertyName);
    }

    private static final Set<String> PRESENTATION_RULE_KEYS = Set.of("when", "set", "effect");
    private static final Set<String> PRESENTATION_PROPERTIES = Set.of(
            "presenter", "variant", "tone", "icon", "iconTrue", "iconFalse",
            "label", "labelTrue", "labelFalse", "toneTrue", "toneFalse",
            "prefix", "suffix", "badge", "tooltip", "appearance",
            "valuePresentation", "visualization", "interactions");
    private static final Set<String> PRESENTATION_PRESENTERS = Arrays.stream(PresentationPresenter.values())
            .filter(PresentationPresenter::isExplicit)
            .map(PresentationPresenter::wireValue)
            .collect(Collectors.toUnmodifiableSet());
    private static final Set<String> PRESENTATION_TONES = Arrays.stream(PresentationTone.values())
            .filter(PresentationTone::isExplicit)
            .map(PresentationTone::wireValue)
            .collect(Collectors.toUnmodifiableSet());
    private static final Set<String> PRESENTATION_APPEARANCES = Arrays.stream(PresentationAppearance.values())
            .filter(PresentationAppearance::isExplicit)
            .map(PresentationAppearance::wireValue)
            .collect(Collectors.toUnmodifiableSet());
    private static final Set<String> PRESENTATION_INTERACTIONS = Set.of(
            "copy", "details", "expand", "link", "quickView");

    private void validateEffectivePresentation(Schema<?> property) {
        Map<String, Object> uiExtension = getExistingUIExtensionMap(property);
        if (uiExtension == null) {
            return;
        }
        Object rawPresentation = uiExtension.get(FieldConfigProperties.PRESENTATION.getValue());
        if (rawPresentation == null) {
            return;
        }
        String path = "x-ui.presentation" + (property.getName() == null ? "" : " for field " + property.getName());
        if (!(rawPresentation instanceof Map<?, ?> presentationMap)) {
            throw new IllegalArgumentException(path + " must be an object.");
        }
        validatePresentationOverrideMap(presentationMap, path);
        Object rawPresenter = presentationMap.get("presenter");
        Object effectivePresenter = rawPresenter != null ? rawPresenter : presentationMap.get("variant");
        if (PresentationPresenter.MICRO_VISUALIZATION.wireValue().equals(effectivePresenter)) {
            if (!(presentationMap.get("visualization") instanceof Map<?, ?> visualization) || visualization.isEmpty()) {
                throw new IllegalArgumentException(path
                        + ".visualization must be a non-empty object when presenter is 'microVisualization'.");
            }
            boolean hasFallbackText = visualization.get("fallbackText") instanceof String fallback
                    && !fallback.isBlank();
            boolean hasFallbackTextExpr = (visualization.get("fallbackTextExpr") instanceof String expr
                    && !expr.isBlank()) || visualization.get("fallbackTextExpr") instanceof Map<?, ?>;
            if (!hasFallbackText && !hasFallbackTextExpr) {
                throw new IllegalArgumentException(path + ".visualization.fallbackText must be a nonblank string.");
            }
        }
    }

    private void validatePresentationRules(Object parsedValue, String propertyPath) {
        if (!(parsedValue instanceof List<?> rules)) {
            throw new IllegalArgumentException(propertyPath + " must be an array of presentation rules.");
        }

        for (int index = 0; index < rules.size(); index++) {
            Object rule = rules.get(index);
            String rulePath = propertyPath + "[" + index + "]";
            if (!(rule instanceof Map<?, ?> ruleMap)) {
                throw new IllegalArgumentException(rulePath + " must be an object.");
            }
            for (Object key : ruleMap.keySet()) {
                if (!(key instanceof String keyName) || !PRESENTATION_RULE_KEYS.contains(keyName)) {
                    throw new IllegalArgumentException(rulePath + " contains unsupported property '" + key + "'.");
                }
            }
            if (!ruleMap.containsKey("when")) {
                throw new IllegalArgumentException(rulePath + ".when is required.");
            }
            validateJsonLogicCondition(ruleMap.get("when"), rulePath + ".when", true);
            Object setVal = ruleMap.get("set");
            Object effectVal = ruleMap.get("effect");
            boolean validSet = setVal instanceof Map<?, ?> setMap && !setMap.isEmpty();
            boolean validEffect = effectVal instanceof Map<?, ?> effectMap && !effectMap.isEmpty();
            if (!validSet && !validEffect) {
                throw new IllegalArgumentException(rulePath + " must define a non-empty 'set' or 'effect' presentation object.");
            }
            if (ruleMap.containsKey("set") && setVal != null && !validSet) {
                throw new IllegalArgumentException(rulePath + ".set must be a non-empty presentation object.");
            }
            if (ruleMap.containsKey("effect") && effectVal != null && !validEffect) {
                throw new IllegalArgumentException(rulePath + ".effect must be a non-empty presentation object.");
            }
            if (validSet) {
                validatePresentationOverrideMap((Map<?, ?>) setVal, rulePath + ".set");
            }
            if (validEffect) {
                validatePresentationOverrideMap((Map<?, ?>) effectVal, rulePath + ".effect");
            }
        }
    }

    private void validatePresentationOverrideMap(Map<?, ?> presentationMap, String path) {
        for (Map.Entry<?, ?> entry : presentationMap.entrySet()) {
            Object rawKey = entry.getKey();
            if (!(rawKey instanceof String key) || !PRESENTATION_PROPERTIES.contains(key)) {
                throw new IllegalArgumentException(path + " contains unsupported presentation property '" + rawKey + "'.");
            }
            Object val = entry.getValue();
            switch (key) {
                case "presenter", "variant" -> {
                    if (!(val instanceof String s) || !PRESENTATION_PRESENTERS.contains(s)) {
                        throw new IllegalArgumentException(path + "." + key + " has unsupported value '" + val + "'.");
                    }
                }
                case "tone", "toneTrue", "toneFalse" -> {
                    if (!(val instanceof String s) || !PRESENTATION_TONES.contains(s)) {
                        throw new IllegalArgumentException(path + "." + key + " has unsupported value '" + val + "'.");
                    }
                }
                case "appearance" -> {
                    if (!(val instanceof String s) || !PRESENTATION_APPEARANCES.contains(s)) {
                        throw new IllegalArgumentException(path + ".appearance has unsupported value '" + val + "'.");
                    }
                }
                case "icon", "iconTrue", "iconFalse", "label", "labelTrue", "labelFalse", "badge", "tooltip" -> {
                    if (!(val instanceof String s) || s.isBlank()) {
                        throw new IllegalArgumentException(path + "." + key + " must be a non-empty string.");
                    }
                }
                case "prefix", "suffix" -> {
                    if (!(val instanceof String s) || s.isBlank()) {
                        throw new IllegalArgumentException(path + "." + key + " must be a non-empty string.");
                    }
                }
                case "valuePresentation", "visualization" -> {
                    if (!(val instanceof Map<?, ?>)) {
                        throw new IllegalArgumentException(path + "." + key + " must be an object.");
                    }
                }
                case "interactions" -> {
                    if (!(val instanceof Map<?, ?> interMap)) {
                        throw new IllegalArgumentException(path + ".interactions must be an object.");
                    }
                    for (Map.Entry<?, ?> interEntry : interMap.entrySet()) {
                        if (!(interEntry.getKey() instanceof String interKey)
                                || !PRESENTATION_INTERACTIONS.contains(interKey)) {
                            throw new IllegalArgumentException(path + ".interactions contains unsupported property '"
                                    + interEntry.getKey() + "'.");
                        }
                        if ("quickView".equals(interKey)) {
                            if (!(interEntry.getValue() instanceof Map<?, ?> quickViewMap)
                                    || quickViewMap.isEmpty()) {
                                throw new IllegalArgumentException(path + ".interactions.quickView"
                                        + " must be a non-empty object.");
                            }
                        } else if (!(interEntry.getValue() instanceof Boolean)) {
                            throw new IllegalArgumentException(path + ".interactions." + interKey
                                    + " must be a boolean.");
                        }
                    }
                }
                default -> { }
            }
        }
    }

    private void validateConditionalValidationRules(Object parsedValue, String propertyPath) {
        if (!(parsedValue instanceof List<?> rules)) {
            throw new IllegalArgumentException(propertyPath + " must be an array of conditional validation rules.");
        }

        for (int index = 0; index < rules.size(); index++) {
            Object rule = rules.get(index);
            String rulePath = propertyPath + "[" + index + "]";
            if (!(rule instanceof Map<?, ?> ruleMap)) {
                throw new IllegalArgumentException(rulePath + " must be an object.");
            }
            if (!ruleMap.containsKey("condition")) {
                throw new IllegalArgumentException(rulePath + ".condition is required.");
            }
            validateJsonLogicCondition(ruleMap.get("condition"), rulePath + ".condition", true);
            Object validators = ruleMap.get("validators");
            if (!(validators instanceof Map<?, ?> validatorMap) || validatorMap.isEmpty()) {
                throw new IllegalArgumentException(rulePath + ".validators must be a non-empty object.");
            }
        }
    }

    private void validateJsonLogicCondition(Object expression, String propertyPath, boolean allowNull) {
        JSON_LOGIC_VALIDATOR.validateCondition(expression, propertyPath, allowNull);
    }

    private Object parseDependsOn(String value) {
        Object parsed = parseNestedExtraPropertyValue(value);
        if (parsed instanceof List<?> || parsed instanceof Map<?, ?>) {
            return parsed;
        }
        String normalized = value == null ? "" : value.trim();
        if (normalized.isEmpty()) {
            return List.of();
        }
        return Arrays.stream(normalized.split(","))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .toList();
    }

    private boolean looksLikeStructuredLiteral(String value) {
        return (value.startsWith("{") && value.endsWith("}"))
                || (value.startsWith("[") && value.endsWith("]"))
                || (value.startsWith("\"") && value.endsWith("\""));
    }

    private List<?> resolveEnumValues(Schema<?> property) {
        if (property == null) {
            return null;
        }
        if (property.getEnum() != null && !property.getEnum().isEmpty()) {
            return property.getEnum();
        }
        if (property.getItems() != null && property.getItems().getEnum() != null && !property.getItems().getEnum().isEmpty()) {
            return property.getItems().getEnum();
        }
        return null;
    }

    private void applyTableView(Schema<?> schema, Class<?> rawClass) {
        if (schema == null || rawClass == null) {
            return;
        }
        var tableView = rawClass.getAnnotation(org.praxisplatform.uischema.annotation.TableView.class);
        if (tableView == null) {
            return;
        }
        Map<String, Schema> properties = collectDirectTableProperties(schema);
        if (properties.isEmpty()) {
            return;
        }
        Map<String, Integer> columnOrder = new LinkedHashMap<>();
        int index = 0;
        for (String col : tableView.columns()) {
            if (col != null && !col.isBlank()) {
                columnOrder.putIfAbsent(col.trim(), index++);
            }
        }
        Set<String> pinnedStart = new LinkedHashSet<>();
        for (String col : tableView.pinnedStart()) {
            if (col != null && !col.isBlank()) {
                pinnedStart.add(col.trim());
            }
        }
        Set<String> pinnedEnd = new LinkedHashSet<>();
        for (String col : tableView.pinnedEnd()) {
            if (col != null && !col.isBlank()) {
                String clean = col.trim();
                if (pinnedStart.contains(clean)) {
                    throw new IllegalArgumentException(
                            "@TableView cannot pin the same column in both pinnedStart and pinnedEnd: " + clean);
                }
                pinnedEnd.add(clean);
            }
        }
        for (Map.Entry<String, Schema> entry : properties.entrySet()) {
            String propName = entry.getKey();
            Schema<?> propSchema = entry.getValue();
            if (propSchema == null) {
                continue;
            }
            Map<String, Object> xUi = getUIExtensionMap(propSchema);
            Integer order = columnOrder.get(propName);
            if (order != null) {
                xUi.put(FieldConfigProperties.TABLE_ORDER.getValue(), order);
            } else {
                xUi.put(FieldConfigProperties.TABLE_HIDDEN.getValue(), true);
            }
            if (pinnedStart.contains(propName)) {
                xUi.put(FieldConfigProperties.PINNED.getValue(), "start");
            } else if (pinnedEnd.contains(propName)) {
                xUi.put(FieldConfigProperties.PINNED.getValue(), "end");
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Map<String, Schema> collectDirectTableProperties(Schema<?> schema) {
        Map<String, Schema> combined = new LinkedHashMap<>();
        if (schema.getProperties() != null) {
            combined.putAll(schema.getProperties());
        }
        if (schema.getAllOf() != null) {
            for (Schema<?> sub : schema.getAllOf()) {
                if (sub != null && sub.get$ref() == null && sub.getProperties() != null) {
                    combined.putAll(sub.getProperties());
                }
            }
        }
        return combined;
    }

    private void applyRegisteredFilterInheritance(
            Schema<?> schema,
            Class<?> rawClass,
            io.swagger.v3.core.converter.ModelConverterContext context
    ) {
        if (schema == null || rawClass == null || context == null) {
            return;
        }
        Class<?> responseDtoClass = filterResponsePairs.get(rawClass);
        if (responseDtoClass == null || responseDtoClass == rawClass) {
            return;
        }
        Schema<?> responseSchema = context.resolve(
                new io.swagger.v3.core.converter.AnnotatedType(responseDtoClass).resolveAsRef(false));
        FilterFieldMetadataInheritanceSupport.inheritToOpenApiFilterSchema(
                schema,
                rawClass,
                responseSchema,
                responseDtoClass,
                context.getDefinedModels()
        );
    }

    private void applyFilterableMetadata(Schema<?> property, Annotation[] annotations) {
        Filterable filterable = ResolverUtils.getAnnotation(Filterable.class, annotations);
        if (filterable == null) {
            return;
        }
        if (filterable.primarySearch()) {
            getUIExtensionMap(property).put(FieldConfigProperties.PRIMARY_SEARCH.getValue(), true);
        }
        if (filterable.inline()) {
            getUIExtensionMap(property).put(FieldConfigProperties.INLINE_FILTER.getValue(), true);
        }
        if ((filterable.operation() == Filterable.FilterOperation.IN
                || filterable.operation() == Filterable.FilterOperation.NOT_IN)
                && "array".equals(schemaType(property))) {
            Map<String, Object> uiExtension = getUIExtensionMap(property);
            uiExtension.put(FieldConfigProperties.MULTIPLE.getValue(), true);
            UISchema uiSchema = ResolverUtils.getAnnotation(UISchema.class, annotations);
            if (uiSchema == null || uiSchema.controlType() == FieldControlType.AUTO) {
                promoteArrayMultiSelectIfDefaulted(uiExtension, true);
            }
        }
    }

    private void promoteArrayMultiSelectIfDefaulted(Map<String, Object> uiExtension, boolean includeOptions) {
        boolean hasRemoteEndpoint = hasNonEmptyUiValue(uiExtension.get(FieldConfigProperties.ENDPOINT.getValue()));
        boolean hasOptions = includeOptions && hasNonEmptyUiValue(uiExtension.get("options"));
        if (!hasRemoteEndpoint && !hasOptions) {
            return;
        }
        Object currentControlType = uiExtension.get(FieldConfigProperties.CONTROL_TYPE.getValue());
        if (currentControlType == null
                || FieldControlType.CHIP_INPUT.getValue().equals(currentControlType)
                || FieldControlType.INPUT.getValue().equals(currentControlType)
                || FieldControlType.ARRAY.getValue().equals(currentControlType)) {
            uiExtension.put(
                    FieldConfigProperties.CONTROL_TYPE.getValue(),
                    FieldControlType.MULTI_SELECT.getValue()
            );
        }
    }

    private void promoteScalarSelectIfDefaulted(Map<String, Object> uiExtension) {
        if (!hasNonEmptyUiValue(uiExtension.get("options"))
                || hasNonEmptyUiValue(uiExtension.get(FieldConfigProperties.ENDPOINT.getValue()))
                || hasNonEmptyUiValue(uiExtension.get("optionSource"))) {
            return;
        }
        Object currentControlType = uiExtension.get(FieldConfigProperties.CONTROL_TYPE.getValue());
        if (currentControlType == null
                || FieldControlType.INPUT.getValue().equals(currentControlType)
                || FieldControlType.NUMERIC_TEXT_BOX.getValue().equals(currentControlType)
                || FieldControlType.EMAIL_INPUT.getValue().equals(currentControlType)
                || FieldControlType.PHONE.getValue().equals(currentControlType)
                || FieldControlType.URL_INPUT.getValue().equals(currentControlType)) {
            uiExtension.put(
                    FieldConfigProperties.CONTROL_TYPE.getValue(),
                    FieldControlType.SELECT.getValue()
            );
        }
    }

    private boolean hasNonEmptyUiValue(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof String str) {
            return org.springframework.util.StringUtils.hasText(str);
        }
        if (value instanceof java.util.Collection<?> collection) {
            return !collection.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return !map.isEmpty();
        }
        return true;
    }

    private static final java.util.regex.Pattern SEMANTIC_DIMENSION_KEY_PATTERN =
            java.util.regex.Pattern.compile(
                    org.praxisplatform.uischema.annotation.SemanticDimension.CANONICAL_TOKEN_PATTERN);

    private void applyContextScopeBinding(Schema<?> property, Annotation[] annotations) {
        var binding = ResolverUtils.getAnnotation(
                org.praxisplatform.uischema.annotation.ContextScopeBinding.class,
                annotations
        );
        if (binding != null) {
            getUIExtensionMap(property).put(
                    FieldConfigProperties.CONTEXT_BINDING.getValue(),
                    serializeContextScopeBinding(binding)
            );
        }
    }

    private void applySemanticDimension(Schema<?> property, Annotation[] annotations) {
        var dimension = ResolverUtils.getAnnotation(
                org.praxisplatform.uischema.annotation.SemanticDimension.class,
                annotations
        );
        if (dimension == null) {
            return;
        }
        String raw = dimension.value();
        if (raw == null || raw.isEmpty() || !raw.equals(raw.trim())
                || !SEMANTIC_DIMENSION_KEY_PATTERN.matcher(raw).matches()) {
            LOGGER.warn(
                    "Ignoring invalid @SemanticDimension value '{}' on property '{}' (expected pattern {})",
                    raw,
                    property.getName(),
                    org.praxisplatform.uischema.annotation.SemanticDimension.CANONICAL_TOKEN_PATTERN
            );
            return;
        }
        getUIExtensionMap(property).put(
                FieldConfigProperties.SEMANTIC_DIMENSION_KEY.getValue(),
                raw
        );
    }

    private void applyDraftCleared(Schema<?> property, Annotation[] annotations) {
        var draftCleared = ResolverUtils.getAnnotation(
                org.praxisplatform.uischema.annotation.DraftCleared.class,
                annotations
        );
        if (draftCleared != null) {
            getUIExtensionMap(property).put(FieldConfigProperties.DRAFT_CLEARED.getValue(), true);
        }
    }

    private void applyResourceState(Schema<?> property, Annotation[] annotations) {
        var resourceState = ResolverUtils.getAnnotation(
                org.praxisplatform.uischema.annotation.ResourceState.class,
                annotations
        );
        if (resourceState == null) {
            return;
        }
        Map<String, Object> stateMap = new LinkedHashMap<>();
        List<String> initial = Arrays.stream(resourceState.initialStates())
                .filter(org.springframework.util.StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .toList();
        List<String> putMutable = Arrays.stream(resourceState.putMutableStates())
                .filter(org.springframework.util.StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .toList();
        if (!initial.isEmpty()) {
            stateMap.put("initialStates", initial);
        }
        if (!putMutable.isEmpty()) {
            stateMap.put("putMutableStates", putMutable);
        }
        getUIExtensionMap(property).put(FieldConfigProperties.RESOURCE_STATE.getValue(), stateMap);
    }

    public static Map<String, Object> serializeContextScopeBinding(
            org.praxisplatform.uischema.annotation.ContextScopeBinding binding
    ) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("dimension", binding.dimension().wireValue());
        map.put("lockWhenActive", binding.lockWhenActive());
        if (org.springframework.util.StringUtils.hasText(binding.targetField())) {
            map.put("targetField", binding.targetField().trim());
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    public static Map<String, Object> serializeFormLayout(
            org.praxisplatform.uischema.annotation.UiFormLayout formLayout
    ) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("mode", formLayout.mode() != null
                ? formLayout.mode().wireValue()
                : org.praxisplatform.uischema.annotation.LayoutMode.FLAT.wireValue());
        if (formLayout.sections().length > 0) {
            List<org.praxisplatform.uischema.annotation.UiSection> orderedSections = Arrays.stream(formLayout.sections())
                    .sorted(java.util.Comparator.comparingInt(org.praxisplatform.uischema.annotation.UiSection::order))
                    .toList();
            List<Map<String, Object>> sections = new ArrayList<>(orderedSections.size());
            for (org.praxisplatform.uischema.annotation.UiSection section : orderedSections) {
                Map<String, Object> sectionMap = new LinkedHashMap<>();
                sectionMap.put("id", section.id() != null ? section.id().trim() : "");
                sectionMap.put("title", section.title() != null ? section.title().trim() : "");
                if (org.springframework.util.StringUtils.hasText(section.subtitle())) {
                    sectionMap.put("subtitle", section.subtitle().trim());
                }
                if (org.springframework.util.StringUtils.hasText(section.icon())) {
                    sectionMap.put("icon", section.icon().trim());
                }
                sectionMap.put("order", section.order());
                List<String> groups = Arrays.stream(section.groups())
                        .filter(org.springframework.util.StringUtils::hasText)
                        .map(String::trim)
                        .toList();
                if (!groups.isEmpty()) {
                    sectionMap.put("groups", groups);
                }
                sections.add(java.util.Collections.unmodifiableMap(sectionMap));
            }
            map.put("sections", List.copyOf(sections));
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    public static Map<String, Object> serializeResourceProgression(
            org.praxisplatform.uischema.annotation.ResourceProgression progression
    ) {
        Map<String, Object> map = new LinkedHashMap<>();
        putText(map, "title", progression.title());
        putText(map, "currentLevelField", progression.currentLevelField());
        putText(map, "currentStepField", progression.currentStepField());
        putText(map, "maxLevelField", progression.maxLevelField());
        putText(map, "nextStepField", progression.nextStepField());
        putText(map, "nextEligibleDateField", progression.nextEligibleDateField());
        putText(map, "remainingDaysField", progression.remainingDaysField());
        putText(map, "scoreField", progression.scoreField());
        putText(map, "unitLabel", progression.unitLabel());
        putText(map, "statusField", progression.statusField());
        return java.util.Collections.unmodifiableMap(map);
    }

    public static Map<String, Object> serializeResourceTimeline(
            org.praxisplatform.uischema.annotation.ResourceTimeline timeline
    ) {
        Map<String, Object> map = new LinkedHashMap<>();
        putText(map, "title", timeline.title());
        putText(map, "startDateField", timeline.startDateField());
        putText(map, "endDateField", timeline.endDateField());
        putText(map, "referenceDateField", timeline.referenceDateField());
        putText(map, "statusField", timeline.statusField());
        putText(map, "categoryField", timeline.categoryField());
        putText(map, "labelField", timeline.labelField());
        putText(map, "durationField", timeline.durationField());
        putText(map, "actorField", timeline.actorField());
        return java.util.Collections.unmodifiableMap(map);
    }

    public static Map<String, Object> serializeResourceSchedule(
            org.praxisplatform.uischema.annotation.ResourceSchedule schedule
    ) {
        Map<String, Object> map = new LinkedHashMap<>();
        putText(map, "title", schedule.title());
        putText(map, "startTimeField", schedule.startTimeField());
        putText(map, "endTimeField", schedule.endTimeField());
        putText(map, "timezoneField", schedule.timezoneField());
        putText(map, "recurrenceField", schedule.recurrenceField());
        putText(map, "dayOfWeekField", schedule.dayOfWeekField());
        putText(map, "shiftField", schedule.shiftField());
        putText(map, "capacityField", schedule.capacityField());
        putText(map, "allocatedField", schedule.allocatedField());
        putText(map, "statusField", schedule.statusField());
        return java.util.Collections.unmodifiableMap(map);
    }

    public static Map<String, Object> serializeResourceTimelineLanes(
            org.praxisplatform.uischema.annotation.ResourceTimelineLanes timelineLanes
    ) {
        Map<String, Object> map = new LinkedHashMap<>();
        putText(map, "title", timelineLanes.title());
        putText(map, "subtitle", timelineLanes.subtitle());
        putText(map, "laneKeyField", timelineLanes.laneKeyField());
        putText(map, "laneLabelField", timelineLanes.laneLabelField());
        putText(map, "groupField", timelineLanes.groupField());
        putText(map, "titleField", timelineLanes.titleField());
        putText(map, "subtitleField", timelineLanes.subtitleField());
        putText(map, "startDateField", timelineLanes.startDateField());
        putText(map, "endDateField", timelineLanes.endDateField());
        putText(map, "kindField", timelineLanes.kindField());
        putText(map, "statusField", timelineLanes.statusField());
        putText(map, "categoryField", timelineLanes.categoryField());
        putText(map, "toneField", timelineLanes.toneField());
        putText(map, "iconField", timelineLanes.iconField());
        putText(map, "badgeField", timelineLanes.badgeField());
        putText(map, "referenceDateField", timelineLanes.referenceDateField());
        putText(map, "openEndedPolicy", timelineLanes.openEndedPolicy());
        putText(map, "mutuallyExclusiveGroupField", timelineLanes.mutuallyExclusiveGroupField());
        return java.util.Collections.unmodifiableMap(map);
    }

    public static Map<String, Object> serializeResourceRelationshipGraph(
            org.praxisplatform.uischema.annotation.ResourceRelationshipGraph graph
    ) {
        Map<String, Object> map = new LinkedHashMap<>();
        putText(map, "title", graph.title());
        putText(map, "nodesPath", graph.nodesPath());
        putText(map, "edgesPath", graph.edgesPath());
        putText(map, "groupsPath", graph.groupsPath());
        putText(map, "sourcesPath", graph.sourcesPath());
        putText(map, "nodeIdField", graph.nodeIdField());
        putText(map, "nodeTypeField", graph.nodeTypeField());
        putText(map, "nodeLabelField", graph.nodeLabelField());
        putText(map, "nodeSubtitleField", graph.nodeSubtitleField());
        putText(map, "nodeStatusField", graph.nodeStatusField());
        putText(map, "nodeGroupIdField", graph.nodeGroupIdField());
        putText(map, "edgeIdField", graph.edgeIdField());
        putText(map, "edgeSourceField", graph.edgeSourceField());
        putText(map, "edgeTargetField", graph.edgeTargetField());
        putText(map, "edgeRelationField", graph.edgeRelationField());
        putText(map, "edgeLabelField", graph.edgeLabelField());
        putText(map, "edgeEvidenceField", graph.edgeEvidenceField());
        putText(map, "edgeTimestampField", graph.edgeTimestampField());
        putText(map, "edgeConfidenceField", graph.edgeConfidenceField());
        putText(map, "edgeSourceRefsField", graph.edgeSourceRefsField());
        putText(map, "defaultAlgorithm", graph.defaultAlgorithm());
        putText(map, "defaultOrientation", graph.defaultOrientation());
        putText(map, "anchorNodeId", graph.anchorNodeId());
        return java.util.Collections.unmodifiableMap(map);
    }

    private static void putText(Map<String, Object> target, String key, String value) {
        if (org.springframework.util.StringUtils.hasText(value)) {
            target.put(key, value.trim());
        }
    }

    private void applyUiFileAttachment(Schema<?> property, Annotation[] annotations) {
        List<org.praxisplatform.uischema.annotation.UiFileAttachment> attachments =
                ResolverUtils.getAnnotationsInPrecedenceOrder(
                        org.praxisplatform.uischema.annotation.UiFileAttachment.class, annotations);
        if (attachments.isEmpty()) {
            return;
        }
        Map<String, Object> merged = new LinkedHashMap<>();
        for (org.praxisplatform.uischema.annotation.UiFileAttachment attachment : attachments) {
            merged.putAll(serializeUiFileAttachment(attachment));
        }
        if (merged.isEmpty()) {
            return;
        }
        Map<String, Object> uiExtension = getUIExtensionMap(property);
        if (property.getName() != null) {
            OpenApiUiUtils.populateUiName(uiExtension, property.getName());
            OpenApiUiUtils.populateUiLabel(uiExtension, property.getTitle(), property.getName());
        }
        uiExtension.put(FieldConfigProperties.FILE_ATTACHMENT.getValue(), java.util.Collections.unmodifiableMap(merged));
    }

    private void applyUiFileBinding(Schema<?> property, Annotation[] annotations) {
        List<org.praxisplatform.uischema.annotation.UiFileBinding> bindings =
                ResolverUtils.getAnnotationsInPrecedenceOrder(
                        org.praxisplatform.uischema.annotation.UiFileBinding.class, annotations);
        if (bindings.isEmpty()) {
            return;
        }
        Map<String, Object> merged = new LinkedHashMap<>();
        for (org.praxisplatform.uischema.annotation.UiFileBinding binding : bindings) {
            merged.putAll(serializeUiFileBinding(binding));
        }
        if (!merged.containsKey("valueMode") && isStringFileBindingTarget(property)) {
            merged.put("valueMode", org.praxisplatform.uischema.annotation.FileValueMode.ID.wireValue());
        }
        if (merged.isEmpty()) {
            return;
        }
        Map<String, Object> uiExtension = getUIExtensionMap(property);
        if (property.getName() != null) {
            OpenApiUiUtils.populateUiName(uiExtension, property.getName());
            OpenApiUiUtils.populateUiLabel(uiExtension, property.getTitle(), property.getName());
        }
        uiExtension.put(FieldConfigProperties.FILE_BINDING.getValue(), java.util.Collections.unmodifiableMap(merged));
    }

    private boolean isStringFileBindingTarget(Schema<?> property) {
        if (property == null || !"string".equals(schemaType(property))) {
            return false;
        }
        String format = property.getFormat();
        return !"binary".equals(format) && !"byte".equals(format);
    }

    public static Map<String, Object> serializeUiDrawer(
            org.praxisplatform.uischema.annotation.UiDrawer drawer
    ) {
        if (drawer == null) {
            return Map.of();
        }
        Map<String, Object> map = new LinkedHashMap<>();
        putText(map, "title", drawer.title());
        putText(map, "subtitleField", drawer.subtitleField());
        putText(map, "width", drawer.width());
        Boolean showQuickView = drawer.showQuickView() != null ? drawer.showQuickView().toBoolean() : null;
        if (showQuickView != null) {
            map.put("showQuickView", showQuickView);
        }
        org.praxisplatform.uischema.annotation.DrawerRelation[] relations = drawer.relations();
        if (relations != null && relations.length > 0) {
            List<Map<String, Object>> serializedRelations = new ArrayList<>(relations.length);
            for (org.praxisplatform.uischema.annotation.DrawerRelation relation : relations) {
                serializedRelations.add(serializeDrawerRelation(relation));
            }
            map.put("relations", List.copyOf(serializedRelations));
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    public static Map<String, Object> serializeDrawerRelation(
            org.praxisplatform.uischema.annotation.DrawerRelation relation
    ) {
        if (relation == null
                || !org.springframework.util.StringUtils.hasText(relation.title())
                || !org.springframework.util.StringUtils.hasText(relation.resourcePath())) {
            throw new IllegalArgumentException(
                    "@DrawerRelation requires non-blank title and resourcePath.");
        }
        Map<String, Object> map = new LinkedHashMap<>();
        if (org.springframework.util.StringUtils.hasText(relation.id())) {
            map.put("id", relation.id().trim());
        }
        map.put("title", relation.title().trim());
        putText(map, "resourceKey", relation.resourceKey());
        map.put("resourcePath", relation.resourcePath().trim());
        putText(map, "parentField", relation.parentField());
        List<Map<String, Object>> bindings = serializeFilterBindings(relation.filterBindings());
        if (!bindings.isEmpty()) {
            map.put("filterBindings", bindings);
        }
        putText(map, "icon", relation.icon());
        if (relation.order() != 0) {
            map.put("order", relation.order());
        }
        if (relation.primary()) {
            map.put("primary", true);
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    public static List<Map<String, Object>> serializeFilterBindings(
            org.praxisplatform.uischema.annotation.FilterBinding[] bindings
    ) {
        if (bindings == null || bindings.length == 0) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>(bindings.length);
        for (org.praxisplatform.uischema.annotation.FilterBinding binding : bindings) {
            result.add(serializeFilterBinding(binding));
        }
        return List.copyOf(result);
    }

    public static Map<String, Object> serializeFilterBinding(
            org.praxisplatform.uischema.annotation.FilterBinding binding
    ) {
        if (binding == null
                || !org.springframework.util.StringUtils.hasText(binding.sourceField())
                || !org.springframework.util.StringUtils.hasText(binding.targetFilterField())) {
            throw new IllegalArgumentException(
                    "@FilterBinding requires non-blank sourceField and targetFilterField.");
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("sourceField", binding.sourceField().trim());
        map.put("targetFilterField", binding.targetFilterField().trim());
        putText(map, "operator", binding.operator());
        if (binding.required()) {
            map.put("required", true);
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    public static Map<String, Object> serializeUiKpiBand(
            org.praxisplatform.uischema.annotation.UiKpiBand kpiBand
    ) {
        if (kpiBand == null) {
            return Map.of();
        }
        org.praxisplatform.uischema.annotation.UiKpiBandItem[] items = kpiBand.items();
        if (items == null || items.length == 0) {
            throw new IllegalArgumentException("@UiKpiBand requires at least one @UiKpiBandItem.");
        }
        Map<String, Object> map = new LinkedHashMap<>();
        putText(map, "title", kpiBand.title());
        List<Map<String, Object>> serializedItems = new ArrayList<>(items.length);
        java.util.Set<String> seenIds = new java.util.LinkedHashSet<>();
        for (org.praxisplatform.uischema.annotation.UiKpiBandItem item : items) {
            if (item == null
                    || !org.springframework.util.StringUtils.hasText(item.id())
                    || !org.springframework.util.StringUtils.hasText(item.label())) {
                throw new IllegalArgumentException("@UiKpiBandItem requires non-blank id and label.");
            }
            String id = item.id().trim();
            if (!seenIds.add(id)) {
                throw new IllegalArgumentException("Duplicate @UiKpiBandItem id: " + id);
            }
            org.praxisplatform.uischema.annotation.KpiAggregation aggregation = item.aggregation() == null
                    ? org.praxisplatform.uischema.annotation.KpiAggregation.COUNT
                    : item.aggregation();
            if (aggregation == org.praxisplatform.uischema.annotation.KpiAggregation.SUM
                    && !org.springframework.util.StringUtils.hasText(item.field())) {
                throw new IllegalArgumentException(
                        "@UiKpiBandItem '" + id + "' with aggregation SUM requires a non-blank field.");
            }
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", id);
            entry.put("label", item.label().trim());
            entry.put("aggregation", aggregation.wireValue());
            putText(entry, "field", item.field());
            putText(entry, "keyFilterField", item.keyFilterField());
            putText(entry, "filterValue", item.filterValue());
            putText(entry, "icon", item.icon());
            putText(entry, "tone", item.tone());
            putText(entry, "format", item.format());
            if (item.order() != 0) {
                entry.put("order", item.order());
            }
            serializedItems.add(java.util.Collections.unmodifiableMap(entry));
        }
        map.put("items", List.copyOf(serializedItems));
        return java.util.Collections.unmodifiableMap(map);
    }

    public static Map<String, Object> serializeUiFileAttachment(
            org.praxisplatform.uischema.annotation.UiFileAttachment attachment
    ) {
        if (attachment == null) {
            return Map.of();
        }
        if (attachment.maxFileSizeBytes() < -1L) {
            throw new IllegalArgumentException(
                    "@UiFileAttachment.maxFileSizeBytes must be -1 (unset) or >= 0 (got " + attachment.maxFileSizeBytes() + ").");
        }
        if (attachment.maxFiles() < -1) {
            throw new IllegalArgumentException(
                    "@UiFileAttachment.maxFiles must be -1 (unset) or >= 0 (got " + attachment.maxFiles() + ").");
        }
        Map<String, Object> map = new LinkedHashMap<>();
        putText(map, "resourcePath", attachment.resourcePath());
        putText(map, "category", attachment.category());
        List<String> mimeTypes = normalizeStringArray(attachment.acceptedMimeTypes());
        if (!mimeTypes.isEmpty()) {
            map.put("acceptedMimeTypes", mimeTypes);
        }
        if (attachment.maxFileSizeBytes() >= 0L) {
            map.put("maxFileSizeBytes", attachment.maxFileSizeBytes());
        }
        if (attachment.maxFiles() >= 0) {
            map.put("maxFiles", attachment.maxFiles());
        }
        Boolean multiple = attachment.multiple() != null ? attachment.multiple().toBoolean() : null;
        if (multiple != null) {
            map.put("multiple", multiple);
        }
        Boolean allowPreview = attachment.allowPreview() != null ? attachment.allowPreview().toBoolean() : null;
        if (allowPreview != null) {
            map.put("allowPreview", allowPreview);
        }
        Boolean allowDownload = attachment.allowDownload() != null ? attachment.allowDownload().toBoolean() : null;
        if (allowDownload != null) {
            map.put("allowDownload", allowDownload);
        }
        Boolean allowDelete = attachment.allowDelete() != null ? attachment.allowDelete().toBoolean() : null;
        if (allowDelete != null) {
            map.put("allowDelete", allowDelete);
        }
        if (attachment.previewMode() != null && attachment.previewMode().isExplicit()) {
            map.put("previewMode", attachment.previewMode().wireValue());
        }
        if (attachment.valueMode() != null && attachment.valueMode().isExplicit()) {
            map.put("valueMode", attachment.valueMode().wireValue());
        }
        if (attachment.stagingMode() != null && attachment.stagingMode().isExplicit()) {
            map.put("stagingMode", attachment.stagingMode().wireValue());
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    public static Map<String, Object> serializeUiFileBinding(
            org.praxisplatform.uischema.annotation.UiFileBinding binding
    ) {
        if (binding == null) {
            return Map.of();
        }
        if (binding.maxFileSizeBytes() < -1L) {
            throw new IllegalArgumentException(
                    "@UiFileBinding.maxFileSizeBytes must be -1 (unset) or >= 0 (got " + binding.maxFileSizeBytes() + ").");
        }
        Map<String, Object> map = new LinkedHashMap<>();
        putText(map, "fileIdField", binding.fileIdField());
        putText(map, "fileNameField", binding.fileNameField());
        putText(map, "mimeTypeField", binding.mimeTypeField());
        putText(map, "fileSizeField", binding.fileSizeField());
        putText(map, "uploadEndpoint", binding.uploadEndpoint());
        putText(map, "downloadEndpointTemplate", binding.downloadEndpointTemplate());
        List<String> mimeTypes = normalizeStringArray(binding.acceptedMimeTypes());
        if (!mimeTypes.isEmpty()) {
            map.put("acceptedMimeTypes", mimeTypes);
        }
        if (binding.maxFileSizeBytes() >= 0L) {
            map.put("maxFileSizeBytes", binding.maxFileSizeBytes());
        }
        if (binding.previewMode() != null && binding.previewMode().isExplicit()) {
            map.put("previewMode", binding.previewMode().wireValue());
        }
        if (binding.valueMode() != null && binding.valueMode().isExplicit()) {
            map.put("valueMode", binding.valueMode().wireValue());
        }
        if (binding.stagingMode() != null && binding.stagingMode().isExplicit()) {
            map.put("stagingMode", binding.stagingMode().wireValue());
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    private static List<String> normalizeStringArray(String[] values) {
        if (values == null || values.length == 0) {
            return List.of();
        }
        List<String> normalized = new ArrayList<>();
        for (String value : values) {
            if (org.springframework.util.StringUtils.hasText(value)) {
                normalized.add(value.trim());
            }
        }
        return normalized.isEmpty() ? List.of() : List.copyOf(normalized);
    }
}
