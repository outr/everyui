// everyui — the app's windows on Apple devices (everyui.Window, Platform.openWindow): what is one window's, which of them
// is acting, and, on an iPad whose app asks for several (AppleApp.windows), the UIKit scenes they are.
//
// Everything is in the one process and on the main thread, so "the window acting" is one: the one an event came to, or the
// one the program says it works in (everyui.Window.within). The program and the runtime each keep it, and each tells the
// other as it changes, so they never differ. A function of the runtime's given a node finds its window by the node
// (`Panes.of`); one given none is the window acting's (`UI.root`, `UI.safe` and the rest read it). An app that asks for
// no more, an iPhone and an Apple TV have the one window there always was: nothing is looked for, told or kept.

import UIKit

// MARK: - what is one window's

/// One of the app's windows: what the runtime keeps for it alone.
final class Pane {
    /// What the program knows it by (AppleWindow): 1 the first.
    let id: Int
    /// The view every component of it hangs off, and what shows that: its controller, which makes it.
    var root: UIView! = nil
    var controller: UIViewController? = nil
    /// What the screen's edges take of it (UI.safe), and the keyboard of its root's foot (FieldKeyboard).
    var safe: UIEdgeInsets = .zero
    var covered: CGFloat = 0
    /// Told as its root changes size (uiOnResize).
    var resized: [V] = []
    /// The keys it was told are down and not yet that they are let go (uiPressesOver).
    var pressed: Set<String> = []
    /// What lies under its root and may be drawn past it, and its ground's colours (EdgeGround).
    var ground: UIView? = nil
    let marked = NSHashTable<UIView>.weakObjects()
    let past = NSHashTable<UIView>.weakObjects()
    var colour: UIColor = .white
    var edges = ""
    #if os(iOS)
    /// The field, the rich editor and the web page its keyboard is in: each window of an iPad keeps its own, whichever
    /// the keys go to.
    weak var field: FieldBox? = nil
    weak var writing: WritingBox? = nil
    weak var page: WebPage? = nil
    /// Its trackpad's and mouse's scrolling and shape, which UIKit holds only weakly.
    var desk: PointerDesk? = nil
    /// The scene's session it is shown by, where the app has scenes.
    var session: UISceneSession? = nil
    #endif
    /// Where it is, by the program's own path, and the name it was opened under: what it comes back by.
    var path = ""
    var name = ""
    /// Whether its content was made, or is being: the program itself started, for the first.
    var begun = false
    /// False once it is closed for good.
    private(set) var open = true
    /// What waits on something of the system's over it (a picker), ended as it closes, by who waits.
    var ends: [ObjectIdentifier: () -> Void] = [:]

    init(_ id: Int) { self.id = id }

    var window: UIWindow? { root?.window }

    /// `body` with this window acting, then the one that was. Where it already is, as it always is with one window, `body`
    /// alone.
    @discardableResult
    func within<T>(_ body: () -> T) -> T {
        let was = Panes.acting
        if was === self || !begun || !open { return body() }
        Panes.act(self)
        defer { Panes.act(was) }
        return body()
    }

    /// Its root changed size or place: its listeners told, once it has any content.
    func changed() {
        if self === Panes.acting || begun { within { uiResized() } }
    }

    /// The keyboard's presses its controller's again, which they come to where no field, editor or page has them.
    func takeKeys() {
        if let c = window?.rootViewController, !c.isFirstResponder { _ = c.becomeFirstResponder() }
    }

    /// Closed for good, by the person, the program or the system: what it was doing ended, what is in it taken apart by the
    /// program, and another window acting. One whose content was never started has nothing to take apart, and the first
    /// then waits for another scene, as the program starts in it.
    func close() {
        if !open { return }
        #if os(iOS)
        session = nil
        #endif
        if !begun && self === Panes.first { return }
        if begun {
            #if os(iOS)
            if Touch.pane === self {
                within { uiTouch("cancel", Touch.downAt, UI.finger) }
                Touch.pane = nil
            }
            Hover.left(self)
            KeyHold.left(self)
            if WordSelection.any && WordSelection.pane === self { within { WordSelection.letGo() } }
            #endif
            let due = ends
            ends = [:]
            for end in due.values { end() }
            within { Panes.say("closed", self) }
        }
        open = false
        Panes.gone(self)
        resized = []
        controller = nil
    }
}

