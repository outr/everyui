// everyui on an iPhone and an iPad: pages and files (UniversalRuntime.swift's WebPage and FilePick are the rest).
//
// Files.source's addresses and how a page, a picture and a player read one; what the app saves, handed to the system's
// sheet, where the person chooses its place. Nothing here writes outside the app's own directories: a file leaves it
// only by that sheet. No address is logged past its scheme and host, as the rest may hold a secret.
//
// Everything but reading and writing runs on the main queue, where alone the program's values are made.

import Foundation
import UIKit
import UniformTypeIdentifiers
#if os(iOS)
import WebKit
#endif

// MARK: - bytes the app shows by an address (everyui.file.Files.source)

/// One source: its bytes in a file of the app's own, which a picture and a player read by its address, and its type. A
/// page reads it at `page` instead, an address whose host is its own, so WebKit gives each source an origin no other
/// source has and no other page can guess.
final class PageSource {
    let file: URL
    let mime: String
    let token = UUID().uuidString.lowercased()
    init(_ file: URL, _ mime: String) {
        self.file = file
        self.mime = mime
    }
    var host: String { "source-" + token }
}

enum PageSources {
    /// Those held, by the address the app has, until each is released; what a run leaves goes as the app next starts
    /// (PickedFiles.clear).
    static var held: [String: PageSource] = [:]

    /// The source `address` is, whatever fragment or query the app put after it.
    static func at(_ address: String) -> PageSource? {
        if held.isEmpty || !address.hasPrefix("file:") { return nil }
        return held[address] ?? held[String(address.prefix { $0 != "?" && $0 != "#" })]
    }
}

/// `bytes` in a file of the app's own named with `ext`: its address, or "" where it could not be written.
func uiFileSource(_ bytes: V, _ mime: V, _ ext: V) -> V {
    let dir = PickedFiles.run.appendingPathComponent("sources")
    let to = dir.appendingPathComponent(UUID().uuidString + "." + rtS(ext))
    do {
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        try Data(rtBytes(bytes)).write(to: to, options: .atomic)
    } catch {
        print("[ui] files: a source could not be written: " + error.localizedDescription)
        return .vStr("")
    }
    let address = to.absoluteString
    PageSources.held[address] = PageSource(to, rtS(mime))
    return .vStr(address)
}

/// A source let go: its file, and the picture drawn from it. Nothing for any other address.
func uiFileUnsource(_ address: V) -> V {
    let at = rtS(address)
    guard let source = PageSources.held.removeValue(forKey: at) else { return .vNull }
    Pictures.decoded.removeObject(forKey: at as NSString)
    Pictures.fetched.removeObject(forKey: at as NSString)
    try? FileManager.default.removeItem(at: source.file)
    return .vNull
}

#if os(iOS)
/// A file answered to a page of the app's own scheme: whole, or the part a `Range` header asks for, which a sound or a
/// video is played by. Read a piece at a time off the main queue, each given to WebKit before the next is read, so a
/// large one is never held whole.
final class PageAnswer {
    /// Those under way, by their task: WebKit ends the app where one it has stopped is answered.
    private static var live: [ObjectIdentifier: PageAnswer] = [:]
    private static let reading = DispatchQueue(label: "everyui.pages", qos: .userInitiated)
    private static let piece = 256 * 1024

    private let task: WKURLSchemeTask
    private var left = 0

    private init(_ task: WKURLSchemeTask) { self.task = task }

    /// WebKit wants no more of `task`.
    static func stop(_ task: WKURLSchemeTask) { live.removeValue(forKey: ObjectIdentifier(task)) }

    private var wanted: Bool { PageAnswer.live[ObjectIdentifier(task)] === self }

    /// A text type said to be UTF-8, as a page of the app's is.
    static func typed(_ mime: String) -> String {
        let bare = mime.lowercased()
        let text = bare.hasPrefix("text/") || bare.hasSuffix("+xml") || bare.hasSuffix("/json")
        return text && !bare.contains("charset") ? mime + "; charset=utf-8" : mime
    }

    /// `data` answered whole.
    static func whole(_ task: WKURLSchemeTask, _ status: Int, _ mime: String, _ data: Data) {
        guard let url = task.request.url,
              let response = HTTPURLResponse(url: url, statusCode: status, httpVersion: "HTTP/1.1", headerFields: [
                  "Content-Type": typed(mime), "Content-Length": String(data.count), "Cache-Control": "no-store"])
        else { return }
        task.didReceive(response)
        if !data.isEmpty { task.didReceive(data) }
        task.didFinish()
    }

    /// The first and the last byte a `Range` header asks for of `size`; nil where it asks for none, or in a way not
    /// read here, which is then all of it. The first past the last is a range that is not there.
    static func range(_ header: String?, _ size: Int) -> (Int, Int)? {
        guard let said = header?.trimmingCharacters(in: .whitespaces).lowercased(), said.hasPrefix("bytes="),
              !said.contains(",") else { return nil }
        let ends = said.dropFirst("bytes=".count).split(separator: "-", maxSplits: 1, omittingEmptySubsequences: false)
        if ends.count != 2 { return nil }
        if ends[0].isEmpty {
            guard let last = Int(ends[1]) else { return nil }
            return last <= 0 ? (size, size - 1) : (max(0, size - last), size - 1)
        }
        guard let from = Int(ends[0]), from >= 0 else { return nil }
        if ends[1].isEmpty { return (from, size - 1) }
        guard let to = Int(ends[1]) else { return nil }
        return (from, min(to, size - 1))
    }

    /// The file at `file`, of type `mime`.
    static func file(_ task: WKURLSchemeTask, _ file: URL, _ mime: String) {
        guard let url = task.request.url, let handle = try? FileHandle(forReadingFrom: file),
              let size = try? handle.seekToEnd() else {
            whole(task, 404, "text/plain", Data())
            return
        }
        let all = Int(size)
        var headers = ["Content-Type": typed(mime), "Accept-Ranges": "bytes", "Cache-Control": "no-store"]
        var status = 200
        var from = 0
        var count = all
        if let (first, last) = range(task.request.value(forHTTPHeaderField: "Range"), all) {
            if first > last {
                headers["Content-Range"] = "bytes */" + String(all)
                try? handle.close()
                if let none = HTTPURLResponse(url: url, statusCode: 416, httpVersion: "HTTP/1.1", headerFields: headers) {
                    task.didReceive(none)
                    task.didFinish()
                }
                return
            }
            status = 206
            from = first
            count = last - first + 1
            headers["Content-Range"] = "bytes " + String(first) + "-" + String(last) + "/" + String(all)
        }
        headers["Content-Length"] = String(count)
        guard let response = HTTPURLResponse(url: url, statusCode: status, httpVersion: "HTTP/1.1", headerFields: headers)
        else { return }
        let answer = PageAnswer(task)
        live[ObjectIdentifier(task)] = answer
        answer.left = count
        task.didReceive(response)
        reading.async {
            try? handle.seek(toOffset: UInt64(from))
            DispatchQueue.main.async { answer.next(handle) }
        }
    }

    private func next(_ handle: FileHandle) {
        // (its file is closed as the handle goes)
        if !wanted { return }
        if left <= 0 {
            PageAnswer.stop(task)
            task.didFinish()
            return
        }
        let want = min(left, PageAnswer.piece)
        PageAnswer.reading.async {
            let data = (try? handle.read(upToCount: want)) ?? nil
            DispatchQueue.main.async {
                if !self.wanted { return }
                guard let data = data, !data.isEmpty else {
                    PageAnswer.stop(self.task)
                    self.task.didFailWithError(NSError(domain: NSURLErrorDomain, code: NSURLErrorCannotOpenFile))
                    return
                }
                self.left -= data.count
                self.task.didReceive(data)
                self.next(handle)
            }
        }
    }
}
#endif

