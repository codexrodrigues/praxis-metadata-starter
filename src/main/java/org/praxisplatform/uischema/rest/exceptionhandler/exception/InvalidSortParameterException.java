package org.praxisplatform.uischema.rest.exceptionhandler.exception;

/**
 * Thrown when a client requests collection sorting on a property that is not
 * supported, not mapped to a sortable persistent attribute, or explicitly marked
 * {@code sortable = false} for the target resource.
 *
 * <p>Mapped by {@link org.praxisplatform.uischema.rest.exceptionhandler.GlobalExceptionHandler}
 * to HTTP {@code 400 Bad Request} with error code {@code INVALID_SORT_FIELD} without
 * leaking internal entity class names or SQL details.</p>
 */
public class InvalidSortParameterException extends RuntimeException {

    private final String propertyName;
    private final String resourceKey;

    public InvalidSortParameterException(String propertyName, String resourceKey) {
        super(buildPublicMessage(propertyName));
        this.propertyName = propertyName;
        this.resourceKey = resourceKey;
    }

    public InvalidSortParameterException(String propertyName, String resourceKey, Throwable cause) {
        super(buildPublicMessage(propertyName), cause);
        this.propertyName = propertyName;
        this.resourceKey = resourceKey;
    }

    public InvalidSortParameterException(String propertyName, String resourceKey, String publicMessage) {
        super(publicMessage != null && !publicMessage.isBlank() ? publicMessage : buildPublicMessage(propertyName));
        this.propertyName = propertyName;
        this.resourceKey = resourceKey;
    }

    public String getPropertyName() {
        return propertyName;
    }

    public String getResourceKey() {
        return resourceKey;
    }

    private static String buildPublicMessage(String propertyName) {
        String safeName = sanitizePropertyName(propertyName);
        if (safeName == null) {
            return "Sort property is not supported for this resource.";
        }
        return "Sort property '" + safeName + "' is not supported for this resource.";
    }

    public static String sanitizePropertyName(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String sanitized = trimmed.replaceAll("[^a-zA-Z0-9_.-]", "");
        if (sanitized.isEmpty()) {
            return null;
        }
        return sanitized.length() > 120 ? sanitized.substring(0, 120) : sanitized;
    }
}