/// The app's windows.
enum Panes {
    /// The one there always is: made with the app, whether or not a screen shows it yet.
    static let first = Pane(1)
    @exclusivity(unchecked) static var acting: Pane = first
    @exclusivity(unchecked) static var all: [Pane] = [first]
    /// Whether there are two or more, without which none is looked for.
    @exclusivity(unchecked) static var several = false
    private static var made = 1

    /// Whether the app asked for several windows (AppleApp.windows): its Info.plist, as iPadOS reads it, has a scene
    /// manifest, and its windows are then scenes', made by WindowScene rather than by the app's delegate. An iPhone's and an
    /// Apple TV's do not: the key is the iPad's alone.
    static let scened: Bool = {
        #if os(iOS)
        return Bundle.main.object(forInfoDictionaryKey: "UIApplicationSceneManifest") != nil
        #else
        return false
        #endif
    }()

    /// The window used last, while it is in front: the one with the focus. None while none is in front.
    static var focused: Pane? = nil

    /// The controller of a window's content (main.swift's RootViewController), and the program's own start, for a window
    /// of an app that says nothing of what its windows hold (everyui.Window.each).
    static var make: ((Pane) -> UIViewController)? = nil
    static var main: (() throws -> V)? = nil

    /// The window `v` is in; the one acting where it is in none.
    static func of(_ v: UIView?) -> Pane {
        if !several { return acting }
        guard let w = v?.window else { return acting }
        return all.first { $0.window === w } ?? acting
    }

    /// The window `v` is the root of, or nil.
    static func rooted(_ v: UIView) -> Pane? {
        if v === acting.root { return acting }
        return several ? all.first { $0.root === v } : nil
    }

    // ---- what the program is told, and says ----

    /// The program's one hook for its windows (uiOnWindows): what happened, to which window, and its path and name.
    private static var hook: V = .vNull
    /// The windows whose content waits for the program to have said it hears of them.
    private static var waiting: [Pane] = []

    static func say(_ kind: String, _ pane: Pane, _ path: String = "", _ name: String = "") {
        if rtIsFn(hook) { RtGuard("a window", hook, [.vStr(kind), .vInt(pane.id), .vStr(path), .vStr(name)]) }
    }

    static func hear(_ f: V) {
        if !rtIsFn(hook) { _ = RtHeld.hold(f) }   // for good, as the windows are
        hook = f
        // (on a turn of its own, once the program's start is over)
        DispatchQueue.main.async {
            let due = waiting
            waiting = []
            for pane in due where pane.open { start(pane) }
        }
    }

    /// The closures of the program's that the windows hold, for the collector.
    static func roots() -> [V] { all.flatMap { $0.resized } }

    /// `pane` acting from now on, and the program told so. Not one with no content yet, which the program does not know.
    static func act(_ pane: Pane) {
        if pane === acting || !pane.begun || !pane.open { return }
        acting = pane
        say("acts", pane)
    }

    /// The program says which of its windows it works in now.
    static func acts(_ id: Int) {
        if id != acting.id, let pane = all.first(where: { $0.id == id }) { acting = pane }
    }

    /// The person used `pane` (a touch, a key, a click that brought it forward): it acts from now on, and has the focus.
    static func front(_ pane: Pane) {
        act(pane)
        if !scened || focused === pane || !pane.begun || !pane.open { return }
        blur()
        focused = pane
        pane.within { say("focus", pane) }
    }

    /// The window with the focus lost it: the keys down in it let go, and the program told.
    static func blur() {
        guard let pane = focused else { return }
        focused = nil
        if !pane.open { return }
        pane.within {
            uiPressesOver()
            say("blur", pane)
        }
    }

    /// The content of a window after the first made, by the program, with it acting.
    static func start(_ pane: Pane) {
        if pane.begun || !pane.open { return }
        if !rtIsFn(hook) {
            waiting.append(pane)
            return
        }
        pane.begun = true
        acting = pane
        say("opened", pane, pane.path, pane.name)
        settled(pane)
    }

    /// The focus to `pane` as its content is there, where the system has given it the keys already.
    static func settled(_ pane: Pane) {
        if pane.window?.isKeyWindow == true { front(pane) }
    }

