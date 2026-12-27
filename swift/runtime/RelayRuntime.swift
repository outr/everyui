import CFNetwork
import Foundation
import Network
import Security

// A video on a server held to a key (Network.origins; CONSUMING.md, "Servers held to a key"): VLC sends no Authorization
// and asks nobody about a certificate, so it is given an address on this device instead, and what it asks for there is
// fetched through PinRuntime.swift's sessions and handed on as it comes. A playlist is written again on the way, each
// address in it one of the relay's. Nothing of the program is known here and nothing of UIKit or VLCKit
// (MediaRuntime.swift has both), so swift/pincheck compiles this with PinRuntime.swift alone and checks it.
//
// The listener, its connections and each session's table of names are the relay's queue's; what is asked of a server, and
// everything the program is asked, is the main queue's, as in PinRuntime.swift. The main queue may wait for the relay's,
// which never waits for the main one: a player being stopped can hold the main queue until its reads end, and those of a
// source that is over must be ended meanwhile.
//
// No header's value, no server's address and no address of the relay's own is ever in a message.

// MARK: - addresses

/// An https address as it is asked for: its dots worked out, its escapes as they are written, what cannot stand in one
/// escaped, with no user and no fragment. It is read as Android's client (OkHttp) reads one, so a path means the same to an
/// app on both.
struct RelayAddress: Equatable {
    /// `https://host:port`, the port only where it was said.
    let origin: String
    /// From its first `/`.
    let path: String
    let query: String?

    var text: String { origin + path + (query.map { "?" + $0 } ?? "") }

    /// What an address in a playlist, or a source, leads to.
    enum Place: Equatable {
        case address(RelayAddress)
        /// Its bytes are in the address (`data:`).
        case inline(Data)
        /// Nowhere a pinned origin could be.
        case elsewhere
    }

    /// The address `text` is, nil where it is no https one.
    static func read(_ text: String) -> RelayAddress? {
        let all = cleaned(text)
        guard all.count > 8, String(all[0..<8]).lowercased() == "https://" else { return nil }
        let end = all[8...].firstIndex { "/\\?#".contains($0) } ?? all.count
        var host = all[8..<end]
        if let at = host.lastIndex(of: "@") { host = host[(at + 1)...] }
        let name = String(host).lowercased()
        let letters = "abcdefghijklmnopqrstuvwxyz0123456789.-_:[]"
        guard !name.isEmpty, name.allSatisfy({ letters.contains($0) }) else { return nil }
        let (path, query) = split(all[end...])
        return RelayAddress(origin: "https://" + name, path: joined([""], path), query: query)
    }

    /// Where `text`, written in what came from this address, leads.
    func resolve(_ text: String) -> Place {
        let all = RelayAddress.cleaned(text)
        if let colon = RelayAddress.scheme(all) {
            let named = String(all[..<colon]).lowercased()
            if named == "data" { return .inline(RelayAddress.written(all[(colon + 1)...]) ?? Data()) }
            return RelayAddress.read(text).map { .address($0) } ?? .elsewhere
        }
        func slash(_ i: Int) -> Bool { i < all.count && (all[i] == "/" || all[i] == "\\") }
        if slash(0) && slash(1) {
            return RelayAddress.read("https://" + String(all[2...])).map { .address($0) } ?? .elsewhere
        }
        let (path, asked) = RelayAddress.split(all[...])
        if path.isEmpty { return .address(RelayAddress(origin: origin, path: self.path, query: asked ?? query)) }
        // (what follows the last slash of this one gives way)
        let base = self.path.dropFirst().split(separator: "/", omittingEmptySubsequences: false).map(String.init)
        let from = slash(0) ? [""] : Array(base.dropLast()) + [""]
        return .address(RelayAddress(origin: origin, path: RelayAddress.joined(from, path), query: asked))
    }

    /// The URL to ask for, and its path with its query just as it is sent; nil where URLSession reads none in it.
    func sent() -> (url: URL, path: String)? {
        guard let url = URL(string: text) else { return nil }
        let whole = url.absoluteString
        guard whole.hasPrefix(origin + "/") else { return nil }
        return (url, String(whole.dropFirst(origin.count)))
    }

    /// The ending of its file's name, in small letters: "" where it has none a player could go by.
    var ending: String {
        let name = path.split(separator: "/", omittingEmptySubsequences: false).last ?? ""
        guard let dot = name.lastIndex(of: ".") else { return "" }
        let e = name[name.index(after: dot)...].lowercased()
        return e.count >= 1 && e.count <= 5 && e.allSatisfy { $0.isASCII && ($0.isLetter || $0.isNumber) } ? e : ""
    }

    // no spaces about it, and no line's end or tab in it
    private static func cleaned(_ text: String) -> [Character] {
        // (by scalars, as "\r\n" is one character)
        let space: Set<Unicode.Scalar> = [" ", "\t", "\n", "\r", "\u{c}"]
        var all = Array(text.unicodeScalars)
        while let last = all.last, space.contains(last) { all.removeLast() }
        let first = all.firstIndex { !space.contains($0) } ?? all.count
        return all[first...].filter { $0 == " " || !space.contains($0) }.map { Character($0) }
    }

    // where the colon after a scheme is, nil where `all` begins with none
    private static func scheme(_ all: [Character]) -> Int? {
        guard let first = all.first, first.isASCII, first.isLetter else { return nil }
        guard let end = all.firstIndex(where: {
            !($0.isASCII && ($0.isLetter || $0.isNumber)) && !"+-.".contains($0)
        }), all[end] == ":" else { return nil }
        return end
    }

    // the path and the query of what follows a host, or of a relative address; the fragment left out
    private static func split(_ rest: ArraySlice<Character>) -> ([Character], String?) {
        let whole = rest.prefix { $0 != "#" }
        guard let mark = whole.firstIndex(of: "?") else { return (Array(whole), nil) }
        return (Array(whole[..<mark]), escaped(whole[(mark + 1)...], " \"'<>#"))
    }

    // `path` gone to from the folders `from`, whose last is the place for the next name
    private static func joined(_ from: [String], _ path: [Character]) -> String {
        var names = from
        var rest = path[...]
        if let first = rest.first, first == "/" || first == "\\" {
            names = [""]
            rest = rest.dropFirst()
        }
        while !rest.isEmpty {
            let end = rest.firstIndex { $0 == "/" || $0 == "\\" }
            let name = escaped(rest[..<(end ?? rest.endIndex)], " \"<>^`{}|/\\?#")
            rest = end.map { rest[($0 + 1)...] } ?? []
            let dots = name.lowercased().replacingOccurrences(of: "%2e", with: ".")
            if dots == "." { continue }
            if dots == ".." {
                let gone = names.removeLast()
                if gone.isEmpty && !names.isEmpty { names[names.count - 1] = "" } else { names.append("") }
                continue
            }
            if names.last == "" { names[names.count - 1] = name } else { names.append(name) }
            if end != nil { names.append("") }
        }
        return "/" + names.joined(separator: "/")
    }

