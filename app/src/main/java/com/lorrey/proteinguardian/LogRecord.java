package com.lorrey.proteinguardian;

import org.json.JSONArray;
import org.json.JSONException;

record LogRecord(String id, String date, long total, long longest, int pauses,
                 String feeling, String source, long created, long updated, boolean edited) {
    String feelingLabel() {
        return switch (feeling) {
            case "DIFFICULT" -> "较难";
            case "NORMAL" -> "一般";
            case "GOOD" -> "较好";
            default -> throw new IllegalArgumentException("Unknown control level");
        };
    }

    String encode() {
        return new JSONArray().put(id).put(date).put(total).put(longest).put(pauses)
                .put(feeling).put(source).put(created).put(updated).put(edited).toString();
    }

    static LogRecord decode(String value) throws JSONException {
        JSONArray a = new JSONArray(value);
        return new LogRecord(a.getString(0), a.getString(1), a.getLong(2), a.getLong(3),
                a.getInt(4), a.getString(5), a.getString(6), a.getLong(7), a.getLong(8),
                a.getBoolean(9));
    }
}
