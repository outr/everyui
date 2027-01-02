// @needs uiNotice uiPush
import UIKit
import UserNotifications

// Notifications on an iPhone and an iPad (everyui.push; tvos/.../render/AppleNotices.scala and PushAccess.scala): what
// the app shows of its own, what is done of one (pressed, a button, words typed, cleared), and what a push brings the
// app itself. What a notification is made of is NoticeKitRuntime.swift's. On an Apple TV, whose notifications are a badge
// at most, every call answers that there is nothing.
//
// All of this file but the marks above is left out of an app that uses none of it (AppleApp.needed), and what asks Apple
// for a push token, between marks of its own, out of one that shows only its own.

#if os(iOS)

/// Something of a notification to tell the program: `kind` is "press", "act" (`action` its button, `text` the words
/// typed), "dismiss", "front" (a push that came with the app in front) or "push" (one handed to the app in the
/// background), `said` the notification's keys.
struct NoticeHeard {
    let kind: String
    let ticket: Int
    let action: String
    let text: String
    let said: [String: String]
}

enum NoticeDesk {
    /// Everything asked of the notification centre, one at a time in the order it was asked, never on the main queue: a
    /// notice shown after another of its tag was closed is not closed with it.
    static let queue = DispatchQueue(label: "everyui-notices", qos: .userInitiated)
    /// How long the program has to say it is done with what it was told: iOS gives an app woken in the background about
    /// 30 seconds in all.
    static let patience = 25.0

    private static let delegate = NoticeDelegate()
    private static var listener: V = .vNull
    /// What came before the program listened.
    private static var waiting: [NoticeHeard] = []
    /// What ends each thing told, by its ticket, until the program is done with it.
    private static var ends: [Int: () -> Void] = [:]
    /// The notification each was told of, for one that is to stand again.
    private static var acted: [Int: UNNotificationRequest] = [:]
    private static var next = 0
    private static var observer: NSObjectProtocol? = nil
    /// Whether the app has been in front in this run: a button chosen before that started it.
    private static var fronted = false

