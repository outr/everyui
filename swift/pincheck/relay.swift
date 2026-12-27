import Foundation
import Network

// The checks of RelayRuntime.swift, a video on a server held to a key: what a player may ask, the addresses in a playlist
// and the one version of a file without a server, then the relay itself against server.pl, read by a player that is no
// more than a socket.

// MARK: - without a server

func addresses() {
    func path(_ text: String) -> String { RelayAddress.read(text)?.sent()?.path ?? "none" }
    func expect(_ what: String, _ got: String, _ wanted: String) { check(what, got == wanted, got + ", wanted " + wanted) }
    expect("an address's path and query", path("https://10.0.0.2:8443/a/b.mp4?x=1&y=%20z#end"), "/a/b.mp4?x=1&y=%20z")
    expect("its dots worked out", path("https://h/a/./b/../c/%2e%2E/d"), "/a/d")
    expect("dots that lead past its top", path("https://h/../../a"), "/a")
    expect("none is /", path("https://h"), "/")
    expect("escapes kept as written, and what cannot stand in one escaped", path("https://h/a%2fb c/\u{e9}"),
           "/a%2fb%20c/%C3%A9")
    expect("a backslash read as a slash", path("https://h/a\\..\\b"), "/b")
    check("only https is one", RelayAddress.read("http://h/a") == nil && RelayAddress.read("/a") == nil &&
        RelayAddress.read("https:///a") == nil)
    check("a user is no part of its origin", RelayAddress.read("https://h@Other:1/a")?.origin == "https://other:1")

    guard let base = RelayAddress.read("https://h:1/a/b/list.m3u8?t=1") else { check("a base read", false); return }
    func to(_ text: String) -> String {
        switch base.resolve(text) {
        case .address(let a): return a.text
        case .inline(let d): return "inline " + String(decoding: d, as: UTF8.self)
        case .elsewhere: return "elsewhere"
        }
    }
    expect("an address beside a playlist", to("c.ts"), "https://h:1/a/b/c.ts")
    expect("above it", to("../c.ts?u=2"), "https://h:1/a/c.ts?u=2")
    expect("from its origin's top", to("/c.ts"), "https://h:1/c.ts")
    expect("whole", to("https://H:1/c.ts"), "https://h:1/c.ts")
    expect("of a host alone", to("//other/c.ts"), "https://other/c.ts")
    expect("a query alone", to("?u=2"), "https://h:1/a/b/list.m3u8?u=2")
    expect("one with its bytes in it", to("data:text/plain;base64,aGk="), "inline hi")
    expect("not https", to("http://h:1/c.ts"), "elsewhere")
    expect("a file", to("file:///etc/hosts"), "elsewhere")
}

