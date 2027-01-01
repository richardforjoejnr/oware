import AVFoundation
import RaceEngine

/// Engine, water, knocks and the start beeps, all made from code so there is nothing to license.
/// Follows the Silent switch, and mixes with the player's own music.
@MainActor final class RaceSound {
    static let key = "sound"
    private let engine = AVAudioEngine(), motor = AVAudioPlayerNode(), pitch = AVAudioUnitVarispeed(), effects = AVAudioPlayerNode(), tyres = AVAudioPlayerNode()
    private let format = AVAudioFormat(standardFormatWithSampleRate: 44_100, channels: 1)!
    private var squeal: AVAudioPCMBuffer?, hum: AVAudioPCMBuffer?, splash: AVAudioPCMBuffer?, knock: AVAudioPCMBuffer?, go: AVAudioPCMBuffer?
    private var ready = false
    private var on: Bool { UserDefaults.standard.object(forKey: Self.key) as? Bool ?? true }

    private func start() {
        guard !ready else { return }
        ready = true
        try? AVAudioSession.sharedInstance().setCategory(.ambient)
        var seed: UInt32 = 7
        func noise() -> Float { seed = seed &* 1_664_525 &+ 1_013_904_223; return Float(seed >> 16) / 32_768 - 1 }
        func tone(_ f: Double, _ t: Double) -> Float { Float(sin(2 * .pi * f * t)) }
        // One second of a small old diesel: whole numbers of waves, so the loop has no click.
        hum = buffer(1) { t in
            let beat = 0.75 + 0.25 * tone(22, t)
            return (tone(44, t) * 0.5 + tone(88, t) * 0.3 + tone(132, t) * 0.16 + tone(220, t) * 0.07) * beat * 0.5
        }
        var smooth: Float = 0
        splash = buffer(0.75) { t in
            smooth += (noise() - smooth) * Float(0.12 + 0.5 * t)
            return (smooth * 0.9 + tone(420 + 900 * t, t) * 0.12) * Float(min(1, t * 30) * pow(1 - t / 0.75, 1.6))
        }
        knock = buffer(0.18) { t in (tone(95, t) * 0.8 + noise() * 0.25) * Float(exp(-t * 28)) }
        go = buffer(0.45) { t in (tone(660, t) + tone(990, t) * 0.4) * 0.35 * Float(exp(-t * 6)) }
        // Rubber on tarmac: a wavering note under a hiss, fading into its own start so it loops.
        var hiss: Float = 0
        squeal = buffer(1) { t in
            let n = noise(); hiss += (n - hiss) * 0.35
            return (tone(870 + 0, t) * (0.5 + 0.3 * tone(13, t)) * 0.3 + (n - hiss) * 0.28) * 0.5
        }
        engine.attach(tyres); engine.connect(tyres, to: engine.mainMixerNode, format: format)
        for n in [motor, effects, pitch] { engine.attach(n) }
        engine.connect(motor, to: pitch, format: format); engine.connect(pitch, to: engine.mainMixerNode, format: format)
        engine.connect(effects, to: engine.mainMixerNode, format: format)
    }

    private func buffer(_ seconds: Double, _ wave: (Double) -> Float) -> AVAudioPCMBuffer? {
        let n = AVAudioFrameCount(seconds * format.sampleRate)
        guard let b = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: n), let out = b.floatChannelData?[0] else { return nil }
        b.frameLength = n
        for i in 0..<Int(n) { out[i] = max(-1, min(1, wave(Double(i) / format.sampleRate))) }
        return b
    }

    /// Called every frame: the note follows the speed. Starts itself again after a call or an alarm.
    func engine(speed: Double, running: Bool) {
        guard running, on else { if engine.isRunning { engine.pause() }; return }
        start()
        if !engine.isRunning {
            guard (try? engine.start()) != nil, let hum else { return }
            motor.stop(); motor.scheduleBuffer(hum, at: nil, options: .loops); motor.play(); effects.play()
            if let squeal { tyres.stop(); tyres.volume = 0; tyres.scheduleBuffer(squeal, at: nil, options: .loops); tyres.play() }
        }
        pitch.rate = Float(0.8 + speed / 34 * 1.1)
        motor.volume = Float(0.16 + speed / 34 * 0.12)
    }

    /// Called every frame, 0 to 1. Quiet: it should be felt more than heard.
    func skid(_ amount: Double) {
        guard engine.isRunning else { return }
        let want = Float(max(0, amount - 0.3) * 0.28)
        tyres.volume += (want - tyres.volume) * 0.2
    }

    func play(_ event: Race.Event) {
        guard on, engine.isRunning else { return }
        let sound: AVAudioPCMBuffer? = switch event { case .water: splash; case .bump, .scrape: knock; case .go, .lap: go; case .finish: nil }
        if let sound { effects.scheduleBuffer(sound, at: nil, options: .interrupts) }
    }

    func stop() { engine.stop() }
}
