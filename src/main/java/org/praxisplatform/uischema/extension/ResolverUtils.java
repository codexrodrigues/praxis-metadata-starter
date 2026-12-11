package org.praxisplatform.uischema.extension;

import java.lang.annotation.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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
        if (cls == null || annotations == null || annotations.length == 0) {
            return null;
        }
        Set<Class<?>> visited = buildVisitedSet();
        List<Annotation> currentLevel = new ArrayList<>(annotations.length);
        for (Annotation annotation : annotations) {
            if (annotation != null) {
                currentLevel.add(annotation);
            }
        }

        while (!currentLevel.isEmpty()) {
            List<Annotation> nextLevel = new ArrayList<>();
            for (Annotation annotation : currentLevel) {
                if (cls.isAssignableFrom(annotation.annotationType()) || cls.isAssignableFrom(annotation.getClass())) {
                    return cls.cast(annotation);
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
            currentLevel = nextLevel;
        }
        return null;
    }

    private static Set<Class<?>> buildVisitedSet() {
        return Stream.of(Target.class, Retention.class, Inherited.class, Documented.class)
                .collect(Collectors.toSet());
    }
}