func asks() {
    func read(_ text: String) -> RelayAsk.Read { RelayAsk.read(Array(text.utf8)) }
    func status(_ text: String) -> Int {
        switch read(text) {
        case .more: return 0
        case .bad(let status): return status
        case .whole: return 200
        }
    }
    let good = "GET /s/f1.mp4 HTTP/1.1\r\nHost: 127.0.0.1:5\r\nRange: bytes=5-\r\n\r\n"
    check("a request read, and how much of it",
          read(good + "GET") == .whole(RelayAsk(head: false, path: "/s/f1.mp4", host: "127.0.0.1:5",
              range: RelayRange(from: 5, to: nil), keep: true), good.utf8.count))
    let bytes = Array(good.utf8)
    check("one cut short anywhere waits for more", (0..<bytes.count).allSatisfy { RelayAsk.read(Array(bytes.prefix($0))) == .more })
    if case .whole(let ask, _) = read("HEAD /a HTTP/1.1\r\nhost:h\r\nConnection: Close\r\nRange: bytes=0-9\r\n\r\n") {
        check("a HEAD, its last", ask.head && !ask.keep && ask.host == "h" && ask.range == RelayRange(from: 0, to: 9))
    } else { check("a HEAD, its last", false) }
    func with(_ line: String) -> Int { status("GET /a HTTP/1.1\r\nHost: h\r\n" + line + "\r\n\r\n") }
    check("another method", status("POST /a HTTP/1.1\r\nHost: h\r\n\r\n") == 405 &&
        status("CONNECT h:1 HTTP/1.1\r\nHost: h\r\n\r\n") == 400)
    check("another version", status("GET /a HTTP/1.0\r\nHost: h\r\n\r\n") == 505)
    check("a whole address in place of a path", status("GET http://h/a HTTP/1.1\r\nHost: h\r\n\r\n") == 400)
    check("no Host, or two", status("GET /a HTTP/1.1\r\n\r\n") == 400 && with("Host: h") == 400)
    check("a body", with("Content-Length: 1") == 400 && with("Transfer-Encoding: chunked") == 400)
    check("ranges that are not one from somewhere", ["bytes=-5", "bytes=1-2,4-5", "bytes=5-1", "bytes=a-", "lines=1-2",
        "bytes=9999999999999999999-"].allSatisfy { with("Range: " + $0) == 400 })
    check("two ranges' headers", with("Range: bytes=0-\r\nRange: bytes=1-") == 400)
    check("a line that ends in one of the two", status("GET /a HTTP/1.1\nHost: h\n\n") == 400 && with("A: b\rC: d") == 400)
    check("a line gone on, and a name with a space", with(" b") == 400 && with("A : b") == 400)
    check("a byte that is no text", with("A: b\u{0}") == 400)
    check("one too long", status("GET /" + String(repeating: "a", count: RelayAsk.most)) == 431)
    check("too many headers", with((0..<RelayAsk.headers).map { "A" + String($0) + ": b" }.joined(separator: "\r\n")) == 400)
}

func lists() {
    guard let base = RelayAddress.read("https://h/v/main.m3u8") else { check("a base read", false); return }
    var named: [String] = []
    func written(_ lines: [String], _ words: Bool = false) -> [String]? {
        named = []
        let text = RelayList.written(lines.joined(separator: "\n"), base, words) { place, kind, words in
            var to = "elsewhere"
            if case .address(let a) = place { to = a.text }
            if case .inline(let d) = place { to = "inline " + String(d.count) }
            named.append(kind.rawValue + (words ? "w " : " ") + to)
            return "r" + String(named.count)
        }
        return text?.split(separator: "\n").map(String.init)
    }
    func expect(_ what: String, _ got: [String]?, _ wanted: [String], _ names: [String]) {
        check(what, got == wanted && named == names, "\(got ?? []) \(named)")
    }
    expect("a master playlist", written(["\u{feff}#EXTM3U\r", "#EXT-X-VERSION:7\r", "# from https://h/secret",
        "#EXT-X-SESSION-DATA:DATA-ID=\"a\",URI=\"b.json\"",
        "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"One, two\",URI=\"audio.m3u8\"",
        "#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"s\",NAME=\"S\",URI=\"/words.m3u8\"",
        "#EXT-X-STREAM-INF:BANDWIDTH=1,CODECS=\"a,b\",URI=\"trap.m3u8\"", "low/v.m3u8"]),
        ["#EXTM3U", "#EXT-X-VERSION:7", "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"One, two\",URI=\"r1\"",
         "#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"s\",NAME=\"S\",URI=\"r2\"", "#EXT-X-STREAM-INF:BANDWIDTH=1,CODECS=\"a,b\"",
         "r3"],
        ["l https://h/v/audio.m3u8", "lw https://h/words.m3u8", "l https://h/v/low/v.m3u8"])
    expect("segments with a key, a map and parts of files", written(["#EXTM3U", "#EXT-X-TARGETDURATION:4",
        "#EXT-X-KEY:METHOD=AES-128,URI=\"k.bin\",IV=0x1", "#EXT-X-MAP:URI=\"i.mp4\",BYTERANGE=\"10@0\"",
        "#EXTINF:4.0,a title https://h/x", "#EXT-X-BYTERANGE:20@10", "a.mp4",
        "#EXT-X-KEY:METHOD=AES-128,URI=\"data:;base64,aGk=\"", "#EXTINF:4,", "https://other/b.mp4", "#EXT-X-ENDLIST"]),
        ["#EXTM3U", "#EXT-X-TARGETDURATION:4", "#EXT-X-KEY:METHOD=AES-128,URI=\"r1\",IV=0x1",
         "#EXT-X-MAP:URI=\"r2\",BYTERANGE=\"10@0\"", "#EXTINF:4.0,", "#EXT-X-BYTERANGE:20@10", "r3",
         "#EXT-X-KEY:METHOD=AES-128,URI=\"r4\"", "#EXTINF:4,", "r5", "#EXT-X-ENDLIST"],
        ["p https://h/v/k.bin", "p https://h/v/i.mp4", "p https://h/v/a.mp4", "p inline 2", "p https://other/b.mp4"])
    expect("a playlist of captions", written(["#EXTM3U", "#EXTINF:4,", "a.vtt"], true), ["#EXTM3U", "#EXTINF:4,", "r1"],
           ["pw https://h/v/a.vtt"])
    check("one that does not begin as one, and a tag that cannot be read", written(["a.ts"]) == nil &&
        written(["#EXTM3U", "#EXT-X-KEY:URI=\"a"]) == nil && written([]) == nil)
    check("no more addresses than it may name",
          written(["#EXTM3U"] + Array(repeating: "a.ts", count: RelayList.mostNames + 2)) == nil)
    func look(_ text: String) -> RelayList.Look { RelayList.look(Data(text.utf8)) }
    check("what a file begins with", ["#EXTM3U\n", "\u{feff}#EXTM3U"].allSatisfy { look($0) == .list } &&
        ["<?xml", " \n<MPD>", "  "].allSatisfy { look($0) == .manifest } && look("\u{0}\u{0}\u{0} ftyp") == .file)
}

