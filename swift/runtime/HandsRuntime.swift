// everyui — what hands and ears meet on an iPhone and an iPad that is the platform's to do: a scroll's thin mark and its
// drags shared between one scroll and another, a tap on the status bar, a trackpad's and a mouse's hover, wheel, shape and
// tips, a held key repeating and the list of shortcuts shown as Command is held; and, on an Apple TV too, what VoiceOver
// is told that UIKit has no relation for. The content of a scroll is moved by the program (ScrollContainer, VirtualList):
// nothing here scrolls anything but by telling the program of a wheel's turn.

import UIKit
import QuartzCore

/// What a view hears and shows of a pointer beyond its handlers, and where its scroll is: kept with them (PointerHandlers).
final class HandsOf {
    /// Told whether the pointer is over it as what is under a still one moves (PointerEvents.over).
    var over: V = .vNull
    /// The words a resting pointer shows, and the pointer's shape over it by its CSS name.
    var tip = ""
    var cursor = ""
    /// The system's own tip, in an iPad app on a Mac.
    var native: NSObject? = nil
    /// How far it has scrolled from its top or its left, past an end where it gives there, and how far it can: below 0
    /// while it has not said, when it is taken to go either way.
    var at = 0.0
    var most = -1.0
    /// Whether a flick still carries it on (Gliding).
    var gliding = false
    /// Its thin mark: whether it is to show, in what colour where the app has said one, and the layer once it has shown.
    var marked = true
    var colour: UIColor? = nil
    var mark: ScrollMark? = nil

    /// Whether it can still scroll `toward` (on above 0, back below), as DragAxis.goes has it.
    func goes(_ toward: Double) -> Bool { most < 0 || (toward > 0 ? at < most - 0.5 : toward < 0 ? at > 0.5 : false) }
}

func handsOf(_ v: UIView) -> HandsOf {
    guard let h = pointerHandlers(v, true) else { return HandsOf() }
    if let had = h.hands { return had }
    let made = HandsOf()
    h.hands = made
    return made
}
func handsIf(_ v: UIView) -> HandsOf? { pointerHandlers(v, false)?.hands }

// MARK: - the display's frames

/// What runs at the display's next refresh: the program's (Platform.nextFrame), and the runtime's own glides, each told
/// how many milliseconds it has been. One link for them all, stopped while nothing waits.
final class FrameLink: NSObject {
    static let shared = FrameLink()
    private var link: CADisplayLink? = nil
    private var waiting: [(held: Int, f: V)] = []
    private var runs: [Int: (Double) -> Bool] = [:]
    private var next = 0
    private var last = 0.0

    func ask(_ f: V) {
        waiting.append((RtHeld.hold(f), f))
        wake()
    }

    /// `step` each refresh until it answers false, or `stop`.
    func run(_ step: @escaping (Double) -> Bool) -> Int {
        next += 1
        runs[next] = step
        wake()
        return next
    }

    func stop(_ id: Int) { runs.removeValue(forKey: id) }

    private func wake() {
        if let l = link {
            if l.isPaused { last = 0; l.isPaused = false }
            return
        }
        let l = CADisplayLink(target: self, selector: #selector(tick(_:)))
        // (a scroll is drawn as often as the display can: 120 a second on a ProMotion one; an iPhone holds an app to 60
        // unless its Info.plist has CADisableMinimumFrameDurationOnPhone)
        l.preferredFrameRateRange = CAFrameRateRange(minimum: 60, maximum: 120, preferred: 120)
        l.add(to: .main, forMode: .common)
        link = l
    }

    @objc func tick(_ l: CADisplayLink) {
        let ms = last > 0 ? (l.timestamp - last) * 1000.0 : l.duration * 1000.0
        last = l.timestamp
        let due = waiting
        waiting = []
        for w in due {
            RtHeld.release(w.held)
            RtTimers.next += 1
            RtTimerRun(RtTimers.next, 0, w.f)
        }
        for id in runs.keys.sorted() {
            if let step = runs[id], !step(max(0, min(100, ms))) { runs.removeValue(forKey: id) }
        }
        if waiting.isEmpty && runs.isEmpty { l.isPaused = true }
    }
}

// MARK: - a wheel's turns: a trackpad's two fingers, a mouse's wheel

/// A turn told to the program, and what the program says of it: whether it is a trackpad's, in its own pixels
/// (uiWheelFine), and which way of it went unused (uiWheelLeft: 2 across, 4 down), which goes on to what it is in.
enum Wheel {
    static var fine = false
    static var left = 0

    /// What hears a wheel at `p` (the root's points), the deepest first and then what it is in.
    static func under(_ p: CGPoint) -> [UIView] {
        guard let root = UI.root, let hit = pointerHit(root, p, { $0.kinds["wheel"] != nil }) else { return [] }
        var all: [UIView] = []
        var at: UIView? = hit
        while let v = at {
            if pointerHandlers(v, false)?.kinds["wheel"] != nil { all.append(v) }
            at = v === root ? nil : v.superview
        }
        return all
    }

    /// The content of `views` to move by `dx` and `dy` (the app's units): each in turn told what the one in it left.
    /// Whether any took some of it.
    @discardableResult
    static func turn(_ views: [UIView], _ dx: Double, _ dy: Double, _ padded: Bool) -> Bool {
        if dx == 0 && dy == 0 { return true }
        return Panes.of(views.first { $0.window != nil }).within { turned(views, dx, dy, padded) }
    }

