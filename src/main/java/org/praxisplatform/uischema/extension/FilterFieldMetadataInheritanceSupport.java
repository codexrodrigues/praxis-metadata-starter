package org.praxisplatform.uischema.extension;

import io.swagger.v3.oas.models.media.Schema;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.ContextScopeBinding;
import org.praxisplatform.uischema.annotation.DomainLineage;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Herda metadados omitidos de {@code @UISchema} ({@code icon}, {@code endpoint}, {@code valueField},
 * {@code displayField} e {@code options}), formatacao numerica/temporal e identidade semantica
 * ({@code contextBinding}, {@code resourceReference} e {@code semanticDimensionKey}) do {@code ResponseDTO}
 * (ou de propriedade irma do proprio {@code FilterDTO} com mesma {@code relation} para opcoes/endpoint)
 * para propriedades correspondentes de um {@code FilterDTO}, respeitando compatibilidade de predicado,
 * bloqueios de omnibox/auto-referencia e precedencia absoluta de metadados explicitos no {@code FilterDTO}.
 */
public final class FilterFieldMetadataInheritanceSupport {

    private static final String X_UI = "x-ui";
    private static final List<String> INHERITABLE_KEYS = List.of(
            FieldConfigProperties.ICON.getValue(),
            FieldConfigProperties.ENDPOINT.getValue(),
            FieldConfigProperties.VALUE_FIELD.getValue(),
            FieldConfigProperties.DISPLAY_FIELD.getValue(),
            "options"
    );
    private static final Set<Filterable.FilterOperation> NON_OPTION_OPERATIONS = EnumSet.of(
            Filterable.FilterOperation.LIKE,
            Filterable.FilterOperation.NOT_LIKE,
            Filterable.FilterOperation.STARTS_WITH,
            Filterable.FilterOperation.ENDS_WITH,
            Filterable.FilterOperation.IS_NULL,
            Filterable.FilterOperation.IS_NOT_NULL,
            Filterable.FilterOperation.IS_TRUE,
            Filterable.FilterOperation.IS_FALSE,
            Filterable.FilterOperation.IN_LAST_DAYS,
            Filterable.FilterOperation.IN_NEXT_DAYS,
            Filterable.FilterOperation.SIZE_GT,
            Filterable.FilterOperation.SIZE_EQ,
            Filterable.FilterOperation.SIZE_LT,
            Filterable.FilterOperation.BETWEEN,
            Filterable.FilterOperation.BETWEEN_EXCLUSIVE,
            Filterable.FilterOperation.NOT_BETWEEN,
            Filterable.FilterOperation.OUTSIDE_RANGE,
            Filterable.FilterOperation.GREATER_THAN,
            Filterable.FilterOperation.GREATER_OR_EQUAL,
            Filterable.FilterOperation.LESS_THAN,
            Filterable.FilterOperation.LESS_OR_EQUAL,
            Filterable.FilterOperation.ON_DATE,
            Filterable.FilterOperation.EFFECTIVE_ON_DATE
    );
    private static final Set<Filterable.FilterOperation> DISCRETE_SEMANTIC_OPERATIONS = EnumSet.of(
            Filterable.FilterOperation.EQUAL,
            Filterable.FilterOperation.NOT_EQUAL,
            Filterable.FilterOperation.IN,
            Filterable.FilterOperation.NOT_IN
    );
    private static final Set<Filterable.FilterOperation> ORDERED_OR_RANGE_SEMANTIC_OPERATIONS = EnumSet.of(
            Filterable.FilterOperation.BETWEEN,
            Filterable.FilterOperation.BETWEEN_EXCLUSIVE,
            Filterable.FilterOperation.NOT_BETWEEN,
            Filterable.FilterOperation.OUTSIDE_RANGE,
            Filterable.FilterOperation.GREATER_THAN,
            Filterable.FilterOperation.GREATER_OR_EQUAL,
            Filterable.FilterOperation.LESS_THAN,
            Filterable.FilterOperation.LESS_OR_EQUAL,
            Filterable.FilterOperation.ON_DATE,
            Filterable.FilterOperation.EFFECTIVE_ON_DATE
    );
    private static final Set<Filterable.FilterOperation> NON_SEMANTIC_OPERATIONS = EnumSet.of(
            Filterable.FilterOperation.IS_NULL,
            Filterable.FilterOperation.IS_NOT_NULL,
            Filterable.FilterOperation.IS_TRUE,
            Filterable.FilterOperation.IS_FALSE,
            Filterable.FilterOperation.SIZE_EQ,
            Filterable.FilterOperation.SIZE_GT,
            Filterable.FilterOperation.SIZE_LT,
            Filterable.FilterOperation.LIKE,
            Filterable.FilterOperation.NOT_LIKE,
            Filterable.FilterOperation.STARTS_WITH,
            Filterable.FilterOperation.ENDS_WITH,
            Filterable.FilterOperation.IN_LAST_DAYS,
            Filterable.FilterOperation.IN_NEXT_DAYS
    );
    private static final Set<FieldControlType> FREE_TEXT_CONTROL_TYPES = EnumSet.of(
            FieldControlType.INPUT,
            FieldControlType.SEARCH_INPUT,
            FieldControlType.CHIP_INPUT,
            FieldControlType.TEXTAREA
    );

    private FilterFieldMetadataInheritanceSupport() {
    }

    /**
     * Aplica heranca de metadados sobre um {@link Schema} OpenAPI de {@code FilterDTO} a partir do
     * {@link Schema} OpenAPI resolvido do {@code ResponseDTO} associado.
     */
    @SuppressWarnings("rawtypes")
    public static void inheritToOpenApiFilterSchema(
            Schema<?> filterSchema,
            Class<?> filterClass,
            Schema<?> responseSchema,
            Map<String, Schema> componentSchemas
    ) {
        inheritToOpenApiFilterSchema(filterSchema, filterClass, responseSchema, null, componentSchemas);
    }