// MARK: - files the app saves (everyui.file.Files.save and its kin): made in the app's own directory, a piece at a time,
// then handed to the system's sheet, where the person chooses where each goes

enum OutFiles {
    /// Those being written, by their address, and the one queue their bytes go through, in the order they are given.
    static var open: [String: FileHandle] = [:]
    static let writing = DispatchQueue(label: "everyui.files", qos: .userInitiated)

    /// `name` as a file's name: no path, nothing that hides it, never empty.
    static func named(_ name: String) -> String {
        var n = (name.replacingOccurrences(of: "\\", with: "/") as NSString).lastPathComponent
        n = String(n.map { c in c == ":" || c == "/" || c.unicodeScalars.contains { $0.value < 32 } ? "_" : c })
        n = String(n.drop { $0 == "." || $0 == " " })
        if n.utf8.count > 200 {
            let end = String((n as NSString).pathExtension.prefix(16))
            n = String(n.prefix(60)) + (end.isEmpty ? "" : "." + end)
        }
        return n.isEmpty ? "file" : n
    }

    /// An empty file to write, named `name`, in a directory of its own; nil where there is no room for one.
    static func make(_ name: String) -> URL? {
        let dir = PickedFiles.run.appendingPathComponent(UUID().uuidString)
        let file = dir.appendingPathComponent(named(name))
        do {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            try Data().write(to: file)
            return file
        } catch {
            print("[ui] files: no file could be made to save: " + error.localizedDescription)
            return nil
        }
    }

    /// The file at `address` and its directory gone, once what is being written to it is.
    static func drop(_ file: URL) {
        let handle = open.removeValue(forKey: file.absoluteString)
        writing.async {
            try? handle?.close()
            try? FileManager.default.removeItem(at: file.deletingLastPathComponent())
        }
    }
}

/// An empty file named `name` to write what is saved in: its address, or "" where none could be made.
func uiFileMake(_ name: V) -> V {
    guard let file = OutFiles.make(rtS(name)), let handle = try? FileHandle(forWritingTo: file) else { return .vStr("") }
    OutFiles.open[file.absoluteString] = handle
    return .vStr(file.absoluteString)
}

/// `bytes` after what was written to it before, off the main queue: `done(whether they are in)`.
func uiFileAppend(_ address: V, _ bytes: V, _ done: V) -> V {
    guard let handle = OutFiles.open[rtS(address)] else {
        RtGuard("a file's piece", done, [.vBool(false)])
        return .vNull
    }
    let data = Data(rtBytes(bytes))
    let held = RtHeld.hold(done)
    OutFiles.writing.async {
        var wrote = true
        do { try handle.write(contentsOf: data) } catch {
            print("[ui] files: a piece could not be written: " + error.localizedDescription)
            wrote = false
        }
        DispatchQueue.main.async {
            RtHeld.release(held)
            RtGuard("a file's piece", done, [.vBool(wrote)])
        }
    }
    return .vNull
}

/// The file at `address` deleted, never saved.
func uiFileDiscard(_ address: V) -> V {
    if let file = URL(string: rtS(address)), file.isFileURL { OutFiles.drop(file) }
    return .vNull
}

/// What `url` holds put in the file at `address`, as it comes: `done("")`, or why it could not be had. One of a server
/// held to a key goes by that key's own connections (Pins), and what would take it off them is refused.
func uiFileFetch(_ url: V, _ address: V, _ done: V) -> V {
    guard let to = URL(string: rtS(address)) else {
        RtGuard("a file fetched", done, [.vStr("no file to write")])
        return .vNull
    }
    // (its own handle is not written by: the whole of it comes at once)
    if let handle = OutFiles.open.removeValue(forKey: to.absoluteString) { try? handle.close() }
    let held = RtHeld.hold(done)
    FileFetch.get(rtS(url), to) { why in
        RtHeld.release(held)
        RtGuard("a file fetched", done, [.vStr(why ?? "")])
    }
    return .vNull
}

/// An address read into a file, never held whole: from a server, the app's own files, or the address itself.
final class FileFetch: NSObject, URLSessionDownloadDelegate {
    private let to: URL
    private let done: (String?) -> Void
    private var why: String? = nil
    private var moved = false

    private init(_ to: URL, _ done: @escaping (String?) -> Void) {
        self.to = to
        self.done = done
    }

    /// `text`'s bytes in `to`, in place of what it has: `done` once, on the main queue, with why they could not be had.
    static func get(_ text: String, _ to: URL, _ done: @escaping (String?) -> Void) {
        func later(_ why: String?) { DispatchQueue.main.async { done(why) } }
        /// `make` run off the main queue, its failure said.
        func made(_ make: @escaping () throws -> Void) {
            OutFiles.writing.async {
                do { try make(); later(nil) } catch { later(error.localizedDescription) }
            }
        }
        if let held = Pictures.held[text] { made { try held.data.write(to: to) }; return }
        if text.hasPrefix("data:") {
            made {
                guard let f = Pictures.dataAddress(text) else { throw CocoaError(.fileReadCorruptFile) }
                try f.data.write(to: to)
            }
            return
        }
        let lower = text.lowercased()
        if !lower.hasPrefix("http://") && !lower.hasPrefix("https://") {
            // a file of the app's (a source, one picked), or one of its bundle's by its path
            guard let from = lower.hasPrefix("file:") ? URL(string: text) : URL(fileURLWithPath: bundlePath(text)) else {
                later("not an address")
                return
            }
            made {
                try? FileManager.default.removeItem(at: to)
                try FileManager.default.copyItem(at: from, to: to)
            }
            return
        }
        guard let url = URL(string: text) else { later("not an address"); return }
        switch Pins.at(text, url) {
        case .astray: later(PinRefusal.origin.words)
        case .server(let server): pinned(server, URLRequest(url: url), nil, to, done)
        case .free:
            let fetch = FileFetch(to, done)
            // (held by its session until the task is over, with nothing kept of it beside the file)
            let session = URLSession(configuration: .ephemeral, delegate: fetch, delegateQueue: .main)
            session.downloadTask(with: url).resume()
            session.finishTasksAndInvalidate()
        }
    }

