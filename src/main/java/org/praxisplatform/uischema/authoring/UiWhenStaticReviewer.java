package org.praxisplatform.uischema.authoring;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.praxisplatform.uischema.annotation.ConditionMatch;
import org.praxisplatform.uischema.annotation.ConditionOperator;
import org.praxisplatform.uischema.annotation.UiCondition;
import org.praxisplatform.uischema.annotation.UiConditionEffect;
import org.praxisplatform.uischema.annotation.UiOption;
import org.praxisplatform.uischema.annotation.UiWhen;
import org.praxisplatform.uischema.annotation.UiWhens;
import org.praxisplatform.uischema.extension.ResolverUtils;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.option.PraxisUiOptionEnum;
import org.praxisplatform.uischema.validation.JsonLogicExpressionValidator;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Static reviewer for {@link UiWhen} / {@link UiCondition} annotations and legacy
 * {@link UISchema} conditional JSON Logic contracts.
 */
final class UiWhenStaticReviewer {

    private static final Set<String> SUPPORTED_ISOMORPHIC_OPERATORS = Set.of(
            "===", "==", "!==", "!=", ">", ">=", "<", "<=",
            "in", "!!", "!", "isBlank", "contains", "startsWith", "endsWith"
    );

    private UiWhenStaticReviewer() {
    }

    static void review(
            Class<?> targetType,
            boolean isFilterDto,
            ObjectMapper jsonMapper,
            JsonLogicExpressionValidator jsonLogicValidator,
            List<SemanticMetadataReviewIssue> issues
    ) {
        if (targetType == null || targetType == Object.class) {
            return;
        }
        DtoPropertyIndex index = buildPropertyIndex(targetType);
        Map<String, Set<String>> dependencyGraph = new LinkedHashMap<>();

        for (PropertyDescriptor prop : index.propertiesByWireName.values()) {
            List<UiWhen> rules = prop.uiWhenRules();
            UISchema uiSchema = prop.uiSchema();
            Map<String, String> extraRawValues = extractExtraRawValues(uiSchema);

            if (rules.isEmpty()) {
                reviewPreferTypedAnnotation(targetType, prop.wireName(), uiSchema, extraRawValues, Set.of(), jsonMapper, jsonLogicValidator, issues);
                continue;
            }

            Set<UiConditionEffect> ownedEffects = EnumSet.noneOf(UiConditionEffect.class);
            int readOnlyRuleCount = 0;

            for (UiWhen rule : rules) {
                if (rule == null) {
                    continue;
                }
                Set<UiConditionEffect> ruleEffects = reviewRuleEffects(targetType, prop.wireName(), rule, isFilterDto, issues);
                if (ruleEffects.contains(UiConditionEffect.READ_ONLY)) {
                    readOnlyRuleCount++;
                }
                ownedEffects.addAll(ruleEffects);

                List<ClauseView> clauses = extractClauses(targetType, prop.wireName(), rule, issues);
                for (ClauseView clause : clauses) {
                    reviewClause(targetType, prop, ruleEffects, clause, index, dependencyGraph, issues);
                }
            }

            if (readOnlyRuleCount >= 2) {
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.WARNING,
                        "uiwhen-stacked-readonly-implicit-and",
                        targetType.getName(),
                        prop.wireName(),
                        "Multiple @UiWhen rules target READ_ONLY on '" + prop.wireName()
                                + "' and compose via AND; use @UiWhen(match = ConditionMatch.ANY, conditions = {...}) if OR is intended."
                ));
            }

