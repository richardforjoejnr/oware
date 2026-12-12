import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The Oware rules in pure Kotlin: the twin of ios/packages/OwareEngine. No Android in here, so its
// tests run on any machine with a JDK. It is held to the same files as the Swift engine:
// shared/vectors/oware.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

dependencies {
    // Reads and writes a match as JSON, the form it travels in between phones.
    implementation(libs.serialization.json)
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    // TEST_CORES=2 runs the tests as a two-core CI machine would: how many threads there are
    // changes the order things happen in, and so which races show.
    System.getenv("TEST_CORES")?.let { jvmArgs("-XX:ActiveProcessorCount=$it") }
    // Tests must not lean on each other: every run takes them in a new order (as the iOS tests are
    // run). A failure prints the seed; pass -Djunit.jupiter.execution.order.random.seed=<seed> to repeat it.
    systemProperty("junit.jupiter.testmethod.order.default", "org.junit.jupiter.api.MethodOrderer\$Random")
    systemProperty("junit.jupiter.testclass.order.default", "org.junit.jupiter.api.ClassOrderer\$Random")
    // The vectors are an input: a change to them runs the tests again.
    inputs.dir(rootProject.file("../shared/vectors/oware"))
    // So are the riddles the iOS app ships, which PuzzleTest reads.
    inputs.dir(rootProject.file("../ios/apps/lelu-oware/Oware/Resources/Puzzles"))
    testLogging { events("failed") }
}