    private static func escaped(_ part: ArraySlice<Character>, _ odd: String) -> String {
        var out = ""
        for c in part {
            for s in c.unicodeScalars {
                if s.value > 0x20 && s.value < 0x7f && !odd.unicodeScalars.contains(s) { out.unicodeScalars.append(s) }
                else { for b in String(s).utf8 { out += "%" + (b < 16 ? "0" : "") + String(b, radix: 16, uppercase: true) } }
            }
        }
        return out
    }

    // the bytes of a `data:` address, what follows its scheme: nil where it does not say them
    private static func written(_ rest: ArraySlice<Character>) -> Data? {
        guard rest.count <= 1 << 16, let comma = rest.firstIndex(of: ",") else { return nil }
        let kind = String(rest[..<comma]).lowercased()
        guard let body = String(rest[(comma + 1)...]).removingPercentEncoding else { return nil }
        return kind.hasSuffix(";base64") ? Data(base64Encoded: body) : Data(body.utf8)
    }
}

// MARK: - what the player asks

/// The bytes asked for, from one to another and it too, or to the end.
struct RelayRange: Equatable {
    let from: Int64
    let to: Int64?

    var header: String { "bytes=" + String(from) + "-" + (to.map { String($0) } ?? "") }

    /// A number as a header writes one.
    static func number(_ text: Substring) -> Int64? {
        !text.isEmpty && text.count <= 18 && text.allSatisfy { $0 >= "0" && $0 <= "9" } ? Int64(text) : nil
    }

    /// One range that says where it begins; nil for any other.
    static func read(_ text: String) -> RelayRange? {
        guard text.lowercased().hasPrefix("bytes=") else { return nil }
        let ends = text.dropFirst(6).split(separator: "-", omittingEmptySubsequences: false)
        guard ends.count == 2, let from = number(ends[0]) else { return nil }
        if ends[1].isEmpty { return RelayRange(from: from, to: nil) }
        guard let to = number(ends[1]), to >= from else { return nil }
        return RelayRange(from: from, to: to)
    }
}

/// One request read from a connection: a GET or a HEAD of HTTP/1.1 with no body, one Host and one range at most, and
/// nothing a player has no use for let by.
struct RelayAsk: Equatable {
    let head: Bool
    let path: String
    let host: String
    let range: RelayRange?
    /// Whether another may follow on the connection.
    let keep: Bool

    enum Read: Equatable {
        /// Not all of it is here.
        case more
        /// The status it is refused with.
        case bad(Int)
        /// And how many of the bytes it took.
        case whole(RelayAsk, Int)
    }

    /// The most bytes one may be, and the most headers.
    static let most = 8192
    static let headers = 64

    static func read(_ bytes: [UInt8]) -> Read {
        var end = -1
        var i = 0
        while i < bytes.count && i < most {
            let b = bytes[i]
            if b == 10 {
                // (a line ends in both or the request is none)
                if i == 0 || bytes[i - 1] != 13 { return .bad(400) }
                if i >= 3 && bytes[i - 2] == 10 { end = i + 1; break }
            } else if i > 0 && bytes[i - 1] == 13 { return .bad(400) }
            else if b != 13 && b != 9 && (b < 0x20 || b == 0x7f) { return .bad(400) }
            i += 1
        }
        if end < 0 { return bytes.count >= most ? .bad(431) : .more }
        let lines = String(decoding: bytes[0..<(end - 4)], as: UTF8.self).components(separatedBy: "\r\n")
        let asked = lines[0].components(separatedBy: " ")
        guard asked.count == 3, asked[1].hasPrefix("/"), !asked[1].contains("\t"), lines.count <= headers + 1 else {
            return .bad(400)
        }
        guard asked[2] == "HTTP/1.1" else { return .bad(505) }
        guard asked[0] == "GET" || asked[0] == "HEAD" else { return .bad(405) }
        var said: [String: String] = [:]
        for line in lines.dropFirst() {
            guard let colon = line.firstIndex(of: ":"), colon > line.startIndex else { return .bad(400) }
            let name = line[..<colon].lowercased()
            // (a space there is a line gone on from the one before, or a name cut in two)
            guard !name.contains(" "), !name.contains("\t") else { return .bad(400) }
            let value = line[line.index(after: colon)...].trimmingCharacters(in: .whitespaces)
            if said[name] != nil, ["host", "range", "content-length", "connection"].contains(name) { return .bad(400) }
            said[name] = value
        }
        guard let host = said["host"], said["transfer-encoding"] == nil, (said["content-length"] ?? "0") == "0" else {
            return .bad(400)
        }
        var range: RelayRange? = nil
        if let text = said["range"] {
            guard let one = RelayRange.read(text) else { return .bad(400) }
            range = one
        }
        let ends = (said["connection"] ?? "").lowercased().split(separator: ",").contains {
            $0.trimmingCharacters(in: .whitespaces) == "close"
        }
        return .whole(RelayAsk(head: asked[0] == "HEAD", path: asked[1], host: host, range: range, keep: !ends), end)
    }
}

// MARK: - a file's one version

/// What a 206 says it holds.
struct RelayPart: Equatable {
    let first: Int64
    let last: Int64
    /// How long the whole is, nil where the server does not know.
    let total: Int64?

    init?(_ header: String?) {
        guard let text = header?.trimmingCharacters(in: .whitespaces), text.lowercased().hasPrefix("bytes ") else {
            return nil
        }
        let halves = text.dropFirst(6).split(separator: "/", omittingEmptySubsequences: false)
        guard halves.count == 2 else { return nil }
        let ends = halves[0].split(separator: "-", omittingEmptySubsequences: false)
        guard ends.count == 2, let a = RelayRange.number(ends[0]), let b = RelayRange.number(ends[1]), b >= a else {
            return nil
        }
        let all = RelayRange.number(halves[1])
        if halves[1] != "*" {
            guard let all = all, b < all else { return nil }
        }
        first = a
        last = b
        total = all
    }

    /// How long a 416 says the whole is.
    static func unmet(_ header: String?) -> Int64? {
        guard let text = header?.trimmingCharacters(in: .whitespaces), text.lowercased().hasPrefix("bytes */") else {
            return nil
        }
        return RelayRange.number(text.dropFirst(8))
    }
}

/// The one version of a film that is a file, held to by every request of its source, as Android's PinnedVersion holds one:
/// the first answer's strong ETag and length. Each request after goes with that ETag as `If-Match`, and only a part of the
/// same ETag and length that begins where it was asked to is taken, or the whole under the same ETag. Without a strong
/// ETag nothing can be told: the file is asked for as ever, but once alone by a source kept to paths of its own.
final class RelayVersion {
    private(set) var tag = ""
    private var total: Int64 = -1
    private var untold = false
    private var over = false
    private let scoped: Bool

    init(_ scoped: Bool) { self.scoped = scoped }

    /// Whether nothing more of it may be asked for.
    var spent: Bool { over || (scoped && untold) }

    /// Whether `answer`, to a request for `range`, is of it; one that is not ends it.
    func takes(_ range: RelayRange?, _ answer: HTTPURLResponse) -> Bool {
        let status = answer.statusCode
        let good: Bool
        if over { good = false }
        else if status == 412 { good = tag.isEmpty }
        // nothing from there on: the same file while it is as long as it was
        else if status == 416 {
            good = tag.isEmpty || RelayPart.unmet(answer.value(forHTTPHeaderField: "Content-Range")) == total
        }
        // no bytes of the file: a failure as any other
        else if status < 200 || status > 299 { good = true }
        else { good = same(range, answer, status) }
        if !good { over = true }
        return good
    }

