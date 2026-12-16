package org.praxisplatform.uischema.annotation;

/**
 * Boolean combination strategy across multiple {@link UiCondition} clauses inside a single {@link UiWhen}.
 *
 * @since 8.0.0
 */
public enum ConditionMatch {
    /** Logical conjunction ({@code and}). */
    ALL("and"),
    /** Logical disjunction ({@code or}). */
    ANY("or");

    private final String jsonLogicOperator;

    ConditionMatch(String jsonLogicOperator) {
        this.jsonLogicOperator = jsonLogicOperator;
    }

    /**
     * Canonical JSON Logic operator emitted when combining multiple clauses.
     *
     * @return {@code "and"} or {@code "or"}
     */
    public String jsonLogicOperator() {
        return jsonLogicOperator;
    }
}