    private static func turned(_ views: [UIView], _ dx: Double, _ dy: Double, _ padded: Bool) -> Bool {
        var x = dx, y = dy
        var took = false
        UI.finger = false
        UI.button = 0
        for v in views where v.window != nil && (x != 0 || y != 0) {
            guard let f = pointerHandlers(v, false)?.kinds["wheel"] else { continue }
            fine = padded
            left = 0
            RtGuardIn(v, "pointer wheel", f, [.vDbl(x), .vDbl(y)])
            if x != 0 && left & 2 == 0 { took = true; x = 0 }
            if y != 0 && left & 4 == 0 { took = true; y = 0 }
        }
        fine = false
        return took
    }

    // what a trackpad's flick carries on once its fingers lift, as UIScrollView's does: one in the whole app, as there is
    // one pointer
    private static var glide = 0

    static func stop() {
        if glide != 0 { FrameLink.shared.stop(glide) }
        glide = 0
    }

    /// `views` carried on from `vx` and `vy`, pixels a millisecond, slowing by UIScrollView's normal rate, until they
    /// rest or nothing takes any more of it.
    static func carry(_ views: [UIView], _ vx: Double, _ vy: Double) {
        stop()
        var x = max(-8, min(8, vx)), y = max(-8, min(8, vy))
        if max(abs(x), abs(y)) < 0.05 || views.isEmpty { return }
        glide = FrameLink.shared.run { ms in
            let kept = pow(0.998, ms)
            let far = (1 - kept) * (-1 / log(0.998))
            let took = turn(views, x * far, y * far, true)
            x *= kept
            y *= kept
            let on = took && max(abs(x), abs(y)) >= 0.02
            if !on { glide = 0 }
            return on
        }
    }

    /// `v` glided back to its top, where a tap on the status bar sends it.
    static func toTop(_ v: UIView) {
        stop()
        guard let from = handsIf(v)?.at, from > 0.5 else { return }
        var gone = 0.0
        var over = 0
        glide = FrameLink.shared.run { [weak v] ms in
            guard let v = v, let h = handsIf(v), v.window != nil else { glide = 0; return false }
            gone = min(1, gone + ms / 350)
            let rest = pow(1 - gone, 3)
            // (from where it is now, as a list finds how tall the rows above are only as it comes to them)
            let to = from * rest
            if h.at > to { turn([v], 0, to - h.at, true) }
            if gone >= 1 { over += 1 }
            let on = h.at > 0.5 && over < 20
            if !on { glide = 0 }
            return on
        }
    }
}

func uiWheelFine() -> V { .vBool(Wheel.fine) }
func uiWheelLeft(_ bits: V) -> V {
    Wheel.left = Int(dbl(bits))
    return .vNull
}

// MARK: - a scroll: where it is, its thin mark, and which scroll has a drag

/// Where a scroll's content is (`at`, from its top or its left) and how far it goes (`most`), told as it moves.
func uiSetScrolled(_ node: V, _ at: V, _ most: V) -> V {
    #if os(iOS)
    guard let v = view(node) else { return .vNull }
    let h = handsOf(v)
    let to = dbl(at), far = dbl(most)
    let first = h.most < 0
    let moved = !first && abs(to - h.at) > 0.01
    let changed = far != h.most
    h.at = to
    h.most = far
    if moved {
        Hover.slid()
        if h.marked && far > 0.5 {
            let mark = h.mark ?? ScrollMark(v)
            h.mark = mark
            mark.show(h)
        }
    } else if changed {
        if h.marked && far > 0.5 { h.mark?.place(h) } else { h.mark?.hide() }
    }
    #endif
    return .vNull
}
func uiSetScrollMark(_ node: V, _ on: V) -> V {
    #if os(iOS)
    guard let v = view(node) else { return .vNull }
    let h = handsOf(v)
    h.marked = rtB(on)
    if !h.marked { h.mark?.hide() }
    #endif
    return .vNull
}
/// The mark's colour, or "" for the system's: dark over a light app, light over a dark one.
func uiSetScrollMarkColor(_ node: V, _ hex: V) -> V {
    #if os(iOS)
    let s = rtS(hex)
    if s.isEmpty, view(node).flatMap({ handsIf($0) })?.colour == nil { return .vNull }
    if let v = view(node) { handsOf(v).colour = s.isEmpty ? nil : uiColor(s) }
    #endif
    return .vNull
}
/// Whether a flick carries the node's content on: a finger put down anywhere in it then stops it, and taps nothing.
func uiSetGliding(_ node: V, _ on: V) -> V {
    if let v = view(node) { handsOf(v).gliding = rtB(on) }
    return .vNull
}

/// A scroll's thin mark, as UIScrollView draws its own: along its side (its left in a right-to-left app) or its foot, as
/// long against it as what shows is against the whole, there while it scrolls and gone a moment after; shorter while it
/// is pulled past an end. Nothing to touch.
final class ScrollMark {
    private weak var view: UIView?
    private let layer = stillLayer(CALayer())
    private var until = 0.0
    private var waiting = false
    private var shown = false

    init(_ v: UIView) {
        view = v
        layer.opacity = 0
        layer.zPosition = 10_000
        v.layer.addSublayer(layer)
    }