    /// Heard from the launch on: iOS hands a press that starts the app to the delegate set before the launch is over.
    static func start() {
        NoticeKit.centre.delegate = delegate
        observer = NotificationCenter.default.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil,
                                                          queue: .main) { _ in
            fronted = true
            sweep()
        }
    }

    static var front: Bool { UIApplication.shared.applicationState != .background }

    // MARK: who is signed in

    private static let markSetting = "everyui." + NoticeKit.markKey

    /// Whether one that names `mark` is for who is signed in here (PushMessage.isFor), by the setting the program keeps.
    static func isFor(_ mark: String?) -> Bool {
        guard let m = mark, !m.isEmpty else { return true }
        return UserDefaults.standard.string(forKey: markSetting) == m
    }

    // MARK: telling the program

    static func listen(_ f: V) {
        if rtIsFn(listener) { return }
        _ = RtHeld.hold(f)   // for good, as the delegate is
        listener = f
        // (on a turn of its own, once the app's `main` has attached to what it hears)
        DispatchQueue.main.async {
            let all = waiting
            waiting = []
            for h in all { hand(h) }
        }
    }

    /// The program told, and `end` run once it is done, or out of time: the app is kept running meanwhile.
    static func tell(_ kind: String, _ action: String, _ text: String, _ said: [String: String],
                     _ request: UNNotificationRequest?, _ end: @escaping () -> Void) {
        next += 1
        let ticket = next
        var held = UIBackgroundTaskIdentifier.invalid
        ends[ticket] = {
            end()
            if held != .invalid { UIApplication.shared.endBackgroundTask(held) }
        }
        acted[ticket] = request
        held = UIApplication.shared.beginBackgroundTask(withName: "everyui-notice") { finish(ticket) }
        DispatchQueue.main.asyncAfter(deadline: .now() + patience) {
            if ends[ticket] != nil {
                print("[ui] notice: no answer in \(Int(patience)) s to " + kind + (action.isEmpty ? "" : " " + action))
                finish(ticket)
            }
        }
        // woken in the background, the program is started here: no screen of it need ever appear
        if !rtIsFn(listener) && !front { UI.begin?() }
        var all = said
        if !fronted { all["everyui.launched"] = "true" }
        let heard = NoticeHeard(kind: kind, ticket: ticket, action: action, text: text, said: all)
        if rtIsFn(listener) { hand(heard) }
        // a press with a path starts the app there, whether or not the program ever listens to notifications
        else if kind == "press", let path = said["path"], !path.isEmpty {
            uiOpenAt(path)
            finish(ticket)
        }
        else { waiting.append(heard) }
    }

    private static func hand(_ h: NoticeHeard) {
        // (out of time meanwhile)
        if ends[h.ticket] == nil { return }
        let said = rtArr(h.said.flatMap { [V.vStr($0.key), V.vStr($0.value)] })
        RtGuard("a notification", listener, [.vStr(h.kind), .vInt(h.ticket), .vStr(h.action), .vStr(h.text), said])
    }

    private static func finish(_ ticket: Int) {
        acted.removeValue(forKey: ticket)
        ends.removeValue(forKey: ticket)?()
    }

    /// The program is done with `ticket`. With `again`, the notification it was of, which iOS took away as its button was
    /// pressed, is put back with no sound, unless one stands in its place by now.
    static func done(_ ticket: Int, _ again: Bool) {
        guard again, let request = acted[ticket], ends[ticket] != nil,
              let content = request.content.mutableCopy() as? UNMutableNotificationContent else {
            finish(ticket)
            return
        }
        content.sound = nil
        content.interruptionLevel = .passive
        // (its picture is the system's by now, and no file of the app's to attach again)
        content.attachments = []
        let tag = NoticeKit.text(content.userInfo["tag"]) ?? ""
        queue.async {
            if NoticeKit.standing(tag.isEmpty ? request.identifier : tag).isEmpty {
                add(UNNotificationRequest(identifier: request.identifier, content: content, trigger: nil))
            }
            DispatchQueue.main.async { finish(ticket) }
        }
    }

    // MARK: showing one

    private static func add(_ request: UNNotificationRequest) {
        let why: String = NoticeKit.asked("no answer") { done in
            NoticeKit.centre.add(request) { error in done(error?.localizedDescription ?? "") }
        }
        if !why.isEmpty { print("[ui] notice: not shown: " + why) }
    }

    /// One shown as `look` says (everyui.push.AppleNotice), with `kept` its keys, on `queue`.
    static func post(_ look: [String: String], _ kept: [String: String]) {
        let says = { (k: String) -> String in look[k] ?? "" }
        let tag = kept["tag"] ?? ""
        let standing = NoticeKit.standing(tag)
        if says("onlyIfShowing") == "true" && standing.isEmpty {
            print("[ui] notice: an update alone, and none is shown: not shown")
            return
        }
        let quiet = says("quiet") == "true" || (says("once") == "true" && !standing.isEmpty)
        let content = UNMutableNotificationContent()
        content.title = says("title")
        content.subtitle = says("subtitle")
        content.body = says("body")
        content.threadIdentifier = says("thread")
        content.userInfo = kept
        if quiet { content.interruptionLevel = .passive }
        else {
            if says("mute") != "true" { content.sound = .default }
            if says("urgent") == "true" { content.interruptionLevel = .timeSensitive }
        }
        content.categoryIdentifier = NoticeKit.category(NoticeKit.buttons(says("buttons")), hidden: says("hidden"),
                                                        dismissal: says("dismissal") == "true")
        if let picture = NoticeKit.picture(says("picture"), within: 5) { content.attachments = [picture] }
        // whom it is for compared once more, its picture having taken its time
        if !isFor(kept["onlyFor"]) {
            print("[ui] notice: for someone not signed in here: not shown")
            return
        }
        // in place of the one with its tag, whatever name that stands under
        let name = tag.isEmpty ? UUID().uuidString : tag
        NoticeKit.remove(standing.filter { $0.request.identifier != name })
        add(UNNotificationRequest(identifier: name, content: content, trigger: nil))
    }

    /// Those whose time is up taken away (`Notice.timeoutAfter`, a push's "noticeTimeoutAfter"): iOS takes none away by
    /// itself, so it is done as the app comes to the front, or is woken.
    static func sweep() {
        queue.async {
            NoticeKit.remove(NoticeKit.delivered().filter {
                guard let said = NoticeKit.text($0.request.content.userInfo["noticeTimeoutAfter"]),
                      let seconds = Double(said), seconds > 0 else { return false }
                return Date().timeIntervalSince($0.date) >= seconds
            })
        }
    }

    // MARK: what a push brings the app

    /// A push handed to the app itself (content-available), with a launch in the background where it was not running. A
    /// close is done here, so it needs nothing of the program's; the rest is the program's, unless the system shows it to
    /// an app in front, which is then told by `willPresent`.
    static func arrived(_ info: [AnyHashable: Any], _ end: @escaping () -> Void) {
        let said = NoticeKit.said(info)
        if !isFor(said["onlyFor"]) {
            print("[ui] push: one for someone not signed in here dropped")
            end()
            return
        }
        sweep()
        let rest = said.keys.contains { $0 != "close" && $0 != "onlyFor" && $0 != "gcm.message_id" && !$0.hasPrefix("google.") }
        let shown = said["aps.alert"] == "true"
        if let tag = said["close"], !tag.isEmpty {
            queue.async {
                NoticeKit.close(tag)
                DispatchQueue.main.async {
                    if rest && !(shown && front) { tell("push", "", "", said, nil, end) } else { end() }
                }
            }
        }
        else if shown && front { end() }
        else { tell("push", "", "", said, nil, end) }
    }

    fileprivate static func pairs(_ v: V) -> [String: String] {
        let all = rtItems(v).map(rtS)
        var out: [String: String] = [:]
        var i = 0
        while i + 1 < all.count {
            out[all[i]] = all[i + 1]
            i += 2
        }
        return out
    }
}

