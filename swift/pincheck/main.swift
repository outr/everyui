import CryptoKit
import Foundation

// The checks of PinRuntime.swift (servers held to a key), RelayRuntime.swift (a video on one; relay.swift here) and
// SealRuntime.swift (what is kept sealed), compiled with those three alone and run in the simulator by
// tools/tvos-mac-check.sh, with no app and no window:
//
//   pincheck <certs.txt>                       the certificate reader, the trust, the headers, the refresh, the records,
//                                              what a player may ask, the addresses in a playlist, a file's one version
//   pincheck live <ours> <other> <port> <port> <log> <log>
//                                              the sessions, against two of server.pl: one with the certificate <ours>
//                                              (DER) and one with <other>, what each heard in its log
//   pincheck relay <the same>                  the relay, against the same two
//   pincheck ats <ours> <port>                 one call, said as a note: whether App Transport Security let it through
//
// "ok <what>" or "FAILED <what>: <why>" a check, "note <what>" where there is nothing to pass.

setvbuf(stdout, nil, _IOLBF, 0)
var failures = 0

func check(_ what: String, _ good: Bool, _ why: @autoclosure () -> String = "") {
    if good { print("ok     pin: " + what) }
    else {
        failures += 1
        print("FAILED pin: " + what + (why().isEmpty ? "" : ": " + why()))
    }
}

/// The main queue let run until `done`, or for `seconds`.
@discardableResult
func until(_ seconds: Double, _ done: () -> Bool) -> Bool {
    let end = Date().addingTimeInterval(seconds)
    while !done() && Date() < end { RunLoop.main.run(until: Date().addingTimeInterval(0.02)) }
    return done()
}

func finish() -> Never {
    print("pincheck: " + String(failures) + " failed")
    exit(failures == 0 ? 0 : 1)
}

/// Bytes in base64 as it is written in a list of keys: base64url, not padded.
func plainKey(_ d: Data) -> String {
    d.base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_")
        .replacingOccurrences(of: "=", with: "")
}

func said(_ outcome: PinOutcome?) -> String {
    guard let outcome = outcome else { return "nothing" }
    switch outcome {
    case .answered(let response, let data): return String(response.statusCode) + " " + String(decoding: data, as: UTF8.self)
    case .refused(let why): return "refused: " + why.words
    case .failed(let why): return "failed: " + why
    }
}

// MARK: - without a server