func versions() {
    func answer(_ status: Int, _ headers: [String: String]) -> HTTPURLResponse {
        HTTPURLResponse(url: URL(string: "https://h/a")!, statusCode: status, httpVersion: "HTTP/1.1", headerFields: headers)!
    }
    func part(_ tag: String, _ range: String) -> HTTPURLResponse { answer(206, ["ETag": tag, "Content-Range": range]) }
    let from = RelayRange(from: 5, to: nil)
    func begun(_ scoped: Bool = false) -> RelayVersion {
        let v = RelayVersion(scoped)
        _ = v.takes(RelayRange(from: 0, to: nil), part("\"a\"", "bytes 0-9/10"))
        return v
    }
    check("a file's first answer says its version", begun().tag == "\"a\"" && !begun(true).spent)
    check("a part of the same", begun().takes(from, part("\"a\"", "bytes 5-9/10")))
    let other = begun()
    check("another ETag is another version, for good", !other.takes(from, part("\"b\"", "bytes 5-9/10")) && other.spent &&
        !other.takes(from, part("\"a\"", "bytes 5-9/10")))
    check("no ETag any more", !begun().takes(from, answer(206, ["Content-Range": "bytes 5-9/10"])))
    check("another length", !begun().takes(from, part("\"a\"", "bytes 5-10/11")))
    check("a part from elsewhere", !begun().takes(from, part("\"a\"", "bytes 4-9/10")))
    check("a 412", !begun().takes(from, answer(412, [:])))
    check("nothing past its end, while it is as long", begun().takes(from, answer(416, ["Content-Range": "bytes */10"])) &&
        !begun().takes(from, answer(416, ["Content-Range": "bytes */11"])))
    check("a server's failure is no other version", begun().takes(from, answer(503, [:])))
    let weak = RelayVersion(false), scoped = RelayVersion(true)
    let faint = answer(200, ["ETag": "W/\"a\"", "Content-Length": "10"])
    check("a weak ETag tells nothing: once alone by a source kept to its paths", weak.takes(nil, faint) && !weak.spent &&
        scoped.takes(nil, faint) && scoped.spent)
}

// MARK: - against server.pl

/// A player's connection to the relay, read as fast or as slowly as a check likes.
final class Player {
    private let link: NWConnection
    private(set) var got = Data()
    private(set) var ended = false
    private var reading = false

    init(_ port: UInt16) {
        link = NWConnection(host: .ipv4(.loopback), port: NWEndpoint.Port(rawValue: port)!, using: .tcp)
        link.start(queue: .main)
    }

