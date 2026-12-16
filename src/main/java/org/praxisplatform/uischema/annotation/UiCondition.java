package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Individual typed predicate clause used inside {@link UiWhen#conditions()}.
 * Follows {@link FilterCriterion} single-element array ergonomics (JLS §9.7.1)
 * for concise literal declarations without ambiguity between omitted values and {@code false}/{@code 0}.
 *
 * @since 8.0.0
 */
@Target({})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiCondition {

    /**
     * Referenced property name (or dotted nested path) in the same DTO.
     * Emits {@code {"var": "<field>"}} without synthetic root prefixes.
     */
    String field();

    /** Comparison or unary predicate operator. Defaults to {@link ConditionOperator#AUTO}. */
    ConditionOperator operator() default ConditionOperator.AUTO;

    /** String, Enum wire value, or ISO-8601 temporal literal(s). */
    String[] values() default {};

    /** Explicit boolean literal(s) (e.g., {@code bool = true} or {@code bool = false}). */
    boolean[] bool() default {};

    /** Explicit integer literal(s) (e.g., {@code number = 10}). */
    long[] number() default {};

    /** Explicit finite decimal literal(s) (e.g., {@code decimal = 12.5}). */
    double[] decimal() default {};

    /**
     * Optional peer DTO property path used as the right-hand operand ({@code {"var": "<valueField>"}})
     * for field-to-field comparisons (e.g., {@code discountAmount > maxDiscountAmount}).
     */
    String valueField() default "";
}
