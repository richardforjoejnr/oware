#!/usr/bin/env swift
// Renders the sounds `ios/apps/lelu-oware/Oware/Sources/Support/SoundPlayer.swift` builds in memory into
// files, so the Android app plays the same clicks (docs/ANDROID.md §5.2). macOS only. It lives here
// and not beside the iOS app so that running it for Android starts no iOS build.
//
//     swift scripts/render-oware-sounds.swift
//
// writes android/apps/lelu-oware/src/main/res/raw/{tick,clack,pick_up,capture}_{1…4}.ogg, win.ogg
// and lose.ogg (Ogg Vorbis through `ffmpeg`; without ffmpeg, 16-bit WAV, which Android also plays).
//
// The formulas below are copied from SoundPlayer.swift and must change with it: the same modes,
// decays, levels and the same four detuned takes of each sound. The one difference is the noise:
// the app draws it from the system's generator on every launch, this tool from a fixed seed, so
// running it again gives the same files.

import Foundation

let sampleRate = 44_100.0

/// SplitMix64: small, fixed, and good enough for a 3 ms burst of noise.
struct SeededGenerator: RandomNumberGenerator {
    var state: UInt64
    mutating func next() -> UInt64 {
        state &+= 0x9E37_79B9_7F4A_7C15
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
        z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
        return z ^ (z >> 31)
    }
}

/// One decaying resonance.
func mode(_ frequency: Double, _ t: Double, decay: Double) -> Double {
    sin(2 * .pi * frequency * t) * exp(-t * decay)
}

func synth(duration: Double, seed: UInt64, _ sample: (Double, inout SeededGenerator) -> Float) -> [Float] {
    var generator = SeededGenerator(state: seed)
    return (0..<Int(duration * sampleRate)).map { sample(Double($0) / sampleRate, &generator) }
}

// Four detuned takes of each sound so a sowing never repeats the exact same click.
let detunes: [Double] = [0.94, 0.98, 1.03, 1.08]
var sounds: [(name: String, samples: [Float])] = []

for (take, d) in detunes.enumerated() {
    let seed = UInt64(take + 1)
    sounds.append(("tick_\(take + 1)", synth(duration: 0.22, seed: 100 + seed) { t, r in
        // Impact: a 3 ms burst of noise, then the hollow ringing: a few wood modes decaying at
        // different rates, plus a fast, quiet high tap.
        let impact = Double.random(in: -1...1, using: &r) * exp(-t * 700) * 0.9
        let body = mode(520 * d, t, decay: 34) * 0.55
                 + mode(790 * d, t, decay: 46) * 0.32
                 + mode(1_240 * d, t, decay: 70) * 0.22
                 + mode(2_650 * d, t, decay: 150) * 0.16
        return Float((impact + body) * 0.6)
    }))
    sounds.append(("clack_\(take + 1)", synth(duration: 0.14, seed: 200 + seed) { t, r in
        // Stone on stone: brighter and shorter, with a touch of the wood underneath.
        let impact = Double.random(in: -1...1, using: &r) * exp(-t * 1_100) * 0.8
        let stone = mode(3_100 * d, t, decay: 120) * 0.35
                  + mode(4_700 * d, t, decay: 170) * 0.22
                  + mode(6_300 * d, t, decay: 240) * 0.12
        let wood = mode(560 * d, t, decay: 40) * 0.25
        return Float((impact + stone + wood) * 0.65)
    }))
    sounds.append(("pick_up_\(take + 1)", synth(duration: 0.26, seed: 300 + seed) { t, r in
        // A handful gathered: three quick soft stone clicks over a low wooden rub.
        var v = 0.0
        for (k, at) in [0.0, 0.05, 0.11].enumerated() where t >= at {
            let u = t - at
            let f = (2_400 + 500 * Double(k)) * d
            v += (Double.random(in: -1...1, using: &r) * exp(-u * 900) * 0.35 + mode(f, u, decay: 130) * 0.18) * (1 - 0.2 * Double(k))
        }
        let rub = Double.random(in: -1...1, using: &r) * exp(-t * 12) * 0.06
        return Float((v + rub + mode(300 * d, t, decay: 30) * 0.12) * 0.7)
    }))
    sounds.append(("capture_\(take + 1)", synth(duration: 0.5, seed: 400 + seed) { t, r in
        // Seeds tipped into the trough: a deeper hollow thud and a scatter of clacks.
        let thud = mode(210 * d, t, decay: 14) * 0.55 + mode(340 * d, t, decay: 20) * 0.3
        var scatter = 0.0
        for (k, at) in [0.02, 0.07, 0.11, 0.16, 0.22].enumerated() where t >= at {
            let u = t - at
            scatter += (Double.random(in: -1...1, using: &r) * exp(-u * 900) * 0.3 + mode((2_900 + 300 * Double(k)) * d, u, decay: 140) * 0.14) * (1 - 0.12 * Double(k))
        }
        let impact = Double.random(in: -1...1, using: &r) * exp(-t * 500) * 0.6
        return Float((thud + scatter + impact) * 0.7)
    }))
}
sounds.append(("win", synth(duration: 0.9, seed: 500) { t, _ in
    let env = exp(-t * 3)
    let f = t < 0.3 ? 220.0 : (t < 0.6 ? 277.0 : 330.0)
    return Float(mode(f, t, decay: 0) * env * 0.35)
}))
sounds.append(("lose", synth(duration: 0.9, seed: 600) { t, _ in
    let env = exp(-t * 3)
    let f = t < 0.45 ? 196.0 : 147.0
    return Float(mode(f, t, decay: 0) * env * 0.35)
}))