/// What iOS tells of the app's notifications, always on the main queue as the program is.
final class NoticeDelegate: NSObject, UNUserNotificationCenterDelegate {
    /// One comes with the app in front. The app's own shows as it asked; a push shows nothing, and the app hears it.
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        let content = notification.request.content
        let said = NoticeKit.said(content.userInfo)
        if said["everyui.own"] != nil {
            completionHandler(content.interruptionLevel == .passive ? [.list] : [.banner, .list, .sound])
            return
        }
        completionHandler([])
        DispatchQueue.main.async {
            if NoticeDesk.isFor(said["onlyFor"]) { NoticeDesk.tell("front", "", "", said, nil, {}) }
            else { print("[ui] push: one for someone not signed in here dropped") }
        }
    }

    /// One pressed, a button on it, words typed into it, or one cleared that says it wants to know.
    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                withCompletionHandler completionHandler: @escaping () -> Void) {
        let request = response.notification.request
        let said = NoticeKit.said(request.content.userInfo)
        DispatchQueue.main.async {
            // (of someone who has signed out since: nothing of the app's runs)
            if !NoticeDesk.isFor(said["onlyFor"]) {
                print("[ui] notice: one for someone not signed in here pressed: nothing done")
                completionHandler()
                return
            }
            let kind: String
            var action = ""
            switch response.actionIdentifier {
            case UNNotificationDefaultActionIdentifier: kind = "press"
            case UNNotificationDismissActionIdentifier: kind = "dismiss"
            default:
                kind = "act"
                action = response.actionIdentifier
            }
            let typed = (response as? UNTextInputNotificationResponse)?.userText ?? ""
            // (the window iPadOS brought forward for it is the one it is told in)
            Panes.front(response.targetScene)
            NoticeDesk.tell(kind, action, typed, said, request, completionHandler)
        }
    }
}

#endif

/// `heard(kind, ticket, action, text, keys)` for all that is done of the app's notifications (NoticeHeard), the keys name
/// and value in turn, each answered with uiNoticeDone. Heard from the first call; a later one changes nothing.
func uiNoticeListen(_ heard: V) -> V {
    #if os(iOS)
    NoticeDesk.listen(heard)
    #endif
    return .vNull
}

/// The program is done with what it was told by `ticket`; with `again` the notification it was of stands again, quietly.
func uiNoticeDone(_ ticket: V, _ again: V) -> V {
    #if os(iOS)
    NoticeDesk.done(Int(dbl(ticket)), again.rtTrue)
    #endif
    return .vNull
}

/// Whether the app is on the screen, as iOS has it when it hands the app a push instead of showing it.
func uiNoticeFront() -> V {
    #if os(iOS)
    return .vBool(NoticeDesk.front)
    #else
    return .vBool(true)
    #endif
}

