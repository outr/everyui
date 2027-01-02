// everyui — the platform under the app on Apple devices (everyui.render.Platform): when its frames run, what runs
// between them, the network's coming and going, and what the device says of itself.
//
// The program is the main thread's alone. Its objects are in one list and counted without a lock, its names, shapes,
// caches and globals are tables nothing guards (ScalaRuntime.swift), and the collector walks all of it: a closure of
// the program's run on another thread would race with every one of these. So what goes to another thread is this
// runtime's own work (a file written, a body of text read), never a closure of the program's.

import Foundation
import MediaAccessibility
import Network
import QuartzCore
import UIKit
import os

// MARK: - frames

/// The display's frames: each closure asked for (Platform.nextFrame) run once at the next of them, and the program's own
/// loop at every one where it has one (uiAnimate). The display link is stopped while nothing is asked of it, so a screen
/// at rest wakes the device for nothing. On the main thread.
final class FrameClock: NSObject {
    static let shared = FrameClock()
    private var link: CADisplayLink? = nil
    private var asked: [V] = []
    /// What hears how long each frame took (Platform.frameTimings), and the frame run and not yet told of: when the
    /// display asked for it, and when the program was done with it.
    private var timed: [V] = []
    private var timing: (asked: Double, built: Double)? = nil
    /// How often the display last ran the link, in Hz; 0 before it has.
    private var granted = 0.0

    private override init() {
        super.init()
        RtHeld.providers.append { [unowned self] in self.asked + self.timed }
    }

    func next(_ f: V) {
        asked.append(f)
        run()
    }

    func time(_ f: V) { timed.append(f) }

    /// The link going: made the first time, at the display's fastest. A ProMotion iPhone gives an app no more than 60 Hz
    /// unless its Info.plist says CADisableMinimumFrameDurationOnPhone; an iPad needs no such word.
    func run() {
        if link == nil {
            QuietTurn.watch()
            let made = CADisplayLink(target: self, selector: #selector(FrameClock.frame(_:)))
            let most = Float(UIScreen.main.maximumFramesPerSecond)
            if most > 60 { made.preferredFrameRateRange = CAFrameRateRange(minimum: 60, maximum: most, preferred: most) }
            made.add(to: .main, forMode: .common)
            link = made
        }
        link?.isPaused = false
    }

    /// Whether no frame is waited for.
    var resting: Bool { link?.isPaused ?? true }

    /// How often frames come, in Hz: as the display last gave them, which is less than it can do in Low Power Mode, as it
    /// grows hot, and on an iPhone held to 60.
    var rate: Double {
        if granted > 0 { return granted }
        let most = Double(UIScreen.main.maximumFramesPerSecond)
        #if os(iOS)
        if most > 60, UIDevice.current.userInterfaceIdiom == .phone,
           (Bundle.main.object(forInfoDictionaryKey: "CADisableMinimumFrameDurationOnPhone") as? Bool) != true { return 60 }
        #endif
        return most
    }

    @objc func frame(_ link: CADisplayLink) {
        let period = link.targetTimestamp - link.timestamp
        if period > 1.0 / 250.0 && period < 1.0 / 20.0 { granted = 1.0 / period }
        // (one that asks for the next frame is not run again in this one)
        let now = asked
        asked = []
        for f in now { RtGuard("a frame", f, []) }
        if rtIsFn(UI.tick) { RtGuard("a frame", UI.tick, []) }
        if !timed.isEmpty { timing = (link.timestamp, CACurrentMediaTime()) }
        if asked.isEmpty && !rtIsFn(UI.tick) { link.isPaused = true }
        QuietTurn.overdue()
        count()
    }

    /// The frame just drawn told to what hears of it, in milliseconds: from when the display asked for it until all of it
    /// was handed on to be drawn, and how much of that was up to the program's being done with it.
    func told() {
        guard let t = timing else { return }
        timing = nil
        let ms = (CACurrentMediaTime() - t.asked) * 1000.0
        for f in timed { RtGuard("a frame's time", f, [.vDbl(ms), .vDbl((t.built - t.asked) * 1000.0)]) }
    }

    /// What the frames of each second that had some cost in memory, on the console.
    private func count() {
        UI.frames += 1
        UI.allocs += Rt.allocatedTotal - UI.allocsAt
        UI.allocsAt = Rt.allocatedTotal
        let now = CACurrentMediaTime()
        if now - UI.reported < 1.0 { return }
        print(String(format: "[ui] collect n=%d avg=%.2fms max=%.2fms per.frame=%.2fms allocs/frame=%d live=%d",
                     UI.collections, UI.collections > 0 ? UI.collectMs / Double(UI.collections) : 0, UI.collectMaxMs,
                     UI.collectMs / Double(UI.frames), UI.allocs / UI.frames, Rt.live))
        UI.frames = 0; UI.collections = 0; UI.allocs = 0; UI.collectMs = 0; UI.collectMaxMs = 0; UI.reported = now
    }
}

/// Run `tick` (a Scala closure) once per display refresh.
func uiAnimate(_ tick: V) -> V {
    UI.tick = tick
    FrameClock.shared.run()
    return .vNull
}

/// `f()` once, on the display's next frame, before it is drawn.
func uiNextFrame(_ f: V) -> V {
    FrameClock.shared.next(f)
    return .vNull
}

/// `f(ms, built)` after each frame the app runs.
func uiFrameTimes(_ f: V) -> V {
    FrameClock.shared.time(f)
    return .vNull
}

func uiRefreshRate() -> V { .vDbl(FrameClock.shared.rate) }

// MARK: - between frames

/// What is done as the main thread has nothing left to do: the turn's touches, timers and frames are over, what they
/// changed has been handed on to be drawn, and no code of the program's is on the stack. There the cycles it left are
/// collected, after the frame that left them rather than before it is drawn; and there the work it put off is done
/// (Platform.offThread), a piece a turn, so that a touch or a frame comes between two of them.
///
/// It is heard from the main run loop, which says so as it goes to sleep: last of all, after Core Animation, which commits
/// what was drawn at the same moment. A run loop run inside another (a dialog of the system's may) has the program's code
/// under it on the stack, so nothing is done there.
enum QuietTurn {
    private static var watching = false
    private static var observer: CFRunLoopObserver? = nil
    /// How many run loops are inside the one it was first heard from.
    private static var depth = 0
    private static var jobs: [V] = []
    /// A large part of what was held has been let go of (a screen, or as the system warned of its memory), so what is left
    /// of it is collected at the next rest, however little has been made since.
    private static var emptied = false