    func show(_ h: HandsOf) {
        if !shown {
            shown = true
            var white: CGFloat = 1, alpha: CGFloat = 1
            Panes.of(view).colour.getWhite(&white, alpha: &alpha)
            let usual = white < 0.5 ? UIColor(white: 1, alpha: 0.5) : UIColor(white: 0, alpha: 0.35)
            layer.backgroundColor = (h.colour ?? usual).cgColor
            layer.removeAnimation(forKey: "fade")
            layer.opacity = 1
        }
        place(h)
        until = CACurrentMediaTime() + 0.75
        if !waiting { wait(0.75) }
    }

    func place(_ h: HandsOf) {
        guard let v = view, h.most > 0 else { return }
        let scale = max(0.01, UI.scale)
        let box = v.bounds.size
        let across = pointerHandlers(v, false)?.along == 2
        let edge = 3.0 / scale
        let room = Double(across ? box.width : box.height) - edge * 2
        if room <= 0 { return }
        let over = h.at < 0 ? -h.at : max(0, h.at - h.most)
        let whole = min(room, max(36 / scale, room * room / (room + h.most)))
        let long = max(edge, whole - over)
        let start = edge + (room - long) * max(0, min(1, h.at / h.most))
        layer.cornerRadius = edge / 2
        layer.frame = across
            ? CGRect(x: start, y: Double(box.height) - edge * 2, width: long, height: edge)
            : CGRect(x: UI.rtl ? edge : Double(box.width) - edge * 2, y: start, width: edge, height: long)
    }

    func hide() {
        if !shown { return }
        shown = false
        let fade = CABasicAnimation(keyPath: "opacity")
        fade.fromValue = 1
        fade.toValue = 0
        fade.duration = 0.25
        layer.opacity = 0
        layer.add(fade, forKey: "fade")
    }

    private func wait(_ seconds: Double) {
        waiting = true
        DispatchQueue.main.asyncAfter(deadline: .now() + seconds) { [weak self] in
            guard let self = self else { return }
            self.waiting = false
            if !self.shown { return }
            // (still there while a finger holds it still)
            let held = self.view != nil && Touch.target === self.view && Touch.strayed
            let rest = held ? 0.25 : self.until - CACurrentMediaTime()
            if rest > 0.02 { self.wait(rest) } else { self.hide() }
        }
    }
}

/// The scroll a touch at `v` is in that a flick still carries on: the nearest, or nil.
func glidingScroll(_ v: UIView?) -> UIView? {
    var at = v
    while let a = at {
        if handsIf(a)?.gliding == true { return a }
        at = Panes.rooted(a) != nil ? nil : a.superview
    }
    return nil
}

/// The scroll that takes a drag gone `dx` across and `dy` down (points) from what it went down on, or nil where that
/// keeps it: the nearest scroll round it along the way the drag went that can still go that way, as Android has it
/// (NodeGroup.scrollUnder), so a list at its end, or with nothing to scroll, leaves the drag to the page it is in; where
/// none can, the nearest with anything to scroll, which gives at its end. Nothing past what keeps its own drags.
func pointerScrollTaking(_ dx: CGFloat, _ dy: CGFloat) -> UIView? {
    let way = abs(dy) > abs(dx) ? 1 : abs(dx) > abs(dy) ? 2 : 0
    let toward = -Double(way == 1 ? dy : dx)
    var gives: UIView? = nil
    var at = way == 0 ? nil : Touch.target
    while let v = at {
        if let h = pointerHandlers(v, false) {
            if h.keepsDrag { break }
            if h.along == way {
                if h.hands?.goes(toward) ?? true { return v === Touch.target ? nil : v }
                if gives == nil && (h.hands?.most ?? 0) > 0.5 { gives = v }
            }
        }
        at = Panes.rooted(v) != nil ? nil : v.superview
    }
    return gives === Touch.target ? nil : gives
}

/// What a touch has gone when a scroll may take it, in points: everyui.event.ScrollPress.slop, 8 of the app's units, so
/// the scroll it is taken from settles which way it went (DragAxis) on the same move.
func takingSlop() -> CGFloat { CGFloat(8 * UI.scale) }

/// The drag being followed, now at `p`, taken by `scroll`. What had it is told it was lifted; a scroll that had it is
/// first told of a move across it, as Android's cancel tells it, and so puts its content back rather than flinging it.
/// The scroll hears the press a tap's reach from where it was, along the way it went, so its content takes the drag up
/// from there rather than jumping by what the finger had gone already.
func takeDrag(_ scroll: UIView, _ p: CGPoint) {
    let slop = takingSlop()
    let from = Touch.downAt
    let root: UIView? = UI.root
    let was = Touch.target
    let along = was.flatMap { pointerHandlers($0, false)?.along } ?? 0
    if along != 0 {
        let across = along == 1 ? CGPoint(x: from.x + slop + 1, y: from.y) : CGPoint(x: from.x, y: from.y + slop + 1)
        // (a list follows its finger at the root: VirtualList, Pointers)
        pointerFire("move", was, across)
        if was !== root { pointerFire("move", root, across) }
        pointerFire("up", was, across)
        if was !== root { pointerFire("up", root, across) }
    } else {
        pointerFire("up", was, p)
    }
    Touch.target = scroll
    let down = pointerHandlers(scroll, false)?.along == 1
    let back = down ? CGPoint(x: from.x, y: from.y + (p.y < from.y ? -slop : slop))
        : CGPoint(x: from.x + (p.x < from.x ? -slop : slop), y: from.y)
    pointerFire("down", scroll, back)
}

// MARK: - a hovering pointer: what it is over, its shape, and the tips it shows

/// What an iPad's trackpad or mouse is over: each view from the deepest that listens to the root, told as the pointer
/// comes onto it and goes off it, and the deepest its moves. What slides under a still one as something scrolls is told
/// that it is over it (uiOnOver), and not that the pointer came onto it, as the web has it.
enum Hover {
    /// Where the pointer last was, in the points of the root of the window it is over, or nil with none over the app.
    static var at: CGPoint? = nil
    private(set) static var pane = Panes.first
    private static var over: [UIView] = []
    private static var told: [UIView] = []
    private static var owed = false