    func say(_ text: String) { link.send(content: Data(text.utf8), completion: .contentProcessed { _ in }) }

    /// All that comes, from now on.
    func read() {
        if reading || ended { return }
        reading = true
        link.receive(minimumIncompleteLength: 1, maximumLength: 1 << 18) { [weak self] data, _, ended, error in
            guard let self = self else { return }
            self.reading = false
            if let data = data { self.got.append(data) }
            if ended || error != nil { self.ended = true } else { self.read() }
        }
    }

    func close() { link.cancel() }
}

/// What the relay answered: its status, its head and its body.
struct Answered {
    var status = 0
    var head = ""
    var body = Data()

    init(_ got: Data) {
        guard let end = got.range(of: Data("\r\n\r\n".utf8)) else { return }
        head = String(decoding: got[..<end.lowerBound], as: UTF8.self)
        status = Int(head.split(separator: " ").dropFirst().first ?? "") ?? 0
        body = Data(got[end.upperBound...])
    }
    var text: String { String(decoding: body, as: UTF8.self) }
    func says(_ line: String) -> Bool { head.components(separatedBy: "\r\n").contains(line) }
}

/// A source opened through the relay as a player's is, and what it was told.
final class Opened {
    let session: RelaySession
    private(set) var base = ""
    private(set) var over: [String] = []
    private(set) var captions: [String] = []

    init(_ source: RelaySource, _ servers: [PinnedServer]) {
        session = RelaySession(source) { text, _ in
            // (each origin's port follows its last colon, so none begins another)
            servers.first { text.hasPrefix($0.line.address + "/") }.map { PinPlace.server($0) } ?? .free
        }
        session.heard = { [weak self] news in
            switch news {
            case .over(let why): self?.over.append(why.words)
            case .captions(let why): self?.captions.append(why.words)
            case .moved: self?.over.append("moved")
            }
        }
        session.open { [weak self] base in self?.base = base ?? "none" }
        until(5) { !self.base.isEmpty }
    }

    static func name(_ way: RelaySession.Way?) -> String {
        if case .relayed(let name)? = way { return name }
        return "none"
    }
    var film: String { base + Opened.name(session.film) }
    var caption: String { base + Opened.name(session.captions.first) }
    var port: UInt16 { UInt16(URL(string: base)?.port ?? 0) }

    /// A connection that has asked for `address`, and reads nothing yet.
    func ask(_ address: String, _ lines: [String] = [], _ method: String = "GET", _ host: String? = nil) -> Player {
        let player = Player(port)
        let path = URL(string: address)?.path ?? "/"
        player.say(([method + " " + path + " HTTP/1.1", "Host: " + (host ?? "127.0.0.1:" + String(port))] + lines)
            .joined(separator: "\r\n") + "\r\n\r\n")
        return player
    }

    /// The whole answer, its connection closed after it.
    func get(_ address: String, _ lines: [String] = [], _ method: String = "GET", _ host: String? = nil) -> Answered {
        let player = ask(address, lines + ["Connection: close"], method, host)
        player.read()
        until(30) { player.ended }
        player.close()
        return Answered(player.got)
    }
}

/// `count` bytes from `from` on of the files server.pl makes up.
func made(_ from: Int, _ count: Int) -> Data {
    let block = Data((0..<251).map { UInt8($0) })
    var all = Data(capacity: count + 502)
    while all.count < count + 251 { all.append(block) }
    return Data(all.dropFirst(from % 251).prefix(count))
}

