package com.cricketcoach.core;

/** Runs every test bench: signal checks, the realistic wrist simulation the not-a-shot checks, hard hits and misses, and bowling with every run-up. */
public final class AllTests {
    public static void main(String[] args) { EngineTest.main(args); RealisticTest.main(args); NoShotTest.main(args); HitTest.main(args); BowlingTest.main(args); TrustTest.main(args); UpdatesTest.main(args); MovementTest.main(args); }
}
