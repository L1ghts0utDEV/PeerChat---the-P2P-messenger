package peerchat.chat;

import peerchat.db.MessageStatus;

import java.util.Map;

/**
 * The outcome of sending one message.
 *
 * @param msgId   the message
 * @param status  the status now stored for it
 * @param results the result per paired device (by device ID); empty for notes to yourself
 */
public record DeliveryReport(String msgId, MessageStatus status, Map<String, DeliveryResult> results) {
}
