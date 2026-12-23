package org.praxisplatform.uischema.surface;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Public metadata for a surface that projects a child collection from a parent item.
 */
public record RelatedResourceSurface(
        String parentResourceKey,
        String parentIdPathVariable,
        String childResourceKey,
        String childResourcePath,
        String childParentField,
        boolean selectable,
        String selectionKeyField,
        List<RelatedResourceChildOperation> childOperations,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<RelatedFilterBinding> filterBindings
) {
    public RelatedResourceSurface(
            String parentResourceKey,
            String parentIdPathVariable,
            String childResourceKey,
            String childResourcePath,
            String childParentField,
            boolean selectable,
            String selectionKeyField,
            List<RelatedResourceChildOperation> childOperations
    ) {
        this(
                parentResourceKey,
                parentIdPathVariable,
                childResourceKey,
                childResourcePath,
                childParentField,
                selectable,
                selectionKeyField,
                childOperations,
                List.of()
        );
    }

    public RelatedResourceSurface {
        parentResourceKey = normalize(parentResourceKey);
        parentIdPathVariable = normalize(parentIdPathVariable);
        childResourceKey = normalize(childResourceKey);
        childResourcePath = normalizePath(childResourcePath);
        childParentField = normalize(childParentField);
        selectionKeyField = normalize(selectionKeyField);
        if (selectionKeyField == null) {
            selectionKeyField = "id";
        }
        childOperations = childOperations == null ? List.of() : List.copyOf(childOperations);
        filterBindings = filterBindings == null ? List.of() : List.copyOf(filterBindings);
        boolean hasAnyRelatedMetadata = childResourceKey != null
                || childResourcePath != null
                || childParentField != null
                || selectable
                || !childOperations.isEmpty()
                || !filterBindings.isEmpty();
        boolean hasRequiredBinding = childResourceKey != null
                && childResourcePath != null
                && (childParentField != null || !filterBindings.isEmpty());
        if (hasAnyRelatedMetadata && !hasRequiredBinding) {
            throw new IllegalArgumentException(
                    "Related resource surfaces require childResourceKey, childResourcePath and childParentField (or filterBindings)."
            );
        }
    }

    public boolean present() {
        return childResourceKey != null
                || childResourcePath != null
                || childParentField != null
                || !childOperations.isEmpty()
                || !filterBindings.isEmpty();
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String normalizePath(String value) {
        String normalized = normalize(value);
        if (normalized == null) {
            return null;
        }
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        return normalized.length() > 1 && normalized.endsWith("/")
                ? normalized.substring(0, normalized.length() - 1)
                : normalized;
    }
}
