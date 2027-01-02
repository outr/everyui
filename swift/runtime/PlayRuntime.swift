// everyui — what AVPlayer plays for a VideoView or an AudioPlayer on iOS and tvOS, where VLC (MediaRuntime.swift) cannot
// do what was asked: a silent video going round and round behind a screen, which takes no sound from anybody; a sound
// listened to for its spectrum; and a video in a corner of the screen over whatever the viewer does next. It is the same
// node and the same player to the app: MediaView hands its playing over (`deck`), and takes it back. Here too: the
// clips kept on the device, and the media servers of the local network.
//
// Nothing of an origin held to a key is ever given to AVPlayer, to the clips' store or to the search: those are the
// relay's and VLC's alone (RelayRuntime.swift), and nothing here logs an address.

import UIKit
import AVFoundation
import AVKit
import CoreMedia
import CryptoKit
import Darwin
import MediaToolbox

// MARK: - AVPlayer

/// What AVPlayer draws in.
final class PlaySurface: UIView {
    override class var layerClass: AnyClass { AVPlayerLayer.self }
    var film: AVPlayerLayer { layer as! AVPlayerLayer }
}

/// One AVPlayer with what it plays, for one of three uses. Used, and told of (`told`), on the main queue alone.
final class PlayDeck: NSObject, AVPlayerItemLegibleOutputPushDelegate {
    enum Use {
        /// A picture alone, round and round: no sound of it is opened, so the audio session is not touched.
        case silent
        /// Listened to for its spectrum as it is heard, its captions handed over in words.
        case heard
        /// To be put in a corner of the screen: what it says is drawn by AVPlayer, which alone draws there.
        case corner
    }
    enum Word {
        case ready
        case ended
        case failed(String)
        /// Paused or played by something other than this program (the corner's own buttons).
        case held(Bool)
        case cues
        case bands([Double])
    }

    let use: Use
    let player: AVPlayer
    let surface = PlaySurface()
    var told: (Word) -> Void = { _ in }
    private(set) var ready = false
    private(set) var over = false
    private(set) var wanted = false
    /// The words on the screen, one string a cue, as AVPlayer styles them (`heard`).
    private(set) var cues: [NSAttributedString] = []
    var loops = false { didSet { if !loops { looper?.disableLooping() } } }

    private var rate = 1.0
    private var from = 0.0
    /// Each opening's number: what was asked for an earlier one is not this one's.
    private var round = 0
    private var looper: AVPlayerLooper? = nil
    private var asset: AVURLAsset? = nil
    private var watches: [NSKeyValueObservation] = []
    private var itemWatch: NSKeyValueObservation? = nil
    private var notices: [NSObjectProtocol] = []
    private var options: [(kind: String, id: String, option: AVMediaSelectionOption, group: AVMediaSelectionGroup)] = []

