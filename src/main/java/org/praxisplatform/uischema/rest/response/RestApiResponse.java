package org.praxisplatform.uischema.rest.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.hateoas.Links;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Envelope padrao de resposta da API Praxis.
 *
 * <p>
 * Este tipo unifica a forma de expor sucesso, falha, links HATEOAS e erros estruturados na
 * superficie HTTP da plataforma. Controllers base e endpoints documentais o usam como contrato
 * padrao para evitar formatos heterogeneos entre modulos e recursos.
 * </p>
 *
 * <p>
 * Em respostas bem-sucedidas, o campo {@code data} carrega o payload principal, o campo opcional
 * {@code _fieldAccess} transporta restricoes condicionais ou row-level por campo (totalmente
 * omitido na serializacao quando nulo ou vazio) e o campo {@code _links} expoe affordances HATEOAS
 * quando habilitadas. Em respostas de falha, o envelope pode trazer mensagem resumida e uma lista
 * de {@link CustomProblemDetail}.
 * </p>
 *
 * <p>
 * Este envelope e a representacao canonica usada pelas bases resource-oriented do starter.
 * Quando um endpoint precisa devolver listas, itens ou estatisticas, o payload principal continua
 * dentro de {@code data}; o envelope nao deve ser reinterpretado como uma segunda fonte de
 * verdade para schema ou semantica do recurso.
 * </p>
 *
 * @param <T> tipo do payload da resposta
 * @since 1.0.0
 */
@Data
@Builder
@NoArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RestApiResponse<T> {

    private String status;
    private String message;
    private T data;
    @JsonProperty("_fieldAccess")
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private Map<String, Object> fieldAccess;
    @JsonProperty("_links")
    private RestApiLinks links;
    private List<CustomProblemDetail> errors;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss")
    @Builder.Default
    private LocalDateTime timestamp = LocalDateTime.now();

    public RestApiResponse(
            String status,
            String message,
            T data,
            RestApiLinks links,
            List<CustomProblemDetail> errors,
            LocalDateTime timestamp
    ) {
        this(status, message, data, null, links, errors, timestamp);
    }

    public RestApiResponse(
            String status,
            String message,
            T data,
            Map<String, Object> fieldAccess,
            RestApiLinks links,
            List<CustomProblemDetail> errors,
            LocalDateTime timestamp
    ) {
        this.status = status;
        this.message = message;
        this.data = data;
        this.fieldAccess = normalizeFieldAccess(fieldAccess);
        this.links = links;
        this.errors = errors;
        this.timestamp = timestamp;
    }

    public void setFieldAccess(Map<String, Object> fieldAccess) {
        this.fieldAccess = normalizeFieldAccess(fieldAccess);
    }

    /**
     * Cria um envelope de sucesso para o payload informado.
     *
     * @param data corpo principal da resposta
     * @param links links HATEOAS, quando aplicavel
     * @return envelope de sucesso preenchido
     */
    public static <T> RestApiResponse<T> success(T data, Links links) {
        return RestApiResponse.<T>builder()
                .status(RestApiResponseStatus.SUCCESS)
                .message("Request processed successfully.")
                .data(data)
                .links(RestApiLinks.from(links))
                .timestamp(LocalDateTime.now())
                .build();
    }

    /**
     * Cria um envelope de sucesso incluindo projecao row-level opcional {@code _fieldAccess}.
     *
     * @param data corpo principal da resposta
     * @param links links HATEOAS, quando aplicavel
     * @param fieldAccess projecao row-level por campo (omitida quando nula ou vazia)
     * @return envelope de sucesso preenchido
     */
    public static <T> RestApiResponse<T> success(T data, Links links, Map<String, ?> fieldAccess) {
        return RestApiResponse.<T>builder()
                .status(RestApiResponseStatus.SUCCESS)
                .message("Request processed successfully.")
                .data(data)
                .fieldAccess(fieldAccess)
                .links(RestApiLinks.from(links))
                .timestamp(LocalDateTime.now())
                .build();
    }

    /**
     * Retorna uma copia imutavel quanto a {@code _fieldAccess} mantendo os demais campos do envelope.
     */
    public RestApiResponse<T> withFieldAccess(Map<String, ?> fieldAccess) {
        return new RestApiResponse<>(
                this.status,
                this.message,
                this.data,
                normalizeFieldAccess(fieldAccess),
                this.links,
                this.errors,
                this.timestamp
        );
    }

    /**
     * Cria um envelope de falha com mensagem resumida e detalhes estruturados.
     *
     * @param message mensagem resumida de erro
     * @param errors lista de detalhes de problema
     * @return envelope de falha preenchido
     */
    public static <T> RestApiResponse<T> failure(String message, List<CustomProblemDetail> errors) {
        return RestApiResponse.<T>builder()
                .status(RestApiResponseStatus.FAILURE)
                .message(message)
                .errors(errors)
                .timestamp(LocalDateTime.now())
                .build();
    }

    private static Map<String, Object> normalizeFieldAccess(Map<String, ?> fieldAccess) {
        if (fieldAccess == null || fieldAccess.isEmpty()) {
            return null;
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        fieldAccess.forEach((key, value) -> {
            if (key != null && !key.isBlank() && value != null) {
                copy.put(key.trim(), value);
            }
        });
        return copy.isEmpty() ? null : Collections.unmodifiableMap(copy);
    }

    public static class RestApiResponseBuilder<T> {
        public RestApiResponseBuilder<T> fieldAccess(Map<String, ?> fieldAccess) {
            this.fieldAccess = normalizeFieldAccess(fieldAccess);
            return this;
        }
    }
}
