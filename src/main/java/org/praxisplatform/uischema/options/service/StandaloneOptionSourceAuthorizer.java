package org.praxisplatform.uischema.options.service;

import org.praxisplatform.uischema.options.OptionSourceDescriptor;

/**
 * Explicit authorization hook required before {@link InProcessOptionSourceService} executes
 * standalone (controller-less and service-less) non-JPA option sources directly via
 * {@link OptionSourceQueryExecutor}.
 */
@FunctionalInterface
public interface StandaloneOptionSourceAuthorizer {

    /**
     * Authorizes the standalone option-source invocation or throws an exception to deny access.
     */
    void authorize(
            OptionSourceDescriptor descriptor,
            OptionSourceOperation operation,
            OptionSourceInvocationContext context
    );
}