    private static func under(_ p: CGPoint?) -> [UIView] {
        var now: [UIView] = []
        guard let p = p, let root = UI.root, let hit = pointerHit(root, p, { !$0.kinds.isEmpty }) else { return now }
        var next: UIView? = hit
        while let v = next {
            if pointerHandlers(v, false) != nil { now.append(v) }
            next = v === root ? nil : v.superview
        }
        return now
    }

    /// The pointer at `p` in the window acting, or gone from it. With two side by side the one it went to may be told before
    /// the one it left: what it was over in that is left first, and its going from there, told after, says nothing more.
    static func moved(_ p: CGPoint?) {
        if pane !== Panes.acting {
            if p == nil { return }
            left(pane)
            pane = Panes.acting
        }
        went(p)
    }

    /// The pointer over nothing of `gone`, where it was there.
    static func left(_ gone: Pane) {
        if pane === gone && at != nil { gone.within { went(nil) } }
    }

    private static func went(_ p: CGPoint?) {
        UI.finger = false
        let now = under(p)
        let was = over
        over = now
        at = p
        for v in was where !now.contains(where: { $0 === v }) { pointerFire("leave", v, p ?? .zero) }
        for v in now where !was.contains(where: { $0 === v }) { pointerFire("enter", v, p ?? .zero) }
        settle(now)
        if let p = p { pointerFire("move", now.first, p) }
        #if os(iOS)
        PlainTip.pointed(p)
        #endif
    }

    private static func settle(_ now: [UIView]) {
        let was = told
        told = now
        for v in was where !now.contains(where: { $0 === v }) { tell(v, false) }
        for v in now where !was.contains(where: { $0 === v }) { tell(v, true) }
    }

    private static func tell(_ v: UIView, _ on: Bool) {
        if let f = handsIf(v)?.over, rtIsFn(f) { RtGuardIn(v, "pointer over", f, [.vBool(on)]) }
    }

    /// Something scrolled: what is under a still pointer looked at again, once this turn is over.
    static func slid() {
        if at == nil || owed { return }
        owed = true
        DispatchQueue.main.async {
            owed = false
            if let p = at { pane.within { settle(under(p)) } }
        }
    }
}

func uiHover(_ p: CGPoint?) { Hover.moved(p) }

/// `f(on)` as the node comes under a still pointer, or goes from under it.
func uiOnOver(_ node: V, _ f: V) -> V {
    if let v = view(node) { handsOf(v).over = f }
    return .vNull
}

/// The words a pointer resting on the node shows ("" for none), and the pointer's shape over it by its CSS name ("" the
/// system's own).
func uiSetTooltip(_ node: V, _ text: V) -> V {
    #if os(iOS)
    let s = rtS(text)
    guard let v = view(node), !s.isEmpty || handsIf(v) != nil else { return .vNull }
    let h = handsOf(v)
    h.tip = s
    PlainTip.changed(v, h)
    #endif
    return .vNull
}
func uiSetCursor(_ node: V, _ name: V) -> V {
    #if os(iOS)
    let s = rtS(name)
    guard let v = view(node), !s.isEmpty || handsIf(v) != nil else { return .vNull }
    let h = handsOf(v)
    if h.cursor == s { return .vNull }
    h.cursor = s
    if Hover.at != nil { Panes.of(v).desk?.pointer?.invalidate() }
    #endif
    return .vNull
}
/// The plain tips held back while the app's own tip shows (Gestures.plainTips), or let show again.
func uiPlainTips(_ held: V) -> V {
    #if os(iOS)
    PlainTip.held = rtB(held)
    if PlainTip.held { PlainTip.hide() }
    #endif
    return .vNull
}

/// Whether the key being reported is one held down repeating.
func uiKeyRepeat() -> V {
    #if os(iOS)
    return .vBool(KeyHold.repeating)
    #else
    return .vBool(false)
    #endif
}

/// `f()`, a list of the shortcuts in force, three strings each (what it is called, its key by the web's name, and the
/// modifiers held with it: "m" Command, "c" Control, "a" Option, "s" Shift), asked for as iPadOS wants them.
func uiOnShortcuts(_ f: V) -> V {
    #if os(iOS)
    if !rtIsFn(Shortcuts.ask) { _ = RtHeld.hold(f) }
    Shortcuts.ask = f
    #endif
    return .vNull
}

#if os(iOS)

func heldNow(_ flags: UIKeyModifierFlags) -> (Bool, Bool, Bool, Bool) {
    (flags.contains(.control), flags.contains(.command), flags.contains(.alternate), flags.contains(.shift))
}

/// The view at `p` whose tip or shape is the pointer's there: the topmost that hears anything or has either, or the
/// nearest it is in that has one, so what covers a view (a dialog) covers its tip too.
func handsAt(_ p: CGPoint, _ has: (HandsOf) -> Bool) -> UIView? {
    guard let root = UI.root else { return nil }
    var at = pointerHit(root, p) { h in !h.kinds.isEmpty || (h.hands.map { !$0.tip.isEmpty || !$0.cursor.isEmpty } ?? false) }
    while let v = at {
        if let h = handsIf(v), has(h) { return v }
        at = v === root ? nil : v.superview
    }
    return nil
}

/// The plain tip (Component.tooltip): iPadOS shows none of its own, so the words are drawn by the pointer once it has
/// rested, and go as it moves off what they belong to, presses, scrolls or a key is pressed. An iPad app on a Mac has the
/// Mac's (UIToolTipInteraction).
enum PlainTip {
    static var held = false
    private static weak var owner: UIView? = nil
    private static var due: DispatchWorkItem? = nil
    private static var plate: UIView? = nil
    private static let onMac: Bool = ProcessInfo.processInfo.isiOSAppOnMac

