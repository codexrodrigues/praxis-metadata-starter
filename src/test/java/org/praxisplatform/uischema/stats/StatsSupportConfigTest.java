package org.praxisplatform.uischema.stats;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatsSupportConfigTest {

    @Test
    void defaultsAndNullNormalizationPreserveHistoricPlatformDefaults() {
        StatsSupportConfig defaults = StatsSupportConfig.defaults();
        StatsSupportConfig fromNulls = new StatsSupportConfig(null, null, null, null, null, null, null, null);

        assertEquals(defaults, fromNulls);
        assertEquals(StatsSupportMode.AUTO, defaults.groupBy());
        assertEquals(StatsSupportMode.AUTO, defaults.timeSeries());
        assertEquals(StatsSupportMode.AUTO, defaults.distribution());
        assertEquals(StatsSupportMode.AUTO, defaults.comparison());
        assertEquals(StatsSupportMode.DISABLED, defaults.inference());
        assertEquals(StatsSupportMode.DISABLED, defaults.anomaly());
        assertEquals(StatsSupportMode.DISABLED, defaults.simulation());
        assertEquals(StatsSupportMode.DISABLED, defaults.counterfactual());
    }

    @Test
    void builderAndDisabledFactoriesProduceExpectedConfigurations() {
        StatsSupportConfig disabled = StatsSupportConfig.disabled();
        assertEquals(StatsSupportMode.DISABLED, disabled.groupBy());
        assertEquals(StatsSupportMode.DISABLED, disabled.timeSeries());
        assertEquals(StatsSupportMode.DISABLED, disabled.distribution());
        assertEquals(StatsSupportMode.DISABLED, disabled.comparison());
        assertEquals(StatsSupportMode.DISABLED, disabled.inference());
        assertEquals(StatsSupportMode.DISABLED, disabled.anomaly());
        assertEquals(StatsSupportMode.DISABLED, disabled.simulation());
        assertEquals(StatsSupportMode.DISABLED, disabled.counterfactual());

        StatsSupportConfig modified = StatsSupportConfig.builder()
                .inference(StatsSupportMode.AUTO)
                .simulation(StatsSupportMode.AUTO)
                .counterfactual(StatsSupportMode.AUTO)
                .build()
                .toBuilder()
                .anomaly(StatsSupportMode.AUTO)
                .distribution(StatsSupportMode.DISABLED)
                .build();

        assertEquals(StatsSupportMode.AUTO, modified.groupBy());
        assertEquals(StatsSupportMode.DISABLED, modified.distribution());
        assertEquals(StatsSupportMode.AUTO, modified.inference());
        assertEquals(StatsSupportMode.AUTO, modified.anomaly());
        assertEquals(StatsSupportMode.AUTO, modified.simulation());
        assertEquals(StatsSupportMode.AUTO, modified.counterfactual());
    }

    @Test
    void statsCapabilityFromConfigProjectsAllEightSupportFlagsAndHandlesNullConfig() {
        StatsFieldRegistry registry = StatsFieldRegistry.builder()
                .add(new StatsFieldDescriptor(
                        "department",
                        "department.id",
                        "department.name",
                        Set.of(StatsMetric.COUNT),
                        true,
                        false,
                        false,
                        false,
                        false
                ))
                .build();

        StatsCapability defaultCap = StatsCapability.from(registry, (StatsSupportConfig) null);
        assertFalse(defaultCap.inference());
        assertFalse(defaultCap.anomalies());
        assertFalse(defaultCap.simulation());
        assertFalse(defaultCap.counterfactual());
        assertEquals(1, defaultCap.fields().size());

        StatsSupportConfig analyticalConfig = StatsSupportConfig.builder()
                .inference(StatsSupportMode.AUTO)
                .anomaly(StatsSupportMode.AUTO)
                .simulation(StatsSupportMode.AUTO)
                .counterfactual(StatsSupportMode.AUTO)
                .build();

        StatsCapability analyticalCap = StatsCapability.from(registry, analyticalConfig, 3, 250, 180, 5, 10_000);
        assertTrue(analyticalCap.inference());
        assertTrue(analyticalCap.anomalies());
        assertTrue(analyticalCap.simulation());
        assertTrue(analyticalCap.counterfactual());
        assertEquals(3, analyticalCap.maxDimensions());
        assertEquals(250, analyticalCap.maxCells());
        assertEquals(180, analyticalCap.maxTimeSeriesWindowDays());
        assertEquals(5, analyticalCap.defaultMinBucketCount());
        assertEquals(10_000, analyticalCap.maxInMemorySampleRows());
    }
}