func reading(_ path: String) {
    guard let text = try? String(contentsOfFile: path, encoding: .utf8) else {
        check("the certificates read", false, path)
        return
    }
    var leaves: [String: PinLeaf] = [:]
    var pins: [String: String] = [:]
    var unread: [String] = []
    var wrongKey: [String] = []
    var whole = true
    for line in text.split(separator: "\n") {
        let f = line.split(separator: " ").map(String.init)
        guard f.count == 3, let der = Data(base64Encoded: f[2]) else { unread.append(String(line.prefix(20))); continue }
        pins[f[0]] = f[1]
        guard let leaf = PinLeaf(der), leaf.says != nil else { unread.append(f[0]); continue }
        leaves[f[0]] = leaf
        if leaf.key.base64EncodedString() != f[1] { wrongKey.append(f[0]) }
        // cut short anywhere, or with something after it, it is no certificate
        for n in 0..<der.count where PinLeaf(Data(der.prefix(n))) != nil { whole = false }
        if PinLeaf(der + Data([0])) != nil { whole = false }
        // one byte changed anywhere may still be read, and must not end the app
        for i in 0..<der.count {
            var changed = der
            changed[i] ^= 0xff
            _ = PinLeaf(changed)
        }
    }
    check("every certificate read (" + String(leaves.count) + ")", unread.isEmpty && leaves.count >= 20,
          unread.joined(separator: ", "))
    check("its key's SHA-256 is openssl's (EC, Ed25519 and RSA)", wrongKey.isEmpty, wrongKey.joined(separator: ", "))
    check("one cut short, or with more after it, is none", whole)
    check("no bytes, and bytes that are no certificate, are none",
          PinLeaf(Data()) == nil && PinLeaf(Data([0x30, 0x80, 0, 0])) == nil && PinLeaf(Data(repeating: 0x30, count: 64)) == nil)

    let home = "192.168.1.20"
    // the middle of 2026
    let now = 1_782_000_000.0
    let pin = pins["ec256"] ?? ""
    func refusal(_ name: String, _ literal: String? = "192.168.1.20", _ at: Double = 1_782_000_000.0,
                 _ keys: [String]? = nil) -> PinRefusal? {
        PinTrust(keys ?? [pins[name] ?? ""], literal, { at }).refusal(leaves[name])
    }
    func expect(_ what: String, _ got: PinRefusal?, _ wanted: PinRefusal?) {
        check(what, got == wanted, "said " + (got?.words ?? "taken") + ", wanted " + (wanted?.words ?? "taken"))
    }

    func span(_ name: String) -> [Double] { leaves[name]?.says.map { [$0.begins, $0.ends] } ?? [] }
    check("dates of both kinds, a leap day among them",
          span("ec256") == [1_767_225_600, 3_786_912_000] && span("until2049").last == 2_524_607_999 &&
            span("expired") == [1_577_836_800, 1_614_602_096] && span("future").first == 3_476_433_600,
          "\(span("ec256")) \(span("until2049")) \(span("expired")) \(span("future"))")

    for name in ["ec256", "ec384", "ed25519", "rsa2048", "rsa3072", "rsa4096", "until2049", "not-authority", "two-ips",
                 "client-and-server", "no-use"] {
        expect("strict: " + name + " taken", refusal(name), nil)
    }
    expect("strict: one renewed with the same key taken", refusal("renewed", home, now, [pin]), nil)
    expect("strict: expired", refusal("expired"), .expired)
    expect("strict: not valid yet", refusal("future"), .notYetValid)
    expect("strict: an authority's", refusal("authority"), .notServer)
    expect("strict: a client's", refusal("client"), .notServer)
    expect("strict: for another address", refusal("wrong-ip"), .wrongAddress)
    expect("strict: the address as a DNS name alone", refusal("named-alike"), .wrongAddress)
    expect("strict: for no address", refusal("no-names"), .wrongAddress)
    expect("strict: with no address to hold it to", refusal("ec256", ""), .wrongAddress)
    // as OriginAddress.literal writes one, its eight groups said
    expect("strict: an IPv6 address", refusal("ipv6", "fe80:0:0:0:0:0:0:1"), nil)
    expect("strict: another IPv6 address", refusal("ipv6", "fe80:0:0:0:0:0:0:2"), .wrongAddress)
    if let says = leaves["ec256"]?.says {
        expect("strict: its first second", refusal("ec256", home, says.begins), nil)
        expect("strict: the second before", refusal("ec256", home, says.begins - 1), .notYetValid)
        expect("strict: its last second", refusal("ec256", home, says.ends), nil)
        expect("strict: the second after", refusal("ec256", home, says.ends + 1), .expired)
    }
    for name in ["expired", "future", "authority", "client", "wrong-ip", "no-names"] {
        expect("not strict: " + name + " taken by its key", refusal(name, nil), nil)
    }
    let another = pins["ec384"] ?? ""
    expect("another key", refusal("ec256", home, now, [another]), .key)
    expect("another key, said before what else is wrong", refusal("expired", home, now, [another]), .key)
    expect("one of two keys", refusal("ec256", home, now, [another, pin]), nil)
    expect("no keys", refusal("ec256", nil, now, []), .key)
    expect("no certificate", PinTrust([pin], nil).refusal(nil), .key)
    expect("a key of a list that cannot be read", refusal("ec256", nil, now, [pin, "not a key"]), .key)
    let bytes = Data(base64Encoded: pin) ?? Data()
    check("a key in base64 or base64url, padded or not",
          [pin, plainKey(bytes), " " + pin + "\n", plainKey(bytes) + "="].allSatisfy { PinTrust.read([$0]) == [bytes] })
    check("a key of another length is none", PinTrust.read([Data(bytes.prefix(31)).base64EncodedString()]).isEmpty)
}

func headers() {
    let origin: PinHeaders = [(name: "Authorization", value: "a"), (name: "X-Kind", value: "tv")]
    let own: PinHeaders = [(name: "AUTHORIZATION", value: "b"), (name: "Accept", value: "c")]
    let sent = PinHeaderRule.dressed(own, origin).map { $0.name + "=" + $0.value }
    check("a call's own header in place of the origin's, whatever its case",
          sent == ["AUTHORIZATION=b", "Accept=c", "X-Kind=tv"], sent.joined(separator: " "))
    check("the origin's alone where the call has none", PinHeaderRule.dressed([], origin).count == 2)
    func can(_ name: String, _ value: String) -> Bool { PinHeaderRule.sendable([(name: name, value: value)]) }
    check("a header that would end its line, or is not ASCII, is not sent",
          can("A", "b c\td") && !can("A", "b\r\nC: d") && !can("A", "b\n") && !can("A: b", "c") && !can("", "b") &&
            !can("A b", "c") && !can("A", "\u{e9}") && !can("A", "\u{0}"))
}

