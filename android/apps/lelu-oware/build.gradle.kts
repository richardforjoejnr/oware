// Lelu Oware for Android (docs/ANDROID.md). Compose only, no native code.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The key the builds for friends are signed with, from the environment (CI: GitHub secrets;
// scripts/android-friends-key.sh makes it). Every build signed with the same key installs over
// the one before. Without it the build is signed with this machine's debug key instead.
val friendsKeystore: String? = System.getenv("FRIENDS_KEYSTORE")

// The relay for online play (the AWS repo's apps/lelu-play). These are its two stages' own
// addresses, the same as RELAY_URL_DEV and RELAY_URL_PROD in ios/apps/lelu-oware/project.yml.
val relayDev = "wss://2z7y92ovwc.execute-api.us-east-1.amazonaws.com/dev"
val relayProd = "wss://rcxi7c6ru9.execute-api.us-east-1.amazonaws.com/prod"

android {
    namespace = "com.richardforjoe.oware"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.richardforjoe.oware"
        minSdk = 26
        targetSdk = 36
        // CI numbers each build; a later build always has a higher number, so it installs over an earlier one.
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = "0.1.0"
        buildConfigField("String", "RELAY_URL_DEV", "\"$relayDev\"")
        buildConfigField("String", "RELAY_URL_PROD", "\"$relayProd\"")
        // The app's id on Google Play, once it is there (PLAY_STORE_ID in the environment). Empty
        // until then, which hides Rate Lelu Oware after a win and makes the one on Home an email,
        // as APP_STORE_ID does on iOS.
        buildConfigField("String", "PLAY_STORE_ID", "\"${System.getenv("PLAY_STORE_ID") ?: ""}\"")
    }

    signingConfigs {
        if (friendsKeystore != null) {
            create("friends") {
                storeFile = file(friendsKeystore)
                storePassword = System.getenv("FRIENDS_KEYSTORE_PASSWORD")
                keyAlias = "friends"
                keyPassword = System.getenv("FRIENDS_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        // A debug build plays through the relay's dev stage; the release build (the one friends
        // install) through prod. As on iOS: builds from Xcode use dev, TestFlight and the App Store prod.
        debug {
            buildConfigField("String", "RELAY_URL", "\"$relayDev\"")
        }
        release {
            buildConfigField("String", "RELAY_URL", "\"$relayProd\"")
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("friends") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
    }
}

dependencies {
    implementation(project(":engines:oware-engine"))
    // Rooms and the relay, for online play.
    implementation(project(":kits:match-kit"))
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)

    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    // The screens, run on the JVM by Robolectric: no emulator. Its rule is JUnit 4, run by the vintage engine.
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.junit4)
    testRuntimeOnly(libs.junit.vintage)
    debugImplementation(libs.compose.ui.test.manifest)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // TEST_CORES=2 runs the tests as a two-core CI machine would: how many threads there are
    // changes the order things happen in, and so which races show.
    System.getenv("TEST_CORES")?.let { jvmArgs("-XX:ActiveProcessorCount=$it") }
    // Tests must not lean on each other: every run takes them in a new order (as the iOS tests are
    // run). A failure prints the seed; pass -Djunit.jupiter.execution.order.random.seed=<seed> to repeat it.
    systemProperty("junit.jupiter.testmethod.order.default", "org.junit.jupiter.api.MethodOrderer\$Random")
    systemProperty("junit.jupiter.testclass.order.default", "org.junit.jupiter.api.ClassOrderer\$Random")
    // The list of identifiers the iOS end-to-end tests use is an input to TestTagsTest.
    inputs.file(rootProject.file("../ios/apps/lelu-oware/e2e/helpers/board.ts"))
    // The riddles and the words are the iOS app's: PuzzleLibraryTest and WordsMatchIosTest read them.
    inputs.dir(rootProject.file("../ios/apps/lelu-oware/Oware/Resources/Puzzles"))
    // What two phones send each other: RoomVectorTest reads the same examples the iOS app does.
    inputs.dir(rootProject.file("../shared/vectors/room-v2"))
    // The one check against the real relay's dev stage runs only when asked for (OnlineLiveTest).
    inputs.property("relayLive", System.getenv("LELU_RELAY_LIVE") ?: "")
    inputs.files(
        listOf("Game/Journey.swift", "Game/Tutorial.swift", "Game/GameSession.swift", "Screens/HeritageView.swift", "Screens/GameView.swift", "Support/AdinkraIcons.swift", "Support/Links.swift",
            "Support/RiddleReminder.swift", "Screens/SettingsView.swift", "Screens/HomeView.swift")
            .map { rootProject.file("../ios/apps/lelu-oware/Oware/Sources/$it") },
    )
    // The shared colours and timings are an input to ThemeTokensTest.
    inputs.file(rootProject.file("../shared/tokens/tokens.json"))
    testLogging { events("failed") }
}
