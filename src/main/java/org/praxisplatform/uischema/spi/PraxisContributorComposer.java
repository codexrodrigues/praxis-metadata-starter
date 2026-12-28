package org.praxisplatform.uischema.spi;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Deterministic composition helper for Spring-managed and programmatic Praxis SPI contributors.
 *
 * <p>Eliminates repetitive {@code ObjectProvider} + {@code @Order} + duplicate-key checks across
 * Praxis starters and lets unit tests assemble contributors offline without maintaining manual
 * {@code META-INF/services} files.</p>
 */
public final class PraxisContributorComposer {

    private PraxisContributorComposer() {
    }

    /**
     * Composes non-null contributors from a Spring {@link ObjectProvider} and an optional fallback
     * collection, deduplicating by object identity and sorting stably with
     * {@link AnnotationAwareOrderComparator}.
     *
     * @param springProvider optional Spring provider
     * @param fallback optional programmatic fallback collection
     * @param <T> contributor type
     * @return immutable ordered list of unique contributor instances
     */
    public static <T> List<T> composeOrdered(ObjectProvider<T> springProvider, Collection<T> fallback) {
        List<T> combined = new ArrayList<>();
        Set<T> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        if (springProvider != null) {
            springProvider.orderedStream().forEach(item -> addIfUnique(item, seen, combined));
        }
        if (fallback != null) {
            for (T item : fallback) {
                addIfUnique(item, seen, combined);
            }
        }
        if (combined.isEmpty()) {
            return List.of();
        }
        combined.sort(AnnotationAwareOrderComparator.INSTANCE);
        return List.copyOf(combined);
    }

    /**
     * Orders a collection of contributors stably using {@link AnnotationAwareOrderComparator},
     * ignoring {@code null} elements and deduplicating by object identity.
     *
     * @param contributors contributor collection
     * @param <T> contributor type
     * @return immutable ordered list
     */
    public static <T> List<T> composeOrdered(Collection<T> contributors) {
        return composeOrdered(null, contributors);
    }

    /**
     * Extracts keyed items from contributors in deterministic {@link AnnotationAwareOrderComparator}
     * order and fails closed with a descriptive {@link IllegalStateException} when any item or key
     * is null/blank or when two items produce the same key.
     *
     * @param contributors contributors to inspect
     * @param extractor function returning items contributed by each contributor
     * @param keyFn function computing the unique logical key for each item
     * @param kind human-readable item kind used in diagnostic error messages
     * @param <C> contributor type
     * @param <R> contributed item type
     * @return unmodifiable ordered map from trimmed key to item
     */
    public static <C, R> Map<String, R> collectUnique(
            Collection<C> contributors,
            Function<C, Collection<R>> extractor,
            Function<R, String> keyFn,
            String kind
    ) {
        return collectUnique(contributors, extractor, keyFn, contributor -> contributor.getClass().getName(), kind);
    }

    /**
     * Extracts keyed items from contributors in deterministic {@link AnnotationAwareOrderComparator}
     * order, naming each contributor via {@code ownerNameFn}, and fails closed with a descriptive
     * {@link IllegalStateException} when any item or key is null/blank or when two items produce
     * the same key.
     *
     * @param contributors contributors to inspect
     * @param extractor function returning items contributed by each contributor
     * @param keyFn function computing the unique logical key for each item
     * @param ownerNameFn function producing a diagnostic owner name for each contributor
     * @param kind human-readable item kind used in diagnostic error messages
     * @param <C> contributor type
     * @param <R> contributed item type
     * @return unmodifiable ordered map from trimmed key to item
     */
    public static <C, R> Map<String, R> collectUnique(
            Collection<C> contributors,
            Function<C, Collection<R>> extractor,
            Function<R, String> keyFn,
            Function<C, String> ownerNameFn,
            String kind
    ) {
        Objects.requireNonNull(extractor, "extractor must not be null");
        Objects.requireNonNull(keyFn, "keyFn must not be null");
        Objects.requireNonNull(ownerNameFn, "ownerNameFn must not be null");
        String effectiveKind = (kind == null || kind.isBlank()) ? "contribution" : kind.trim();

        List<C> ordered = composeOrdered(contributors);
        Map<String, R> collected = new LinkedHashMap<>();
        Map<String, String> owners = new LinkedHashMap<>();

        for (C contributor : ordered) {
            String rawOwner = ownerNameFn.apply(contributor);
            String owner = (rawOwner == null || rawOwner.isBlank()) ? contributor.getClass().getName() : rawOwner.trim();
            Collection<R> items = extractor.apply(contributor);
            if (items == null || items.isEmpty()) {
                continue;
            }
            for (R item : items) {
                if (item == null) {
                    throw new IllegalStateException(
                            "Null " + effectiveKind + " returned by contributor " + owner + ".");
                }
                String rawKey = keyFn.apply(item);
                if (rawKey == null || rawKey.isBlank()) {
                    throw new IllegalStateException(
                            "Blank " + effectiveKind + " key returned by contributor " + owner + ".");
                }
                String key = rawKey.trim();
                String existingOwner = owners.putIfAbsent(key, owner);
                if (existingOwner != null) {
                    throw new IllegalStateException(
                            "Duplicate " + effectiveKind + " key '" + key + "' contributed by "
                                    + owner + " (already contributed by " + existingOwner + ").");
                }
                collected.put(key, item);
            }
        }
        return Collections.unmodifiableMap(collected);
    }