    init(_ use: Use, _ shown: Bool) {
        self.use = use
        player = use == .silent ? AVQueuePlayer() : AVPlayer()
        super.init()
        surface.isUserInteractionEnabled = false
        surface.backgroundColor = .clear
        if shown { surface.film.player = player }
        player.isMuted = use == .silent
        // an address is this device's to play, never handed to a television across the room
        player.allowsExternalPlayback = false
        // a video behind a screen keeps no screen on: nobody is watching it
        if use == .silent { player.preventsDisplaySleepDuringVideoPlayback = false }
        else { player.audiovisualBackgroundPlaybackPolicy = .continuesIfPossible }
        // the tracks are the app's to choose, as they are of what VLC plays
        player.appliesMediaSelectionCriteriaAutomatically = false
        watches.append(player.observe(\.currentItem, options: [.initial, .new]) { [weak self] _, _ in
            DispatchQueue.main.async { self?.look() }
        })
        watches.append(player.observe(\.timeControlStatus, options: [.new]) { [weak self] _, _ in
            DispatchQueue.main.async { self?.changed() }
        })
        let centre = NotificationCenter.default
        notices.append(centre.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: nil, queue: .main) { [weak self] n in
            guard let self = self, let item = n.object as? AVPlayerItem, item === self.player.currentItem else { return }
            if self.use == .silent && self.loops { return }
            self.over = true
            self.told(.ended)
        })
        notices.append(centre.addObserver(forName: .AVPlayerItemFailedToPlayToEndTime, object: nil, queue: .main) { [weak self] n in
            guard let self = self, let item = n.object as? AVPlayerItem, item === self.player.currentItem else { return }
            self.fail(n.userInfo?[AVPlayerItemFailedToPlayToEndTimeErrorKey] as? NSError)
        })
    }

    deinit { for n in notices { NotificationCenter.default.removeObserver(n) } }

    /// Whether a source opened with `headers` may be AVPlayer's. It has no public way to send a header but the
    /// User-Agent (iOS 16), so a source that needs its Cookie or its Referer stays VLC's, which sends them; any other
    /// header neither sends.
    static func carries(_ headers: [(String, String)]) -> Bool {
        headers.allSatisfy { h in
            switch h.0.lowercased() {
            case "cookie", "referer": return false
            case "user-agent": if #available(iOS 16.0, tvOS 16.0, *) { return true } else { return false }
            default: return true
            }
        }
    }

    static func agent(_ headers: [(String, String)]) -> String {
        headers.first { $0.0.lowercased() == "user-agent" }?.1 ?? ""
    }

    /// `url` opened `start` seconds in, with `agent` as its User-Agent ("" for AVPlayer's own): `ready` or `failed` is
    /// told. What was playing goes.
    func open(_ url: URL, _ start: Double, _ agent: String) {
        round += 1
        let mine = round
        empty()
        from = start
        var asked: [String: Any] = [:]
        if use == .silent { asked[AVURLAssetPreferPreciseDurationAndTimingKey] = true }
        if #available(iOS 16.0, tvOS 16.0, *), !agent.isEmpty { asked[AVURLAssetHTTPUserAgentKey] = agent }
        let a = AVURLAsset(url: url, options: asked)
        asset = a
        let keys = ["playable", "tracks", "duration", "availableMediaCharacteristicsWithMediaSelectionOptions"]
        a.loadValuesAsynchronously(forKeys: keys) { [weak self] in
            DispatchQueue.main.async {
                guard let self = self, self.round == mine else { return }
                var why: NSError? = nil
                if a.statusOfValue(forKey: "playable", error: &why) != .loaded { self.fail(why); return }
                if !a.isPlayable { self.fail(nil); return }
                self.begin(a)
            }
        }
    }

    private func begin(_ a: AVURLAsset) {
        switch use {
        case .silent:
            // the picture's track alone in a film of its own. A stream has no tracks to take it from: its sound could
            // only be muted, which opens it all the same, so it is VLC's
            guard let queue = player as? AVQueuePlayer, let film = a.tracks(withMediaType: .video).first else {
                fail(nil)
                return
            }
            let whole = AVMutableComposition()
            guard let track = whole.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid) else {
                fail(nil)
                return
            }
            do { try track.insertTimeRange(film.timeRange, of: film, at: .zero) } catch { fail(error as NSError); return }
            track.preferredTransform = film.preferredTransform
            let item = AVPlayerItem(asset: whole)
            if loops { looper = AVPlayerLooper(player: queue, templateItem: item) } else { queue.replaceCurrentItem(with: item) }
        case .heard:
            let item = AVPlayerItem(asset: a)
            let sounds = a.tracks(withMediaType: .audio)
            if sounds.isEmpty { fail(nil); return }
            let mine = round
            let mix = AVMutableAudioMix()
            mix.inputParameters = sounds.map { (t: AVAssetTrack) -> AVAudioMixInputParameters in
                let way = AVMutableAudioMixInputParameters(track: t)
                way.audioTapProcessor = SoundTap { [weak self] levels in
                    DispatchQueue.main.async { if let self = self, self.round == mine { self.told(.bands(levels)) } }
                }.tap()
                return way
            }
            item.audioMix = mix
            item.audioTimePitchAlgorithm = .timeDomain
            let words = AVPlayerItemLegibleOutput()
            words.suppressesPlayerRendering = true
            words.setDelegate(self, queue: DispatchQueue.main)
            item.add(words)
            player.replaceCurrentItem(with: item)
        case .corner:
            let item = AVPlayerItem(asset: a)
            item.audioTimePitchAlgorithm = .timeDomain
            player.replaceCurrentItem(with: item)
        }
    }

    // the item playing is another: a loop has a new one each time round
    private func look() {
        guard let item = player.currentItem else { itemWatch = nil; return }
        let mine = round
        itemWatch = item.observe(\.status, options: [.initial, .new]) { [weak self, weak item] _, _ in
            DispatchQueue.main.async {
                guard let self = self, let item = item, self.round == mine, item === self.player.currentItem else { return }
                if item.status == .failed { self.fail(item.error as NSError?) }
                else if item.status == .readyToPlay && !self.ready { self.arrive() }
            }
        }
    }

    private func arrive() {
        ready = true
        read()
        let mine = round
        let go: () -> Void = { [weak self] in
            guard let self = self, self.round == mine else { return }
            if self.wanted { self.player.rate = Float(self.rate) }
            self.told(.ready)
        }
        // (a stream with no end is not sought to where another player had reached)
        if from > 0 && duration > 0 { seek(from, go) } else { go() }
    }

    private func fail(_ why: NSError?) {
        // (never in the system's words, which may say where from)
        told(.failed("AVPlayer could not play it" + (why.map { " (\($0.domain) \($0.code))" } ?? "")))
    }

    // the tracks it can be heard and read in
    private func read() {
        options = []
        guard let a = asset, use != .silent else { return }
        for (kind, of) in [("audio", AVMediaCharacteristic.audible), ("text", AVMediaCharacteristic.legible)] {
            guard let group = a.mediaSelectionGroup(forMediaCharacteristic: of) else { continue }
            let all = group.options.filter { !$0.hasMediaCharacteristic(.containsOnlyForcedSubtitles) }
            for (i, o) in all.enumerated() { options.append((kind, String(i), o, group)) }
        }
    }

    // the player went on or stopped, and this program asked for neither: the corner's own buttons. Looked at again a
    // moment later, as it also stops by itself at its end, and where another app takes the sound
    private func changed() {
        guard use == .corner, ready, !over, playing != wanted else { return }
        let mine = round
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) { [weak self] in
            guard let self = self, self.round == mine, self.ready, !self.over, self.playing != self.wanted else { return }
            self.wanted = self.playing
            self.told(.held(self.wanted))
        }
    }

    var playing: Bool { player.timeControlStatus != .paused }
    var stalled: Bool { player.timeControlStatus == .waitingToPlayAtSpecifiedRate }
    var position: Double {
        let at = CMTimeGetSeconds(player.currentTime())
        return at.isFinite ? max(0.0, at) : 0.0
    }
    /// 0 for a stream with no end, and until it is known.
    var duration: Double {
        guard let item = player.currentItem else { return 0.0 }
        let long = CMTimeGetSeconds(item.duration)
        return long.isFinite ? max(0.0, long) : 0.0
    }
    var size: CGSize { player.currentItem?.presentationSize ?? .zero }
    /// Whether what it has in hand will play on to the end as it comes in.
    var playsThrough: Bool {
        guard ready, let item = player.currentItem else { return false }
        return item.isPlaybackLikelyToKeepUp || item.isPlaybackBufferFull
    }
    var bandwidth: Int {
        guard let seen = player.currentItem?.accessLog()?.events.last?.observedBitrate, seen.isFinite, seen > 0 else { return 0 }
        return Int(seen)
    }

    func set(_ on: Bool) {
        wanted = on
        if !ready { return }
        if !on { player.pause(); return }
        if over { seek(0.0) { [weak self] in self?.run() } } else { run() }
    }
    private func run() { if wanted && ready { player.rate = Float(rate) } }

    func seek(_ at: Double, _ then: @escaping () -> Void = {}) {
        over = false
        player.seek(to: CMTime(seconds: max(0.0, at), preferredTimescale: 600), toleranceBefore: .zero,
                    toleranceAfter: .zero) { _ in DispatchQueue.main.async(execute: then) }
    }

    /// Past 1 it is no louder: AVPlayer has no more to give.
    func sound(_ volume: Double, _ muted: Bool, _ rate: Double) {
        player.volume = Float(max(0.0, min(1.0, volume)))
        player.isMuted = muted || use == .silent
        self.rate = rate
        if ready && wanted && playing && abs(Double(player.rate) - rate) > 0.001 { player.rate = Float(rate) }
    }

    func fit(_ box: CGRect, _ cover: Bool) {
        placeSharp(surface, box)
        surface.film.videoGravity = cover ? .resizeAspectFill : .resizeAspect
    }

    /// Its tracks as MediaView has VLC's: id, kind, language, label and format.
    func tracks() -> [[String]] {
        options.map { [$0.id, $0.kind, PlayDeck.language($0.option), $0.option.displayName, ""] }
    }
    static func language(_ o: AVMediaSelectionOption) -> String {
        let tag = o.extendedLanguageTag ?? o.locale?.identifier ?? ""
        return tag == "und" ? "" : tag
    }

    /// A track heard or read, by its id; any other id of a text reads none.
    func select(_ kind: String, _ id: String) {
        guard let item = player.currentItem else { return }
        if let o = options.first(where: { $0.kind == kind && $0.id == id }) { item.select(o.option, in: o.group) }
        else if kind == "text", let group = options.first(where: { $0.kind == kind })?.group {
            item.select(nil, in: group)
            if !cues.isEmpty {
                cues = []
                told(.cues)
            }
        }
    }
    /// The first track of `kind` in `language`; where there is none, a text is none and the sound the file's own.
    func select(_ kind: String, in language: String) {
        func two(_ tag: String) -> String { String(tag.lowercased().prefix { $0 != "-" && $0 != "_" }) }
        let o = language.isEmpty ? nil : options.first { $0.kind == kind && two(PlayDeck.language($0.option)) == two(language) }
        if let o = o { select(kind, o.id) } else if kind == "text" { select(kind, "") }
    }

    /// MediaDiagnostics' `audio`, `video` and `audioTracks`.
    func says(_ field: String) -> String {
        func format(_ kind: AVMediaType) -> String? {
            guard let t = asset?.tracks(withMediaType: kind).first else { return nil }
            guard let all = t.formatDescriptions as? [CMFormatDescription], let d = all.first else { return "" }
            let n = CMFormatDescriptionGetMediaSubType(d)
            let bytes = [n >> 24, (n >> 16) & 0xff, (n >> 8) & 0xff, n & 0xff].map { UInt8($0) }
            return String(decoding: bytes, as: UTF8.self).trimmingCharacters(in: .whitespaces)
        }
        if !ready { return "" }
        switch field {
        case "audio": return use == .silent ? "none" : "audio/" + (format(.audio) ?? "stream")
        case "video": return size == .zero ? "none" : "video/" + (format(.video) ?? "stream") + " \(Int(size.width))x\(Int(size.height))"
        case "audioTracks": return tracks().filter { $0[1] == "audio" }.map { $0[2].isEmpty ? $0[3] : $0[2] }.joined(separator: ",")
        default: return ""
        }
    }

    func legibleOutput(_ output: AVPlayerItemLegibleOutput, didOutputAttributedStrings strings: [NSAttributedString],
                       nativeSampleBuffers nativeSamples: [Any], forItemTime itemTime: CMTime) {
        if strings == cues { return }
        cues = strings
        told(.cues)
    }

    // what it plays let go, the player kept
    private func empty() {
        ready = false
        over = false
        cues = []
        options = []
        itemWatch = nil
        looper?.disableLooping()
        looper = nil
        asset?.cancelLoading()
        asset = nil
        player.pause()
        (player as? AVQueuePlayer)?.removeAllItems()
        player.replaceCurrentItem(with: nil)
    }

    /// Let go for good.
    func cease() {
        round += 1
        told = { _ in }
        watches = []
        empty()
        surface.film.player = nil
        surface.removeFromSuperview()
    }
}

