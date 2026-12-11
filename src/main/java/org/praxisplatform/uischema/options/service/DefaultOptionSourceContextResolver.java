package org.praxisplatform.uischema.options.service;

import org.praxisplatform.uischema.options.OptionSourceDescriptor;

import java.util.Map;

/**
 * Default context resolver forwarding any active {@link OptionSourceExecutionScope} or explicit
 * {@link OptionSourceInvocationContext} without requiring {@code RequestContextHolder}.
 */
public class DefaultOptionSourceContextResolver implements OptionSourceContextResolver {

    @Override
    public OptionSourceExecutionContext resolve(
            OptionSourceDescriptor descriptor,
            OptionSourceOperation operation
    ) {
        return resolve(descriptor, operation, OptionSourceExecutionScope.current().orElse(null));
    }

    @Override
    public OptionSourceExecutionContext resolve(
            OptionSourceDescriptor descriptor,
            OptionSourceOperation operation,
            OptionSourceInvocationContext invocationContext
    ) {
        OptionSourceInvocationContext effective = invocationContext != null && !invocationContext.isEmpty()
                ? invocationContext
                : OptionSourceExecutionScope.current().orElse(null);
        Map<String, Object> attributes = effective == null ? Map.of() : effective.toExecutionAttributes();
        return new OptionSourceExecutionContext(
                descriptor.key(),
                descriptor.type(),
                descriptor.resourcePath(),
                operation,
                attributes
        );
    }
}
