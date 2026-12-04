package org.praxisplatform.uischema.authoring;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Acesso programatico ao contrato canonico {@code x-ui-field.schema.json} empacotado
 * no classpath em {@value #CLASSPATH_RESOURCE}.
 *
 * <p>Permite que hosts consumidores validem os mapas {@code x-ui} publicados pelos seus DTOs
 * contra a especificacao oficial sem copiar arquivos do starter nem manter listas paralelas.</p>
 *
 * @since 8.0.0
 */
public final class XUiFieldSchemaRegistry {

    /** Caminho canonico do schema de campo no classpath do starter. */
    public static final String CLASSPATH_RESOURCE = "META-INF/praxis/spec/x-ui-field.schema.json";

    private static final String CUSTOM_KEY_PREFIX = "custom.";
    private static final ObjectMapper DEFAULT_MAPPER = new ObjectMapper();
    private static volatile Set<String> cachedAllowedTopLevelKeys;

    private XUiFieldSchemaRegistry() {
    }

    /**
     * Abre um fluxo de leitura para {@value #CLASSPATH_RESOURCE} no classpath.
     *
     * @return fluxo aberto do schema canonico (o chamador e responsavel por fecha-lo)
     * @throws IllegalStateException se o recurso nao estiver empacotado no classpath
     */
    public static InputStream openSchemaStream() {
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        InputStream stream = contextLoader != null ? contextLoader.getResourceAsStream(CLASSPATH_RESOURCE) : null;
        if (stream == null) {
            stream = XUiFieldSchemaRegistry.class.getClassLoader().getResourceAsStream(CLASSPATH_RESOURCE);
        }
        if (stream == null) {
            throw new IllegalStateException(
                    "Canonical x-ui field schema resource not found on classpath: " + CLASSPATH_RESOURCE);
        }
        return stream;
    }

    /**
     * Carrega a arvore JSON de {@value #CLASSPATH_RESOURCE}.
     *
     * @param mapper instancia de {@link ObjectMapper} usada para desserializar o schema
     * @return no raiz do JSON Schema
     */
    public static JsonNode loadSchema(ObjectMapper mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        try (InputStream stream = openSchemaStream()) {
            return mapper.readTree(stream);
        } catch (IOException ex) {
            throw new IllegalStateException(
                    "Failed to read canonical x-ui field schema from classpath: " + CLASSPATH_RESOURCE, ex);
        }
    }

    /**
     * Retorna o conjunto imutavel de chaves de topo declaradas em {@code properties}
     * no contrato {@code x-ui-field.schema.json}.
     *
     * @return conjunto ordenado e imutavel de chaves oficiais {@code x-ui}
     */
    public static Set<String> allowedTopLevelKeys() {
        Set<String> cached = cachedAllowedTopLevelKeys;
        if (cached != null) {
            return cached;
        }
        JsonNode root = loadSchema(DEFAULT_MAPPER);
        JsonNode propertiesNode = root.path("properties");
        if (!propertiesNode.isObject()) {
            throw new IllegalStateException(
                    "Canonical x-ui field schema does not declare an object 'properties' node.");
        }
        Set<String> keys = new LinkedHashSet<>();
        Iterator<String> names = propertiesNode.fieldNames();
        while (names.hasNext()) {
            keys.add(names.next());
        }
        Set<String> unmodifiable = Collections.unmodifiableSet(keys);
        cachedAllowedTopLevelKeys = unmodifiable;
        return unmodifiable;
    }

    /**
     * Verifica se uma chave de topo de {@code x-ui} e permitida pelo contrato canonico
     * (presente em {@code properties} ou no namespace extensivel {@code custom.<chave>}).
     *
     * @param key nome da chave {@code x-ui}
     * @return {@code true} se a chave for aceita pelo contrato
     */
    public static boolean isAllowedTopLevelKey(String key) {
        if (key == null) {
            return false;
        }
        if (allowedTopLevelKeys().contains(key)) {
            return true;
        }
        return key.startsWith(CUSTOM_KEY_PREFIX) && key.length() > CUSTOM_KEY_PREFIX.length();
    }

    /**
     * Retorna as chaves de topo presentes em {@code xuiMap} que nao pertencem ao contrato
     * {@code x-ui-field.schema.json}, preservando ordem deterministica e lista imutavel.
     *
     * @param xuiMap mapa de propriedades {@code x-ui} emitido para um campo
     * @return lista ordenada e imutavel de chaves desconhecidas
     */
    public static List<String> findUnknownTopLevelKeys(Map<String, ?> xuiMap) {
        if (xuiMap == null || xuiMap.isEmpty()) {
            return List.of();
        }
        List<String> unknown = new ArrayList<>();
        for (String key : xuiMap.keySet()) {
            if (!isAllowedTopLevelKey(key)) {
                unknown.add(key);
            }
        }
        Collections.sort(unknown);
        return Collections.unmodifiableList(unknown);
    }
}
