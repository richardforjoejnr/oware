// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "OwareEngine",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [
        .library(name: "OwareEngine", targets: ["OwareEngine"]),
        .library(name: "OwareAI", targets: ["OwareAI"]),
        .executable(name: "oware", targets: ["OwareCLI"]),
    ],
    targets: [
        .target(name: "OwareEngine"),
        .target(name: "OwareAI", dependencies: ["OwareEngine"]),
        // Writes shared/vectors/oware. Used by the `oware vectors` command and the tests; no app links it.
        .target(name: "OwareVectors", dependencies: ["OwareEngine", "OwareAI"]),
        .executableTarget(name: "OwareCLI", dependencies: ["OwareEngine", "OwareAI", "OwareVectors"]),
        .testTarget(name: "OwareEngineTests", dependencies: ["OwareEngine"]),
        .testTarget(name: "OwareAITests", dependencies: ["OwareEngine", "OwareAI"]),
        .testTarget(name: "OwareVectorsTests", dependencies: ["OwareEngine", "OwareAI", "OwareVectors"]),
    ]
)
