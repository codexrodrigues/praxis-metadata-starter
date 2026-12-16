package org.praxisplatform.uischema.extension;

import org.praxisplatform.uischema.annotation.ConditionMatch;
import org.praxisplatform.uischema.annotation.ConditionOperator;
import org.praxisplatform.uischema.annotation.UiCondition;
import org.praxisplatform.uischema.annotation.UiConditionEffect;
import org.praxisplatform.uischema.annotation.UiWhen;
import org.praxisplatform.uischema.validation.JsonLogicExpressionValidator;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Compiles repeatable {@link UiWhen} / {@link UiCondition} declarations into canonical Praxis JSON Logic ASTs
 * validated by {@link JsonLogicExpressionValidator}.
 */
final class UiWhenConditionCompiler {

    private UiWhenConditionCompiler() {
    }

    static Map<UiConditionEffect, Map<String, Object>> compile(
            List<UiWhen> declarations,
            String propertyLabel,
            JsonLogicExpressionValidator validator
    ) {
        if (declarations == null || declarations.isEmpty()) {
            return Collections.emptyMap();
        }
        String label = (propertyLabel == null || propertyLabel.isBlank()) ? "<unnamed>" : propertyLabel.trim();
        Map<UiConditionEffect, List<Map<String, Object>>> expressionsByEffect = new EnumMap<>(UiConditionEffect.class);

        for (UiWhen rule : declarations) {
            if (rule == null) {
                continue;
            }
            UiConditionEffect[] effects = rule.effects();
            if (effects == null || effects.length == 0) {
                throw new IllegalArgumentException(
                        "@UiWhen on field '" + label + "' must declare at least one UiConditionEffect.");
            }
            Set<UiConditionEffect> ruleEffects = EnumSet.noneOf(UiConditionEffect.class);
            for (UiConditionEffect effect : effects) {
                if (effect == null || !ruleEffects.add(effect)) {
                    throw new IllegalArgumentException(
                            "@UiWhen on field '" + label + "' declares duplicate or null effect: " + effect + ".");
                }
            }

            Map<String, Object> compiledRule = compileRule(rule, label);
            for (UiConditionEffect effect : ruleEffects) {
                expressionsByEffect.computeIfAbsent(effect, ignored -> new ArrayList<>()).add(compiledRule);
            }
        }

        Map<UiConditionEffect, Map<String, Object>> compiledByEffect = new EnumMap<>(UiConditionEffect.class);
        for (Map.Entry<UiConditionEffect, List<Map<String, Object>>> entry : expressionsByEffect.entrySet()) {
            UiConditionEffect effect = entry.getKey();
            Map<String, Object> combined = combineEffectExpressions(entry.getValue());
            validator.validateCondition(combined, effect.wireKey(), false);
            compiledByEffect.put(effect, combined);
        }
        return Collections.unmodifiableMap(compiledByEffect);
    }

    private static Map<String, Object> compileRule(UiWhen rule, String propertyLabel) {
        String inlineField = trimToNull(rule.field());
        UiCondition[] conditions = rule.conditions();
        boolean hasConditions = conditions != null && conditions.length > 0;
        boolean hasInlinePredicate = inlineField != null
                || rule.operator() != ConditionOperator.AUTO
                || hasAnyRhs(rule.values(), rule.bool(), rule.number(), rule.decimal(), rule.valueField());

        if (inlineField == null && !hasConditions) {
            throw new IllegalArgumentException(
                    "@UiWhen on field '" + propertyLabel + "' must declare either inline field() or conditions().");
        }
        if (hasConditions && hasInlinePredicate) {
            throw new IllegalArgumentException(
                    "@UiWhen on field '" + propertyLabel + "' cannot mix inline predicate attributes with conditions().");
        }

        Map<String, Object> baseExpr;
        if (!hasConditions) {
            baseExpr = compileClause(
                    inlineField,
                    rule.operator(),
                    rule.values(),
                    rule.bool(),
                    rule.number(),
                    rule.decimal(),
                    rule.valueField(),
                    propertyLabel
            );
        } else {
            List<Map<String, Object>> compiledClauses = new ArrayList<>(conditions.length);
            for (UiCondition condition : conditions) {
                if (condition == null) {
                    throw new IllegalArgumentException(
                            "@UiWhen on field '" + propertyLabel + "' contains a null @UiCondition.");
                }
                compiledClauses.add(compileClause(
                        trimToNull(condition.field()),
                        condition.operator(),
                        condition.values(),
                        condition.bool(),
                        condition.number(),
                        condition.decimal(),
                        condition.valueField(),
                        propertyLabel
                ));
            }
            if (compiledClauses.size() == 1) {
                baseExpr = compiledClauses.get(0);
            } else {
                ConditionMatch match = rule.match() != null ? rule.match() : ConditionMatch.ALL;
                baseExpr = singleOp(match.jsonLogicOperator(), List.copyOf(compiledClauses));
            }
        }

        if (rule.negate()) {
            return singleOp("!", List.of(baseExpr));
        }
        return baseExpr;
    }

