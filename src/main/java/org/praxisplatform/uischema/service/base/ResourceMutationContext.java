package org.praxisplatform.uischema.service.base;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import org.praxisplatform.uischema.bulk.BulkMode;

/**
 * Server-owned origin of a native mutation admission; never supplied by an HTTP payload.
 *
 * <p>Carries optional {@code inactiveCustomFieldKeys} explicitly so hosts never rely on
 * {@code ThreadLocal} state across synchronous, asynchronous, or virtual-thread execution.</p>
 */
public record ResourceMutationContext(
        Kind kind,
        Stage stage,
        BulkMode bulkMode,
        boolean collection,
        Instant referenceInstant,
        Set<String> inactiveCustomFieldKeys
) {
    /** Native resource lifecycle. */
    public enum Kind { CREATE, UPDATE, DELETE }
    /** Direct request, proposal evaluation, or confirmation (including locked revalidation). */
    public enum Stage { DIRECT, EVALUATION, CONFIRMATION }

    /** Backward-compatible 5-arg constructor defaulting {@code inactiveCustomFieldKeys} to empty. */
    public ResourceMutationContext(
            Kind kind,
            Stage stage,
            BulkMode bulkMode,
            boolean collection,
            Instant referenceInstant
    ) {
        this(kind, stage, bulkMode, collection, referenceInstant, Set.of());
    }

    /** Rejects impossible combinations and normalizes inactive custom-field keys fail-closed. */
    public ResourceMutationContext {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(stage, "stage");
        if (bulkMode == null && stage != Stage.DIRECT
                || bulkMode != null && (stage == Stage.DIRECT || collection
                        || (bulkMode == BulkMode.BULK_CREATE ? kind != Kind.CREATE : kind != Kind.UPDATE))
                || bulkMode == BulkMode.DOMAIN_COMMAND || collection && kind != Kind.DELETE
                || stage != Stage.DIRECT && referenceInstant == null) {
            throw new IllegalArgumentException("Invalid native mutation context");
        }
        inactiveCustomFieldKeys = normalizeInactiveKeys(inactiveCustomFieldKeys);
    }

    /** @return direct create admission */
    public static ResourceMutationContext create() { return new ResourceMutationContext(Kind.CREATE, Stage.DIRECT, null, false, null, Set.of()); }
    /** @return direct update admission */
    public static ResourceMutationContext update() { return new ResourceMutationContext(Kind.UPDATE, Stage.DIRECT, null, false, null, Set.of()); }
    /** @return item delete admission */
    public static ResourceMutationContext delete() { return new ResourceMutationContext(Kind.DELETE, Stage.DIRECT, null, false, null, Set.of()); }
    /** @return collection admission with one captured instant, shared by every target */
    public static ResourceMutationContext deleteBatch() { return new ResourceMutationContext(Kind.DELETE, Stage.DIRECT, null, true, Instant.now(), Set.of()); }
    /** @param mode bulk create or field-update mode @return proposal context */
    public static ResourceMutationContext bulkEvaluation(BulkMode mode, Instant referenceInstant) {
        Objects.requireNonNull(mode);
        Kind kind = mode == BulkMode.BULK_CREATE ? Kind.CREATE : Kind.UPDATE;
        return new ResourceMutationContext(kind, Stage.EVALUATION, mode, false, referenceInstant, Set.of());
    }
    /** @param mode bulk create or field-update mode @return confirmation/revalidation context */
    public static ResourceMutationContext bulkConfirmation(BulkMode mode, Instant referenceInstant) {
        Objects.requireNonNull(mode);
        Kind kind = mode == BulkMode.BULK_CREATE ? Kind.CREATE : Kind.UPDATE;
        return new ResourceMutationContext(kind, Stage.CONFIRMATION, mode, false, referenceInstant, Set.of());
    }

    /**
     * Returns a copy of this context carrying the supplied inactive custom-field keys.
     *
     * @param keys inactive custom-field keys (may be {@code null} or empty)
     * @return context with normalized immutable inactive key set
     */
    public ResourceMutationContext withInactiveCustomFieldKeys(Set<String> keys) {
        Set<String> normalized = normalizeInactiveKeys(keys);
        if (normalized.equals(this.inactiveCustomFieldKeys)) {
            return this;
        }
        return new ResourceMutationContext(kind, stage, bulkMode, collection, referenceInstant, normalized);
    }

    /**
     * Resolves inactive custom-field keys via the supplied optional resolver and returns
     * a copy of this context carrying them explicitly.
     *
     * @param resolver optional resolver; when {@code null}, clears keys to empty
     * @param resourceKey canonical semantic resource key
     * @param tenantId active tenant identifier, or {@code null}
     * @return context carrying the resolved inactive keys
     */
    public ResourceMutationContext withInactiveCustomFieldKeys(
            CustomFieldInactiveKeyResolver resolver,
            String resourceKey,
            String tenantId
    ) {
        Set<String> resolved = resolver == null ? Set.of() : resolver.resolveInactiveKeys(resourceKey, tenantId);
        return withInactiveCustomFieldKeys(resolved);
    }

    /**
     * Reports whether the given custom-field key is marked inactive in this mutation context.
     *
     * @param key custom-field key to check
     * @return {@code true} when present in {@link #inactiveCustomFieldKeys()}
     */
    public boolean isCustomFieldKeyInactive(String key) {
        return key != null && !key.isBlank() && inactiveCustomFieldKeys.contains(key.trim());
    }

    /** Requires a field-update bulk context. */
    public void requireBulk() { if (bulkMode == null) throw new IllegalArgumentException("Bulk context required"); }

    private static Set<String> normalizeInactiveKeys(Set<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return Set.of();
        }
        Set<String> normalized = new LinkedHashSet<>(keys.size());
        for (String key : keys) {
            if (key == null || key.isBlank()) {
                throw new IllegalArgumentException("Inactive custom-field keys must not be null or blank.");
            }
            normalized.add(key.trim());
        }
        return Set.copyOf(normalized);
    }
}