    fileprivate static func gone(_ pane: Pane) {
        all.removeAll { $0 === pane }
        several = all.count > 1
        if focused === pane { focused = nil }
        if acting === pane, let next = all.last(where: { $0.begun }) { act(next) }
    }

    fileprivate static func another() -> Pane {
        made += 1
        let pane = Pane(made)
        all.append(pane)
        several = all.count > 1
        return pane
    }
}

/// `f` of the program's called in the window `v` is in: what every view's own events go through (a field's, a page's, a
/// player's), whichever window is acting as they come.
@discardableResult
func RtGuardIn(_ v: UIView?, _ place: String, _ f: V, _ args: [V]) -> V {
    Panes.of(v).within { RtGuard(place, f, args) }
}

// MARK: - what the program asks (everyui.render.AppleWindow)

/// Whether the app's windows are scenes, of which it may have several.
func uiWindowed() -> V { .vBool(Panes.scened) }

/// `f(what, window, path, name)` for what happens to the app's windows: "opened" (its content is to be made, at the path),
/// "closed", "acts", "focus" and "blur", "shown" and "hidden", and "named".
func uiOnWindows(_ f: V) -> V {
    Panes.hear(f)
    return .vNull
}

/// The window the program works in now.
func uiWindowActs(_ id: V) -> V {
    Panes.acts(Int(dbl(id)))
    return .vNull
}

/// Where the window is now, by the program's path: what it comes back at.
func uiWindowPath(_ id: V, _ path: V) -> V {
    let n = Int(dbl(id))
    Panes.all.first { $0.id == n }?.path = rtS(path)
    return .vNull
}
func uiWindowName(_ id: V) -> V {
    let n = Int(dbl(id))
    return .vStr(Panes.all.first { $0.id == n }?.name ?? "")
}
/// Its name kept no longer: a later window of that name starts afresh.
func uiWindowForget(_ id: V) -> V {
    let n = Int(dbl(id))
    Panes.all.first { $0.id == n }?.name = ""
    return .vNull
}

/// The program's start run again, for a window of an app that has not said what its windows hold.
func uiWindowMain() throws -> V { try Panes.main?() ?? .vNull }

/// Another window asked for at `path`, under `name` or "": whether one was. It comes a moment after.
func uiWindowOpen(_ path: V, _ name: V) -> V {
    #if os(iOS)
    return .vBool(Panes.ask(rtS(path), rtS(name)))
    #else
    return .vBool(false)
    #endif
}

/// The app opened at `path` by the system with no window of its left: the one on its way is at it, or one is asked for.
func uiWindowStart(_ path: V) -> V {
    #if os(iOS)
    if let pane = Panes.all.first(where: { !$0.begun }) { pane.path = rtS(path) }
    else { _ = Panes.ask(rtS(path), "") }
    #endif
    return .vNull
}

/// The window closed, and brought to the front.
func uiWindowClose(_ id: V) -> V {
    #if os(iOS)
    let n = Int(dbl(id))
    if let session = Panes.all.first(where: { $0.id == n })?.session {
        UIApplication.shared.requestSceneSessionDestruction(session, options: nil) { error in
            print("[ui] window: not closed: " + error.localizedDescription)
        }
    }
    #endif
    return .vNull
}
func uiWindowRaise(_ id: V) -> V {
    #if os(iOS)
    let n = Int(dbl(id))
    if let session = Panes.all.first(where: { $0.id == n })?.session {
        UIApplication.shared.requestSceneSessionActivation(session, userActivity: nil, options: nil) { error in
            print("[ui] window: not brought forward: " + error.localizedDescription)
        }
    }
    #endif
    return .vNull
}

/// What iPadOS calls the window acting among the app's others.
func uiWindowTitle(_ title: V) -> V {
    #if os(iOS)
    if Panes.scened { Panes.acting.window?.windowScene?.title = rtS(title) }
    #endif
    return .vNull
}

// MARK: - an iPad's scenes

#if os(iOS)

extension Panes {
    /// What a window comes back by, as iPadOS keeps it: its path and its name.
    static let activity = "com.outr.everyui.window"

    static func place(_ path: String, _ name: String) -> NSUserActivity {
        let said = NSUserActivity(activityType: activity)
        said.isEligibleForHandoff = false
        said.userInfo = ["path": path, "name": name]
        return said
    }

