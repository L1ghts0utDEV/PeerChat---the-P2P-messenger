package peerchat.chat;

import peerchat.db.StoredMessage;

import java.util.concurrent.CompletableFuture;

/**
 * Returned when a message is sent. The message is saved and can be shown at once (status PENDING);
 * the report completes when delivery has been tried, and never fails with an exception.
 */
public record SendHandle(StoredMessage message, CompletableFuture<DeliveryReport> report) {
}
