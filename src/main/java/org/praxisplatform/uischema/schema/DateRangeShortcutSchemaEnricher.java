package org.praxisplatform.uischema.schema;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.DateRangePresetPlacement;
import org.praxisplatform.uischema.hash.SchemaCanonicalizer;
import org.praxisplatform.uischema.hash.SchemaHashUtil;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Enriquece a copia por requisicao de {@code /schemas/filtered} com atalhos de intervalo de
 * datas resolvidos pelos beans {@link DateRangeShortcutProvider}, devolvendo um fingerprint
 * deterministico para {@code ETag}, {@code X-Schema-Hash} e {@code Cache-Control: private}.
 *
 * @since 8.0.0
 */
public final class DateRangeShortcutSchemaEnricher {

    private static final Set<String> DATE_RANGE_CONTROL_TYPES = Set.of(
            FieldControlType.DATE_RANGE.getValue(),
            FieldControlType.DATE_TIME_RANGE.getValue(),
            FieldControlType.INLINE_DATE_RANGE.getValue(),
            FieldControlType.INLINE_PERIOD_RANGE.getValue(),
            FieldControlType.INLINE_YEAR_RANGE.getValue(),
            FieldControlType.INLINE_MONTH_RANGE.getValue()
    );

    private final List<DateRangeShortcutProvider> providers;
    private final Clock clock;
    private final ObjectMapper mapper;

    public DateRangeShortcutSchemaEnricher(
            List<DateRangeShortcutProvider> providers,
            Clock clock,
            ObjectMapper mapper
    ) {
        this.providers = providers == null ? List.of() : List.copyOf(providers);
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.mapper = mapper == null ? new ObjectMapper() : mapper;
    }

    /**
     * Projeta atalhos dinamicos em {@code schemaMap} (incluindo subobjetos aninhados como
     * {@code properties.filter.properties} em {@code /stats/*}) quando houver provedores aplicaveis.
     *
     * @return fingerprint SHA-256 canonico dos atalhos injetados, ou string vazia se nenhum foi injetado
     */
    public String enrich(
            Map<String, Object> schemaMap,
            String resourceKey,
            String tenant,
            Locale locale,
            String schemaType
    ) {
        if (providers.isEmpty() || schemaMap == null) {
            return "";
        }
        Object rawProperties = schemaMap.get("properties");
        if (!(rawProperties instanceof Map<?, ?> propertiesMap) || propertiesMap.isEmpty()) {
            return "";
        }

        LocalDate referenceDate = LocalDate.now(clock);
        Map<String, List<Object>> contributedByField = new TreeMap<>();
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());

        enrichPropertiesMap(
                propertiesMap,
                "",
                resourceKey,
                tenant,
                locale,
                schemaType,
                referenceDate,
                contributedByField,
                visited
        );

