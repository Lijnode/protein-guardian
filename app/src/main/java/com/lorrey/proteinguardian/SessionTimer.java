package com.lorrey.proteinguardian;

final class SessionTimer {
    static final long MIN_SEGMENT_MILLIS = 1000;

    enum State { IDLE, RUNNING, PAUSED, REVIEW }
    State state = State.IDLE;
    String date;
    String id;
    long total;
    long longest;
    long lastSegment;
    int pauses;
    boolean interrupted;
    private long started;

    void start(long now, String today, String recordId) {
        if (state == State.IDLE) {
            date = today;
            id = recordId;
        } else if (state != State.PAUSED) {
            return;
        }
        started = now;
        interrupted = false;
        state = State.RUNNING;
    }

    long segment(long now) {
        return state == State.RUNNING ? Math.max(0, now - started) : 0;
    }

    void pause(long now) {
        if (state != State.RUNNING) return;
        lastSegment = settle(now);
        state = State.PAUSED;
        pauses++;
    }

    boolean finish(long now) {
        if (state != State.RUNNING && state != State.PAUSED) return false;
        if (Math.max(longest, segment(now)) < MIN_SEGMENT_MILLIS) return false;
        settle(now);
        state = State.REVIEW;
        return true;
    }

    private long settle(long now) {
        long duration = segment(now);
        total += duration;
        longest = Math.max(longest, duration);
        return duration;
    }
}
