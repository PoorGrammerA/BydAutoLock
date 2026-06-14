package com.poorgrammera.bydautolock.log;

public class LogEntry {
    private final long id;
    private final long timestamp;
    private final String tag;
    private final String message;

    public LogEntry(long id, long timestamp, String tag, String message) {
        this.id = id;
        this.timestamp = timestamp;
        this.tag = tag;
        this.message = message;
    }

    public long getId() {
        return id;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public String getTag() {
        return tag;
    }

    public String getMessage() {
        return message;
    }
}