    /**
     * Aplica heranca de metadados sobre um {@link Schema} OpenAPI de {@code FilterDTO} a partir do
     * {@link Schema} OpenAPI e classe Java do {@code ResponseDTO} associado.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void inheritToOpenApiFilterSchema(
            Schema<?> filterSchema,
            Class<?> filterClass,
            Schema<?> responseSchema,
            Class<?> responseClass,
            Map<String, Schema> componentSchemas
    ) {
        if (filterSchema == null || filterClass == null) {
            return;
        }
        Map<String, Schema> filterProps = filterSchema.getProperties();
        if (filterProps == null || filterProps.isEmpty()) {
            return;
        }
        ResponseSchemaIndex responseIndex = buildOpenApiResponseIndex(responseSchema, responseClass, componentSchemas);

        Map<String, FilterTarget> filterTargets = inspectFilterTargets(filterClass);
        Map<String, SiblingOptionSource> siblingOptionsByRelation =
                buildSiblingOptionSourcesOpenApi(filterTargets, filterProps);
        if (responseIndex.isEmpty() && siblingOptionsByRelation.isEmpty()) {
            return;
        }

        for (Map.Entry<String, Schema> entry : filterProps.entrySet()) {
            String propName = entry.getKey();
            Schema<?> propSchema = entry.getValue();
            if (propSchema == null) {
                continue;
            }
            FilterTarget target = filterTargets.get(propName);
            Map<String, Object> responseSourceXUi = resolveOptionSourceXUi(propName, target, responseIndex);
            ResolvedSemanticSource semanticSource = resolveSemanticSource(propName, target, responseIndex);
            Map<String, Object> siblingSourceXUi = resolveSiblingSourceXUi(propName, target, siblingOptionsByRelation);
            if ((responseSourceXUi == null || responseSourceXUi.isEmpty())
                    && semanticSource == null
                    && (siblingSourceXUi == null || siblingSourceXUi.isEmpty())) {
                continue;
            }
            Map<String, Object> extensions = propSchema.getExtensions();
            Map<String, Object> existingTargetXUi = (extensions != null && extensions.get(X_UI) instanceof Map<?, ?> existing)
                    ? (Map<String, Object>) existing
                    : null;
            Map<String, Object> workingXUi = existingTargetXUi != null ? existingTargetXUi : new LinkedHashMap<>();

            if (responseSourceXUi != null && !responseSourceXUi.isEmpty()) {
                copyOmittedMetadata(target, responseSourceXUi, workingXUi);
            }
            if (semanticSource != null) {
                copyOmittedSemanticMetadata(propName, target, semanticSource, responseIndex, workingXUi);
            }
            if (siblingSourceXUi != null && !siblingSourceXUi.isEmpty()) {
                copyOmittedMetadata(target, siblingSourceXUi, workingXUi);
            }

            if (existingTargetXUi == null && !workingXUi.isEmpty()) {
                if (extensions == null) {
                    extensions = new LinkedHashMap<>();
                    propSchema.setExtensions(extensions);
                }
                extensions.put(X_UI, workingXUi);
            }
        }
    }

    /**
     * Aplica heranca de metadados no payload JSON de {@code /schemas/filtered} de um {@code FilterDTO}
     * a partir da arvore {@code ResponseDTO} ja resolvida no documento OpenAPI.
     */
    public static void inheritToSchemaMap(
            Map<String, Object> filterSchemaMap,
            Class<?> filterClass,
            Map<String, Object> responseSchemaMap,
            Map<String, Object> allComponentSchemas
    ) {
        inheritToSchemaMap(filterSchemaMap, filterClass, responseSchemaMap, null, allComponentSchemas);
    }

    /**
     * Aplica heranca de metadados no payload JSON de {@code /schemas/filtered} de um {@code FilterDTO}
     * a partir da arvore {@code ResponseDTO} e classe Java associada.
     */
    @SuppressWarnings("unchecked")
    public static void inheritToSchemaMap(
            Map<String, Object> filterSchemaMap,
            Class<?> filterClass,
            Map<String, Object> responseSchemaMap,
            Class<?> responseClass,
            Map<String, Object> allComponentSchemas
    ) {
        if (filterSchemaMap == null || filterClass == null) {
            return;
        }
        Object rawProps = filterSchemaMap.get("properties");
        if (!(rawProps instanceof Map<?, ?> filterProps) || filterProps.isEmpty()) {
            return;
        }
        ResponseSchemaIndex responseIndex = buildMapResponseIndex(responseSchemaMap, responseClass, allComponentSchemas);

        Map<String, FilterTarget> filterTargets = inspectFilterTargets(filterClass);
        Map<String, SiblingOptionSource> siblingOptionsByRelation =
                buildSiblingOptionSourcesMap(filterTargets, filterProps);
        if (responseIndex.isEmpty() && siblingOptionsByRelation.isEmpty()) {
            return;
        }

        for (Map.Entry<?, ?> entry : filterProps.entrySet()) {
            if (!(entry.getKey() instanceof String propName) || !(entry.getValue() instanceof Map<?, ?> propMapRaw)) {
                continue;
            }
            Map<String, Object> propMap = (Map<String, Object>) propMapRaw;
            FilterTarget target = filterTargets.get(propName);
            Map<String, Object> responseSourceXUi = resolveOptionSourceXUi(propName, target, responseIndex);
            ResolvedSemanticSource semanticSource = resolveSemanticSource(propName, target, responseIndex);
            Map<String, Object> siblingSourceXUi = resolveSiblingSourceXUi(propName, target, siblingOptionsByRelation);
            if ((responseSourceXUi == null || responseSourceXUi.isEmpty())
                    && semanticSource == null
                    && (siblingSourceXUi == null || siblingSourceXUi.isEmpty())) {
                continue;
            }
            Map<String, Object> existingTargetXUi = propMap.get(X_UI) instanceof Map<?, ?> existing
                    ? (Map<String, Object>) existing
                    : null;
            Map<String, Object> workingXUi = existingTargetXUi != null ? existingTargetXUi : new LinkedHashMap<>();

            if (responseSourceXUi != null && !responseSourceXUi.isEmpty()) {
                copyOmittedMetadata(target, responseSourceXUi, workingXUi);
            }
            if (semanticSource != null) {
                copyOmittedSemanticMetadata(propName, target, semanticSource, responseIndex, workingXUi);
            }
            if (siblingSourceXUi != null && !siblingSourceXUi.isEmpty()) {
                copyOmittedMetadata(target, siblingSourceXUi, workingXUi);
            }

            if (existingTargetXUi == null && !workingXUi.isEmpty()) {
                propMap.put(X_UI, workingXUi);
            }
        }
    }

    private static Map<String, Object> resolveOptionSourceXUi(
            String filterPropertyName,
            FilterTarget target,
            ResponseSchemaIndex responseIndex
    ) {
        if (target != null && StringUtils.hasText(target.relation())) {
            String resolvedProp = resolveResponsePropertyByPath(target.relation(), responseIndex);
            if (resolvedProp != null) {
                Map<String, Object> byRelation = responseIndex.xUiByPath().get(resolvedProp);
                if (byRelation != null) {
                    return byRelation;
                }
            }
        }
        return responseIndex.xUiByPath().get(filterPropertyName);
    }