    private func same(_ range: RelayRange?, _ answer: HTTPURLResponse, _ status: Int) -> Bool {
        let said = RelayVersion.strong(answer.value(forHTTPHeaderField: "ETag"))
        let first = tag.isEmpty
        let part = range.flatMap { RelayVersion.part($0, answer) }
        if said.isEmpty && first {
            untold = true
            return !scoped || status != 206 || part != nil
        }
        guard first || said == tag else { return false }
        let good: Bool
        if range != nil && status == 206 { good = part.map { long($0.total ?? -1) } ?? false }
        else { good = status == 200 && (answer.expectedContentLength < 0 || long(answer.expectedContentLength)) }
        if good { tag = said }
        return good
    }

    // whether a file so long (-1 where the server does not know) is as long as it was, or the first to say
    private func long(_ length: Int64) -> Bool {
        if total < 0 {
            total = length
            return true
        }
        return length == total
    }

    /// A strong ETag that can be sent back, "" for any other.
    static func strong(_ header: String?) -> String {
        let text = (header ?? "").trimmingCharacters(in: .whitespaces)
        guard text.count >= 3, text.hasPrefix("\""), text.hasSuffix("\"") else { return "" }
        return text.dropFirst().dropLast().unicodeScalars.allSatisfy { $0.value > 0x20 && $0.value < 0x7f && $0 != "\"" }
            ? text : ""
    }

    /// What a 206 holds, where that is what `range` asked for: from where it asked, and no further than it asked.
    static func part(_ range: RelayRange, _ answer: HTTPURLResponse) -> RelayPart? {
        guard let p = RelayPart(answer.value(forHTTPHeaderField: "Content-Range")), p.first == range.from else { return nil }
        if let to = range.to, p.last > to { return nil }
        return p
    }
}

// MARK: - playlists

/// What one of the relay's names stands for.
struct RelayFile {
    enum Kind: String {
        /// The source itself, where it is a file.
        case film = "f"
        case list = "l"
        /// A segment, a part, a map, a key, a caption file.
        case piece = "p"
    }
    let kind: Kind
    let place: RelayAddress.Place
    /// Whether it is captions, which a film plays on without.
    let words: Bool
    /// Whether the app itself named it: the source, or a caption file of `sidecars`.
    let root: Bool
}

/// An HLS playlist written again with every address in it another. What it says that no player here has a use for (a
/// comment, a segment's title, a tag not known below) is left out, as an address may be in it.
enum RelayList {
    /// The most bytes one may be, and the most addresses it may name.
    static let most = 8 << 20
    static let mostNames = 50_000

    /// Tags that hold no address, kept as they are written.
    private static let kept: Set<String> = ["EXT-X-VERSION", "EXT-X-BYTERANGE", "EXT-X-DISCONTINUITY",
        "EXT-X-PROGRAM-DATE-TIME", "EXT-X-GAP", "EXT-X-BITRATE", "EXT-X-TARGETDURATION", "EXT-X-MEDIA-SEQUENCE",
        "EXT-X-DISCONTINUITY-SEQUENCE", "EXT-X-ENDLIST", "EXT-X-PLAYLIST-TYPE", "EXT-X-I-FRAMES-ONLY", "EXT-X-PART-INF",
        "EXT-X-SERVER-CONTROL", "EXT-X-INDEPENDENT-SEGMENTS", "EXT-X-START", "EXT-X-ALLOW-CACHE"]
    /// Tags with an address in their URI, and what it is of.
    private static let named: [String: RelayFile.Kind] = ["EXT-X-KEY": .piece, "EXT-X-SESSION-KEY": .piece,
        "EXT-X-MAP": .piece, "EXT-X-PART": .piece, "EXT-X-PRELOAD-HINT": .piece, "EXT-X-MEDIA": .list,
        "EXT-X-I-FRAME-STREAM-INF": .list]

    /// Whether `address` is a playlist's by its name, as Android's player goes by it.
    static func by(_ address: RelayAddress) -> Bool { address.ending == "m3u8" || address.ending == "m3u" }

    /// Whether an answer says it is one.
    static func typed(_ answer: HTTPURLResponse) -> Bool {
        (answer.value(forHTTPHeaderField: "Content-Type") ?? "").lowercased().contains("mpegurl")
    }

    /// `text`, the playlist that came from `base`, with each address in it as `name` gives it for what it leads to, what
    /// that is, and whether it is captions (as all of a playlist of `words` is). nil where it is none that can be read.
    static func written(_ text: String, _ base: RelayAddress, _ words: Bool,
                        _ name: (RelayAddress.Place, RelayFile.Kind, Bool) -> String) -> String? {
        var out: [String] = []
        var names = 0
        var begun = false
        // whether the next address is a stream's playlist
        var stream = false
        for raw in text.split(whereSeparator: { $0.isNewline }) {
            var line = raw.trimmingCharacters(in: .whitespaces)
            if !begun {
                if line.unicodeScalars.first?.value == 0xfeff { line.unicodeScalars.removeFirst() }
                guard line == "#EXTM3U" || line.hasPrefix("#EXTM3U ") || line.hasPrefix("#EXTM3U\t") else { return nil }
                begun = true
                out.append("#EXTM3U")
                continue
            }
            if line.isEmpty { continue }
            if names > mostNames { return nil }
            if !line.hasPrefix("#") {
                names += 1
                out.append(name(base.resolve(line), stream ? .list : .piece, words))
                stream = false
                continue
            }
            let colon = line.firstIndex(of: ":")
            let tag = String(line[line.index(after: line.startIndex)..<(colon ?? line.endIndex)])
            let rest = colon.map { String(line[line.index(after: $0)...]) } ?? ""
            if tag == "EXTINF" { out.append("#EXTINF:" + String(rest.prefix { $0 != "," }) + ",") }
            else if kept.contains(tag) { out.append(line) }
            else if tag == "EXT-X-STREAM-INF" {
                // its address is the next line, and VLC would take one written here before it
                guard let said = attributes(rest) else { return nil }
                out.append("#" + tag + ":" + said.filter { $0.name != "URI" }.map { $0.name + "=" + $0.value }
                    .joined(separator: ","))
                stream = true
            }
            else if let kind = named[tag] {
                guard let said = attributes(rest) else { return nil }
                let captions = words || said.contains { $0.name == "TYPE" && $0.value == "SUBTITLES" }
                var pairs: [String] = []
                for a in said {
                    guard a.name == "URI" else { pairs.append(a.name + "=" + a.value); continue }
                    names += 1
                    let address = a.value.trimmingCharacters(in: CharacterSet(charactersIn: "\""))
                    pairs.append("URI=\"" + name(base.resolve(address), kind, captions) + "\"")
                }
                out.append("#" + tag + ":" + pairs.joined(separator: ","))
            }
        }
        return begun ? out.joined(separator: "\n") + "\n" : nil
    }