    private static Map<String, Object> compileClause(
            String field,
            ConditionOperator rawOperator,
            String[] values,
            boolean[] boolValues,
            long[] numberValues,
            double[] decimalValues,
            String rawValueField,
            String propertyLabel
    ) {
        if (field == null) {
            throw new IllegalArgumentException(
                    "@UiCondition inside @UiWhen on field '" + propertyLabel + "' requires a non-blank field().");
        }
        validatePropertyPath(field, "field", propertyLabel);

        String valueField = trimToNull(rawValueField);
        if (valueField != null) {
            validatePropertyPath(valueField, "valueField", propertyLabel);
        }
        RhsSlot rhsSlot = resolveRhsSlot(values, boolValues, numberValues, decimalValues, valueField, propertyLabel);
        ConditionOperator effectiveOp = resolveOperator(rawOperator, rhsSlot, propertyLabel, field);

        Map<String, Object> varExpr = singleOp("var", field);
        return switch (effectiveOp) {
            case EQUALS -> singleOp("===", Arrays.asList(varExpr, requireSingleOperand(effectiveOp, rhsSlot, propertyLabel, field)));
            case NOT_EQUALS -> singleOp("!==", Arrays.asList(varExpr, requireSingleOperand(effectiveOp, rhsSlot, propertyLabel, field)));
            case IN -> singleOp("in", List.of(varExpr, requireArrayLiterals(effectiveOp, rhsSlot, propertyLabel, field)));
            case NOT_IN -> singleOp("!", List.of(singleOp("in", List.of(varExpr, requireArrayLiterals(effectiveOp, rhsSlot, propertyLabel, field)))));
            case TRUTHY -> {
                requireNoRhs(effectiveOp, rhsSlot, propertyLabel, field);
                yield singleOp("!!", List.of(varExpr));
            }
            case FALSY -> {
                requireNoRhs(effectiveOp, rhsSlot, propertyLabel, field);
                yield singleOp("!", List.of(varExpr));
            }
            case IS_NULL -> {
                requireNoRhs(effectiveOp, rhsSlot, propertyLabel, field);
                yield singleOp("==", Arrays.asList(varExpr, null));
            }
            case IS_NOT_NULL -> {
                requireNoRhs(effectiveOp, rhsSlot, propertyLabel, field);
                yield singleOp("!=", Arrays.asList(varExpr, null));
            }
            case IS_BLANK -> {
                requireNoRhs(effectiveOp, rhsSlot, propertyLabel, field);
                yield singleOp("isBlank", List.of(varExpr));
            }
            case IS_NOT_BLANK -> {
                requireNoRhs(effectiveOp, rhsSlot, propertyLabel, field);
                yield singleOp("!", List.of(singleOp("isBlank", List.of(varExpr))));
            }
            case GREATER_THAN -> compileOrderedComparison(">", effectiveOp, varExpr, rhsSlot, propertyLabel, field);
            case GREATER_THAN_OR_EQUALS -> compileOrderedComparison(">=", effectiveOp, varExpr, rhsSlot, propertyLabel, field);
            case LESS_THAN -> compileOrderedComparison("<", effectiveOp, varExpr, rhsSlot, propertyLabel, field);
            case LESS_THAN_OR_EQUALS -> compileOrderedComparison("<=", effectiveOp, varExpr, rhsSlot, propertyLabel, field);
            case CONTAINS -> singleOp("contains", Arrays.asList(varExpr, requireSingleOperand(effectiveOp, rhsSlot, propertyLabel, field)));
            case NOT_CONTAINS -> singleOp("!", List.of(singleOp("contains", Arrays.asList(varExpr, requireSingleOperand(effectiveOp, rhsSlot, propertyLabel, field)))));
            case STARTS_WITH -> compileStringBinary("startsWith", effectiveOp, varExpr, rhsSlot, propertyLabel, field);
            case ENDS_WITH -> compileStringBinary("endsWith", effectiveOp, varExpr, rhsSlot, propertyLabel, field);
            case AUTO -> throw new IllegalStateException("AUTO must be resolved before switch.");
        };
    }