    private static ResolvedSemanticSource resolveSemanticSource(
            String filterPropertyName,
            FilterTarget target,
            ResponseSchemaIndex responseIndex
    ) {
        if (responseIndex.isEmpty()) {
            return null;
        }
        if (target != null && target.isOmnibox()) {
            return null;
        }
        String explicitPath = null;
        if (target != null) {
            if (target.relations() != null && target.relations().size() == 1) {
                explicitPath = target.relations().get(0);
            } else if (StringUtils.hasText(target.relation())) {
                explicitPath = target.relation();
            }
        }
        String resolvedProp;
        if (StringUtils.hasText(explicitPath)) {
            resolvedProp = resolveResponsePropertyByPath(explicitPath, responseIndex);
        } else {
            resolvedProp = resolveResponsePropertyByPath(filterPropertyName, responseIndex);
        }
        if (resolvedProp == null) {
            return null;
        }
        Map<String, Object> xUi = responseIndex.xUiByPath().get(resolvedProp);
        boolean hasReverseFk = responseIndex.reverseFkResourceRefByValueField().containsKey(resolvedProp);
        if ((xUi == null || xUi.isEmpty()) && !hasReverseFk) {
            return null;
        }
        return new ResolvedSemanticSource(resolvedProp, xUi != null ? xUi : Map.of());
    }

    private static String resolveResponsePropertyByPath(String path, ResponseSchemaIndex responseIndex) {
        if (!StringUtils.hasText(path)) {
            return null;
        }
        String trimmed = path.trim();
        if (responseIndex.hasKnownProperty(trimmed)) {
            return trimmed;
        }
        String lineageMapped = responseIndex.lineageSourcePathToPropName().get(trimmed);
        if (lineageMapped != null && responseIndex.hasKnownProperty(lineageMapped)) {
            return lineageMapped;
        }
        String fkBridge = resolveCamelCaseFkBridge(trimmed);
        if (fkBridge != null && responseIndex.hasKnownProperty(fkBridge)) {
            return fkBridge;
        }
        return null;
    }

    private static String resolveCamelCaseFkBridge(String path) {
        if (!StringUtils.hasText(path) || !path.endsWith(".id") || path.length() <= 3) {
            return null;
        }
        String prefix = path.substring(0, path.length() - 3);
        if (!StringUtils.hasText(prefix) || prefix.endsWith(".")) {
            return null;
        }
        return prefix + "Id";
    }

    @SuppressWarnings("unchecked")
    private static void copyOmittedSemanticMetadata(
            String filterPropName,
            FilterTarget target,
            ResolvedSemanticSource source,
            ResponseSchemaIndex responseIndex,
            Map<String, Object> targetXUi
    ) {
        if (isBlockedForSemanticInheritance(target, targetXUi)) {
            return;
        }
        Filterable.FilterOperation operation = target != null ? target.operation() : null;
        if (operation != null && NON_SEMANTIC_OPERATIONS.contains(operation)) {
            return;
        }
        boolean discreteOp = operation == null || DISCRETE_SEMANTIC_OPERATIONS.contains(operation);
        boolean semanticDimOp = discreteOp || ORDERED_OR_RANGE_SEMANTIC_OPERATIONS.contains(operation);

        Map<String, Object> sourceXUi = source.xUi();
        String sourcePropName = source.propName();

        if (discreteOp) {
            String contextBindingKey = FieldConfigProperties.CONTEXT_BINDING.getValue();
            if (!hasValue(targetXUi.get(contextBindingKey))
                    && sourceXUi.get(contextBindingKey) instanceof Map<?, ?> srcContextBinding
                    && !srcContextBinding.isEmpty()) {
                Map<String, Object> copied = (Map<String, Object>) copyValue(srcContextBinding);
                if (!filterPropName.equals(sourcePropName)) {
                    copied.remove("targetField");
                } else if (copied.get("targetField") instanceof String tf && !filterPropName.equals(tf.trim())) {
                    copied.remove("targetField");
                }
                if (!copied.isEmpty()) {
                    targetXUi.put(contextBindingKey, copied);
                }
            }

            String resourceRefKey = FieldConfigProperties.RESOURCE_REFERENCE.getValue();
            if (!hasValue(targetXUi.get(resourceRefKey))) {
                Map<String, Object> inheritedRef = resolveInheritableResourceReference(
                        filterPropName,
                        sourcePropName,
                        sourceXUi,
                        responseIndex
                );
                if (inheritedRef != null && !inheritedRef.isEmpty()) {
                    targetXUi.put(resourceRefKey, inheritedRef);
                }
            }
        }

        if (semanticDimOp) {
            String semanticDimKey = FieldConfigProperties.SEMANTIC_DIMENSION_KEY.getValue();
            if (!hasValue(targetXUi.get(semanticDimKey))
                    && sourceXUi.get(semanticDimKey) instanceof String dim
                    && StringUtils.hasText(dim)) {
                targetXUi.put(semanticDimKey, dim.trim());
            }
        }
    }