// MARK: - the sound listened to

/// A listener in AVPlayer's sound: it passes through untouched, and a mono window of it is made into 24 levels from 0 to 1
/// about thirty times a second, as Android's SpectrumTap makes them, so a visualizer looks alike on both.
final class SoundTap {
    static let size = 1024
    static let count = 24
    private static let low = 60.0, high = 3500.0
    private static let window: [Double] = (0..<size).map { 0.5 - 0.5 * cos(2.0 * Double.pi * Double($0) / Double(size - 1)) }
    private static let work = DispatchQueue(label: "everyui.spectrum", qos: .userInitiated)

    private let heard: ([Double]) -> Void
    // the sound's own thread's, from here on
    private var frame = [Float](repeating: 0, count: SoundTap.size)
    private var fill = 0
    private var rate = 48000.0
    private var channels = 1
    private var apart = true
    private var floats = true
    private var last = 0.0

    init(_ heard: @escaping ([Double]) -> Void) { self.heard = heard }

    // the tap as the SDK gives it: held by a reference to let go in some, as itself in others
    private static func whole(_ t: Unmanaged<MTAudioProcessingTap>) -> MTAudioProcessingTap { t.takeRetainedValue() }
    private static func whole(_ t: MTAudioProcessingTap) -> MTAudioProcessingTap { t }
    private static func made<T>(_ create: (UnsafeMutablePointer<T?>) -> OSStatus) -> T? {
        var t: T? = nil
        return create(&t) == noErr ? t : nil
    }
    private static func of(_ tap: MTAudioProcessingTap) -> SoundTap {
        Unmanaged<SoundTap>.fromOpaque(MTAudioProcessingTapGetStorage(tap)).takeUnretainedValue()
    }

    /// The tap, which keeps this until it is finalized; nil where none can be made, and nothing is heard of the sound.
    func tap() -> MTAudioProcessingTap? {
        let own = Unmanaged.passRetained(self)
        var calls = MTAudioProcessingTapCallbacks(
            version: kMTAudioProcessingTapCallbacksVersion_0,
            clientInfo: own.toOpaque(),
            init: { _, info, storage in storage.pointee = info },
            finalize: { tap in Unmanaged<SoundTap>.fromOpaque(MTAudioProcessingTapGetStorage(tap)).release() },
            prepare: { tap, _, format in SoundTap.of(tap).prepare(format.pointee) },
            unprepare: { _ in },
            process: { tap, frames, _, list, framesOut, flagsOut in
                if MTAudioProcessingTapGetSourceAudio(tap, frames, list, flagsOut, nil, framesOut) != noErr { return }
                SoundTap.of(tap).listen(list, Int(framesOut.pointee))
            })
        guard let t = SoundTap.made({ MTAudioProcessingTapCreate(kCFAllocatorDefault, &calls,
                                                                  kMTAudioProcessingTapCreationFlag_PreEffects, $0) }) else {
            own.release()
            return nil
        }
        return SoundTap.whole(t)
    }

    private func prepare(_ f: AudioStreamBasicDescription) {
        rate = f.mSampleRate > 0 ? f.mSampleRate : 48000.0
        channels = max(1, Int(f.mChannelsPerFrame))
        apart = f.mFormatFlags & kAudioFormatFlagIsNonInterleaved != 0
        floats = f.mFormatFlags & kAudioFormatFlagIsFloat != 0 && f.mBitsPerChannel == 32
        fill = 0
    }

    private func listen(_ list: UnsafeMutablePointer<AudioBufferList>, _ frames: Int) {
        let buffers = UnsafeMutableAudioBufferListPointer(list)
        guard floats, frames > 0, let first = buffers.first, let whole = first.mData else { return }
        let step = apart ? 1 : channels
        let held = Int(first.mDataByteSize) / MemoryLayout<Float>.size / step
        let count = min(frames, held)
        for i in 0..<count {
            var sum: Float = 0
            if apart {
                var n: Float = 0
                for b in buffers {
                    guard let data = b.mData, Int(b.mDataByteSize) >= (i + 1) * MemoryLayout<Float>.size else { continue }
                    sum += data.assumingMemoryBound(to: Float.self)[i]
                    n += 1
                }
                sum /= max(1, n)
            } else {
                let data = whole.assumingMemoryBound(to: Float.self)
                for c in 0..<channels { sum += data[i * channels + c] }
                sum /= Float(channels)
            }
            frame[fill] = sum
            fill += 1
            if fill < SoundTap.size { continue }
            let now = CACurrentMediaTime()
            if now - last >= 0.033 {
                last = now
                let taken = frame, hz = rate, tell = heard
                SoundTap.work.async { tell(SoundTap.bands(taken, hz)) }
            }
            // half the window kept, so one frame runs on into the next
            let half = SoundTap.size / 2
            for k in 0..<half { frame[k] = frame[k + half] }
            fill = half
        }
    }