    private static Map<String, Object> compileOrderedComparison(
            String jsonOp,
            ConditionOperator op,
            Map<String, Object> varExpr,
            RhsSlot rhsSlot,
            String propertyLabel,
            String targetField
    ) {
        if (rhsSlot.kind == RhsKind.BOOL) {
            throw new IllegalArgumentException(
                    "@UiWhen operator " + op + " on field '" + propertyLabel + "' (referencing '" + targetField
                            + "') does not accept boolean literals.");
        }
        return singleOp(jsonOp, Arrays.asList(varExpr, requireSingleOperand(op, rhsSlot, propertyLabel, targetField)));
    }

    private static Map<String, Object> compileStringBinary(
            String jsonOp,
            ConditionOperator op,
            Map<String, Object> varExpr,
            RhsSlot rhsSlot,
            String propertyLabel,
            String targetField
    ) {
        if (rhsSlot.kind != RhsKind.VALUES && rhsSlot.kind != RhsKind.VALUE_FIELD) {
            throw new IllegalArgumentException(
                    "@UiWhen operator " + op + " on field '" + propertyLabel + "' (referencing '" + targetField
                            + "') requires a string literal in values() or valueField().");
        }
        return singleOp(jsonOp, Arrays.asList(varExpr, requireSingleOperand(op, rhsSlot, propertyLabel, targetField)));
    }

    private static ConditionOperator resolveOperator(
            ConditionOperator rawOperator,
            RhsSlot rhsSlot,
            String propertyLabel,
            String targetField
    ) {
        ConditionOperator op = rawOperator == null ? ConditionOperator.AUTO : rawOperator;
        if (op != ConditionOperator.AUTO) {
            return op;
        }
        if (rhsSlot.kind == RhsKind.VALUE_FIELD) {
            return ConditionOperator.EQUALS;
        }
        if (rhsSlot.kind == RhsKind.NONE) {
            throw new IllegalArgumentException(
                    "@UiWhen on field '" + propertyLabel + "' (referencing '" + targetField
                            + "') uses operator AUTO without literals or valueField(); declare an explicit unary operator such as TRUTHY or IS_NULL.");
        }
        return rhsSlot.literals.size() == 1 ? ConditionOperator.EQUALS : ConditionOperator.IN;
    }

    private static Object requireSingleOperand(
            ConditionOperator op,
            RhsSlot rhsSlot,
            String propertyLabel,
            String targetField
    ) {
        if (rhsSlot.kind == RhsKind.VALUE_FIELD) {
            return singleOp("var", rhsSlot.valueField);
        }
        if (rhsSlot.literals.size() != 1) {
            throw new IllegalArgumentException(
                    "@UiWhen operator " + op + " on field '" + propertyLabel + "' (referencing '" + targetField
                            + "') requires exactly 1 literal or valueField().");
        }
        return rhsSlot.literals.get(0);
    }

    private static List<Object> requireArrayLiterals(
            ConditionOperator op,
            RhsSlot rhsSlot,
            String propertyLabel,
            String targetField
    ) {
        if (rhsSlot.kind == RhsKind.VALUE_FIELD || rhsSlot.literals.isEmpty()) {
            throw new IllegalArgumentException(
                    "@UiWhen operator " + op + " on field '" + propertyLabel + "' (referencing '" + targetField
                            + "') requires at least 1 literal value and cannot use valueField().");
        }
        return rhsSlot.literals;
    }

    private static void requireNoRhs(
            ConditionOperator op,
            RhsSlot rhsSlot,
            String propertyLabel,
            String targetField
    ) {
        if (rhsSlot.kind != RhsKind.NONE) {
            throw new IllegalArgumentException(
                    "@UiWhen unary operator " + op + " on field '" + propertyLabel + "' (referencing '" + targetField
                            + "') does not accept literals or valueField().");
        }
    }

