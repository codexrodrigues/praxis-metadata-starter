package org.praxisplatform.uischema.analytics;

import org.praxisplatform.uischema.annotation.AnalyticsDimensionBinding;
import org.praxisplatform.uischema.annotation.AnalyticsDrilldownLevel;
import org.praxisplatform.uischema.annotation.AnalyticsComparisonPeriodBinding;
import org.praxisplatform.uischema.annotation.AnalyticsGranularity;
import org.praxisplatform.uischema.annotation.AnalyticsMetricBinding;
import org.praxisplatform.uischema.annotation.AnalyticsOperation;
import org.praxisplatform.uischema.annotation.AnalyticsPolicyReference;
import org.praxisplatform.uischema.annotation.AnalyticsProjection;
import org.praxisplatform.uischema.annotation.AnalyticsPresentationFamily;
import org.praxisplatform.uischema.annotation.AnalyticsRecordOpen;
import org.praxisplatform.uischema.annotation.AnalyticsSort;
import org.praxisplatform.uischema.annotation.AnalyticsSurfaceTarget;
import org.praxisplatform.uischema.annotation.UiAnalytics;
import org.praxisplatform.uischema.stats.StatsMetric;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Traduz {@link UiAnalytics} para o payload canonico publicado em {@code x-ui.analytics}.
 */
public class UiAnalyticsAnnotationMapper {

    public Map<String, Object> toXUiAnalytics(UiAnalytics annotation, String operationPath) {
        List<Map<String, Object>> projections = new ArrayList<>();
        for (AnalyticsProjection projection : annotation.projections()) {
            projections.add(toProjection(projection, operationPath));
        }

        Map<String, Object> analytics = new LinkedHashMap<>();
        analytics.put("projections", projections);
        return analytics;
    }

    private Map<String, Object> toProjection(AnalyticsProjection projection, String operationPath) {
        validateDimensionFilterBinding(projection);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", projection.id());
        result.put("intent", projection.intent().wireValue());
        result.put("source", buildSource(projection, operationPath));
        result.put("bindings", buildBindings(projection));

        Map<String, Object> governance = buildGovernance(projection.policyRefs());
        if (!governance.isEmpty()) {
            result.put("governance", governance);
        }

        Map<String, Object> defaults = buildDefaults(
                projection,
                hasHistogramMetric(projection)
        );
        if (!defaults.isEmpty()) {
            result.put("defaults", defaults);
        }

        Map<String, Object> presentationHints = buildPresentationHints(
                projection.preferredFamilies(),
                projection.preferredChartType()
        );
        if (!presentationHints.isEmpty()) {
            result.put("presentationHints", presentationHints);
        }

        Map<String, Object> interactions = buildInteractions(projection);
        if (!interactions.isEmpty()) {
            result.put("interactions", interactions);
        }

        return result;
    }

    private Map<String, Object> buildGovernance(AnalyticsPolicyReference[] references) {
        if (references == null || references.length == 0) {
            return Map.of();
        }
        List<Map<String, Object>> policyRefs = new ArrayList<>();
        for (AnalyticsPolicyReference reference : references) {
            policyRefs.add(buildPolicyReference(reference));
        }
        Map<String, Object> governance = new LinkedHashMap<>();
        governance.put("policyRefs", policyRefs);
        return governance;
    }