    static func watch() {
        if watching { return }
        watching = true
        RtHeld.providers.append { jobs }
        NotificationCenter.default.addObserver(forName: UIApplication.didReceiveMemoryWarningNotification, object: nil,
                                               queue: .main) { _ in
            DeviceMemory.warned = CACurrentMediaTime()
            empty()
        }
        // (on a turn of the run loop's own, which is then known to be inside no other)
        DispatchQueue.main.async {
            let heard: CFRunLoopActivity = [.entry, .beforeWaiting, .exit]
            let made = CFRunLoopObserverCreateWithHandler(kCFAllocatorDefault, heard.rawValue, true, CFIndex.max) { _, now in
                if now == .entry { depth += 1 }
                else if now == .exit { depth -= 1 }
                else if depth <= 0 { rest() }
            }
            observer = made
            CFRunLoopAddObserver(CFRunLoopGetMain(), made, .commonModes)
            CFRunLoopWakeUp(CFRunLoopGetMain())
        }
    }

    static func put(_ job: V) {
        watch()
        jobs.append(job)
        CFRunLoopWakeUp(CFRunLoopGetMain())
    }

    static func empty() {
        watch()
        emptied = true
        CFRunLoopWakeUp(CFRunLoopGetMain())
    }

    private static func rest() {
        FrameClock.shared.told()
        // a walk of the live graph once what was made since the last is worth one: a quarter of it, at least 2,000
        if Rt.allocated >= max(2000, Rt.live / 4) || (emptied && FrameClock.shared.resting) { collect() }
        if jobs.isEmpty { return }
        RtGuard("work put off", jobs.removeFirst(), [])
        // (what it changed is drawn, and the next is come to, on another turn)
        CFRunLoopWakeUp(CFRunLoopGetMain())
    }

    /// A frame run on a thread so busy that it has not rested for long: collected there, between two closures of the
    /// program's, before what it leaves grows without end.
    static func overdue() {
        if depth <= 0 && Rt.allocated >= 4 * max(2000, Rt.live / 4) { collect() }
    }

