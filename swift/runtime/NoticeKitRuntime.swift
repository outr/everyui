// @needs uiNotice uiPush
import Foundation
import ImageIO
import UserNotifications

// What a notification on an iPhone or an iPad is made of (everyui.push): its buttons as a category, its picture as an
// attachment, and what shows already under its tag. Nothing of the program is known here and nothing of UIKit, so the
// app (NoticeRuntime.swift) and its notification service extension (swift/extension), a program of its own, are both
// built with this file. Each call that waits on the system does so where it stands, so none is made on the main queue.
// An Apple TV shows no notification to read or press, so none of this is there.

#if os(iOS)

/// A button as a push names it in its "actions" (everyui.push.PushButton), and what iOS is told of it.
struct NoticeButton {
    let id: String
    let label: String
    /// The app is brought to the front: a plain button, and a copy button, since an app in the background is not sure
    /// of the pasteboard.
    let opens: Bool
    let input: Bool
    let hint: String
    let unlock: Bool

    init?(_ said: [String: Any]) {
        let text = { (k: String) -> String in NoticeKit.text(said[k]) ?? "" }
        let id = text("id")
        if id.isEmpty { return nil }
        self.id = id
        label = text("label").isEmpty ? id : text("label")
        let copies = !text("copy").isEmpty
        input = !copies && text("input") == "true"
        opens = copies || (!input && text("background") != "true")
        hint = text("hint")
        unlock = text("requiresUnlock") == "true"
    }

    var action: UNNotificationAction {
        var options: UNNotificationActionOptions = []
        if opens { options.insert(.foreground) }
        // (asked for before it runs, or before the field opens; one that opens the app has the lock screen ask anyway)
        if unlock { options.insert(.authenticationRequired) }
        if input {
            return UNTextInputNotificationAction(identifier: id, title: label, options: options,
                                                 textInputButtonTitle: label,
                                                 textInputPlaceholder: hint.isEmpty ? label : hint)
        }
        return UNNotificationAction(identifier: id, title: label, options: options)
    }

    /// What tells it from another, for the name of the category it is in.
    var said: String {
        [id, label, opens ? "o" : "", input ? "i" : "", hint, unlock ? "u" : ""].joined(separator: "\u{1}")
    }
}

/// An answer the system gives on a queue of its own, waited for.
private final class NoticeAnswer<T> {
    var value: T
    init(_ value: T) { self.value = value }
}

enum NoticeKit {
    /// The most buttons a notification shows (PushButton.most): iOS shows two under a short one, all once it is held.
    static let mostButtons = 3
    /// The most a picture may be (NoticeImage.most).
    static let mostBytes = 8 * 1024 * 1024
    /// The app's setting of who is signed in (Push.onlyFor), under this name in the app group it shares with the extension.
    static let markKey = "everyui.push.onlyFor"
    private static let named = "everyui:"

    static var centre: UNUserNotificationCenter { UNUserNotificationCenter.current() }

    /// What `ask` answers, waited for, or `otherwise` where the system says nothing for five seconds.
    static func asked<T>(_ otherwise: T, _ ask: (@escaping (T) -> Void) -> Void) -> T {
        let came = DispatchSemaphore(value: 0)
        let answer = NoticeAnswer(otherwise)
        ask { v in
            answer.value = v
            came.signal()
        }
        return came.wait(timeout: .now() + 5) == .success ? answer.value : otherwise
    }

    // MARK: what a push says

    /// A payload's value as text, as every value of a push is on the other platforms: a string itself, true and false,
    /// a number, and an array or an object as its JSON. nil for a null.
    static func text(_ value: Any?) -> String? {
        if let s = value as? String { return s }
        if let n = value as? NSNumber {
            return CFGetTypeID(n) == CFBooleanGetTypeID() ? (n.boolValue ? "true" : "false") : n.stringValue
        }
        if let v = value, JSONSerialization.isValidJSONObject(v), let data = try? JSONSerialization.data(withJSONObject: v) {
            return String(decoding: data, as: UTF8.self)
        }
        return nil
    }