    /// From a server held to a key: once more with its new headers (`fresh`) after a 401, as every call to one is.
    private static func pinned(_ server: PinnedServer, _ request: URLRequest, _ fresh: PinHeaders?, _ to: URL,
                               _ done: @escaping (String?) -> Void) {
        guard let handle = try? FileHandle(forWritingTo: to) else {
            DispatchQueue.main.async { done("the file could not be written") }
            return
        }
        let mark = server.refresh.mark
        var stream: PinnedStream? = nil
        var over = false
        var behind = 0
        // (the writing queue's alone)
        var full = false
        func ended(_ why: String?) {
            if over { return }
            over = true
            stream?.cancel()
            stream = nil
            OutFiles.writing.async {
                try? handle.close()
                let said = why ?? (full ? "the file could not be written" : nil)
                DispatchQueue.main.async { done(said) }
            }
        }
        stream = server.stream(request, fresh ?? [], fresh != nil) { told in
            switch told {
            case .answered(let http):
                if http.statusCode == 401 && fresh == nil {
                    over = true
                    stream?.cancel()
                    stream = nil
                    try? handle.close()
                    server.refresh.after(mark) { new in
                        if let new = new { pinned(server, request, new, to, done) } else { done("HTTP 401") }
                    }
                } else if http.statusCode < 200 || http.statusCode >= 300 { ended("HTTP " + String(http.statusCode)) }
            case .came(let data):
                // no more read from the server than the disk keeps up with
                behind += data.count
                if behind > 8 << 20 { stream?.hold(true) }
                OutFiles.writing.async {
                    if !full { do { try handle.write(contentsOf: data) } catch { full = true } }
                    let stuck = full
                    DispatchQueue.main.async {
                        behind -= data.count
                        if stuck { ended(nil) } else if behind < 2 << 20 { stream?.hold(false) }
                    }
                }
            case .ended: ended(nil)
            case .refused(let why): ended(why.words)
            case .failed(let why): ended(why)
            }
        }
    }

    // never on to a server held to a key by a way that does not ask for it
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        if let on = request.url, case .free = Pins.at(on.absoluteString, on) { completionHandler(request); return }
        why = PinRefusal.redirect.words
        completionHandler(nil)
        task.cancel()
    }

    // (what came is only there for as long as this is)
    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        let status = (downloadTask.response as? HTTPURLResponse)?.statusCode ?? 200
        if status < 200 || status >= 300 { why = why ?? "HTTP " + String(status); return }
        do {
            try? FileManager.default.removeItem(at: to)
            try FileManager.default.moveItem(at: location, to: to)
            moved = true
        } catch { why = error.localizedDescription }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        done(moved ? nil : why ?? error?.localizedDescription ?? "nothing came")
    }
}

/// The file at `address` handed to the system's sheet (Files: this device, iCloud, any app that keeps files), which
/// copies it where the person chooses: `done(0, its name there)`, `done(1, "")` where they closed it, or `done(2, why)`.
/// The app's own copy is deleted then, whichever it was. One at a time: another waits for the sheet to be free.
func uiFileExport(_ address: V, _ done: V) -> V {
    #if os(iOS)
    if let file = URL(string: rtS(address)), file.isFileURL {
        if let handle = OutFiles.open.removeValue(forKey: file.absoluteString) {
            OutFiles.writing.async { try? handle.close() }
        }
        let held = RtHeld.hold(done)
        FileExport.hand(file) { status, words in
            RtHeld.release(held)
            RtGuard("a file saved", done, [.vInt(status), .vStr(words)])
        }
        return .vNull
    }
    RtGuard("a file saved", done, [.vInt(2), .vStr("no file to save")])
    #else
    RtGuard("a file saved", done, [.vInt(2), .vStr("nowhere to save a file on an Apple TV")])
    #endif
    return .vNull
}

#if os(iOS)
/// One file on its way out of the app by UIDocumentPickerViewController, which asks no leave and shows the app nothing
/// but what was chosen.
final class FileExport: NSObject, UIDocumentPickerDelegate, UIAdaptivePresentationControllerDelegate {
    private static var waiting: [FileExport] = []
    /// The one whose sheet is up, which UIKit holds only weakly.
    private static var up: FileExport? = nil
    private static var asked = false

    private let file: URL
    private let done: (Int, String) -> Void
    /// The window it was asked for in, whose sheet it is: another's where that is closed by then.
    private let pane = Panes.acting

    private init(_ file: URL, _ done: @escaping (Int, String) -> Void) {
        self.file = file
        self.done = done
    }

    static func hand(_ file: URL, _ done: @escaping (Int, String) -> Void) {
        waiting.append(FileExport(file, done))
        // (on a turn of its own: the press that asked for it is handled first, and what it was writing is in)
        OutFiles.writing.async { DispatchQueue.main.async { next() } }
    }

    private static func again() {
        if asked { return }
        asked = true
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) {
            asked = false
            next()
        }
    }

    private static func next() {
        if up != nil || waiting.isEmpty { return }
        let pane = waiting[0].pane.open ? waiting[0].pane : Panes.acting
        var top = pane.window?.rootViewController
        while let shown = top?.presentedViewController { top = shown }
        // another picker or a dialog of the system's, which would take this one down with it as it goes, is waited for
        guard let over = top, !over.isBeingPresented, !over.isBeingDismissed, !(over is UIAlertController),
              !(over is UIDocumentPickerViewController), !NSStringFromClass(type(of: over)).hasPrefix("PHPicker"),
              UIApplication.shared.applicationState != .background else {
            again()
            return
        }
        let export = waiting.removeFirst()
        up = export
        pane.ends[ObjectIdentifier(export)] = { [weak export] in export?.ended(1, "") }
        let sheet = UIDocumentPickerViewController(forExporting: [export.file], asCopy: true)
        sheet.shouldShowFileExtensions = true
        sheet.delegate = export
        sheet.presentationController?.delegate = export
        pane.within { uiPressesOver() }
        over.present(sheet, animated: true)
    }

    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        if let to = urls.first { ended(0, to.lastPathComponent) } else { ended(1, "") }
    }
    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) { ended(1, "") }
    // swept down
    func presentationControllerDidDismiss(_ presentationController: UIPresentationController) { ended(1, "") }

    private func ended(_ status: Int, _ words: String) {
        guard FileExport.up === self else { return }
        FileExport.up = nil
        for p in Panes.all { p.ends.removeValue(forKey: ObjectIdentifier(self)) }
        let file = self.file
        // (a file chosen is copied by now; a moment more costs nothing and a copy still under way would be lost)
        DispatchQueue.main.asyncAfter(deadline: .now() + (status == 0 ? 5.0 : 0.0)) { OutFiles.drop(file) }
        pane.within { done(status, words) }
        FileExport.again()
    }
}
#endif

// MARK: - what is heard of a page beside its bridge (WebPage): its first paint, its frames, the keyboard, its downloads

/// The embed whose guest has the keys, by its name, "" for none: asked of the embeds, where the app has any.
enum GuestKeys {
    static var ask: () -> String = { "" }
    static func name() -> String { ask() }
}

/// Which embed a key being reported is meant for (Platform.keyEmbed).
func uiKeysGuest() -> V { .vStr(GuestKeys.name()) }

#if os(iOS)
/// What the app hears of a page here, kept with it.
final class PageHeard {
    var painted: V = .vNull
    var framed: V = .vNull
    var keyed: V = .vNull
    var downloaded: V = .vNull
    /// Whether the page had the keys as they were last looked at, and whether the app is away from the front.
    var hadKeys = false
    var away = false
    var watches: [NSObjectProtocol] = []

    var roots: [V] { [painted, framed, keyed, downloaded] }

    /// What was told `other` told here instead.
    func take(_ other: PageHeard) {
        painted = other.painted
        framed = other.framed
        keyed = other.keyed
        downloaded = other.downloaded
        other.forget()
    }
    private func forget() {
        painted = .vNull
        framed = .vNull
        keyed = .vNull
        downloaded = .vNull
    }
    func end() {
        forget()
        for w in watches { NotificationCenter.default.removeObserver(w) }
        watches = []
    }
    deinit { for w in watches { NotificationCenter.default.removeObserver(w) } }
}

