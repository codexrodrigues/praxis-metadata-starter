package org.praxisplatform.uischema.bulk;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a real MVC handler with its structural role in a bulk resource composition. */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface BulkResourceOperation {
    Role value();

    enum Role {
        PROPOSAL("GET"),
        PROPOSAL_RESULTS("GET"),
        EXECUTION("GET"),
        EXECUTION_RESULTS("GET"),
        CANCEL("POST"),
        /** Unit update source, never a bodyless lifecycle or protocol role. */
        UPDATE_SOURCE("PUT"),
        /** Typed protocol handlers inherited from AbstractBulkGovernedResourceController or opt-in create controllers. */
        UNIFORM_EVALUATION("POST"), UNIFORM_CONFIRMATION("POST"),
        ITEM_EVALUATION("POST"), ITEM_CONFIRMATION("POST"),
        CREATE_EVALUATION("POST"), CREATE_CONFIRMATION("POST");

        private final String httpMethod;

        Role(String httpMethod) {
            this.httpMethod = httpMethod;
        }

        public String httpMethod() {
            return httpMethod;
        }
    }
}
