package org.praxisplatform.uischema.service.base;

import java.util.Set;

/**
 * Optional resolver that supplies inactive custom-field keys for a resource and tenant
 * so {@link ResourceMutationContext} carries them explicitly across mutation boundaries
 * without relying on {@code ThreadLocal} state.
 */
@FunctionalInterface
public interface CustomFieldInactiveKeyResolver {

    /**
     * Resolves inactive custom-field keys that must be preserved or treated as inactive
     * for the current mutation context.
     *
     * @param resourceKey canonical semantic key of the owning resource
     * @param tenantId active tenant identifier, or {@code null} when unscoped
     * @return immutable or readable set of inactive custom-field keys (may be empty or {@code null})
     */
    Set<String> resolveInactiveKeys(String resourceKey, String tenantId);
}