    /// A tag's `NAME=value` pairs, a value in its quotes where it has them; nil where they are not that.
    static func attributes(_ text: String) -> [(name: String, value: String)]? {
        var all: [(name: String, value: String)] = []
        var rest = text[...]
        while !rest.isEmpty {
            guard let equals = rest.firstIndex(of: "=") else { return nil }
            let name = rest[..<equals].trimmingCharacters(in: .whitespaces)
            rest = rest[rest.index(after: equals)...]
            let value: Substring
            if rest.first == "\"" {
                guard let close = rest.dropFirst().firstIndex(of: "\"") else { return nil }
                value = rest[...close]
                rest = rest[rest.index(after: close)...].drop { $0 == " " }
                guard rest.isEmpty || rest.first == "," else { return nil }
            } else {
                value = rest.prefix { $0 != "," }
                rest = rest[value.endIndex...]
            }
            guard !name.isEmpty, !name.contains(","), !name.contains("\"") else { return nil }
            all.append((name: name, value: String(value)))
            rest = rest.dropFirst()
        }
        return all
    }

    /// What a file turns out to be by how it begins: VLC goes by that, whatever a file is called.
    enum Look { case file, list, manifest }

    static func look(_ begins: Data) -> Look {
        var bytes = [UInt8](begins.prefix(256))
        // another list of addresses in UTF-16, which begins `<` as well
        if bytes.starts(with: [0xff, 0xfe, 0x3c, 0]) || bytes.starts(with: [0xfe, 0xff, 0, 0x3c]) { return .manifest }
        if bytes.starts(with: [0xef, 0xbb, 0xbf]) { bytes.removeFirst(3) }
        if bytes.starts(with: Array("#EXTM3U".utf8)) { return .list }
        let first = bytes.first { $0 != 0x20 && $0 != 9 && $0 != 10 && $0 != 13 }
        // (nothing but spaces is no film either)
        return first == nil || first == 0x3c ? .manifest : .file
    }
}

// MARK: - a source's session

/// Why a source is over.
enum RelayEnd {
    /// The server's 401 or 403.
    case status(Int)
    case refused(PinRefusal)
    /// Any other failure.
    case failed(String)

    /// What Scala's OriginPins reads, 0 for a failure that is no refusal.
    var code: Int {
        switch self {
        case .status(let status): return status
        case .refused(let why): return why.rawValue
        case .failed: return 0
        }
    }
    var words: String {
        switch self {
        case .status(let status): return "answered with status " + String(status)
        case .refused(.origin): return "another origin than the pinned one it belongs to, not asked"
        case .refused(let why): return why.words
        case .failed(let why): return why
        }
    }
}

/// What a source is opened with.
struct RelaySource {
    var film = ""
    var captions: [String] = []
    /// What goes with each request, over the origin's own of the same name.
    var headers: PinHeaders = []
    /// Which paths may be asked for, all where nil; with it the origin's own headers do not go.
    var reaches: ((String) -> Bool)? = nil
    /// Whether what fails is asked for again.
    var retries = true
    /// The User-Agent where nothing names one.
    var agent = ""
}

/// One source of one player, from its opening to its end: which of it goes through the relay, the names the player asks for
/// it by, and what is asked of the server for them. Nothing of it is shared with another source. The main queue's, but for
/// its table of names.
final class RelaySession {
    /// Where the player gets a file from.
    enum Way: Equatable {
        /// Where it always has: it is on no pinned origin.
        case direct
        /// By this name, from the relay.
        case relayed(String)
        /// Nowhere.
        case refused(PinRefusal)
    }
    enum News {
        /// It is over, told once: the player is to be stopped, and asks for nothing more.
        case over(RelayEnd)
        /// Captions the film plays on without.
        case captions(RelayEnd)
        /// The relay is at another port than it was: what the player holds leads nowhere, and the source is to be opened
        /// again where it had reached.
        case moved
    }

    let source: RelaySource
    private(set) var film = Way.direct
    private(set) var captions: [Way] = []
    /// Told on the main queue.
    var heard: (News) -> Void = { _ in }
    private(set) var over = false
    /// The film's one version, nil for a playlist.
    private(set) var version: RelayVersion? = nil
    /// The last failure that did not end it.
    fileprivate(set) var last = ""
    fileprivate var fetches: [ObjectIdentifier: RelayFetch] = [:]

    private let place: (String, URL) -> PinPlace
    /// The pinned origin the film is on, as it was opened (and as the film's address writes it): one no longer pinned does
    /// not free its film to go anywhere.
    private var home: String? = nil
    private var written = ""
    /// The lines of its own, by the app's line each is held as.
    private var lines: [String: (like: PinnedLine, own: PinnedServer)] = [:]
    private var said: Set<Int> = []
    private var opened = false

    // the relay's queue's, once it is open
    fileprivate var secret = ""
    private var files: [String: RelayFile] = [:]
    private var names: [String: String] = [:]
    private var stamps: [String: Int] = [:]
    private var round = 0
    private var count = 0
    /// The most names kept: past it those longest not in a playlist go, as of a live one that has moved on.
    static let mostNames = 100_000

    init(_ source: RelaySource, _ place: @escaping (String, URL) -> PinPlace) {
        self.source = source
        self.place = place
        film = begin(source.film)
        captions = source.captions.map { beside($0) }
    }

    /// Whether any of it goes through the relay.
    var relayed: Bool {
        ([film] + captions).contains { if case .relayed = $0 { return true } else { return false } }
    }

    private func begin(_ text: String) -> Way {
        guard let address = RelayAddress.read(text), let (url, _) = address.sent() else { return unpinned(text) }
        switch place(address.text, url) {
        case .free: return unpinned(text)
        case .astray: return .refused(.origin)
        case .server(let server):
            home = server.line.address
            written = address.origin
            let list = RelayList.by(address)
            if !list { version = RelayVersion(source.reaches != nil) }
            return .relayed(name(.address(address), list ? .list : .film, false, true))
        }
    }

    // one kept to paths goes nowhere but to a pinned origin: what is off one is held to nothing
    private func unpinned(_ text: String) -> Way {
        source.reaches != nil && RelaySession.remote(text) ? .refused(.unpinned) : .direct
    }

    private func beside(_ text: String) -> Way {
        guard RelaySession.remote(text) else { return .direct }
        guard let address = RelayAddress.read(text), let (url, _) = address.sent() else {
            return home == nil ? .direct : .refused(.origin)
        }
        switch place(address.text, url) {
        case .free: return home == nil ? .direct : .refused(.origin)
        case .astray: return .refused(.origin)
        case .server(let server):
            if let home = home, home != server.line.address { return .refused(.origin) }
            return .relayed(name(.address(address), .piece, true, true))
        }
    }

    // read from a server rather than from the device
    private static func remote(_ text: String) -> Bool {
        let lower = text.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard let mark = lower.range(of: "://") else { return false }
        return lower[..<mark.lowerBound] != "file"
    }

    /// The relay listening for it: `done` told, on the main queue, what comes before each name, or nil where there is no
    /// listening. Not told once it is over.
    func open(_ done: @escaping (String?) -> Void) {
        opened = true
        Relay.queue.async {
            Relay.shared.open(self) { base in DispatchQueue.main.async { if !self.over { done(base) } } }
        }
    }