    /// A window of mono samples (-1 to 1) as levels from 0 to 1, spaced by pitch from 60 Hz to 3.5 kHz: Android's
    /// SpectrumTap.bands, number for number.
    static func bands(_ frame: [Float], _ rate: Double) -> [Double] {
        var re = zip(frame, window).map { Double($0) * $1 }
        var im = [Double](repeating: 0, count: size)
        turn(&re, &im)
        let half = size / 2, bin = rate / Double(size), ratio = high / low
        func edge(_ b: Int) -> Int { Int(low * pow(ratio, Double(b) / Double(count)) / bin) }
        return (0..<count).map { b in
            let from = max(1, min(half - 1, edge(b))), to = max(from + 1, min(half, edge(b + 1)))
            var sum = 0.0
            for k in from..<to {
                let m = hypot(re[k], im[k]) / Double(half)
                sum += m * m
            }
            let db = 20.0 * log10((sum / Double(to - from)).squareRoot() + 1e-9)
            let level = max(0.0, min(1.0, (db + 70.0) / 64.0)) * (0.85 + 0.15 * Double(b) / Double(count))
            return max(0.0, min(1.0, level))
        }
    }

    // a Fourier transform in place, radix 2
    private static func turn(_ re: inout [Double], _ im: inout [Double]) {
        let n = re.count
        var j = 0
        for i in 1..<n {
            var bit = n >> 1
            while j & bit != 0 {
                j ^= bit
                bit >>= 1
            }
            j |= bit
            if i < j {
                re.swapAt(i, j)
                im.swapAt(i, j)
            }
        }
        var len = 2
        while len <= n {
            let angle = -2.0 * Double.pi / Double(len)
            let wr = cos(angle), wi = sin(angle)
            for start in stride(from: 0, to: n, by: len) {
                var cr = 1.0, ci = 0.0
                for a in start..<(start + len / 2) {
                    let b = a + len / 2
                    let vr = re[b] * cr - im[b] * ci, vi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - vr
                    im[b] = im[a] - vi
                    re[a] += vr
                    im[a] += vi
                    (cr, ci) = (cr * wr - ci * wi, cr * wi + ci * wr)
                }
            }
            len <<= 1
        }
    }
}

// MARK: - clips kept on the device

/// Where a clip asked to be kept (`MediaSupport.keepClip`) is kept: files in the app's caches, which the system empties
/// when it wants the room back, named by a digest of their address so that it is written nowhere. Bounded as Android's
/// is, at 200 MB, those played longest ago going first.
///
/// A clip plays from where it is the first time, and is fetched whole once it plays; each opening after is the file's.
final class ClipStore: NSObject, URLSessionDownloadDelegate {
    static let shared = ClipStore()
    static let limit = 200 << 20
    /// The most one clip may be: what is larger is no clip, and would push out all the others.
    static let most = 100 << 20

    private var under: [Int: URL] = [:]
    private var refused: Set<String> = []
    private lazy var session: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.urlCache = nil
        c.timeoutIntervalForRequest = 30
        return URLSession(configuration: c, delegate: self, delegateQueue: .main)
    }()

    static let folder: URL? = {
        guard let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first else { return nil }
        let at = caches.appendingPathComponent("everyui-clips", isDirectory: true)
        try? FileManager.default.createDirectory(at: at, withIntermediateDirectories: true)
        return at
    }()

    /// Whether `url` is a file of a server's, rather than a stream's list, whose parts are elsewhere.
    static func keeps(_ url: URL) -> Bool {
        guard let scheme = url.scheme?.lowercased(), scheme == "http" || scheme == "https" else { return false }
        return !["m3u8", "m3u", "mpd", "pls"].contains(url.pathExtension.lowercased())
    }

    private static func place(_ url: URL) -> URL? {
        let digest = SHA256.hash(data: Data(url.absoluteString.utf8)).map { String(format: "%02x", $0) }.joined()
        // (AVPlayer goes by what a file is called)
        let kind = url.pathExtension.lowercased()
        let plain = !kind.isEmpty && kind.count <= 5 && kind.allSatisfy { $0.isASCII && ($0.isLetter || $0.isNumber) }
        return folder?.appendingPathComponent(digest + "." + (plain ? kind : "mp4"))
    }

    /// The file `url` is kept in, now the one played last; nil where it is not kept.
    static func held(_ url: URL) -> URL? {
        guard let at = place(url), FileManager.default.fileExists(atPath: at.path) else { return nil }
        try? FileManager.default.setAttributes([.modificationDate: Date()], ofItemAtPath: at.path)
        return at
    }

    /// `url` fetched with `headers` and kept, unless it is already or it turned out to be no clip.
    static func keep(_ url: URL, _ headers: PinHeaders) {
        let s = shared
        guard held(url) == nil, !s.refused.contains(url.absoluteString), !s.under.values.contains(url),
              case .free = Pins.at(url.absoluteString, url) else { return }
        var r = URLRequest(url: url)
        for h in headers { r.setValue(h.value, forHTTPHeaderField: h.name) }
        let task = s.session.downloadTask(with: r)
        task.priority = URLSessionTask.lowPriority
        s.under[task.taskIdentifier] = url
        task.resume()
    }

    // sent on to another origin it takes none of its headers along, and to one held to a key it is not followed
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        guard let to = request.url, let was = task.currentRequest?.url, case .free = Pins.at(to.absoluteString, to) else {
            completionHandler(nil)
            return
        }
        let same = to.scheme == was.scheme && to.host == was.host && to.port == was.port
        completionHandler(same ? request : URLRequest(url: to))
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64,
                    totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        // one that does not say how long it is may have no end
        if totalBytesExpectedToWrite <= 0 || totalBytesExpectedToWrite > Int64(ClipStore.most) {
            if let url = under[downloadTask.taskIdentifier] { refused.insert(url.absoluteString) }
            downloadTask.cancel()
        }
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let url = under[downloadTask.taskIdentifier], let at = ClipStore.place(url),
              let r = downloadTask.response as? HTTPURLResponse, r.statusCode == 200,
              !(r.mimeType ?? "").lowercased().hasPrefix("text/") else { return }
        let size = (try? FileManager.default.attributesOfItem(atPath: location.path))?[.size] as? NSNumber
        guard let bytes = size?.intValue, bytes > 0, bytes <= ClipStore.most else { return }
        try? FileManager.default.removeItem(at: at)
        do { try FileManager.default.moveItem(at: location, to: at) } catch { return }
        try? FileManager.default.setAttributes([.modificationDate: Date()], ofItemAtPath: at.path)
        ClipStore.trim()
        print("[ui] media: a clip kept, \(bytes) bytes")
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        under[task.taskIdentifier] = nil
    }

    private static func trim() {
        let keys: Set<URLResourceKey> = [.contentModificationDateKey, .fileSizeKey]
        guard let at = folder, let all = try? FileManager.default.contentsOfDirectory(at: at,
            includingPropertiesForKeys: Array(keys)) else { return }
        var files = all.map { u -> (url: URL, when: Date, size: Int) in
            let v = try? u.resourceValues(forKeys: keys)
            return (u, v?.contentModificationDate ?? .distantPast, v?.fileSize ?? 0)
        }
        files.sort { $0.when < $1.when }
        var total = files.reduce(0) { $0 + $1.size }
        for f in files where total > limit {
            if (try? FileManager.default.removeItem(at: f.url)) != nil { total -= f.size }
        }
    }
}

