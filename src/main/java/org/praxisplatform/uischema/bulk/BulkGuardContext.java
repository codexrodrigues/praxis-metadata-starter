package org.praxisplatform.uischema.bulk;

import com.fasterxml.jackson.annotation.JsonIgnoreType;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Trusted server-side context passed to {@link BulkAuthorizationGuard} during proposal admission,
 * cohort selection, and execution confirmation.
 *
 * <p>Instances are immutable and annotated with {@link JsonIgnoreType} so internal authorization
 * contexts never serialize into public HTTP responses.</p>
 */
@JsonIgnoreType
public record BulkGuardContext(
        String resourceKey,
        String operationId,
        BulkMode mode,
        String proposalId,
        Set<String> targetFields,
        int targetCount
) {
    public BulkGuardContext {
        BulkContractChecks.text(resourceKey, "resourceKey");
        BulkContractChecks.text(operationId, "operationId");
        Objects.requireNonNull(mode, "mode is required");
        resourceKey = resourceKey.trim();
        operationId = operationId.trim();
        proposalId = normalizeProposalId(proposalId);
        targetFields = normalizeTargetFields(targetFields);
        if (targetCount < 0) {
            throw new IllegalArgumentException("targetCount must be >= 0");
        }
    }

    private static String normalizeProposalId(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static Set<String> normalizeTargetFields(Set<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return Set.of();
        }
        Set<String> normalized = new LinkedHashSet<>(raw.size());
        for (String field : raw) {
            if (field != null) {
                String trimmed = field.trim();
                if (!trimmed.isEmpty()) {
                    normalized.add(trimmed);
                }
            }
        }
        return normalized.isEmpty() ? Set.of() : Collections.unmodifiableSet(normalized);
    }

    @Override
    public String toString() {
        return "BulkGuardContext[protected, mode=" + mode + ", targetCount=" + targetCount + "]";
    }
}