    private static func collect() {
        emptied = false
        let from = CACurrentMediaTime()
        rtCollectCycles(RtHeld.roots(uiHooks()))
        let ms = (CACurrentMediaTime() - from) * 1000.0
        UI.collectMs += ms
        UI.collectMaxMs = max(UI.collectMaxMs, ms)
        UI.collections += 1
    }
}

/// `f()` once the main thread has nothing else to do, after what was put off before it.
func uiOffThread(_ f: V) -> V {
    QuietTurn.put(f)
    return .vNull
}

/// Something large was let go of (Platform.collect).
func uiCollect() -> V {
    QuietTurn.empty()
    return .vNull
}

/// The runtime's own work on other threads: what is made there is its own until it is handed to the main one.
enum OffMain {
    static let queue = DispatchQueue(label: "everyui-work", qos: .userInitiated, attributes: .concurrent)
    /// The store's files, one after another: what reads one waits for what was written before it.
    static let store = DispatchQueue(label: "everyui-store", qos: .userInitiated)
    /// Fewer bytes than this are read sooner than another thread is come to.
    private static let few = 32 * 1024

    /// `make()` on another thread where it has `bytes` enough to do, then `then` with it on the main one; else both now.
    static func work<T>(_ bytes: Int, _ make: @escaping () -> T, _ then: @escaping (T) -> Void) {
        if bytes < few {
            then(make())
            return
        }
        queue.async {
            let made = make()
            DispatchQueue.main.async { then(made) }
        }
    }
}

/// The document `value` under `key` written off the main thread, then `done()` on it. What is asked of the store after
/// this finds it written (OffMain.store).
func uiStoreKeep(_ space: V, _ key: V, _ value: V, _ done: V) -> V {
    let held = RtHeld.hold(done)
    let (place, name, words) = (rtS(space), rtS(key), rtS(value))
    OffMain.store.async {
        try? words.write(to: uiStoreFile(.vStr(place), .vStr(name)), atomically: true, encoding: .utf8)
        DispatchQueue.main.async {
            RtHeld.release(held)
            RtGuard("a document kept", done, [])
        }
    }
    return .vNull
}

// MARK: - children in their order

/// A view of the runtime's own put in with the app's nodes, and none of them: not counted as a child of what it is in.
protocol RuntimeOwn: UIView {}

/// The nodes `holder` holds, in the order they are drawn in, without `but` and without the runtime's own views in it.
private func nodesIn(_ holder: UIView, _ but: UIView) -> [UIView] {
    holder.subviews.filter { $0 !== but && !($0 is RuntimeOwn) }
}

/// `child` in `holder` after its nodes, under the pane over them all that blurs what the node draws.
private func putLast(_ child: UIView, _ holder: UIView, _ over: UIView?) {
    if let pane = over, pane.superview === holder { holder.insertSubview(child, belowSubview: pane) }
    else { holder.addSubview(child) }
}

func uiAppend(_ parent: V, _ child: V) -> V {
    guard let p = view(parent), let c = view(child) else { return .vNull }
    if let pane = Panes.rooted(p), let ground = pane.ground, pane.marked.contains(c) {
        ground.addSubview(c)
        EdgeGround.paint(pane)
    } else {
        putLast(c, (p as? NodeView)?.holder ?? p, lookIf(p)?.haze)
    }
    return .vNull
}

/// `child` put before the node at `index` among its parent's others, or moved there: drawn over those before it and under
/// those after, and read by VoiceOver between them. It goes under the next node rather than at a number, as UIKit's are
/// of the views and its layers' of all a node is drawn by (its shadows, its ground, its figures), which stay under them.
func uiInsert(_ parent: V, _ child: V, _ index: V) -> V {
    guard let p = view(parent), let c = view(child) else { return .vNull }
    var at = max(0, Int(dbl(index)))
    var holder = (p as? NodeView)?.holder ?? p
    let pane = Panes.rooted(p)
    if let pane = pane, let ground = pane.ground {
        // (what is behind the screens, before all else the root holds, is in a view of its own: EdgeGround)
        let behind = nodesIn(ground, c).count
        if pane.marked.contains(c) {
            at = min(at, behind)
            holder = ground
        } else {
            at = max(0, at - behind)
        }
    }
    let others = nodesIn(holder, c)
    if at < others.count { holder.insertSubview(c, belowSubview: others[at]) }
    else { putLast(c, holder, lookIf(p)?.haze) }
    if let pane = pane, holder === pane.ground { EdgeGround.paint(pane) }
    return .vNull
}

// MARK: - an input method's words

/// Whether an input method is composing words in the field the keyboard is in, and a moment after it has finished them: a
/// keyboard's Return that finishes them is told to the app as a press, before or after UIKit has given the field its
/// words, and it is the input method's either way.
enum Composing {
    private static var on = false
    private static var ended = -1.0