    /// Nothing more of it: what is under way given up, its connections to the player and to the server closed, its names
    /// gone. It waits for the relay to have let go of it, so whatever the player still reads has ended.
    func end() {
        if over { return }
        over = true
        let under = Array(fetches.values)
        for f in under { f.stop() }
        fetches = [:]
        for l in lines.values { l.own.line.close() }
        lines = [:]
        if opened { Relay.queue.sync { Relay.shared.close(self) } }
    }

    fileprivate func finish(_ why: RelayEnd) {
        if over { return }
        end()
        heard(.over(why))
    }

    // each reason once: every segment of a subtitle playlist would say it again
    fileprivate func captioned(_ why: RelayEnd) { if !over, said.insert(why.code).inserted { heard(.captions(why)) } }

    func moved() { if !over { heard(.moved) } }

    /// The film's file turned out to be a playlist: it has no one version, and is asked for whole from then on.
    fileprivate func turned() {
        version = nil
        Relay.queue.async {
            for (name, f) in self.files where f.kind == .film {
                self.files[name] = RelayFile(kind: .list, place: f.place, words: f.words, root: f.root)
            }
        }
    }

    /// `file` asked of its server, held to all that a source is; why not, where it is not asked for.
    fileprivate func ask(_ file: RelayFile, _ range: RelayRange?, _ head: Bool,
                         _ tell: @escaping (PinnedStream.Told) -> Void) -> Result<PinnedStream, PinRefusal> {
        guard case .address(let address) = file.place else { return .failure(.origin) }
        guard let (url, path) = address.sent() else { return .failure(source.reaches == nil ? .origin : .path) }
        let server: PinnedServer
        switch place(address.text, url) {
        case .astray: return .failure(.origin)
        case .free: return .failure(home == nil || address.origin == written ? .unpinned : .origin)
        case .server(let there):
            if let home = home, there.line.address != home { return .failure(.origin) }
            server = own(there)
        }
        if let reaches = source.reaches, !reaches(path) { return .failure(.path) }
        var request = URLRequest(url: url)
        request.httpMethod = head ? "HEAD" : "GET"
        request.timeoutInterval = 30
        // (packed on the way, a file's length and its parts would be of something else)
        var sent: PinHeaders = [(name: "Accept-Encoding", value: "identity")]
        if let range = range { sent.append((name: "Range", value: range.header)) }
        if file.kind == .film, let version = version {
            if version.spent { return .failure(.changed) }
            if !version.tag.isEmpty { sent.append((name: "If-Match", value: version.tag)) }
        }
        let mine = ["accept-encoding", "range", "if-range", "if-match"]
        sent += source.headers.filter { !mine.contains($0.name.lowercased()) }
        // (the origin's own headers bring one otherwise)
        if source.reaches != nil, !source.agent.isEmpty, !sent.contains(where: { $0.name.lowercased() == "user-agent" }) {
            sent.append((name: "User-Agent", value: source.agent))
        }
        return .success(server.stream(request, sent, source.reaches != nil, tell))
    }

    // the line of its own to an origin, another where the app holds the origin to other keys since
    private func own(_ server: PinnedServer) -> PinnedServer {
        let at = server.line.address
        if let held = lines[at], held.like === server.line { return held.own }
        lines[at]?.own.line.close()
        let made = server.apart()
        lines[at] = (like: server.line, own: made)
        return made
    }

    // MARK: its names

    /// The name `place` is asked for by, the same each time it is named.
    private func name(_ place: RelayAddress.Place, _ kind: RelayFile.Kind, _ words: Bool, _ root: Bool) -> String {
        var ending = ""
        var key = kind.rawValue + (words ? "w" : "-")
        switch place {
        case .address(let a):
            ending = kind == .list ? "m3u8" : a.ending
            key += a.text
        case .inline(let bytes): key += "data " + bytes.base64EncodedString()
        case .elsewhere: key += "elsewhere"
        }
        if let before = names[key] {
            if stamps[before] != Int.max { stamps[before] = round }
            return before
        }
        count += 1
        let made = kind.rawValue + String(count) + (ending.isEmpty ? "" : "." + ending)
        names[key] = made
        files[made] = RelayFile(kind: kind, place: place, words: words, root: root)
        stamps[made] = root ? Int.max : round
        return made
    }

    /// The file asked for by `name`.
    fileprivate func file(_ name: String) -> RelayFile? { files[name] }

    /// The playlist `data`, which came for `file`, with the relay's own addresses, each after `base`; nil where it cannot
    /// be read.
    fileprivate func rewritten(_ data: Data, _ file: RelayFile, _ base: String) -> Data? {
        guard case .address(let from) = file.place, data.count <= RelayList.most else { return nil }
        round += 1
        let text = RelayList.written(String(decoding: data, as: UTF8.self), from, file.words) { place, kind, words in
            base + name(place, kind, words, false)
        }
        if files.count > RelaySession.mostNames {
            let old = Set(stamps.sorted { $0.value < $1.value }.prefix(files.count - RelaySession.mostNames * 3 / 4)
                .filter { $0.value < round }.map { $0.key })
            for n in old {
                files[n] = nil
                stamps[n] = nil
            }
            names = names.filter { !old.contains($0.value) }
        }
        return text.map { Data($0.utf8) }
    }

    fileprivate func forget() {
        files = [:]
        names = [:]
        stamps = [:]
    }
}

// MARK: - one answer

/// What an answer to the player begins with.
struct RelayHead {
    var status = 200
    var type = ""
    /// How many bytes follow, nil where that is not known.
    var length: Int64? = nil
    /// The Content-Range.
    var range: String? = nil

    static func words(_ status: Int) -> String {
        switch status {
        case 200: return "OK"
        case 206: return "Partial Content"
        case 404: return "Not Found"
        case 416: return "Range Not Satisfiable"
        default: return status < 500 ? "Refused" : "Failed"
        }
    }

    func written(_ keep: Bool) -> Data {
        var lines = ["HTTP/1.1 " + String(status) + " " + RelayHead.words(status), "Cache-Control: no-store"]
        let plain = type.count <= 120 && type.unicodeScalars.allSatisfy { $0.value >= 0x20 && $0.value < 0x7f }
        if !type.isEmpty && plain { lines.append("Content-Type: " + type) }
        if let range = range { lines.append("Content-Range: " + range) }
        if status == 206 { lines.append("Accept-Ranges: bytes") }
        lines.append(length.map { "Content-Length: " + String($0) } ?? "Transfer-Encoding: chunked")
        if !keep { lines.append("Connection: close") }
        return Data((lines.joined(separator: "\r\n") + "\r\n\r\n").utf8)
    }
}

/// One request of the player's fetched and handed on, the main queue's. A file whose server drops it part of the way is
/// gone on with from the byte reached, where its version can be told; anything else that has begun is cut short, and the
/// player asks again or goes on without it.
final class RelayFetch {
    /// How often what fails is asked for again before the source is over, with nothing had between.
    static let most = 6

