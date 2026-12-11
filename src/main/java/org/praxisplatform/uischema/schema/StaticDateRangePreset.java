package org.praxisplatform.uischema.schema;

import org.praxisplatform.uischema.annotation.PresentationTone;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Representacao imutavel e serializavel de um periodo de negocio resolvido em tempo de
 * requisicao pelo servidor ({@code staticDateRangePreset} em {@code x-ui.shortcuts}).
 *
 * @since 8.0.0
 */
public record StaticDateRangePreset(
        String id,
        String label,
        LocalDate startDate,
        LocalDate endDate,
        String timeZone,
        String icon,
        String description,
        PresentationTone tone,
        LocalDate effectiveFrom,
        LocalDate effectiveTo
) {

    public StaticDateRangePreset {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("StaticDateRangePreset.id must not be blank.");
        }
        if (label == null || label.isBlank()) {
            throw new IllegalArgumentException("StaticDateRangePreset.label must not be blank.");
        }
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("StaticDateRangePreset requires non-null startDate and endDate.");
        }
        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException(
                    "StaticDateRangePreset.startDate (" + startDate + ") cannot be after endDate (" + endDate + ").");
        }
        if (effectiveFrom != null && effectiveTo != null && effectiveFrom.isAfter(effectiveTo)) {
            throw new IllegalArgumentException(
                    "StaticDateRangePreset.effectiveFrom (" + effectiveFrom
                            + ") cannot be after effectiveTo (" + effectiveTo + ").");
        }
        id = id.trim();
        label = label.trim();
        timeZone = trimToNull(timeZone);
        if (timeZone != null) {
            ZoneId.of(timeZone);
        }
        icon = trimToNull(icon);
        description = trimToNull(description);
        tone = tone == null ? PresentationTone.UNSPECIFIED : tone;
    }

    /**
     * Construtor conveniente com apenas os quatro atributos obrigatorios do contrato.
     */
    public StaticDateRangePreset(String id, String label, LocalDate startDate, LocalDate endDate) {
        this(id, label, startDate, endDate, null, null, null, PresentationTone.UNSPECIFIED, null, null);
    }

    /**
     * Serializa o preset no formato canônico {@code staticDateRangePreset} de {@code x-ui.shortcuts}.
     *
     * @return mapa ordenado aderente a {@code x-ui-field.schema.json}
     */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("label", label);
        map.put("startDate", startDate.toString());
        map.put("endDate", endDate.toString());
        if (timeZone != null) {
            map.put("timeZone", timeZone);
        }
        if (icon != null) {
            map.put("icon", icon);
        }
        if (description != null) {
            map.put("description", description);
        }
        if (tone.isExplicit()) {
            map.put("tone", tone.wireValue());
        }
        if (effectiveFrom != null) {
            map.put("effectiveFrom", effectiveFrom.toString());
        }
        if (effectiveTo != null) {
            map.put("effectiveTo", effectiveTo.toString());
        }
        return map;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
