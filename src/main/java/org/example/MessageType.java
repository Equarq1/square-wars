package org.example;

public enum MessageType {
    ROOM,
    READY,
    MOVE,
    END,
    CHAT_MESSAGE,
    CHAT_BROADCAST;

    public static MessageType fromLine(String line) {
        if (line == null || line.isEmpty()) {
            return null;
        }
        String prefix = line.contains(":") ? line.substring(0, line.indexOf(':')) : line;
        for (MessageType type : values()) {
            if (type.name().equals(prefix)) {
                return type;
            }
        }
        return null;
    }
}
