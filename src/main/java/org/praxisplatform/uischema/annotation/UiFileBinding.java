package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara o vinculo de um campo de DTO com metadados e operacoes de arquivo,
 * projetado em {@code x-ui.fileBinding}.
 *
 * @since 8.0.0
 */
@Documented
@Target({
        ElementType.FIELD,
        ElementType.METHOD,
        ElementType.RECORD_COMPONENT,
        ElementType.ANNOTATION_TYPE
})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiFileBinding {

    /**
     * Campo irmao do DTO que armazena o identificador do arquivo (quando diferente do campo anotado).
     */
    String fileIdField() default "";

    /**
     * Campo irmao do DTO que armazena o nome original do arquivo.
     */
    String fileNameField() default "";

    /**
     * Campo irmao do DTO que armazena o MIME type do arquivo.
     */
    String mimeTypeField() default "";

    /**
     * Campo irmao do DTO que armazena o tamanho do arquivo em bytes.
     */
    String fileSizeField() default "";

    /**
     * Endpoint canonico de upload de arquivo (ex.: {@code "/api/files/upload"}).
     */
    String uploadEndpoint() default "";

    /**
     * Template de endpoint canonico de download (ex.: {@code "/api/files/{fileId}/content"}).
     */
    String downloadEndpointTemplate() default "";

    /**
     * Lista opcional de MIME types aceitos.
     */
    String[] acceptedMimeTypes() default {};

    /**
     * Tamanho maximo permitido em bytes ({@code -1} omite).
     */
    long maxFileSizeBytes() default -1L;

    /**
     * Modo de pre-visualizacao inline do arquivo vinculado ({@code avatar}, {@code image} ou {@code document}).
     */
    FilePreviewMode previewMode() default FilePreviewMode.AUTO;

    /**
     * Formato de valor vinculado ao campo ({@code id}, {@code metadata}, {@code id[]} ou {@code metadata[]}).
     * Quando {@link FileValueMode#AUTO} em campo {@code String}, resolve automaticamente para {@code "id"}.
     */
    FileValueMode valueMode() default FileValueMode.AUTO;

    /**
     * Estrategia de staging do upload ({@code on-select} ou {@code on-submit}).
     */
    FileStagingMode stagingMode() default FileStagingMode.AUTO;
}
