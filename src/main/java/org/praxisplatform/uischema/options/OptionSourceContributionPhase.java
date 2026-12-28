package org.praxisplatform.uischema.options;

/**
 * Execution phase for {@link OptionSourceRegistryContributor} assembly.
 *
 * <p>{@link #CORE} contributors run first and produce an immutable directory snapshot
 * that {@link #EXTENSION} contributors may inspect while registering domain-specific
 * or cross-module option sources.</p>
 */
public enum OptionSourceContributionPhase {
    /** Core directory option sources materialized before extension contributors run. */
    CORE,
    /** Domain or extension option sources that may read the immutable core snapshot. */
    EXTENSION
}