    static func changed(_ v: UIView, _ h: HandsOf) {
        if onMac {
            if let n = h.native as? UIToolTipInteraction {
                n.defaultToolTip = h.tip.isEmpty ? nil : h.tip
            } else if !h.tip.isEmpty {
                let n = UIToolTipInteraction(defaultToolTip: h.tip)
                v.addInteraction(n)
                h.native = n
            }
        } else if owner === v {
            hide()
        }
    }

    static func pointed(_ p: CGPoint?) {
        if onMac { return }
        let now = p.flatMap { handsAt($0) { !$0.tip.isEmpty } }
        if now !== owner { hide() }
        if plate != nil || held { return }
        due?.cancel()
        due = nil
        guard let v = now, Touch.target == nil else { return }
        owner = v
        let item = DispatchWorkItem { [weak v] in
            due = nil
            Hover.pane.within {
                if let v = v, let at = Hover.at, !held, let words = handsIf(v)?.tip, !words.isEmpty,
                   handsAt(at, { !$0.tip.isEmpty }) === v { show(words, at) }
            }
        }
        due = item
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.6, execute: item)
    }

    static func hide() {
        due?.cancel()
        due = nil
        owner = nil
        plate?.removeFromSuperview()
        plate = nil
    }

    private static func show(_ words: String, _ p: CGPoint) {
        guard let root = UI.root, let around = root.superview else { return }
        let label = UILabel()
        label.text = words
        label.font = UIFont.systemFont(ofSize: 12)
        label.textColor = .white
        label.numberOfLines = 0
        let size = label.sizeThatFits(CGSize(width: min(320, around.bounds.width - 32), height: .greatestFiniteMagnitude))
        let made = UIView()
        made.backgroundColor = UIColor(white: 0.16, alpha: 0.96)
        made.layer.cornerRadius = 6
        made.isUserInteractionEnabled = false
        made.accessibilityElementsHidden = true
        label.frame = CGRect(x: 8, y: 5, width: ceil(size.width), height: ceil(size.height))
        made.addSubview(label)
        let wide = label.frame.width + 16, high = label.frame.height + 10
        let at = root.convert(p, to: around)
        // under the pointer, or over it where under has no room, and never off the window
        let under = at.y + 20
        made.frame = CGRect(x: max(8, min(around.bounds.width - wide - 8, at.x - wide / 2)),
                            y: under + high + 8 <= around.bounds.height ? under : max(8, at.y - 12 - high),
                            width: wide, height: high)
        around.addSubview(made)
        plate = made
    }
}

/// The trackpad's and the mouse's: their scrolling and their shape, for the whole of a window, each window its own.
final class PointerDesk: NSObject, UIPointerInteractionDelegate {
    private weak var pane: Pane?
    private(set) var pointer: UIPointerInteraction? = nil
    private var chain: [UIView] = []
    private var by = CGPoint.zero

    init(_ pane: Pane) {
        self.pane = pane
        super.init()
    }

