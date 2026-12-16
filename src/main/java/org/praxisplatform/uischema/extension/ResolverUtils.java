package org.praxisplatform.uischema.extension;

import java.lang.annotation.*;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Utilitários para resolução de anotações, incluindo busca em largura (BFS) em meta-anotações.
 *
 * <p>Garante precedência determinística de anotações diretas sobre meta-anotações de estereótipo
 * (e de meta-anotações mais próximas sobre mais profundas), independentemente da ordem do array
 * fornecido por reflexão ou pelos caches internos do Jackson, evitando loops por conjunto visitado.</p>
 *
 * @since 1.0.0
 */
public class ResolverUtils {
    private ResolverUtils() {
    }

    /**
     * Busca por uma anotação do tipo desejado na lista informada usando busca em largura por nível,
     * dando precedência estrita a anotações diretas antes de percorrer meta-anotações.
     *
     * @param cls tipo da anotação alvo
     * @param annotations anotações a inspecionar
     * @return instância da anotação encontrada ou {@code null}
     */
    public static <T> T getAnnotation(Class<T> cls, Annotation... annotations) {
        List<T> ordered = getAnnotationsInPrecedenceOrder(cls, annotations);
        return ordered.isEmpty() ? null : ordered.get(ordered.size() - 1);
    }

    /**
     * Coleta todas as instâncias da anotação alvo ordenadas da menor precedência
     * (meta-anotações mais profundas) para a maior precedência (anotações diretas),
     * permitindo merge atributo-a-atributo em estereótipos compostos.
     *
     * @param cls tipo da anotação alvo
     * @param annotations anotações a inspecionar
     * @return lista imutável ordenada do estereótipo base até a anotação direta
     */
    public static <T> List<T> getAnnotationsInPrecedenceOrder(Class<T> cls, Annotation... annotations) {
        if (cls == null || annotations == null || annotations.length == 0) {
            return List.of();
        }
        Set<Class<?>> visited = buildVisitedSet();
        List<Annotation> currentLevel = new ArrayList<>(annotations.length);
        for (Annotation annotation : annotations) {
            if (annotation != null) {
                currentLevel.add(annotation);
            }
        }

        List<List<T>> levels = new ArrayList<>();
        while (!currentLevel.isEmpty()) {
            List<T> levelMatches = new ArrayList<>();
            List<Annotation> nextLevel = new ArrayList<>();
            for (Annotation annotation : currentLevel) {
                if (cls.isAssignableFrom(annotation.annotationType()) || cls.isAssignableFrom(annotation.getClass())) {
                    levelMatches.add(cls.cast(annotation));
                }
                Class<? extends Annotation> annotationType = annotation.annotationType();
                if (visited.add(annotationType)) {
                    for (Annotation meta : annotationType.getAnnotations()) {
                        if (meta != null) {
                            nextLevel.add(meta);
                        }
                    }
                }
            }
            if (!levelMatches.isEmpty()) {
                levels.add(levelMatches);
            }
            currentLevel = nextLevel;
        }

        if (levels.isEmpty()) {
            return List.of();
        }
        List<T> ordered = new ArrayList<>();
        for (int idx = levels.size() - 1; idx >= 0; idx--) {
            List<T> levelMatches = levels.get(idx);
            // Dentro do mesmo nivel, o primeiro elemento tem precedencia sobre os demais;
            // invertendo ao anexar, o mais prioritario permanece no final da lista.
            for (int matchIdx = levelMatches.size() - 1; matchIdx >= 0; matchIdx--) {
                ordered.add(levelMatches.get(matchIdx));
            }
        }
        return List.copyOf(ordered);
    }

    /**
     * Coleta todas as instâncias de uma anotação repetível (incluindo containers {@code @Repeatable}
     * e meta-anotações de estereótipos) em busca em largura por nível, ordenadas da menor
     * precedência (estereótipos mais profundos) para a maior precedência (anotações diretas).
     *
     * <p>Diferentemente de {@link #getAnnotationsInPrecedenceOrder(Class, Annotation...)}, preserva
     * a ordem direta de declaração dentro de cada nível e dentro de containers desempacotados,
     * deduplicando instâncias idênticas propagadas pelo compilador entre componentes de {@code record},
     * campos e accessors.</p>
     *
     * @param annotationType tipo da anotação repetível alvo
     * @param containerType tipo da anotação container correspondente (ou {@code null})
     * @param containerExtractor extrator do array contido na anotação container
     * @param annotations anotações a inspecionar
     * @return lista imutável deduplicada preservando a ordem direta de declaração
     */
    public static <A extends Annotation, C extends Annotation> List<A> getRepeatableAnnotationsInPrecedenceOrder(
            Class<A> annotationType,
            Class<C> containerType,
            Function<C, A[]> containerExtractor,
            Annotation... annotations
    ) {
        if (annotationType == null || annotations == null || annotations.length == 0) {
            return List.of();
        }
        Objects.requireNonNull(containerExtractor, "containerExtractor must not be null");
        Set<Class<?>> visited = buildVisitedSet();
        List<Annotation> currentLevel = new ArrayList<>(annotations.length);
        for (Annotation annotation : annotations) {
            if (annotation != null) {
                currentLevel.add(annotation);
            }
        }

        List<List<A>> levels = new ArrayList<>();
        while (!currentLevel.isEmpty()) {
            List<A> levelMatches = new ArrayList<>();
            List<Annotation> nextLevel = new ArrayList<>();
            for (Annotation annotation : currentLevel) {
                if (annotationType.isInstance(annotation)) {
                    levelMatches.add(annotationType.cast(annotation));
                } else if (containerType != null && containerType.isInstance(annotation)) {
                    A[] extracted = containerExtractor.apply(containerType.cast(annotation));
                    if (extracted != null) {
                        for (A item : extracted) {
                            if (item != null) {
                                levelMatches.add(item);
                            }
                        }
                    }
                }
                Class<? extends Annotation> metaOwner = annotation.annotationType();
                if (visited.add(metaOwner)) {
                    for (Annotation meta : metaOwner.getAnnotations()) {
                        if (meta != null) {
                            nextLevel.add(meta);
                        }
                    }
                }
            }
            if (!levelMatches.isEmpty()) {
                levels.add(levelMatches);
            }
            currentLevel = nextLevel;
        }

        if (levels.isEmpty()) {
            return List.of();
        }
        Set<A> deduplicated = new LinkedHashSet<>();
        for (int idx = levels.size() - 1; idx >= 0; idx--) {
            for (A match : levels.get(idx)) {
                deduplicated.add(match);
            }
        }
        return List.copyOf(deduplicated);
    }

    private static Set<Class<?>> buildVisitedSet() {
        return Stream.of(Target.class, Retention.class, Inherited.class, Documented.class)
                .collect(Collectors.toSet());
    }
}