func refreshing() {
    var asked = 0
    var answer: ((PinHeaders?) -> Void)? = nil
    let r = PinRefresh(0.4) { done in
        asked += 1
        answer = done
    }
    var heard: [String] = []
    func tell(_ who: String) -> (PinHeaders?) -> Void { { h in heard.append(who + (h?.first?.value ?? "-")) } }
    let before = r.mark
    r.after(before, tell("a"))
    r.after(before, tell("b"))
    check("asked once for two refused together", asked == 1 && heard.isEmpty)
    answer?([(name: "Authorization", value: "1")])
    answer?([(name: "Authorization", value: "2")])
    check("both told the first answer, once", heard == ["a1", "b1"], heard.joined(separator: " "))
    r.after(before, tell("c"))
    check("one sent before it was answered takes that answer", asked == 1 && heard.last == "c1")
    r.after(r.mark, tell("d"))
    check("one sent after it asks again", asked == 2 && heard.count == 3)
    until(3) { heard.count == 4 }
    check("no answer in time is none", heard.last == "d-", heard.joined(separator: " "))
    answer?([(name: "Authorization", value: "3")])
    check("one that comes too late is not heard", heard.count == 4)
}

func sealing() {
    let key = SymmetricKey(size: .bits256), other = SymmetricKey(size: .bits256)
    let plain = Data("what is sealed".utf8)
    guard let box = try? Sealing.seal(key, plain), let again = try? Sealing.seal(key, plain) else {
        check("bytes sealed", false)
        return
    }
    check("the nonce, the bytes and the tag", box.count == plain.count + 28)
    check("never the same twice", box != again)
    check("opened under its key", Sealing.open(key, box) == plain)
    check("no bytes sealed, and opened", (try? Sealing.seal(key, Data())).flatMap { Sealing.open(key, $0) } == Data())
    check("not under another", Sealing.open(other, box) == nil)
    var opened = 0
    for i in 0..<box.count {
        var changed = box
        changed[i] ^= 1
        if Sealing.open(key, changed) != nil { opened += 1 }
    }
    check("not with any byte changed", opened == 0)
    check("not cut short", (0..<box.count).allSatisfy { Sealing.open(key, Data(box.prefix($0))) == nil })
    let status = SealKeys.usable()
    print("note   pin: the Keychain answers a program that is no app with " + String(status) + " (the app's own: demo=sealed)")
}

func records() {
    let files = FileManager.default
    let root = files.temporaryDirectory.appendingPathComponent("pincheck-" + UUID().uuidString, isDirectory: true)
    let suite = "everyui.pincheck." + UUID().uuidString
    guard let defaults = UserDefaults(suiteName: suite) else { check("defaults of its own", false); return }
    defer {
        try? files.removeItem(at: root)
        defaults.removePersistentDomain(forName: suite)
    }
    func filed(_ store: String) -> [String] {
        ((try? files.contentsOfDirectory(atPath: root.appendingPathComponent(store).path)) ?? []).sorted()
    }
    let little = Data(repeating: 1, count: 100), large = Data(repeating: 2, count: SealFiles.most + 1)
    do {
        let plain = SealFiles(root, nil)
        try plain.put("a", "one", little)
        try plain.put("a", "one", large)
        try plain.put("a", "two", little)
        try plain.put("b", "one", little)
        check("a record written over", try plain.get("a", "one") == large)
        check("a store's ids are its own", try plain.ids("a").sorted() == ["one", "two"])
        check("nothing beside the records", filed("a") == ["one", "two"], filed("a").joined(separator: " "))
        check("none where there is none", try plain.get("a", "three") == nil)
        try plain.delete("a", "one")
        try plain.delete("a", "one")
        check("deleted, and again", try plain.get("a", "one") == nil && plain.ids("a") == ["two"])
        try plain.clear("a")
        check("one store cleared, not another", try plain.ids("a").isEmpty && plain.ids("b") == ["one"])
        // what a write cut short leaves
        try little.write(to: root.appendingPathComponent("b/.one.left.tmp"))
        let after = SealFiles(root, nil)
        check("a write cut short swept away", try after.ids("b") == ["one"] && filed("b") == ["one"])
        // another store of the same defaults, as an Apple TV's are
        let tv = SealFiles(root, defaults)
        try tv.put("t", "r", little)
        check("a small one kept in the defaults", try filed("t").isEmpty && tv.get("t", "r") == little && tv.ids("t") == ["r"])
        try tv.put("t", "r", large)
        check("grown, a file alone", try filed("t") == ["r"] && tv.get("t", "r") == large && tv.ids("t") == ["r"])
        try tv.put("t", "r", little)
        check("small again, the defaults alone", try filed("t").isEmpty && tv.get("t", "r") == little)
        let full = Data(repeating: 3, count: SealFiles.most)
        let room = SealFiles.together / SealFiles.most
        for i in 0..<room { try tv.put("u", String(i), full) }
        // (with the little one there, the last of them has no room)
        check("no more in the defaults than they may hold", filed("u") == [String(room - 1)], filed("u").joined(separator: " "))
        check("every one of them listed and read", try tv.ids("u").count == room &&
            (0..<room).allSatisfy { try tv.get("u", String($0)) == full })
        try tv.clear("u")
        check("cleared from both", try tv.ids("u").isEmpty && filed("u").isEmpty && tv.ids("t") == ["r"])
        try tv.delete("t", "r")
        check("deleted from the defaults", try tv.get("t", "r") == nil)
    } catch let e as SealProblem { check("the records kept", false, e.words) }
    catch { check("the records kept", false, error.localizedDescription) }
}

