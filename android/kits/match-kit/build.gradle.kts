import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Rooms and the relay in pure Kotlin: the twin of ios/packages/MatchKit (MatchKit and MatchKitOnline).
// Held to the wire examples in shared/vectors/room-v2 and shared/vectors/relay-v1.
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
    // Both show in the kit's own API: a game's match and intents are handed over as JSON
    // (JsonCoder), and transports and sockets give what arrives as channels.
    api(libs.serialization.json)
    api(libs.coroutines.core)
    // The real WebSocket to the relay (OkHttpRelaySocket). The JDK's own is not part of Android.
    api(libs.okhttp)
    testImplementation(kotlin("test"))
    testImplementation(libs.coroutines.test)
    // A WebSocket server on this machine, to try the real socket without a relay.
    testImplementation(libs.okhttp.mockwebserver)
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
    inputs.dir(rootProject.file("../shared/vectors/room-v2"))
    inputs.dir(rootProject.file("../shared/vectors/relay-v1"))
    testLogging { events("failed") }
}