    private static RhsSlot resolveRhsSlot(
            String[] values,
            boolean[] boolValues,
            long[] numberValues,
            double[] decimalValues,
            String valueField,
            String propertyLabel
    ) {
        int populatedSlots = 0;
        if (values != null && values.length > 0) populatedSlots++;
        if (boolValues != null && boolValues.length > 0) populatedSlots++;
        if (numberValues != null && numberValues.length > 0) populatedSlots++;
        if (decimalValues != null && decimalValues.length > 0) populatedSlots++;
        if (valueField != null) populatedSlots++;

        if (populatedSlots > 1) {
            throw new IllegalArgumentException(
                    "@UiWhen clause on field '" + propertyLabel
                            + "' must populate at most one of values(), bool(), number(), decimal(), or valueField().");
        }
        if (populatedSlots == 0) {
            return RhsSlot.none();
        }
        if (valueField != null) {
            return RhsSlot.valueField(valueField);
        }
        if (values != null && values.length > 0) {
            return new RhsSlot(RhsKind.VALUES, List.copyOf(Arrays.asList(values)), null);
        }
        if (boolValues != null && boolValues.length > 0) {
            List<Object> list = new ArrayList<>(boolValues.length);
            for (boolean b : boolValues) {
                list.add(b);
            }
            return new RhsSlot(RhsKind.BOOL, List.copyOf(list), null);
        }
        if (numberValues != null && numberValues.length > 0) {
            List<Object> list = new ArrayList<>(numberValues.length);
            for (long n : numberValues) {
                list.add(n);
            }
            return new RhsSlot(RhsKind.NUMBER, List.copyOf(list), null);
        }
        List<Object> decimals = new ArrayList<>(decimalValues.length);
        for (double d : decimalValues) {
            if (!Double.isFinite(d)) {
                throw new IllegalArgumentException(
                        "@UiWhen decimal() on field '" + propertyLabel + "' must contain only finite numbers (found " + d + ").");
            }
            decimals.add(normalizeDecimal(d));
        }
        return new RhsSlot(RhsKind.DECIMAL, List.copyOf(decimals), null);
    }

    static Number normalizeDecimal(double value) {
        BigDecimal normalized = BigDecimal.valueOf(value).stripTrailingZeros();
        if (normalized.scale() <= 0) {
            BigInteger integer = normalized.toBigIntegerExact();
            if (integer.compareTo(BigInteger.valueOf(Long.MIN_VALUE)) >= 0
                    && integer.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) <= 0) {
                return integer.longValueExact();
            }
            return integer;
        }
        return normalized;
    }

    private static Map<String, Object> combineEffectExpressions(List<Map<String, Object>> expressions) {
        Set<Map<String, Object>> flattenedUnique = new LinkedHashSet<>();
        for (Map<String, Object> expr : expressions) {
            appendFlattenedAndClauses(expr, flattenedUnique);
        }
        if (flattenedUnique.size() == 1) {
            return flattenedUnique.iterator().next();
        }
        return singleOp("and", List.copyOf(flattenedUnique));
    }

    private static void appendFlattenedAndClauses(Map<String, Object> expr, Set<Map<String, Object>> target) {
        if (expr.size() == 1 && expr.containsKey("and") && expr.get("and") instanceof List<?> children) {
            for (Object child : children) {
                if (child instanceof Map<?, ?> childMap) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> castChild = (Map<String, Object>) childMap;
                    appendFlattenedAndClauses(castChild, target);
                }
            }
            return;
        }
        target.add(expr);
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

    private static void validatePropertyPath(String path, String attrName, String propertyLabel) {
        if (path.startsWith(".") || path.endsWith(".") || path.contains("..")) {
            throw new IllegalArgumentException(
                    "@UiWhen " + attrName + "() on field '" + propertyLabel
                            + "' contains an invalid property path: '" + path + "'.");
        }
        for (int i = 0; i < path.length(); i++) {
            if (Character.isWhitespace(path.charAt(i))) {
                throw new IllegalArgumentException(
                        "@UiWhen " + attrName + "() on field '" + propertyLabel
                                + "' cannot contain whitespace in property path: '" + path + "'.");
            }
        }
    }

    private static String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static Map<String, Object> singleOp(String operator, Object args) {
        Map<String, Object> map = new LinkedHashMap<>(1);
        map.put(operator, args);
        return Collections.unmodifiableMap(map);
    }

    private enum RhsKind {
        NONE, VALUES, BOOL, NUMBER, DECIMAL, VALUE_FIELD
    }

    private record RhsSlot(RhsKind kind, List<Object> literals, String valueField) {
        static RhsSlot none() {
            return new RhsSlot(RhsKind.NONE, List.of(), null);
        }

        static RhsSlot valueField(String valueField) {
            return new RhsSlot(RhsKind.VALUE_FIELD, List.of(), valueField);
        }
    }
}