/// What EveryUI's own script says of a page. It runs beside the page's in a world of its own (WKContentWorld), and its
/// handler is lent to that world alone: no script of the page's can call it, change it or see that it is there, so what
/// it says of who sent a message is WebKit's word, never the page's.
final class PageWitness: NSObject, WKScriptMessageHandler {
    static let world = WKContentWorld.world(name: "everyui")
    static let handler = "everyuiPage"
    weak var page: WebPage?
    init(_ page: WebPage) { self.page = page }

    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let page = page, !page.released, let said = message.body as? [String: Any],
              let kind = said["kind"] as? String else { return }
        if kind == "keys" {
            // (once WebKit has settled which view answers them)
            DispatchQueue.main.async { page.keysLooked() }
            return
        }
        guard message.frameInfo.isMainFrame else { return }
        if kind == "painted" {
            // (one of the document before, told late, is not of the one asked for since)
            if page.awaiting && !page.provisional && rtIsFn(page.also.painted) {
                RtGuardIn(page, "a web page's first paint", page.also.painted, [])
            }
        } else if kind == "frame", rtIsFn(page.also.framed) {
            RtGuardIn(page, "a web page's frame", page.also.framed,
                    [.vStr(said["origin"] as? String ?? ""), .vStr(said["words"] as? String ?? "")])
        }
    }

    /// The page's first words or pictures drawn, and the keys come to one of its documents or gone from it.
    static let paints = "(function () { var h = window.webkit.messageHandlers." + handler + "; try { " +
        "new PerformanceObserver(function (l, o) { o.disconnect(); h.postMessage({ kind: 'painted' }); })" +
        ".observe({ type: 'paint', buffered: true }); } catch (e) {} })();"
    static let keys = "(function () { var h = window.webkit.messageHandlers." + handler + "; " +
        "['focus', 'blur'].forEach(function (kind) { window.addEventListener(kind, function (e) { " +
        "if (e.isTrusted) h.postMessage({ kind: 'keys' }); }, true); }); })();"

    /// What the frames inside the page post to its window, each with the origin WebKit gives it: not what the page
    /// posts to itself, nor an event its script makes up. In the document a sandboxed page is framed in (`framing`), not
    /// the page's own words either, which the bridge hears.
    static func frames(_ framing: Bool) -> String {
        let own = framing ? "var f = document.querySelector('iframe'); if (f && e.source === f.contentWindow) return; " : ""
        return "(function () { var w = window, h = w.webkit.messageHandlers." + handler + "; " +
            "if (w.everyuiFrames) return; w.everyuiFrames = true; w.addEventListener('message', function (e) { " +
            "if (!e.isTrusted || !e.source || e.source === w) return; " + own +
            "var d = e.data; h.postMessage({ kind: 'frame', origin: e.origin, " +
            "words: typeof d === 'string' ? d : String(JSON.stringify(d)) }); }, true); })();"
    }
}

extension WebPage {
    /// EveryUI's script lent its handler, and the keyboard and the app's comings and goings watched: once, as it is made.
    func witness() {
        content.add(PageWitness(self), contentWorld: PageWitness.world, name: PageWitness.handler)
        for name in [UIResponder.keyboardDidShowNotification, UIResponder.keyboardDidHideNotification,
                     UIApplication.didBecomeActiveNotification, UIApplication.willResignActiveNotification] {
            also.watches.append(NotificationCenter.default.addObserver(forName: name, object: nil, queue: .main) {
                [weak self] _ in
                guard let page = self else { return }
                if name == UIApplication.willResignActiveNotification { page.also.away = true }
                if name == UIApplication.didBecomeActiveNotification { page.also.away = false }
                page.keysLooked()
            })
        }
    }

    /// Its script in the documents that load from now on.
    func witnessScripts() {
        func add(_ source: String, _ top: Bool) {
            content.addUserScript(WKUserScript(source: source, injectionTime: .atDocumentStart, forMainFrameOnly: top,
                                               in: PageWitness.world))
        }
        add(PageWitness.keys, false)
        // (a sandboxed page's own paint is in a frame the top document says nothing of: it has painted as it has loaded)
        if !sandboxed { add(PageWitness.paints, true) }
        if rtIsFn(also.framed) { add(PageWitness.frames(sandboxed), true) }
    }

    /// What its frames post told to `f`, from the document it shows now too.
    func hearFrames(_ f: V) {
        also.framed = f
        lend()
        if rtIsFn(f) && !source.isEmpty {
            evaluateJavaScript(PageWitness.frames(sandboxed), in: nil, in: PageWitness.world, completionHandler: nil)
        }
    }

    /// Whether what answers a keyboard's keys is in the page: WebKit's own view in it, touched or given them.
    var answersKeys: Bool {
        !released && window != nil && keysWithin(self)
    }

    /// Whether it has the keys, looked at again, and the app told where that changed.
    func keysLooked() {
        let answers = answersKeys
        let pane = Panes.all.first { $0.page === self } ?? Panes.of(self)
        if answers { Panes.of(self).page = self } else if pane.page === self { pane.page = nil }
        let has = answers && !also.away
        if has == also.hadKeys { return }
        also.hadKeys = has
        if rtIsFn(also.keyed) { RtGuardIn(self, "a web page's keys", also.keyed, []) }
    }

    /// Whether WebKit is to fetch `url`, which the page would have the person keep: not where its sandbox lets nothing be
    /// downloaded, and not one of a server held to a key, which is fetched by that key's own connections instead.
    func downloads(_ url: URL, _ response: URLResponse?) -> Bool {
        if !allows("allow-downloads") {
            print("[web] a download refused: the page's sandbox has no \"allow-downloads\"")
            return false
        }
        switch Pins.at(url.absoluteString, url) {
        case .free: return true
        case .astray: print("[web] a download refused: " + PinRefusal.origin.words)
        case .server: PageDownload(self).pinned(url, response)
        }
        return false
    }

    // what came is the page, or a file to keep: said so by its server, or of a type WebKit shows nothing of
    @objc(webView:decidePolicyForNavigationResponse:decisionHandler:)
    func webView(_ webView: WKWebView, decidePolicyFor answer: WKNavigationResponse,
                 decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void) {
        let said = (answer.response as? HTTPURLResponse)?.value(forHTTPHeaderField: "Content-Disposition") ?? ""
        let kept = said.trimmingCharacters(in: .whitespaces).lowercased().hasPrefix("attachment")
        if !kept && answer.canShowMIMEType { decisionHandler(.allow); return }
        guard let url = answer.response.url else { decisionHandler(.cancel); return }
        decisionHandler(downloads(url, answer.response) ? .download : .cancel)
    }

    @objc(webView:navigationAction:didBecomeDownload:)
    func webView(_ webView: WKWebView, navigationAction: WKNavigationAction, didBecome download: WKDownload) {
        PageDownload(self).follow(download)
    }

    @objc(webView:navigationResponse:didBecomeDownload:)
    func webView(_ webView: WKWebView, navigationResponse: WKNavigationResponse, didBecome download: WKDownload) {
        PageDownload(self).follow(download)
    }
}

/// Whether UIKit gives a keyboard's keys to a web view: to it, or to WebKit's view in its scroll, which is what answers.
func keysWithin(_ v: WKWebView) -> Bool {
    v.isFirstResponder || v.scrollView.isFirstResponder || v.scrollView.subviews.contains { $0.isFirstResponder }
}

