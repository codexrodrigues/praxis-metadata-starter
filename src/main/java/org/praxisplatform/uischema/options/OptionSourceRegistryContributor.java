package org.praxisplatform.uischema.options;

/**
 * Modular slice contributor for {@link OptionSourceDescriptor}s aggregated into the canonical
 * {@link OptionSourceRegistry}.
 *
 * <p>Allows slices or domain modules to contribute option sources without overriding the
 * auto-configured {@link OptionSourceRegistry} bean or disabling per-service
 * {@code getDeclaredOptionSourceRegistry()} discovery. Contributors may declare
 * {@link OptionSourceContributionPhase#CORE} to publish shared directory option sources before
 * {@link OptionSourceContributionPhase#EXTENSION} contributors run with an immutable snapshot
 * of the core registry.</p>
 */
@FunctionalInterface
public interface OptionSourceRegistryContributor {

    /**
     * Execution phase for this contributor. Defaults to {@link OptionSourceContributionPhase#EXTENSION}
     * so existing contributors keep full backward compatibility.
     *
     * @return contribution phase (never {@code null})
     */
    default OptionSourceContributionPhase phase() {
        return OptionSourceContributionPhase.EXTENSION;
    }

    /**
     * Contributes option-source descriptors into the shared registry builder.
     *
     * @param builder shared option source registry builder
     */
    void contribute(OptionSourceRegistry.Builder builder);

    /**
     * Contributes option-source descriptors with read-only visibility over the immutable
     * {@link OptionSourceContributionPhase#CORE} snapshot.
     *
     * <p>During {@link OptionSourceContributionPhase#CORE}, {@code coreSnapshot} is empty.
     * During {@link OptionSourceContributionPhase#EXTENSION}, {@code coreSnapshot} contains
     * all descriptors materialized by core contributors. By default, delegates to
     * {@link #contribute(OptionSourceRegistry.Builder)}.</p>
     *
     * @param builder registry builder for this contributor
     * @param coreSnapshot immutable snapshot of core-phase option sources
     */
    default void contribute(OptionSourceRegistry.Builder builder, OptionSourceRegistry coreSnapshot) {
        contribute(builder);
    }
}
