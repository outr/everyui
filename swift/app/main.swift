// everyui on tvOS, iOS and iPadOS: a UIKit app whose root view is the render root, then the shared `main`.
//
//   --freeze=<seconds>   step the animation that far on a virtual clock and stop (tools/check.sh)
//   --viewport=WxH       lay out at that size whatever the screen (the frame check on a phone)
//   --tv-height=<units>  an Apple TV's screen that tall in units, in place of its 1080 points (AppleApp.tvHeight)
//   --drive=<port>       take a test's input on 127.0.0.1:<port>, in a build compiled with -D EVERYUI_DRIVE
//                        (tools/apple-drive.sh); EVERYUI_DRIVE=<port> in the environment does the same

import UIKit

/// A window's content: its root, what UIKit tells it of fingers, keys and sizes, each told on with that window acting
/// (Panes, WindowsRuntime.swift), and the start of the program in the first.
final class RootViewController: UIViewController {
    private let pane: Pane

    init(_ pane: Pane) {
        self.pane = pane
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) { return nil }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .white
        view.clipsToBounds = true
        // The render root is a view of its own: a fixed viewport at the top-left, where one was asked for (the screen
        // shows what fits), else the screen inside its safe area (viewDidLayoutSubviews)
        let root = UIView(frame: CGRect(origin: .zero, size: UI.viewport ?? view.bounds.size))
        root.backgroundColor = .white
        root.clipsToBounds = true
        view.addSubview(root)
        pane.root = root
        #if os(iOS)
        // an iPad's trackpad or mouse: its hover (enter, leave, moves), and its scrolling and its shape (PointerDesk)
        view.addGestureRecognizer(UIHoverGestureRecognizer(target: self, action: #selector(hovered(_:))))
        let desk = PointerDesk(pane)
        pane.desk = desk
        desk.install(view)
        #elseif os(tvOS)
        // a finger moved over the remote's touch surface (RemoteSwipe), which tvOS tells as touches and never as presses:
        // its own focus engine alone makes moves of them, and the app has none of its views in that
        let swipe = UIPanGestureRecognizer(target: self, action: #selector(swiped(_:)))
        swipe.allowedTouchTypes = [NSNumber(value: UITouch.TouchType.indirect.rawValue)]
        swipe.cancelsTouchesInView = false
        view.addGestureRecognizer(swipe)
        #endif
    }

    /// The root placed inside the safe area on an iPhone or an iPad (the status bar, the Dynamic Island or the camera's
    /// cutout, the home indicator, the rounded corners), at every rotation and split-view size, and told when that
    /// changes its size or where it lies in the window. An Apple TV's whole screen is the app's, as a Roku's and an
    /// Android TV's are.
    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        guard UI.viewport == nil, let root = pane.root else { return }
        let before = pane.safe
        #if os(iOS)
        pane.safe = view.safeAreaInsets
        #endif
        let moved = pane.safe != before
        let frame = view.bounds.inset(by: pane.safe)
        if root.frame != frame || moved {
            let resized = root.frame.size != frame.size
            root.frame = frame
            pane.ground?.frame = frame
            if resized || moved { pane.changed() }
        }
    }

    // a keyboard's presses (an iPad's, the Mac's on the simulator) come to what is first to answer them
    override var canBecomeFirstResponder: Bool { true }

    #if os(iOS)
    /// The status bar's words dark on a light ground and light on a dark one (the root's, uiSetBackgroundColor).
    override var preferredStatusBarStyle: UIStatusBarStyle {
        var white: CGFloat = 1
        var alpha: CGFloat = 1
        (view.backgroundColor ?? .white).getWhite(&white, alpha: &alpha)
        return white < 0.5 ? .lightContent : .darkContent
    }

    override func traitCollectionDidChange(_ previous: UITraitCollection?) {
        super.traitCollectionDidChange(previous)
        if previous?.userInterfaceStyle != traitCollection.userInterfaceStyle {
            for f in UI.schemes { RtGuard("the colour scheme", f, [uiColorScheme()]) }
        }
    }

    // A finger, or a trackpad's press: the first of them followed (uiTouch), in the root's points.
    private var following: UITouch? = nil

    private func at(_ touch: UITouch) -> CGPoint { touch.location(in: pane.root) }

    private func pressed(_ touch: UITouch, _ event: UIEvent?) {
        let finger = touch.type != .indirectPointer
        UI.button = !finger && event?.buttonMask.contains(.secondary) == true ? 2 : 0
        if let flags = event?.modifierFlags {
            UI.modifiers = (flags.contains(.control), flags.contains(.command), flags.contains(.alternate),
                            flags.contains(.shift))
        }
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard following == nil, Touch.pane == nil, let touch = touches.first else { return }
        following = touch
        Panes.front(pane)
        Touch.pane = pane
        WebPage.touched(touch.view)
        pressed(touch, event)
        uiTouch("down", at(touch), touch.type != .indirectPointer)
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let touch = following, touches.contains(touch) else { return }
        pane.within { uiTouch("move", at(touch), touch.type != .indirectPointer) }
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let touch = following, touches.contains(touch) else { return }
        following = nil
        pane.within { uiTouch("up", at(touch), touch.type != .indirectPointer) }
        Touch.pane = nil
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let touch = following, touches.contains(touch) else { return }
        following = nil
        pane.within { uiTouch("cancel", at(touch), touch.type != .indirectPointer) }
        Touch.pane = nil
    }

    @objc func hovered(_ hover: UIHoverGestureRecognizer) {
        UI.modifiers = heldNow(hover.modifierFlags)
        switch hover.state {
        case .began, .changed: pane.within { uiHover(hover.location(in: pane.root)) }
        default: pane.within { uiHover(nil) }
        }
    }

    /// The app's shortcuts, which iPadOS lists while Command is held down, and one of them run by it (Shortcuts).
    override var keyCommands: [UIKeyCommand]? {
        presentedViewController == nil ? pane.within { Shortcuts.all(#selector(commanded(_:))) } : nil
    }

    @objc func commanded(_ command: UIKeyCommand) {
        Panes.front(pane)
        Shortcuts.ran(command)
    }

    /// VoiceOver's two fingers drawn back and forth: Escape, which closes a dialog or goes back.
    override func accessibilityPerformEscape() -> Bool {
        Panes.front(pane)
        UI.modifiers = (false, false, false, false)
        let taken = uiKey("Escape", true)
        uiKey("Escape", false)
        return taken
    }
    #endif

    #if os(tvOS)
    private var swipe = RemoteSwipe()

    /// The remote's touch surface, a gesture spanning the view from one edge of it to the other whatever the remote.
    @objc func swiped(_ pan: UIPanGestureRecognizer) {
        let size = view.bounds.size
        guard size.width > 0, size.height > 0 else { return }
        let by = pan.translation(in: view)
        switch pan.state {
        case .began, .changed:
            if pan.state == .began { swipe.begin() }
            uiSwiped(swipe.moved(Double(by.x / size.width), Double(by.y / size.height)))
        case .ended:
            let speed = pan.velocity(in: view)
            uiSwiped(swipe.ended(Double(speed.x / size.width), Double(speed.y / size.height)))
        default: swipe.stop()
        }
    }
    #endif

    /// Whether the app took the Menu press being held: its release is the app's too, or tvOS would leave the app on it.
    private var menuTaken = false

    override func pressesBegan(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
        #if os(tvOS)
        // (a thumb slides a little as it presses: the rest of its movement is not a swipe)
        swipe.stop()
        #endif
        // (a dialog or a picker of the system's over the app hands on the presses it has no use for, Menu as it closes
        // among them: they are not the app's, which would go back a page behind it)
        if presentedViewController != nil {
            super.pressesBegan(presses, with: event)
            return
        }
        Panes.front(pane)
        let menu = presses.contains(where: { $0.type == .menu })
        let taken = presses.contains(where: { uiKeyEvent($0, true) })
        if menu { menuTaken = taken }
        if !taken { super.pressesBegan(presses, with: event) }
    }

    /// A press the system took back (another app came in front with it down): let go, as far as the app goes.
    override func pressesCancelled(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
        pane.within { for p in presses { _ = uiKeyEvent(p, false) } }
        if presses.contains(where: { $0.type == .menu }) { menuTaken = false }
        super.pressesCancelled(presses, with: event)
    }

    override func pressesEnded(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
        let taken = pane.within { presses.contains(where: { uiKeyEvent($0, false) }) }
        if menuTaken && presses.contains(where: { $0.type == .menu }) {
            menuTaken = false
        } else if !taken {
            super.pressesEnded(presses, with: event)
        }
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        becomeFirstResponder()
        begin()
    }

    /// The program started, once: as its screen appears, or before that where iOS woke the app in the background for a
    /// notification (NoticeDesk.tell), its screen laid out all the same for when it is brought to the front. In a window
    /// after the first, that window's content made by the program, which is running by then.
    func begin() {
        if pane.begun { return }
        view.window?.layoutIfNeeded()
        if pane !== Panes.first {
            UI.begin?()
            Panes.start(pane)
            return
        }
        pane.begun = true
        registerFonts()
        let root = "\(Int(pane.root.bounds.width))x\(Int(pane.root.bounds.height))"
        let screen = "\(Int(view.bounds.width))x\(Int(view.bounds.height))"
        print("[ui] root \(root) screen \(screen) scale \(view.window?.screen.scale ?? 0) idiom \(rtS(uiIdiom()))")
        do {
            _ = try rtMain()
        } catch {
            RtReportError("the app's start", error)
        }
        Panes.settled(pane)
    }
}

final class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?

    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        for a in CommandLine.arguments {
            if a.hasPrefix("--freeze=") { UI.freeze = Double(a.dropFirst("--freeze=".count)) ?? -1.0 }
            if a.hasPrefix("--viewport=") {
                let parts = a.dropFirst("--viewport=".count).split(separator: "x").compactMap { Double($0) }
                if parts.count == 2 { UI.viewport = CGSize(width: parts[0], height: parts[1]) }
            }
            #if os(tvOS)
            if a.hasPrefix("--tv-height=") { UI.tvHeight = Double(a.dropFirst("--tv-height=".count)) ?? 0 }
            #endif
        }
        uiCrashGuard()
        uiDriveStart()
        // before the launch is over, or a press on a notification that started the app is never told
        // @needs uiNotice uiPush
        #if os(iOS)
        NoticeDesk.start()
        #endif
        // @end needs
        let root = RootViewController(Panes.first)
        UI.begin = { [weak root] in root?.begin() }
        Panes.first.controller = root
        Panes.make = { RootViewController($0) }
        Panes.main = { try rtMain() }
        if Panes.scened {
            // the windows are scenes' (WindowScene), the first's with this content: laid out already, at the screen's size,
            // as a notification may start the program in the background before there is a scene to show it in
            root.view.frame = UIScreen.main.bounds
            root.view.layoutIfNeeded()
            return true
        }
        let w = UIWindow(frame: UIScreen.main.bounds)
        w.backgroundColor = .white
        w.rootViewController = root
        w.makeKeyAndVisible()
        window = w
        return true
    }

    // @needs uiPush
    #if os(iOS)
    // Apple's push service: the device's token or why there is none, and a push handed to the app itself
    // (content-available), with a launch in the background where it was not running.
    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        ApnsTokens.came(deviceToken)
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        ApnsTokens.failed(error)
    }

    func application(_ application: UIApplication, didReceiveRemoteNotification userInfo: [AnyHashable: Any],
                     fetchCompletionHandler completionHandler: @escaping (UIBackgroundFetchResult) -> Void) {
        NoticeDesk.arrived(userInfo) { completionHandler(.newData) }
    }
    #endif
    // @end needs
}

setvbuf(stdout, nil, _IOLBF, 0)
UIApplicationMain(CommandLine.argc, CommandLine.unsafeArgv, nil, NSStringFromClass(AppDelegate.self))
