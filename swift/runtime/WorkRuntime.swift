// everyui — work put off (Platform.offThread) done on a thread of its own, and the baton that one thread at a time runs
// the program by.
//
// The program's objects are in one list and counted there, its names, shapes and globals are tables nothing guards, and
// the collector walks all of it (ScalaRuntime.swift): two threads in it at once would break it, and a lock on each part
// would cost more than a second processor gives back. So there are two threads and never two at once. Who has the baton
// runs the program:
//
//   - the main thread whenever it is awake. It takes the baton as its run loop wakes, before anything the loop woke for,
//     and gives it up as the loop goes back to sleep, where none of the program is on its stack. Whatever UIKit, a timer,
//     a socket or a frame calls is between the two, so nothing else in the runtime asks for it;
//   - the worker, doing one piece of work after another, whenever the main thread is asleep. Asked for the baton
//     (`wanted`), it gives it up at the next safe point (`rtSafe`) and waits there until the main thread sleeps again.
//
// A safe point is a call the worker makes, in which the main thread has a turn from waking to sleeping: the turn is over
// before the call returns. To the code around it that is a closure called that does anything at all, which is what the
// runtime is already written for wherever it calls one of the program's. They are written by the compiler
// (SwiftSafePoints), at the head of every loop's turn and of every function that may be come back to, and by the
// runtime's own long loops. Nothing is read before one and trusted after it that was not before.
//
// What a turn in between could tell from a call is which thread it is on, and that is looked after where it is asked:
// a ThreadLocal has a value for each of the two; a `synchronized` block, a lazy val and an object's val in the middle of
// being made are the worker's until it leaves them (`rtEnter`), and the main thread, where it comes to the same one,
// waits for it, the worker going on meanwhile; UIKit is called on the main thread alone (`onMain`). And the collector,
// to which a Swift local is no root, runs only while no work is under way (`busy`).

import Foundation

enum Baton {
    /// The main thread is waiting for the baton: what a safe point looks at, and all it costs while nothing is put off.
    @exclusivity(unchecked) static var wanted = false
    /// The worker has the baton.
    @exclusivity(unchecked) static var away = false
    /// A piece of work is begun and not done, whether it has the baton or waits for it.
    @exclusivity(unchecked) static var busy = false

    private static let lock: os_unfair_lock_t = {
        let l = os_unfair_lock_t.allocate(capacity: 1)
        l.initialize(to: os_unfair_lock())
        return l
    }()
    /// What the worker waits on for the main thread's turn to be over (`parked` while it does), and for more work.
    private static let over = DispatchSemaphore(value: 0)
    private static let more = DispatchSemaphore(value: 0)
    @exclusivity(unchecked) private static var parked = false
    /// What the main thread waits on for the worker to leave something (`until`; `waits` while it does).
    private static let left = DispatchSemaphore(value: 0)
    @exclusivity(unchecked) private static var waits = false

    /// The work put off and not begun: held for the collector (`RtHeld`).
    @exclusivity(unchecked) static var jobs: [V] = []
    @exclusivity(unchecked) private static var worker: pthread_t? = nil
    @exclusivity(unchecked) private static var begun = false
    @exclusivity(unchecked) private static var idle = true
    /// The main thread's run loop sleeps, the baton given up.
    @exclusivity(unchecked) private static var asleep = false
    /// The longest the main thread has waited for the baton since it was last said (FrameClock), in milliseconds.
    @exclusivity(unchecked) static var waited = 0.0
    /// How many run loops are inside the one it was first heard from: a dialog of the system's may run one with the
    /// program on the stack under it, so in those the main thread keeps the baton.
    @exclusivity(unchecked) static var depth = 0

    /// What the worker asks of the main thread (`onMain`), and whether that is being done.
    @exclusivity(unchecked) private static var errand: (() -> Void)? = nil
    @exclusivity(unchecked) private static var serving = false

    private struct Held: Equatable {
        let what: Int
        let part: Int
    }
    /// What the worker is in the middle of (`rtEnter`), the innermost last.
    @exclusivity(unchecked) private static var inside: [Held] = []

    // MARK: the main thread

    /// The main run loop heard: `rest` each time it is about to sleep, none of the program on the stack, and after it the
    /// baton given up. To be called on a turn of the loop's own, which is then known to be inside no other.
    static func watch(_ rest: @escaping () -> Void) {
        let sleeps: CFRunLoopActivity = [.entry, .beforeWaiting, .exit]
        // (last of all, after Core Animation has handed on what was drawn; and first of all as it wakes)
        let down = CFRunLoopObserverCreateWithHandler(kCFAllocatorDefault, sleeps.rawValue, true, CFIndex.max) { _, now in
            if now == .entry { depth += 1 }
            else if now == .exit { depth -= 1 }
            else if depth <= 0 {
                rest()
                sleep()
            }
        }
        let up = CFRunLoopObserverCreateWithHandler(kCFAllocatorDefault, CFRunLoopActivity.afterWaiting.rawValue, true,
                                                    CFIndex.min) { _, _ in wake() }
        CFRunLoopAddObserver(CFRunLoopGetMain(), down, .commonModes)
        CFRunLoopAddObserver(CFRunLoopGetMain(), up, .commonModes)
        nudge()
    }

    static func nudge() { CFRunLoopWakeUp(CFRunLoopGetMain()) }