    private Map<String, Object> buildPolicyReference(AnalyticsPolicyReference reference) {
        if (reference == null
                || reference.policyId().isBlank()
                || reference.policyVersion().isBlank()
                || reference.role().isBlank()
                || reference.resultField().isBlank()) {
            throw new IllegalArgumentException(
                    "Analytics policy references require policyId, policyVersion, role and resultField.");
        }
        boolean hasPolicyIdField = !reference.policyIdField().isBlank();
        boolean hasPolicyVersionField = !reference.policyVersionField().isBlank();
        if (hasPolicyIdField != hasPolicyVersionField) {
            throw new IllegalArgumentException(
                    "Analytics policy reference attestation requires both policyIdField and policyVersionField.");
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("policyId", reference.policyId().trim());
        result.put("policyVersion", reference.policyVersion().trim());
        result.put("role", reference.role().trim());
        result.put("resultField", reference.resultField().trim());
        if (hasPolicyIdField) {
            Map<String, Object> attestation = new LinkedHashMap<>();
            attestation.put("policyIdField", reference.policyIdField().trim());
            attestation.put("policyVersionField", reference.policyVersionField().trim());
            result.put("attestation", attestation);
        }
        return result;
    }

    private Map<String, Object> buildSource(AnalyticsProjection projection, String operationPath) {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("kind", "praxis.stats");
        source.put("resource", deriveSourceResource(projection.sourceResource(), operationPath));
        source.put("operation", projection.sourceOperation().wireValue());
        return source;
    }

    private String deriveSourceResource(String configuredSourceResource, String operationPath) {
        if (configuredSourceResource != null && !configuredSourceResource.isBlank()) {
            return configuredSourceResource.trim();
        }

        String normalizedPath = operationPath == null ? "" : operationPath.trim();
        for (String suffix : List.of(
                "/stats/group-by",
                "/stats/timeseries",
                "/stats/distribution",
                "/stats/comparison",
                "/stats/inference",
                "/stats/anomalies",
                "/stats/simulation",
                "/stats/counterfactual",
                "/stats/hierarchy",
                "/stats/flow"
        )) {
            if (normalizedPath.endsWith(suffix)) {
                return normalizedPath.substring(0, normalizedPath.length() - suffix.length());
            }
        }
        return normalizedPath;
    }

    private Map<String, Object> buildBindings(AnalyticsProjection projection) {
        Map<String, Object> bindings = new LinkedHashMap<>();
        Map<String, Object> primaryDimension = buildDimension(projection.primaryDimension());
        if (!primaryDimension.isEmpty()) {
            bindings.put("primaryDimension", primaryDimension);
        }
        Map<String, Object> secondaryDimension = buildDimension(projection.secondaryDimension());
        if (!secondaryDimension.isEmpty()) {
            bindings.put("secondaryDimension", secondaryDimension);
        }
        List<Map<String, Object>> dimensions = buildDimensions(projection.dimensions());
        if (!dimensions.isEmpty()) {
            bindings.put("dimensions", dimensions);
        }
        bindings.put("primaryMetrics", buildMetrics(projection.primaryMetrics(), projection.sourceOperation()));

        List<Map<String, Object>> secondaryMetrics = buildMetrics(projection.secondaryMetrics(), projection.sourceOperation());
        if (!secondaryMetrics.isEmpty()) {
            bindings.put("secondaryMetrics", secondaryMetrics);
        }
        if (projection.sourceOperation() == AnalyticsOperation.COMPARISON) {
            bindings.put("comparisonPeriod", buildComparisonPeriod(projection.comparisonPeriod()));
        }
        return bindings;
    }

    private List<Map<String, Object>> buildDimensions(AnalyticsDimensionBinding[] bindings) {
        if (bindings == null || bindings.length == 0) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (AnalyticsDimensionBinding binding : bindings) {
            Map<String, Object> built = buildDimension(binding);
            if (!built.isEmpty()) {
                result.add(built);
            }
        }
        return result;
    }

    private Map<String, Object> buildComparisonPeriod(AnalyticsComparisonPeriodBinding binding) {
        if (binding == null || binding.field().isBlank() || binding.timezone().isBlank()) {
            throw new IllegalArgumentException("Comparison analytics projections require comparisonPeriod.field and comparisonPeriod.timezone.");
        }
        Map<String, Object> period = new LinkedHashMap<>();
        period.put("field", binding.field());
        period.put("timezone", binding.timezone());
        period.put("preset", binding.preset().name());
        period.put("mode", binding.mode().name());
        return period;
    }

    private Map<String, Object> buildDimension(AnalyticsDimensionBinding binding) {
        Map<String, Object> dimension = new LinkedHashMap<>();
        if (binding == null || binding.field().isBlank()) {
            return dimension;
        }
        dimension.put("field", binding.field());
        if (!binding.extraction().isBlank()) {
            dimension.put("extraction", binding.extraction().trim());
        }
        if (!binding.alias().isBlank()) {
            dimension.put("alias", binding.alias().trim());
        }
        if (!binding.role().isBlank()) {
            dimension.put("role", binding.role());
        }
        if (!binding.label().isBlank()) {
            dimension.put("label", binding.label());
        }
        if (!binding.keyFilterField().isBlank()) {
            dimension.put("keyFilterField", binding.keyFilterField().trim());
        }
        return dimension;
    }

    private void validateDimensionFilterBinding(AnalyticsProjection projection) {
        AnalyticsDimensionBinding primary = projection.primaryDimension();
        AnalyticsDimensionBinding secondary = projection.secondaryDimension();
        AnalyticsDimensionBinding[] multiDimensions = projection.dimensions();
        validateSingleDimensionFilterBinding(primary, "primaryDimension");
        validateSingleDimensionFilterBinding(secondary, "secondaryDimension");
        if (multiDimensions != null) {
            for (AnalyticsDimensionBinding item : multiDimensions) {
                validateSingleDimensionFilterBinding(item, "dimensions[]");
            }
        }
        if (!projection.crossFilter()) {
            return;
        }
        boolean hasMultiDimensions = multiDimensions != null && multiDimensions.length > 0;
        if (hasMultiDimensions) {
            for (AnalyticsDimensionBinding item : multiDimensions) {
                if (item == null || item.field().isBlank() || item.keyFilterField().isBlank()) {
                    throw new IllegalArgumentException(
                            "Analytics projections with crossFilter=true require field and keyFilterField on every declared dimension."
                    );
                }
            }
            return;
        }
        if (primary == null
                || primary.field().isBlank()
                || primary.keyFilterField().isBlank()) {
            throw new IllegalArgumentException(
                    "Analytics projections with crossFilter=true require primaryDimension.field and primaryDimension.keyFilterField.");
        }
        if (secondary != null && !secondary.field().isBlank() && secondary.keyFilterField().isBlank()) {
            throw new IllegalArgumentException(
                    "Analytics projections with crossFilter=true and secondaryDimension require secondaryDimension.keyFilterField.");
        }
    }

    private void validateSingleDimensionFilterBinding(AnalyticsDimensionBinding dimension, String location) {
        if (dimension != null
                && !dimension.keyFilterField().isEmpty()
                && dimension.keyFilterField().isBlank()) {
            throw new IllegalArgumentException(
                    "Analytics " + location + ".keyFilterField must name a public request field when declared.");
        }
    }

    private List<Map<String, Object>> buildMetrics(
            AnalyticsMetricBinding[] metrics,
            AnalyticsOperation sourceOperation
    ) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (metrics == null) {
            return result;
        }

        for (AnalyticsMetricBinding metric : metrics) {
            Map<String, Object> next = new LinkedHashMap<>();
            next.put("field", metric.field());
            if (!metric.aggregation().isBlank()) {
                String rawAggregation = metric.aggregation().trim();
                if ("histogram".equalsIgnoreCase(rawAggregation)) {
                    if (sourceOperation != AnalyticsOperation.DISTRIBUTION) {
                        throw new IllegalArgumentException(
                                "Aggregation 'histogram' is only supported for DISTRIBUTION analytics projections.");
                    }
                    next.put("aggregation", "histogram");
                } else {
                    next.put("aggregation", StatsMetric.fromWireOrName(rawAggregation).wireValue());
                }
            }
            if (!metric.label().isBlank()) {
                next.put("label", metric.label());
            }
            if (!metric.alias().isBlank()) {
                next.put("alias", metric.alias().trim());
            }
            result.add(next);
        }
        return result;
    }

