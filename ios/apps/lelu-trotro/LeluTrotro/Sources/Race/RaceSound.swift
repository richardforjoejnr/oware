import AVFoundation
import RaceEngine

/// Engine, water, knocks, horns and the start beeps, all made from code so there is nothing to license.
/// Follows the Silent switch, and mixes with the player's own music.
@MainActor final class RaceSound {
    static let key = "sound"
    private let engine = AVAudioEngine(), motor = AVAudioPlayerNode(), pitch = AVAudioUnitVarispeed(), effects = AVAudioPlayerNode(), tyres = AVAudioPlayerNode(), knocks = AVAudioPlayerNode(), calls = AVAudioPlayerNode(), barrier = AVAudioPlayerNode(), wind = AVAudioPlayerNode()
    private let format = AVAudioFormat(standardFormatWithSampleRate: 44_100, channels: 1)!
    private var squeal: AVAudioPCMBuffer?, hum: AVAudioPCMBuffer?, splash: AVAudioPCMBuffer?, knock: AVAudioPCMBuffer?, go: AVAudioPCMBuffer?, beep: AVAudioPCMBuffer?, horn: AVAudioPCMBuffer?, horns: AVAudioPCMBuffer?, grind: AVAudioPCMBuffer?, pass: AVAudioPCMBuffer?, rushing: AVAudioPCMBuffer?, gust: AVAudioPCMBuffer?
    private var ready = false
    private var on: Bool { UserDefaults.standard.object(forKey: Self.key) as? Bool ?? true }

    /// Makes the sounds, which takes a moment. Nothing is heard yet.
    func prepare() {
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
        beep = buffer(0.16) { t in tone(440, t) * 0.4 * Float(min(1, t * 200) * exp(-t * 12)) }
        // A tro-tro's horn: two reeds a little apart, pressed `at` these moments for this long.
        func honk(_ t: Double, _ presses: [(at: Double, long: Double, note: Double)]) -> Float {
            presses.reduce(0) { sum, p in
                let u = t - p.at
                guard u > 0, u < p.long else { return sum }
                let reed = { (f: Double) in (1...6).reduce(Float(0)) { $0 + tone(f * Double($1), u) / Float($1) } }
                return sum + (reed(p.note) + reed(p.note * 1.26)) * 0.13 * Float(min(1, u * 60) * min(1, (p.long - u) * 40))
            }
        }
        horn = buffer(0.62) { honk($0, [(0, 0.16, 370), (0.24, 0.36, 370)]) }
        horns = buffer(2.3) { honk($0, [(0, 0.2, 370), (0.3, 0.2, 370), (0.6, 0.6, 370), (0.75, 0.2, 294), (1.05, 0.55, 294), (1.3, 0.2, 440), (1.6, 0.6, 440)]) }
        var rough: Float = 0
        grind = buffer(1) { t in rough += (noise() - rough) * 0.5; return rough * (0.55 + 0.45 * tone(31, t)) * 0.5 }
        var air: Float = 0
        pass = buffer(0.5) { t in air += (noise() - air) * 0.16; return (air * 1.2 + tone(150 - 80 * t, t) * 0.25) * Float(sin(.pi * t / 0.5)) }
        // Wind: a soft loop that swells in another van's wake, and a gust when it throws you forward.
        var breeze: Float = 0, blow: Float = 0
        rushing = buffer(1) { t in breeze += (noise() - breeze) * 0.1; return breeze * (1 + 0.25 * tone(3, t)) }
        gust = buffer(0.8) { t in blow += (noise() - blow) * Float(0.08 + 0.35 * t); return (blow * 1.3 + tone(180 + 320 * t, t) * 0.14) * Float(min(1, t * 14) * pow(1 - t / 0.8, 1.3)) }
        for n in [knocks, calls, barrier, wind] { engine.attach(n); engine.connect(n, to: engine.mainMixerNode, format: format) }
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
        prepare()
        if !engine.isRunning {
            guard (try? engine.start()) != nil, let hum else { return }
            motor.stop(); motor.scheduleBuffer(hum, at: nil, options: .loops); motor.play(); effects.play(); knocks.play(); calls.play()
            if let grind { barrier.stop(); barrier.volume = 0; barrier.scheduleBuffer(grind, at: nil, options: .loops); barrier.play() }
            if let rushing { wind.stop(); wind.volume = 0; wind.scheduleBuffer(rushing, at: nil, options: .loops); wind.play() }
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

    /// Called every frame while the van rubs the barrier, or not.
    func scrape(_ rubbing: Bool) {
        guard engine.isRunning else { return }
        barrier.volume += ((rubbing ? 0.3 : 0) - barrier.volume) * 0.3
    }

    /// Called every frame: how much slipstream has been gathered, 0 to 1.
    func tow(_ amount: Double) {
        guard engine.isRunning else { return }
        wind.volume += (Float(amount * 0.6) - wind.volume) * 0.3
    }

    /// 3, 2, 1.
    func count() { say(beep) }
    /// A van goes by.
    func passing() { say(pass, on: knocks, volume: 0.5) }

    private func say(_ sound: AVAudioPCMBuffer?, on player: AVAudioPlayerNode? = nil, volume: Float = 1) {
        guard on, engine.isRunning, let sound else { return }
        let player = player ?? calls
        player.volume = volume
        player.scheduleBuffer(sound, at: nil, options: .interrupts)
    }

    /// Each kind has its own player, so a knock never cuts off the water.
    func play(_ event: Race.Event, lastLap: Int = 3) {
        switch event {
        case .treat: say(splash, on: effects)
        case .slipstream: say(gust, on: effects)
        case .hole: say(knock, on: knocks, volume: 0.8)
        case .bump(let hard): say(knock, on: knocks, volume: Float(0.35 + hard * 0.65))
        case .scrape: say(knock, on: knocks, volume: 0.6)
        case .go: say(go)
        case .lap(let n): say(n == lastLap ? horn : go)
        case .finish: say(horns)
        }
    }

    func stop() { engine.stop() }
}
