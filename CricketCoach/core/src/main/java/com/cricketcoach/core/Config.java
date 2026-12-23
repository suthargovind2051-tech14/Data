package com.cricketcoach.core;

/** Player profile and calibration values. Defaults suit an adult club cricketer; calibration refines them. */
public final class Config {
    /** true when the watch is on the left wrist (the usual place). */
    public boolean watchOnLeftWrist = true;
    public boolean rightHandedBatter = true;
    public boolean rightArmBowler = true;
    /** count a swing that misses the ball (only when it starts from a still stance) */
    public boolean countMisses = true;
    /** two balls can't be closer than this (a bowler or machine needs several seconds) */
    public double minBallGapSec = 2.5;
    /** judge swings in world terms (on by default; off reproduces the old watch-frame method, for tests) */
    public boolean worldFrame = true;
    /** personal shot model (learned from your corrections); null = textbook rules */
    public ShotModel shotModel;
    /** Player height in metres; used to derive arm length and shoulder height when not calibrated. */
    public double heightM = 1.75;
    /** Effective lever from wrist rotation centre to bat sweet spot, metres. */
    public double batLeverM = 1.18;
    /** Shoulder to hand, metres. 0 = derive from height. */
    public double armLengthM = 0;
    /** Ball speed / hand speed. Default from published bowling biomechanics; refine with a speed gun. */
    public double paceFactor = 1.42;
    /** Bat-speed scale; refine with a bat sensor or radar if available. */
    public double batSpeedFactor = 1.0;
    /** Gyroscope full-scale range in rad/s (Galaxy Watch5: ±2000 dps). Used to repair clipped peaks. */
    public double gyroRangeRad = Math.toRadians(2000);
    /** Accelerometer full-scale range in m/s^2 (±16 g). */
    public double accelRange = 16 * 9.80665;

    /** true when the watch is on the bowling arm; otherwise bowling uses front-arm detection */
    public boolean watchOnBowlingArm() { return rightArmBowler != watchOnLeftWrist; }
    /** true when the watch is on the batter's top hand (the recommended place) */
    public boolean watchOnTopHand() { return rightHandedBatter == watchOnLeftWrist; }

    public double armLength() { return armLengthM > 0 ? armLengthM : heightM * 0.44; }
    public double shoulderHeight() { return heightM * 0.82; }
}
