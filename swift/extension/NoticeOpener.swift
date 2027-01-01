import Foundation

/// What an app that seals its pushes puts in their place: its own file of this name, given to
/// `AppleApp.noticeExtension`, is built into the notification service extension instead of this one. A sealed push's
/// `keys` come as its server sent them, every value text, and `done` is told the keys to show it by, as a server would
/// have sent them ("title", "body", "actions", "noticeSenderName" and the rest), or nil where it could not be opened: its
/// alert's own words then stand. On any queue, once, within some twenty seconds.
///
/// None of the app's Scala runs here, and what it opens with must be within reach of both: a key in a Keychain access
/// group, a file or a setting in the app group. This one opens nothing.
enum NoticeOpener {
    static func open(_ keys: [String: String], _ done: @escaping ([String: String]?) -> Void) { done(nil) }
}
