import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Rooms and the relay in pure Kotlin: the twin of packages/MatchKit (MatchKit and MatchKitOnline).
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
    implementation(libs.serialization.json)
    implementation(libs.coroutines.core)
    testImplementation(kotlin("test"))
    testImplementation(libs.coroutines.test)
}

tasks.test {
    useJUnitPlatform()
    inputs.dir(rootProject.file("../shared/vectors/room-v2"))
    inputs.dir(rootProject.file("../shared/vectors/relay-v1"))
    testLogging { events("failed") }
}