    /// On `view`, the root's controller's (RootViewController.viewDidLoad).
    func install(_ view: UIView) {
        // a trackpad's two fingers, which are followed and flick, and a wheel's notches, which are not: told apart only by
        // which of the two recognizers hears them
        let pad = UIPanGestureRecognizer(target: self, action: #selector(padded(_:)))
        pad.allowedScrollTypesMask = .continuous
        pad.allowedTouchTypes = []
        view.addGestureRecognizer(pad)
        let wheel = UIPanGestureRecognizer(target: self, action: #selector(wheeled(_:)))
        wheel.allowedScrollTypesMask = .discrete
        wheel.allowedTouchTypes = []
        view.addGestureRecognizer(wheel)
        let shape = UIPointerInteraction(delegate: self)
        view.addInteraction(shape)
        pointer = shape
        view.insertSubview(TopScroll(view.bounds), at: 0)
    }

    @objc func padded(_ pan: UIPanGestureRecognizer) { turned(pan, true) }
    @objc func wheeled(_ pan: UIPanGestureRecognizer) { turned(pan, false) }

    private func turned(_ pan: UIPanGestureRecognizer, _ padded: Bool) {
        guard let pane = pane, let root = pane.root else { return }
        // (scrolled, a window is not gone to, as on a Mac)
        pane.within { turned(pan, padded, root) }
    }

    private func turned(_ pan: UIPanGestureRecognizer, _ padded: Bool, _ root: UIView) {
        if pan.state == .began {
            Wheel.stop()
            PlainTip.hide()
            by = .zero
            chain = Wheel.under(pan.location(in: root))
        }
        UI.modifiers = heldNow(pan.modifierFlags)
        let now = pan.translation(in: root)
        let scale = max(0.01, UI.scale)
        // (from the gesture's own start, in what was under it then, as the content moves under the pointer)
        Wheel.turn(chain, -Double(now.x - by.x) / scale, -Double(now.y - by.y) / scale, padded)
        by = now
        switch pan.state {
        case .ended:
            let v = pan.velocity(in: root)
            if padded { Wheel.carry(chain, -Double(v.x) / 1000 / scale, -Double(v.y) / 1000 / scale) }
            chain = []
        case .cancelled, .failed: chain = []
        default: break
        }
    }

    func pointerInteraction(_ interaction: UIPointerInteraction, regionFor request: UIPointerRegionRequest,
                            defaultRegion: UIPointerRegion) -> UIPointerRegion? {
        guard let pane = pane, let root = pane.root, let around = interaction.view else { return nil }
        let p = around.convert(request.location, to: root)
        guard let v = pane.within({ handsAt(p, { !$0.cursor.isEmpty }) }), let name = handsIf(v)?.cursor else { return nil }
        return UIPointerRegion(rect: v.convert(v.bounds, to: around),
                               identifier: name + " " + String(UInt(bitPattern: ObjectIdentifier(v).hashValue)))
    }

    func pointerInteraction(_ interaction: UIPointerInteraction, styleFor region: UIPointerRegion) -> UIPointerStyle? {
        guard let said = region.identifier as? String, let name = said.split(separator: " ").first else { return nil }
        switch String(name) {
        case "none": return UIPointerStyle.hidden()
        case "text": return UIPointerStyle(shape: .verticalBeam(length: 20))
        case "vertical-text": return UIPointerStyle(shape: .horizontalBeam(length: 20))
        case "col-resize", "ew-resize", "e-resize", "w-resize": return arrows([0])
        case "row-resize", "ns-resize", "n-resize", "s-resize": return arrows([0.5])
        case "nwse-resize", "nw-resize", "se-resize": return arrows([0.25])
        case "nesw-resize", "ne-resize", "sw-resize": return arrows([-0.25])
        case "move", "all-scroll": return arrows([0, 0.5])
        case "crosshair":
            let cross = UIBezierPath(rect: CGRect(x: -10, y: -0.75, width: 20, height: 1.5))
            cross.append(UIBezierPath(rect: CGRect(x: -0.75, y: -10, width: 1.5, height: 20)))
            return UIPointerStyle(shape: .path(cross))
        default: return nil   // "pointer", "default" and the rest: iPadOS has one shape for them, its round one
        }
    }

    /// A double arrow at each of `turns`, in half turns.
    private func arrows(_ turns: [CGFloat]) -> UIPointerStyle {
        let all = UIBezierPath()
        for turn in turns {
            let one = UIBezierPath()
            let points: [(CGFloat, CGFloat)] = [(-11, 0), (-6, -5), (-6, -1.25), (6, -1.25), (6, -5), (11, 0), (6, 5),
                                                (6, 1.25), (-6, 1.25), (-6, 5)]
            one.move(to: CGPoint(x: points[0].0, y: points[0].1))
            for q in points.dropFirst() { one.addLine(to: CGPoint(x: q.0, y: q.1)) }
            one.close()
            one.apply(CGAffineTransform(rotationAngle: turn * .pi))
            all.append(one)
        }
        return UIPointerStyle(shape: .path(all))
    }
}

/// What hears a tap on the status bar: iOS tells only a UIScrollView of it, the one there is that says it goes to its top,
/// so an empty one lies under the root, never scrolled by a hand. It stays where it is and the app's scroll goes instead
/// (`goTop`). Every other scroll view of the runtime's (a field's lines, a page) says it does not.
final class TopScroll: UIScrollView, UIScrollViewDelegate, RuntimeOwn {
    init(_ frame: CGRect) {
        super.init(frame: frame)
        autoresizingMask = [.flexibleWidth, .flexibleHeight]
        contentInsetAdjustmentBehavior = .never
        showsVerticalScrollIndicator = false
        showsHorizontalScrollIndicator = false
        backgroundColor = .clear
        isAccessibilityElement = false
        accessibilityElementsHidden = true
        panGestureRecognizer.isEnabled = false
        scrollsToTop = true
        delegate = self
    }

    required init?(coder: NSCoder) { return nil }

    // a little down from its top, or there would be nowhere for a tap to send it
    override func layoutSubviews() {
        super.layoutSubviews()
        let size = CGSize(width: bounds.width, height: bounds.height + 1)
        if contentSize != size { contentSize = size }
        if contentOffset.y != 1 { contentOffset = CGPoint(x: 0, y: 1) }
    }

    func scrollViewShouldScrollToTop(_ scrollView: UIScrollView) -> Bool {
        DispatchQueue.main.async { [weak self] in Panes.of(self).within { goTop() } }
        return false
    }

    // a touch beside the root (the safe area's) is the controller's, as it was before this lay there
    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) { next?.touchesBegan(touches, with: event) }
    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) { next?.touchesMoved(touches, with: event) }
    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) { next?.touchesEnded(touches, with: event) }
    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
        next?.touchesCancelled(touches, with: event)
    }
}