    private let session: RelaySession
    private let file: RelayFile
    private let ask: RelayAsk
    private let out: RelayConnection
    private var stream: PinnedStream? = nil
    /// What the request under way asks for.
    private var asked: RelayRange? = nil
    /// The next byte of the file to hand on, how many of what comes are before it, and how many are still to go, nil where
    /// the server did not say.
    private var at: Int64 = 0
    private var skip: Int64 = 0
    private var left: Int64? = nil
    /// Whether more comes than is handed on.
    private var cut = false
    private var head = RelayHead()
    private var headed = false
    /// The beginning of the film, kept until it says what it is.
    private var looking = false
    private var first = Data()
    /// What has come of a playlist.
    private var list: Data? = nil
    private var tries = 0
    private var full = false
    private(set) var over = false

    init(_ session: RelaySession, _ file: RelayFile, _ ask: RelayAsk, _ out: RelayConnection) {
        self.session = session
        self.file = file
        self.ask = ask
        self.out = out
    }

    func begin() {
        if over || session.over { return }
        session.fetches[ObjectIdentifier(self)] = self
        go()
    }

    /// Given up: what it was handing on to is told by whoever gives it up.
    func stop() {
        over = true
        stream?.cancel()
        stream = nil
        session.fetches[ObjectIdentifier(self)] = nil
    }

    /// The player reads more slowly than the server sends (`on`), or has caught up.
    func hold(_ on: Bool) {
        full = on
        stream?.hold(on)
    }

    private func go() {
        if over { return }
        if !headed {
            at = ask.range?.from ?? 0
            left = nil
            first = Data()
            looking = false
            list = nil
        }
        skip = 0
        cut = false
        asked = file.kind == .list ? nil : headed ? RelayRange(from: at, to: ask.range?.to) : ask.range
        switch session.ask(file, asked, ask.head && file.kind != .list, { self.told($0) }) {
        case .failure(let why): refused(.refused(why))
        case .success(let made):
            stream = made
            if full { made.hold(true) }
        }
    }

    private func told(_ told: PinnedStream.Told) {
        switch told {
        case .answered, .came: break
        // (let go of, as each holds the other)
        default: stream = nil
        }
        if over { return }
        switch told {
        case .answered(let answer): answered(answer)
        case .came(let data): came(data)
        case .ended: ended()
        case .refused(let why): refused(.refused(why))
        case .failed(let why): failed(why)
        }
    }

    private func answered(_ answer: HTTPURLResponse) {
        let status = answer.statusCode
        if status == 401 || status == 403 { refused(.status(status)); return }
        if status >= 300 && status < 400 { refused(.refused(.redirect)); return }
        if file.kind == .film, let version = session.version, !version.takes(asked, answer) {
            refused(.refused(.changed))
            return
        }
        if status < 200 || status > 299 { unanswered(status, answer); return }
        let whole = file.kind == .film && !headed && !ask.head && at == 0 && ask.range?.to == nil
        if file.kind == .list || (whole && RelayList.typed(answer)) {
            if file.kind == .film { session.turned() }
            list = Data()
            return
        }
        let part = status == 206 ? asked.flatMap { RelayVersion.part($0, answer) } : nil
        if status == 206 && part == nil { failed("a part that was not asked for"); return }
        // (unpacked by URLSession where the server packed it all the same, and then of another length than it says)
        let packed = !["", "identity"].contains((answer.value(forHTTPHeaderField: "Content-Encoding") ?? "").lowercased())
        let length: Int64? = packed || answer.expectedContentLength < 0 ? nil : answer.expectedContentLength
        if headed {
            // the whole again, from a server that gives no parts: what has been handed on is passed over
            if part == nil { skip = at }
            cut = part == nil
            return
        }
        head = RelayHead(type: answer.value(forHTTPHeaderField: "Content-Type") ?? "")
        if let part = part {
            head.status = 206
            head.range = "bytes " + String(part.first) + "-" + String(part.last) + "/" + (part.total.map { String($0) } ?? "*")
            left = part.last - part.first + 1
        } else if let range = ask.range, let length = length {
            // a part of the whole, made here for a player that cannot make its own way through it
            if range.from >= length { unmet(length); return }
            let last = min(range.to ?? length - 1, length - 1)
            head.status = 206
            head.range = "bytes " + String(range.from) + "-" + String(last) + "/" + String(length)
            left = last - range.from + 1
            skip = range.from
            cut = last < length - 1
        } else if at > 0 || ask.range?.to != nil {
            failed("no parts to be had, and no length")
            return
        } else { left = length }
        head.length = left
        if ask.head {
            out.begin(self, head)
            done()
            return
        }
        looking = file.kind == .film && at == 0
        if !looking { begun() }
        if left == 0 { complete() }
    }

    private func begun() {
        headed = true
        out.begin(self, head)
    }

    // nothing of the file from where it was asked
    private func unmet(_ length: Int64) {
        out.begin(self, RelayHead(status: 416, length: 0, range: "bytes */" + String(length)))
        done()
    }

    private func unanswered(_ status: Int, _ answer: HTTPURLResponse) {
        // (a player looks past the end, and that is no failure)
        if status == 416, !headed, let from = ask.range?.from,
           let length = RelayPart.unmet(answer.value(forHTTPHeaderField: "Content-Range")), from >= length {
            unmet(length)
            return
        }
        let why = RelayEnd.status(status).words
        if !session.source.retries || status >= 500 || status == 408 || status == 429 { failed(why); return }
        if file.words { lost(status) }
        else if file.root { session.finish(.failed(why)) }
        else {
            session.last = why
            lost(status)
        }
    }

    private func came(_ data: Data) {
        if list != nil {
            list?.append(data)
            if (list?.count ?? 0) > RelayList.most { unread() }
            return
        }
        var part = data[...]
        if skip > 0 {
            let passed = min(skip, Int64(part.count))
            part = part.dropFirst(Int(passed))
            skip -= passed
        }
        if let left = left, Int64(part.count) > left { part = part.prefix(Int(left)) }
        if part.isEmpty { return }
        left = left.map { $0 - Int64(part.count) }
        at += Int64(part.count)
        tries = 0
        if looking {
            first.append(part)
            if first.count >= 64 { look() }
        } else { out.write(self, Data(part)) }
        if !over, list == nil, left == 0 { complete() }
    }

    // what the film's first bytes say it is: a file goes on, a playlist is read whole, and any other list of addresses is
    // not handed to VLC, which would go to them itself, past everything the source is held to
    private func look() {
        looking = false
        switch RelayList.look(first) {
        case .file:
            begun()
            out.write(self, first)
            first = Data()
        case .list:
            if ask.range?.to != nil { failed("a part of a playlist"); return }
            session.turned()
            list = first
            left = nil
        case .manifest:
            session.finish(.failed("a list of addresses other than an HLS playlist, which is not played from a pinned origin here"))
        }
    }

    private func ended() {
        if let whole = list {
            read(whole)
            return
        }
        if let left = left, left > 0 { failed("the answer ended before its end"); return }
        complete()
    }

    // all of it had
    private func complete() {
        if looking {
            look()
            // (a playlist so short that all of it was in hand: read now where the answer has ended, else as it does)
            if let whole = list, stream == nil { read(whole) }
            if over || list != nil { return }
        }
        out.finish(self)
        done()
    }

    // handed on: the request is left to end by itself, so its connection serves again, but for one with more to come
    private func done() {
        over = true
        session.fetches[ObjectIdentifier(self)] = nil
        if cut || ask.head { stream?.cancel() } else { stream?.hold(false) }
        stream = nil
    }