// MARK: - against server.pl

func key(_ path: String) -> String {
    guard let der = FileManager.default.contents(atPath: path), let leaf = PinLeaf(der) else {
        check("the server's certificate read", false, path)
        finish()
    }
    return plainKey(leaf.key)
}

/// A server of the app's list at `port`, its headers the word `auth` gives.
func server(_ port: String, _ keys: [String], _ strict: Bool = false, _ literal: String = "127.0.0.1",
            _ clock: @escaping () -> Double = { Date().timeIntervalSince1970 }, _ auth: @escaping () -> String = { "old" },
            _ renew: @escaping (@escaping (PinHeaders?) -> Void) -> Void = { $0(nil) }) -> PinnedServer {
    PinnedServer(PinnedLine("https://127.0.0.1:" + port, keys, strict, literal, clock), PinRefresh(5, renew)) {
        [(name: "Authorization", value: auth())]
    }
}

func request(_ port: String, _ path: String) -> URLRequest {
    var r = URLRequest(url: URL(string: "https://127.0.0.1:" + port + path)!)
    r.timeoutInterval = 10
    return r
}

func call(_ s: PinnedServer, _ port: String, _ path: String, _ own: PinHeaders = []) -> PinOutcome? {
    var came: PinOutcome? = nil
    s.ask(request(port, path), own) { came = $0 }
    until(15) { came != nil }
    return came
}

func isRefused(_ outcome: PinOutcome?, _ why: PinRefusal) -> Bool {
    if case .refused(let said)? = outcome { return said == why }
    return false
}

func lines(_ log: String) -> [String] {
    ((try? String(contentsOfFile: log, encoding: .utf8)) ?? "").split(separator: "\n").map(String.init)
}

/// The sockets' own delegate, as the app's is (UniversalRuntime.swift's SocketDelegate).
final class Listener: NSObject, URLSessionWebSocketDelegate {
    var opened = 0
    var ended = 0
    func urlSession(_ session: URLSession, webSocketTask: URLSessionWebSocketTask, didOpenWithProtocol protocol: String?) {
        opened += 1
    }
    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) { ended += 1 }
}