    /// The field's words changed, `marked` of them still being composed.
    static func heard(_ marked: Int) {
        if on && marked == 0 { ended = CACurrentMediaTime() }
        on = marked > 0
    }

    static var now: Bool {
        #if os(iOS)
        if let f = FieldBox.editingNow, f.markedLength() > 0 { return true }
        if let w = WritingBox.editingNow, w.text.markedTextRange != nil { return true }
        #endif
        return CACurrentMediaTime() - ended < 0.05
    }
}

/// Whether the field's words are still being composed (marked text), and whether the key being reported is the input
/// method's.
func uiFieldComposing(_ node: V) -> V {
    #if os(iOS)
    return .vBool((fieldBox(node)?.markedLength() ?? 0) > 0)
    #else
    return .vBool(false)
    #endif
}
func uiKeyComposing() -> V { .vBool(Composing.now) }

// MARK: - the network

/// The network as the system has it, followed from the first that asks: whether there is one, and, as the device comes to
/// another or the app to the front after a while away, whether each socket's line still stands. On the main thread.
enum NetworkWatch {
    private static let monitor = NWPathMonitor()
    private static var watching = false
    private static var online = true
    /// The interface traffic goes by ("en0", "pdp_ip0"), "" for none; nil until the system has first said.
    private static var way: String? = nil
    private static var told: [V] = []
    private static var awaySince: Double? = nil
    /// How long a server has to answer when it is asked whether it is there, in seconds: longer than a large message
    /// before the answer takes to come.
    private static let patience = 30.0

    static func watch() {
        if watching { return }
        watching = true
        RtHeld.providers.append { told }
        monitor.pathUpdateHandler = { path in heard(path) }
        monitor.start(queue: .main)
        let centre = NotificationCenter.default
        centre.addObserver(forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: .main) { _ in
            awaySince = CACurrentMediaTime()
        }
        centre.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main) { _ in
            guard let since = awaySince else { return }
            awaySince = nil
            if online && CACurrentMediaTime() - since > 10 { ask() }
        }
    }

    static func follow(_ f: V) -> Bool {
        watch()
        told.append(f)
        return online
    }

    private static func heard(_ path: NWPath) {
        // (one that a connection would bring up is a network: a tunnel made when it is needed)
        let on = path.status != .unsatisfied
        let by = on ? (path.availableInterfaces.first?.name ?? "") : ""
        let moved = on && way != nil && way != by
        way = by
        if moved { ask() }
        if on == online { return }
        online = on
        for f in told { RtGuard("the network", f, [.vBool(on)]) }
    }

    /// Each open socket's server asked whether it is there. One whose line went with the network it was on may say nothing
    /// of it for minutes, as nothing is sent on it: with no answer, and nothing heard from it since, it is closed as lost,
    /// and whoever holds it opens another.
    private static func ask() {
        for b in SocketDelegate.shared.boxes.values where b.opened && !b.finished && !b.closing {
            let asked = CACurrentMediaTime()
            b.task?.sendPing { error in
                DispatchQueue.main.async {
                    if let e = error { lost(b, e.localizedDescription) } else { b.heard = CACurrentMediaTime() }
                }
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + patience) { [weak b] in
                if let b = b, b.heard < asked { lost(b, "the server no longer answers") }
            }
        }
    }

    private static func lost(_ b: SocketBox, _ why: String) {
        if b.finished { return }
        let task = b.task
        SocketDelegate.shared.finish(b, 1006, why)
        task?.cancel()
    }
}

/// Whether there is a network, and `heard(on)` as that changes.
func uiOnline(_ heard: V) -> V { .vBool(NetworkWatch.follow(heard)) }

// MARK: - what the device says of itself

/// The app's memory as the system counts it against what it may use.
enum DeviceMemory {
    /// When the system last warned that it is short.
    static var warned = -1.0e9

