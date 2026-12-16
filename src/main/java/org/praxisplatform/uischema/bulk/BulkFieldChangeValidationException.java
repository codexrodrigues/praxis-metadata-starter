package org.praxisplatform.uischema.bulk;

import java.util.Objects;
import java.util.regex.Pattern;

/** Caller-supplied field changes violate the declared bulk update contract. */
public final class BulkFieldChangeValidationException extends IllegalArgumentException {

    private static final Pattern SAFE_FIELD_NAME =
            Pattern.compile("^[a-zA-Z0-9_$.\\-\\[\\]]{1,120}$");

    /** Machine-readable classification of a bulk field change contract violation. */
    public enum Reason {
        EMPTY_CHANGES("BULK_FIELD_CHANGES_REQUIRED"),
        NULL_CHANGE("BULK_FIELD_CHANGE_NULL"),
        DUPLICATE_FIELD("BULK_FIELD_DUPLICATE"),
        NOT_WRITABLE("BULK_FIELD_NOT_EDITABLE"),
        NOT_CLEARABLE("BULK_FIELD_NOT_CLEARABLE"),
        INVALID_TYPE("BULK_FIELD_INVALID_TYPE"),
        INVALID_VALUE("BULK_FIELD_INVALID_VALUE");

        private final String errorCode;

        Reason(String errorCode) {
            this.errorCode = errorCode;
        }

        public String errorCode() {
            return errorCode;
        }
    }

    private final Reason reason;
    private final String field;

    /** @param message safe description of the invalid field change */
    public BulkFieldChangeValidationException(String message) {
        this(null, null, message, null);
    }

    /**
     * @param message safe description of the invalid field change
     * @param cause private binding failure, never a public diagnostic
     */
    public BulkFieldChangeValidationException(String message, Throwable cause) {
        this(null, null, message, cause);
    }

    /**
     * @param reason structured reason code
     * @param field safe offending field path, or {@code null} when not tied to a single field
     * @param message safe description of the invalid field change
     */
    public BulkFieldChangeValidationException(Reason reason, String field, String message) {
        this(reason, field, message, null);
    }

    /**
     * @param reason structured reason code
     * @param field safe offending field path, or {@code null} when not tied to a single field
     * @param message safe description of the invalid field change
     * @param cause private binding failure, never a public diagnostic
     */
    public BulkFieldChangeValidationException(
            Reason reason,
            String field,
            String message,
            Throwable cause
    ) {
        super(Objects.requireNonNull(message, "message must not be null"), cause);
        this.reason = reason;
        this.field = sanitizeField(field);
    }

    /** Structured violation reason when supplied, or {@code null} for legacy callers. */
    public Reason reason() {
        return reason;
    }

    /** Sanitized offending field name/path when tied to a specific field, or {@code null}. */
    public String field() {
        return field;
    }

    /** Stable public error code for this field validation failure. */
    public String errorCode() {
        return reason != null ? reason.errorCode() : "BULK_TARGET_INVALID";
    }

    public static String sanitizeField(String rawField) {
        if (rawField == null) {
            return null;
        }
        String trimmed = rawField.trim();
        if (trimmed.isEmpty() || !SAFE_FIELD_NAME.matcher(trimmed).matches()) {
            return null;
        }
        return trimmed;
    }
}
