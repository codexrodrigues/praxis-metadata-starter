package org.praxisplatform.uischema.schema;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.annotation.FilePreviewMode;
import org.praxisplatform.uischema.annotation.FileStagingMode;
import org.praxisplatform.uischema.annotation.FileValueMode;
import org.praxisplatform.uischema.annotation.UiBoolean;
import org.praxisplatform.uischema.annotation.UiFileAttachment;
import org.praxisplatform.uischema.annotation.UiFileBinding;
import org.praxisplatform.uischema.extension.CustomOpenApiResolver;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.util.OpenApiUiUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class UiFileBindingContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @SuppressWarnings("unchecked")
    void emitsPreviewValueAndStagingModesAndResolvesAutoValueModeOnStringBindings() throws Exception {
        ModelConverters converters = new ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(objectMapper));
        Schema<?> schema = converters.resolveAsResolvedSchema(
                new AnnotatedType(PersonDocumentDTO.class).resolveAsRef(false)
        ).schema;

        JsonSchema fieldSchema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(objectMapper.readTree(Files.readString(resolveProjectFile("docs/spec/x-ui-field.schema.json"))));

        // 1. String + @UiFileAttachment + @UiFileBinding with explicit modes
        Map<String, Object> photoXui = getXui(schema.getProperties().get("photoFileId"));
        Map<String, Object> photoAttachment = (Map<String, Object>) photoXui.get("fileAttachment");
        Map<String, Object> photoBinding = (Map<String, Object>) photoXui.get("fileBinding");
        assertNotNull(photoAttachment);
        assertEquals("avatar", photoAttachment.get("previewMode"));
        assertEquals("id", photoAttachment.get("valueMode"));
        assertEquals("on-submit", photoAttachment.get("stagingMode"));
        assertNotNull(photoBinding);
        assertEquals("avatar", photoBinding.get("previewMode"));
        assertEquals("id", photoBinding.get("valueMode"));
        assertEquals("on-submit", photoBinding.get("stagingMode"));
        assertEquals("/api/people/{id}/photo/content", photoBinding.get("downloadEndpointTemplate"));
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(photoXui)).isEmpty());

        // 2. String + @UiFileBinding with valueMode=AUTO resolves to "id" automatically
        Map<String, Object> autoStringXui = getXui(schema.getProperties().get("documentFileId"));
        Map<String, Object> autoStringBinding = (Map<String, Object>) autoStringXui.get("fileBinding");
        assertNotNull(autoStringBinding);
        assertEquals("id", autoStringBinding.get("valueMode"));
        assertEquals("document", autoStringBinding.get("previewMode"));
        assertEquals("on-select", autoStringBinding.get("stagingMode"));
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(autoStringXui)).isEmpty());

        // 3. String + bare @UiFileBinding (all defaults) still resolves valueMode="id"
        Map<String, Object> bareStringXui = getXui(schema.getProperties().get("bareBoundFileId"));
        Map<String, Object> bareStringBinding = (Map<String, Object>) bareStringXui.get("fileBinding");
        assertNotNull(bareStringBinding);
        assertEquals("id", bareStringBinding.get("valueMode"));
        assertFalse(bareStringBinding.containsKey("previewMode"));
        assertFalse(bareStringBinding.containsKey("stagingMode"));
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(bareStringXui)).isEmpty());

        // 4. Explicit valueMode=METADATA on String is never overwritten by AUTO
        Map<String, Object> explicitMetaXui = getXui(schema.getProperties().get("metadataBoundField"));
        Map<String, Object> explicitMetaBinding = (Map<String, Object>) explicitMetaXui.get("fileBinding");
        assertNotNull(explicitMetaBinding);
        assertEquals("metadata", explicitMetaBinding.get("valueMode"));
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(explicitMetaXui)).isEmpty());

        // 5. Non-String (List<String>) with valueMode=AUTO does not force scalar "id"; explicit ID_LIST / METADATA_LIST work
        Map<String, Object> autoListXui = getXui(schema.getProperties().get("attachmentListAuto"));
        Map<String, Object> autoListBinding = (Map<String, Object>) autoListXui.get("fileBinding");
        assertNotNull(autoListBinding);
        assertFalse(autoListBinding.containsKey("valueMode"));
        assertEquals("image", autoListBinding.get("previewMode"));
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(autoListXui)).isEmpty());

        Map<String, Object> explicitListXui = getXui(schema.getProperties().get("attachmentIds"));
        Map<String, Object> explicitListAttachment = (Map<String, Object>) explicitListXui.get("fileAttachment");
        assertNotNull(explicitListAttachment);
        assertEquals("id[]", explicitListAttachment.get("valueMode"));
        assertEquals("document", explicitListAttachment.get("previewMode"));
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(explicitListXui)).isEmpty());

        // 6. Class-level @UiFileAttachment emits previewMode, valueMode, stagingMode
        Map<String, Object> classXui = getXui(schema);
        Map<String, Object> classAttachment = (Map<String, Object>) classXui.get("fileAttachment");
        assertNotNull(classAttachment);
        assertEquals("document", classAttachment.get("previewMode"));
        assertEquals("id", classAttachment.get("valueMode"));
        assertEquals("on-submit", classAttachment.get("stagingMode"));
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(classXui)).isEmpty());

        // 7. @UiFileBinding without @UISchema on String and UUID fields still resolves valueMode="id"
        Map<String, Object> noUiSchemaStringBinding = (Map<String, Object>) getXui(
                schema.getProperties().get("bindingOnlyFileId")).get("fileBinding");
        assertNotNull(noUiSchemaStringBinding);
        assertEquals("id", noUiSchemaStringBinding.get("valueMode"));
        assertEquals("document", noUiSchemaStringBinding.get("previewMode"));

        Map<String, Object> uuidBinding = (Map<String, Object>) getXui(
                schema.getProperties().get("uuidFileId")).get("fileBinding");
        assertNotNull(uuidBinding);
        assertEquals("id", uuidBinding.get("valueMode"));

        // 8. Plain sibling text/metadata fields containing "file"/"arquivo"/"foto"/"profile" are NOT heuristically coerced to FILE_UPLOAD
        for (String plainField : List.of("nomeArquivoOriginal", "fileName", "profile", "fotoFileId", "fotoDescricao")) {
            Map<String, Object> xui = getXui(schema.getProperties().get(plainField));
            assertNotEquals(
                    FieldControlType.FILE_UPLOAD.getValue(),
                    xui.get(FieldConfigProperties.CONTROL_TYPE.getValue()),
                    "Field '" + plainField + "' must not be heuristically inferred as FILE_UPLOAD"
            );
        }
    }

    @Test
    void specExamplesMatchXUiFieldSchema() throws Exception {
        JsonSchema fieldSchema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(objectMapper.readTree(Files.readString(resolveProjectFile("docs/spec/x-ui-field.schema.json"))));

        JsonNode valid = objectMapper.readTree(Files.readString(
                resolveProjectFile("docs/spec/examples/x-ui-field-file-binding.valid.json")));
        JsonNode invalid = objectMapper.readTree(Files.readString(
                resolveProjectFile("docs/spec/examples/x-ui-field-file-binding.invalid.json")));

        assertTrue(fieldSchema.validate(valid).isEmpty(), "valid file binding example must pass x-ui-field.schema.json");
        assertFalse(fieldSchema.validate(invalid).isEmpty(), "invalid file binding example must fail x-ui-field.schema.json");
    }

    @Test
    void openApiUiUtilsAvoidsHeuristicFileUploadInferenceWhileKeepingBinaryFormats() {
        for (String fieldName : List.of(
                "fileName", "nomeArquivoOriginal", "fileSize", "fileId",
                "foto", "fotoFileId", "imagem", "image", "photo", "arquivo", "file",
                "profile", "userProfile", "photoCredits"
        )) {
            assertNotEquals(
                    FieldControlType.FILE_UPLOAD.getValue(),
                    OpenApiUiUtils.determineSmartControlTypeByFieldName(fieldName),
                    "Field name '" + fieldName + "' must not infer FILE_UPLOAD heuristically"
            );
            assertEquals(
                    FieldControlType.INPUT.getValue(),
                    OpenApiUiUtils.determineEffectiveControlType("string", null, false, 120, false, null, null, false, fieldName)
            );
        }

        // OpenAPI binary/byte formats still legitimately resolve to FILE_UPLOAD
        assertEquals(
                FieldControlType.FILE_UPLOAD.getValue(),
                OpenApiUiUtils.determineBasicControlType("string", "binary", false, null, false, false)
        );
        assertEquals(
                FieldControlType.FILE_UPLOAD.getValue(),
                OpenApiUiUtils.determineBasicControlType("string", "byte", false, null, false, false)
        );
    }

    @Test
    void fileEnumsParseWireValuesDeterministically() {
        assertEquals(Optional.of(FilePreviewMode.AVATAR), FilePreviewMode.fromWireValue("avatar"));
        assertEquals(Optional.of(FilePreviewMode.IMAGE), FilePreviewMode.fromWireValue("IMAGE"));
        assertEquals(Optional.of(FilePreviewMode.DOCUMENT), FilePreviewMode.fromWireValue(" document "));
        assertEquals(Optional.empty(), FilePreviewMode.fromWireValue("thumbnail"));
        assertEquals(Optional.empty(), FilePreviewMode.fromWireValue(""));
        assertEquals(Optional.empty(), FilePreviewMode.fromWireValue(null));
        assertFalse(FilePreviewMode.AUTO.isExplicit());

        assertEquals(Optional.of(FileValueMode.ID), FileValueMode.fromWireValue("id"));
        assertEquals(Optional.of(FileValueMode.METADATA), FileValueMode.fromWireValue("metadata"));
        assertEquals(Optional.of(FileValueMode.ID_LIST), FileValueMode.fromWireValue("id[]"));
        assertEquals(Optional.of(FileValueMode.METADATA_LIST), FileValueMode.fromWireValue("metadata[]"));
        assertEquals(Optional.empty(), FileValueMode.fromWireValue("blob"));
        assertFalse(FileValueMode.AUTO.isExplicit());

        assertEquals(Optional.of(FileStagingMode.ON_SELECT), FileStagingMode.fromWireValue("on-select"));
        assertEquals(Optional.of(FileStagingMode.ON_SUBMIT), FileStagingMode.fromWireValue("ON-SUBMIT"));
        assertEquals(Optional.empty(), FileStagingMode.fromWireValue("immediate"));
        assertFalse(FileStagingMode.AUTO.isExplicit());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> getXui(Schema<?> property) {
        assertNotNull(property);
        assertNotNull(property.getExtensions());
        return (Map<String, Object>) property.getExtensions().get("x-ui");
    }

    private static Path resolveProjectFile(String relativePath) {
        for (Path base : List.of(Path.of(""), Path.of(".."))) {
            Path direct = base.resolve(relativePath).normalize();
            if (Files.exists(direct)) {
                return direct;
            }
        }
        throw new IllegalStateException("Unable to locate project file: " + relativePath);
    }

    @UiFileAttachment(
            resourcePath = "/api/files",
            category = "person-documents",
            previewMode = FilePreviewMode.DOCUMENT,
            valueMode = FileValueMode.ID,
            stagingMode = FileStagingMode.ON_SUBMIT
    )
    static class PersonDocumentDTO {
        @UISchema(label = "Foto", type = FieldDataType.TEXT, controlType = FieldControlType.FILE_UPLOAD)
        @UiFileAttachment(
                resourcePath = "/api/files",
                category = "profile-photo",
                acceptedMimeTypes = {"image/jpeg", "image/png"},
                maxFileSizeBytes = 2_097_152L,
                maxFiles = 1,
                multiple = UiBoolean.FALSE,
                allowPreview = UiBoolean.TRUE,
                previewMode = FilePreviewMode.AVATAR,
                valueMode = FileValueMode.ID,
                stagingMode = FileStagingMode.ON_SUBMIT
        )
        @UiFileBinding(
                fileIdField = "photoFileId",
                uploadEndpoint = "/api/files/upload",
                downloadEndpointTemplate = "/api/people/{id}/photo/content",
                previewMode = FilePreviewMode.AVATAR,
                valueMode = FileValueMode.ID,
                stagingMode = FileStagingMode.ON_SUBMIT
        )
        private String photoFileId;

        @UISchema(label = "Documento", type = FieldDataType.TEXT, controlType = FieldControlType.FILE_UPLOAD)
        @UiFileBinding(
                fileNameField = "nomeArquivoOriginal",
                uploadEndpoint = "/api/files/upload",
                downloadEndpointTemplate = "/api/documents/{id}/content",
                previewMode = FilePreviewMode.DOCUMENT,
                stagingMode = FileStagingMode.ON_SELECT
        )
        private String documentFileId;

        @UISchema(label = "Arquivo simples", type = FieldDataType.TEXT, controlType = FieldControlType.FILE_UPLOAD)
        @UiFileBinding
        private String bareBoundFileId;

        @UISchema(label = "Metadados", type = FieldDataType.TEXT, controlType = FieldControlType.FILE_UPLOAD)
        @UiFileBinding(uploadEndpoint = "/api/files/upload", valueMode = FileValueMode.METADATA)
        private String metadataBoundField;

        @UISchema(label = "Galeria", type = FieldDataType.FILE, controlType = FieldControlType.FILE_UPLOAD)
        @UiFileBinding(uploadEndpoint = "/api/files/upload", previewMode = FilePreviewMode.IMAGE)
        private List<String> attachmentListAuto;

        @UISchema(label = "Anexos", type = FieldDataType.FILE, controlType = FieldControlType.FILE_UPLOAD)
        @UiFileAttachment(
                resourcePath = "/api/files",
                previewMode = FilePreviewMode.DOCUMENT,
                valueMode = FileValueMode.ID_LIST,
                stagingMode = FileStagingMode.ON_SELECT
        )
        private List<String> attachmentIds;

        @UiFileBinding(uploadEndpoint = "/api/files/upload", previewMode = FilePreviewMode.DOCUMENT)
        private String bindingOnlyFileId;

        @UiFileBinding(uploadEndpoint = "/api/files/upload")
        private UUID uuidFileId;

        @UISchema(label = "Nome do arquivo")
        private String nomeArquivoOriginal;
        @UISchema(label = "File name")
        private String fileName;
        @UISchema(label = "Perfil")
        private String profile;
        @UISchema(label = "Identificador da foto")
        private String fotoFileId;
        @UISchema(label = "Descricao da foto")
        private String fotoDescricao;

        public String getPhotoFileId() { return photoFileId; }
        public String getDocumentFileId() { return documentFileId; }
        public String getBareBoundFileId() { return bareBoundFileId; }
        public String getMetadataBoundField() { return metadataBoundField; }
        public List<String> getAttachmentListAuto() { return attachmentListAuto; }
        public List<String> getAttachmentIds() { return attachmentIds; }
        public String getBindingOnlyFileId() { return bindingOnlyFileId; }
        public UUID getUuidFileId() { return uuidFileId; }
        public String getNomeArquivoOriginal() { return nomeArquivoOriginal; }
        public String getFileName() { return fileName; }
        public String getProfile() { return profile; }
        public String getFotoFileId() { return fotoFileId; }
        public String getFotoDescricao() { return fotoDescricao; }
    }
}