// MARK: - the media servers of the local network

/// The Jellyfin, Emby and Plex servers on the local network (Platform.findMediaServers), by the questions Android asks
/// them: "who is JellyfinServer?" and "who is EmbyServer?" on UDP 7359, and Plex's `M-SEARCH` on 32414.
///
/// Android asks the whole network at once, by a broadcast. Here that takes an entitlement Apple grants on request
/// (com.apple.developer.networking.multicast), so each address of the network is asked by itself, which takes none:
/// small questions to at most 254 addresses, asked again twice while it listens. It takes the person's leave for the
/// local network, which the system asks for at the first search, and so the app's NSLocalNetworkUsageDescription: with
/// none in the Info.plist nothing is asked of anybody.
enum ServerSearch {
    static let queue = DispatchQueue(label: "everyui.servers", qos: .userInitiated)
    struct Found {
        let kind: String
        let name: String
        let id: String
        let address: String
    }

    /// `done` on the main queue, with what answered in `seconds`.
    static func find(_ seconds: Double, _ done: @escaping ([Found]) -> Void) {
        let why = Bundle.main.object(forInfoDictionaryKey: "NSLocalNetworkUsageDescription") as? String ?? ""
        if why.isEmpty {
            print("[ui] media servers: not looked for, as the app's Info.plist has no NSLocalNetworkUsageDescription")
            DispatchQueue.main.async { done([]) }
            return
        }
        queue.async {
            let (found, hosts) = ask(seconds)
            DispatchQueue.main.async { quiet(found, hosts, done) }
        }
    }

    /// This device's IPv4 addresses on Wi-Fi and Ethernet, where they are a home's or an office's own (RFC 1918), and the
    /// addresses beside each: its network, or the 256 around it of a larger one.
    private static func neighbours() -> [UInt32] {
        var list: UnsafeMutablePointer<ifaddrs>? = nil
        guard getifaddrs(&list) == 0 else { return [] }
        defer { freeifaddrs(list) }
        var hosts: [UInt32] = []
        var seen: Set<UInt32> = []
        var own: Set<UInt32> = []
        var next = list
        while let i = next {
            next = i.pointee.ifa_next
            guard String(cString: i.pointee.ifa_name).hasPrefix("en"), i.pointee.ifa_flags & UInt32(IFF_UP) != 0,
                  let a = i.pointee.ifa_addr, a.pointee.sa_family == sa_family_t(AF_INET),
                  let m = i.pointee.ifa_netmask else { continue }
            func number(_ p: UnsafeMutablePointer<sockaddr>) -> UInt32 {
                p.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { UInt32(bigEndian: $0.pointee.sin_addr.s_addr) }
            }
            let at = number(a), mask = number(m) | 0xffff_ff00
            let home = at >> 24 == 10 || at >> 20 == 0xac1 || at >> 16 == 0xc0a8
            if !home || mask == UInt32.max { continue }
            own.insert(at)
            let first = at & mask, final = at | ~mask
            if final - first < 2 { continue }
            for h in (first + 1)..<final where seen.insert(h).inserted { hosts.append(h) }
        }
        return hosts.filter { !own.contains($0) }
    }

    private static func dotted(_ h: UInt32) -> String { "\(h >> 24).\((h >> 16) & 255).\((h >> 8) & 255).\(h & 255)" }

    private static func opened() -> Int32 {
        let s = socket(AF_INET, SOCK_DGRAM, 0)
        if s >= 0 { _ = fcntl(s, F_SETFL, O_NONBLOCK) }
        return s
    }

