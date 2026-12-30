package org.praxisplatform.uischema.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declara metadados de anexo de arquivos em nivel de recurso/DTO ou propriedade,
 * projetados em {@code x-ui.fileAttachment}.
 *
 * @since 8.0.0
 */
@Documented
@Target({
        ElementType.TYPE,
        ElementType.FIELD,
        ElementType.METHOD,
        ElementType.RECORD_COMPONENT,
        ElementType.ANNOTATION_TYPE
})
@Retention(RetentionPolicy.RUNTIME)
public @interface UiFileAttachment {

    /**
     * Caminho canonico do recurso/endpoint responsavel pelos anexos (ex.: {@code "/api/files"}).
     */
    String resourcePath() default "";

    /**
     * Categoria logica opcional do anexo (ex.: {@code "supporting-document"}).
     */
    String category() default "";

    /**
     * Lista opcional de MIME types aceitos (ex.: {@code {"application/pdf", "image/png"}}).
     */
    String[] acceptedMimeTypes() default {};

    /**
     * Tamanho maximo permitido por arquivo em bytes ({@code -1} omite).
     */
    long maxFileSizeBytes() default -1L;

    /**
     * Quantidade maxima de arquivos permitidos ({@code -1} omite).
     */
    int maxFiles() default -1;

    /**
     * Indica se multiplos anexos sao aceitos.
     */
    UiBoolean multiple() default UiBoolean.AUTO;

    /**
     * Indica se pre-visualizacao inline e suportada.
     */
    UiBoolean allowPreview() default UiBoolean.AUTO;

    /**
     * Indica se download direto e suportado.
     */
    UiBoolean allowDownload() default UiBoolean.AUTO;

    /**
     * Indica se remocao de anexos e permitida.
     */
    UiBoolean allowDelete() default UiBoolean.AUTO;

    /**
     * Modo de pre-visualizacao inline do anexo ({@code avatar}, {@code image} ou {@code document}).
     */
    FilePreviewMode previewMode() default FilePreviewMode.AUTO;

    /**
     * Formato de valor esperado pelo controle consumidor ({@code id}, {@code metadata}, {@code id[]} ou {@code metadata[]}).
     */
    FileValueMode valueMode() default FileValueMode.AUTO;

    /**
     * Estrategia de staging do upload ({@code on-select} ou {@code on-submit}).
     */
    FileStagingMode stagingMode() default FileStagingMode.AUTO;
}
