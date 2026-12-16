package org.praxisplatform.uischema.annotation;

/**
 * Target UI behavior governed by a {@link UiWhen} conditional rule.
 *
 * @since 8.0.0
 */
public enum UiConditionEffect {
    /** Emits {@code x-ui.conditionalDisplay}. */
    DISPLAY("conditionalDisplay"),
    /** Emits {@code x-ui.conditionalRequired} (matching {@code @UISchema(conditionalRequired)} root emission). */
    REQUIRED("conditionalRequired"),
    /** Emits {@code x-ui.conditionalReadOnly}. */
    READ_ONLY("conditionalReadOnly");

    private final String wireKey;

    UiConditionEffect(String wireKey) {
        this.wireKey = wireKey;
    }

    /**
     * Canonical {@code x-ui} property key published for this effect.
     *
     * @return wire key inside {@code x-ui}
     */
    public String wireKey() {
        return wireKey;
    }
}
