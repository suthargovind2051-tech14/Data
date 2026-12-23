package com.cricketcoach.core;

import java.util.Locale;
import java.util.UUID;

/** One stretch of running while batting: from the first running step to the last, turns at the crease included. */
public final class Run {
    public String id = UUID.randomUUID().toString(), sessionId = "";
    /** wall clock at the first step */
    public long timeMs;
    public long durationMs;
    public int steps;
    public double distanceM, avgKmh, topKmh;
    /** speed and distance come from the watch's own GPS; otherwise they are worked out from step rate and height */
    public boolean gps;
    /** times the runner turned right round without stopping */
    public int turns;
    /** the ball that was hit just before, if there was one */
    public String ballId = "";
    // moments on the sensor clock, not stored
    long startNanos, endNanos;

    /** lengths of the pitch run after a hit; 0 when it wasn't running between the wickets */
    public int runs() { return ballId.isEmpty() ? 0 : turns + 1; }

    public String toJson() {
        return String.format(Locale.US, "{\"id\":\"%s\",\"sessionId\":\"%s\",\"timeMs\":%d,\"durationMs\":%d,\"steps\":%d,\"distanceM\":%.2f,\"avgKmh\":%.2f,\"topKmh\":%.2f,\"gps\":%s,\"turns\":%d,\"ballId\":\"%s\"}",
            id, sessionId, timeMs, durationMs, steps, distanceM, avgKmh, topKmh, gps, turns, ballId);
    }
    public static Run fromJson(String json) {
        Json.Obj o = Json.parse(json); Run r = new Run();
        r.id = o.str("id", r.id); r.sessionId = o.str("sessionId", ""); r.timeMs = (long) o.num("timeMs", 0); r.durationMs = (long) o.num("durationMs", 0); r.steps = (int) o.num("steps", 0);
        r.distanceM = o.num("distanceM", 0); r.avgKmh = o.num("avgKmh", 0); r.topKmh = o.num("topKmh", 0); r.gps = o.bool("gps", false); r.turns = (int) o.num("turns", 0); r.ballId = o.str("ballId", "");
        return r;
    }
}