    /// Another scene asked of iPadOS: that of a window of this name closed or put away before, where it keeps one, else a
    /// new one. False where the app has no more than the one window.
    static func ask(_ path: String, _ name: String) -> Bool {
        let app = UIApplication.shared
        guard scened, app.supportsMultipleScenes else { return false }
        let shown = all.compactMap { $0.session }
        let kept: UISceneSession? = name.isEmpty ? nil : app.openSessions.first { s in
            s.role == .windowApplication && !shown.contains(s) &&
                (s.stateRestorationActivity?.userInfo?["name"] as? String) == name
        }
        let how = UIScene.ActivationRequestOptions()
        how.requestingScene = acting.window?.windowScene
        app.requestSceneSessionActivation(kept, userActivity: place(path, name), options: how) { error in
            print("[ui] window: not opened: " + error.localizedDescription)
        }
        return true
    }

    /// The window a scene now shows: the first, until a scene has it (the program may be running in it already, started in
    /// the background for a notification), then another for each.
    static func connected(_ session: UISceneSession, _ path: String, _ name: String) -> Pane {
        if first.open && first.session == nil {
            first.session = session
            first.name = name
            if !path.isEmpty {
                first.path = path
                if first.begun { first.within { uiOpenAt(path) } }
                // (a notification's path, which started the app, before the one it was left at)
                else if UI.openPath.isEmpty { UI.openPath = path }
            }
            if first.begun && !name.isEmpty { first.within { say("named", first, "", name) } }
            return first
        }
        let pane = another()
        pane.session = session
        pane.path = path
        pane.name = name
        pane.controller = make?(pane)
        return pane
    }

    /// The window `scene` shows brought to the front of the others, as what the person pressed was of it.
    static func front(_ scene: UIScene?) {
        if let s = scene?.session, let pane = all.first(where: { $0.session === s }) { front(pane) }
    }
}

/// A scene's window, which says as the keys come to it: with two side by side, a click or the keyboard's own switch.
final class PaneWindow: UIWindow {
    weak var pane: Pane?
    override func becomeKey() {
        super.becomeKey()
        if let p = pane { Panes.front(p) }
    }
}

/// One of the app's windows on an iPad, as UIKit tells of it. Named in the Info.plist AppleApp.windows writes, so by a name
/// with no module before it.
@objc(EveryUIWindowScene)
final class WindowScene: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?
    private var pane: Pane? = nil

    /// A new window, one brought back as the app starts again, or one iPadOS had let go of to save memory: at the path asked
    /// for, else the one it was left at.
    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions) {
        guard let place = scene as? UIWindowScene else { return }
        let asked = options.userActivities.first { $0.activityType == Panes.activity }
        let said = (asked ?? session.stateRestorationActivity)?.userInfo
        let pane = Panes.connected(session, said?["path"] as? String ?? "", said?["name"] as? String ?? "")
        self.pane = pane
        let w = PaneWindow(windowScene: place)
        w.backgroundColor = .white
        w.pane = pane
        w.rootViewController = pane.controller
        window = w
        w.makeKeyAndVisible()
    }

    func sceneDidBecomeActive(_ scene: UIScene) {
        guard let p = pane, p.begun else { return }
        p.within { Panes.say("shown", p) }
        if Panes.focused == nil && p.window?.isKeyWindow == true { Panes.front(p) }
    }

    func sceneWillResignActive(_ scene: UIScene) { hidden() }
    func sceneDidEnterBackground(_ scene: UIScene) { hidden() }

    private func hidden() {
        guard let p = pane, p.begun else { return }
        if Panes.focused === p { Panes.blur() }
        p.within { Panes.say("hidden", p) }
    }

    /// Kept by iPadOS as it puts the window away, for when it is next shown, in this run of the app or another.
    func stateRestorationActivity(for scene: UIScene) -> NSUserActivity? {
        pane.map { Panes.place($0.path, $0.name) }
    }

    /// Closed by the person or the program, or let go of to save memory, which UIKit does not tell apart here. Either way
    /// what is in it is taken apart; one only let go of has its session, and comes back by what was kept of it.
    func sceneDidDisconnect(_ scene: UIScene) {
        pane?.close()
        pane = nil
        window?.rootViewController = nil
        window = nil
    }
}

#endif