    private static func sleep() {
        if idle && !jobs.isEmpty {
            idle = false
            busy = true
            if begun { more.signal() } else { begin() }
        }
        if !begun || asleep { return }
        asleep = true
        resume()
        os_unfair_lock_unlock(lock)
    }

    /// The program called on the main thread from the platform (`RtGuard`): it has the baton already, as it is awake. A way
    /// in that comes between the loop's last word and its sleep would not, and takes it here, and is said.
    static func came(from place: String) {
        if !asleep || !Thread.isMainThread { return }
        print("[error] the program called with the baton given up, from " + place)
        wake()
    }

    private static func wake() {
        if !asleep { return }
        let from = busy ? DispatchTime.now().uptimeNanoseconds : 0
        wanted = true
        os_unfair_lock_lock(lock)
        wanted = false
        asleep = false
        if from > 0 { waited = max(waited, Double(DispatchTime.now().uptimeNanoseconds - from) / 1_000_000.0) }
        serve()
    }

    private static func resume() {
        if parked {
            parked = false
            over.signal()
        }
    }

    private static func serve() {
        guard let e = errand else { return }
        errand = nil
        serving = true
        e()
        serving = false
    }

    /// On the main thread with the program on its stack: the worker goes on, its errands done meanwhile, until `done`.
    private static func until(_ done: () -> Bool) {
        while !done() {
            waits = true
            resume()
            os_unfair_lock_unlock(lock)
            left.wait()
            os_unfair_lock_lock(lock)
            waits = false
            serve()
        }
    }

    // MARK: the worker

    private static func begin() {
        begun = true
        // (held from now on: until here there was nobody to give it up to)
        os_unfair_lock_lock(lock)
        let t = Thread { work() }
        t.name = "everyui-work"
        t.stackSize = 8 << 20
        t.qualityOfService = .userInitiated
        t.start()
    }

    private static func work() {
        worker = pthread_self()
        while true {
            take()
            while !jobs.isEmpty {
                busy = true
                autoreleasepool { RtGuard("work put off", jobs.removeFirst(), []) }
                busy = false
                if jobs.isEmpty { break }
                // (what it left is collected by the main thread at its next rest, which may be far off)
                if rtCollectDue() { pause(nudged: true) }
            }
            idle = true
            let due = rtCollectDue()
            give()
            if due { nudge() }
            more.wait()
        }
    }

    private static func take() {
        os_unfair_lock_lock(lock)
        away = true
    }
    private static func give() {
        away = false
        os_unfair_lock_unlock(lock)
    }

    /// The baton given up until the main thread's next turn is over.
    private static func pause(nudged: Bool) {
        parked = true
        give()
        if nudged { nudge() }
        over.wait()
        take()
    }

    /// A safe point with the baton wanted. Only the worker finds it so: the main thread says it before it has the baton,
    /// and takes it back as it gets it.
    @inline(never) static func yield() { pause(nudged: false) }

    /// Whether this is the worker's thread.
    static var here: Bool { worker.map { pthread_equal($0, pthread_self()) != 0 } ?? false }

    /// `f()` on the main thread, and the worker waiting for it: called by the program wherever it runs, and on the main
    /// thread a call like any other. A lock the worker is inside is no bar to it: to the program this is one thread.
    static func onMain(_ f: () throws -> V) throws -> V {
        if !away { return try f() }
        var result: Result<V, Error> = .success(.vNull)
        withoutActuallyEscaping(f) { f in
            errand = { result = Result { try f() } }
            parked = true
            let waited = waits
            give()
            if waited { left.signal() } else { nudge() }
            over.wait()
            take()
        }
        return try result.get()
    }

    /// `f()`, which touches nothing of the program's (text, bytes, Foundation's own), with the baton given up meanwhile.
    static func apart<T>(_ f: () -> T) -> T {
        if !away { return f() }
        give()
        defer { take() }
        return f()
    }

    /// See `rtEnter`.
    @inline(never) static func enter(_ on: V, _ part: Int) -> Bool {
        let what: Int
        switch on {
        case .vObj(let o): what = Int(bitPattern: Unmanaged.passUnretained(o).toOpaque())
        case .vArr(let a): what = Int(bitPattern: Unmanaged.passUnretained(a).toOpaque())
        default: what = rtS(on).hashValue
        }
        let it = Held(what: what, part: part)
        if away {
            inside.append(it)
            return true
        }
        if !serving && inside.contains(it) { until { !inside.contains(it) } }
        return false
    }

    static func leave() {
        inside.removeLast()
        if !waits { return }
        parked = true
        give()
        left.signal()
        over.wait()
        take()
    }
}

/// A place the worker may be stopped at for the main thread to have a turn.
@inline(__always) func rtSafe() { if Baton.wanted { Baton.yield() } }

/// The program begins what one thread at a time may be in: a `synchronized` block on an object, or the making of one of
/// its lazy vals (`part`, the val's number). Whether it is to be left again (`rtLeave`): only the worker's is, as the main
/// thread is never stopped inside one. Nothing is looked at while no work is under way.
@inline(__always) func rtEnter(_ on: V, _ part: Int = -1) -> Bool { Baton.busy ? Baton.enter(on, part) : false }
@inline(__always) func rtLeave(_ entered: Bool) { if entered { Baton.leave() } }

/// Whether what was made since the last collection is worth a walk of the live graph: a quarter of it, at least 2,000.
func rtCollectDue() -> Bool { Rt.allocated >= max(2000, Rt.live / 4) }