/// 16-bit mono PCM in a WAV container.
func wav(_ samples: [Float]) -> Data {
    var data = Data()
    func append<T: FixedWidthInteger>(_ value: T) { withUnsafeBytes(of: value.littleEndian) { data.append(contentsOf: $0) } }
    let bytes = UInt32(samples.count * 2)
    data.append(contentsOf: Array("RIFF".utf8)); append(36 + bytes)
    data.append(contentsOf: Array("WAVEfmt ".utf8)); append(UInt32(16)); append(UInt16(1)); append(UInt16(1))
    append(UInt32(sampleRate)); append(UInt32(sampleRate) * 2); append(UInt16(2)); append(UInt16(16))
    data.append(contentsOf: Array("data".utf8)); append(bytes)
    for sample in samples { append(Int16((max(-1, min(1, sample)) * 32_767).rounded())) }
    return data
}

func which(_ tool: String) -> String? {
    for folder in (ProcessInfo.processInfo.environment["PATH"] ?? "").split(separator: ":") {
        let path = "\(folder)/\(tool)"
        if FileManager.default.isExecutableFile(atPath: path) { return path }
    }
    return nil
}

// scripts/render-oware-sounds.swift → the repository root is one folder up.
let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
let raw = root.appendingPathComponent("android/apps/lelu-oware/src/main/res/raw")
try FileManager.default.createDirectory(at: raw, withIntermediateDirectories: true)
let scratch = FileManager.default.temporaryDirectory.appendingPathComponent("lelu-oware-sounds-\(ProcessInfo.processInfo.processIdentifier)")
try FileManager.default.createDirectory(at: scratch, withIntermediateDirectories: true)
defer { try? FileManager.default.removeItem(at: scratch) }

let ffmpeg = which("ffmpeg")
if ffmpeg == nil { FileHandle.standardError.write(Data("ffmpeg not found (brew install ffmpeg): writing WAV\n".utf8)) }

for (name, samples) in sounds {
    for old in ["ogg", "wav"] { try? FileManager.default.removeItem(at: raw.appendingPathComponent("\(name).\(old)")) }
    guard let ffmpeg else {
        try wav(samples).write(to: raw.appendingPathComponent("\(name).wav"))
        continue
    }
    let source = scratch.appendingPathComponent("\(name).wav")
    try wav(samples).write(to: source)
    let convert = Process()
    convert.executableURL = URL(fileURLWithPath: ffmpeg)
    // No encoder name or date in the file, so the same ffmpeg writes the same bytes each time.
    convert.arguments = ["-loglevel", "error", "-y", "-i", source.path, "-c:a", "libvorbis", "-q:a", "6",
                         "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact",
                         "-serial_offset", "1", raw.appendingPathComponent("\(name).ogg").path]
    try convert.run()
    convert.waitUntilExit()
    guard convert.terminationStatus == 0 else { fatalError("ffmpeg failed on \(name)") }
}
print("\(sounds.count) sounds written to \(raw.path)")