    /// What the app uses, in bytes: its footprint, which is what it is ended for.
    static func used() -> Double {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<integer_t>.size)
        let size = Int(count)
        let answer = withUnsafeMutablePointer(to: &info) { at in
            at.withMemoryRebound(to: integer_t.self, capacity: size) {
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count)
            }
        }
        return answer == KERN_SUCCESS ? Double(info.phys_footprint) : 0
    }

    /// What more it may have, in bytes; 0 where the system does not say (a simulator).
    static func left() -> Double { Double(os_proc_available_memory()) }

    /// "critical" for a minute after the system's warning and where a twentieth is left, "low" under a seventh.
    static func level() -> String {
        QuietTurn.watch()
        if CACurrentMediaTime() - warned < 60 { return "critical" }
        let (taken, more) = (DeviceMemory.used(), DeviceMemory.left())
        if more <= 0 { return "normal" }
        let share = more / (taken + more)
        return share < 0.05 ? "critical" : share < 0.15 ? "low" : "normal"
    }
}

/// A number of the device's: 0 the bytes the app uses, 1 those it may have more (0 where that is not said), 2 the device's
/// memory in bytes, 3 its cores, 4 how many objects of the program's there are.
func uiDeviceNumber(_ which: V) -> V {
    switch Int(dbl(which)) {
    case 0: return .vDbl(DeviceMemory.used())
    case 1: return .vDbl(DeviceMemory.left())
    case 2: return .vDbl(Double(ProcessInfo.processInfo.physicalMemory))
    case 3: return .vDbl(Double(ProcessInfo.processInfo.activeProcessorCount))
    default: return .vDbl(Double(Rt.live))
    }
}

func uiMemoryLevel() -> V { .vStr(DeviceMemory.level()) }

/// The facts a report of how the app runs is read with, a name and a value each, as Android names its own.
func uiDeviceProfile() -> V {
    let megabyte = 1024.0 * 1024.0
    let process = ProcessInfo.processInfo
    var facts: [(String, String)] = []
    #if arch(arm64)
    facts.append(("abi", "arm64"))
    #else
    facts.append(("abi", "x86_64"))
    #endif
    facts.append(("release", UIDevice.current.systemVersion))
    facts.append(("ramMb", String(Int(Double(process.physicalMemory) / megabyte))))
    let (used, left) = (DeviceMemory.used(), DeviceMemory.left())
    if left > 0 {
        facts.append(("availMb", String(Int(left / megabyte))))
        facts.append(("heapMb", String(Int((used + left) / megabyte))))
    }
    facts.append(("lowMem", DeviceMemory.level() == "normal" ? "false" : "true"))
    facts.append(("cores", String(process.activeProcessorCount)))
    facts.append(("refreshHz", String(UIScreen.main.maximumFramesPerSecond)))
    facts.append(("lowPower", process.isLowPowerModeEnabled ? "true" : "false"))
    switch process.thermalState {
    case .nominal: facts.append(("thermal", "nominal"))
    case .fair: facts.append(("thermal", "fair"))
    case .serious: facts.append(("thermal", "serious"))
    case .critical: facts.append(("thermal", "critical"))
    @unknown default: break
    }
    return rtArr(facts.map { Tuple2(.vStr($0.0), .vStr($0.1)) })
}

/// The store the app came from, by its bundle id: Apple's, or TestFlight; "" for one put there by its maker.
func uiInstallStore() -> V {
    #if targetEnvironment(simulator)
    return .vStr("")
    #else
    // (only a store takes the profile out that lets a build run on its maker's devices)
    if Bundle.main.path(forResource: "embedded", ofType: "mobileprovision") != nil { return .vStr("") }
    guard let receipt = Bundle.main.appStoreReceiptURL?.lastPathComponent else { return .vStr("") }
    return .vStr(receipt == "sandboxReceipt" ? "com.apple.TestFlight" : "com.apple.AppStore")
    #endif
}

private var closingObserver: NSObjectProtocol? = nil

/// `closing()` as the system ends the app while it runs. An app put to sleep first is ended with no word.
func uiOnClosing(_ closing: V) -> V {
    if closingObserver != nil { return .vNull }
    _ = RtHeld.hold(closing)   // held for the collector for good, as the observer is
    closingObserver = NotificationCenter.default.addObserver(forName: UIApplication.willTerminateNotification,
                                                            object: nil, queue: .main) { _ in
        RtGuard("the app's end", closing, [])
    }
    return .vNull
}