    private boolean hasHistogramMetric(AnalyticsProjection projection) {
        return containsHistogramMetric(projection.primaryMetrics())
                || containsHistogramMetric(projection.secondaryMetrics());
    }

    private boolean containsHistogramMetric(AnalyticsMetricBinding[] metrics) {
        if (metrics == null) {
            return false;
        }
        for (AnalyticsMetricBinding metric : metrics) {
            if (metric != null && "histogram".equalsIgnoreCase(metric.aggregation().trim())) {
                return true;
            }
        }
        return false;
    }

    private Map<String, Object> buildDefaults(
            AnalyticsProjection projection,
            boolean hasHistogramMetric
    ) {
        AnalyticsSort[] defaultSort = projection.defaultSort();
        int defaultLimit = projection.defaultLimit();
        AnalyticsGranularity defaultGranularity = projection.defaultGranularity();
        String defaultTimezone = projection.defaultTimezone();
        String defaultPeriodPreset = projection.defaultPeriodPreset();
        boolean defaultFillGaps = projection.defaultFillGaps();
        Map<String, Object> defaults = new LinkedHashMap<>();
        if (defaultSort != null && defaultSort.length > 0) {
            List<Map<String, Object>> sort = new ArrayList<>();
            for (AnalyticsSort item : defaultSort) {
                Map<String, Object> next = new LinkedHashMap<>();
                next.put("field", item.field());
                next.put("direction", item.direction().wireValue());
                sort.add(next);
            }
            defaults.put("sort", sort);
        }
        if (defaultLimit > 0) {
            defaults.put("limit", defaultLimit);
        }
        if (projection.sourceOperation() == AnalyticsOperation.DISTRIBUTION && hasHistogramMetric) {
            defaults.put("distributionMode", "histogram");
        }
        if (projection.defaultBucketSize() > 0d) {
            defaults.put("bucketSize", projection.defaultBucketSize());
        }
        if (projection.defaultBucketCount() > 0) {
            defaults.put("bucketCount", projection.defaultBucketCount());
        }
        if (defaultGranularity != null && !defaultGranularity.wireValue().isBlank()) {
            defaults.put("granularity", defaultGranularity.wireValue());
        }
        if (defaultTimezone != null && !defaultTimezone.isBlank()) {
            defaults.put("timezone", defaultTimezone.trim());
        }
        if (defaultPeriodPreset != null && !defaultPeriodPreset.isBlank()) {
            defaults.put("periodPreset", defaultPeriodPreset.trim());
        }
        if (defaultFillGaps) {
            defaults.put("fillGaps", true);
        }
        return defaults;
    }

