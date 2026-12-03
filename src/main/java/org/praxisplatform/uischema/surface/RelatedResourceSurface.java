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
        @JsonInclude(JsonInclude.Include.NON_NULL) String parentValueField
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
                null
        );
    }

    public RelatedResourceSurface {
        parentResourceKey = normalize(parentResourceKey);
        parentIdPathVariable = normalize(parentIdPathVariable);
        parentValueField = normalize(parentValueField);
        childResourceKey = normalize(childResourceKey);
        childResourcePath = normalizePath(childResourcePath);
        childParentField = normalize(childParentField);
        selectionKeyField = normalize(selectionKeyField);
        if (selectionKeyField == null) {
            selectionKeyField = "id";
        }
        childOperations = childOperations == null ? List.of() : List.copyOf(childOperations);
        boolean hasAnyRelatedMetadata = parentValueField != null
                || childResourceKey != null
                || childResourcePath != null
                || childParentField != null
                || selectable
                || !childOperations.isEmpty();
        boolean hasRequiredBinding = childResourceKey != null
                && childResourcePath != null
                && childParentField != null;
        if (hasAnyRelatedMetadata && !hasRequiredBinding) {
            throw new IllegalArgumentException(
                    "Related resource surfaces require childResourceKey, childResourcePath and childParentField."
            );
        }
    }

    public boolean present() {
        return childResourceKey != null || childResourcePath != null || childParentField != null || !childOperations.isEmpty();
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