    private static func send(_ s: Int32, _ words: [UInt8], _ host: UInt32, _ port: UInt16) {
        var to = sockaddr_in()
        to.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        to.sin_family = sa_family_t(AF_INET)
        to.sin_port = port.bigEndian
        to.sin_addr.s_addr = host.bigEndian
        // (one that cannot be reached must not stop the others being asked)
        _ = withUnsafePointer(to: &to) { p in
            p.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                sendto(s, words, words.count, 0, $0, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
    }

    private static func receive(_ s: Int32) -> (words: String, from: UInt32)? {
        let most = 4096
        var bytes = [UInt8](repeating: 0, count: most)
        var from = sockaddr_in()
        var long = socklen_t(MemoryLayout<sockaddr_in>.size)
        let n = withUnsafeMutablePointer(to: &from) { p in
            p.withMemoryRebound(to: sockaddr.self, capacity: 1) { recvfrom(s, &bytes, most, 0, $0, &long) }
        }
        if n <= 0 { return nil }
        return (String(decoding: bytes[0..<n], as: UTF8.self), UInt32(bigEndian: from.sin_addr.s_addr))
    }

    private static func ask(_ seconds: Double) -> ([Found], Set<UInt32>) {
        let hosts = neighbours()
        let beside = Set(hosts)
        let kinds: [(kind: String, words: [UInt8], port: UInt16, socket: Int32)] = [
            ("jellyfin", Array("who is JellyfinServer?".utf8), 7359, opened()),
            ("emby", Array("who is EmbyServer?".utf8), 7359, opened()),
            ("plex", Array("M-SEARCH * HTTP/1.1\r\n\r\n".utf8), 32414, opened())]
        defer { for k in kinds where k.socket >= 0 { close(k.socket) } }
        var found: [String: Found] = [:]
        var answered: Set<UInt32> = []
        func hear() {
            for k in kinds where k.socket >= 0 {
                while let (words, from) = receive(k.socket) {
                    if !beside.contains(from) { continue }
                    answered.insert(from)
                    if let f = k.kind == "plex" ? plex(words, from) : json(k.kind, words) { found[f.kind + " " + f.id] = f }
                }
            }
        }
        let begun = CACurrentMediaTime()
        let long = max(0.5, seconds)
        // asked at once, and again a third and two thirds of the way through: the first may go nowhere while the system
        // asks the person, or while the network finds out who is there
        for turn in 0..<3 {
            for (i, h) in hosts.enumerated() {
                for k in kinds where k.socket >= 0 { send(k.socket, k.words, h, k.port) }
                if i % 8 == 7 {
                    usleep(4000)
                    hear()
                }
            }
            let until = begun + long * Double(turn + 1) / 3.0
            while CACurrentMediaTime() < until {
                usleep(50_000)
                hear()
            }
        }
        return (Array(found.values), answered)
    }

    /// `{"Address":"http://192.168.1.50:8096","Id":"…","Name":"fileserver"}`
    private static func json(_ kind: String, _ words: String) -> Found? {
        guard let o = (try? JSONSerialization.jsonObject(with: Data(words.utf8))) as? [String: Any],
              let id = o["Id"] as? String, !id.isEmpty, var at = o["Address"] as? String,
              let u = URL(string: at), u.host != nil, ["http", "https"].contains(u.scheme?.lowercased() ?? "") else { return nil }
        if at.hasSuffix("/") { at.removeLast() }
        return Found(kind: kind, name: o["Name"] as? String ?? at, id: id, address: at)
    }

    /// `HTTP/1.0 200 OK`, then `Name: …`, `Port: 32400`, `Resource-Identifier: …`, answered from the server's address.
    private static func plex(_ words: String, _ from: UInt32) -> Found? {
        var said: [String: String] = [:]
        for line in words.components(separatedBy: .newlines).dropFirst() {
            guard let colon = line.firstIndex(of: ":") else { continue }
            said[line[..<colon].trimmingCharacters(in: .whitespaces).lowercased()] =
                line[line.index(after: colon)...].trimmingCharacters(in: .whitespaces)
        }
        guard let id = said["resource-identifier"], !id.isEmpty else { return nil }
        let port = said["port"].flatMap { UInt16($0) } ?? 32400
        return Found(kind: "plex", name: said["name"] ?? dotted(from), id: id, address: "http://\(dotted(from)):\(port)")
    }

    /// A Jellyfin can keep quiet (its discovery turned off): asked by its public page, which needs no sign-in, on each
    /// machine that answered for something else. Then `done`, in order.
    private static func quiet(_ found: [Found], _ hosts: Set<UInt32>, _ done: @escaping ([Found]) -> Void) {
        var all = found
        let session = URLSession(configuration: .ephemeral, delegate: Stay(), delegateQueue: .main)
        let group = DispatchGroup()
        for h in hosts.map(dotted) where !found.contains(where: { $0.kind == "jellyfin" && $0.address.contains("//\(h):") }) {
            let base = "http://\(h):8096"
            guard let url = URL(string: base + "/System/Info/Public"), case .free = Pins.at(url.absoluteString, url) else { continue }
            var r = URLRequest(url: url)
            r.timeoutInterval = 1.0
            group.enter()
            session.dataTask(with: r) { data, _, _ in
                if let d = data, let o = (try? JSONSerialization.jsonObject(with: d)) as? [String: Any],
                   let id = o["Id"] as? String, !id.isEmpty,
                   (o["ProductName"] as? String ?? "").lowercased().contains("jellyfin"),
                   !all.contains(where: { $0.kind == "jellyfin" && $0.id == id }) {
                    all.append(Found(kind: "jellyfin", name: o["ServerName"] as? String ?? h, id: id, address: base))
                }
                group.leave()
            }.resume()
        }
        session.finishTasksAndInvalidate()
        group.notify(queue: .main) {
            done(all.sorted { ($0.kind, $0.name.lowercased()) < ($1.kind, $1.name.lowercased()) })
        }
    }

    // sent elsewhere, it goes nowhere
    private final class Stay: NSObject, URLSessionTaskDelegate {
        func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                        newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
            completionHandler(nil)
        }
    }
}

/// `found` told each server's kind, name, id and address in turn.
func uiFindMediaServers(_ seconds: V, _ found: V) -> V {
    let held = RtHeld.hold(found)
    ServerSearch.find(dbl(seconds)) { all in
        RtHeld.release(held)
        RtGuard("the media servers", found, [rtArr(all.flatMap { [V.vStr($0.kind), V.vStr($0.name), V.vStr($0.id), V.vStr($0.address)] })])
    }
    return .vNull
}

#if canImport(TVVLCKit) || canImport(MobileVLCKit)

// MARK: - a node's playing handed over

extension MediaView {
    /// The source opened in AVPlayer instead of VLC, where that is what it takes; false, and it is VLC's.
    func lead(_ at: URL, _ session: RelaySession) -> Bool {
        guard session.film == .direct, undecked != source, PlayDeck.carries(headers) else { return false }
        let d: PlayDeck
        if let c = corner, c.up, let now = deck {
            // the next of a series goes on in the corner
            guard Corner.takes(at) else { return false }
            d = now
        } else if quiet && looping { d = PlayDeck(.silent, true) }
        else if listening && (at.isFileURL || ClipStore.keeps(at)) { d = PlayDeck(.heard, video) }
        else { return false }
        if d !== deck {
            dropDeck()
            deck = d
            listen(d)
            insertSubview(d.surface, aboveSubview: canvas)
        }
        d.loops = looping
        opening = true
        if !quiet { MediaSession.play(about != nil) }
        d.sound(volume, muted, rate)
        fit()
        d.open(at, from, PlayDeck.agent(headers))
        d.set(wanted)
        return true
    }

    func listen(_ d: PlayDeck) {
        d.told = { [weak self, weak d] word in
            if let self = self, let d = d, self.deck === d { self.deckSaid(d, word) }
        }
    }

    private func deckSaid(_ d: PlayDeck, _ word: PlayDeck.Word) {
        switch word {
        case .ready:
            ready = true
            opening = false
            landing = nil
            if let at = pending { d.seek(at) }
            pending = nil
            sound()
            fit()
            keep()
            clearLeaving()
            if reopened { reopened = false } else { tell("ready") }
            tell("mixing")
            speak()
        case .ended:
            if looping {
                d.seek(0.0)
                d.set(wanted)
            } else {
                speak()
                tell("ended")
            }
        case .failed(let why):
            if ready {
                print("[ui] media: " + why)
                failure = why
                tell("error")
                return
            }
            print("[ui] media: " + why + ": VLC's")
            undecked = source
            start = pending ?? from
            dropDeck()
            open()
        case .held(let on):
            // (one stopped for another app is said as that)
            if interrupted { return }
            wanted = on
            tell(on ? "resumed" : "paused")
            speak()
        case .cues: RtGuardIn(self, "a player", heard, [.vStr("cues")])
        case .bands(let levels):
            bands = levels
            RtGuardIn(self, "a player", heard, [.vStr("bands")])
        }
    }

    /// AVPlayer let go, and the corner with it.
    func dropDeck() {
        let d = deck, c = corner
        deck = nil
        corner = nil
        c?.end()
        let spoke = !(d?.cues.isEmpty ?? true)
        d?.cease()
        // (a turn later: whoever set the source is done by then)
        if spoke { DispatchQueue.main.async { [weak self] in
            if let self = self { RtGuardIn(self, "a player", self.heard, [.vStr("cues")]) }
        } }
    }

    func clearLeaving() {
        leaving?.cease()
        leaving = nil
    }

    /// Opened again where it had reached, which the app is not told.
    func again() {
        start = position
        reopened = ready || reopened
        open()
    }