    private Map<String, Object> buildPresentationHints(
            AnalyticsPresentationFamily[] preferredFamilies,
            String preferredChartType
    ) {
        Map<String, Object> presentationHints = new LinkedHashMap<>();
        if (preferredFamilies != null && preferredFamilies.length > 0) {
            List<String> families = new ArrayList<>();
            for (AnalyticsPresentationFamily family : preferredFamilies) {
                families.add(family.wireValue());
            }
            presentationHints.put("preferredFamilies", families);
        }
        if (preferredChartType != null && !preferredChartType.isBlank()) {
            presentationHints.put("preferredChartType", preferredChartType.trim());
        }
        return presentationHints;
    }

    private Map<String, Object> buildInteractions(AnalyticsProjection projection) {
        Map<String, Object> interactions = new LinkedHashMap<>();
        List<Map<String, Object>> drilldownLevels = buildDrilldownLevels(projection.drilldownLevels());
        if (projection.drillDown() || !drilldownLevels.isEmpty()) {
            interactions.put("drillDown", true);
        }
        if (!drilldownLevels.isEmpty()) {
            interactions.put("drilldownLevels", drilldownLevels);
        }
        if (projection.pointSelection()) {
            interactions.put("pointSelection", true);
        }
        if (projection.crossFilter()) {
            interactions.put("crossFilter", true);
        }
        Map<String, Object> recordOpen = buildRecordOpen(projection.recordOpen());
        if (!recordOpen.isEmpty()) {
            interactions.put("recordOpen", recordOpen);
        }
        return interactions;
    }

    private List<Map<String, Object>> buildDrilldownLevels(AnalyticsDrilldownLevel[] levels) {
        if (levels == null || levels.length == 0) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>(levels.length);
        for (AnalyticsDrilldownLevel level : levels) {
            if (level == null || level.field().isBlank()) {
                throw new IllegalArgumentException(
                        "Analytics drilldownLevels require a non-blank field on every declared level.");
            }
            if (!level.keyFilterField().isEmpty() && level.keyFilterField().isBlank()) {
                throw new IllegalArgumentException(
                        "Analytics drilldownLevels[].keyFilterField must name a public request field when declared.");
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("field", level.field().trim());
            if (!level.keyFilterField().isBlank()) {
                item.put("keyFilterField", level.keyFilterField().trim());
            }
            if (!level.label().isBlank()) {
                item.put("label", level.label().trim());
            }
            if (level.operation() != null) {
                item.put("operation", level.operation().wireValue());
            }
            if (!level.chartKind().isBlank()) {
                item.put("chartKind", level.chartKind().trim());
            }
            result.add(item);
        }
        return result;
    }

    private Map<String, Object> buildRecordOpen(AnalyticsRecordOpen recordOpen) {
        if (recordOpen == null) {
            return Map.of();
        }
        AnalyticsSurfaceTarget target = recordOpen.target();
        String sourceIdentityField = recordOpen.sourceIdentityField().trim();
        String resourceKey = target == null ? "" : target.resourceKey().trim();
        String surfaceId = target == null ? "" : target.surfaceId().trim();
        boolean declared = !sourceIdentityField.isEmpty() || !resourceKey.isEmpty() || !surfaceId.isEmpty();
        if (!declared) {
            return Map.of();
        }
        if (sourceIdentityField.isEmpty() || resourceKey.isEmpty() || surfaceId.isEmpty()) {
            throw new IllegalArgumentException(
                    "Analytics recordOpen requires sourceIdentityField, target.resourceKey and target.surfaceId.");
        }

        Map<String, Object> targetReference = new LinkedHashMap<>();
        targetReference.put("resourceKey", resourceKey);
        targetReference.put("surfaceId", surfaceId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sourceIdentityField", sourceIdentityField);
        result.put("target", targetReference);
        return result;
    }
}