/// A file a page downloads (WebView.onDownload): fetched into the app's temporary directory as it comes, the app told of
/// it as its answer does, and handed to the system's sheet once it is all in and the app has said to save it. One that is
/// never saved goes as the app next starts.
final class PageDownload: NSObject, WKDownloadDelegate {
    /// Those under way or waiting to be saved, which WebKit holds only weakly.
    private static var live: [Int: PageDownload] = [:]
    private static var made = 0

    private let id: Int
    private weak var page: WebPage?
    private var file: URL? = nil
    /// Whether it is all in, and the name to save it under once it is.
    private var whole = false
    private var wanted: String? = nil
    private var saving = false

    init(_ page: WebPage) {
        PageDownload.made += 1
        id = PageDownload.made
        self.page = page
        super.init()
    }

    /// Fetched by WebKit, with the page's own cookies and as its blob.
    func follow(_ download: WKDownload) {
        PageDownload.live[id] = self
        download.delegate = self
    }

    /// Fetched by the connections of the server it is on, which holds a key.
    func pinned(_ url: URL, _ response: URLResponse?) {
        guard let to = OutFiles.make("download") else { return }
        PageDownload.live[id] = self
        file = to
        FileFetch.get(url.absoluteString, to) { why in
            if let why = why { self.failed(why) } else { self.came() }
        }
        // (told on a turn of its own, as WebKit's are: the page is waiting for its answer)
        DispatchQueue.main.async { self.tell(url, response, "") }
    }

    private func tell(_ url: URL?, _ response: URLResponse?, _ named: String) {
        guard let page = page, rtIsFn(page.also.downloaded) else { return }
        let said = (response as? HTTPURLResponse)?.value(forHTTPHeaderField: "Content-Disposition") ?? ""
        let size = response?.expectedContentLength ?? -1
        RtGuardIn(page, "a web page's download", page.also.downloaded, [
            .vInt(id), .vStr(url?.absoluteString ?? ""), .vStr(said), .vStr(response?.mimeType ?? ""), .vStr(named),
            .vDbl(Double(size))])
    }

    func download(_ download: WKDownload, decideDestinationUsing response: URLResponse, suggestedFilename: String,
                  completionHandler: @escaping (URL?) -> Void) {
        // (WebKit writes to a file that is not there yet)
        guard let to = OutFiles.make("download") else { completionHandler(nil); return }
        try? FileManager.default.removeItem(at: to)
        file = to
        completionHandler(to)
        // the name WebKit would give it: the link's `download`, its own word where there is none for a blob
        let named = suggestedFilename.lowercased().hasPrefix("unknown") ? "" : suggestedFilename
        tell(response.url ?? download.originalRequest?.url, response, named)
    }

    func download(_ download: WKDownload, willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest,
                  decisionHandler: @escaping (WKDownload.RedirectPolicy) -> Void) {
        if let to = request.url, case .free = Pins.at(to.absoluteString, to) { decisionHandler(.allow); return }
        print("[web] a download refused: " + PinRefusal.redirect.words)
        decisionHandler(.cancel)
    }

    func downloadDidFinish(_ download: WKDownload) { came() }

    func download(_ download: WKDownload, didFailWithError error: Error, resumeData: Data?) {
        failed(error.localizedDescription)
    }

    private func came() {
        whole = true
        hand()
    }

    private func failed(_ why: String) {
        print("[web] a download failed: " + why)
        if let f = file { OutFiles.drop(f) }
        PageDownload.live.removeValue(forKey: id)
    }

    /// The download `id` saved as `name`, now or once it is all in. Closed without saving, it may be asked for again.
    static func save(_ id: Int, _ name: String) {
        guard let d = live[id] else {
            print("[web] a download is saved already, or failed")
            return
        }
        d.wanted = name
        d.hand()
    }

    private func hand() {
        guard whole, !saving, let name = wanted, let from = file else { return }
        saving = true
        wanted = nil
        // (a copy by its own name, which the sheet's end deletes: on the same disk it takes no room of its own)
        guard let out = OutFiles.make(name) else { saving = false; return }
        do {
            try FileManager.default.removeItem(at: out)
            try FileManager.default.copyItem(at: from, to: out)
        } catch {
            saving = false
            print("[web] a download could not be saved: " + error.localizedDescription)
            OutFiles.drop(out)
            return
        }
        FileExport.hand(out) { status, _ in
            self.saving = false
            if status == 0 {
                OutFiles.drop(from)
                PageDownload.live.removeValue(forKey: self.id)
            } else { self.hand() }
        }
    }
}

func uiWebOnPainted(_ node: V, _ f: V) -> V {
    if let p = webPage(node), !p.released { p.also.painted = f }
    return .vNull
}
func uiWebOnKeys(_ node: V, _ f: V) -> V {
    if let p = webPage(node), !p.released { p.also.keyed = f }
    return .vNull
}
func uiWebHasKeys(_ node: V) -> V { .vBool(webPage(node)?.also.hadKeys ?? false) }
func uiWebOnFrames(_ node: V, _ on: V, _ f: V) -> V {
    if let p = webPage(node), !p.released { p.hearFrames(rtB(on) ? f : .vNull) }
    return .vNull
}
func uiWebOnDownload(_ node: V, _ f: V) -> V {
    if let p = webPage(node), !p.released { p.also.downloaded = f }
    return .vNull
}
func uiWebSaveDownload(_ id: V, _ name: V) -> V {
    PageDownload.save(Int(dbl(id)), rtS(name))
    return .vNull
}
#else
func uiWebOnPainted(_ node: V, _ f: V) -> V { .vNull }
func uiWebOnKeys(_ node: V, _ f: V) -> V { .vNull }
func uiWebHasKeys(_ node: V) -> V { .vBool(false) }
func uiWebOnFrames(_ node: V, _ on: V, _ f: V) -> V { .vNull }
func uiWebOnDownload(_ node: V, _ f: V) -> V { .vNull }
func uiWebSaveDownload(_ id: V, _ name: V) -> V { .vNull }
#endif

// MARK: - embeds (everyui.component.Embed): a web guest, an editor or a terminal, in a web view of its own

/// Whether a guest can run here: on an iPhone or an iPad, in an app whose bundle carries one's files (the directories
/// named `everyui-…` at its root, as AppleApp.embeds puts them there). Without them an embed shows its fallback.
func uiEmbedsHere() -> V { .vBool(GuestFiles.here) }

enum GuestFiles {
    static let here: Bool = {
        #if os(iOS)
        let root = Bundle.main.resourcePath ?? "."
        let names = (try? FileManager.default.contentsOfDirectory(atPath: root)) ?? []
        return names.contains { name in
            var folder: ObjCBool = false
            return name.hasPrefix("everyui-") && FileManager.default.fileExists(atPath: root + "/" + name, isDirectory: &folder)
                && folder.boolValue
        }
        #else
        return false
        #endif
    }()
}

// @needs uiGuest
#if os(iOS)
/// A guest's files, answered from the app's bundle at `everyui-embed://<site>/`, which reaches no network: those under
/// its `root` alone, and the guest's end of the channel at `everyui-embed.js`. An origin of its own, and a secure one
/// (WebKit takes a scheme an app answers for one), which a page of a file is not: the guest may start its workers from
/// blobs and use the clipboard.
final class GuestServe: NSObject, WKURLSchemeHandler {
    static let scheme = "everyui-embed"
    let root: String
    let script: String
    init(_ root: String, _ script: String) {
        self.root = root
        self.script = script
    }

