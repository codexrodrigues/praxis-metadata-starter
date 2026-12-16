package org.praxisplatform.uischema.annotation;

/**
 * Compile-time typed predicate operators compiled to canonical Praxis JSON Logic.
 *
 * @since 8.0.0
 */
public enum ConditionOperator {
    /**
     * Infers {@link #EQUALS} when 1 literal or {@code valueField} is present,
     * or {@link #IN} when 2+ literals are present.
     */
    AUTO,
    EQUALS,
    NOT_EQUALS,
    IN,
    NOT_IN,
    TRUTHY,
    FALSY,
    IS_NULL,
    IS_NOT_NULL,
    IS_BLANK,
    IS_NOT_BLANK,
    GREATER_THAN,
    GREATER_THAN_OR_EQUALS,
    LESS_THAN,
    LESS_THAN_OR_EQUALS,
    CONTAINS,
    NOT_CONTAINS,
    STARTS_WITH,
    ENDS_WITH
}
