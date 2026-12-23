package com.cricketcoach.core;

import java.util.Locale;
import java.util.UUID;

/** One detected ball: a batting swing or a bowling delivery, with every metric the apps show. */
public final class BallEvent {
    public enum Kind { BAT, BOWL }
    public enum Shot { COVER_DRIVE, STRAIGHT_DRIVE, FLICK, PULL, CUT, DEFENCE }
    public enum Length { YORKER, FULL, GOOD, SHORT }

    public String id = UUID.randomUUID().toString();
    public String sessionId = "";
    public Kind kind = Kind.BAT;
    public long timeMs;
    public int heartRate;

    // ---- batting ----
    public Shot shot;
    public boolean contact;
    public double batSpeedKmh;
    /** peak bat speed minus moment of impact, ms. Negative = early, positive = late. NaN without contact. */
    public double peakVsImpactMs = Double.NaN;
    public int timingScore;
    public int power;
    public double backliftDeg;
    public double downswingMs;
    /** forearm roll from the start of the downswing to impact; a proxy for an open (+) or closed (-) face */
    public double wristRollDeg;
    /** predicted direction, degrees clockwise from straight down the ground; off side positive for a right-hander */
    public double directionDeg;
    public double projectedDistanceM;
    public int projectedRuns;
    public double impactStrength;
    /** swing-plane feature used for shot type: -1 off-side horizontal .. 0 vertical .. +1 leg-side horizontal */
    public double swingPlane;

    // ---- bowling ----
    public double armSpeedMs;
    public double paceKmh;
    public double releaseHeightM;
    public double actionMs;
    public double rotationDeg;
    public double armTiltDeg;
    public int consistency;
    public double runUpSpm;
    public double runUpSpeedMs;
    public double fatigueDropPct;
    /** not measurable from the wrist; the bowler may tag it with one tap on the watch */
    public Length length;

    // ---- shared ----
    /** bowling measured from the non-bowling (front) arm: counts, rhythm and run-up, but no pace */
    public boolean frontArm;
    /** the swing started from a still stance */
    public boolean fromStance;
    public double peakOmega;
    public boolean peakRepaired;
    // ---- how far this ball can be trusted ----
    /** sensor readings per second around this ball */
    public double sampleHz;
    /** longest hole in the sensor stream near the key moment, ms */
    public double gapMs;
    /** 0..1: how clearly the swing belongs to this shot type and not its neighbour. 0 = not judged */
    public double shotSure;
    /** what the watch thought first; stays put when the player corrects the shot, so accuracy can be measured */
    public Shot autoShot;
    /** the player confirmed or corrected this ball */
    public boolean verified;
    /** the player said this wasn't a ball: kept for learning, never counted */
    public boolean removed;
    /** bowling: arm speed against your own usual ball in this session, percent. NaN until there are enough balls to compare with */
    public double usualPct = Double.NaN;
    /** the measured rotation speed around the ball, rad/s x10, comma separated; the key moment (impact, or peak) is at 0 ms */
    public String curve = "";
    public int curveFromMs, curveStepMs = 10;
    /** batting: how the forearm really turned through the ball, see SwingPath. Empty when it couldn't be followed */
    public String path = "";
    /** the watch's own clock at the key moment (timeMs is a moment later, when the watch had made up its mind) */
    public long keyMs;
    /** the key moment on the sensor's clock; only means something on the watch, so it isn't sent */
    long keyNanos;

    public enum Timing { ON_TIME, EARLY, LATE, MISS, UNKNOWN }
    /** the finest timing this sensor stream can resolve; anything closer to impact than this is on time */
    public double timingTolMs() { return Math.max(15, sampleHz > 0 ? 1500 / sampleHz : 15); }
    public Timing timing() {
        if (!contact) return Timing.MISS;
        if (Double.isNaN(peakVsImpactMs)) return Timing.UNKNOWN;
        return Math.abs(peakVsImpactMs) <= timingTolMs() ? Timing.ON_TIME : peakVsImpactMs < 0 ? Timing.EARLY : Timing.LATE;
    }
    /** the shot type is a close call: ask the player instead of guessing */
    public boolean needsCheck() { return kind == Kind.BAT && !verified && !removed && shotSure > 0 && shotSure < 0.70; }
    public double[] curveValues() {
        if (curve == null || curve.isEmpty()) return new double[0];
        String[] p = curve.split(","); double[] v = new double[p.length];
        try { for (int i = 0; i < p.length; i++) v[i] = Integer.parseInt(p[i]) / 10.0; } catch (NumberFormatException e) { return new double[0]; }
        return v;
    }

    /** 0..1: how confident the detector is that this was a real ball */
    public double confidence;