    /// The clip playing from elsewhere fetched, to be played from the device the next time.
    func keep() {
        guard let u = toKeep else { return }
        toKeep = nil
        ClipStore.keep(u, carried)
    }

    /// What was opened with no sound heard from now on.
    func unquiet() {
        guard quiet else { return }
        quiet = false
        if deck == nil && player == nil { return }
        // a loop was opened with none at all; one still opening has no tracks to choose from yet
        guard deck == nil, !looping, ready, let p = player else { again(); return }
        MediaSession.play(about != nil)
        let all = tracks().filter { $0[1] == "audio" }
        let tongue = MediaView.language(hear)
        let own = all.first { !tongue.isEmpty && $0[2] == tongue } ?? all.first
        if let id = quietTrack ?? own.flatMap({ Int32($0[0]) }) { p.currentAudioTrackIndex = id }
        sound()
    }

    /// Back from the corner: VLC opens it again where it had reached, under AVPlayer's last picture. With the app behind
    /// another, once it is in front again, as VLC draws nothing there; and not where it has ended.
    func handBack() {
        guard let d = deck, corner == nil, !d.over else { return }
        if UIApplication.shared.applicationState == .background {
            var heard: NSObjectProtocol? = nil
            heard = NotificationCenter.default.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil,
                                                           queue: .main) { [weak self, weak d] _ in
                if let h = heard { NotificationCenter.default.removeObserver(h) }
                heard = nil
                if let self = self, let d = d, self.deck === d { self.handBack() }
            }
            return
        }
        start = d.position
        reopened = true
        clearLeaving()
        leaving = d
        deck = nil
        d.set(false)
        open()
    }

    /// Whether AVPlayer, which alone plays in a corner, can take over what this plays.
    var cornerable: Bool {
        guard video, !quiet, !awaiting, !spent, !source.isEmpty, undecked != source, deck == nil || corner != nil,
              let r = relay, r.film == .direct, PlayDeck.carries(headers) else { return false }
        return Corner.takes(MediaView.address(source))
    }

    /// The video on the screen that a corner would be for: what the app says is playing, else the largest.
    static var shown: MediaView? {
        let all = live.allObjects.filter {
            $0.video && !$0.quiet && !$0.source.isEmpty && ($0.window != nil || $0.corner != nil) &&
                ($0.player != nil || $0.deck != nil || $0.awaiting)
        }
        func area(_ m: MediaView) -> CGFloat { m.bounds.width * m.bounds.height }
        return all.first { $0 === speaking } ?? all.max { area($0) < area($1) }
    }
}

// MARK: - a corner of the screen

/// A video in a corner of the screen over whatever the viewer does next (AVPictureInPictureController), which only
/// AVPlayer can be put in: it opens the video where VLC has it, out of sight behind it, and takes over as it is ready to
/// go. Coming back, or closed there, VLC has it again (MediaView.handBack).
///
/// The app hears `corner` as it is there, `cornerback` as the viewer comes back from it (the app shows the video's screen
/// again, where it had left it), `cornerclosed` as they close it, with `paused`, and `cornererror` where it could not go.
final class Corner: NSObject, AVPictureInPictureControllerDelegate {
    /// The one there, or on its way: it holds its view, so a screen left behind does not take the video with it.
    static var current: Corner? = nil
    private enum Stage { case opening, starting, up, over }

    let view: MediaView
    private let deck: PlayDeck
    private var stage = Stage.opening
    private var controller: AVPictureInPictureController? = nil
    private var watch: NSKeyValueObservation? = nil
    private var back = false
    /// Whether it is there, rather than on its way.
    var up: Bool { stage == .up }

    /// Whether this device has one, and the app may play on in the background, without which nothing plays there.
    static var possible: Bool {
        let modes = Bundle.main.object(forInfoDictionaryKey: "UIBackgroundModes") as? [String] ?? []
        return modes.contains("audio") && AVPictureInPictureController.isPictureInPictureSupported()
    }

    /// Whether `url` is, by its name, of a kind AVPlayer plays. One that does not say is not promised.
    static func takes(_ url: URL) -> Bool { ["m3u8", "mp4", "m4v", "mov"].contains(url.pathExtension.lowercased()) }

    init(_ view: MediaView) {
        self.view = view
        deck = PlayDeck(.corner, true)
        super.init()
    }

    func start() {
        Corner.current = self
        view.corner = self
        // behind VLC's picture, and so out of sight, but on the screen, without which the system offers no corner
        view.insertSubview(deck.surface, at: 0)
        deck.fit(view.bounds, view.cover)
        deck.told = { [weak self] word in
            guard let self = self, self.stage == .opening else { return }
            switch word {
            case .ready: self.ready()
            case .failed(let why):
                print("[ui] media: no corner: " + why)
                self.view.undecked = self.view.source
                self.fail()
            default: break
            }
        }
        deck.sound(0.0, true, 1.0)
        deck.open(MediaView.address(view.source), view.position, PlayDeck.agent(view.headers))
        DispatchQueue.main.asyncAfter(deadline: .now() + 12.0) { [weak self] in
            guard let self = self, self.stage == .opening || self.stage == .starting else { return }
            print("[ui] media: no corner: not ready in time")
            self.fail()
        }
    }

    private func ready() {
        if controller != nil { return }
        let c = AVPictureInPictureController(contentSource: .init(playerLayer: deck.surface.film))
        c.delegate = self
        controller = c
        watch = c.observe(\.isPictureInPicturePossible, options: [.initial, .new]) { [weak self] _, _ in
            DispatchQueue.main.async { self?.cross() }
        }
    }

    // AVPlayer takes over where VLC has reached
    private func cross() {
        guard stage == .opening, let c = controller, c.isPictureInPicturePossible else { return }
        stage = .starting
        watch = nil
        let at = view.position
        let all = view.tracks()
        func tongue(_ kind: String, _ id: Int32) -> String { all.first { $0[1] == kind && $0[0] == String(id) }?[2] ?? "" }
        let p = view.player
        let heard = tongue("audio", p?.currentAudioTrackIndex ?? -1), read = tongue("text", p?.currentVideoSubTitleIndex ?? -1)
        MediaSession.play(view.about != nil)
        view.deck = deck
        view.listen(deck)
        p?.pause()
        view.bringSubviewToFront(deck.surface)
        deck.loops = view.looping
        view.sound()
        view.fit()
        deck.select("audio", in: heard)
        deck.select("text", in: read)
        let go: () -> Void = { [weak self] in
            guard let self = self, self.stage == .starting else { return }
            self.deck.set(self.view.wanted)
            self.controller?.startPictureInPicture()
        }
        if deck.duration > 0 { deck.seek(at, go) } else { go() }
    }

    private func fail() {
        let crossed = stage == .starting
        finish()
        if crossed { view.deck = nil }
        deck.cease()
        if crossed {
            view.sound()
            if view.wanted { view.player?.play() }
        }
        view.tell("cornererror")
    }

