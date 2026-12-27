package org.praxisplatform.uischema.configuration;

import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryUtils;
import org.springframework.beans.factory.HierarchicalBeanFactory;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * Internal starter wiring for deterministic, fail-closed resolution of the Spring MVC
 * {@link RequestMappingHandlerMapping} shared across metadata discovery, OpenAPI enrichment,
 * capability resolution, and dynamic Swagger grouping.
 *
 * <p><strong>Visibility note:</strong> This class is {@code public final} solely so
 * {@code DomainCatalogController} (in {@code org.praxisplatform.uischema.controller.docs}) can
 * inject it by type without polluting the container with generic {@code Supplier} beans. It is
 * <em>not</em> a host extension SPI; only {@link #SELECTOR_PROPERTY} and {@link #resolveOptional()}
 * are exposed publicly.</p>
 *
 * <p><strong>Precedence decision ({@code @Primary} vs. canonical bean name):</strong>
 * Resolution follows strict deterministic order (metadata-only during
 * {@link #inspect(ListableBeanFactory, Environment)}):</p>
 * <ol>
 *   <li>Explicit selector property {@value #SELECTOR_PROPERTY}, if configured: must exist and match
 *       {@link RequestMappingHandlerMapping}, otherwise fails closed with {@link ResolutionStatus#INVALID_SELECTOR}.
 *       Aliases are normalized to the canonical bean ID so lifecycle hooks match consistently.</li>
 *   <li>Zero autowire-eligible candidates: {@link ResolutionStatus#ABSENT} (preserves non-MVC compatibility;
 *       beans marked {@code autowireCandidate=false} are excluded from automatic discovery).</li>
 *   <li>Single autowire-eligible candidate (including from ancestor contexts): {@link ResolutionStatus#RESOLVED}.</li>
 *   <li>Multiple autowire-eligible candidates: single {@code @Primary} bean wins over a non-primary
 *       {@value #CANONICAL_BEAN_NAME}; multiple {@code @Primary} beans fail closed as
 *       {@link ResolutionStatus#AMBIGUOUS}. This matches standard Spring 6.2 dependency injection,
 *       prevents silently masking dual-{@code @Primary} conflicts (including canonical + custom), and
 *       remains consistent with Spring Boot WebMVC where {@value #CANONICAL_BEAN_NAME} is itself
 *       {@code @Primary}.</li>
 *   <li>{@code @Fallback} beans are excluded when at least one non-fallback candidate exists; a single
 *       remaining non-fallback candidate resolves as {@link ResolutionStatus#RESOLVED}.</li>
 *   <li>Multiple remaining non-primary candidates: canonical bean {@value #CANONICAL_BEAN_NAME}
 *       (exact ID or alias) wins and is normalized to its canonical bean ID; otherwise fails closed as
 *       {@link ResolutionStatus#AMBIGUOUS}.</li>
 * </ol>
 */
public final class PraxisRequestMappingHandlerMappingResolver {

    static final String CANONICAL_BEAN_NAME = "requestMappingHandlerMapping";
    public static final String SELECTOR_PROPERTY = "praxis.metadata.mvc.handler-mapping-bean-name";

    enum ResolutionStatus {
        ABSENT,
        RESOLVED,
        AMBIGUOUS,
        INVALID_SELECTOR
    }

    enum ResolutionSource {
        NONE,
        EXPLICIT_SELECTOR,
        SINGLE_CANDIDATE,
        PRIMARY_BEAN,
        CANONICAL_BEAN_NAME
    }

    record ResolutionOutcome(
            ResolutionStatus status,
            ResolutionSource source,
            String selectedBeanName,
            List<String> candidateBeanNames,
            List<String> primaryBeanNames,
            String configuredSelector,
            String diagnosticMessage
    ) {
        ResolutionOutcome {
            status = Objects.requireNonNull(status, "status must not be null");
            source = Objects.requireNonNull(source, "source must not be null");
            candidateBeanNames = candidateBeanNames == null ? List.of() : List.copyOf(candidateBeanNames);
            primaryBeanNames = primaryBeanNames == null ? List.of() : List.copyOf(primaryBeanNames);
        }
    }

    private final ConfigurableListableBeanFactory beanFactory;
    private final Environment environment;

    PraxisRequestMappingHandlerMappingResolver(
            ConfigurableListableBeanFactory beanFactory,
            Environment environment
    ) {
        this.beanFactory = beanFactory;
        this.environment = environment;
    }

    /**
     * Inspects candidate {@link RequestMappingHandlerMapping} beans without instantiating any bean.
     */
    static ResolutionOutcome inspect(ListableBeanFactory beanFactory, Environment environment) {
        if (beanFactory == null) {
            return new ResolutionOutcome(
                    ResolutionStatus.ABSENT,
                    ResolutionSource.NONE,
                    null,
                    List.of(),
                    List.of(),
                    null,
                    "No BeanFactory available"
            );
        }

        String[] rawNames = BeanFactoryUtils.beanNamesForTypeIncludingAncestors(
                beanFactory,
                RequestMappingHandlerMapping.class,
                true,
                false
        );
        List<String> candidates = List.copyOf(new LinkedHashSet<>(Arrays.asList(rawNames)));
        String configuredSelector = normalizeSelector(
                environment != null ? environment.getProperty(SELECTOR_PROPERTY) : null
        );

        if (configuredSelector != null) {
            if (beanFactory.containsBean(configuredSelector)
                    && beanFactory.isTypeMatch(configuredSelector, RequestMappingHandlerMapping.class)) {
                String canonicalSelected = resolveCanonicalBeanName(beanFactory, candidates, configuredSelector);
                return new ResolutionOutcome(
                        ResolutionStatus.RESOLVED,
                        ResolutionSource.EXPLICIT_SELECTOR,
                        canonicalSelected,
                        candidates,
                        List.of(),
                        configuredSelector,
                        "Resolved RequestMappingHandlerMapping via explicit selector '" + configuredSelector
                                + "' (canonical bean name: '" + canonicalSelected + "')."
                );
            }
            String available = candidates.isEmpty() ? "<none>" : String.join(", ", candidates);
            return new ResolutionOutcome(
                    ResolutionStatus.INVALID_SELECTOR,
                    ResolutionSource.NONE,
                    null,
                    candidates,
                    List.of(),
                    configuredSelector,
                    "Invalid " + SELECTOR_PROPERTY + "='" + configuredSelector
                            + "': bean does not exist or is not a RequestMappingHandlerMapping. "
                            + "Available candidates: " + available + "."
            );
        }

        if (candidates.isEmpty()) {
            return new ResolutionOutcome(
                    ResolutionStatus.ABSENT,
                    ResolutionSource.NONE,
                    null,
                    List.of(),
                    List.of(),
                    null,
                    "No RequestMappingHandlerMapping bean found."
            );
        }

        List<String> autowireCandidates = candidates.stream()
                .filter(name -> isAutowireCandidate(beanFactory, name))
                .toList();
        if (autowireCandidates.isEmpty()) {
            return new ResolutionOutcome(
                    ResolutionStatus.ABSENT,
                    ResolutionSource.NONE,
                    null,
                    candidates,
                    List.of(),
                    null,
                    "No autowire-eligible RequestMappingHandlerMapping bean found (all candidates have "
                            + "autowireCandidate=false: " + String.join(", ", candidates) + ")."
            );
        }

        if (autowireCandidates.size() == 1) {
            String single = autowireCandidates.get(0);
            return new ResolutionOutcome(
                    ResolutionStatus.RESOLVED,
                    ResolutionSource.SINGLE_CANDIDATE,
                    single,
                    candidates,
                    List.of(),
                    null,
                    "Resolved single autowire-eligible RequestMappingHandlerMapping bean '" + single + "'."
            );
        }

        List<String> primaryNames = findPrimaryBeanNames(beanFactory, autowireCandidates);
        if (primaryNames.size() > 1) {
            return new ResolutionOutcome(
                    ResolutionStatus.AMBIGUOUS,
                    ResolutionSource.NONE,
                    null,
                    candidates,
                    primaryNames,
                    null,
                    "Multiple @Primary RequestMappingHandlerMapping beans found: "
                            + String.join(", ", primaryNames)
                            + " (all candidates: " + String.join(", ", candidates) + "). "
                            + "Keep @Primary on a single bean or configure " + SELECTOR_PROPERTY + "."
            );
        }
        if (primaryNames.size() == 1) {
            String primary = primaryNames.get(0);
            return new ResolutionOutcome(
                    ResolutionStatus.RESOLVED,
                    ResolutionSource.PRIMARY_BEAN,
                    primary,
                    candidates,
                    primaryNames,
                    null,
                    "Resolved single @Primary RequestMappingHandlerMapping bean '" + primary + "'."
            );
        }

        List<String> nonFallbackCandidates = autowireCandidates.stream()
                .filter(name -> !isFallbackBean(beanFactory, name))
                .toList();
        List<String> effectiveCandidates = nonFallbackCandidates.isEmpty()
                ? autowireCandidates
                : nonFallbackCandidates;
        if (effectiveCandidates.size() == 1) {
            String singleNonFallback = effectiveCandidates.get(0);
            return new ResolutionOutcome(
                    ResolutionStatus.RESOLVED,
                    ResolutionSource.SINGLE_CANDIDATE,
                    singleNonFallback,
                    candidates,
                    List.of(),
                    null,
                    "Resolved single non-fallback RequestMappingHandlerMapping bean '" + singleNonFallback + "'."
            );
        }

        String canonicalMatch = findCanonicalOrAliasedCandidate(beanFactory, effectiveCandidates, CANONICAL_BEAN_NAME);
        if (canonicalMatch != null) {
            return new ResolutionOutcome(
                    ResolutionStatus.RESOLVED,
                    ResolutionSource.CANONICAL_BEAN_NAME,
                    canonicalMatch,
                    candidates,
                    List.of(),
                    null,
                    "Resolved canonical RequestMappingHandlerMapping bean '" + canonicalMatch + "'."
            );
        }

        String narrowedSuffix = effectiveCandidates.equals(candidates)
                ? ""
                : " (all candidates: " + String.join(", ", candidates) + ")";
        return new ResolutionOutcome(
                ResolutionStatus.AMBIGUOUS,
                ResolutionSource.NONE,
                null,
                candidates,
                List.of(),
                null,
                "Ambiguous RequestMappingHandlerMapping configuration: multiple beans found without '"
                        + CANONICAL_BEAN_NAME + "', a single @Primary bean, or " + SELECTOR_PROPERTY + ": "
                        + String.join(", ", effectiveCandidates) + narrowedSuffix
                        + ". Name the API mapping '" + CANONICAL_BEAN_NAME
                        + "', mark exactly one bean @Primary, or set " + SELECTOR_PROPERTY + "."
        );
    }

    ResolutionOutcome inspect() {
        return inspect(beanFactory, environment);
    }

    /**
     * Fails fast when configuration is ambiguous or the explicit selector is invalid.
     * No-op when no mapping exists ({@link ResolutionStatus#ABSENT}) or resolution is unambiguous.
     */
    void validateUnambiguousConfiguration() {
        ResolutionOutcome outcome = inspect();
        if (outcome.status() == ResolutionStatus.AMBIGUOUS
                || outcome.status() == ResolutionStatus.INVALID_SELECTOR) {
            throw new IllegalStateException(outcome.diagnosticMessage());
        }
    }

    /**
     * Resolves the configured {@link RequestMappingHandlerMapping} when present, returns {@code null}
     * in non-MVC contexts ({@link ResolutionStatus#ABSENT}), and throws {@link IllegalStateException}
     * when configuration is ambiguous or invalid.
     */
    public RequestMappingHandlerMapping resolveOptional() {
        ResolutionOutcome outcome = inspect();
        return switch (outcome.status()) {
            case ABSENT -> null;
            case RESOLVED -> beanFactory.getBean(outcome.selectedBeanName(), RequestMappingHandlerMapping.class);
            case AMBIGUOUS, INVALID_SELECTOR -> throw new IllegalStateException(outcome.diagnosticMessage());
        };
    }

    /**
     * Resolves the required {@link RequestMappingHandlerMapping}, throwing {@link IllegalStateException}
     * when absent, ambiguous, or configured with an invalid selector.
     */
    RequestMappingHandlerMapping resolveRequired() {
        ResolutionOutcome outcome = inspect();
        if (outcome.status() == ResolutionStatus.RESOLVED) {
            return beanFactory.getBean(outcome.selectedBeanName(), RequestMappingHandlerMapping.class);
        }
        throw new IllegalStateException(outcome.diagnosticMessage());
    }

    private static List<String> findPrimaryBeanNames(ListableBeanFactory beanFactory, List<String> candidates) {
        List<String> primaryNames = new ArrayList<>();
        for (String name : candidates) {
            if (isPrimaryBean(beanFactory, name)) {
                primaryNames.add(name);
            }
        }
        return List.copyOf(primaryNames);
    }

    private static String findCanonicalOrAliasedCandidate(
            BeanFactory beanFactory,
            List<String> candidates,
            String targetNameOrAlias
    ) {
        if (candidates.contains(targetNameOrAlias)) {
            return targetNameOrAlias;
        }
        for (String candidate : candidates) {
            if (hasAliasIncludingAncestors(beanFactory, candidate, targetNameOrAlias)) {
                return candidate;
            }
        }
        return null;
    }

    private static String resolveCanonicalBeanName(
            BeanFactory beanFactory,
            List<String> candidates,
            String nameOrAlias
    ) {
        String match = findCanonicalOrAliasedCandidate(beanFactory, candidates, nameOrAlias);
        return match != null ? match : nameOrAlias;
    }

    private static boolean hasAliasIncludingAncestors(BeanFactory beanFactory, String beanName, String targetAlias) {
        BeanFactory current = beanFactory;
        while (current != null) {
            if (Arrays.asList(current.getAliases(beanName)).contains(targetAlias)) {
                return true;
            }
            if (current instanceof HierarchicalBeanFactory hierarchical) {
                current = hierarchical.getParentBeanFactory();
            } else {
                current = null;
            }
        }
        return false;
    }

    private static boolean isPrimaryBean(BeanFactory beanFactory, String beanName) {
        BeanFactory current = beanFactory;
        while (current != null) {
            if (current instanceof ConfigurableListableBeanFactory clbf
                    && clbf.containsBeanDefinition(beanName)) {
                return clbf.getMergedBeanDefinition(beanName).isPrimary();
            }
            if (current instanceof HierarchicalBeanFactory hierarchical) {
                current = hierarchical.getParentBeanFactory();
            } else {
                current = null;
            }
        }
        return false;
    }

    private static boolean isAutowireCandidate(BeanFactory beanFactory, String beanName) {
        BeanFactory current = beanFactory;
        while (current != null) {
            if (current instanceof ConfigurableListableBeanFactory clbf
                    && clbf.containsBeanDefinition(beanName)) {
                return clbf.getMergedBeanDefinition(beanName).isAutowireCandidate();
            }
            if (current instanceof HierarchicalBeanFactory hierarchical) {
                current = hierarchical.getParentBeanFactory();
            } else {
                current = null;
            }
        }
        return true;
    }

    private static boolean isFallbackBean(BeanFactory beanFactory, String beanName) {
        BeanFactory current = beanFactory;
        while (current != null) {
            if (current instanceof ConfigurableListableBeanFactory clbf
                    && clbf.containsBeanDefinition(beanName)) {
                return clbf.getMergedBeanDefinition(beanName).isFallback();
            }
            if (current instanceof HierarchicalBeanFactory hierarchical) {
                current = hierarchical.getParentBeanFactory();
            } else {
                current = null;
            }
        }
        return false;
    }

    private static String normalizeSelector(String rawSelector) {
        if (!StringUtils.hasText(rawSelector)) {
            return null;
        }
        return rawSelector.trim();
    }
}
