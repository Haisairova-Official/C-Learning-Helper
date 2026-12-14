package com.cassist.practice;

import java.util.HashMap;
import java.util.Map;

/** One server clock per student/problem. Overlapping tabs contribute a union of active intervals. */
final class PracticeClock {
    enum Event { OPEN, EDIT, TICK, PAUSE }
    private static final long LEASE_MS = 30_000;
    Long firstAt, sessionAt, lastAt, endedAt;
    long totalActive, sessionActive, totalElapsed;
    final Map<String, Long> tabs;
    final int ordinaryUses;
    final boolean helpUsed;
    // Pending verdicts never add waiting time to a successful attempt.
    record Checkpoint(String submissionId,long at,long sessionAt,long totalActive,long sessionActive,long totalElapsed) {
        long duration(String mode,String crossSession) {
            boolean latest="LATEST".equals(crossSession);
            if ("ACTIVE".equals(mode)) return latest ? sessionActive : totalActive;
            return latest ? at-sessionAt : totalElapsed;
        }
    }
    Checkpoint pending;

    PracticeClock(Long firstAt, Long sessionAt, Long lastAt, Long endedAt, long totalActive,
            long sessionActive, long totalElapsed, Map<String,Long> tabs, int ordinaryUses, boolean helpUsed) {
        this.firstAt = firstAt;
        this.sessionAt = sessionAt;
        this.lastAt = lastAt;
        this.endedAt = endedAt;
        this.totalActive = totalActive;
        this.sessionActive = sessionActive;
        this.totalElapsed = totalElapsed;
        this.tabs = new HashMap<>(tabs);
        this.ordinaryUses = ordinaryUses;
        this.helpUsed = helpUsed;
    }

    void advance(long now) {
        now = monotonic(now);
        if (firstAt != null && endedAt == null && lastAt != null) {
            long coveredUntil = tabs.values().stream().mapToLong(Long::longValue).max().orElse(lastAt);
            long active = Math.max(0, Math.min(now, coveredUntil) - lastAt);
            totalActive += active;
            sessionActive += active;
            totalElapsed += now - lastAt;
        }
        final long cutoff = now;
        tabs.values().removeIf(expiry -> expiry < cutoff);
        lastAt = now;
    }

    void pulse(Event event, String tab, long now, String startRule) {
        boolean known = tabs.containsKey(tab);
        advance(now);
        if (event == Event.PAUSE) {
            tabs.remove(tab);
            return;
        }
        boolean canStart = event == Event.EDIT || (event == Event.OPEN && "OPEN".equals(startRule));
        if (!canStart && !known && tabs.isEmpty()) return;
        if (event == Event.TICK && !known) return;
        if (!tabs.containsKey(tab) && tabs.size() >= 32) return;
        if (event == Event.EDIT || (event == Event.OPEN && !known)) pending = null;
        if (tabs.isEmpty()) {
            if (firstAt == null) firstAt = lastAt;
            sessionAt = lastAt;
            sessionActive = 0;
            endedAt = null;
        }
        tabs.put(tab, lastAt + LEASE_MS);
    }

    void submit(String id,String timingEnd) {
        if ("SUBMIT".equals(timingEnd)) {
            pending = null;
            stop();
        } else if (firstAt != null && endedAt == null) {
            var previous = pending;
            if (previous == null) {
                pending = new Checkpoint(id,lastAt,sessionAt,totalActive,sessionActive,totalElapsed);
            } else {
                pending = new Checkpoint(id,previous.at(),previous.sessionAt(),previous.totalActive(),
                        previous.sessionActive(),previous.totalElapsed());
            }
        }
    }

    boolean finish(String id,boolean accepted) {
        if (pending == null || !pending.submissionId().equals(id)) return false;
        if (accepted) {
            endedAt = pending.at();
            sessionAt = pending.sessionAt();
            totalActive = pending.totalActive();
            sessionActive = pending.sessionActive();
            totalElapsed = pending.totalElapsed();
            tabs.clear();
        }
        pending = null;
        return true;
    }

    private void stop() {
        if (firstAt == null || endedAt != null) return;
        endedAt = lastAt;
        tabs.clear();
    }

    Long duration(String mode, String crossSession) {
        if (firstAt == null) return null;
        if (pending != null) return pending.duration(mode,crossSession);
        boolean latest = "LATEST".equals(crossSession);
        if ("ACTIVE".equals(mode)) return latest ? sessionActive : totalActive;
        return latest ? (endedAt == null ? lastAt : endedAt) - sessionAt : totalElapsed;
    }

    boolean eligible(String mode, String crossSession) {
        Long duration = duration(mode, crossSession);
        return ordinaryUses > 5 && duration != null && duration > 300_000;
    }

    private long monotonic(long now) { return lastAt == null ? now : Math.max(now, lastAt); }
}
