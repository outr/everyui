import Foundation
import UserNotifications

// The notification service extension of an app on an iPhone or an iPad (everyui.push; CONSUMING.md, "The notification
// service extension"): a program of its own in the app's bundle (PlugIns/Notices.appex), built from this file,
// NoticeOpener.swift and NoticeKitRuntime.swift alone. iOS runs it for each push that says "mutable-content", app open or
// closed, before the push is shown, for 30 seconds at most and in little memory, and shows what it hands back. It has
// none of the app's code and no word with the app but the app group they share.
//
// It makes of a push's own keys what iOS will not by itself: its buttons, its picture, the sender and the conversation,
// the one with its tag taken away for it, and its words where the alert's are a stand-in. It cannot keep a push from
// being shown: one for somebody not signed in here is shown as the words of its alert alone.

@objc(NoticeService)
final class NoticeService: UNNotificationServiceExtension {
    private let lock = NSLock()
    private var hand: ((UNNotificationContent) -> Void)? = nil
    /// What is shown if the time runs out: the push as it came, then with its words, its buttons and at last its picture.
    private var best = UNNotificationContent()

    override func didReceive(_ request: UNNotificationRequest,
                             withContentHandler contentHandler: @escaping (UNNotificationContent) -> Void) {
        lock.lock()
        hand = contentHandler
        best = request.content
        lock.unlock()
        DispatchQueue.global(qos: .userInitiated).async {
            let keys = NoticeKit.said(request.content.userInfo)
            if !self.wanted(keys["onlyFor"]) {
                self.finish(self.covered(request.content))
                return
            }
            // (a close may ride on the next push that is shown, which always comes, as a silent one may not)
            NoticeKit.close(keys["close"] ?? "")
            NoticeOpener.open(keys) { opened in
                DispatchQueue.global(qos: .userInitiated).async { self.show(request, keys, opened) }
            }
        }
    }

    /// iOS is about to go on without it: what there is so far.
    override func serviceExtensionTimeWillExpire() { finish(nil) }

    /// Handed over once, whoever comes first: `content`, or the best so far.
    private func finish(_ content: UNNotificationContent?) {
        lock.lock()
        let to = hand
        hand = nil
        let shown = content ?? best
        lock.unlock()
        to?(shown)
    }

    private func better(_ content: UNMutableNotificationContent) {
        guard let copy = content.copy() as? UNNotificationContent else { return }
        lock.lock()
        best = copy
        lock.unlock()
    }

    // MARK: whom it is for

    /// Whether a push that names `mark` is for who is signed in here (PushMessage.isFor), by the mark the app keeps in the
    /// app group: with no group there is none to compare, so one that names a mark is nobody's.
    private func wanted(_ mark: String?) -> Bool {
        guard let m = mark, !m.isEmpty else { return true }
        guard let group = Bundle.main.object(forInfoDictionaryKey: "EveryUIAppGroup") as? String, !group.isEmpty else {
            return false
        }
        return UserDefaults(suiteName: group)?.string(forKey: NoticeKit.markKey) == m
    }

    /// The alert's own words, with no sound, no button and none of its keys, so a press on it only opens the app.
    private func covered(_ content: UNNotificationContent) -> UNNotificationContent {
        guard let shown = content.mutableCopy() as? UNMutableNotificationContent else { return content }
        shown.sound = nil
        shown.interruptionLevel = .passive
        shown.categoryIdentifier = ""
        shown.userInfo = [:]
        return shown
    }

    // MARK: what is shown

    private func show(_ request: UNNotificationRequest, _ sent: [String: String], _ opened: [String: String]?) {
        guard let content = request.content.mutableCopy() as? UNMutableNotificationContent else {
            finish(nil)
            return
        }
        // what the app's opener made of a sealed push over what it was sent with, kept on it for a press or a button
        var keys = sent
        if let o = opened {
            for (k, v) in o {
                keys[k] = v
                content.userInfo[k] = v
            }
        }
        // (a data push's own words are its stand-in, which the alert is already, unless it was opened)
        let worded = opened != nil || keys["dataOnly"] != "true"
        if worded { words(content, keys) }
        let thread = [keys["group"], keys["noticeConversation"]].compactMap { $0 }.first { !$0.isEmpty }
        if content.threadIdentifier.isEmpty, let t = thread { content.threadIdentifier = t }

        let tag = keys["tag"] ?? ""
        let standing = NoticeKit.standing(tag)
        let importance = keys["channelImportance"]?.lowercased() ?? ""
        let conversation = !(keys["noticeConversation"] ?? "").isEmpty
        if keys["silent"] == "true" || importance == "min" || importance == "low" ||
            (!standing.isEmpty && !conversation && keys["renotify"] != "true") {
            content.sound = nil
            content.interruptionLevel = .passive
        } else if importance == "high" || importance == "urgent" { content.interruptionLevel = .timeSensitive }

        let buttons = NoticeKit.buttons(keys["actions"] ?? "")
        let category = NoticeKit.category(buttons, hidden: hidden(keys), dismissal: false)
        // (one the server names is a category the app declared itself)
        if !category.isEmpty { content.categoryIdentifier = category }
        better(content)

        let pictures = ["noticeImage", "noticePicture", "noticeSenderPicture", "noticeConversationPicture"]
        if let address = pictures.compactMap({ keys[$0] }).first(where: { !$0.isEmpty }),
           let picture = NoticeKit.picture(address, within: 10) { content.attachments = [picture] }
        // the one with its tag goes as this one comes, where the server gave them no name (apns-collapse-id) in common
        NoticeKit.remove(standing.filter { $0.request.identifier != request.identifier })
        finish(content)
    }

    /// The push's own title and body in place of the alert's, where it has them: a conversation's message is its sender's,
    /// with the conversation's name under it, as the app shows one (everyui.push.AppleNotice).
    private func words(_ content: UNMutableNotificationContent, _ keys: [String: String]) {
        let marked = keys["format"] == "markdown"
        let said = { (k: String) -> String in marked ? self.plain(keys[k] ?? "") : keys[k] ?? "" }
        if !said("title").isEmpty { content.title = said("title") }
        if !said("body").isEmpty { content.body = said("body") }
        if (keys["noticeConversation"] ?? "").isEmpty { return }
        let named = keys["noticeConversationTitle"] ?? ""
        if let from = keys["noticeSenderName"], !from.isEmpty { content.title = from }
        if !named.isEmpty {
            if content.title.isEmpty { content.title = named } else if content.title != named { content.subtitle = named }
        }
    }

    /// Markdown's words without its marks, the lines as they were: Foundation reads the marks inside a line, and a list's
    /// or a heading's are left as written. A server that wants the rest gone sends plain words (PushText.plain).
    private func plain(_ text: String) -> String {
        let how = AttributedString.MarkdownParsingOptions(interpretedSyntax: .inlineOnlyPreservingWhitespace)
        guard let read = try? AttributedString(markdown: text, options: how) else { return text }
        return String(read.characters)
    }

    /// What a locked screen says in place of the words, where the person hides them: a private push's public words. One
    /// that has none is left to iOS, which says "Notification".
    private func hidden(_ keys: [String: String]) -> String {
        if keys["visibility"]?.lowercased() != "private" { return "" }
        return [keys["publicTitle"], keys["publicBody"]].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: ": ")
    }
}