    private static boolean isBlockedForSemanticInheritance(FilterTarget target, Map<String, Object> targetXUi) {
        if (Boolean.TRUE.equals(targetXUi.get(FieldConfigProperties.PRIMARY_SEARCH.getValue()))) {
            return true;
        }
        if (target == null) {
            return false;
        }
        return target.isOmnibox()
                || target.primarySearch()
                || target.booleanTarget()
                || target.explicitFreeTextControlType();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> resolveInheritableResourceReference(
            String filterPropName,
            String sourcePropName,
            Map<String, Object> sourceXUi,
            ResponseSchemaIndex responseIndex
    ) {
        String resourceRefKey = FieldConfigProperties.RESOURCE_REFERENCE.getValue();
        if (sourceXUi.get(resourceRefKey) instanceof Map<?, ?> srcRef && hasValue(srcRef.get("resourceKey"))) {
            Object rawValueField = srcRef.get("valueField");
            String valueField = rawValueField instanceof String s
                    ? s.trim()
                    : (rawValueField == null ? "" : String.valueOf(rawValueField).trim());
            // Guarda anti-auto-referencia QuickView (ex.: status com valueField = "id"):
            // so herda se valueField for ausente/vazio ou apontar para a propria propriedade fonte.
            if (!valueField.isEmpty() && !sourcePropName.equals(valueField)) {
                return null;
            }
            Map<String, Object> copied = (Map<String, Object>) copyValue(srcRef);
            if (!filterPropName.equals(sourcePropName)
                    || (copied.get("valueField") instanceof String vf && !filterPropName.equals(vf.trim()))) {
                copied.remove("valueField");
            }
            return copied;
        }
        Map<String, Object> reverseRef = responseIndex.reverseFkResourceRefByValueField().get(sourcePropName);
        if (reverseRef != null && !reverseRef.isEmpty()) {
            return (Map<String, Object>) copyValue(reverseRef);
        }
        return null;
    }

    private static Map<String, Object> resolveSiblingSourceXUi(
            String propName,
            FilterTarget target,
            Map<String, SiblingOptionSource> siblingOptionsByRelation
    ) {
        if (target == null || siblingOptionsByRelation.isEmpty()) {
            return null;
        }
        String key = StringUtils.hasText(target.relation()) ? target.relation() : propName;
        SiblingOptionSource sibling = siblingOptionsByRelation.get(key);
        if (sibling == null || propName.equals(sibling.propName())) {
            return null;
        }
        return sibling.xUi();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Map<String, SiblingOptionSource> buildSiblingOptionSourcesOpenApi(
            Map<String, FilterTarget> filterTargets,
            Map<String, Schema> filterProps
    ) {
        Map<String, SiblingOptionSource> result = new LinkedHashMap<>();
        for (Map.Entry<String, Schema> entry : filterProps.entrySet()) {
            String propName = entry.getKey();
            Schema<?> propSchema = entry.getValue();
            if (propSchema == null || propSchema.getExtensions() == null) {
                continue;
            }
            if (propSchema.getExtensions().get(X_UI) instanceof Map<?, ?> xUiRaw) {
                registerSiblingOptionSource(result, propName, filterTargets.get(propName), (Map<String, Object>) xUiRaw);
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, SiblingOptionSource> buildSiblingOptionSourcesMap(
            Map<String, FilterTarget> filterTargets,
            Map<?, ?> filterProps
    ) {
        Map<String, SiblingOptionSource> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : filterProps.entrySet()) {
            if (!(entry.getKey() instanceof String propName) || !(entry.getValue() instanceof Map<?, ?> propMapRaw)) {
                continue;
            }
            if (propMapRaw.get(X_UI) instanceof Map<?, ?> xUiRaw) {
                registerSiblingOptionSource(result, propName, filterTargets.get(propName), (Map<String, Object>) xUiRaw);
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static void registerSiblingOptionSource(
            Map<String, SiblingOptionSource> result,
            String propName,
            FilterTarget target,
            Map<String, Object> propXUi
    ) {
        if (propXUi == null) {
            return;
        }
        boolean hasOptionsOrEndpoint = hasValue(propXUi.get("options"))
                || hasValue(propXUi.get(FieldConfigProperties.ENDPOINT.getValue()));
        if (!hasOptionsOrEndpoint) {
            return;
        }
        if (target != null && (!isOptionCompatibleOperation(target.operation())
                || target.explicitFreeTextControlType()
                || target.booleanTarget())) {
            return;
        }
        String key = (target != null && StringUtils.hasText(target.relation())) ? target.relation() : propName;
        result.putIfAbsent(key, new SiblingOptionSource(propName, (Map<String, Object>) copyValue(propXUi)));
    }

    private static void copyOmittedMetadata(
            FilterTarget target,
            Map<String, Object> sourceXUi,
            Map<String, Object> targetXUi
    ) {
        if (!isOptionCompatibleTarget(target, targetXUi, sourceXUi)) {
            String iconKey = FieldConfigProperties.ICON.getValue();
            if (!hasValue(targetXUi.get(iconKey)) && hasValue(sourceXUi.get(iconKey))) {
                targetXUi.put(iconKey, copyValue(sourceXUi.get(iconKey)));
            }
            copyOmittedFormatMetadata(target, sourceXUi, targetXUi);
            return;
        }
        for (String key : INHERITABLE_KEYS) {
            if (!hasValue(targetXUi.get(key)) && hasValue(sourceXUi.get(key))) {
                targetXUi.put(key, copyValue(sourceXUi.get(key)));
            }
        }
        reconcileInheritedControlType(target, sourceXUi, targetXUi);
        copyOmittedFormatMetadata(target, sourceXUi, targetXUi);
    }

    private static final List<String> INHERITABLE_NUMERIC_FORMAT_KEYS = List.of(
            FieldConfigProperties.CURRENCY.getValue(),
            FieldConfigProperties.LOCALE.getValue(),
            FieldConfigProperties.DECIMAL_PLACES.getValue(),
            FieldConfigProperties.CURRENCY_POSITION.getValue(),
            FieldConfigProperties.SHOW_CURRENCY_SYMBOL.getValue(),
            FieldConfigProperties.ALLOW_NEGATIVE.getValue(),
            FieldConfigProperties.USE_GROUPING.getValue()
    );

    private static final List<String> INHERITABLE_TEMPORAL_FORMAT_KEYS = List.of(
            FieldConfigProperties.LOCALE.getValue(),
            FieldConfigProperties.DISPLAY_FORMAT.getValue()
    );

    private static final Set<Filterable.FilterOperation> NON_FORMAT_OPERATIONS = Set.of(
            Filterable.FilterOperation.SIZE_EQ,
            Filterable.FilterOperation.SIZE_GT,
            Filterable.FilterOperation.SIZE_LT,
            Filterable.FilterOperation.IS_NULL,
            Filterable.FilterOperation.IS_NOT_NULL,
            Filterable.FilterOperation.IS_TRUE,
            Filterable.FilterOperation.IS_FALSE,
            Filterable.FilterOperation.IN_LAST_DAYS,
            Filterable.FilterOperation.IN_NEXT_DAYS,
            Filterable.FilterOperation.LIKE,
            Filterable.FilterOperation.NOT_LIKE,
            Filterable.FilterOperation.STARTS_WITH,
            Filterable.FilterOperation.ENDS_WITH
    );

    private static final Set<Filterable.FilterOperation> RANGE_FORMAT_OPERATIONS = Set.of(
            Filterable.FilterOperation.BETWEEN,
            Filterable.FilterOperation.BETWEEN_EXCLUSIVE,
            Filterable.FilterOperation.NOT_BETWEEN,
            Filterable.FilterOperation.OUTSIDE_RANGE
    );

    private static final Set<String> NUMERIC_FORMAT_CONTROL_TYPES = Set.of(
            FieldControlType.CURRENCY_INPUT.getValue(),
            FieldControlType.NUMERIC_TEXT_BOX.getValue(),
            FieldControlType.PRICE_RANGE.getValue(),
            FieldControlType.INLINE_CURRENCY.getValue(),
            FieldControlType.INLINE_CURRENCY_RANGE.getValue(),
            FieldControlType.INLINE_NUMBER.getValue(),
            FieldControlType.SLIDER.getValue(),
            FieldControlType.RANGE_SLIDER.getValue(),
            FieldControlType.INLINE_RANGE.getValue(),
            FieldControlType.INLINE_RATING.getValue(),
            FieldControlType.INLINE_DISTANCE_RADIUS.getValue(),
            FieldControlType.INLINE_SCORE_PRIORITY.getValue()
    );

    private static final Set<String> TEMPORAL_FORMAT_CONTROL_TYPES = Set.of(
            FieldControlType.DATE_PICKER.getValue(),
            FieldControlType.DATE_INPUT.getValue(),
            FieldControlType.DATE_TIME_PICKER.getValue(),
            FieldControlType.DATETIME_LOCAL_INPUT.getValue(),
            FieldControlType.DATE_RANGE.getValue(),
            FieldControlType.DATE_TIME_RANGE.getValue(),
            FieldControlType.INLINE_DATE.getValue(),
            FieldControlType.INLINE_DATE_RANGE.getValue(),
            FieldControlType.INLINE_PERIOD_RANGE.getValue(),
            FieldControlType.INLINE_YEAR_RANGE.getValue(),
            FieldControlType.INLINE_MONTH_RANGE.getValue(),
            FieldControlType.INLINE_TIME.getValue(),
            FieldControlType.INLINE_TIME_RANGE.getValue(),
            FieldControlType.MONTH_INPUT.getValue(),
            FieldControlType.YEAR_INPUT.getValue(),
            FieldControlType.WEEK_INPUT.getValue(),
            FieldControlType.TIME_INPUT.getValue(),
            FieldControlType.TIME_PICKER.getValue(),
            FieldControlType.TIME_RANGE.getValue()
    );

    private static void copyOmittedFormatMetadata(
            FilterTarget target,
            Map<String, Object> sourceXUi,
            Map<String, Object> targetXUi
    ) {
        if (target != null && (target.booleanTarget() || target.explicitFreeTextControlType())) {
            return;
        }
        Filterable.FilterOperation operation = target != null ? target.operation() : null;
        if (operation != null && NON_FORMAT_OPERATIONS.contains(operation)) {
            return;
        }
        if (isNumericFormatCompatibleTarget(operation, sourceXUi, targetXUi)) {
            for (String key : INHERITABLE_NUMERIC_FORMAT_KEYS) {
                if (!hasValue(targetXUi.get(key)) && hasValue(sourceXUi.get(key))) {
                    targetXUi.put(key, copyValue(sourceXUi.get(key)));
                }
            }
        }
        if (isTemporalFormatCompatibleTarget(operation, sourceXUi, targetXUi)) {
            for (String key : INHERITABLE_TEMPORAL_FORMAT_KEYS) {
                if (!hasValue(targetXUi.get(key)) && hasValue(sourceXUi.get(key))) {
                    targetXUi.put(key, copyValue(sourceXUi.get(key)));
                }
            }
        }
    }

    private static boolean isNumericFormatCompatibleTarget(
            Filterable.FilterOperation operation,
            Map<String, Object> sourceXUi,
            Map<String, Object> targetXUi
    ) {
        String targetType = targetXUi.get(FieldConfigProperties.TYPE.getValue()) instanceof String s ? s : "";
        String targetControl = targetXUi.get(FieldConfigProperties.CONTROL_TYPE.getValue()) instanceof String s ? s : "";
        if ("number".equalsIgnoreCase(targetType)
                || "integer".equalsIgnoreCase(targetType)
                || NUMERIC_FORMAT_CONTROL_TYPES.contains(targetControl)
                || hasValue(targetXUi.get(FieldConfigProperties.NUMERIC_FORMAT.getValue()))) {
            return true;
        }
        if ("array".equalsIgnoreCase(targetType) && operation != null && RANGE_FORMAT_OPERATIONS.contains(operation)) {
            String sourceType = sourceXUi.get(FieldConfigProperties.TYPE.getValue()) instanceof String s ? s : "";
            return "number".equalsIgnoreCase(sourceType)
                    || "integer".equalsIgnoreCase(sourceType)
                    || hasValue(sourceXUi.get(FieldConfigProperties.CURRENCY.getValue()))
                    || hasValue(sourceXUi.get(FieldConfigProperties.NUMERIC_FORMAT.getValue()));
        }
        return false;
    }

    private static boolean isTemporalFormatCompatibleTarget(
            Filterable.FilterOperation operation,
            Map<String, Object> sourceXUi,
            Map<String, Object> targetXUi
    ) {
        String targetType = targetXUi.get(FieldConfigProperties.TYPE.getValue()) instanceof String s ? s : "";
        String targetControl = targetXUi.get(FieldConfigProperties.CONTROL_TYPE.getValue()) instanceof String s ? s : "";
        if ("date".equalsIgnoreCase(targetType)
                || "dateTime".equalsIgnoreCase(targetType)
                || "time".equalsIgnoreCase(targetType)
                || TEMPORAL_FORMAT_CONTROL_TYPES.contains(targetControl)
                || hasValue(targetXUi.get(FieldConfigProperties.DEFAULT_GRANULARITY.getValue()))) {
            return true;
        }
        if ("array".equalsIgnoreCase(targetType) && operation != null && RANGE_FORMAT_OPERATIONS.contains(operation)) {
            String sourceType = sourceXUi.get(FieldConfigProperties.TYPE.getValue()) instanceof String s ? s : "";
            return "date".equalsIgnoreCase(sourceType)
                    || "dateTime".equalsIgnoreCase(sourceType)
                    || "time".equalsIgnoreCase(sourceType)
                    || hasValue(sourceXUi.get(FieldConfigProperties.DISPLAY_FORMAT.getValue()))
                    || hasValue(sourceXUi.get(FieldConfigProperties.DEFAULT_GRANULARITY.getValue()));
        }
        return false;
    }

    private static boolean isOptionCompatibleOperation(Filterable.FilterOperation operation) {
        return operation == null || !NON_OPTION_OPERATIONS.contains(operation);
    }

    private static boolean isOptionCompatibleTarget(
            FilterTarget target,
            Map<String, Object> targetXUi,
            Map<String, Object> sourceXUi
    ) {
        if (target != null) {
            if (!isOptionCompatibleOperation(target.operation())) {
                return false;
            }
            if (target.explicitFreeTextControlType()) {
                return false;
            }
            boolean isTargetBoolean = target.booleanTarget()
                    || "boolean".equals(targetXUi.get(FieldConfigProperties.TYPE.getValue()));
            if (isTargetBoolean && !"boolean".equals(sourceXUi.get(FieldConfigProperties.TYPE.getValue()))) {
                return false;
            }
        }
        return true;
    }

    private static void reconcileInheritedControlType(
            FilterTarget target,
            Map<String, Object> sourceXUi,
            Map<String, Object> targetXUi
    ) {
        if (target != null && target.explicitControlType()) {
            return;
        }
        boolean hasEndpoint = hasValue(targetXUi.get(FieldConfigProperties.ENDPOINT.getValue()));
        boolean hasOptions = hasValue(targetXUi.get("options"));
        if (!hasEndpoint && !hasOptions) {
            return;
        }
        Object currentControlType = targetXUi.get(FieldConfigProperties.CONTROL_TYPE.getValue());
        boolean isMultiValued = Boolean.TRUE.equals(targetXUi.get(FieldConfigProperties.MULTIPLE.getValue()))
                || "array".equals(targetXUi.get(FieldConfigProperties.TYPE.getValue()));
        if (isMultiValued) {
            if (currentControlType == null
                    || FieldControlType.CHIP_INPUT.getValue().equals(currentControlType)
                    || FieldControlType.INPUT.getValue().equals(currentControlType)
                    || FieldControlType.ARRAY.getValue().equals(currentControlType)) {
                targetXUi.put(FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.MULTI_SELECT.getValue());
            }
            return;
        }
        if (currentControlType == null || FieldControlType.INPUT.getValue().equals(currentControlType)) {
            if (hasEndpoint) {
                Object sourceControlType = sourceXUi.get(FieldConfigProperties.CONTROL_TYPE.getValue());
                if (FieldControlType.ENTITY_LOOKUP.getValue().equals(sourceControlType)
                        || FieldControlType.SELECT.getValue().equals(sourceControlType)) {
                    targetXUi.put(FieldConfigProperties.CONTROL_TYPE.getValue(), sourceControlType);
                    return;
                }
            }
            if (hasOptions) {
                targetXUi.put(FieldConfigProperties.CONTROL_TYPE.getValue(), FieldControlType.SELECT.getValue());
            }
        }
    }

    private static Object copyValue(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(FilterFieldMetadataInheritanceSupport::copyValue).toList();
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            map.forEach((k, v) -> {
                if (k != null) {
                    copy.put(String.valueOf(k), copyValue(v));
                }
            });
            return copy;
        }
        return value;
    }

    private static boolean hasValue(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof String str) {
            return StringUtils.hasText(str);
        }
        if (value instanceof Collection<?> col) {
            return !col.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return !map.isEmpty();
        }
        return true;
    }

    private static Map<String, FilterTarget> inspectFilterTargets(Class<?> rawFilterClass) {
        Class<?> filterClass = ClassUtils.getUserClass(rawFilterClass);
        Map<String, FilterTarget> result = new LinkedHashMap<>();
        for (Class<?> curr = filterClass; curr != null && curr != Object.class; curr = curr.getSuperclass()) {
            for (Field field : curr.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                    continue;
                }
                registerTarget(result, field.getName(), field);
            }
            for (Method method : curr.getDeclaredMethods()) {
                if (Modifier.isStatic(method.getModifiers()) || method.isSynthetic() || method.isBridge()
                        || method.getParameterCount() != 0 || method.getReturnType() == void.class) {
                    continue;
                }
                String propName = resolvePropertyName(curr, method);
                if (propName != null) {
                    registerTarget(result, propName, method);
                }
            }
            if (curr.isRecord()) {
                for (RecordComponent rc : curr.getRecordComponents()) {
                    registerTarget(result, rc.getName(), rc);
                }
            }
        }
        return result;
    }

    private static void registerTarget(Map<String, FilterTarget> result, String propName, AnnotatedElement element) {
        Filterable filterable = ResolverUtils.getAnnotation(Filterable.class, element.getAnnotations());
        UISchema uiSchema = ResolverUtils.getAnnotation(UISchema.class, element.getAnnotations());
        String relation = filterable != null ? filterable.relation().trim() : "";
        List<String> relations = extractCleanRelations(filterable);
        String endRelation = filterable != null ? filterable.endRelation().trim() : "";
        boolean primarySearch = filterable != null && filterable.primarySearch();
        Filterable.FilterOperation operation = filterable != null ? filterable.operation() : null;
        boolean explicitControlType = uiSchema != null && uiSchema.controlType() != FieldControlType.AUTO;
        boolean explicitFreeTextControlType = uiSchema != null
                && FREE_TEXT_CONTROL_TYPES.contains(uiSchema.controlType());
        boolean booleanTarget = isBooleanElement(element);
        FilterTarget incoming = new FilterTarget(
                relation,
                relations,
                endRelation,
                primarySearch,
                operation,
                explicitControlType,
                explicitFreeTextControlType,
                booleanTarget
        );
        result.merge(propName, incoming, (existing, next) -> new FilterTarget(
                StringUtils.hasText(existing.relation()) ? existing.relation() : next.relation(),
                !existing.relations().isEmpty() ? existing.relations() : next.relations(),
                StringUtils.hasText(existing.endRelation()) ? existing.endRelation() : next.endRelation(),
                existing.primarySearch() || next.primarySearch(),
                existing.operation() != null ? existing.operation() : next.operation(),
                existing.explicitControlType() || next.explicitControlType(),
                existing.explicitFreeTextControlType() || next.explicitFreeTextControlType(),
                existing.booleanTarget() || next.booleanTarget()
        ));
    }

    private static List<String> extractCleanRelations(Filterable filterable) {
        if (filterable == null || filterable.relations() == null || filterable.relations().length == 0) {
            return List.of();
        }
        List<String> cleaned = new ArrayList<>();
        for (String rel : filterable.relations()) {
            if (StringUtils.hasText(rel)) {
                cleaned.add(rel.trim());
            }
        }
        return cleaned.isEmpty() ? List.of() : List.copyOf(cleaned);
    }

    private static boolean isBooleanElement(AnnotatedElement element) {
        Class<?> type = null;
        if (element instanceof Field field) {
            type = field.getType();
        } else if (element instanceof Method method) {
            type = method.getReturnType();
        } else if (element instanceof RecordComponent rc) {
            type = rc.getType();
        }
        return type == Boolean.class || type == boolean.class;
    }

    private static String resolvePropertyName(Class<?> owner, Method method) {
        String name = method.getName();
        if (owner.isRecord()) {
            return name;
        }
        if (name.startsWith("get") && name.length() > 3) {
            return Character.toLowerCase(name.charAt(3)) + name.substring(4);
        }
        if (name.startsWith("is") && name.length() > 2
                && (method.getReturnType() == boolean.class || method.getReturnType() == Boolean.class)) {
            return Character.toLowerCase(name.charAt(2)) + name.substring(3);
        }
        return null;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static ResponseSchemaIndex buildOpenApiResponseIndex(
            Schema<?> responseSchema,
            Class<?> responseClass,
            Map<String, Schema> componentSchemas
    ) {
        Map<String, Map<String, Object>> xUiByPath = new LinkedHashMap<>();
        Set<String> allPropertyPaths = new LinkedHashSet<>();
        if (responseSchema != null) {
            collectOpenApiSchemaXUi("", responseSchema, componentSchemas, xUiByPath, allPropertyPaths, 0);
            Schema<?> resolvedRoot = resolveSchemaRef(responseSchema, componentSchemas, 0);
            if (resolvedRoot != null && resolvedRoot.getExtensions() != null
                    && resolvedRoot.getExtensions().get(X_UI) instanceof Map<?, ?> rootXUi) {
                applyTypeLevelContextBinding((Map<String, Object>) rootXUi, xUiByPath, allPropertyPaths);
            }
        }
        if (responseClass != null) {
            applyTypeLevelContextBindingFromClass(responseClass, xUiByPath, allPropertyPaths);
        }
        Map<String, String> lineageAliases = inspectResponseDomainLineageSourcePaths(responseClass);
        Map<String, Map<String, Object>> reverseFkRefs = buildUnambiguousReverseFkResourceRefs(xUiByPath);
        return new ResponseSchemaIndex(xUiByPath, allPropertyPaths, lineageAliases, reverseFkRefs);
    }

    @SuppressWarnings("unchecked")
    private static ResponseSchemaIndex buildMapResponseIndex(
            Map<String, Object> responseSchemaMap,
            Class<?> responseClass,
            Map<String, Object> allComponentSchemas
    ) {
        Map<String, Map<String, Object>> xUiByPath = new LinkedHashMap<>();
        Set<String> allPropertyPaths = new LinkedHashSet<>();
        if (responseSchemaMap != null) {
            collectMapSchemaXUi("", responseSchemaMap, allComponentSchemas, xUiByPath, allPropertyPaths, 0);
            Map<String, Object> resolvedRoot = resolveMapRef(responseSchemaMap, allComponentSchemas, 0);
            if (resolvedRoot != null && resolvedRoot.get(X_UI) instanceof Map<?, ?> rootXUi) {
                applyTypeLevelContextBinding((Map<String, Object>) rootXUi, xUiByPath, allPropertyPaths);
            }
        }
        if (responseClass != null) {
            applyTypeLevelContextBindingFromClass(responseClass, xUiByPath, allPropertyPaths);
        }
        Map<String, String> lineageAliases = inspectResponseDomainLineageSourcePaths(responseClass);
        Map<String, Map<String, Object>> reverseFkRefs = buildUnambiguousReverseFkResourceRefs(xUiByPath);
        return new ResponseSchemaIndex(xUiByPath, allPropertyPaths, lineageAliases, reverseFkRefs);
    }

    @SuppressWarnings("unchecked")
    private static void applyTypeLevelContextBinding(
            Map<String, Object> rootXUi,
            Map<String, Map<String, Object>> xUiByPath,
            Set<String> allPropertyPaths
    ) {
        String cbKey = FieldConfigProperties.CONTEXT_BINDING.getValue();
        if (!(rootXUi.get(cbKey) instanceof Map<?, ?> cbRaw) || cbRaw.isEmpty()) {
            return;
        }
        Object rawTargetField = cbRaw.get("targetField");
        if (!(rawTargetField instanceof String targetField) || !StringUtils.hasText(targetField)) {
            return;
        }
        String normalizedTarget = targetField.trim();
        Map<String, Object> existing = xUiByPath.get(normalizedTarget);
        if (existing != null && hasValue(existing.get(cbKey))) {
            return;
        }
        Map<String, Object> merged = existing != null
                ? new LinkedHashMap<>(existing)
                : new LinkedHashMap<>();
        merged.put(cbKey, copyValue(cbRaw));
        xUiByPath.put(normalizedTarget, merged);
        allPropertyPaths.add(normalizedTarget);
    }

    private static void applyTypeLevelContextBindingFromClass(
            Class<?> rawResponseClass,
            Map<String, Map<String, Object>> xUiByPath,
            Set<String> allPropertyPaths
    ) {
        Class<?> responseClass = ClassUtils.getUserClass(rawResponseClass);
        ContextScopeBinding binding = ResolverUtils.getAnnotation(
                ContextScopeBinding.class, responseClass.getAnnotations());
        if (binding == null || !StringUtils.hasText(binding.targetField())) {
            return;
        }
        Map<String, Object> syntheticRootXUi = Map.of(
                FieldConfigProperties.CONTEXT_BINDING.getValue(),
                CustomOpenApiResolver.serializeContextScopeBinding(binding)
        );
        applyTypeLevelContextBinding(syntheticRootXUi, xUiByPath, allPropertyPaths);
    }

    private static Map<String, String> inspectResponseDomainLineageSourcePaths(Class<?> rawResponseClass) {
        if (rawResponseClass == null) {
            return Map.of();
        }
        Class<?> responseClass = ClassUtils.getUserClass(rawResponseClass);
        Map<String, Set<String>> pathToProps = new LinkedHashMap<>();
        for (Class<?> curr = responseClass; curr != null && curr != Object.class; curr = curr.getSuperclass()) {
            for (Field field : curr.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                    continue;
                }
                registerDomainLineagePaths(pathToProps, field.getName(), field);
            }
            for (Method method : curr.getDeclaredMethods()) {
                if (Modifier.isStatic(method.getModifiers()) || method.isSynthetic() || method.isBridge()
                        || method.getParameterCount() != 0 || method.getReturnType() == void.class) {
                    continue;
                }
                String propName = resolvePropertyName(curr, method);
                if (propName != null) {
                    registerDomainLineagePaths(pathToProps, propName, method);
                }
            }
            if (curr.isRecord()) {
                for (RecordComponent rc : curr.getRecordComponents()) {
                    registerDomainLineagePaths(pathToProps, rc.getName(), rc);
                }
            }
        }
        if (pathToProps.isEmpty()) {
            return Map.of();
        }
        Map<String, String> unambiguous = new LinkedHashMap<>();
        for (Map.Entry<String, Set<String>> entry : pathToProps.entrySet()) {
            if (entry.getValue().size() == 1) {
                unambiguous.put(entry.getKey(), entry.getValue().iterator().next());
            }
        }
        return unambiguous;
    }

    private static void registerDomainLineagePaths(
            Map<String, Set<String>> pathToProps,
            String propName,
            AnnotatedElement element
    ) {
        DomainLineage lineage = ResolverUtils.getAnnotation(DomainLineage.class, element.getAnnotations());
        if (lineage == null || lineage.sourcePaths() == null) {
            return;
        }
        for (String sourcePath : lineage.sourcePaths()) {
            if (StringUtils.hasText(sourcePath)) {
                pathToProps.computeIfAbsent(sourcePath.trim(), ignored -> new LinkedHashSet<>()).add(propName);
            }
        }
    }

    private static Map<String, Map<String, Object>> buildUnambiguousReverseFkResourceRefs(
            Map<String, Map<String, Object>> xUiByPath
    ) {
        if (xUiByPath.isEmpty()) {
            return Map.of();
        }
        String resourceRefKey = FieldConfigProperties.RESOURCE_REFERENCE.getValue();
        Map<String, Set<String>> resourceKeysByValueField = new LinkedHashMap<>();
        Map<String, Map<String, Object>> candidateRefByValueField = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, Object>> entry : xUiByPath.entrySet()) {
            String propPath = entry.getKey();
            if (propPath.contains(".")) {
                continue;
            }
            Map<String, Object> xui = entry.getValue();
            if (xui == null || !(xui.get(resourceRefKey) instanceof Map<?, ?> refMap)) {
                continue;
            }
            Object rawResourceKey = refMap.get("resourceKey");
            Object rawValueField = refMap.get("valueField");
            if (!(rawResourceKey instanceof String rk) || !StringUtils.hasText(rk)
                    || !(rawValueField instanceof String vf) || !StringUtils.hasText(vf)) {
                continue;
            }
            String trimmedRk = rk.trim();
            String trimmedVf = vf.trim();
            if (propPath.equals(trimmedVf)) {
                continue;
            }
            resourceKeysByValueField.computeIfAbsent(trimmedVf, ignored -> new LinkedHashSet<>()).add(trimmedRk);
            candidateRefByValueField.putIfAbsent(trimmedVf, sanitizeReverseFkResourceRef(refMap, trimmedRk));
        }
        if (resourceKeysByValueField.isEmpty()) {
            return Map.of();
        }
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        for (Map.Entry<String, Set<String>> entry : resourceKeysByValueField.entrySet()) {
            if (entry.getValue().size() == 1) {
                Map<String, Object> ref = candidateRefByValueField.get(entry.getKey());
                if (ref != null && !ref.isEmpty()) {
                    result.put(entry.getKey(), ref);
                }
            }
        }
        return result;
    }

    private static Map<String, Object> sanitizeReverseFkResourceRef(Map<?, ?> srcRef, String resourceKey) {
        Map<String, Object> sanitized = new LinkedHashMap<>();
        sanitized.put("resourceKey", resourceKey);
        for (String optKey : List.of("surfaceId", "previewSurfaceId", "detailPresentation")) {
            Object val = srcRef.get(optKey);
            if (val instanceof String s && StringUtils.hasText(s)) {
                sanitized.put(optKey, s.trim());
            }
        }
        return sanitized;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void collectOpenApiSchemaXUi(
            String prefix,
            Schema<?> schema,
            Map<String, Schema> componentSchemas,
            Map<String, Map<String, Object>> out,
            Set<String> allPropertyPaths,
            int depth
    ) {
        if (schema == null || depth > 3) {
            return;
        }
        Schema<?> resolved = resolveSchemaRef(schema, componentSchemas, 0);
        if (resolved == null) {
            return;
        }
        if (resolved.getAllOf() != null) {
            for (Schema<?> sub : resolved.getAllOf()) {
                collectOpenApiSchemaXUi(prefix, sub, componentSchemas, out, allPropertyPaths, depth);
            }
        }
        Map<String, Schema> props = resolved.getProperties();
        if (props == null || props.isEmpty()) {
            return;
        }
        for (Map.Entry<String, Schema> entry : props.entrySet()) {
            String key = entry.getKey();
            Schema<?> propSchema = entry.getValue();
            if (propSchema == null) {
                continue;
            }
            String fullPath = prefix.isEmpty() ? key : prefix + "." + key;
            allPropertyPaths.add(fullPath);
            if (propSchema.getExtensions() != null && propSchema.getExtensions().get(X_UI) instanceof Map<?, ?> xui) {
                out.putIfAbsent(fullPath, (Map<String, Object>) xui);
            }
            collectOpenApiSchemaXUi(fullPath, propSchema, componentSchemas, out, allPropertyPaths, depth + 1);
        }
    }

    @SuppressWarnings("rawtypes")
    private static Schema<?> resolveSchemaRef(Schema<?> schema, Map<String, Schema> componentSchemas, int depth) {
        if (schema == null || depth > 8) {
            return schema;
        }
        String ref = schema.get$ref();
        if (ref != null && componentSchemas != null) {
            String schemaName = extractSchemaName(ref);
            if (schemaName != null && componentSchemas.containsKey(schemaName)) {
                return resolveSchemaRef(componentSchemas.get(schemaName), componentSchemas, depth + 1);
            }
        }
        return schema;
    }

    @SuppressWarnings("unchecked")
    private static void collectMapSchemaXUi(
            String prefix,
            Map<String, Object> schemaMap,
            Map<String, Object> allComponentSchemas,
            Map<String, Map<String, Object>> out,
            Set<String> allPropertyPaths,
            int depth
    ) {
        if (schemaMap == null || depth > 3) {
            return;
        }
        Map<String, Object> resolved = resolveMapRef(schemaMap, allComponentSchemas, 0);
        if (resolved == null) {
            return;
        }
        if (resolved.get("allOf") instanceof List<?> allOf) {
            for (Object sub : allOf) {
                if (sub instanceof Map<?, ?> subMap) {
                    collectMapSchemaXUi(prefix, (Map<String, Object>) subMap, allComponentSchemas, out, allPropertyPaths, depth);
                }
            }
        }
        Object rawProps = resolved.get("properties");
        if (!(rawProps instanceof Map<?, ?> props) || props.isEmpty()) {
            return;
        }
        for (Map.Entry<?, ?> entry : props.entrySet()) {
            if (!(entry.getKey() instanceof String key) || !(entry.getValue() instanceof Map<?, ?> propRaw)) {
                continue;
            }
            Map<String, Object> propMap = (Map<String, Object>) propRaw;
            String fullPath = prefix.isEmpty() ? key : prefix + "." + key;
            allPropertyPaths.add(fullPath);
            if (propMap.get(X_UI) instanceof Map<?, ?> xui) {
                out.putIfAbsent(fullPath, (Map<String, Object>) xui);
            }
            collectMapSchemaXUi(fullPath, propMap, allComponentSchemas, out, allPropertyPaths, depth + 1);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> resolveMapRef(
            Map<String, Object> schemaMap,
            Map<String, Object> allComponentSchemas,
            int depth
    ) {
        if (schemaMap == null || depth > 8) {
            return schemaMap;
        }
        Object refObj = schemaMap.get("$ref");
        if (refObj instanceof String ref && allComponentSchemas != null) {
            String schemaName = extractSchemaName(ref);
            if (schemaName != null && allComponentSchemas.get(schemaName) instanceof Map<?, ?> target) {
                return resolveMapRef((Map<String, Object>) target, allComponentSchemas, depth + 1);
            }
        }
        return schemaMap;
    }

    private static String extractSchemaName(String ref) {
        if (ref == null) {
            return null;
        }
        String prefix = "#/components/schemas/";
        return ref.startsWith(prefix) ? ref.substring(prefix.length()) : null;
    }

    private record FilterTarget(
            String relation,
            List<String> relations,
            String endRelation,
            boolean primarySearch,
            Filterable.FilterOperation operation,
            boolean explicitControlType,
            boolean explicitFreeTextControlType,
            boolean booleanTarget
    ) {
        boolean isOmnibox() {
            if (relations != null && relations.size() > 1) {
                return true;
            }
            return StringUtils.hasText(relation)
                    && relations != null
                    && !relations.isEmpty()
                    && relations.stream().anyMatch(r -> !r.equals(relation));
        }
    }

    private record ResponseSchemaIndex(
            Map<String, Map<String, Object>> xUiByPath,
            Set<String> allPropertyPaths,
            Map<String, String> lineageSourcePathToPropName,
            Map<String, Map<String, Object>> reverseFkResourceRefByValueField
    ) {
        boolean isEmpty() {
            return xUiByPath.isEmpty() && reverseFkResourceRefByValueField.isEmpty();
        }

        boolean hasKnownProperty(String propPath) {
            return xUiByPath.containsKey(propPath)
                    || allPropertyPaths.contains(propPath)
                    || reverseFkResourceRefByValueField.containsKey(propPath);
        }
    }

    private record ResolvedSemanticSource(String propName, Map<String, Object> xUi) {
    }

    private record SiblingOptionSource(String propName, Map<String, Object> xUi) {
    }
}