/// `done(state)`: 0 where the person was not asked, 1 where they refused, 2 where they allow notifications; 1 on an
/// Apple TV.
func uiNoticePermission(_ done: V) -> V {
    #if os(iOS)
    let held = RtHeld.hold(done)
    NoticeKit.centre.getNotificationSettings { settings in
        let state: Int
        switch settings.authorizationStatus {
        case .notDetermined: state = 0
        case .denied: state = 1
        default: state = 2
        }
        DispatchQueue.main.async {
            RtHeld.release(held)
            RtGuard("the notifications' permission", done, [.vInt(state)])
        }
    }
    #else
    RtGuard("the notifications' permission", done, [.vInt(1)])
    #endif
    return .vNull
}

#if os(iOS)
/// Whether the app wants no count on its icon, whatever its code or its server says (EveryUINoIconBadge in Info.plist).
private let uiNoIconBadge = Bundle.main.object(forInfoDictionaryKey: "EveryUINoIconBadge") as? Bool ?? false
#endif

/// The system's prompt, which it shows once: `done(granted)`.
func uiNoticeAsk(_ done: V) -> V {
    #if os(iOS)
    let held = RtHeld.hold(done)
    let wanted: UNAuthorizationOptions = uiNoIconBadge ? [.alert, .sound] : [.alert, .sound, .badge]
    NoticeKit.centre.requestAuthorization(options: wanted) { granted, error in
        DispatchQueue.main.async {
            if let e = error { print("[ui] notice: not asked: " + e.localizedDescription) }
            RtHeld.release(held)
            RtGuard("the notifications' permission", done, [.vBool(granted)])
        }
    }
    #else
    RtGuard("the notifications' permission", done, [.vBool(false)])
    #endif
    return .vNull
}

/// A notification shown now, as `look` says, keeping `kept`, each name and value in turn (everyui.push.AppleNotice);
/// `done()` once the system has it, or it is not to be shown.
func uiNoticeShow(_ look: V, _ kept: V, _ done: V) -> V {
    #if os(iOS)
    var shown = NoticeDesk.pairs(look)
    let keys = NoticeDesk.pairs(kept)
    // a picture on a server held to a key (Network.origins) is not fetched over a line that knows nothing of the key
    if let p = shown["picture"], let url = URL(string: p), url.scheme?.lowercased().hasPrefix("http") == true {
        if case .free = Pins.at(p, url) {} else { shown["picture"] = "" }
    }
    let asked = shown
    let held = RtHeld.hold(done)
    NoticeDesk.queue.async {
        NoticeDesk.post(asked, keys)
        DispatchQueue.main.async {
            RtHeld.release(held)
            RtGuard("a notification shown", done, [])
        }
    }
    #else
    RtGuard("a notification shown", done, [])
    #endif
    return .vNull
}

/// Those shown with `tag` taken away, a push's and the app's own.
func uiNoticeClose(_ tag: V) -> V {
    #if os(iOS)
    let t = rtS(tag)
    NoticeDesk.queue.async { NoticeKit.close(t) }
    #endif
    return .vNull
}

/// Every notification of the app's taken away, then `done()`.
func uiNoticeCloseAll(_ done: V) -> V {
    #if os(iOS)
    let held = RtHeld.hold(done)
    NoticeDesk.queue.async {
        NoticeKit.centre.removeAllDeliveredNotifications()
        // (asked what stands after, the system has the removal)
        _ = NoticeKit.delivered()
        DispatchQueue.main.async {
            RtHeld.release(held)
            RtGuard("the notifications closed", done, [])
        }
    }
    #else
    RtGuard("the notifications closed", done, [])
    #endif
    return .vNull
}

/// The count on the app's icon, 0 for none: nothing where the app wants none, or where it is that already (iOS may clear
/// the app's notifications as a count goes to 0).
func uiNoticeBadge(_ count: V) -> V {
    #if os(iOS)
    let n = max(0, Int(dbl(count)))
    if uiNoIconBadge || UIApplication.shared.applicationIconBadgeNumber == n { return .vNull }
    if #available(iOS 16.0, *) {
        NoticeKit.centre.setBadgeCount(n) { error in
            if let e = error { print("[ui] badge: " + e.localizedDescription) }
        }
    } else { UIApplication.shared.applicationIconBadgeNumber = n }
    #endif
    return .vNull
}

