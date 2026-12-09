plugins {
    java
    application
    alias(libs.plugins.kotlin.jvm)
}

group = "ua.kpi.comsys"
version = "1.0.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

kotlin {
    jvmToolchain(25)
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(libs.jspecify)
    implementation(libs.bundles.coroutines)

    testImplementation(libs.bundles.testing)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

application {
    mainClass.set("ua.kpi.comsys.java.HybridApp")
    applicationDefaultJvmArgs = listOf("-Dfile.encoding=UTF-8")
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = true
    }
}

tasks.register<JavaExec>("benchmark") {
    group = "verification"
    description = "Runs PerformanceBenchmarkMain for Lab 4 (1,000 warm-up + 10,000 execution requests)"
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("ua.kpi.comsys.vthreads.PerformanceBenchmarkMain")
    jvmArgs("-Dfile.encoding=UTF-8")
    standardOutput = System.out
}