/// How the viewer has subtitles look (Settings, Accessibility, Subtitles and Captioning, Style): the words' colour, what
/// is behind them and the window round both as "#rrggbbaa", the letters' edge by EveryUI's name for it, and their size in
/// times the usual.
func uiCaptionStyle() -> V {
    func hex(_ colour: CGColor, _ cover: CGFloat) -> String {
        var (r, g, b, a) = (CGFloat(0), CGFloat(0), CGFloat(0), CGFloat(0))
        UIColor(cgColor: colour).getRed(&r, green: &g, blue: &b, alpha: &a)
        return "#" + [r, g, b, cover].map { part -> String in
            let digits = String(Int((max(0, min(1, part)) * 255).rounded()), radix: 16)
            return digits.count < 2 ? "0" + digits : digits
        }.joined()
    }
    let words = hex(MACaptionAppearanceCopyForegroundColor(.user, nil).takeRetainedValue(),
                    MACaptionAppearanceGetForegroundOpacity(.user, nil))
    let behind = hex(MACaptionAppearanceCopyBackgroundColor(.user, nil).takeRetainedValue(),
                     MACaptionAppearanceGetBackgroundOpacity(.user, nil))
    let round = hex(MACaptionAppearanceCopyWindowColor(.user, nil).takeRetainedValue(),
                    MACaptionAppearanceGetWindowOpacity(.user, nil))
    var edge = "none"
    switch MACaptionAppearanceGetTextEdgeStyle(.user, nil) {
    case .raised: edge = "raised"
    case .depressed: edge = "depressed"
    case .uniform: edge = "outline"
    case .dropShadow: edge = "shadow"
    default: break
    }
    return rtArr([.vStr(words), .vStr(behind), .vStr(round), .vStr(edge),
                  .vStr(String(Double(MACaptionAppearanceGetRelativeCharacterSize(.user, nil))))])
}

/// Where the program's exception `e` was thrown, a function a line, the nearest first (RtTraces).
func uiStackOf(_ e: V) -> V { .vStr(RtTraces.lines(e)) }

// MARK: - a picture's colours

/// The average colour of each cell of `image`, `across` by `down` of them, row by row, as 0xRRGGBB: drawn eight times as
/// fine and each cell's pixels averaged. On any thread.
private func averages(_ image: CGImage, _ across: Int, _ down: Int) -> [Int] {
    let (wide, high) = (across * 8, down * 8)
    var pixels = [UInt8](repeating: 0, count: wide * high * 4)
    let drawn = pixels.withUnsafeMutableBytes { bytes -> Bool in
        guard let context = CGContext(data: bytes.baseAddress, width: wide, height: high, bitsPerComponent: 8,
                                      bytesPerRow: wide * 4, space: CGColorSpaceCreateDeviceRGB(),
                                      bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
        context.interpolationQuality = .medium
        context.draw(image, in: CGRect(x: 0, y: 0, width: wide, height: high))
        return true
    }
    if !drawn { return [] }
    return (0..<(across * down)).map { cell in
        let (left, top) = (cell % across * 8, cell / across * 8)
        var (r, g, b) = (0, 0, 0)
        for y in top..<(top + 8) {
            for x in left..<(left + 8) {
                let at = (y * wide + x) * 4
                r += Int(pixels[at])
                g += Int(pixels[at + 1])
                b += Int(pixels[at + 2])
            }
        }
        return (r / 64) << 16 | (g / 64) << 8 | b / 64
    }
}

/// `read(colours)` with the picture's cells, none where it cannot be had.
func uiPictureCells(_ uri: V, _ across: V, _ down: V, _ read: V) -> V {
    let (columns, rows) = (max(1, Int(dbl(across))), max(1, Int(dbl(down))))
    let held = RtHeld.hold(read)
    func told(_ cells: [Int]) {
        RtHeld.release(held)
        RtGuard("a picture's colours", read, [rtArr(cells.map { V.vInt($0) })])
    }
    Pictures.want(rtS(uri), Double(max(columns, rows) * 8)) { p in
        guard let image = p?.image?.cgImage else { told([]); return }
        OffMain.queue.async {
            let cells = averages(image, columns, rows)
            DispatchQueue.main.async { told(cells) }
        }
    }
    return .vNull
}