    public String toJson() {
        StringBuilder b = new StringBuilder(512).append('{');
        kv(b, "id", id); kv(b, "sessionId", sessionId); kv(b, "kind", kind.name()); kv(b, "timeMs", timeMs); kv(b, "heartRate", heartRate);
        if (shot != null) kv(b, "shot", shot.name());
        kv(b, "contact", contact); kv(b, "batSpeedKmh", batSpeedKmh); kv(b, "peakVsImpactMs", peakVsImpactMs); kv(b, "timingScore", timingScore);
        kv(b, "power", power); kv(b, "backliftDeg", backliftDeg); kv(b, "downswingMs", downswingMs); kv(b, "wristRollDeg", wristRollDeg);
        kv(b, "directionDeg", directionDeg); kv(b, "projectedDistanceM", projectedDistanceM); kv(b, "projectedRuns", projectedRuns); kv(b, "impactStrength", impactStrength); kv(b, "swingPlane", swingPlane);
        kv(b, "armSpeedMs", armSpeedMs); kv(b, "paceKmh", paceKmh); kv(b, "releaseHeightM", releaseHeightM); kv(b, "actionMs", actionMs);
        kv(b, "rotationDeg", rotationDeg); kv(b, "armTiltDeg", armTiltDeg); kv(b, "consistency", consistency); kv(b, "runUpSpm", runUpSpm);
        kv(b, "runUpSpeedMs", runUpSpeedMs); kv(b, "fatigueDropPct", fatigueDropPct);
        if (length != null) kv(b, "length", length.name());
        kv(b, "frontArm", frontArm); kv(b, "fromStance", fromStance); kv(b, "peakOmega", peakOmega); kv(b, "peakRepaired", peakRepaired); kv(b, "confidence", confidence);
        kv(b, "sampleHz", sampleHz); kv(b, "gapMs", gapMs); kv(b, "shotSure", shotSure); if (autoShot != null) kv(b, "autoShot", autoShot.name());
        kv(b, "verified", verified); kv(b, "removed", removed); kv(b, "usualPct", usualPct); kv(b, "curve", curve); kv(b, "curveFromMs", curveFromMs); kv(b, "curveStepMs", curveStepMs);
        kv(b, "path", path); kv(b, "keyMs", keyMs);
        b.setLength(b.length() - 1);
        return b.append('}').toString();
    }

    private static void kv(StringBuilder b, String k, Object v) {
        b.append('"').append(k).append("\":");
        if (v instanceof String) b.append('"').append(((String) v).replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
        else if (v instanceof Double) { double d = (Double) v; b.append(Double.isNaN(d) || Double.isInfinite(d) ? "null" : String.format(Locale.US, "%.3f", d)); }
        else b.append(v);
        b.append(',');
    }

    /** a name this version doesn't know (from a newer or older app) reads as "not set" instead of crashing */
    private static <E extends Enum<E>> E pick(E[] all, String name) { for (E x : all) if (x.name().equals(name)) return x; return null; }

    public static BallEvent fromJson(String json) {
        Json.Obj o = Json.parse(json);
        BallEvent e = new BallEvent();
        e.id = o.str("id", e.id); e.sessionId = o.str("sessionId", ""); e.kind = "BOWL".equals(o.str("kind", "BAT")) ? Kind.BOWL : Kind.BAT;
        e.timeMs = (long) o.num("timeMs", 0); e.heartRate = (int) o.num("heartRate", 0);
        e.shot = pick(Shot.values(), o.str("shot", null));
        e.contact = o.bool("contact", false); e.batSpeedKmh = o.num("batSpeedKmh", 0); e.peakVsImpactMs = o.num("peakVsImpactMs", Double.NaN);
        e.timingScore = (int) o.num("timingScore", 0); e.power = (int) o.num("power", 0); e.backliftDeg = o.num("backliftDeg", 0);
        e.downswingMs = o.num("downswingMs", 0); e.wristRollDeg = o.num("wristRollDeg", 0); e.directionDeg = o.num("directionDeg", 0);
        e.projectedDistanceM = o.num("projectedDistanceM", 0); e.projectedRuns = (int) o.num("projectedRuns", 0); e.impactStrength = o.num("impactStrength", 0); e.swingPlane = o.num("swingPlane", 0);
        e.armSpeedMs = o.num("armSpeedMs", 0); e.paceKmh = o.num("paceKmh", 0); e.releaseHeightM = o.num("releaseHeightM", 0); e.actionMs = o.num("actionMs", 0);
        e.rotationDeg = o.num("rotationDeg", 0); e.armTiltDeg = o.num("armTiltDeg", 0); e.consistency = (int) o.num("consistency", 0);
        e.runUpSpm = o.num("runUpSpm", 0); e.runUpSpeedMs = o.num("runUpSpeedMs", 0); e.fatigueDropPct = o.num("fatigueDropPct", 0);
        e.length = pick(Length.values(), o.str("length", null));
        e.frontArm = o.bool("frontArm", false); e.fromStance = o.bool("fromStance", false); e.peakOmega = o.num("peakOmega", 0); e.peakRepaired = o.bool("peakRepaired", false); e.confidence = o.num("confidence", 0);
        e.sampleHz = o.num("sampleHz", 0); e.gapMs = o.num("gapMs", 0); e.shotSure = o.num("shotSure", 0); e.autoShot = pick(Shot.values(), o.str("autoShot", null));
        e.verified = o.bool("verified", false); e.removed = o.bool("removed", false); e.usualPct = o.num("usualPct", Double.NaN);
        e.curve = o.str("curve", ""); e.curveFromMs = (int) o.num("curveFromMs", 0); e.curveStepMs = Math.max(1, (int) o.num("curveStepMs", 10));
        e.path = o.str("path", ""); e.keyMs = (long) o.num("keyMs", 0);
        return e;
    }
}