/// The screen's main scroll to its top: the one that shows the most of itself, that is not covered (by a dialog) and is
/// not there already; a page of the web's among them.
func goTop() {
    guard let root = UI.root, root.window?.rootViewController?.presentedViewController == nil else { return }
    var best: UIView? = nil
    var most: CGFloat = 0
    func consider(_ v: UIView) {
        let shown = v.convert(v.bounds, to: root).intersection(root.bounds)
        let area = shown.isNull ? 0 : shown.width * shown.height
        if area <= most { return }
        var at: UIView? = v
        while let a = at, a !== root {
            if a.isHidden || a.alpha < 0.01 { return }
            at = a.superview
        }
        let middle = CGPoint(x: shown.midX, y: shown.midY)
        // (a page has no handlers of its own: what is found there is what it is in)
        guard at === root, let top = pointerHit(root, middle, { !$0.kinds.isEmpty }),
              top.isDescendant(of: v) || (v is WebPage && v.isDescendant(of: top)) else { return }
        best = v
        most = area
    }
    for v in pointerViews.allObjects {
        if let h = pointerHandlers(v, false), h.along == 1, let s = h.hands, s.most > 0.5 { consider(v) }
    }
    for page in WebPage.live.allObjects where page.window != nil { consider(page) }
    if let page = best as? WebPage {
        page.scrollView.setContentOffset(CGPoint(x: page.scrollView.contentOffset.x, y: 0), animated: true)
    } else if let v = best {
        Wheel.toTop(v)
    }
}

/// A key held down: iOS tells it pressed once, so it is pressed again here, after what iPadOS's own Key Repeat waits by
/// default and as often, until it is let go or another is pressed. Not a modifier, nor anything held with Command, whose
/// release iPadOS does not always tell; and in a field only a key the app took (an arrow down a list of completions), the
/// field repeating what it types itself.
enum KeyHold {
    static let delay = 0.4
    static let pace = 0.1
    /// Whether the key being told now is one of these.
    static var repeating = false
    private static var timer: Timer? = nil
    private static var code = -1
    private static var name = ""
    private static var held = (false, false, false, false)
    private static var option = ""
    private static weak var field: FieldBox? = nil
    private static var pane = Panes.first
    private static let never: Set<String> = ["Shift", "Control", "Alt", "Meta", "Back", "MediaPlayPause"]

    static func heard(_ key: UIKey, _ named: String, _ pressed: Bool, _ taken: Bool, _ option: String) {
        let which = key.keyCode.rawValue
        if !pressed {
            if which == code || never.contains(named) { stop() }
            return
        }
        stop()
        if never.contains(named) || UI.modifiers.1 || webHasKeys() || (FieldBox.editingNow != nil && !taken) { return }
        code = which
        name = named
        held = UI.modifiers
        self.option = option
        field = FieldBox.editingNow
        pane = Panes.acting
        wait(delay)
    }

    /// The window closed with it held there.
    static func left(_ gone: Pane) { if pane === gone { stop() } }

    static func stop() {
        timer?.invalidate()
        timer = nil
        code = -1
    }

    private static func wait(_ seconds: Double) {
        let t = Timer(timeInterval: seconds, repeats: false) { _ in pane.within { again() } }
        RunLoop.main.add(t, forMode: .common)
        timer = t
    }

    private static func again() {
        // (the app left with it down, a dialog of the system's over it, or the keyboard gone into another field)
        let covered = UI.root?.window?.rootViewController?.presentedViewController != nil
        if code < 0 || covered || UIApplication.shared.applicationState != .active || FieldBox.editingNow !== field {
            stop()
            return
        }
        let mine = code
        UI.modifiers = held
        UI.option = option
        repeating = true
        uiKey(name, true)
        repeating = false
        UI.option = ""
        if code == mine { wait(pace) }
    }
}

/// The app's shortcuts as iPadOS lists them while Command is held down (RootViewController.keyCommands): those of its
/// keymaps made with Command, each by its first chord. iPadOS then runs one itself, by its command, and may tell its key
/// as well: whichever comes first is the one.
enum Shortcuts {
    static var ask: V = .vNull
    private static var last = ("", 0.0, false)

    private static let named: [(String, String)] = [
        ("arrowup", UIKeyCommand.inputUpArrow), ("arrowdown", UIKeyCommand.inputDownArrow),
        ("arrowleft", UIKeyCommand.inputLeftArrow), ("arrowright", UIKeyCommand.inputRightArrow),
        ("escape", UIKeyCommand.inputEscape), ("pageup", UIKeyCommand.inputPageUp),
        ("pagedown", UIKeyCommand.inputPageDown), ("home", UIKeyCommand.inputHome), ("end", UIKeyCommand.inputEnd),
        ("enter", "\r"), ("tab", "\t"), ("space", " "), ("backspace", "\u{8}"), ("delete", UIKeyCommand.inputDelete)]
    private static let proper = ["arrowup": "ArrowUp", "arrowdown": "ArrowDown", "arrowleft": "ArrowLeft",
        "arrowright": "ArrowRight", "escape": "Escape", "pageup": "PageUp", "pagedown": "PageDown", "home": "Home",
        "end": "End", "enter": "Enter", "tab": "Tab", "space": " ", "backspace": "Backspace", "delete": "Delete"]