func live(_ ours: String, _ other: String, _ at: String, _ elsewhere: String, _ log: String, _ otherLog: String) {
    let pin = key(ours), otherPin = key(other)

    let plain = server(at, [pin])
    var got = call(plain, at, "/ok")
    check("a call to a server with a pinned key, with the origin's headers", said(got) == "200 /ok old", said(got))
    got = call(plain, at, "/ok", [(name: "authorization", value: "new")])
    check("its own header in place of the origin's", said(got) == "200 /ok new", said(got))
    // the server set a cookie in both answers: its line would say one came back
    check("no cookie, no Origin, no header twice", !lines(log).contains { $0.hasSuffix("cookie") || $0.hasSuffix("origin") ||
        $0.hasSuffix("twice") }, lines(log).joined(separator: " | "))
    got = call(plain, at, "/away")
    check("a redirect is the answer, not followed", said(got) == "302 " && !lines(log).contains { $0.hasPrefix("/landed") },
          said(got))
    got = call(plain, at, "/locked")
    check("a 401 with nothing new stands", said(got) == "401 no", said(got))

    // three refused together, asked for new headers once
    var word = "old", asked = 0
    let renewing = server(at, [pin], false, "", { 0 }, { word }, { done in
        asked += 1
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.2) {
            word = "new"
            done([(name: "Authorization", value: "new")])
        }
    })
    var together: [String] = []
    for _ in 0..<3 { renewing.ask(request(at, "/locked"), []) { together.append(said($0)) } }
    until(20) { together.count == 3 }
    check("three 401s, new headers asked for once, each sent once more",
          asked == 1 && together == Array(repeating: "200 /locked new", count: 3),
          "asked " + String(asked) + ": " + together.joined(separator: " | "))

    let wrong = server(elsewhere, [pin])
    got = call(wrong, elsewhere, "/ok")
    check("a server with another key refused", isRefused(got, .key), said(got))
    // the first server again, under a key it does not have: no session taken up from the good ones above may stand
    let mistaken = server(at, [otherPin])
    let heard = lines(log).count
    got = call(mistaken, at, "/ok")
    check("a server once taken refused under another key", isRefused(got, .key), said(got))
    if case .success(let s) = mistaken.line.ready() {
        print("note   pin: a second session to the same server was " + (s.asked > 0 ? "asked about its certificate"
            : "NOT asked about its certificate (a TLS session taken up again)"))
    }
    if lines(log).count != heard { print("note   pin: that request reached the server before it was refused") }

    // (a leaf's dates are read from what the server shows, so the clock is what moves)
    var clock = Date().timeIntervalSince1970
    let strict = server(at, [pin], true, "127.0.0.1", { clock })
    got = call(strict, at, "/ok")
    check("strict: a good certificate taken", said(got) == "200 /ok old", said(got))
    let sent = lines(log).count
    clock += 400 * 86400
    got = call(strict, at, "/ok")
    check("strict: one that runs out is refused on the connection it opened, and nothing sent",
          isRefused(got, .expired) && lines(log).count == sent, said(got))
    got = call(strict, at, "/ok")
    check("strict: and at the next handshake", isRefused(got, .expired), said(got))
    clock -= 800 * 86400
    got = call(server(at, [pin], true, "127.0.0.1", { clock }), at, "/ok")
    check("strict: one not valid yet refused", isRefused(got, .notYetValid), said(got))
    got = call(server(at, [pin], true, "127.0.0.2"), at, "/ok")
    check("strict: one for another address refused", isRefused(got, .wrongAddress), said(got))

    got = call(server("1", [pin]), "1", "/ok")
    if case .failed? = got { check("a server that is not there is an ordinary failure", true) }
    else { check("a server that is not there is an ordinary failure", false, said(got)) }
    got = call(server(at, [pin], false, "", { 0 }, { "a\r\nX: b" }), at, "/ok")
    check("a header that cannot be sent is refused", isRefused(got, .headers), said(got))

    let listener = Listener()
    PinnedSession.sockets = listener
    if case .success(let (task, _)) = server(at, [pin], false, "", { 0 }, { "new" }).socket(request(at, "/socket"), nil) {
        var words = ""
        task.receive { result in
            if case .success(.string(let text)) = result { DispatchQueue.main.async { words = text } }
        }
        task.resume()
        until(15) { !words.isEmpty || listener.ended > 0 }
        check("a socket opened with the origin's headers", words == "hello" && listener.opened == 1, "heard \"" + words + "\"")
        task.cancel()
    } else { check("a socket opened with the origin's headers", false, "not made") }
    until(5) { listener.ended > 0 }
    let ended = listener.ended
    if case .success(let (task, why)) = server(elsewhere, [pin]).socket(request(elsewhere, "/socket"), nil) {
        task.resume()
        until(15) { listener.ended > ended }
        check("a socket to a server with another key refused", why() == .key && listener.opened == 1, why()?.words ?? "no reason")
    } else { check("a socket to a server with another key refused", false, "not made") }
    check("the server with another key heard nothing", lines(otherLog).isEmpty, lines(otherLog).joined(separator: " | "))
}

let args = Array(CommandLine.arguments.dropFirst())
if args.count == 1 {
    reading(args[0])
    headers()
    refreshing()
    sealing()
    records()
    addresses()
    asks()
    lists()
    versions()
} else if args.count == 7, args[0] == "live" {
    live(args[1], args[2], args[3], args[4], args[5], args[6])
} else if args.count == 7, args[0] == "relay" {
    relayed(args[1], args[3], args[4], args[5], args[6])
} else if args.count == 3, args[0] == "ats" {
    let got = call(server(args[2], [key(args[1])]), args[2], "/ok")
    print("note   pin: with no App Transport Security exception, a call to an IP address: " + said(got))
} else { check("told what to check", false, args.joined(separator: " ")) }
finish()
