package org.praxisplatform.uischema.capability;

import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;

import java.util.Optional;

/** Resolve o suporte estrutural executavel associado a um resource path canonico. */
public interface ResourceStructuralCapabilityResolver {

    ResourceStructuralCapabilities resolve(String resourcePath);

    default Optional<AbstractResourceQueryController<?, ?, ?>> resolveController(String resourcePath) {
        return Optional.empty();
    }
}