    static func all(_ action: Selector) -> [UIKeyCommand] {
        guard rtIsFn(ask), !webHasKeys() else { return [] }
        let said = rtItems(RtGuard("the shortcuts", ask, [])).map { rtS($0) }
        var made: [UIKeyCommand] = []
        var i = 0
        while i + 2 < said.count {
            let key = said[i + 1].lowercased()
            let input = named.first { $0.0 == key }?.1 ?? (key.count == 1 ? key : "")
            if !input.isEmpty {
                var flags: UIKeyModifierFlags = []
                for c in said[i + 2] {
                    switch c {
                    case "m": flags.insert(.command)
                    case "c": flags.insert(.control)
                    case "a": flags.insert(.alternate)
                    default: flags.insert(.shift)
                    }
                }
                let command = UIKeyCommand(input: input, modifierFlags: flags, action: action)
                command.title = said[i]
                command.discoverabilityTitle = said[i]
                made.append(command)
            }
            i += 3
        }
        return made
    }

    /// iPadOS ran `command`: its key pressed and let go.
    static func ran(_ command: UIKeyCommand) {
        guard let input = command.input else { return }
        let key = named.first { $0.1 == input }?.0
        let name = key.flatMap { proper[$0] } ?? input
        if said(name, true) { return }
        UI.modifiers = heldNow(command.modifierFlags)
        UI.option = ""
        uiKey(name, true)
        uiKey(name, false)
    }

    /// Whether this press of `name` with Command held, heard as a command or as a key, is one just heard the other way.
    static func said(_ name: String, _ command: Bool) -> Bool {
        let now = CACurrentMediaTime()
        let same = last.0 == name.lowercased() && now - last.1 < 0.05 && last.2 != command
        last = (name.lowercased(), now, command)
        return same
    }
}

#endif

// MARK: - what VoiceOver is told

/// What shows a view's name and its description elsewhere on the screen (uiSetLabelledBy, uiSetDescribedBy): UIKit has no
/// relation for either, so their words are read as VoiceOver asks for the view's own, as they are then.
final class Relations {
    weak var label: UIView?
    weak var describer: UIView?
}
private var relationsKey: UInt8 = 0
func relations(_ v: UIView, _ make: Bool) -> Relations? {
    if let r = objc_getAssociatedObject(v, &relationsKey) as? Relations { return r }
    if !make { return nil }
    let r = Relations()
    objc_setAssociatedObject(v, &relationsKey, r, .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
    return r
}

/// What a view says, in words: a label's, or the name it is given, or what it holds.
func wordsOf(_ v: UIView?) -> String {
    guard let v = v else { return "" }
    if let l = v as? UILabel { return (l.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines) }
    if let given = v.accessibilityLabel, !given.isEmpty { return given }
    var words: [String] = []
    wordsWithin(v, &words)
    return words.joined(separator: " ")
}
/// The words of what labels `v` on the screen, or nil; not of what labels that in its turn, which may be `v`.
private var naming = false
func labelledWords(_ v: UIView?) -> String? {
    guard !naming, let v = v, let by = relations(v, false)?.label else { return nil }
    naming = true
    defer { naming = false }
    let words = wordsOf(by)
    return words.isEmpty ? nil : words
}
/// `own`, the hint `v` is given, and after it the words of what describes it on the screen, where they are not in it.
func describedHint(_ v: UIView?, _ own: String?) -> String? {
    guard let v = v, let by = relations(v, false)?.describer else { return own }
    let words = wordsOf(by)
    guard let o = own, !o.isEmpty else { return words.isEmpty ? own : words }
    return words.isEmpty || o.hasSuffix(words) ? o : o + ". " + words
}

/// What labels the node, or describes it, on the screen: another node, or null for nothing.
func uiSetLabelledBy(_ node: V, _ by: V) -> V {
    if let v = view(node), view(by) != nil || relations(v, false) != nil { relations(v, true)?.label = view(by) }
    return .vNull
}
func uiSetDescribedBy(_ node: V, _ by: V) -> V {
    if let v = view(node), view(by) != nil || relations(v, false) != nil { relations(v, true)?.describer = view(by) }
    return .vNull
}

/// The node is up as a dialog: VoiceOver stays in it, where it is beside anything else.
func uiSetModal(_ node: V, _ on: V) -> V {
    view(node)?.accessibilityViewIsModal = rtB(on)
    return .vNull
}

#if os(iOS)
/// VoiceOver's three fingers over `v`: a page on or back, nine tenths of what shows, where it scrolls that way, and
/// whether it did. UIKit names the way down and up by where the scroll goes, and across by where the fingers do.
func readerScroll(_ v: UIView, _ direction: UIAccessibilityScrollDirection) -> Bool {
    guard let h = pointerHandlers(v, false), h.along != 0, let s = h.hands, s.most > 0.5 else { return false }
    let toward: Double
    switch direction {
    case .down where h.along == 1, .left where h.along == 2, .next: toward = 1
    case .up where h.along == 1, .right where h.along == 2, .previous: toward = -1
    default: return false
    }
    if !s.goes(toward) { return false }
    let page = toward * 0.9 * Double(h.along == 2 ? v.bounds.width : v.bounds.height)
    Wheel.turn([v], h.along == 2 ? page : 0, h.along == 2 ? 0 : page, true)
    UIAccessibility.post(notification: .pageScrolled, argument: nil)
    return true
}
#endif