    private func finish() {
        stage = .over
        watch = nil
        if Corner.current === self { Corner.current = nil }
        if view.corner === self { view.corner = nil }
    }

    /// Given up by the program: a source AVPlayer cannot take, the player let go, or another source on the way there.
    func end() {
        if stage == .over { return }
        let there = stage == .up || stage == .starting
        finish()
        if there { controller?.stopPictureInPicture() }
        controller?.delegate = nil
        controller = nil
        deck.cease()
    }

    func pictureInPictureControllerDidStartPictureInPicture(_ c: AVPictureInPictureController) {
        guard stage == .starting else { return }
        stage = .up
        // (VLC's own stop is no end of this)
        if let p = view.player {
            p.delegate = nil
            p.stop()
            p.delegate = view
        }
        view.tell("corner")
        view.speak()
    }

    func pictureInPictureController(_ c: AVPictureInPictureController,
                                    failedToStartPictureInPictureWithError error: Error) {
        guard stage == .starting else { return }
        let why = error as NSError
        print("[ui] media: no corner: \(why.domain) \(why.code)")
        fail()
    }

    func pictureInPictureController(_ c: AVPictureInPictureController,
        restoreUserInterfaceForPictureInPictureStopWithCompletionHandler completionHandler: @escaping (Bool) -> Void) {
        back = true
        if stage != .over { view.tell("cornerback") }
        // a turn later: the app has its screen back by then, and the picture goes to where the video is on it
        DispatchQueue.main.async { completionHandler(true) }
    }

    func pictureInPictureControllerDidStopPictureInPicture(_ c: AVPictureInPictureController) {
        guard stage == .up || stage == .starting else { return }
        finish()
        if !back {
            deck.set(false)
            view.tell("cornerclosed")
            if view.wanted {
                view.wanted = false
                view.tell("paused")
            }
            view.speak()
        }
        view.handBack()
    }
}

/// Whether what plays can go on in a corner of the screen; with nothing playing, whether this device and this app can.
func uiCorners() -> V {
    guard Corner.possible else { return .vBool(false) }
    return .vBool(MediaView.shown.map { $0.cornerable } ?? true)
}

/// What is playing sent there. True where it is there or on its way, which takes a moment: the player says which.
func uiToCorner() -> V {
    if Corner.current != nil { return .vBool(true) }
    guard Corner.possible, UIApplication.shared.applicationState == .active, let m = MediaView.shown, m.window != nil,
          m.ready, m.cornerable else { return .vBool(false) }
    Corner(m).start()
    return .vBool(true)
}

func uiMediaCornered(_ node: V) -> V { .vBool(mediaView(node)?.corner != nil) }

/// Listened to for its spectrum from the next source on, and the levels last heard.
func uiMediaSpectrum(_ node: V, _ on: V) -> V { mediaView(node)?.listening = rtB(on); return .vNull }
func uiMediaBands(_ node: V) -> V { rtArr((mediaView(node)?.bands ?? []).map { V.vDbl($0) }) }

/// The next source kept on the device once it plays.
func uiMediaCached(_ node: V, _ on: V) -> V { mediaView(node)?.keeping = rtB(on); return .vNull }

func uiMediaPlaysThrough(_ node: V) -> V { .vBool(mediaView(node)?.deck?.playsThrough ?? true) }

/// Whether what plays can have its listening aids: VLC's are its own, and AVPlayer has none.
func uiMediaAidsReach(_ node: V) -> V { .vBool(mediaView(node).map { $0.deck == nil } ?? false) }

/// The words on the screen, where AVPlayer hands them over; VLC draws its own.
func uiMediaCues(_ node: V) -> V { .vStr((mediaView(node)?.deck?.cues ?? []).map { $0.string }.joined(separator: "\n")) }

/// The same as they are styled and placed, each: how far down the picture (-1 for its foot), how its lines are set
/// (start, middle, end), how many runs, and of each run its words, its weight, "italic" or "", and its colour.
func uiMediaCueList(_ node: V) -> V {
    func key(_ k: CFString) -> NSAttributedString.Key { NSAttributedString.Key(rawValue: k as String) }
    let bold = key(kCMTextMarkupAttribute_BoldStyle), italic = key(kCMTextMarkupAttribute_ItalicStyle)
    let colour = key(kCMTextMarkupAttribute_ForegroundColorARGB), set = key(kCMTextMarkupAttribute_Alignment)
    let down = key(kCMTextMarkupAttribute_OrthogonalLinePositionPercentageRelativeToWritingDirection)
    var out: [V] = []
    for cue in mediaView(node)?.deck?.cues ?? [] where cue.length > 0 {
        let whole = cue.attributes(at: 0, effectiveRange: nil)
        let line = (whole[down] as? NSNumber)?.doubleValue ?? 100.0
        var align = "middle"
        if let a = whole[set] as? String {
            if a == kCMTextMarkupAlignmentType_Start as String || a == kCMTextMarkupAlignmentType_Left as String { align = "start" }
            else if a == kCMTextMarkupAlignmentType_End as String || a == kCMTextMarkupAlignmentType_Right as String { align = "end" }
        }
        var runs: [V] = []
        cue.enumerateAttributes(in: NSRange(location: 0, length: cue.length)) { a, range, _ in
            var hex = ""
            if let c = a[colour] as? [NSNumber], c.count == 4 {
                hex = "#" + c.dropFirst().map { String(format: "%02x", Int(max(0.0, min(1.0, $0.doubleValue)) * 255.0)) }.joined()
            }
            let words = (cue.string as NSString).substring(with: range)
            let heavy = (a[bold] as? NSNumber)?.boolValue == true, sloped = (a[italic] as? NSNumber)?.boolValue == true
            let run: [V] = [.vStr(words), .vStr(heavy ? "700" : "0"), .vStr(sloped ? "italic" : ""), .vStr(hex)]
            runs.append(contentsOf: run)
        }
        let place: [V] = [.vStr(line < 75.0 ? String(line / 100.0) : "-1"), .vStr(align), .vStr(String(runs.count / 4))]
        out.append(contentsOf: place)
        out.append(contentsOf: runs)
    }
    return rtArr(out)
}

#else

// built without VLCKit: no player, and so nothing to hand over
func uiCorners() -> V { .vBool(false) }
func uiToCorner() -> V { .vBool(false) }
func uiMediaCornered(_ node: V) -> V { .vBool(false) }
func uiMediaSpectrum(_ node: V, _ on: V) -> V { .vNull }
func uiMediaBands(_ node: V) -> V { rtArr([]) }
func uiMediaCached(_ node: V, _ on: V) -> V { .vNull }
func uiMediaPlaysThrough(_ node: V) -> V { .vBool(true) }
func uiMediaAidsReach(_ node: V) -> V { .vBool(false) }
func uiMediaCues(_ node: V) -> V { .vStr("") }
func uiMediaCueList(_ node: V) -> V { rtArr([]) }

#endif
