package org.praxisplatform.uischema.service.base;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.praxisplatform.uischema.annotation.DomainLineage;
import org.praxisplatform.uischema.annotation.DomainLineageTransformation;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.id.CompositeIdSupport;
import org.praxisplatform.uischema.id.JpaCriteriaPathSupport;
import org.praxisplatform.uischema.options.DtoEntityPathResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.ClassUtils;

import java.beans.Introspector;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Deterministic, fail-closed sort contract for a JPA-backed resource.
 *
 * <p>Acts as the single source of truth shared between:
 * <ul>
 *   <li>Runtime query execution ({@code /filter}, {@code /filter/cursor}, {@code /locate}, {@code /export})</li>
 *   <li>Structural schema projection ({@code /schemas/filtered} {@code x-ui.sortable})</li>
 * </ul>
 * </p>
 *
 * <p>Resolution priority per DTO property {@code P}:</p>
 * <ol>
 *   <li>Explicit {@code @UISchema(sortable = false)} wins unconditionally (not sortable).</li>
 *   <li>Canonical identity ({@code "id"} or {@code idFieldName}) maps to {@code identityPaths}.</li>
 *   <li>Service-declared aliases ({@code getSortPropertyAliases()}).</li>
 *   <li>Explicit {@code @UISchema(sortPath = "...")} on the DTO property (server-side only, never published).</li>
 *   <li>{@link DtoEntityPathResolver} (direct entity scalar, {@code @DomainLineage(DIRECT|ALIAS)}, or
 *       resolvable singular FK via {@code @ResourceReference}) validated by
 *       {@link JpaCriteriaPathSupport#analyzeSortableEntityPath(Class, String)}.</li>
 *   <li>Matching {@code FilterDTO} field with a single {@code @Filterable(relation = "...")} path
 *       validated by {@link JpaCriteriaPathSupport#analyzeSortableEntityPath(Class, String)}.</li>
 *   <li>Everything else defaults to non-sortable.</li>
 * </ol>
 */
public final class ResourceSortRegistry {

    private static final Logger log = LoggerFactory.getLogger(ResourceSortRegistry.class);

    public record SortTarget(
            String publicProperty,
            List<String> jpaPaths,
            boolean requiresLeftJoin
    ) {
        public SortTarget {
            jpaPaths = List.copyOf(jpaPaths);
        }
    }

    private final Class<?> entityClass;
    private final Class<?> responseDtoClass;
    private final Map<String, SortTarget> targetsByPublicProperty;
    private final Set<String> explicitlyDisabledProperties;
    private final Set<String> knownDtoProperties;

    private ResourceSortRegistry(
            Class<?> entityClass,
            Class<?> responseDtoClass,
            Map<String, SortTarget> targetsByPublicProperty,
            Set<String> explicitlyDisabledProperties,
            Set<String> knownDtoProperties
    ) {
        this.entityClass = entityClass;
        this.responseDtoClass = responseDtoClass;
        this.targetsByPublicProperty = Collections.unmodifiableMap(targetsByPublicProperty);
        this.explicitlyDisabledProperties = Collections.unmodifiableSet(explicitlyDisabledProperties);
        this.knownDtoProperties = Collections.unmodifiableSet(knownDtoProperties);
    }

    public static ResourceSortRegistry build(
            Class<?> entityClass,
            Class<?> responseDtoClass,
            Class<?> filterDtoClass,
            String resourceKey,
            String idFieldName,
            List<String> identityPaths,
            Map<String, String> serviceAliases
    ) {
        return build(
                entityClass,
                responseDtoClass,
                filterDtoClass,
                resourceKey,
                idFieldName,
                identityPaths,
                serviceAliases,
                List.of()
        );
    }

    public static ResourceSortRegistry build(
            Class<?> entityClass,
            Class<?> responseDtoClass,
            Class<?> filterDtoClass,
            String resourceKey,
            String idFieldName,
            List<String> identityPaths,
            Map<String, String> serviceAliases,
            List<String> defaultSortPaths
    ) {
        Objects.requireNonNull(entityClass, "entityClass is required");
        Map<String, SortTarget> targets = new LinkedHashMap<>();
        Set<String> disabled = new LinkedHashSet<>();
        Set<String> knownProperties = new LinkedHashSet<>();

        Map<String, List<AnnotatedElement>> dtoMembers = responseDtoClass != null
                ? collectDtoMembers(responseDtoClass)
                : Map.of();
        knownProperties.addAll(dtoMembers.keySet());

        Map<String, String> filterRelations = filterDtoClass != null
                ? collectSingleFilterRelations(filterDtoClass)
                : Map.of();
        Map<String, String> normalizedAliases = serviceAliases != null ? serviceAliases : Map.of();
        List<String> effectiveIdentityPaths = (identityPaths == null || identityPaths.isEmpty())
                ? List.of(idFieldName != null && !idFieldName.isBlank() ? idFieldName : "id")
                : identityPaths;

        // 1. Always register canonical identity keys (and expanded composite identity components)
        // unless explicitly disabled on the DTO
        boolean idAllowed = registerIdentityIfAllowed("id", effectiveIdentityPaths, dtoMembers, targets, disabled);
        boolean customIdAllowed = true;
        if (idFieldName != null && !idFieldName.isBlank() && !"id".equals(idFieldName)) {
            customIdAllowed = registerIdentityIfAllowed(idFieldName, effectiveIdentityPaths, dtoMembers, targets, disabled);
        }
        if (idAllowed && customIdAllowed) {
            for (String identityPath : effectiveIdentityPaths) {
                String normalizedIdPath = trimToNull(identityPath);
                if (normalizedIdPath == null || disabled.contains(normalizedIdPath) || targets.containsKey(normalizedIdPath)) {
                    continue;
                }
                SortTarget resolved = resolveTarget(entityClass, normalizedIdPath, normalizedIdPath);
                if (resolved != null) {
                    targets.put(normalizedIdPath, resolved);
                }
            }
        }

        // 2. Register every known DTO property (plus Jackson wire-name aliases)
        for (Map.Entry<String, List<AnnotatedElement>> entry : dtoMembers.entrySet()) {
            String propName = entry.getKey();
            List<AnnotatedElement> elements = entry.getValue();
            UISchema ui = findMergedAnnotation(elements, UISchema.class);
            Set<String> wireAliases = resolveWireAliases(propName, elements);
            knownProperties.addAll(wireAliases);

            // Rule 0: explicit sortable = false wins unconditionally
            if (ui != null && !ui.sortable()) {
                disabled.add(propName);
                targets.remove(propName);
                for (String alias : wireAliases) {
                    disabled.add(alias);
                    targets.remove(alias);
                }
                continue;
            }
            if (targets.containsKey(propName)) {
                registerWireAliases(targets.get(propName), wireAliases, disabled, targets);
                continue;
            }

            // Rule 2: explicit service alias (checking Java property name first, then wire aliases such as @JsonProperty)
            String aliasTarget = trimToNull(normalizedAliases.get(propName));
            if (aliasTarget == null && !wireAliases.isEmpty()) {
                for (String wireAlias : wireAliases) {
                    aliasTarget = trimToNull(normalizedAliases.get(wireAlias));
                    if (aliasTarget != null) {
                        break;
                    }
                }
            }
            if (aliasTarget != null) {
                SortTarget resolved = resolveTarget(entityClass, propName, aliasTarget);
                if (resolved != null) {
                    targets.put(propName, resolved);
                    registerWireAliases(resolved, wireAliases, disabled, targets);
                } else {
                    log.warn(
                            "[ResourceSortRegistry] Ignoring invalid service sort alias '{}' -> '{}' on resource '{}' (entity {})",
                            propName, aliasTarget, resourceKey, entityClass.getSimpleName()
                    );
                }
                continue;
            }

            // Rule 3: explicit @UISchema(sortPath = "...")
            String declaredSortPath = ui != null ? trimToNull(ui.sortPath()) : null;
            if (declaredSortPath != null) {
                SortTarget resolved = resolveTarget(entityClass, propName, declaredSortPath);
                if (resolved != null) {
                    targets.put(propName, resolved);
                    registerWireAliases(resolved, wireAliases, disabled, targets);
                } else {
                    log.warn(
                            "[ResourceSortRegistry] Ignoring invalid @UISchema(sortPath = \"{}\") on {}.{} (resource '{}', entity {})",
                            declaredSortPath, responseDtoClass != null ? responseDtoClass.getSimpleName() : "<unknown>",
                            propName, resourceKey, entityClass.getSimpleName()
                    );
                }
                continue;
            }

            // Rule 4: DtoEntityPathResolver (direct scalar, @DomainLineage(DIRECT|ALIAS), resolvable singular FK)
            // Never auto-promote DERIVED, FORMATTED, AGGREGATED, EXTERNAL_PROJECTION or FILTER_PREDICATE
            if (!isNonProjectableLineageForSort(elements)) {
                String resolvedFromDto = tryResolveViaDtoEntityPathResolver(
                        responseDtoClass, entityClass, propName, resourceKey, idFieldName);
                if (resolvedFromDto != null) {
                    SortTarget resolved = resolveTarget(entityClass, propName, resolvedFromDto);
                    if (resolved != null) {
                        targets.put(propName, resolved);
                        registerWireAliases(resolved, wireAliases, disabled, targets);
                        continue;
                    }
                }
            }

            // Rule 5: single @Filterable(relation = "...") on matching FilterDTO property
            String filterRelation = filterRelations.get(propName);
            if (filterRelation != null) {
                SortTarget resolved = resolveTarget(entityClass, propName, filterRelation);
                if (resolved != null) {
                    targets.put(propName, resolved);
                    registerWireAliases(resolved, wireAliases, disabled, targets);
                }
            }
        }

        // 3. Also honor explicit service aliases that target keys not declared on the DTO
        for (Map.Entry<String, String> entry : normalizedAliases.entrySet()) {
            String key = trimToNull(entry.getKey());
            String path = trimToNull(entry.getValue());
            if (key == null || path == null || disabled.contains(key) || targets.containsKey(key)) {
                continue;
            }
            SortTarget resolved = resolveTarget(entityClass, key, path);
            if (resolved != null) {
                targets.put(key, resolved);
            } else {
                log.warn(
                        "[ResourceSortRegistry] Ignoring invalid service sort alias '{}' -> '{}' on resource '{}' (entity {})",
                        key, path, resourceKey, entityClass.getSimpleName()
                );
            }
        }

        // 4. Honor FilterDTO single-relation sort aliases (backward compatibility with GenericSpecificationsBuilder)
        for (Map.Entry<String, String> entry : filterRelations.entrySet()) {
            String key = entry.getKey();
            String path = entry.getValue();
            if (disabled.contains(key) || targets.containsKey(key)) {
                continue;
            }
            SortTarget resolved = resolveTarget(entityClass, key, path);
            if (resolved != null) {
                targets.put(key, resolved);
            } else {
                log.warn(
                        "[ResourceSortRegistry] Ignoring invalid FilterDTO sort relation '{}' -> '{}' on resource '{}' (entity {})",
                        key, path, resourceKey, entityClass.getSimpleName()
                );
            }
        }

        // 4b. Honor resource-declared defaultSort paths (e.g., @DefaultSortColumn on entity fields)
        if (defaultSortPaths != null) {
            for (String defaultPath : defaultSortPaths) {
                String normalizedDefault = trimToNull(defaultPath);
                if (normalizedDefault == null || disabled.contains(normalizedDefault) || targets.containsKey(normalizedDefault)) {
                    continue;
                }
                SortTarget resolved = resolveTarget(entityClass, normalizedDefault, normalizedDefault);
                if (resolved != null) {
                    targets.put(normalizedDefault, resolved);
                }
            }
        }

        // 5. Fallback for direct entity properties when no ResponseDTO class could be resolved
        if (responseDtoClass == null) {
            for (String entityProp : collectDirectEntityFieldNames(entityClass)) {
                if (disabled.contains(entityProp) || targets.containsKey(entityProp)) {
                    continue;
                }
                SortTarget resolved = resolveTarget(entityClass, entityProp, entityProp);
                if (resolved != null) {
                    targets.put(entityProp, resolved);
                }
            }
        }

        return new ResourceSortRegistry(entityClass, responseDtoClass, targets, disabled, knownProperties);
    }

    public Optional<SortTarget> resolve(String requestedProperty) {
        String key = trimToNull(requestedProperty);
        if (key == null) {
            return Optional.empty();
        }
        if (explicitlyDisabledProperties.contains(key)) {
            return Optional.empty();
        }
        return Optional.ofNullable(targetsByPublicProperty.get(key));
    }

    public boolean isSortable(String propertyName) {
        return resolve(propertyName).isPresent();
    }

    public boolean isKnownDtoProperty(String propertyName) {
        String key = trimToNull(propertyName);
        return key != null && knownDtoProperties.contains(key);
    }

    public Set<String> sortableProperties() {
        return targetsByPublicProperty.keySet();
    }

    public Class<?> entityClass() {
        return entityClass;
    }

    public Class<?> responseDtoClass() {
        return responseDtoClass;
    }

    private static boolean registerIdentityIfAllowed(
            String key,
            List<String> identityPaths,
            Map<String, List<AnnotatedElement>> dtoMembers,
            Map<String, SortTarget> targets,
            Set<String> disabled
    ) {
        List<AnnotatedElement> elements = dtoMembers.get(key);
        if (elements != null) {
            UISchema ui = findMergedAnnotation(elements, UISchema.class);
            if (ui != null && !ui.sortable()) {
                disabled.add(key);
                return false;
            }
        }
        targets.put(key, new SortTarget(key, identityPaths, false));
        return true;
    }

    private static SortTarget resolveTarget(Class<?> entityClass, String publicProperty, String candidatePath) {
        JpaCriteriaPathSupport.SortablePathAnalysis analysis =
                JpaCriteriaPathSupport.analyzeSortableEntityPath(entityClass, candidatePath);
        if (!analysis.sortable()) {
            return null;
        }
        List<String> expandedPaths = expandCompositePaths(entityClass, candidatePath);
        return new SortTarget(publicProperty, expandedPaths, analysis.requiresLeftJoin());
    }

    private static List<String> expandCompositePaths(Class<?> entityClass, String path) {
        CompositeIdSupport.registerEntityCompositeIdTypes(entityClass);
        org.springframework.data.domain.Sort expanded = JpaCriteriaPathSupport.expandCompositeSort(
                entityClass,
                org.springframework.data.domain.Sort.by(path)
        );
        List<String> result = new ArrayList<>();
        expanded.forEach(order -> result.add(order.getProperty()));
        return result.isEmpty() ? List.of(path) : result;
    }

    private static String tryResolveViaDtoEntityPathResolver(
            Class<?> responseDtoClass,
            Class<?> entityClass,
            String propName,
            String resourceKey,
            String idFieldName
    ) {
        if (responseDtoClass == null) {
            return null;
        }
        try {
            return DtoEntityPathResolver.resolveEntityPropertyPath(
                    responseDtoClass, entityClass, propName, resourceKey, idFieldName);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static boolean isNonProjectableLineageForSort(List<AnnotatedElement> elements) {
        DomainLineage lineage = findMergedAnnotation(elements, DomainLineage.class);
        if (lineage == null || lineage.transformation() == null) {
            return false;
        }
        return lineage.transformation() != DomainLineageTransformation.DIRECT
                && lineage.transformation() != DomainLineageTransformation.ALIAS;
    }

    private static boolean isJsonIgnored(AnnotatedElement element) {
        if (element == null) {
            return false;
        }
        JsonIgnore ignore = AnnotatedElementUtils.findMergedAnnotation(element, JsonIgnore.class);
        return ignore != null && ignore.value();
    }

    private static Map<String, List<AnnotatedElement>> collectDtoMembers(Class<?> dtoClass) {
        Map<String, List<AnnotatedElement>> members = new LinkedHashMap<>();
        Set<String> ignoredProperties = new LinkedHashSet<>();

        // Pre-collect all field names across the hierarchy so getter matching recognizes inherited fields
        Set<String> allFieldNames = new LinkedHashSet<>();
        for (Class<?> c = dtoClass; c != null && c != Object.class && c != Record.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) {
                    allFieldNames.add(field.getName());
                }
            }
        }

        if (dtoClass.isRecord()) {
            for (RecordComponent component : dtoClass.getRecordComponents()) {
                if (isJsonIgnored(component) || isJsonIgnored(component.getAccessor())) {
                    ignoredProperties.add(component.getName());
                    continue;
                }
                List<AnnotatedElement> list = members.computeIfAbsent(component.getName(), k -> new ArrayList<>());
                list.add(component);
                if (component.getAccessor() != null) {
                    list.add(component.getAccessor());
                }
            }
        }

        // Walk most-specific class first so subclass fields AND subclass getter overrides take precedence
        // over superclass declarations when resolving @UISchema / @DomainLineage / @JsonProperty.
        Class<?> current = dtoClass;
        while (current != null && current != Object.class && current != Record.class) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                    continue;
                }
                if (isJsonIgnored(field)) {
                    ignoredProperties.add(field.getName());
                    continue;
                }
                members.computeIfAbsent(field.getName(), k -> new ArrayList<>()).add(field);
            }
            for (Method method : current.getDeclaredMethods()) {
                if (Modifier.isStatic(method.getModifiers())
                        || method.isSynthetic()
                        || method.isBridge()
                        || method.getParameterCount() != 0
                        || method.getReturnType() == Void.TYPE
                        || !Modifier.isPublic(method.getModifiers())) {
                    continue;
                }
                String propName = extractGetterPropertyName(method, allFieldNames);
                if (propName == null) {
                    continue;
                }
                if (isJsonIgnored(method)) {
                    ignoredProperties.add(propName);
                    continue;
                }
                members.computeIfAbsent(propName, k -> new ArrayList<>()).add(method);
            }
            current = current.getSuperclass();
        }

        // Support interface projections and interface-declared annotations
        Set<Class<?>> interfaces = new LinkedHashSet<>();
        if (dtoClass.isInterface()) {
            collectInterfaceHierarchy(dtoClass, interfaces);
        } else {
            for (Class<?> iface : ClassUtils.getAllInterfacesForClass(dtoClass)) {
                collectInterfaceHierarchy(iface, interfaces);
            }
        }
        for (Class<?> iface : interfaces) {
            for (Method method : iface.getDeclaredMethods()) {
                if (Modifier.isStatic(method.getModifiers())
                        || method.isSynthetic()
                        || method.isBridge()
                        || method.getParameterCount() != 0
                        || method.getReturnType() == Void.TYPE
                        || !Modifier.isPublic(method.getModifiers())) {
                    continue;
                }
                String propName = extractGetterPropertyName(method, allFieldNames);
                if (propName == null) {
                    continue;
                }
                if (isJsonIgnored(method)) {
                    ignoredProperties.add(propName);
                    continue;
                }
                members.computeIfAbsent(propName, k -> new ArrayList<>()).add(method);
            }
        }

        for (String ignored : ignoredProperties) {
            members.remove(ignored);
        }
        return members;
    }

    private static void collectInterfaceHierarchy(Class<?> iface, Set<Class<?>> sink) {
        if (iface == null || !iface.isInterface() || !sink.add(iface)) {
            return;
        }
        for (Class<?> parent : iface.getInterfaces()) {
            collectInterfaceHierarchy(parent, sink);
        }
    }

    private static Map<String, String> collectSingleFilterRelations(Class<?> filterDtoClass) {
        Map<String, String> relations = new LinkedHashMap<>();
        Class<?> current = filterDtoClass;
        while (current != null && current != Object.class && current != Record.class) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                    continue;
                }
                Filterable filterable = AnnotatedElementUtils.findMergedAnnotation(field, Filterable.class);
                if (filterable == null) {
                    continue;
                }
                String relation = trimToNull(filterable.relation());
                if (relation != null) {
                    relations.putIfAbsent(field.getName(), relation);
                } else if (filterable.relations().length == 1) {
                    String single = trimToNull(filterable.relations()[0]);
                    if (single != null) {
                        relations.putIfAbsent(field.getName(), single);
                    }
                }
            }
            current = current.getSuperclass();
        }
        return relations;
    }

    private static Set<String> collectDirectEntityFieldNames(Class<?> entityClass) {
        Set<String> names = new LinkedHashSet<>();
        Class<?> current = entityClass;
        while (current != null && current != Object.class) {
            for (Field field : current.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) {
                    names.add(field.getName());
                }
            }
            current = current.getSuperclass();
        }
        return names;
    }

    private static void registerWireAliases(
            SortTarget canonicalTarget,
            Set<String> wireAliases,
            Set<String> disabled,
            Map<String, SortTarget> targets
    ) {
        if (canonicalTarget == null || wireAliases == null || wireAliases.isEmpty()) {
            return;
        }
        for (String alias : wireAliases) {
            if (alias == null || disabled.contains(alias) || targets.containsKey(alias)) {
                continue;
            }
            targets.put(alias, new SortTarget(alias, canonicalTarget.jpaPaths(), canonicalTarget.requiresLeftJoin()));
        }
    }

    private static Set<String> resolveWireAliases(String propName, List<AnnotatedElement> elements) {
        Set<String> aliases = new LinkedHashSet<>();
        String explicitJsonName = null;
        for (AnnotatedElement element : elements) {
            JsonProperty jsonProp = AnnotatedElementUtils.findMergedAnnotation(element, JsonProperty.class);
            if (jsonProp != null) {
                String candidate = trimToNull(jsonProp.value());
                if (candidate != null && !JsonProperty.USE_DEFAULT_NAME.equals(candidate)) {
                    explicitJsonName = candidate;
                    break;
                }
            }
        }
        if (explicitJsonName != null) {
            if (!explicitJsonName.equals(propName)) {
                aliases.add(explicitJsonName);
            }
            return aliases;
        }
        // Standard Jackson legacy getter mangling (e.g. getPValue() -> "pvalue", getQValueFdr() -> "qvalueFdr")
        for (AnnotatedElement element : elements) {
            if (element instanceof Method method) {
                String mangled = extractJacksonMangledGetterName(method);
                if (mangled != null && !mangled.equals(propName)) {
                    aliases.add(mangled);
                }
            }
        }
        return aliases;
    }

    private static String extractJacksonMangledGetterName(Method method) {
        String name = method.getName();
        if ("getClass".equals(name)) {
            return null;
        }
        int offset;
        if (name.startsWith("get") && name.length() > 3 && Character.isUpperCase(name.charAt(3))) {
            offset = 3;
        } else if (name.startsWith("is") && name.length() > 2 && Character.isUpperCase(name.charAt(2))
                && (method.getReturnType() == Boolean.TYPE || method.getReturnType() == Boolean.class)) {
            offset = 2;
        } else {
            return null;
        }
        String suffix = name.substring(offset);
        char c0 = suffix.charAt(0);
        char lc0 = Character.toLowerCase(c0);
        if (c0 == lc0) {
            return suffix;
        }
        StringBuilder sb = new StringBuilder(suffix.length());
        sb.append(lc0);
        int i = 1;
        while (i < suffix.length()) {
            char c = suffix.charAt(i);
            char lc = Character.toLowerCase(c);
            if (c == lc) {
                sb.append(suffix, i, suffix.length());
                break;
            }
            sb.append(lc);
            i++;
        }
        return sb.toString();
    }

    private static String extractGetterPropertyName(Method method, Set<String> knownFieldNames) {
        String name = method.getName();
        if ("getClass".equals(name)) {
            return null;
        }
        String suffix = null;
        if (name.startsWith("get") && name.length() > 3 && Character.isUpperCase(name.charAt(3))) {
            suffix = name.substring(3);
        } else if (name.startsWith("is") && name.length() > 2 && Character.isUpperCase(name.charAt(2))
                && (method.getReturnType() == Boolean.TYPE || method.getReturnType() == Boolean.class)) {
            suffix = name.substring(2);
        }
        if (suffix == null) {
            return null;
        }
        String lowerFirst = Character.toLowerCase(suffix.charAt(0)) + suffix.substring(1);
        if (knownFieldNames != null && knownFieldNames.contains(lowerFirst)) {
            return lowerFirst;
        }
        return Introspector.decapitalize(suffix);
    }

    private static <A extends java.lang.annotation.Annotation> A findMergedAnnotation(
            List<AnnotatedElement> elements,
            Class<A> annotationType
    ) {
        for (AnnotatedElement element : elements) {
            A found = AnnotatedElementUtils.findMergedAnnotation(element, annotationType);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
