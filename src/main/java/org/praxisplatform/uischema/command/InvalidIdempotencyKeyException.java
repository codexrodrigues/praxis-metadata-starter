package org.praxisplatform.uischema.command;

/**
 * Client-supplied {@code Idempotency-Key} rejected at the HTTP boundary, before any receipt lookup,
 * authorization or mutation. Mapped to {@code 400 Bad Request}; the message never echoes the received key.
 */
public final class InvalidIdempotencyKeyException extends IllegalArgumentException {

    public static final String CODE = "INVALID_IDEMPOTENCY_KEY";

    private InvalidIdempotencyKeyException(String message) {
        super(message);
    }

    /** Accepts an absent key ({@code null}); rejects a blank key or one the receipt identity cannot hold. */
    public static void requireValidOrAbsent(String idempotencyKey) {
        if (idempotencyKey == null) {
            return;
        }
        if (idempotencyKey.isBlank()) {
            throw new InvalidIdempotencyKeyException("Idempotency-Key must not be blank.");
        }
        if (idempotencyKey.length() > ResourceCommandIdempotencyStore.MAX_KEY_LENGTH) {
            throw new InvalidIdempotencyKeyException("Idempotency-Key must not exceed "
                    + ResourceCommandIdempotencyStore.MAX_KEY_LENGTH + " characters.");
        }
    }
}
