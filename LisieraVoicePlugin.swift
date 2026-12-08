import Foundation
import AVFoundation
import Capacitor

/// Voix native de Lisiera sur iPhone : lit a voix haute les annonces du fil et le gibier, ecran verrouille.
/// Appele par la page (JavaScript) : LisieraVoice.speak({ text, flush }) et LisieraVoice.stop().
/// Necessite le mode d'arriere-plan « audio » (UIBackgroundModes) : ajoute par patch_ios_voice.py.
@objc(LisieraVoicePlugin)
public class LisieraVoicePlugin: CAPPlugin, CAPBridgedPlugin, AVSpeechSynthesizerDelegate {
    public let identifier = "LisieraVoicePlugin"
    public let jsName = "LisieraVoice"
    public let pluginMethods: [CAPPluginMethod] = [
        CAPPluginMethod(name: "speak", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "stop", returnType: CAPPluginReturnPromise)
    ]

    private var synth: AVSpeechSynthesizer?

    private func ensureSynth() -> AVSpeechSynthesizer {
        if let s = synth { return s }
        let s = AVSpeechSynthesizer()
        s.delegate = self
        synth = s
        return s
    }

    /// Lecture de type « guidage » : la musique ou la radio baisse pendant la phrase, puis remonte. Fonctionne ecran verrouille grace au mode audio.
    private func activateSession() -> Bool {
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.playback, mode: .voicePrompt, options: [.duckOthers, .interruptSpokenAudioAndMixWithOthers])
            try session.setActive(true)
            return true
        } catch {
            return false
        }
    }

    /// rend la main aux autres applications une fois la lecture terminee (court delai : une phrase peut en suivre une autre)
    private func releaseSessionLater(_ s: AVSpeechSynthesizer) {
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.7) {
            if !s.isSpeaking {
                try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
            }
        }
    }

    @objc func speak(_ call: CAPPluginCall) {
        guard let text = call.getString("text"), !text.isEmpty else {
            call.reject("text manquant")
            return
        }
        let flush = call.getBool("flush") ?? false
        DispatchQueue.main.async {
            let s = self.ensureSynth()
            if flush && s.isSpeaking {
                s.stopSpeaking(at: .immediate)
            }
            let ok = self.activateSession()
            let u = AVSpeechUtterance(string: text)
            if let v = AVSpeechSynthesisVoice(language: "fr-FR") {
                u.voice = v
            }
            u.rate = AVSpeechUtteranceDefaultSpeechRate
            s.speak(u)
            call.resolve(["session": ok])
        }
    }

    @objc func stop(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            if let s = self.synth, s.isSpeaking {
                s.stopSpeaking(at: .immediate)
            }
            call.resolve()
        }
    }

    public func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        releaseSessionLater(synthesizer)
    }

    public func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        releaseSessionLater(synthesizer)
    }
}