    private func read(_ whole: Data) {
        let out = self.out, file = self.file, session = self.session
        Relay.queue.async {
            guard let text = session.rewritten(whole, file, Relay.shared.base(session)) else {
                DispatchQueue.main.async { if !self.over { self.unread() } }
                return
            }
            out.whole(self, RelayHead(type: "application/vnd.apple.mpegurl", length: Int64(text.count)), text)
            DispatchQueue.main.async { if !self.over { self.done() } }
        }
    }

    private func unread() {
        if file.words { lost(404) } else { session.finish(.failed("a playlist that cannot be read")) }
    }

    private func refused(_ why: RelayEnd) {
        if file.words {
            session.captioned(why)
            lost(404)
        } else { session.finish(why) }
    }

    private func failed(_ why: String) {
        stream?.cancel()
        stream = nil
        let again = session.source.retries
        // what has begun goes on only as the very file it was
        if again, headed, !(file.kind == .film && session.version?.tag.isEmpty == false) {
            session.last = why
            lost(502)
            return
        }
        tries += 1
        if !again || tries > RelayFetch.most {
            if file.words { lost(502) } else { session.finish(.failed(why)) }
            return
        }
        print("[ui] media: load error #" + String(tries) + ": " + why)
        // at once the first time, then a second longer each, as Android's player waits
        DispatchQueue.main.asyncAfter(deadline: .now() + Double(min(tries - 1, 5))) { [weak self] in self?.go() }
    }

    // not to be had: said so, or cut short where some of it has gone
    private func lost(_ status: Int) {
        if headed { out.cut(self) } else { out.begin(self, RelayHead(status: status, length: 0)) }
        stop()
    }
}

// MARK: - the player's connections

/// A connection from the player, the relay's queue's: one request after another, each answered before the next is read.
/// What a `RelayFetch` hands it, it is told from the main queue, and does nothing of where that is no longer the one
/// being answered.
final class RelayConnection {
    /// How much may wait for the player before the server is held, and how little before it is let go on.
    static let high = 512 << 10
    static let low = 128 << 10

    private let link: NWConnection
    fileprivate private(set) var session: RelaySession? = nil
    private var bytes: [UInt8] = []
    private var ask: RelayAsk? = nil
    private var fetch: RelayFetch? = nil
    private var chunked = false
    private var full = false
    private var last = false
    fileprivate private(set) var unsent = 0
    private var closed = false

    init(_ link: NWConnection) { self.link = link }

    func start() {
        link.stateUpdateHandler = { [weak self] state in
            switch state {
            case .failed, .cancelled: self?.close()
            default: break
            }
        }
        link.start(queue: Relay.queue)
        read()
        // one that asks for nothing of a session's is not kept
        Relay.queue.asyncAfter(deadline: .now() + 10) { [weak self] in
            if let self = self, self.session == nil { self.close() }
        }
    }

    // always being read, so a player that goes away is known of while the server is slow
    private func read() {
        link.receive(minimumIncompleteLength: 1, maximumLength: 4096) { [weak self] data, _, ended, error in
            guard let self = self, !self.closed else { return }
            if let data = data { self.bytes.append(contentsOf: data) }
            if ended || error != nil { self.close(); return }
            self.next()
            if self.closed { return }
            if self.bytes.count > RelayAsk.most { self.close(); return }
            self.read()
        }
    }

    private func next() {
        guard ask == nil, !last, !bytes.isEmpty else { return }
        switch RelayAsk.read(bytes) {
        case .more: break
        case .bad(let status): refuse(status)
        case .whole(let asked, let used):
            bytes.removeFirst(used)
            // the same nothing for another host, a secret that is none's and a name that is not there
            guard asked.host == Relay.shared.host, let (whose, name) = Relay.shared.find(asked.path),
                  session == nil || session === whose, let file = whose.file(name) else { refuse(404); return }
            session = whose
            ask = asked
            if case .inline(let data) = file.place {
                send(RelayHead(length: Int64(data.count)).written(asked.keep) + (asked.head ? Data() : data))
                answered()
                return
            }
            let made = RelayFetch(whose, file, asked, self)
            fetch = made
            DispatchQueue.main.async { made.begin() }
        }
    }

    private func refuse(_ status: Int) {
        send(RelayHead(status: status, length: 0).written(false))
        ending()
    }

    private func send(_ data: Data) {
        let size = data.count
        unsent += size
        link.send(content: data, completion: .contentProcessed { [weak self] error in
            guard let self = self else { return }
            self.unsent -= size
            if error != nil { self.close(); return }
            if self.full && self.unsent <= RelayConnection.low { self.slow(false) }
        })
    }

    private func slow(_ on: Bool) {
        full = on
        let reading = fetch
        DispatchQueue.main.async { reading?.hold(on) }
    }

    // the last of this answer has gone to be sent
    private func answered() {
        let keep = ask?.keep ?? false
        ask = nil
        fetch = nil
        chunked = false
        full = false
        if keep { next() } else { ending() }
    }

    // closed once all of what it was given has gone
    private func ending() {
        last = true
        link.send(content: nil, contentContext: .finalMessage, isComplete: true,
                  completion: .contentProcessed { [weak self] _ in self?.close() })
    }

    private func close() {
        if closed { return }
        closed = true
        link.cancel()
        gone()
    }

    /// Closed with what it had still to send let go.
    fileprivate func drop() {
        if closed { return }
        closed = true
        link.forceCancel()
        gone()
    }

    private func gone() {
        let left = fetch
        fetch = nil
        bytes = []
        if let left = left { DispatchQueue.main.async { left.stop() } }
        Relay.shared.gone(self)
    }

    // MARK: told by a fetch, from the main queue

    private func told(_ by: RelayFetch, _ then: @escaping () -> Void) {
        Relay.queue.async { if self.fetch === by, !self.closed { then() } }
    }

    /// The answer's head; it is all of the answer where nothing follows it.
    func begin(_ by: RelayFetch, _ head: RelayHead) {
        told(by) {
            guard let ask = self.ask else { return }
            self.send(head.written(ask.keep))
            self.chunked = head.length == nil
            if ask.head || head.length == 0 { self.answered() }
        }
    }

    func write(_ by: RelayFetch, _ data: Data) {
        told(by) {
            if data.isEmpty { return }
            self.send(self.chunked ? Data((String(data.count, radix: 16) + "\r\n").utf8) + data + Data("\r\n".utf8) : data)
            if !self.full && self.unsent >= RelayConnection.high { self.slow(true) }
        }
    }

    func finish(_ by: RelayFetch) {
        told(by) {
            if self.chunked { self.send(Data("0\r\n\r\n".utf8)) }
            self.answered()
        }
    }

    /// Ended before its end, which the player sees by its length, or by the last chunk that never came.
    func cut(_ by: RelayFetch) { told(by) { self.close() } }

    /// All of an answer, from the relay's queue itself.
    fileprivate func whole(_ by: RelayFetch, _ head: RelayHead, _ body: Data) {
        guard fetch === by, !closed, let ask = ask else { return }
        send(head.written(ask.keep) + (ask.head ? Data() : body))
        answered()
    }
}

// MARK: - the listener

