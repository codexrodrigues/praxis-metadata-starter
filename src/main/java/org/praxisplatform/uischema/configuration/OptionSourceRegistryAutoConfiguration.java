package org.praxisplatform.uischema.configuration;

import org.praxisplatform.uischema.options.OptionSourceContributionPhase;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.options.OptionSourceRegistryContributor;
import org.praxisplatform.uischema.service.base.AbstractBaseQueryResourceService;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.praxisplatform.uischema.spi.PraxisContributorComposer;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Auto-configuration that assembles the canonical {@link OptionSourceRegistry} in two
 * deterministic phases ({@link OptionSourceContributionPhase#CORE} before
 * {@link OptionSourceContributionPhase#EXTENSION}) and fails closed on duplicate option-source keys.
 *
 * <p>Ordered before {@link OpenApiUiSchemaAutoConfiguration} so existing deployments keep full
 * backward compatibility while allowing host overrides via {@code @Bean OptionSourceRegistry}.</p>
 */
@AutoConfiguration(before = OpenApiUiSchemaAutoConfiguration.class)
public class OptionSourceRegistryAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(OptionSourceRegistry.class)
    public OptionSourceRegistry optionSourceRegistry(
            ObjectProvider<BaseResourceQueryService<?, ?, ?>> queryServices,
            ObjectProvider<OptionSourceRegistryContributor> contributors
    ) {
        return assemble(queryServices, contributors);
    }

    /**
     * Assembles an immutable {@link OptionSourceRegistry} from service-declared registries and
     * phased {@link OptionSourceRegistryContributor}s. Usable directly in offline unit tests with
     * {@link PraxisContributorComposer#forTesting(Object[])}.
     *
     * @param queryServices optional resource query services declaring option sources
     * @param contributors optional phased option-source contributors
     * @return immutable assembled registry
     */
    public OptionSourceRegistry assemble(
            ObjectProvider<BaseResourceQueryService<?, ?, ?>> queryServices,
            ObjectProvider<OptionSourceRegistryContributor> contributors
    ) {
        return assembleRegistry(queryServices, contributors);
    }

    /**
     * Canonical phased {@link OptionSourceRegistry} assembly shared across auto-configurations:
     * runs {@link OptionSourceContributionPhase#CORE} before
     * {@link OptionSourceContributionPhase#EXTENSION} with an immutable core snapshot and fails
     * closed on duplicate option-source keys.
     *
     * @param queryServices optional resource query services declaring option sources
     * @param contributors optional phased option-source contributors
     * @return immutable assembled registry
     */
    public static OptionSourceRegistry assembleRegistry(
            ObjectProvider<BaseResourceQueryService<?, ?, ?>> queryServices,
            ObjectProvider<OptionSourceRegistryContributor> contributors
    ) {
        List<OptionSourceEntrySource> entrySources = new ArrayList<>();

        for (BaseResourceQueryService<?, ?, ?> service : PraxisContributorComposer.composeOrdered(queryServices, List.of())) {
            OptionSourceRegistry declared = resolveRegistryForAggregation(service);
            if (declared != null && !declared.isEmpty()) {
                entrySources.add(new RegistryEntrySource(service.getClass().getName(), declared));
            }
        }

        List<OptionSourceRegistryContributor> orderedContributors =
                PraxisContributorComposer.composeOrdered(contributors, List.of());
        List<OptionSourceRegistryContributor> coreContributors = new ArrayList<>();
        List<OptionSourceRegistryContributor> extensionContributors = new ArrayList<>();
        for (OptionSourceRegistryContributor contributor : orderedContributors) {
            OptionSourceContributionPhase phase = contributor.phase();
            if (phase == null) {
                throw new IllegalStateException(
                        "OptionSourceRegistryContributor " + contributor.getClass().getName()
                                + " returned a null contribution phase.");
            }
            if (phase == OptionSourceContributionPhase.CORE) {
                coreContributors.add(contributor);
            } else {
                extensionContributors.add(contributor);
            }
        }

        List<OptionSourceEntrySource> coreSources = new ArrayList<>(coreContributors.size());
        for (OptionSourceRegistryContributor contributor : coreContributors) {
            OptionSourceRegistry.Builder builder = OptionSourceRegistry.strictBuilder();
            contributor.contribute(builder, OptionSourceRegistry.empty());
            OptionSourceRegistry contributed = builder.build();
            if (!contributed.isEmpty()) {
                coreSources.add(new RegistryEntrySource(contributor.getClass().getName(), contributed));
            }
        }

        OptionSourceRegistry coreSnapshot = buildUniqueRegistry(coreSources);
        entrySources.addAll(coreSources);

        for (OptionSourceRegistryContributor contributor : extensionContributors) {
            OptionSourceRegistry.Builder builder = OptionSourceRegistry.strictBuilder();
            contributor.contribute(builder, coreSnapshot);
            OptionSourceRegistry contributed = builder.build();
            if (!contributed.isEmpty()) {
                entrySources.add(new RegistryEntrySource(contributor.getClass().getName(), contributed));
            }
        }

        return buildUniqueRegistry(entrySources);
    }

    private static OptionSourceRegistry buildUniqueRegistry(List<OptionSourceEntrySource> sources) {
        if (sources.isEmpty()) {
            return OptionSourceRegistry.empty();
        }
        Map<String, OptionSourceEntry> byResourceAndKey = PraxisContributorComposer.collectUnique(
                sources,
                OptionSourceEntrySource::entries,
                entry -> entry.resourceClass().getName() + "#" + entry.descriptor().key().trim(),
                OptionSourceEntrySource::owner,
                "option source"
        );
        // Also guard against distinct Java classes publishing the same normalized resourcePath + key.
        Map<String, String> ownersByPathAndKey = new LinkedHashMap<>();
        OptionSourceRegistry.Builder builder = OptionSourceRegistry.strictBuilder();
        for (OptionSourceEntry entry : byResourceAndKey.values()) {
            String path = normalizePath(entry.descriptor().resourcePath());
            if (!path.isEmpty()) {
                String pathAndKey = path + "#" + entry.descriptor().key().trim();
                String existingOwner = ownersByPathAndKey.putIfAbsent(pathAndKey, entry.sourceOwner());
                if (existingOwner != null) {
                    throw new IllegalStateException(
                            "Duplicate option source key '" + pathAndKey + "' contributed by "
                                    + entry.sourceOwner() + " (already contributed by " + existingOwner + ").");
                }
            }
            builder.add(entry.resourceClass(), entry.descriptor());
        }
        return builder.build();
    }

    private static String normalizePath(String path) {
        if (path == null || path.isBlank()) {
            return "";
        }
        String normalized = path.trim();
        while (normalized.contains("//")) {
            normalized = normalized.replace("//", "/");
        }
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private static OptionSourceRegistry resolveRegistryForAggregation(BaseResourceQueryService<?, ?, ?> service) {
        if (service instanceof AbstractBaseQueryResourceService<?, ?, ?, ?> abstractService) {
            OptionSourceRegistry declaredRegistry = abstractService.getDeclaredOptionSourceRegistry();
            if (declaredRegistry != null && !declaredRegistry.isEmpty()) {
                return declaredRegistry;
            }
            if (overridesOptionSourceRegistry(abstractService)) {
                OptionSourceRegistry overriddenRegistry = abstractService.getOptionSourceRegistry();
                if (overriddenRegistry != null && !overriddenRegistry.isEmpty()) {
                    return overriddenRegistry;
                }
            }
            return OptionSourceRegistry.empty();
        }
        return service.getOptionSourceRegistry();
    }

    private static boolean overridesOptionSourceRegistry(AbstractBaseQueryResourceService<?, ?, ?, ?> service) {
        try {
            Class<?> userClass = AopUtils.getTargetClass(service);
            Method method = userClass.getMethod("getOptionSourceRegistry");
            return method.getDeclaringClass() != AbstractBaseQueryResourceService.class;
        } catch (NoSuchMethodException ex) {
            return false;
        }
    }

    private interface OptionSourceEntrySource {
        String owner();
        Collection<OptionSourceEntry> entries();
    }

    private record OptionSourceEntry(Class<?> resourceClass, OptionSourceDescriptor descriptor, String sourceOwner) {
    }

    private record RegistryEntrySource(String owner, OptionSourceRegistry registry) implements OptionSourceEntrySource {
        @Override
        public Collection<OptionSourceEntry> entries() {
            List<OptionSourceEntry> result = new ArrayList<>();
            registry.descriptorsByResource().forEach((resourceClass, byKey) ->
                    byKey.values().forEach(descriptor ->
                            result.add(new OptionSourceEntry(resourceClass, descriptor, owner))));
            return result;
        }
    }
}