    func webView(_ webView: WKWebView, start task: WKURLSchemeTask) {
        let path = String((task.request.url?.path ?? "/").drop { $0 == "/" })
        if path == "everyui-embed.js" {
            PageAnswer.whole(task, 200, "text/javascript", Data(script.utf8))
            return
        }
        let file = bundlePath(root + "/" + path)
        var folder: ObjCBool = false
        guard !path.split(separator: "/").contains(".."),
              FileManager.default.fileExists(atPath: file, isDirectory: &folder), !folder.boolValue else {
            print("[ui] an embed's file is not in the app: " + root + "/" + path + " (AppleApp.embeds puts them there)")
            PageAnswer.whole(task, 404, "text/plain", Data())
            return
        }
        PageAnswer.file(task, URL(fileURLWithPath: file), webFileType(path))
    }

    func webView(_ webView: WKWebView, stop task: WKURLSchemeTask) { PageAnswer.stop(task) }
}

/// What a guest says: through `EveryUIEmbed`, which its end of the channel looks for, and EveryUI's own script of where
/// it is pressed (`GuestView.presses`). From the guest's own document alone.
final class GuestSaid: NSObject, WKScriptMessageHandler {
    weak var view: GuestView?
    init(_ view: GuestView) { self.view = view }
    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.frameInfo.isMainFrame, let view = view else { return }
        if message.name == GuestView.pressed { view.pressedIn() } else { view.said(webText(message.body)) }
    }
}

/// A web guest in a web view of its own (Nodes.embed), as Android's EmbedView is: clear, so the embed's own ground shows
/// until the guest paints its own; a CSS pixel a layout unit, as any view here; and nowhere to go but its own page. It is
/// given the keys only while the app's focus is on its embed, and a touch in it asks for that focus.
final class GuestView: WKWebView, WKNavigationDelegate, WKUIDelegate, UIScrollViewDelegate, UIGestureRecognizerDelegate {
    static let live = NSHashTable<GuestView>.weakObjects()
    static let channel = "EveryUIEmbed"
    static let pressed = "everyuiPressed"
    private static var made = 0
    private static var told = false
    /// A press in the guest, told from a world the guest does not share.
    static let presses = "window.addEventListener('pointerdown', function (e) { if (e.isTrusted) " +
        "window.webkit.messageHandlers." + pressed + ".postMessage(''); }, true);"

    let id: String
    let name: String
    private let content: WKUserContentController
    private let host: String
    private var loaded = false
    private var waiting: [String] = []
    private(set) var released = false
    var heard: [V] = []
    var keysHeard: [V] = []
    /// When a secondary click was last said, by the guest's own page or by a finger held (`held`): one press, said once.
    private var secondAt = 0.0

    init(_ name: String, _ root: String, _ page: String, _ script: String) {
        GuestView.made += 1
        id = "everyui-embed-" + String(GuestView.made)
        self.name = name
        let plain = name.lowercased().unicodeScalars.filter { ($0.value >= 97 && $0.value <= 122) || ($0.value >= 48 && $0.value <= 57) }
        host = plain.isEmpty ? "guest" : String(String.UnicodeScalarView(plain))
        let content = WKUserContentController()
        self.content = content
        let c = WKWebViewConfiguration()
        c.userContentController = content
        c.setURLSchemeHandler(GuestServe(root, script), forURLScheme: GuestServe.scheme)
        super.init(frame: .zero, configuration: c)
        GuestView.live.add(self)
        if !GuestView.told {
            GuestView.told = true
            RtHeld.providers.append { GuestView.live.allObjects.flatMap { $0.heard + $0.keysHeard } }
            GuestKeys.ask = {
                GuestView.live.allObjects.first { $0.answersKeys && Panes.of($0) === Panes.acting }?.name ?? ""
            }
        }
        content.add(GuestSaid(self), name: GuestView.channel)
        content.addUserScript(WKUserScript(source: "window." + GuestView.channel + " = { postMessage: function (m) { " +
            "window.webkit.messageHandlers." + GuestView.channel + ".postMessage(String(m)); } };",
            injectionTime: .atDocumentStart, forMainFrameOnly: true))
        content.add(GuestSaid(self), contentWorld: PageWitness.world, name: GuestView.pressed)
        content.addUserScript(WKUserScript(source: GuestView.presses, injectionTime: .atDocumentStart,
                                           forMainFrameOnly: true, in: PageWitness.world))
        navigationDelegate = self
        uiDelegate = self
        isOpaque = false
        backgroundColor = .clear
        scrollView.backgroundColor = .clear
        underPageBackgroundColor = .clear
        // the guest scrolls what is in it itself; its page stays where it is, the keyboard up or not
        scrollView.contentInsetAdjustmentBehavior = .never
        scrollView.isScrollEnabled = false
        scrollView.bounces = false
        scrollView.delegate = self
        #if EVERYUI_DRIVE || DEBUG
        if #available(iOS 16.4, *) { isInspectable = true }
        #endif
        // a finger held, and a trackpad's or a mouse's secondary click, where WebKit tells the page of neither
        let hold = UILongPressGestureRecognizer(target: self, action: #selector(held(_:)))
        hold.cancelsTouchesInView = false
        hold.delegate = self
        addGestureRecognizer(hold)
        let second = UITapGestureRecognizer(target: self, action: #selector(clicked(_:)))
        second.buttonMaskRequired = .secondary
        second.allowedTouchTypes = [NSNumber(value: UITouch.TouchType.indirectPointer.rawValue)]
        second.cancelsTouchesInView = false
        second.delegate = self
        addGestureRecognizer(second)
        let at = String(page.drop { $0 == "/" })
        if let url = URL(string: GuestServe.scheme + "://" + host + "/" + at + "?embed=" + id) { load(URLRequest(url: url)) }
    }

    required init?(coder: NSCoder) { nil }

    /// `message` to the guest, once its page has loaded.
    func send(_ message: String) {
        if released { return }
        if loaded { deliver(message) } else { waiting.append(message) }
    }
    private func deliver(_ message: String) {
        evaluateJavaScript("everyuiEmbed.receive(" + webJson(message) + ")", completionHandler: nil)
    }

    func said(_ message: String) {
        if released { return }
        if message.hasPrefix(GuestView.secondary) {
            if CACurrentMediaTime() - secondAt < 1.0 { return }
            secondAt = CACurrentMediaTime()
        }
        for f in heard { RtGuardIn(self, "an embed", f, [.vStr(message)]) }
    }

    /// The channel's own words of a secondary click (EmbedGuest.secondaryMark): `<mark><id><US><x> <y> <finger>`, with no
    /// id in a page of its own.
    private static let secondary = "\u{2}secondary\u{1f}"
    private func second(_ at: CGPoint, _ finger: Bool) {
        said(GuestView.secondary + "\u{1f}" + String(Int(at.x.rounded())) + " " + String(Int(at.y.rounded())) + " " +
            (finger ? "1" : "0"))
    }
    @objc func held(_ hold: UILongPressGestureRecognizer) {
        if hold.state == .began { second(hold.location(in: self), true) }
    }
    @objc func clicked(_ tap: UITapGestureRecognizer) {
        if tap.state == .ended { second(tap.location(in: self), false) }
    }
    func gestureRecognizer(_ gesture: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
        true
    }

    /// Whether UIKit gives a keyboard's keys to the guest.
    var answersKeys: Bool {
        !released && window != nil && keysWithin(self)
    }

    /// Pressed: the app's focus is asked for, which gives it the keys.
    func pressedIn() {
        if released { return }
        for f in keysHeard { RtGuardIn(self, "an embed's focus", f, [.vBool(true)]) }
    }

    /// The keys to the guest as the app's focus arrives at its embed, and back to the app as it leaves. WebKit puts the
    /// keyboard on the screen up only for what the person touches in the guest.
    func focus(_ on: Bool) {
        if released { return }
        if on {
            if !answersKeys && window != nil { _ = becomeFirstResponder() }
        } else { keysBack() }
    }
    private func keysBack() {
        let pane = Panes.of(self)
        if answersKeys && pane.field == nil { _ = pane.window?.rootViewController?.becomeFirstResponder() }
    }

    /// Done with: heard no more, its page let go of.
    func release() {
        if released { return }
        keysBack()
        released = true
        heard = []
        keysHeard = []
        waiting = []
        stopLoading()
        content.removeAllUserScripts()
        content.removeAllScriptMessageHandlers()
        navigationDelegate = nil
        uiDelegate = nil
        scrollView.delegate = nil
        load(URLRequest(url: URL(string: "about:blank")!))
        removeFromSuperview()
    }

    // (WebKit moves the page to show a field above the keyboard, which the app has made room for itself)
    func scrollViewDidScroll(_ scrollView: UIScrollView) {
        if scrollView.contentOffset != .zero { scrollView.contentOffset = .zero }
    }

    // the guest's own page, and what it makes in it: a link of its goes through its channel, for the app to open
    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        let url = action.request.url
        let scheme = url?.scheme?.lowercased() ?? ""
        let own = scheme == GuestServe.scheme && url?.host == host
        let inside = action.targetFrame?.isMainFrame == false && ["about", "blob", "data"].contains(scheme)
        decisionHandler(own || inside ? .allow : .cancel)
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        if loaded || released { return }
        loaded = true
        let all = waiting
        waiting = []
        for m in all { deliver(m) }
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        print("[embed " + name + "] did not load: " + error.localizedDescription)
    }

    // what the guest held is gone with its process, and only the app could give it again
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        print("[embed " + name + "] iOS ended its process for the memory: it shows nothing until it is made again")
    }
}