/// Where the players ask: one listener on 127.0.0.1 alone, at a port the system gives, there while any session is. Each
/// session's files are under a secret of its own, and whatever else is asked for is not there. All of it the relay's
/// queue's.
final class Relay {
    static let shared = Relay()
    static let queue = DispatchQueue(label: "everyui.relay", qos: .userInitiated)
    /// The most connections at once, of every player together.
    static let most = 64

    private var listener: NWListener? = nil
    private var up = false
    /// The port the sessions' addresses are at, 0 before there is one.
    private var port: UInt16 = 0
    /// How often in a row it could not listen, and whether the port is to be given up for another.
    private var misses = 0
    private var sessions: [String: RelaySession] = [:]
    private var waiting: [() -> Void] = []
    private var connections: [ObjectIdentifier: RelayConnection] = [:]
    private var probe: NWConnection? = nil

    var host: String { "127.0.0.1:" + String(port) }

    /// What comes before the names of `session`.
    func base(_ session: RelaySession) -> String { "http://" + host + "/" + session.secret + "/" }

    /// `path` as a session and the name of one of its files.
    fileprivate func find(_ path: String) -> (RelaySession, String)? {
        let parts = path.split(separator: "/", omittingEmptySubsequences: false).map(String.init)
        guard parts.count == 3, parts[0].isEmpty, !parts[2].isEmpty, let session = sessions[parts[1]] else { return nil }
        return (session, parts[2])
    }

    fileprivate func open(_ session: RelaySession, _ done: @escaping (String?) -> Void) {
        var random = [UInt8](repeating: 0, count: 24)
        guard SecRandomCopyBytes(kSecRandomDefault, random.count, &random) == errSecSuccess else { done(nil); return }
        session.secret = random.map { ($0 < 16 ? "0" : "") + String($0, radix: 16) }.joined()
        sessions[session.secret] = session
        let ready = { [weak self, weak session] in
            guard let self = self, let session = session else { return }
            done(self.up && self.sessions[session.secret] === session ? self.base(session) : nil)
        }
        if up { ready(); return }
        waiting.append(ready)
        if listener == nil { start() }
    }

    fileprivate func close(_ session: RelaySession) {
        sessions[session.secret] = nil
        session.forget()
        for c in Array(connections.values) where c.session === session { c.drop() }
        if sessions.isEmpty { stop() }
    }

    fileprivate func gone(_ connection: RelayConnection) { connections[ObjectIdentifier(connection)] = nil }

    private func stop() {
        listener?.stateUpdateHandler = nil
        listener?.newConnectionHandler = nil
        listener?.cancel()
        listener = nil
        probe?.cancel()
        probe = nil
        up = false
        port = 0
        misses = 0
        waiting = []
        for c in Array(connections.values) { c.drop() }
    }

    private func start() {
        if listener != nil || sessions.isEmpty { return }
        let how = NWParameters.tcp
        // the port it was at, so what the players hold still leads here; any other after that would not be had twice
        let at: UInt16 = misses < 2 ? port : 0
        how.requiredInterfaceType = .loopback
        how.requiredLocalEndpoint = .hostPort(host: .ipv4(.loopback), port: NWEndpoint.Port(rawValue: at) ?? .any)
        // (and not `acceptLocalOnly`: with it an Apple TV's simulator resets what comes from the device itself)
        how.allowLocalEndpointReuse = at != 0
        guard let made = try? NWListener(using: how) else { missed(); return }
        listener = made
        made.newConnectionHandler = { [weak self] link in self?.came(link) }
        made.stateUpdateHandler = { [weak self, weak made] state in
            guard let self = self, let made = made, self.listener === made else { return }
            switch state {
            case .ready: self.ready(made.port?.rawValue ?? 0)
            case .failed, .waiting, .cancelled: self.missed()
            default: break
            }
        }
        made.start(queue: Relay.queue)
    }

    private func ready(_ now: UInt16) {
        let before = port
        port = now
        up = true
        misses = 0
        let told = waiting
        waiting = []
        if before != 0 && before != now {
            for s in Array(sessions.values) { DispatchQueue.main.async { s.moved() } }
        }
        for t in told { t() }
    }

    // no listening, or no longer: again, and in the end not at all
    private func missed() {
        misses += 1
        up = false
        let old = listener
        listener = nil
        old?.stateUpdateHandler = nil
        old?.cancel()
        if misses <= 4 { Relay.queue.async { self.start() }; return }
        misses = 0
        let told = waiting
        waiting = []
        for t in told { t() }
        for s in Array(sessions.values) {
            DispatchQueue.main.async { s.finish(.failed("nothing on this device can listen for the player")) }
        }
    }

    private func came(_ link: NWConnection) {
        var here = false
        if case .hostPort(let host, _) = link.endpoint, case .ipv4(let address) = host { here = address.isLoopback }
        guard here, connections.count < Relay.most else { link.cancel(); return }
        let made = RelayConnection(link)
        connections[ObjectIdentifier(made)] = made
        made.start()
    }

    /// Whether it still listens, looked at as the app comes back to the front: the system takes the listener of an app it
    /// suspended, not always saying so. One that is gone is made again, at the port it was at.
    func check() {
        Relay.queue.async {
            guard self.up, self.probe == nil, let port = NWEndpoint.Port(rawValue: self.port) else { return }
            let link = NWConnection(host: .ipv4(.loopback), port: port, using: .tcp)
            self.probe = link
            // (`link` is let go of here, once)
            let over: (Bool) -> Void = { [weak link] good in
                guard let link = link, self.probe === link else { return }
                self.probe = nil
                link.stateUpdateHandler = nil
                link.cancel()
                if !good { self.again() }
            }
            link.stateUpdateHandler = { state in
                switch state {
                case .ready: over(true)
                case .failed, .waiting: over(false)
                default: break
                }
            }
            link.start(queue: Relay.queue)
            Relay.queue.asyncAfter(deadline: .now() + 1) { over(false) }
        }
    }

    // the listener let go of, and another once its port is free
    private func again() {
        guard let old = listener else { start(); return }
        up = false
        listener = nil
        old.newConnectionHandler = nil
        old.stateUpdateHandler = { [weak self] state in
            guard case .cancelled = state else { return }
            // (held until then, as it says no more once it is let go of)
            old.stateUpdateHandler = nil
            self?.start()
        }
        old.cancel()
        // (one that failed may never say it was cancelled)
        Relay.queue.asyncAfter(deadline: .now() + 1) { self.start() }
    }

    /// Whether VLC would send what it asks of this device to a proxy: it takes the system's HTTP proxy for every address,
    /// this device's own among them.
    static func proxied() -> Bool {
        guard let all = CFNetworkCopySystemProxySettings()?.takeRetainedValue() as? [String: Any] else { return false }
        return all[kCFNetworkProxiesHTTPProxy as String] is String && all[kCFNetworkProxiesHTTPPort as String] is NSNumber
    }

    /// For a check: whether it is listening, its connections, and how many bytes wait in them for the player.
    static var state: (up: Bool, connections: Int, unsent: Int) {
        queue.sync {
            (shared.up, shared.connections.count, shared.connections.values.reduce(0) { $0 + $1.unsent })
        }
    }
}
