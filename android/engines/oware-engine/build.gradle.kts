import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The Oware rules in pure Kotlin: the twin of packages/OwareEngine. No Android in here, so its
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
    // The vectors are an input: a change to them runs the tests again.
    inputs.dir(rootProject.file("../shared/vectors/oware"))
    // So are the riddles the iOS app ships, which PuzzleTest reads.
    inputs.dir(rootProject.file("../apps/lelu-oware/Oware/Resources/Puzzles"))
    testLogging { events("failed") }
}
