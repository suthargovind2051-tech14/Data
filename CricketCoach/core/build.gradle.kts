plugins { `java-library` }
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
// The test benches live in src/test/java and run as a plain program (no test framework needed).
val bench: SourceSet = sourceSets.create("bench") {
    java.srcDir("src/test/java")
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}
// Run every detection test bench with: ./gradlew :core:bench
tasks.register<JavaExec>("bench") {
    group = "verification"
    description = "Runs the simulated-sensor detection test benches"
    classpath = bench.runtimeClasspath
    mainClass.set("com.cricketcoach.core.AllTests")
}