private func guest(_ node: V) -> GuestView? { view(node) as? GuestView }

/// A guest `name` whose files are under `root` in the bundle, showing `page`, with the channel's `script`.
func uiGuest(_ name: V, _ root: V, _ page: V, _ script: V) -> V {
    let v = GuestView(rtS(name), rtS(root), rtS(page), rtS(script))
    place(v, Geo())
    return rtView(v)
}
func uiGuestId(_ node: V) -> V { .vStr(guest(node)?.id ?? "") }
func uiGuestSend(_ node: V, _ message: V) -> V { guest(node)?.send(rtS(message)); return .vNull }
func uiGuestHear(_ node: V, _ f: V) -> V {
    if let g = guest(node), !g.released { g.heard.append(f) }
    return .vNull
}
func uiGuestOnFocus(_ node: V, _ f: V) -> V {
    if let g = guest(node), !g.released { g.keysHeard.append(f) }
    return .vNull
}
func uiGuestFocus(_ node: V, _ on: V) -> V { guest(node)?.focus(rtB(on)); return .vNull }
func uiGuestRelease(_ node: V) -> V { guest(node)?.release(); return .vNull }
#else
func uiGuest(_ name: V, _ root: V, _ page: V, _ script: V) -> V { uiContainer() }
func uiGuestId(_ node: V) -> V { .vStr("") }
func uiGuestSend(_ node: V, _ message: V) -> V { .vNull }
func uiGuestHear(_ node: V, _ f: V) -> V { .vNull }
func uiGuestOnFocus(_ node: V, _ f: V) -> V { .vNull }
func uiGuestFocus(_ node: V, _ on: V) -> V { .vNull }
func uiGuestRelease(_ node: V) -> V { .vNull }
#endif
// @end needs

// @needs uiFileOnDrop
// MARK: - files dragged onto the app from another (everyui.file.Files.dropTargetAt), on an iPad and an iPhone

#if os(iOS)
/// A node that files may be dropped on. UIKit asks no leave: the app is handed what is let go over it, and until then is
/// told only that files are there. What is let go is copied into the app's temporary directory, as a pick's files are.
final class FileDrops: NSObject, UIDropInteractionDelegate {
    private static var key: UInt8 = 0
    private static let live = NSHashTable<FileDrops>.weakObjects()
    private static var rooted = false

    let over: V
    let file: V
    let dropped: V

    /// The view it is of, whose window hears it.
    private weak var view: UIView? = nil

    private init(_ over: V, _ file: V, _ dropped: V) {
        self.over = over
        self.file = file
        self.dropped = dropped
        super.init()
    }

