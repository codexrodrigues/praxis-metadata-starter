package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares a typed, compile-time checked conditional UI rule governing one or more
 * {@link UiConditionEffect}s on the annotated DTO field/accessor/record component or
 * host stereotype annotation ({@link ElementType#ANNOTATION_TYPE}).
 *
 * <p>Supports two mutually exclusive authoring forms:</p>
 * <ol>
 *   <li><strong>Inline single-clause shorthand:</strong> populate {@link #field()} + operator/value slots.</li>
 *   <li><strong>Multi-clause compound rule:</strong> leave {@link #field()} blank and populate
 *       {@link #conditions()} combined by {@link #match()}.</li>
 * </ol>
 *
 * @since 8.0.0
 */
@Documented
@Repeatable(UiWhens.class)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiWhen {

    /** One or more target effects governed by this condition (must be non-empty, no duplicates). */
    UiConditionEffect[] effects();

    // --- Inline single-clause shorthand ---

    /** Referenced DTO property path for single-clause rules. */
    String field() default "";

    /** Comparison or unary predicate operator. Defaults to {@link ConditionOperator#AUTO}. */
    ConditionOperator operator() default ConditionOperator.AUTO;

    /** String, Enum wire value, or ISO-8601 temporal literal(s). */
    String[] values() default {};

    /** Explicit boolean literal(s). */
    boolean[] bool() default {};

    /** Explicit integer literal(s). */
    long[] number() default {};

    /** Explicit finite decimal literal(s). */
    double[] decimal() default {};

    /** Peer DTO property path used as the right-hand operand. */
    String valueField() default "";

    // --- Multi-clause form ---

    /** Individual clauses combined via {@link #match()}. */
    UiCondition[] conditions() default {};

    /** Logical combinator across {@link #conditions()}. */
    ConditionMatch match() default ConditionMatch.ALL;

    /** Negates the compiled clause or combined group using {@code {"!": [<expr>]}}. */
    boolean negate() default false;
}