    /// A payload's keys and values, all text, and what its `aps` says by names of their own: "aps.alert" ("true" where
    /// the system shows it), "aps.title", "aps.body" and "aps.thread" (everyui.push.AppleNotice reads them).
    static func said(_ info: [AnyHashable: Any]) -> [String: String] {
        var all: [String: String] = [:]
        for (key, value) in info {
            if let k = key as? String, k != "aps", let t = text(value) { all[k] = t }
        }
        guard let aps = info["aps"] as? [String: Any] else { return all }
        if let words = aps["alert"] as? String {
            all["aps.alert"] = "true"
            all["aps.body"] = words
        } else if let alert = aps["alert"] as? [String: Any] {
            all["aps.alert"] = "true"
            all["aps.title"] = text(alert["title"]) ?? ""
            all["aps.body"] = text(alert["body"]) ?? ""
        }
        if let thread = text(aps["thread-id"]) { all["aps.thread"] = thread }
        return all
    }

    // MARK: its buttons

    static func buttons(_ json: String) -> [NoticeButton] {
        guard !json.isEmpty, let all = (try? JSONSerialization.jsonObject(with: Data(json.utf8))) as? [[String: Any]] else {
            return []
        }
        return Array(all.compactMap { NoticeButton($0) }.prefix(mostButtons))
    }

    /// The category of `buttons`, registered where it is not: iOS shows a notification's buttons only by the name of a
    /// category it was told of before, so each set of buttons is one, named by what is in it. `hidden` is said in place
    /// of the notification's words where the person hides them on a locked screen ("" for the system's own), and
    /// `dismissal` has its being cleared told. "" where it needs none.
    static func category(_ buttons: [NoticeButton], hidden: String, dismissal: Bool) -> String {
        if buttons.isEmpty && hidden.isEmpty && !dismissal { return "" }
        let name = named + (buttons.map(\.said) + [hidden, dismissal ? "d" : ""]).joined(separator: "\u{2}")
        let had: Set<UNNotificationCategory> = asked([]) { done in centre.getNotificationCategories(completionHandler: done) }
        if had.contains(where: { $0.identifier == name }) { return name }
        let options: UNNotificationCategoryOptions = dismissal ? [.customDismissAction] : []
        let actions = buttons.map(\.action)
        let made = hidden.isEmpty
            ? UNNotificationCategory(identifier: name, actions: actions, intentIdentifiers: [], options: options)
            : UNNotificationCategory(identifier: name, actions: actions, intentIdentifiers: [],
                                     hiddenPreviewsBodyPlaceholder: hidden, options: options)
        // those of notifications long gone let go, once there are many: a label that names what it is for ("Copy 430151")
        // makes a category each time
        var kept = had
        if kept.count > 60 {
            let used = Set(delivered().map { $0.request.content.categoryIdentifier })
            kept = kept.filter { !$0.identifier.hasPrefix(named) || used.contains($0.identifier) }
        }
        kept.insert(made)
        centre.setNotificationCategories(kept)
        // (the system takes them in its own time: asked for again, they are there before the notification that names one)
        let _: Set<UNNotificationCategory> = asked([]) { done in centre.getNotificationCategories(completionHandler: done) }
        return name
    }

    // MARK: what shows already

    static func delivered() -> [UNNotification] {
        asked([]) { done in centre.getDeliveredNotifications(completionHandler: done) }
    }

    /// Those shown with `tag`: named by it (the app's own, and a push whose apns-collapse-id it is), or saying so among
    /// their keys (one the system shows itself).
    static func standing(_ tag: String) -> [UNNotification] {
        if tag.isEmpty { return [] }
        return delivered().filter {
            $0.request.identifier == tag || text($0.request.content.userInfo["tag"]) == tag
        }
    }

    static func remove(_ shown: [UNNotification]) {
        if !shown.isEmpty { centre.removeDeliveredNotifications(withIdentifiers: shown.map { $0.request.identifier }) }
    }

    /// Those shown with `tag` taken away, and those of the conversation it names. Asked what stands once more after, so
    /// that the system has the removal before a process woken for it alone is let sleep.
    static func close(_ tag: String) {
        if tag.isEmpty { return }
        let all = delivered().filter {
            let info = $0.request.content.userInfo
            return $0.request.identifier == tag || text(info["tag"]) == tag || text(info["noticeConversation"]) == tag
        }
        if all.isEmpty { return }
        remove(all)
        _ = delivered()
    }

    // MARK: its picture