    /// `v` made one, the last asked for being the one that hears.
    static func put(_ v: UIView, _ over: V, _ file: V, _ dropped: V) {
        for old in v.interactions where (old as? UIDropInteraction)?.delegate is FileDrops { v.removeInteraction(old) }
        let drops = FileDrops(over, file, dropped)
        drops.view = v
        live.add(drops)
        if !rooted {
            rooted = true
            RtHeld.providers.append { FileDrops.live.allObjects.flatMap { [$0.over, $0.file, $0.dropped] } }
        }
        // (the interaction holds its delegate weakly: the view holds it)
        objc_setAssociatedObject(v, &key, drops, .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
        v.isUserInteractionEnabled = true
        v.addInteraction(UIDropInteraction(delegate: drops))
    }

    /// What of a dragged item is a file to take: nil for words and links, which are no drop here. A picture before the
    /// form of it only some apps show (a photo from the library comes as HEIC and as JPEG).
    static func taken(_ p: NSItemProvider) -> UTType? {
        let all = p.registeredTypeIdentifiers.compactMap { UTType($0) }.filter { $0.conforms(to: .data) }
        let pictures = all.filter { $0.conforms(to: .image) }
        if let picture = pictures.first(where: { !$0.conforms(to: .heic) && !$0.conforms(to: .heif) }) ?? pictures.first {
            return picture
        }
        // (words dragged out of a page have no name; a file of words has)
        let named = !(p.suggestedName ?? "").isEmpty
        return all.first { t in
            if t.conforms(to: .url) { return false }
            return named || !t.conforms(to: .text)
        }
    }

    private func at(_ session: UIDropSession, _ v: UIView) -> [V] {
        let p = session.location(in: v)
        return [.vDbl(Double(p.x)), .vDbl(Double(p.y))]
    }

    private var there = false
    private func held(_ now: Bool, _ at: [V]) {
        // (gone is said once, as they land or leave)
        if !now && !there { return }
        there = now
        RtGuardIn(view, "files over a drop", over, [.vBool(now)] + at)
    }

    func dropInteraction(_ interaction: UIDropInteraction, canHandle session: UIDropSession) -> Bool {
        session.items.contains { FileDrops.taken($0.itemProvider) != nil }
    }

    func dropInteraction(_ interaction: UIDropInteraction, sessionDidUpdate session: UIDropSession) -> UIDropProposal {
        if let v = interaction.view { held(true, at(session, v)) }
        return UIDropProposal(operation: .copy)
    }

    func dropInteraction(_ interaction: UIDropInteraction, sessionDidExit session: UIDropSession) { gone() }
    func dropInteraction(_ interaction: UIDropInteraction, sessionDidEnd session: UIDropSession) { gone() }
    private func gone() { held(false, [.vDbl(0), .vDbl(0)]) }

    func dropInteraction(_ interaction: UIDropInteraction, performDrop session: UIDropSession) {
        guard let v = interaction.view else { return }
        let place = at(session, v)
        gone()
        // (each asked for while this is being handled, or UIKit gives none of it)
        let wanted = session.items.compactMap { item in FileDrops.taken(item.itemProvider).map { (item.itemProvider, $0) } }
        var copies = [PickedCopy?](repeating: nil, count: wanted.count)
        let group = DispatchGroup()
        for (i, (provider, type)) in wanted.enumerated() {
            group.enter()
            let named = provider.suggestedName
            provider.loadFileRepresentation(forTypeIdentifier: type.identifier) { url, error in
                // (the file is there only for as long as this is)
                let copy = url.flatMap { FileDrops.keep($0, named) }
                if url == nil { print("[ui] drop: a file could not be read: " + (error?.localizedDescription ?? "no file")) }
                DispatchQueue.main.async {
                    copies[i] = copy
                    group.leave()
                }
            }
        }
        group.notify(queue: .main) {
            for c in copies.compactMap({ $0 }) {
                RtGuardIn(v, "a dropped file", self.file, [.vStr(c.name), .vStr(c.mime), .vDbl(Double(c.size)),
                                                      .vStr(c.url.absoluteString)])
            }
            RtGuardIn(v, "a drop", self.dropped, place)
        }
    }

    /// `from` copied into a directory of its own by the name it was dragged with, a HEIC picture written as a JPEG, as a
    /// picked one is. On any thread.
    private static func keep(_ from: URL, _ named: String?) -> PickedCopy? {
        var name = named ?? from.lastPathComponent
        let end = from.pathExtension
        if !end.isEmpty, (name as NSString).pathExtension.lowercased() != end.lowercased() { name += "." + end }
        let files = FileManager.default
        let dir = PickedFiles.run.appendingPathComponent(UUID().uuidString)
        var to = dir.appendingPathComponent(OutFiles.named(name))
        do {
            try files.createDirectory(at: dir, withIntermediateDirectories: true)
            if let t = UTType(filenameExtension: end), t.conforms(to: .heic) || t.conforms(to: .heif) {
                to = to.deletingPathExtension().appendingPathExtension("jpg")
                if !FilePick.jpeg(from, to) { return nil }
            } else { try files.copyItem(at: from, to: to) }
            let size = (try files.attributesOfItem(atPath: to.path)[.size] as? NSNumber)?.intValue ?? 0
            let mime = UTType(filenameExtension: to.pathExtension)?.preferredMIMEType ?? ""
            return PickedCopy(name: to.lastPathComponent, mime: mime, size: size, url: to)
        } catch {
            print("[ui] drop: a file could not be kept: " + error.localizedDescription)
            return nil
        }
    }
}
#endif

/// Files may be dropped on the node: `over(whether they are held over it, x, y)` as they come, move and go, then each
/// that lands to `file` as a pick's is, and `dropped(x, y)`, where they landed.
func uiFileOnDrop(_ node: V, _ over: V, _ file: V, _ dropped: V) -> V {
    #if os(iOS)
    if let v = view(node) { FileDrops.put(v, over, file, dropped) }
    #endif
    return .vNull
}
// @end needs

// @needs uiKept
// MARK: - files fetched once and kept on the device (everyui.render.Downloads)

/// Each space a directory of the app's Application Support, which the system never empties, and which is left out of the
/// person's iCloud backup, as all of it can be fetched again. One is fetched at a time.
enum KeptFiles {
    private static var waiting: [(@escaping () -> Void) -> Void] = []
    private static var busy = false

    static func safe(_ name: String) -> String {
        let s = String(name.unicodeScalars.map { c -> Character in
            CharacterSet.alphanumerics.contains(c) || c == "." || c == "-" || c == "_" ? Character(c) : "_"
        })
        // (nothing but dots would be the directory it is in, or the one above)
        return s.allSatisfy { $0 == "." } ? "_" + s : s
    }

    static func place(_ space: String) -> URL {
        let root = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        return root.appendingPathComponent("everyui-downloads").appendingPathComponent(safe(space))
    }

    static func file(_ space: String, _ name: String) -> URL { place(space).appendingPathComponent(safe(name)) }

    /// `work` once what was asked for before it is done; it says when it is done itself.
    static func after(_ work: @escaping (@escaping () -> Void) -> Void) {
        waiting.append(work)
        next()
    }
    private static func next() {
        if busy || waiting.isEmpty { return }
        busy = true
        let work = waiting.removeFirst()
        work {
            busy = false
            next()
        }
    }
}

/// Where `name` in `space` is kept, as an address a player or a picture can be given.
func uiKeptAddress(_ space: V, _ name: V) -> V { .vStr(KeptFiles.file(rtS(space), rtS(name)).absoluteString) }

/// `url` fetched into `name` in `space`: `done` its address, or "". It takes that name only once all of it is there.
func uiKeptFetch(_ url: V, _ space: V, _ name: V, _ done: V) -> V {
    let from = rtS(url), s = rtS(space), n = rtS(name)
    let held = RtHeld.hold(done)
    func told(_ address: String) {
        RtHeld.release(held)
        RtGuard("a file kept", done, [.vStr(address)])
    }
    KeptFiles.after { over in
        let to = KeptFiles.file(s, n)
        guard let part = OutFiles.make("part") else { told(""); over(); return }
        FileFetch.get(from, part) { why in
            var kept = ""
            if let why = why {
                // (its host alone: the rest of an address may hold a key)
                print("[ui] downloads: from " + (URL(string: from)?.host ?? "the app") + ": " + why)
            } else {
                do {
                    var place = KeptFiles.place(s)
                    try FileManager.default.createDirectory(at: place, withIntermediateDirectories: true)
                    var values = URLResourceValues()
                    values.isExcludedFromBackup = true
                    try? place.setResourceValues(values)
                    try? FileManager.default.removeItem(at: to)
                    try FileManager.default.moveItem(at: part, to: to)
                    kept = to.absoluteString
                } catch { print("[ui] downloads: a file could not be kept: " + error.localizedDescription) }
            }
            OutFiles.drop(part)
            told(kept)
            over()
        }
    }
    return .vNull
}

/// What `space` holds: each file's name and size in turn.
func uiKeptList(_ space: V, _ got: V) -> V {
    let s = rtS(space)
    let held = RtHeld.hold(got)
    KeptFiles.after { over in
        let keys: [URLResourceKey] = [.fileSizeKey, .isRegularFileKey]
        let all = (try? FileManager.default.contentsOfDirectory(at: KeptFiles.place(s), includingPropertiesForKeys: keys)) ?? []
        var said: [V] = []
        for f in all {
            guard let about = try? f.resourceValues(forKeys: Set(keys)), about.isRegularFile == true else { continue }
            said.append(.vStr(f.lastPathComponent))
            said.append(.vStr(String(about.fileSize ?? 0)))
        }
        RtHeld.release(held)
        RtGuard("files kept", got, [rtArr(said)])
        over()
    }
    return .vNull
}

/// Everything `space` holds, gone.
func uiKeptDrop(_ space: V, _ done: V) -> V {
    let s = rtS(space)
    let held = RtHeld.hold(done)
    KeptFiles.after { over in
        try? FileManager.default.removeItem(at: KeptFiles.place(s))
        RtHeld.release(held)
        RtGuard("files dropped", done, [])
        over()
    }
    return .vNull
}
// @end needs