func relayed(_ ours: String, _ at: String, _ elsewhere: String, _ log: String, _ otherLog: String) {
    let pin = key(ours), origin = "https://127.0.0.1:" + at
    var renewed = 0
    let line = server(at, [pin], false, "", { 0 }, { "old" }, { done in
        renewed += 1
        done([(name: "Authorization", value: "new")])
    })
    let servers = [line, server(elsewhere, [pin])]
    func open(_ path: String, _ change: (inout RelaySource) -> Void = { _ in }) -> Opened {
        var source = RelaySource(film: path.hasPrefix("/") ? origin + path : path)
        change(&source)
        return Opened(source, servers)
    }
    /// What the server has heard since `mark` lines.
    func heard(_ mark: Int) -> [String] { Array(lines(log).dropFirst(mark)) }
    var mark = lines(log).count

    // --- a file
    let big = open("/big.mp4")
    let size = 16 << 20
    check("a source on a pinned origin is relayed", big.session.relayed && big.base.hasPrefix("http://127.0.0.1:"))
    let free = open("https://other.invalid/a.mp4")
    check("and one that is on none is not", !free.session.relayed)
    free.session.end()
    var got = big.get(big.film)
    check("a file larger than what may wait", got.status == 200 && got.body == made(0, size) &&
        got.says("Content-Length: " + String(size)), got.head + " " + String(got.body.count))
    check("asked for with the origin's headers", heard(mark).first == "/big.mp4 old", heard(mark).joined(separator: " | "))
    mark = lines(log).count
    got = big.get(big.film, ["Range: bytes=1000000-1000999"])
    check("a part of it", got.status == 206 && got.body == made(1_000_000, 1000) &&
        got.says("Content-Range: bytes 1000000-1000999/" + String(size)), got.head)
    check("and that as the same version", heard(mark) == ["/big.mp4 old range=bytes=1000000-1000999 match=\"one\""],
          heard(mark).joined(separator: " | "))
    got = big.get(big.film, ["Range: bytes=" + String(size) + "-"])
    check("nothing past its end, and that is no failure", got.status == 416 && big.over.isEmpty, got.head)
    got = big.get(big.film, [], "HEAD")
    check("a HEAD", got.status == 200 && got.body.isEmpty && got.says("Content-Length: " + String(size)), got.head)
    let twice = big.ask(big.film, ["Range: bytes=0-9"])
    twice.read()
    until(10) { Answered(twice.got).body.count == 10 }
    let first = twice.got.count
    twice.say("GET " + (URL(string: big.film)?.path ?? "") + " HTTP/1.1\r\nHost: 127.0.0.1:" + String(big.port) +
        "\r\nRange: bytes=10-19\r\n\r\n")
    until(10) { Answered(Data(twice.got.dropFirst(first))).body.count == 10 }
    check("two on one connection", !twice.ended && Answered(Data(twice.got.dropFirst(first))).body == made(10, 10))
    twice.close()

    // --- what is not there
    let secret = big.base.split(separator: "/").last.map(String.init) ?? ""
    let nowhere = "http://127.0.0.1:" + String(big.port) + "/"
    mark = lines(log).count
    let none = [big.get(nowhere + String(repeating: "0", count: secret.count) + "/" + Opened.name(big.session.film)),
                big.get(big.base + "f99.mp4"), big.get(nowhere), big.get(big.film, [], "GET", "localhost:" + String(big.port)),
                big.get(big.film, [], "GET", "127.0.0.1")]
    check("a secret of 192 bits", secret.count == 48)
    check("another secret, name or Host is not there, and all alike", none.allSatisfy {
        $0.status == 404 && $0.body.isEmpty && $0.head == none[0].head
    }, none.map { String($0.status) }.joined(separator: " "))
    let other = open("/drop.mp4")
    check("each source has a secret of its own", other.base != big.base)
    check("and the server heard nothing of it", heard(mark).isEmpty, heard(mark).joined(separator: " | "))

    // --- a server that drops it, and a version that is not the same
    mark = lines(log).count
    got = other.get(other.film)
    check("a file dropped part of the way gone on with", got.body == made(0, 2_000_000) && other.over.isEmpty,
          got.head + " " + String(got.body.count))
    check("as the same version, from where it was", heard(mark).count == 2 && heard(mark).last?.hasSuffix(" match=\"one\"") == true,
          heard(mark).joined(separator: " | "))
    other.session.end()
    let weak = open("/weak.mp4")
    got = weak.get(weak.film)
    check("one with no version cut short, and not ended", got.body.count <= 300_000 && !got.body.isEmpty &&
        got.body == made(0, got.body.count) && weak.over.isEmpty, String(got.body.count) + " " + weak.over.joined())
    weak.session.end()
    let changed = open("/changed.mp4")
    got = changed.get(changed.film)
    until(5) { !changed.over.isEmpty }
    check("another version ends it", changed.over == [PinRefusal.changed.words] && got.body.count <= 300_000,
          changed.over.joined(separator: " | "))
    let once = open("/drop.mp4") { $0.retries = false }
    mark = lines(log).count
    got = once.get(once.film)
    until(5) { !once.over.isEmpty }
    check("with no retries the first failure ends it", once.over.count == 1 && heard(mark).count == 1,
          once.over.joined(separator: " | "))

    // --- refused
    renewed = 0
    mark = lines(log).count
    let locked = open("/locked")
    got = locked.get(locked.film)
    until(5) { !locked.over.isEmpty }
    until(0.5) { false }
    check("a 401 ends it, told once, asked once, with no new headers asked for",
          locked.over == ["answered with status 401"] && renewed == 0 && heard(mark) == ["/locked old"],
          locked.over.joined(separator: " | ") + "; " + heard(mark).joined(separator: " | "))
    mark = lines(log).count
    let away = open("/away")
    _ = away.get(away.film)
    until(5) { !away.over.isEmpty }
    check("a redirect ends it, not followed", away.over == [PinRefusal.redirect.words] && heard(mark) == ["/away old"],
          away.over.joined(separator: " | "))
    let wrong = open("https://127.0.0.1:" + elsewhere + "/big.mp4")
    _ = wrong.get(wrong.film)
    until(5) { !wrong.over.isEmpty }
    check("another key ends it", wrong.over == [PinRefusal.key.words] && lines(otherLog).isEmpty,
          wrong.over.joined(separator: " | "))
    let manifest = open("/manifest.mp4")
    _ = manifest.get(manifest.film)
    until(5) { !manifest.over.isEmpty }
    check("a list of addresses that is no HLS is not handed on", manifest.over.count == 1)

    // --- headers
    mark = lines(log).count
    let own = open("/big.mp4") { $0.headers = [(name: "authorization", value: "new")] }
    _ = own.get(own.film, ["Range: bytes=0-9"])
    check("its own header in place of the origin's", heard(mark) == ["/big.mp4 new range=bytes=0-9"],
          heard(mark).joined(separator: " | "))
    own.session.end()
    mark = lines(log).count
    let alone = open("/big.mp4") { $0.reaches = { _ in true } }
    _ = alone.get(alone.film, ["Range: bytes=0-9"])
    check("kept to its paths, none of the origin's", heard(mark) == ["/big.mp4 none range=bytes=0-9"],
          heard(mark).joined(separator: " | "))
    alone.session.end()

    // --- playlists
    func named(_ text: String) -> [String] { text.split(separator: "\n").map(String.init).filter { !$0.hasPrefix("#") } }
    func quoted(_ text: String, _ tag: String) -> String {
        let line = text.split(separator: "\n").first { $0.hasPrefix("#" + tag) } ?? ""
        return line.range(of: "URI=\"").map { String(line[$0.upperBound...].prefix { $0 != "\"" }) } ?? ""
    }
    let hls = open("/hls/master.m3u8")
    mark = lines(log).count
    let master = hls.get(hls.film)
    check("a master playlist, every address the relay's", master.status == 200 && !master.text.contains("low/") &&
        !master.text.contains(origin) && named(master.text).allSatisfy { $0.hasPrefix(hls.base) }, master.text)
    let media = hls.get(named(master.text).first ?? "")
    let segments = named(media.text)
    check("a stream's playlist", segments.count == 2 && segments.allSatisfy { $0.hasPrefix(hls.base) }, media.text)
    let bodies = ([quoted(media.text, "EXT-X-MAP")] + segments).map { hls.get($0).text }
    check("its map and its segments", bodies == ["/hls/init.m4s old", "/hls/low/a.m4s?x=1 old", "/hls/low/b.m4s old"],
          bodies.joined(separator: " | "))
    check("a key written in it", hls.get(quoted(media.text, "EXT-X-KEY")).text == "0123456789abcdef")
    let again = hls.get(named(master.text).first ?? "")
    check("read again, asked for again, under the same names", again.text == media.text &&
        heard(mark).filter { $0 == "/hls/low/media.m3u8?v=1 old" }.count == 2, heard(mark).joined(separator: " | "))
    check("a playlist that is played ends nothing", hls.over.isEmpty, hls.over.joined(separator: " | "))
    hls.session.end()
    let alike = open("/hls/named-alike.mp4")
    got = alike.get(alike.film)
    check("a playlist under a film's name", named(got.text).count == 2 && named(got.text).allSatisfy { $0.hasPrefix(alike.base) },
          got.text)
    alike.session.end()
    mark = lines(log).count
    let astray = open("/hls/astray.m3u8")
    got = astray.get(astray.film)
    _ = astray.get(named(got.text).first ?? "")
    until(5) { !astray.over.isEmpty }
    check("a segment on another origin ends it, not asked for", astray.over == [RelayEnd.refused(.origin).words] &&
        heard(mark) == ["/hls/astray.m3u8 old"], astray.over.joined(separator: " | "))

    // --- paths
    var judged: [String] = []
    mark = lines(log).count
    let kept = open("/hls/master.m3u8") {
        $0.reaches = { path in
            judged.append(path)
            return path.hasPrefix("/hls/master")
        }
    }
    got = kept.get(kept.film)
    _ = kept.get(named(got.text).first ?? "")
    until(5) { !kept.over.isEmpty }
    check("a path it may not ask for ends it, unsent", kept.over == [PinRefusal.path.words] &&
        judged == ["/hls/master.m3u8", "/hls/low/media.m3u8?v=1"] && heard(mark) == ["/hls/master.m3u8 none"],
          kept.over.joined(separator: " | ") + "; " + judged.joined(separator: " "))

    // --- captions
    let titled = open("/big.mp4") { $0.captions = [origin + "/locked", origin + "/words.vtt"] }
    got = titled.get(titled.caption)
    until(5) { !titled.captions.isEmpty }
    check("captions refused, and the film goes on", titled.captions == ["answered with status 401"] && titled.over.isEmpty &&
        got.status == 404 && titled.get(titled.film, ["Range: bytes=0-9"]).body == made(0, 10),
          titled.captions.joined(separator: " | ") + titled.over.joined(separator: " | "))
    check("captions had", titled.get(titled.base + Opened.name(titled.session.captions.last)).text == "/words.vtt old")
    titled.session.end()

    // --- a player that reads slowly, and one that is gone
    let endless = open("/endless.mp4")
    let slow = endless.ask(endless.film)
    until(10) { Relay.state.unsent >= RelayConnection.high }
    until(2) { false }
    let waits = Relay.state.unsent
    check("no more kept for a slow player than may wait", waits >= RelayConnection.low && waits < 8 << 20, String(waits))
    slow.read()
    until(20) { slow.got.count > 8 << 20 }
    check("and more as it reads", Answered(slow.got).body.prefix(8 << 20) == made(0, 8 << 20), String(slow.got.count))
    endless.session.end()
    until(10) { slow.ended && lines(log).contains { $0.hasPrefix("closed /endless.mp4 ") } }

    check("ended with its source, at the server too", slow.ended, "still open")
    let sent = lines(log).last { $0.hasPrefix("closed /endless.mp4 ") }.flatMap { Int($0.split(separator: " ").last ?? "") }
    check("the server held, not read ahead of the player", sent.map { $0 < slow.got.count + (64 << 20) } ?? false,
          "it sent " + (sent.map { String($0) } ?? "all") + ", the player read " + String(slow.got.count))

    let port = big.port
    big.session.end()
    let state = Relay.state
    check("no source, no listener and no connections", !state.up && state.connections == 0, String(state.connections))
    let late = Player(port)
    late.say("GET / HTTP/1.1\r\nHost: 127.0.0.1:" + String(port) + "\r\n\r\n")
    late.read()
    until(2) { late.ended }
    check("and nothing answers there", late.got.isEmpty)
    late.close()
    check("no cookie, no Origin, no header twice", !lines(log).contains { $0.hasSuffix("cookie") || $0.hasSuffix("origin") ||
        $0.hasSuffix("twice") })
}