    /// The picture at `address` (http or https, or a `data:` URL that holds it whole) as an attachment, fetched within
    /// `seconds`; nil where it does not come in time, is too large, or is no picture iOS shows in a notification.
    static func picture(_ address: String, within seconds: Double) -> UNNotificationAttachment? {
        let lower = address.prefix(8).lowercased()
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("everyui-notices", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let raw = dir.appendingPathComponent(UUID().uuidString)
        // (what is attached is moved out of here by the system; what is not is deleted)
        defer { try? FileManager.default.removeItem(at: raw) }
        if lower.hasPrefix("data:") {
            guard let comma = address.firstIndex(of: ","), address[..<comma].lowercased().hasSuffix(";base64"),
                  let bytes = Data(base64Encoded: String(address[address.index(after: comma)...])),
                  (try? bytes.write(to: raw)) != nil else { return nil }
        } else if lower.hasPrefix("http://") || lower.hasPrefix("https://"), let url = URL(string: address) {
            if !fetched(url, raw, seconds) { return nil }
        } else { return nil }
        guard let file = typed(raw) else { return nil }
        if let made = try? UNNotificationAttachment(identifier: "", url: file, options: nil) { return made }
        try? FileManager.default.removeItem(at: file)
        return nil
    }

    /// `url` downloaded to `file`, never held in memory, which an extension has little of: with no cookies and no sign-in.
    private static func fetched(_ url: URL, _ file: URL, _ seconds: Double) -> Bool {
        let how = URLSessionConfiguration.ephemeral
        how.timeoutIntervalForRequest = seconds
        how.timeoutIntervalForResource = seconds
        how.httpShouldSetCookies = false
        let session = URLSession(configuration: how)
        defer { session.invalidateAndCancel() }
        let came = DispatchSemaphore(value: 0)
        let good = NoticeAnswer(false)
        session.downloadTask(with: url) { at, response, _ in
            if let at = at, let r = response as? HTTPURLResponse, r.statusCode >= 200, r.statusCode < 300 {
                let size = (try? FileManager.default.attributesOfItem(atPath: at.path)[.size] as? NSNumber)?.intValue ?? 0
                if size > 0 && size <= mostBytes {
                    good.value = (try? FileManager.default.moveItem(at: at, to: file)) != nil
                }
            }
            came.signal()
        }.resume()
        return came.wait(timeout: .now() + seconds + 0.5) == .success && good.value
    }

    /// `raw` moved to a file whose name says its type, read from its first bytes, as iOS wants: a JPEG, a PNG or a GIF;
    /// a WebP, which it takes in no notification, written again as a JPEG.
    private static func typed(_ raw: URL) -> URL? {
        guard let handle = try? FileHandle(forReadingFrom: raw) else { return nil }
        let first = [UInt8](handle.readData(ofLength: 12))
        try? handle.close()
        let starts = { (bytes: [UInt8], at: Int) -> Bool in
            first.count >= at + bytes.count && Array(first[at..<(at + bytes.count)]) == bytes
        }
        let ending: String
        if starts([0xff, 0xd8, 0xff], 0) { ending = "jpg" }
        else if starts([0x89, 0x50, 0x4e, 0x47], 0) { ending = "png" }
        else if starts([0x47, 0x49, 0x46, 0x38], 0) { ending = "gif" }
        else if starts([0x52, 0x49, 0x46, 0x46], 0) && starts([0x57, 0x45, 0x42, 0x50], 8) { return jpeg(raw) }
        else { return nil }
        let file = raw.appendingPathExtension(ending)
        return (try? FileManager.default.moveItem(at: raw, to: file)) != nil ? file : nil
    }

    private static func jpeg(_ raw: URL) -> URL? {
        let file = raw.appendingPathExtension("jpg")
        let sized: [CFString: Any] = [kCGImageSourceCreateThumbnailFromImageAlways: true,
                                      kCGImageSourceCreateThumbnailWithTransform: true,
                                      kCGImageSourceThumbnailMaxPixelSize: 1024]
        guard let source = CGImageSourceCreateWithURL(raw as CFURL, nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, sized as CFDictionary),
              let to = CGImageDestinationCreateWithURL(file as CFURL, "public.jpeg" as CFString, 1, nil) else { return nil }
        CGImageDestinationAddImage(to, image, nil)
        return CGImageDestinationFinalize(to) ? file : nil
    }
}

#endif
// @end needs