            reviewEffectConflictsAndCoherence(targetType, prop, ownedEffects, extraRawValues, issues);
            reviewPreferTypedAnnotation(targetType, prop.wireName(), uiSchema, extraRawValues, ownedEffects, jsonMapper, jsonLogicValidator, issues);
        }

        reviewDependencyCycles(targetType, dependencyGraph, issues);
    }

    static boolean containsLegacyFormPrefix(Object expression) {
        if (expression instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if ("var".equals(entry.getKey())) {
                    String path = extractVarPath(entry.getValue());
                    if (path != null && path.startsWith("form.")) {
                        return true;
                    }
                } else if (containsLegacyFormPrefix(entry.getValue())) {
                    return true;
                }
            }
        } else if (expression instanceof List<?> list) {
            for (Object item : list) {
                if (containsLegacyFormPrefix(item)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Set<UiConditionEffect> reviewRuleEffects(
            Class<?> targetType,
            String propName,
            UiWhen rule,
            boolean isFilterDto,
            List<SemanticMetadataReviewIssue> issues
    ) {
        UiConditionEffect[] effects = rule.effects();
        if (effects == null || effects.length == 0) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-effects-empty",
                    targetType.getName(),
                    propName,
                    "@UiWhen must declare at least one UiConditionEffect."
            ));
            return Set.of();
        }
        Set<UiConditionEffect> seen = EnumSet.noneOf(UiConditionEffect.class);
        boolean duplicateReported = false;
        for (UiConditionEffect effect : effects) {
            if (effect != null && !seen.add(effect) && !duplicateReported) {
                duplicateReported = true;
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.ERROR,
                        "uiwhen-effects-duplicate",
                        targetType.getName(),
                        propName,
                        "@UiWhen lists duplicate UiConditionEffect." + effect.name() + "."
                ));
            }
        }
        if (isFilterDto && (seen.contains(UiConditionEffect.REQUIRED) || seen.contains(UiConditionEffect.READ_ONLY))) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.WARNING,
                    "uiwhen-effect-unusual-on-filter-dto",
                    targetType.getName(),
                    propName,
                    "@UiWhen on FilterDTO '" + targetType.getSimpleName()
                            + "' declares REQUIRED/READ_ONLY; FilterDTOs normally use only DISPLAY."
            ));
        }
        return seen;
    }

    private static List<ClauseView> extractClauses(
            Class<?> targetType,
            String propName,
            UiWhen rule,
            List<SemanticMetadataReviewIssue> issues
    ) {
        String inlineField = trimToNull(rule.field());
        UiCondition[] conditions = rule.conditions();
        boolean hasConditions = conditions != null && conditions.length > 0;
        boolean hasInlineRhs = hasAnyRhs(rule.values(), rule.bool(), rule.number(), rule.decimal(), rule.valueField());
        boolean hasInlineAttributes = inlineField != null || rule.operator() != ConditionOperator.AUTO || hasInlineRhs;

        if (inlineField == null && !hasConditions) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-predicate-missing",
                    targetType.getName(),
                    propName,
                    "@UiWhen must declare either inline field() or conditions()."
            ));
            return List.of();
        }
        if (hasConditions && hasInlineAttributes) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-predicate-ambiguous",
                    targetType.getName(),
                    propName,
                    "@UiWhen cannot mix inline predicate attributes with conditions()."
            ));
            return List.of();
        }

        if (!hasConditions) {
            return List.of(new ClauseView(
                    inlineField,
                    rule.operator(),
                    rule.values(),
                    rule.bool(),
                    rule.number(),
                    rule.decimal(),
                    trimToNull(rule.valueField())
            ));
        }

        if (conditions.length == 1 && rule.match() == ConditionMatch.ANY) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.WARNING,
                    "uiwhen-redundant-match-on-single-clause",
                    targetType.getName(),
                    propName,
                    "@UiWhen uses match = ConditionMatch.ANY with a single @UiCondition clause."
            ));
        }

        List<ClauseView> views = new ArrayList<>(conditions.length);
        for (UiCondition condition : conditions) {
            if (condition == null) {
                continue;
            }
            String condField = trimToNull(condition.field());
            if (condField == null) {
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.ERROR,
                        "uiwhen-field-blank",
                        targetType.getName(),
                        propName,
                        "@UiCondition inside @UiWhen must declare a non-blank field()."
                ));
                continue;
            }
            views.add(new ClauseView(
                    condField,
                    condition.operator(),
                    condition.values(),
                    condition.bool(),
                    condition.number(),
                    condition.decimal(),
                    trimToNull(condition.valueField())
            ));
        }
        return views;
    }

    private static void reviewClause(
            Class<?> targetType,
            PropertyDescriptor annotatedProp,
            Set<UiConditionEffect> ruleEffects,
            ClauseView clause,
            DtoPropertyIndex index,
            Map<String, Set<String>> dependencyGraph,
            List<SemanticMetadataReviewIssue> issues
    ) {
        String annotatedName = annotatedProp.wireName();
        int populatedSlots = countPopulatedRhsSlots(clause);
        if (populatedSlots > 1) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-predicate-ambiguous",
                    targetType.getName(),
                    annotatedName,
                    "@UiWhen clause referencing '" + clause.field()
                            + "' must populate at most one of values(), bool(), number(), decimal(), or valueField()."
            ));
            return;
        }
        if (clause.operator() == ConditionOperator.AUTO && populatedSlots == 0) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-predicate-missing",
                    targetType.getName(),
                    annotatedName,
                    "@UiWhen clause referencing '" + clause.field()
                            + "' uses ConditionOperator.AUTO without literals or valueField()."
            ));
            return;
        }

        ConditionOperator effectiveOp = resolveEffectiveOperator(clause);
        if (!reviewOperatorArity(targetType, annotatedName, clause, effectiveOp, issues)) {
            return;
        }

        ResolvedFieldTarget lhs = resolvePath(index, clause.field());
        if (lhs.descriptor == null) {
            String message = lhs.supersededWireHint != null
                    ? "@UiWhen references Java field '" + clause.field()
                            + "' which is serialized as '" + lhs.supersededWireHint
                            + "' via @JsonProperty; reference '" + lhs.supersededWireHint + "' instead."
                    : "@UiWhen references unknown DTO property '" + clause.field() + "'.";
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-field-unknown",
                    targetType.getName(),
                    annotatedName,
                    message
            ));
        } else {
            if (lhs.rootWireName.equals(annotatedName)) {
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.ERROR,
                        "uiwhen-self-reference",
                        targetType.getName(),
                        annotatedName,
                        "@UiWhen on '" + annotatedName + "' cannot reference itself (" + ruleEffects + ")."
                ));
            } else if (!ruleEffects.isEmpty()) {
                dependencyGraph.computeIfAbsent(annotatedName, ignored -> new LinkedHashSet<>()).add(lhs.rootWireName);
            }
        }

        ResolvedFieldTarget rhsField = null;
        if (clause.valueField() != null) {
            rhsField = resolvePath(index, clause.valueField());
            if (rhsField.descriptor == null) {
                String message = rhsField.supersededWireHint != null
                        ? "@UiWhen valueField '" + clause.valueField()
                                + "' is serialized as '" + rhsField.supersededWireHint
                                + "' via @JsonProperty; reference '" + rhsField.supersededWireHint + "' instead."
                        : "@UiWhen valueField references unknown DTO property '" + clause.valueField() + "'.";
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.ERROR,
                        "uiwhen-field-unknown",
                        targetType.getName(),
                        annotatedName,
                        message
                ));
            } else {
                if (rhsField.rootWireName.equals(annotatedName)) {
                    issues.add(new SemanticMetadataReviewIssue(
                            SemanticMetadataIssueSeverity.ERROR,
                            "uiwhen-self-reference",
                            targetType.getName(),
                            annotatedName,
                            "@UiWhen valueField on '" + annotatedName + "' cannot reference itself."
                    ));
                } else if (!ruleEffects.isEmpty()) {
                    dependencyGraph.computeIfAbsent(annotatedName, ignored -> new LinkedHashSet<>()).add(rhsField.rootWireName);
                }
            }
        }

        if (lhs.descriptor == null) {
            return;
        }

        reviewOperatorAndValueCompatibility(targetType, annotatedName, lhs.descriptor, rhsField != null ? rhsField.descriptor : null, clause, effectiveOp, issues);
    }

    private static boolean reviewOperatorArity(
            Class<?> targetType,
            String annotatedName,
            ClauseView clause,
            ConditionOperator op,
            List<SemanticMetadataReviewIssue> issues
    ) {
        if (clause.decimal() != null) {
            for (double d : clause.decimal()) {
                if (!Double.isFinite(d)) {
                    issues.add(new SemanticMetadataReviewIssue(
                            SemanticMetadataIssueSeverity.ERROR,
                            "uiwhen-operator-value-mismatch",
                            targetType.getName(),
                            annotatedName,
                            "@UiWhen decimal() must contain only finite numbers (found " + d + ")."
                    ));
                    return false;
                }
            }
        }

        int literalCount = literalCount(clause);
        boolean hasValueField = clause.valueField() != null;

        if (isUnaryOperator(op)) {
            if (literalCount > 0 || hasValueField) {
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.ERROR,
                        "uiwhen-operator-value-mismatch",
                        targetType.getName(),
                        annotatedName,
                        "@UiWhen unary operator " + op + " does not accept literals or valueField()."
                ));
                return false;
            }
            return true;
        }

        if (op == ConditionOperator.IN || op == ConditionOperator.NOT_IN) {
            if (hasValueField || literalCount == 0) {
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.ERROR,
                        "uiwhen-operator-value-mismatch",
                        targetType.getName(),
                        annotatedName,
                        "@UiWhen operator " + op + " requires 1+ literal values and cannot use valueField()."
                ));
                return false;
            }
            return true;
        }

        if (!hasValueField && literalCount != 1) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-operator-value-mismatch",
                    targetType.getName(),
                    annotatedName,
                    "@UiWhen operator " + op + " requires exactly 1 literal value or valueField()."
            ));
            return false;
        }
        return true;
    }

    private static void reviewOperatorAndValueCompatibility(
            Class<?> targetType,
            String annotatedName,
            PropertyDescriptor lhs,
            PropertyDescriptor rhs,
            ClauseView clause,
            ConditionOperator op,
            List<SemanticMetadataReviewIssue> issues
    ) {
        Class<?> lhsRaw = unwrapLeafType(lhs.genericType());
        if (lhsRaw == null) {
            return;
        }

        boolean isBoolean = lhsRaw == boolean.class || lhsRaw == Boolean.class;
        boolean isNumber = isNumericType(lhsRaw);
        boolean isString = CharSequence.class.isAssignableFrom(lhsRaw);
        boolean isCollection = Collection.class.isAssignableFrom(lhsRaw) || lhsRaw.isArray();
        boolean isEnum = lhsRaw.isEnum();
        boolean isTemporal = isTemporalType(lhsRaw);

        if ((op == ConditionOperator.IS_BLANK || op == ConditionOperator.IS_NOT_BLANK) && !(isString || isCollection)) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-operator-type-incompatible",
                    targetType.getName(),
                    annotatedName,
                    "@UiWhen operator " + op + " is only compatible with String or Collection/array fields (found "
                            + lhsRaw.getSimpleName() + " on '" + clause.field() + "')."
            ));
            return;
        }
        if ((op == ConditionOperator.STARTS_WITH || op == ConditionOperator.ENDS_WITH) && !isString) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-operator-type-incompatible",
                    targetType.getName(),
                    annotatedName,
                    "@UiWhen operator " + op + " requires a String target field (found "
                            + lhsRaw.getSimpleName() + " on '" + clause.field() + "')."
            ));
            return;
        }
        if ((op == ConditionOperator.CONTAINS || op == ConditionOperator.NOT_CONTAINS) && !(isString || isCollection)) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-operator-type-incompatible",
                    targetType.getName(),
                    annotatedName,
                    "@UiWhen operator " + op + " requires a String or Collection/array target field (found "
                            + lhsRaw.getSimpleName() + " on '" + clause.field() + "')."
            ));
            return;
        }
        if ((op == ConditionOperator.IN || op == ConditionOperator.NOT_IN) && (isBoolean || isCollection)) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-operator-type-incompatible",
                    targetType.getName(),
                    annotatedName,
                    "@UiWhen operator " + op + " is incompatible with "
                            + lhsRaw.getSimpleName() + " on '" + clause.field() + "'."
            ));
            return;
        }
        if ((op == ConditionOperator.EQUALS || op == ConditionOperator.NOT_EQUALS)
                && isCollection
                && clause.valueField() == null) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-operator-type-incompatible",
                    targetType.getName(),
                    annotatedName,
                    "@UiWhen scalar operator " + op + " cannot compare Collection/array property '"
                            + clause.field() + "' against scalar literals; use CONTAINS/NOT_CONTAINS or IS_BLANK."
            ));
            return;
        }
        if (isOrderedComparison(op)) {
            if (isBoolean || isEnum || isCollection) {
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.ERROR,
                        "uiwhen-operator-type-incompatible",
                        targetType.getName(),
                        annotatedName,
                        "@UiWhen ordered comparison " + op + " is incompatible with "
                                + lhsRaw.getSimpleName() + " on '" + clause.field() + "'."
                ));
                return;
            }
            if (lhsRaw == OffsetDateTime.class || lhsRaw == ZonedDateTime.class) {
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.WARNING,
                        "uiwhen-temporal-offset-comparison",
                        targetType.getName(),
                        annotatedName,
                        "@UiWhen ordered comparison " + op + " on " + lhsRaw.getSimpleName() + " '" + clause.field()
                                + "' uses lexicographical ISO string comparison; use raw JSON Logic {\"date\": ...} if mixed timezone offsets can occur."
                ));
            }
        }

        if (isUnaryOperator(op)) {
            return;
        }

        if (clause.valueField() != null) {
            if (rhs != null) {
                Class<?> rhsRaw = unwrapLeafType(rhs.genericType());
                Class<?> lhsCompareType = (op == ConditionOperator.CONTAINS || op == ConditionOperator.NOT_CONTAINS) && isCollection
                        ? unwrapCollectionElementType(lhs.genericType())
                        : lhsRaw;
                if (lhsCompareType != null && rhsRaw != null && !arePeerTypesCompatible(lhsCompareType, rhsRaw, op)) {
                    issues.add(new SemanticMetadataReviewIssue(
                            SemanticMetadataIssueSeverity.ERROR,
                            "uiwhen-value-type-incompatible",
                            targetType.getName(),
                            annotatedName,
                            "@UiWhen compares '" + clause.field() + "' (" + lhsCompareType.getSimpleName()
                                    + ") against incompatible valueField '" + clause.valueField() + "' (" + rhsRaw.getSimpleName() + ")."
                    ));
                }
            }
            return;
        }

        Class<?> effectiveTargetType = (op == ConditionOperator.CONTAINS || op == ConditionOperator.NOT_CONTAINS) && isCollection
                ? unwrapCollectionElementType(lhs.genericType())
                : lhsRaw;
        if (effectiveTargetType == null) {
            return;
        }

        if ((op == ConditionOperator.STARTS_WITH || op == ConditionOperator.ENDS_WITH)
                && (clause.values() == null || clause.values().length == 0)) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-value-type-incompatible",
                    targetType.getName(),
                    annotatedName,
                    "@UiWhen operator " + op + " requires values() string literal."
            ));
            return;
        }

        if (effectiveTargetType.isEnum()) {
            reviewEnumSlotCompatibility(targetType, annotatedName, clause, effectiveTargetType, issues);
            return;
        }

        if (effectiveTargetType == boolean.class || effectiveTargetType == Boolean.class) {
            if (clause.bool() == null || clause.bool().length == 0) {
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.ERROR,
                        "uiwhen-value-type-incompatible",
                        targetType.getName(),
                        annotatedName,
                        "@UiWhen targeting boolean property '" + clause.field() + "' must use bool = true/false."
                ));
            }
            return;
        }

        if (isNumericType(effectiveTargetType)) {
            if (clause.bool() != null && clause.bool().length > 0) {
                reportValueTypeIncompatible(targetType, annotatedName, clause.field(), effectiveTargetType, "bool", issues);
            } else if (clause.values() != null && clause.values().length > 0) {
                reportValueTypeIncompatible(
                        targetType,
                        annotatedName,
                        clause.field(),
                        effectiveTargetType,
                        "values='" + clause.values()[0] + "' (use number() or decimal() instead of values())",
                        issues
                );
            } else if (clause.decimal() != null && clause.decimal().length > 0 && isIntegralNumberType(effectiveTargetType)) {
                for (double d : clause.decimal()) {
                    BigDecimal bd = BigDecimal.valueOf(d).stripTrailingZeros();
                    if (bd.scale() > 0) {
                        reportValueTypeIncompatible(targetType, annotatedName, clause.field(), effectiveTargetType, "decimal=" + d, issues);
                        break;
                    }
                }
            }
            return;
        }

        if (isTemporalType(effectiveTargetType)) {
            if ((clause.bool() != null && clause.bool().length > 0)
                    || (clause.number() != null && clause.number().length > 0)
                    || (clause.decimal() != null && clause.decimal().length > 0)) {
                reportValueTypeIncompatible(targetType, annotatedName, clause.field(), effectiveTargetType, "non-string slot", issues);
            } else if (clause.values() != null) {
                for (String raw : clause.values()) {
                    if (!canParseTemporal(raw, effectiveTargetType)) {
                        reportValueTypeIncompatible(targetType, annotatedName, clause.field(), effectiveTargetType, "values='" + raw + "'", issues);
                        break;
                    }
                }
            }
            return;
        }

        if (CharSequence.class.isAssignableFrom(effectiveTargetType)) {
            if ((clause.bool() != null && clause.bool().length > 0)
                    || (clause.number() != null && clause.number().length > 0)
                    || (clause.decimal() != null && clause.decimal().length > 0)) {
                reportValueTypeIncompatible(targetType, annotatedName, clause.field(), effectiveTargetType, "non-string slot", issues);
                return;
            }
            if (clause.values() != null && clause.values().length > 0) {
                reviewClosedOptionCatalogWarning(targetType, annotatedName, lhs, clause.values(), issues);
            }
        }
    }

    private static void reviewEnumSlotCompatibility(
            Class<?> targetType,
            String annotatedName,
            ClauseView clause,
            Class<?> enumType,
            List<SemanticMetadataReviewIssue> issues
    ) {
        EnumCatalog catalog = inspectEnumCatalog(enumType);
        if (clause.bool() != null && clause.bool().length > 0) {
            reportValueTypeIncompatible(targetType, annotatedName, clause.field(), enumType, "bool", issues);
            return;
        }
        if (clause.decimal() != null && clause.decimal().length > 0) {
            reportValueTypeIncompatible(targetType, annotatedName, clause.field(), enumType, "decimal", issues);
            return;
        }
        if (clause.number() != null && clause.number().length > 0) {
            if (!catalog.integralJsonValue) {
                reportValueTypeIncompatible(targetType, annotatedName, clause.field(), enumType, "number", issues);
                return;
            }
            for (long n : clause.number()) {
                if (!catalog.integralTokens.contains(n)) {
                    issues.add(new SemanticMetadataReviewIssue(
                            SemanticMetadataIssueSeverity.ERROR,
                            "uiwhen-enum-value-unknown",
                            targetType.getName(),
                            annotatedName,
                            "@UiWhen references unknown numeric @JsonValue '" + n + "' on enum "
                                    + enumType.getSimpleName() + " (valid: " + catalog.integralTokens + ")."
                    ));
                    return;
                }
            }
            return;
        }
        if (clause.values() != null && clause.values().length > 0) {
            if (catalog.integralJsonValue) {
                reportValueTypeIncompatible(targetType, annotatedName, clause.field(), enumType, "values", issues);
                return;
            }
            for (String raw : clause.values()) {
                if (!catalog.stringTokens.contains(raw)) {
                    issues.add(new SemanticMetadataReviewIssue(
                            SemanticMetadataIssueSeverity.ERROR,
                            "uiwhen-enum-value-unknown",
                            targetType.getName(),
                            annotatedName,
                            "@UiWhen references unknown enum value '" + raw + "' on "
                                    + enumType.getSimpleName() + " (valid: " + catalog.stringTokens + ")."
                    ));
                    return;
                }
            }
        }
    }

    private static void reviewClosedOptionCatalogWarning(
            Class<?> targetType,
            String annotatedName,
            PropertyDescriptor lhs,
            String[] values,
            List<SemanticMetadataReviewIssue> issues
    ) {
        UISchema lhsUi = lhs.uiSchema();
        if (lhsUi == null) {
            return;
        }
        Set<String> allowed = new LinkedHashSet<>();
        if (lhsUi.optionItems() != null && lhsUi.optionItems().length > 0) {
            for (UiOption item : lhsUi.optionItems()) {
                if (item != null && item.value() != null && !item.value().isBlank()) {
                    allowed.add(item.value().trim());
                }
            }
        } else if (lhsUi.optionEnum() != null && lhsUi.optionEnum() != Void.class && lhsUi.optionEnum().isEnum()) {
            EnumCatalog catalog = inspectEnumCatalog(lhsUi.optionEnum());
            allowed.addAll(catalog.stringTokens);
            for (Long n : catalog.integralTokens) {
                allowed.add(String.valueOf(n));
            }
        }
        if (allowed.isEmpty()) {
            return;
        }
        for (String raw : values) {
            if (!allowed.contains(raw)) {
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.WARNING,
                        "uiwhen-option-value-unknown",
                        targetType.getName(),
                        annotatedName,
                        "@UiWhen references value '" + raw + "' outside closed options declared on '"
                                + lhs.wireName() + "' (available: " + allowed + ")."
                ));
                break;
            }
        }
    }

    private static void reviewEffectConflictsAndCoherence(
            Class<?> targetType,
            PropertyDescriptor prop,
            Set<UiConditionEffect> ownedEffects,
            Map<String, String> extraRawValues,
            List<SemanticMetadataReviewIssue> issues
    ) {
        UISchema ui = prop.uiSchema();
        String propName = prop.wireName();
        if (ui != null) {
            if (ownedEffects.contains(UiConditionEffect.DISPLAY) && !ui.conditionalDisplay().isBlank()) {
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.ERROR,
                        "uiwhen-legacy-conflict",
                        targetType.getName(),
                        propName,
                        "@UiWhen(effects = DISPLAY) conflicts with @UISchema(conditionalDisplay)."
                ));
            }
            if (ownedEffects.contains(UiConditionEffect.REQUIRED) && !ui.conditionalRequired().isBlank()) {
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.ERROR,
                        "uiwhen-legacy-conflict",
                        targetType.getName(),
                        propName,
                        "@UiWhen(effects = REQUIRED) conflicts with @UISchema(conditionalRequired)."
                ));
            }
            if (ownedEffects.contains(UiConditionEffect.READ_ONLY) && !ui.conditionalReadOnly().isBlank()) {
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.ERROR,
                        "uiwhen-legacy-conflict",
                        targetType.getName(),
                        propName,
                        "@UiWhen(effects = READ_ONLY) conflicts with @UISchema(conditionalReadOnly)."
                ));
            }
        }

        checkExtraConflict(targetType, propName, ownedEffects, extraRawValues, "conditionalDisplay", UiConditionEffect.DISPLAY, issues);
        checkExtraConflict(targetType, propName, ownedEffects, extraRawValues, "conditionalRequired", UiConditionEffect.REQUIRED, issues);
        checkExtraConflict(targetType, propName, ownedEffects, extraRawValues, "validation.conditionalRequired", UiConditionEffect.REQUIRED, issues);
        checkExtraConflict(targetType, propName, ownedEffects, extraRawValues, "conditionalReadOnly", UiConditionEffect.READ_ONLY, issues);

        if (ownedEffects.contains(UiConditionEffect.REQUIRED) && prop.unconditionalRequired()) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.WARNING,
                    "uiwhen-required-redundant-with-unconditional",
                    targetType.getName(),
                    propName,
                    "@UiWhen(effects = REQUIRED) is redundant with unconditional @NotNull/@NotBlank/@NotEmpty or @UISchema(required = true)."
            ));
        }
        if (ownedEffects.contains(UiConditionEffect.READ_ONLY) && ui != null && ui.readOnly()) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.WARNING,
                    "uiwhen-readonly-redundant-with-unconditional",
                    targetType.getName(),
                    propName,
                    "@UiWhen(effects = READ_ONLY) is masked by unconditional @UISchema(readOnly = true)."
            ));
        }
        if (ownedEffects.contains(UiConditionEffect.DISPLAY) && ui != null && (ui.hidden() || ui.formHidden())) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.WARNING,
                    "uiwhen-display-conflicts-with-unconditional-hidden",
                    targetType.getName(),
                    propName,
                    "@UiWhen(effects = DISPLAY) conflicts with unconditional @UISchema(hidden = true) or formHidden = true."
            ));
        }
    }

    private static void checkExtraConflict(
            Class<?> targetType,
            String propName,
            Set<UiConditionEffect> ownedEffects,
            Map<String, String> extraRawValues,
            String key,
            UiConditionEffect effect,
            List<SemanticMetadataReviewIssue> issues
    ) {
        if (ownedEffects.contains(effect) && extraRawValues.containsKey(key)) {
            issues.add(new SemanticMetadataReviewIssue(
                    SemanticMetadataIssueSeverity.ERROR,
                    "uiwhen-extra-property-conflict",
                    targetType.getName(),
                    propName,
                    "@UiWhen(effects = " + effect + ") conflicts with @UISchema.extraProperties('" + key + "')."
            ));
        }
    }

    private static void reviewPreferTypedAnnotation(
            Class<?> targetType,
            String propName,
            UISchema uiSchema,
            Map<String, String> extraRawValues,
            Set<UiConditionEffect> ownedEffects,
            ObjectMapper jsonMapper,
            JsonLogicExpressionValidator jsonLogicValidator,
            List<SemanticMetadataReviewIssue> issues
    ) {
        if (uiSchema != null) {
            if (!ownedEffects.contains(UiConditionEffect.DISPLAY)) {
                checkRepresentableRawCondition(targetType, propName, "@UISchema(conditionalDisplay)", uiSchema.conditionalDisplay(), jsonMapper, jsonLogicValidator, issues);
            }
            if (!ownedEffects.contains(UiConditionEffect.REQUIRED)) {
                checkRepresentableRawCondition(targetType, propName, "@UISchema(conditionalRequired)", uiSchema.conditionalRequired(), jsonMapper, jsonLogicValidator, issues);
            }
            if (!ownedEffects.contains(UiConditionEffect.READ_ONLY)) {
                checkRepresentableRawCondition(targetType, propName, "@UISchema(conditionalReadOnly)", uiSchema.conditionalReadOnly(), jsonMapper, jsonLogicValidator, issues);
            }
        }
        checkExtraPreferTyped(targetType, propName, ownedEffects, extraRawValues, "conditionalDisplay", UiConditionEffect.DISPLAY, jsonMapper, jsonLogicValidator, issues);
        checkExtraPreferTyped(targetType, propName, ownedEffects, extraRawValues, "conditionalRequired", UiConditionEffect.REQUIRED, jsonMapper, jsonLogicValidator, issues);
        checkExtraPreferTyped(targetType, propName, ownedEffects, extraRawValues, "validation.conditionalRequired", UiConditionEffect.REQUIRED, jsonMapper, jsonLogicValidator, issues);
        checkExtraPreferTyped(targetType, propName, ownedEffects, extraRawValues, "conditionalReadOnly", UiConditionEffect.READ_ONLY, jsonMapper, jsonLogicValidator, issues);
    }

    private static void checkExtraPreferTyped(
            Class<?> targetType,
            String propName,
            Set<UiConditionEffect> ownedEffects,
            Map<String, String> extraRawValues,
            String key,
            UiConditionEffect effect,
            ObjectMapper jsonMapper,
            JsonLogicExpressionValidator jsonLogicValidator,
            List<SemanticMetadataReviewIssue> issues
    ) {
        if (!ownedEffects.contains(effect) && extraRawValues.containsKey(key)) {
            checkRepresentableRawCondition(
                    targetType,
                    propName,
                    "@UISchema.extraProperties('" + key + "')",
                    extraRawValues.get(key),
                    jsonMapper,
                    jsonLogicValidator,
                    issues
            );
        }
    }

    private static void checkRepresentableRawCondition(
            Class<?> targetType,
            String propName,
            String sourceDesc,
            String rawJson,
            ObjectMapper jsonMapper,
            JsonLogicExpressionValidator jsonLogicValidator,
            List<SemanticMetadataReviewIssue> issues
    ) {
        String trimmed = trimToNull(rawJson);
        if (trimmed == null) {
            return;
        }
        try {
            Object parsed = jsonMapper.readValue(trimmed, Object.class);
            if (!(parsed instanceof Map<?, ?> parsedMap)) {
                return;
            }
            jsonLogicValidator.validateCondition(parsedMap, sourceDesc, false);
            if (isIsomorphicToUiWhen(parsedMap)) {
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.WARNING,
                        "uiwhen-prefer-typed-annotation",
                        targetType.getName(),
                        propName,
                        "Prefer @UiWhen instead of raw JSON Logic string in " + sourceDesc + "."
                ));
            }
        } catch (Exception ignored) {
            // Syntax errors are reported by uischema-conditional-*-invalid / resolver fail-closed checks.
        }
    }

    static boolean isIsomorphicToUiWhen(Map<?, ?> expr) {
        if (expr == null || expr.size() != 1) {
            return false;
        }
        Object inner = expr;
        Map<?, ?> current = (Map<?, ?>) inner;
        if (current.containsKey("!") && current.size() == 1) {
            List<?> args = asList(current.get("!"));
            if (args.size() != 1) {
                return false;
            }
            if (!(args.get(0) instanceof Map<?, ?> unwrapped)) {
                return false;
            }
            // Could be FALSY {"!":[{"var":"x"}]}, NOT_IN/NOT_BLANK/NOT_CONTAINS, or negated group.
            if (isSimplePredicate(current)) {
                return true;
            }
            current = unwrapped;
        }
        if (current.size() != 1) {
            return false;
        }
        String op = String.valueOf(current.keySet().iterator().next());
        if ("and".equals(op) || "or".equals(op)) {
            List<?> children = asList(current.get(op));
            if (children.isEmpty()) {
                return false;
            }
            for (Object child : children) {
                if (!(child instanceof Map<?, ?> childMap) || !isSimplePredicate(childMap)) {
                    return false;
                }
            }
            return true;
        }
        return isSimplePredicate(current);
    }

    private static boolean isSimplePredicate(Map<?, ?> node) {
        if (node == null || node.size() != 1) {
            return false;
        }
        Object rawOp = node.keySet().iterator().next();
        if (!(rawOp instanceof String op) || !SUPPORTED_ISOMORPHIC_OPERATORS.contains(op)) {
            return false;
        }
        List<?> args = asList(node.get(op));
        return switch (op) {
            case "!!" -> args.size() == 1 && isVarObject(args.get(0));
            case "isBlank" -> args.size() == 1 && isVarObject(args.get(0));
            case "!" -> args.size() == 1 && (isVarObject(args.get(0)) || isNegatableInnerPredicate(args.get(0)));
            case "==", "!=" -> args.size() == 2 && isVarObject(args.get(0)) && (args.get(1) == null || isScalarLiteral(args.get(1)) || isVarObject(args.get(1)));
            case "===", "!==", ">", ">=", "<", "<=", "contains", "startsWith", "endsWith" ->
                    args.size() == 2 && isVarObject(args.get(0)) && (isScalarLiteral(args.get(1)) || isVarObject(args.get(1)));
            case "in" -> args.size() == 2 && isVarObject(args.get(0)) && isScalarLiteralList(args.get(1));
            default -> false;
        };
    }

    private static boolean isNegatableInnerPredicate(Object candidate) {
        if (!(candidate instanceof Map<?, ?> map) || map.size() != 1) {
            return false;
        }
        Object rawOp = map.keySet().iterator().next();
        if (!(rawOp instanceof String op)) {
            return false;
        }
        if (!Set.of("in", "isBlank", "contains").contains(op)) {
            return false;
        }
        return isSimplePredicate(map);
    }

    private static boolean isVarObject(Object candidate) {
        if (!(candidate instanceof Map<?, ?> map) || map.size() != 1 || !map.containsKey("var")) {
            return false;
        }
        Object varArg = map.get("var");
        return varArg instanceof String s && !s.isBlank();
    }

    private static boolean isScalarLiteral(Object candidate) {
        return candidate instanceof String
                || (candidate instanceof Number n && Double.isFinite(n.doubleValue()))
                || candidate instanceof Boolean;
    }

    private static boolean isScalarLiteralList(Object candidate) {
        if (!(candidate instanceof List<?> list) || list.isEmpty()) {
            return false;
        }
        Class<?> expectedKind = null;
        for (Object item : list) {
            if (!isScalarLiteral(item)) {
                return false;
            }
            Class<?> kind = item instanceof String ? String.class
                    : (item instanceof Number ? Number.class : Boolean.class);
            if (expectedKind == null) {
                expectedKind = kind;
            } else if (expectedKind != kind) {
                return false;
            }
        }
        return true;
    }

    private static List<?> asList(Object raw) {
        return raw instanceof List<?> list ? list : List.of(raw);
    }

    private static void reviewDependencyCycles(
            Class<?> targetType,
            Map<String, Set<String>> graph,
            List<SemanticMetadataReviewIssue> issues
    ) {
        if (graph.isEmpty()) {
            return;
        }
        Set<String> visited = new LinkedHashSet<>();
        Set<String> onStack = new LinkedHashSet<>();
        Deque<String> path = new ArrayDeque<>();
        Set<String> reportedStarts = new LinkedHashSet<>();

        for (String start : graph.keySet()) {
            if (!visited.contains(start)) {
                dfsCycle(targetType, start, graph, visited, onStack, path, reportedStarts, issues);
            }
        }
    }

    private static void dfsCycle(
            Class<?> targetType,
            String current,
            Map<String, Set<String>> graph,
            Set<String> visited,
            Set<String> onStack,
            Deque<String> path,
            Set<String> reportedStarts,
            List<SemanticMetadataReviewIssue> issues
    ) {
        visited.add(current);
        onStack.add(current);
        path.addLast(current);

        for (String next : graph.getOrDefault(current, Set.of())) {
            if (!visited.contains(next)) {
                dfsCycle(targetType, next, graph, visited, onStack, path, reportedStarts, issues);
            } else if (onStack.contains(next) && reportedStarts.add(next)) {
                List<String> cycle = extractCycleSegment(path, next);
                issues.add(new SemanticMetadataReviewIssue(
                        SemanticMetadataIssueSeverity.ERROR,
                        "uiwhen-dependency-cycle",
                        targetType.getName(),
                        next,
                        "@UiWhen rules form a cyclic field dependency: " + String.join(" -> ", cycle) + "."
                ));
            }
        }

        path.removeLast();
        onStack.remove(current);
    }

    private static List<String> extractCycleSegment(Deque<String> path, String cycleStart) {
        List<String> segment = new ArrayList<>();
        boolean collecting = false;
        for (String node : path) {
            if (node.equals(cycleStart)) {
                collecting = true;
            }
            if (collecting) {
                segment.add(node);
            }
        }
        segment.add(cycleStart);
        return segment;
    }

    private static DtoPropertyIndex buildPropertyIndex(Class<?> dtoType) {
        Map<String, RawMember> rawByJavaName = new LinkedHashMap<>();

        List<Class<?>> hierarchy = new ArrayList<>();
        Class<?> current = dtoType;
        while (current != null && current != Object.class && current != Record.class) {
            hierarchy.add(current);
            current = current.getSuperclass();
        }

        // Walk base -> concrete so @JsonProperty/@JsonIgnore and subclass overrides compose cleanly per javaName.
        for (int i = hierarchy.size() - 1; i >= 0; i--) {
            Class<?> type = hierarchy.get(i);
            int levelOrder = hierarchy.size() - 1 - i;
            if (type.isRecord()) {
                for (RecordComponent component : type.getRecordComponents()) {
                    RawMember raw = rawByJavaName.computeIfAbsent(component.getName(), RawMember::new);
                    raw.genericType = component.getGenericType();
                    if (isJsonIgnored(component.getDeclaredAnnotation(JsonIgnore.class))) {
                        raw.ignored = true;
                    }
                    String explicit = extractExplicitJsonProperty(component.getDeclaredAnnotation(JsonProperty.class));
                    if (explicit != null) {
                        raw.explicitWireName = explicit;
                    }
                    List<Annotation> levelAnns = new ArrayList<>(Arrays.asList(component.getAnnotations()));
                    Method accessor = component.getAccessor();
                    if (accessor != null) {
                        if (isJsonIgnored(accessor.getAnnotation(JsonIgnore.class))) {
                            raw.ignored = true;
                        }
                        String accWire = extractExplicitJsonProperty(accessor.getAnnotation(JsonProperty.class));
                        if (accWire != null) {
                            raw.explicitWireName = accWire;
                        }
                        levelAnns.addAll(Arrays.asList(accessor.getAnnotations()));
                    }
                    raw.annotationsByHierarchyLevel.put(levelOrder, levelAnns);
                }
            }
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                    continue;
                }
                RawMember raw = rawByJavaName.computeIfAbsent(field.getName(), RawMember::new);
                raw.genericType = field.getGenericType();
                if (isJsonIgnored(field.getAnnotation(JsonIgnore.class))) {
                    raw.ignored = true;
                }
                String explicit = extractExplicitJsonProperty(field.getAnnotation(JsonProperty.class));
                if (explicit != null) {
                    raw.explicitWireName = explicit;
                }
                raw.annotationsByHierarchyLevel
                        .computeIfAbsent(levelOrder, ignored -> new ArrayList<>())
                        .addAll(Arrays.asList(field.getAnnotations()));
            }
            for (Method method : type.getDeclaredMethods()) {
                if (Modifier.isStatic(method.getModifiers()) || method.isSynthetic() || method.isBridge() || method.getParameterCount() != 0) {
                    continue;
                }
                String propName = extractGetterPropertyName(method);
                if (propName == null) {
                    continue;
                }
                RawMember raw = rawByJavaName.computeIfAbsent(propName, RawMember::new);
                if (raw.genericType == null) {
                    raw.genericType = method.getGenericReturnType();
                }
                if (isJsonIgnored(method.getAnnotation(JsonIgnore.class))) {
                    raw.ignored = true;
                }
                String explicit = extractExplicitJsonProperty(method.getAnnotation(JsonProperty.class));
                if (explicit != null) {
                    raw.explicitWireName = explicit;
                }
                raw.annotationsByHierarchyLevel
                        .computeIfAbsent(levelOrder, ignored -> new ArrayList<>())
                        .addAll(Arrays.asList(method.getAnnotations()));
            }
        }

        Map<String, PropertyDescriptor> properties = new LinkedHashMap<>();
        Map<String, String> supersededJavaToWire = new LinkedHashMap<>();

        for (RawMember raw : rawByJavaName.values()) {
            if (raw.ignored) {
                continue;
            }
            String wire = raw.explicitWireName != null ? raw.explicitWireName : raw.javaName;
            if (!wire.equals(raw.javaName)) {
                supersededJavaToWire.put(raw.javaName, wire);
            }

            List<Integer> levelsAsc = new ArrayList<>(raw.annotationsByHierarchyLevel.keySet());
            Collections.sort(levelsAsc);

            List<Annotation> baseToConcrete = new ArrayList<>();
            for (Integer lvl : levelsAsc) {
                baseToConcrete.addAll(raw.annotationsByHierarchyLevel.get(lvl));
            }
            List<UiWhen> uiWhens = ResolverUtils.getRepeatableAnnotationsInPrecedenceOrder(
                    UiWhen.class, UiWhens.class, UiWhens::value, baseToConcrete.toArray(Annotation[]::new));

            List<Annotation> concreteToBase = new ArrayList<>();
            for (int i = levelsAsc.size() - 1; i >= 0; i--) {
                concreteToBase.addAll(raw.annotationsByHierarchyLevel.get(levelsAsc.get(i)));
            }
            Annotation[] subclassFirst = concreteToBase.toArray(Annotation[]::new);
            UISchema uiSchema = ResolverUtils.getAnnotation(UISchema.class, subclassFirst);
            boolean unconditionalRequired = (uiSchema != null && uiSchema.required())
                    || ResolverUtils.getAnnotation(NotNull.class, subclassFirst) != null
                    || ResolverUtils.getAnnotation(NotBlank.class, subclassFirst) != null
                    || ResolverUtils.getAnnotation(NotEmpty.class, subclassFirst) != null;

            properties.put(wire, new PropertyDescriptor(wire, raw.genericType, uiSchema, uiWhens, unconditionalRequired));
        }

        for (String wire : properties.keySet()) {
            supersededJavaToWire.remove(wire);
        }

        return new DtoPropertyIndex(Collections.unmodifiableMap(properties), Collections.unmodifiableMap(supersededJavaToWire));
    }

    private static String extractExplicitJsonProperty(JsonProperty jsonProp) {
        return jsonProp != null ? trimToNull(jsonProp.value()) : null;
    }

    private static ResolvedFieldTarget resolvePath(DtoPropertyIndex rootIndex, String path) {
        if (path == null || path.startsWith(".") || path.endsWith(".") || path.contains("..")) {
            return new ResolvedFieldTarget(null, null, null);
        }
        for (int i = 0; i < path.length(); i++) {
            if (Character.isWhitespace(path.charAt(i))) {
                return new ResolvedFieldTarget(null, null, null);
            }
        }
        String[] segments = path.split("\\.", -1);
        if (segments.length == 0) {
            return new ResolvedFieldTarget(null, null, null);
        }
        DtoPropertyIndex currentIndex = rootIndex;
        PropertyDescriptor resolved = null;
        String rootWireName = null;
        for (int i = 0; i < segments.length; i++) {
            String seg = segments[i].trim();
            if (seg.isEmpty()) {
                return new ResolvedFieldTarget(null, null, null);
            }
            PropertyDescriptor candidate = currentIndex.propertiesByWireName.get(seg);
            if (candidate == null) {
                String hint = i == 0 ? currentIndex.supersededJavaToWire.get(seg) : null;
                return new ResolvedFieldTarget(null, rootWireName, hint);
            }
            if (i == 0) {
                rootWireName = candidate.wireName();
            }
            resolved = candidate;
            if (i < segments.length - 1) {
                Class<?> nextClass = unwrapLeafType(candidate.genericType());
                if (nextClass == null || !isNavigableNestedDto(nextClass)) {
                    return new ResolvedFieldTarget(null, rootWireName, null);
                }
                currentIndex = buildPropertyIndex(nextClass);
            }
        }
        return new ResolvedFieldTarget(resolved, rootWireName, null);
    }

    private static boolean isNavigableNestedDto(Class<?> type) {
        if (type == null || type == Object.class || type.isPrimitive() || type.isEnum() || type.isArray()
                || Collection.class.isAssignableFrom(type) || Map.class.isAssignableFrom(type)) {
            return false;
        }
        String name = type.getName();
        return !name.startsWith("java.") && !name.startsWith("jakarta.") && !name.startsWith("org.springframework.");
    }

    private static EnumCatalog inspectEnumCatalog(Class<?> enumType) {
        Method jsonValueMethod = findJsonValueMethod(enumType);
        Field jsonValueField = jsonValueMethod == null ? findJsonValueField(enumType) : null;
        boolean integral = (jsonValueMethod != null && isIntegralNumberType(jsonValueMethod.getReturnType()))
                || (jsonValueField != null && isIntegralNumberType(jsonValueField.getType()));
        Set<String> stringTokens = new LinkedHashSet<>();
        Set<Long> integralTokens = new LinkedHashSet<>();

        Object[] constants = enumType.getEnumConstants();
        if (constants != null) {
            for (Object constant : constants) {
                if (!(constant instanceof Enum<?> enumConstant)) {
                    continue;
                }
                if (enumConstant instanceof PraxisUiOptionEnum praxisOption) {
                    if (praxisOption.value() != null) {
                        stringTokens.add(praxisOption.value());
                    }
                    continue;
                }
                if (jsonValueMethod != null || jsonValueField != null) {
                    try {
                        Object val = jsonValueMethod != null
                                ? jsonValueMethod.invoke(enumConstant)
                                : jsonValueField.get(enumConstant);
                        if (integral && val instanceof Number n) {
                            integralTokens.add(n.longValue());
                        } else if (val != null) {
                            stringTokens.add(String.valueOf(val));
                        }
                        continue;
                    } catch (Exception ignored) {
                        // Fall through to enum name.
                    }
                }
                stringTokens.add(enumConstant.name());
            }
        }
        return new EnumCatalog(integral, Collections.unmodifiableSet(stringTokens), Collections.unmodifiableSet(integralTokens));
    }

    private static Method findJsonValueMethod(Class<?> enumType) {
        for (Method method : enumType.getMethods()) {
            JsonValue ann = method.getAnnotation(JsonValue.class);
            if (ann != null && ann.value() && method.getParameterCount() == 0) {
                return method;
            }
        }
        for (Method method : enumType.getDeclaredMethods()) {
            JsonValue ann = method.getAnnotation(JsonValue.class);
            if (ann != null && ann.value() && method.getParameterCount() == 0) {
                method.setAccessible(true);
                return method;
            }
        }
        return null;
    }

    private static Field findJsonValueField(Class<?> enumType) {
        for (Field field : enumType.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            JsonValue ann = field.getAnnotation(JsonValue.class);
            if (ann != null && ann.value()) {
                field.setAccessible(true);
                return field;
            }
        }
        return null;
    }

    private static ConditionOperator resolveEffectiveOperator(ClauseView clause) {
        ConditionOperator op = clause.operator() == null ? ConditionOperator.AUTO : clause.operator();
        if (op != ConditionOperator.AUTO) {
            return op;
        }
        if (clause.valueField() != null) {
            return ConditionOperator.EQUALS;
        }
        return literalCount(clause) >= 2 ? ConditionOperator.IN : ConditionOperator.EQUALS;
    }

    private static boolean isUnaryOperator(ConditionOperator op) {
        return op == ConditionOperator.TRUTHY
                || op == ConditionOperator.FALSY
                || op == ConditionOperator.IS_NULL
                || op == ConditionOperator.IS_NOT_NULL
                || op == ConditionOperator.IS_BLANK
                || op == ConditionOperator.IS_NOT_BLANK;
    }

    private static boolean isOrderedComparison(ConditionOperator op) {
        return op == ConditionOperator.GREATER_THAN
                || op == ConditionOperator.GREATER_THAN_OR_EQUALS
                || op == ConditionOperator.LESS_THAN
                || op == ConditionOperator.LESS_THAN_OR_EQUALS;
    }

    private static int countPopulatedRhsSlots(ClauseView clause) {
        int count = 0;
        if (clause.values() != null && clause.values().length > 0) count++;
        if (clause.bool() != null && clause.bool().length > 0) count++;
        if (clause.number() != null && clause.number().length > 0) count++;
        if (clause.decimal() != null && clause.decimal().length > 0) count++;
        if (clause.valueField() != null) count++;
        return count;
    }

    private static int literalCount(ClauseView clause) {
        if (clause.values() != null && clause.values().length > 0) return clause.values().length;
        if (clause.bool() != null && clause.bool().length > 0) return clause.bool().length;
        if (clause.number() != null && clause.number().length > 0) return clause.number().length;
        if (clause.decimal() != null && clause.decimal().length > 0) return clause.decimal().length;
        return 0;
    }

    private static boolean hasAnyRhs(
            String[] values,
            boolean[] boolValues,
            long[] numberValues,
            double[] decimalValues,
            String valueField
    ) {
        return (values != null && values.length > 0)
                || (boolValues != null && boolValues.length > 0)
                || (numberValues != null && numberValues.length > 0)
                || (decimalValues != null && decimalValues.length > 0)
                || trimToNull(valueField) != null;
    }

    private static boolean arePeerTypesCompatible(Class<?> lhs, Class<?> rhs, ConditionOperator op) {
        if (lhs == rhs) {
            return true;
        }
        if ((op == ConditionOperator.CONTAINS || op == ConditionOperator.NOT_CONTAINS)
                && CharSequence.class.isAssignableFrom(lhs)
                && CharSequence.class.isAssignableFrom(rhs)) {
            return true;
        }
        if (isNumericType(lhs) && isNumericType(rhs)) {
            return true;
        }
        if ((lhs == boolean.class || lhs == Boolean.class) && (rhs == boolean.class || rhs == Boolean.class)) {
            return true;
        }
        if (CharSequence.class.isAssignableFrom(lhs) && CharSequence.class.isAssignableFrom(rhs)) {
            return true;
        }
        return lhs.isAssignableFrom(rhs) || rhs.isAssignableFrom(lhs);
    }

    private static boolean isNumericType(Class<?> type) {
        return Number.class.isAssignableFrom(type)
                || type == byte.class || type == short.class || type == int.class
                || type == long.class || type == float.class || type == double.class;
    }

    private static boolean isIntegralNumberType(Class<?> type) {
        return type == byte.class || type == Byte.class
                || type == short.class || type == Short.class
                || type == int.class || type == Integer.class
                || type == long.class || type == Long.class
                || type == BigInteger.class;
    }

    private static boolean isTemporalType(Class<?> type) {
        return type == LocalDate.class
                || type == LocalDateTime.class
                || type == OffsetDateTime.class
                || type == ZonedDateTime.class
                || type == Instant.class
                || type == LocalTime.class
                || type == YearMonth.class
                || type == Year.class;
    }

    private static boolean canParseTemporal(String raw, Class<?> targetType) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        String trimmed = raw.trim();
        try {
            if (targetType == LocalDate.class) {
                LocalDate.parse(trimmed);
            } else if (targetType == LocalDateTime.class) {
                LocalDateTime.parse(trimmed);
            } else if (targetType == OffsetDateTime.class) {
                OffsetDateTime.parse(trimmed);
            } else if (targetType == ZonedDateTime.class) {
                ZonedDateTime.parse(trimmed);
            } else if (targetType == Instant.class) {
                Instant.parse(trimmed);
            } else if (targetType == LocalTime.class) {
                LocalTime.parse(trimmed);
            } else if (targetType == YearMonth.class) {
                YearMonth.parse(trimmed);
            } else if (targetType == Year.class) {
                Year.parse(trimmed);
            }
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private static void reportValueTypeIncompatible(
            Class<?> targetType,
            String annotatedName,
            String referencedField,
            Class<?> expectedType,
            String providedDesc,
            List<SemanticMetadataReviewIssue> issues
    ) {
        issues.add(new SemanticMetadataReviewIssue(
                SemanticMetadataIssueSeverity.ERROR,
                "uiwhen-value-type-incompatible",
                targetType.getName(),
                annotatedName,
                "@UiWhen literal (" + providedDesc + ") is incompatible with '" + referencedField
                        + "' of type " + expectedType.getSimpleName() + "."
        ));
    }

    private static Class<?> unwrapLeafType(Type type) {
        if (type == null) {
            return null;
        }
        if (type instanceof Class<?> cls) {
            return cls;
        }
        if (type instanceof ParameterizedType pt) {
            Type raw = pt.getRawType();
            if (raw == Optional.class && pt.getActualTypeArguments().length == 1) {
                return unwrapLeafType(pt.getActualTypeArguments()[0]);
            }
            return raw instanceof Class<?> rawCls ? rawCls : null;
        }
        if (type instanceof WildcardType wt && wt.getUpperBounds().length > 0) {
            return unwrapLeafType(wt.getUpperBounds()[0]);
        }
        if (type instanceof TypeVariable<?> tv && tv.getBounds().length > 0) {
            return unwrapLeafType(tv.getBounds()[0]);
        }
        return null;
    }

    private static Class<?> unwrapCollectionElementType(Type type) {
        if (type instanceof ParameterizedType pt) {
            Type[] args = pt.getActualTypeArguments();
            if (args.length == 1) {
                return unwrapLeafType(args[0]);
            }
        } else if (type instanceof GenericArrayType gat) {
            return unwrapLeafType(gat.getGenericComponentType());
        } else if (type instanceof Class<?> cls && cls.isArray()) {
            return cls.getComponentType();
        }
        return null;
    }

    private static Map<String, String> extractExtraRawValues(UISchema uiSchema) {
        if (uiSchema == null || uiSchema.extraProperties() == null) {
            return Map.of();
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (ExtensionProperty prop : uiSchema.extraProperties()) {
            if (prop != null && prop.name() != null && !prop.name().isBlank()) {
                out.put(prop.name().trim(), prop.value());
            }
        }
        return out;
    }

    private static String extractGetterPropertyName(Method method) {
        String name = method.getName();
        if (name.startsWith("get") && name.length() > 3 && Character.isUpperCase(name.charAt(3)) && !"getClass".equals(name)) {
            return Character.toLowerCase(name.charAt(3)) + name.substring(4);
        }
        if (name.startsWith("is") && name.length() > 2 && Character.isUpperCase(name.charAt(2))
                && (method.getReturnType() == boolean.class || method.getReturnType() == Boolean.class)) {
            return Character.toLowerCase(name.charAt(2)) + name.substring(3);
        }
        return null;
    }

    private static boolean isJsonIgnored(JsonIgnore ignored) {
        return ignored != null && ignored.value();
    }

    private static String extractVarPath(Object rawArgs) {
        if (rawArgs instanceof String s) {
            return s.trim();
        }
        if (rawArgs instanceof List<?> list && !list.isEmpty() && list.get(0) instanceof String s) {
            return s.trim();
        }
        return null;
    }

    private static String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static final class RawMember {
        final String javaName;
        Type genericType;
        boolean ignored;
        String explicitWireName;
        final Map<Integer, List<Annotation>> annotationsByHierarchyLevel = new LinkedHashMap<>();

        RawMember(String javaName) {
            this.javaName = javaName;
        }
    }

    private record PropertyDescriptor(
            String wireName,
            Type genericType,
            UISchema uiSchema,
            List<UiWhen> uiWhenRules,
            boolean unconditionalRequired
    ) {}

    private record DtoPropertyIndex(
            Map<String, PropertyDescriptor> propertiesByWireName,
            Map<String, String> supersededJavaToWire
    ) {}

    private record ResolvedFieldTarget(
            PropertyDescriptor descriptor,
            String rootWireName,
            String supersededWireHint
    ) {}

    private record EnumCatalog(
            boolean integralJsonValue,
            Set<String> stringTokens,
            Set<Long> integralTokens
    ) {}

    private record ClauseView(
            String field,
            ConditionOperator operator,
            String[] values,
            boolean[] bool,
            long[] number,
            double[] decimal,
            String valueField
    ) {}
}