        if (contributedByField.isEmpty()) {
            return "";
        }
        return SchemaHashUtil.sha256Hex(
                new SchemaCanonicalizer().canonicalize(mapper.valueToTree(contributedByField))
        );
    }

    @SuppressWarnings("unchecked")
    private void enrichPropertiesMap(
            Map<?, ?> propertiesMap,
            String parentPath,
            String resourceKey,
            String tenant,
            Locale locale,
            String schemaType,
            LocalDate referenceDate,
            Map<String, List<Object>> contributedByField,
            Set<Object> visited
    ) {
        if (propertiesMap == null || propertiesMap.isEmpty() || !visited.add(propertiesMap)) {
            return;
        }

        List<String> fieldNames = propertiesMap.keySet().stream()
                .map(String::valueOf)
                .sorted()
                .toList();

        for (String fieldName : fieldNames) {
            Object rawProperty = propertiesMap.get(fieldName);
            if (!(rawProperty instanceof Map<?, ?> propertyMap) || !visited.add(propertyMap)) {
                continue;
            }
            String fieldPath = parentPath.isEmpty() ? fieldName : parentPath + "." + fieldName;

            Object rawXui = propertyMap.get("x-ui");
            if (rawXui instanceof Map<?, ?> xuiMap && isEligibleDateRangeField(xuiMap)) {
                List<StaticDateRangePreset> dynamicPresets = resolveDynamicPresets(
                        resourceKey, fieldName, tenant, locale, schemaType, referenceDate
                );
                if (!dynamicPresets.isEmpty()) {
                    Map<String, Object> mutableXui = new LinkedHashMap<>();
                    xuiMap.forEach((k, v) -> mutableXui.put(String.valueOf(k), v));
                    List<Object> mergedShortcuts = mergeShortcuts(
                            mutableXui.get(FieldConfigProperties.SHORTCUTS.getValue()),
                            dynamicPresets
                    );
                    mutableXui.put(FieldConfigProperties.SHORTCUTS.getValue(), mergedShortcuts);
                    putUpdatedXui(propertiesMap, propertyMap, fieldName, mutableXui);
                    contributedByField.put(fieldPath, mergedShortcuts);
                }
            }

            Object nestedProperties = propertyMap.get("properties");
            if (nestedProperties instanceof Map<?, ?> nestedMap) {
                enrichPropertiesMap(
                        nestedMap,
                        fieldPath,
                        resourceKey,
                        tenant,
                        locale,
                        schemaType,
                        referenceDate,
                        contributedByField,
                        visited
                );
            }

            Object rawItems = propertyMap.get("items");
            if (rawItems instanceof Map<?, ?> itemsMap
                    && visited.add(itemsMap)
                    && itemsMap.get("properties") instanceof Map<?, ?> itemNestedMap) {
                enrichPropertiesMap(
                        itemNestedMap,
                        fieldPath + "[]",
                        resourceKey,
                        tenant,
                        locale,
                        schemaType,
                        referenceDate,
                        contributedByField,
                        visited
                );
            }
        }
    }

    private List<StaticDateRangePreset> resolveDynamicPresets(
            String resourceKey,
            String fieldName,
            String tenant,
            Locale locale,
            String schemaType,
            LocalDate referenceDate
    ) {
        DateRangeShortcutContext context = new DateRangeShortcutContext(
                resourceKey,
                fieldName,
                tenant,
                locale,
                schemaType,
                referenceDate,
                clock
        );
        List<StaticDateRangePreset> dynamicPresets = new ArrayList<>();
        Set<String> seenDynamicIds = new LinkedHashSet<>();
        for (DateRangeShortcutProvider provider : providers) {
            List<StaticDateRangePreset> resolved = provider.resolveShortcuts(context);
            if (resolved == null || resolved.isEmpty()) {
                continue;
            }
            for (StaticDateRangePreset preset : resolved) {
                if (preset == null) {
                    throw new IllegalArgumentException(
                            "DateRangeShortcutProvider returned a null preset for field '" + fieldName + "'.");
                }
                if (!seenDynamicIds.add(preset.id())) {
                    throw new IllegalArgumentException(
                            "Duplicate dynamic date-range shortcut id '" + preset.id()
                                    + "' for field '" + fieldName + "'.");
                }
                dynamicPresets.add(preset);
            }
        }
        return dynamicPresets;
    }

    @SuppressWarnings("unchecked")
    private static void putUpdatedXui(
            Map<?, ?> parentProperties,
            Map<?, ?> propertyMap,
            String fieldName,
            Map<String, Object> mutableXui
    ) {
        try {
            ((Map<String, Object>) propertyMap).put("x-ui", mutableXui);
        } catch (UnsupportedOperationException ex) {
            Map<String, Object> mutableProperty = new LinkedHashMap<>();
            propertyMap.forEach((k, v) -> mutableProperty.put(String.valueOf(k), v));
            mutableProperty.put("x-ui", mutableXui);
            ((Map<String, Object>) parentProperties).put(fieldName, mutableProperty);
        }
    }

    private static boolean isEligibleDateRangeField(Map<?, ?> xuiMap) {
        if (xuiMap.containsKey(FieldConfigProperties.SHORTCUTS.getValue())) {
            return true;
        }
        Object rawControlType = xuiMap.get(FieldConfigProperties.CONTROL_TYPE.getValue());
        return rawControlType instanceof String controlType
                && DATE_RANGE_CONTROL_TYPES.contains(controlType.trim());
    }

    private static List<Object> mergeShortcuts(Object rawExisting, List<StaticDateRangePreset> dynamicPresets) {
        List<Object> base = new ArrayList<>();
        Map<String, Integer> staticIndexById = new LinkedHashMap<>();
        if (rawExisting instanceof List<?> existingList) {
            for (Object item : existingList) {
                if (item instanceof Map<?, ?> mapItem) {
                    Map<String, Object> copied = new LinkedHashMap<>();
                    mapItem.forEach((k, v) -> copied.put(String.valueOf(k), v));
                    Object id = copied.get("id");
                    if (id instanceof String strId && !strId.isBlank()) {
                        staticIndexById.put(strId.trim(), base.size());
                    }
                    base.add(copied);
                } else if (item != null) {
                    base.add(item);
                }
            }
        }

        List<StaticDateRangePreset> beforeBuiltIns = new ArrayList<>();
        List<StaticDateRangePreset> afterBuiltIns = new ArrayList<>();
        for (StaticDateRangePreset preset : dynamicPresets) {
            Integer existingIdx = staticIndexById.get(preset.id());
            if (existingIdx != null) {
                base.set(existingIdx, preset.toMap());
            } else if (preset.placement() == DateRangePresetPlacement.BEFORE_BUILT_INS) {
                beforeBuiltIns.add(preset);
            } else {
                afterBuiltIns.add(preset);
            }
        }

        Comparator<StaticDateRangePreset> byOrder = Comparator.comparing(
                StaticDateRangePreset::order,
                Comparator.nullsLast(Integer::compareTo)
        );
        beforeBuiltIns.sort(byOrder);
        afterBuiltIns.sort(byOrder);

        List<Object> merged = new ArrayList<>(beforeBuiltIns.size() + base.size() + afterBuiltIns.size());
        for (StaticDateRangePreset preset : beforeBuiltIns) {
            merged.add(preset.toMap());
        }
        merged.addAll(base);
        for (StaticDateRangePreset preset : afterBuiltIns) {
            merged.add(preset.toMap());
        }
        return merged;
    }
}