    /**
     * Builds an offline {@link ObjectProvider} backed by the supplied contributor instances,
     * sorted deterministically using {@link AnnotationAwareOrderComparator}.
     *
     * @param contributors contributor instances
     * @param <T> contributor type
     * @return offline {@link ObjectProvider} suitable for unit tests
     */
    @SafeVarargs
    public static <T> ObjectProvider<T> forTesting(T... contributors) {
        if (contributors == null || contributors.length == 0) {
            return forTesting(List.of());
        }
        List<T> items = new ArrayList<>(contributors.length);
        for (T contributor : contributors) {
            if (contributor != null) {
                items.add(contributor);
            }
        }
        return forTesting(items);
    }

    /**
     * Builds an offline {@link ObjectProvider} backed by the supplied contributor collection,
     * sorted deterministically using {@link AnnotationAwareOrderComparator}.
     *
     * @param contributors contributor collection
     * @param <T> contributor type
     * @return offline {@link ObjectProvider} suitable for unit tests
     */
    public static <T> ObjectProvider<T> forTesting(Collection<T> contributors) {
        List<T> ordered = composeOrdered(contributors);
        return new TestingObjectProvider<>(ordered);
    }

    private static <T> void addIfUnique(T item, Set<T> seen, List<T> target) {
        if (item != null && seen.add(item)) {
            target.add(item);
        }
    }

    private static final class TestingObjectProvider<T> implements ObjectProvider<T> {

        private final List<T> ordered;

        private TestingObjectProvider(List<T> ordered) {
            this.ordered = ordered;
        }

        @Override
        public T getObject(Object... args) throws BeansException {
            return getObject();
        }

        @Override
        public T getObject() throws BeansException {
            if (ordered.isEmpty()) {
                throw new NoSuchElementException("No contributor available in testing ObjectProvider.");
            }
            if (ordered.size() > 1) {
                throw new IllegalStateException(
                        "Multiple contributors available in testing ObjectProvider: " + ordered.size());
            }
            return ordered.getFirst();
        }

        @Override
        public T getIfAvailable() throws BeansException {
            return ordered.isEmpty() ? null : ordered.getFirst();
        }

        @Override
        public T getIfAvailable(Supplier<T> defaultSupplier) throws BeansException {
            return ordered.isEmpty() ? defaultSupplier.get() : ordered.getFirst();
        }

        @Override
        public T getIfUnique() throws BeansException {
            return ordered.size() == 1 ? ordered.getFirst() : null;
        }

        @Override
        public T getIfUnique(Supplier<T> defaultSupplier) throws BeansException {
            return ordered.size() == 1 ? ordered.getFirst() : defaultSupplier.get();
        }

        @Override
        public Iterator<T> iterator() {
            return ordered.iterator();
        }

        @Override
        public Stream<T> stream() {
            return ordered.stream();
        }

        @Override
        public Stream<T> orderedStream() {
            return ordered.stream();
        }
    }
}
