package org.praxisplatform.uischema.options;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Presentation contract for entity lookup references.
 *
 * <p>The backend publishes semantic intent, not CSS decisions. Runtimes can then
 * materialize the same lookup as a form field, inline filter, table-cell editor
 * or rich review card without each host inventing local display conventions.</p>
 */
public record LookupDisplayDescriptor(
        String preset,
        String usage,
        String density,
        String selectedLayout,
        String resultLayout,
        String primaryPropertyPath,
        List<LookupDisplayFieldDescriptor> fields,
        List<String> secondaryPropertyPaths,
        List<String> badgePropertyPaths,
        String avatarPropertyPath,
        Boolean showAvatar,
        Boolean showCode,
        Boolean showDescription,
        Boolean showStatus,
        Boolean showBadges,
        Boolean showResultCount,
        Map<String, String> statusLabelMap,
        Map<String, String> statusToneMap,
        Integer maxVisibleBadges
) {

    public LookupDisplayDescriptor(
            String preset,
            String usage,
            String density,
            String selectedLayout,
            String resultLayout,
            String primaryPropertyPath,
            List<LookupDisplayFieldDescriptor> fields,
            List<String> secondaryPropertyPaths,
            List<String> badgePropertyPaths,
            String avatarPropertyPath,
            Boolean showAvatar,
            Boolean showCode,
            Boolean showDescription,
            Boolean showStatus,
            Boolean showBadges,
            Boolean showResultCount,
            Integer maxVisibleBadges
    ) {
        this(
                preset,
                usage,
                density,
                selectedLayout,
                resultLayout,
                primaryPropertyPath,
                fields,
                secondaryPropertyPaths,
                badgePropertyPaths,
                avatarPropertyPath,
                showAvatar,
                showCode,
                showDescription,
                showStatus,
                showBadges,
                showResultCount,
                null,
                null,
                maxVisibleBadges
        );
    }

    public LookupDisplayDescriptor(
            String preset,
            String usage,
            String density,
            String selectedLayout,
            String resultLayout,
            String primaryPropertyPath,
            List<LookupDisplayFieldDescriptor> fields,
            List<String> secondaryPropertyPaths,
            List<String> badgePropertyPaths,
            String avatarPropertyPath,
            Boolean showAvatar,
            Boolean showCode,
            Boolean showDescription,
            Boolean showStatus,
            Boolean showBadges,
            Boolean showResultCount,
            Map<String, String> statusLabelMap,
            Integer maxVisibleBadges
    ) {
        this(
                preset,
                usage,
                density,
                selectedLayout,
                resultLayout,
                primaryPropertyPath,
                fields,
                secondaryPropertyPaths,
                badgePropertyPaths,
                avatarPropertyPath,
                showAvatar,
                showCode,
                showDescription,
                showStatus,
                showBadges,
                showResultCount,
                statusLabelMap,
                null,
                maxVisibleBadges
        );
    }

    public LookupDisplayDescriptor {
        preset = normalize(preset);
        usage = normalize(usage);
        density = normalize(density);
        selectedLayout = normalize(selectedLayout);
        resultLayout = normalize(resultLayout);
        primaryPropertyPath = normalize(primaryPropertyPath);
        fields = normalizeFields(fields);
        secondaryPropertyPaths = normalizeList(secondaryPropertyPaths);
        badgePropertyPaths = normalizeList(badgePropertyPaths);
        avatarPropertyPath = normalize(avatarPropertyPath);
        statusLabelMap = normalizeMap(statusLabelMap);
        statusToneMap = normalizeMap(statusToneMap);
    }

    /**
     * Resolves a list of {@link LookupDisplayFieldDescriptor}s by introspecting {@code @UISchema}
     * on the given {@code dtoClass} for each property name in {@code propertyPaths}.
     */
    public static List<LookupDisplayFieldDescriptor> fieldsFromDto(
            Class<?> dtoClass, java.util.Collection<String> propertyPaths) {
        if (propertyPaths == null || propertyPaths.isEmpty()) {
            return List.of();
        }
        return propertyPaths.stream()
                .map(path -> LookupDisplayFieldDescriptor.fromDtoField(dtoClass, path))
                .toList();
    }

    /**
     * Resolves a list of {@link LookupDisplayFieldDescriptor}s by introspecting {@code @UISchema}
     * on {@code dtoClass} for each DTO field key in {@code dtoToEntityPropertyPaths}, binding
     * {@code key} to the DTO field name and {@code propertyPath} to the mapped JPA entity path.
     */
    public static List<LookupDisplayFieldDescriptor> fieldsFromDto(
            Class<?> dtoClass, Map<String, String> dtoToEntityPropertyPaths) {
        if (dtoToEntityPropertyPaths == null || dtoToEntityPropertyPaths.isEmpty()) {
            return List.of();
        }
        return dtoToEntityPropertyPaths.entrySet().stream()
                .map(entry -> LookupDisplayFieldDescriptor.fromDtoField(dtoClass, entry.getKey(), entry.getValue()))
                .toList();
    }

    /**
     * Builds a standard directory {@link LookupDisplayDescriptor} whose display fields are
     * automatically curated from {@code @UISchema(label, icon)} on {@code dtoClass}.
     */
    public static LookupDisplayDescriptor directoryFromDto(
            Class<?> dtoClass,
            String primaryPropertyPath,
            List<String> descriptionPropertyPaths,
            boolean showStatus,
            Map<String, String> statusLabelMap) {
        return directoryFromDto(
                dtoClass,
                primaryPropertyPath,
                descriptionPropertyPaths,
                showStatus,
                statusLabelMap,
                Map.of());
    }

    /**
     * Builds a standard directory {@link LookupDisplayDescriptor} whose display fields are
     * automatically curated from {@code @UISchema(label, icon)} on {@code dtoClass},
     * including explicit visual tones per status.
     */
    public static LookupDisplayDescriptor directoryFromDto(
            Class<?> dtoClass,
            String primaryPropertyPath,
            List<String> descriptionPropertyPaths,
            boolean showStatus,
            Map<String, String> statusLabelMap,
            Map<String, String> statusToneMap) {
        List<LookupDisplayFieldDescriptor> displayFields =
                fieldsFromDto(dtoClass, descriptionPropertyPaths);
        return new LookupDisplayDescriptor(
                "directory",
                "form",
                "comfortable",
                "inline",
                "list",
                primaryPropertyPath,
                displayFields,
                descriptionPropertyPaths,
                List.of(),
                null,
                false,
                true,
                true,
                showStatus,
                false,
                true,
                statusLabelMap,
                statusToneMap,
                0);
    }

    public boolean isEmpty() {
        return preset == null
                && usage == null
                && density == null
                && selectedLayout == null
                && resultLayout == null
                && primaryPropertyPath == null
                && fields.isEmpty()
                && secondaryPropertyPaths.isEmpty()
                && badgePropertyPaths.isEmpty()
                && avatarPropertyPath == null
                && showAvatar == null
                && showCode == null
                && showDescription == null
                && showStatus == null
                && showBadges == null
                && showResultCount == null
                && statusLabelMap.isEmpty()
                && statusToneMap.isEmpty()
                && maxVisibleBadges == null;
    }

    public Map<String, Object> toMetadataMap() {
        Map<String, Object> metadata = new LinkedHashMap<>();
        putIfNotNull(metadata, "preset", preset);
        putIfNotNull(metadata, "usage", usage);
        putIfNotNull(metadata, "density", density);
        putIfNotNull(metadata, "selectedLayout", selectedLayout);
        putIfNotNull(metadata, "resultLayout", resultLayout);
        putIfNotNull(metadata, "primaryPropertyPath", primaryPropertyPath);
        if (!fields.isEmpty()) {
            metadata.put("fields", fields.stream()
                    .map(LookupDisplayFieldDescriptor::toMetadataMap)
                    .toList());
        }
        if (!secondaryPropertyPaths.isEmpty()) {
            metadata.put("secondaryPropertyPaths", secondaryPropertyPaths);
        }
        if (!badgePropertyPaths.isEmpty()) {
            metadata.put("badgePropertyPaths", badgePropertyPaths);
        }
        putIfNotNull(metadata, "avatarPropertyPath", avatarPropertyPath);
        putIfNotNull(metadata, "showAvatar", showAvatar);
        putIfNotNull(metadata, "showCode", showCode);
        putIfNotNull(metadata, "showDescription", showDescription);
        putIfNotNull(metadata, "showStatus", showStatus);
        putIfNotNull(metadata, "showBadges", showBadges);
        putIfNotNull(metadata, "showResultCount", showResultCount);
        if (!statusLabelMap.isEmpty()) {
            metadata.put("statusLabelMap", statusLabelMap);
        }
        if (!statusToneMap.isEmpty()) {
            metadata.put("statusToneMap", statusToneMap);
        }
        putIfNotNull(metadata, "maxVisibleBadges", maxVisibleBadges);
        return metadata;
    }

    private static void putIfNotNull(Map<String, Object> metadata, String key, Object value) {
        if (value != null) {
            metadata.put(key, value);
        }
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static List<String> normalizeList(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return values.stream()
                .map(LookupDisplayDescriptor::normalize)
                .filter(value -> value != null)
                .distinct()
                .toList();
    }

    private static List<LookupDisplayFieldDescriptor> normalizeFields(List<LookupDisplayFieldDescriptor> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return values.stream()
                .filter(value -> value != null && !value.isEmpty())
                .toList();
    }

    private static Map<String, String> normalizeMap(Map<String, String> values) {
        if (values == null || values.isEmpty()) {
            return Map.of();
        }
        Map<String, String> normalized = new LinkedHashMap<>();
        values.forEach((key, value) -> {
            String normalizedKey = normalize(key);
            String normalizedValue = normalize(value);
            if (normalizedKey != null && normalizedValue != null) {
                normalized.put(normalizedKey, normalizedValue);
            }
        });
        return Map.copyOf(normalized);
    }
}