/// `text`, a copy button's, on the pasteboard once the app is active, which its button brings it to be: kept on this
/// device, and never offered to the person's others.
func uiNoticeCopy(_ text: V) -> V {
    #if os(iOS)
    let t = rtS(text)
    let copy = { UIPasteboard.general.setItems([["public.utf8-plain-text": t]], options: [.localOnly: true]) }
    if UIApplication.shared.applicationState == .active { copy() }
    else {
        var observer: NSObjectProtocol? = nil
        observer = NotificationCenter.default.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil,
                                                          queue: .main) { _ in
            if let o = observer {
                NotificationCenter.default.removeObserver(o)
                observer = nil
                copy()
            }
        }
    }
    #endif
    return .vNull
}

/// The app's notifications in Settings (the app's own page before iOS 16): `done(opened)`.
func uiNoticeSettings(_ done: V) -> V {
    #if os(iOS)
    let address: String
    if #available(iOS 16.0, *) { address = UIApplication.openNotificationSettingsURLString }
    else { address = UIApplication.openSettingsURLString }
    return uiOpenUrl(.vStr(address), done)
    #else
    RtGuard("the notifications' settings", done, [.vBool(false)])
    return .vNull
    #endif
}

/// The mark of who is signed in ("" for nobody), which the program keeps in the app's settings, kept in the app group too
/// where Info.plist names one (EveryUIAppGroup), for the extension to compare a push with. Whether it was written.
func uiNoticeMark(_ mark: V) -> V {
    #if os(iOS)
    guard let group = Bundle.main.object(forInfoDictionaryKey: "EveryUIAppGroup") as? String, !group.isEmpty else {
        return .vBool(true)
    }
    guard let shared = UserDefaults(suiteName: group) else { return .vBool(false) }
    let m = rtS(mark)
    if m.isEmpty { shared.removeObject(forKey: NoticeKit.markKey) } else { shared.set(m, forKey: NoticeKit.markKey) }
    return .vBool(shared.synchronize())
    #else
    return .vBool(true)
    #endif
}
// @end needs

// @needs uiPush
#if os(iOS)

/// The device's token from Apple's push service.
enum ApnsTokens {
    private static var heard: V = .vNull

    static func register(_ f: V) {
        if !rtIsFn(heard) {
            _ = RtHeld.hold(f)   // for good: Apple may give another token at any registration
            heard = f
        }
        UIApplication.shared.registerForRemoteNotifications()
    }

    static func came(_ token: Data) {
        let hex = token.map { String(format: "%02x", $0) }.joined()
        RtGuard("a push token", heard, [.vStr(hex), .vStr(service), .vStr("")])
    }

    static func failed(_ error: Error) {
        RtGuard("a push token", heard, [.vStr(""), .vStr(service), .vStr(error.localizedDescription)])
    }

    /// Which of Apple's two services the token is for: "apns-sandbox" (api.sandbox.push.apple.com) for a build signed for
    /// development, which its provisioning profile says, and in a simulator; else "apns" (api.push.apple.com), an app from
    /// the App Store or TestFlight, which carries no profile, among them.
    static let service: String = {
        #if targetEnvironment(simulator)
        return "apns-sandbox"
        #else
        guard let file = Bundle.main.url(forResource: "embedded", withExtension: "mobileprovision"),
              let bytes = try? Data(contentsOf: file) else { return "apns" }
        // (a signed envelope whose content is a plist, in the clear)
        let text = String(decoding: bytes, as: UTF8.self)
        guard let key = text.range(of: "<key>aps-environment</key>"),
              let end = text.range(of: "</string>", range: key.upperBound..<text.endIndex) else { return "apns" }
        return text[key.upperBound..<end.lowerBound].contains("development") ? "apns-sandbox" : "apns"
        #endif
    }()
}

#endif

/// A token asked of Apple's push service: `heard(token, service, why)`, with `why` where there is none, now and at each
/// registration after.
func uiPushRegister(_ heard: V) -> V {
    #if os(iOS)
    ApnsTokens.register(heard)
    #endif
    return .vNull
}

/// No more pushes to this device, until it is registered again.
func uiPushForget() -> V {
    #if os(iOS)
    UIApplication.shared.unregisterForRemoteNotifications()
    #endif
    return .vNull
}
// @end needs
