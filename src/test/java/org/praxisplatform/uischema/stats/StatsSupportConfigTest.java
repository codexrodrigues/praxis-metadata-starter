package org.praxisplatform.uischema.stats;

import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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

    @Test
    void disabledBuilderNullGuardsAndControllerResolveFailClosedOnNullServiceOrConfig() {
        StatsSupportConfig disabled = StatsSupportConfig.disabledBuilder().build();
        assertEquals(StatsSupportConfig.disabled(), disabled);

        StatsSupportConfig optInTwo = StatsSupportConfig.disabledBuilder()
                .groupBy(StatsSupportMode.AUTO)
                .comparison(StatsSupportMode.AUTO)
                .build();
        assertEquals(StatsSupportMode.AUTO, optInTwo.groupBy());
        assertEquals(StatsSupportMode.DISABLED, optInTwo.timeSeries());
        assertEquals(StatsSupportMode.DISABLED, optInTwo.distribution());
        assertEquals(StatsSupportMode.AUTO, optInTwo.comparison());

        StatsSupportConfig.Builder builder = StatsSupportConfig.disabledBuilder();
        assertThrows(NullPointerException.class, () -> builder.groupBy(null));
        assertThrows(NullPointerException.class, () -> builder.timeSeries(null));
        assertThrows(NullPointerException.class, () -> builder.distribution(null));
        assertThrows(NullPointerException.class, () -> builder.comparison(null));
        assertThrows(NullPointerException.class, () -> builder.inference(null));
        assertThrows(NullPointerException.class, () -> builder.anomaly(null));
        assertThrows(NullPointerException.class, () -> builder.simulation(null));
        assertThrows(NullPointerException.class, () -> builder.counterfactual(null));

        AbstractResourceQueryController<SampleDto, Long, SampleFilter> noServiceController =
                new AbstractResourceQueryController<>() {
                    @Override
                    protected BaseResourceQueryService<SampleDto, Long, SampleFilter> getService() {
                        return null;
                    }

                    @Override
                    protected Long getResponseId(SampleDto dto) {
                        return dto.id();
                    }
                };
        assertEquals(StatsSupportConfig.disabled(), noServiceController.resolveStatsSupportConfig());

        @SuppressWarnings("unchecked")
        BaseResourceQueryService<SampleDto, Long, SampleFilter> nullConfigService = mock(BaseResourceQueryService.class);
        when(nullConfigService.getStatsSupportConfig()).thenReturn(null);
        AbstractResourceQueryController<SampleDto, Long, SampleFilter> nullConfigController =
                new AbstractResourceQueryController<>() {
                    @Override
                    protected BaseResourceQueryService<SampleDto, Long, SampleFilter> getService() {
                        return nullConfigService;
                    }

                    @Override
                    protected Long getResponseId(SampleDto dto) {
                        return dto.id();
                    }
                };
        assertEquals(StatsSupportConfig.disabled(), nullConfigController.resolveStatsSupportConfig());
    }

    @Test
    @SuppressWarnings({"deprecation", "unchecked"})
    void defaultGetStatsSupportConfigOnBaseServiceFailsClosedOnNullLegacyGetters() {
        BaseResourceQueryService<SampleDto, Long, SampleFilter> serviceReturningNulls =
                mock(BaseResourceQueryService.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        when(serviceReturningNulls.getGroupByStatsSupportMode()).thenReturn(null);
        when(serviceReturningNulls.getTimeSeriesStatsSupportMode()).thenReturn(StatsSupportMode.AUTO);
        when(serviceReturningNulls.getDistributionStatsSupportMode()).thenReturn(null);
        when(serviceReturningNulls.getComparisonStatsSupportMode()).thenReturn(null);
        when(serviceReturningNulls.getInferenceStatsSupportMode()).thenReturn(null);
        when(serviceReturningNulls.getAnomalyStatsSupportMode()).thenReturn(null);
        when(serviceReturningNulls.getSimulationStatsSupportMode()).thenReturn(null);
        when(serviceReturningNulls.getCounterfactualStatsSupportMode()).thenReturn(null);

        StatsSupportConfig resolved = serviceReturningNulls.getStatsSupportConfig();
        assertEquals(StatsSupportMode.DISABLED, resolved.groupBy());
        assertEquals(StatsSupportMode.AUTO, resolved.timeSeries());
        assertEquals(StatsSupportMode.DISABLED, resolved.distribution());
        assertEquals(StatsSupportMode.DISABLED, resolved.comparison());
        assertEquals(StatsSupportMode.DISABLED, resolved.inference());
        assertEquals(StatsSupportMode.DISABLED, resolved.anomaly());
        assertEquals(StatsSupportMode.DISABLED, resolved.simulation());
        assertEquals(StatsSupportMode.DISABLED, resolved.counterfactual());
    }

    private record SampleDto(Long id) { }

    private static final class SampleFilter implements GenericFilterDTO { }
}
