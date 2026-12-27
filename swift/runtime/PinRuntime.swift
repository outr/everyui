import CryptoKit
import Foundation
import Security

// Servers held to a key (Network.origins; CONSUMING.md, "Servers held to a key"): the certificate a server shows read
// from its DER, what is asked of it, the headers a request goes with, and the URLSessions of one origin. Nothing of the
// program is known here and nothing of UIKit, so swift/pincheck compiles this file alone and checks it.
//
// Everything runs on the main queue, a session's delegate too, so nothing here is locked. No header's value and no key
// is ever in a message.

// MARK: - DER

/// One value of a DER encoding, its bounds in `bytes`. Read by hand, as neither iOS nor tvOS says a certificate's dates,
/// its IP names, its use or its key as it stands in it. Whatever does not hold together is nil, never a guess.
struct DerValue {
    let bytes: [UInt8]
    let tag: UInt8
    /// Where all of it begins, where its content does, and just past its content.
    let start: Int
    let from: Int
    let to: Int

    static let integer: UInt8 = 0x02
    static let boolean: UInt8 = 0x01
    static let octets: UInt8 = 0x04
    static let name: UInt8 = 0x06
    static let sequence: UInt8 = 0x30

    /// The value that begins at `at` and ends by `end`.
    static func read(_ bytes: [UInt8], _ at: Int, _ end: Int) -> DerValue? {
        guard at >= 0, end <= bytes.count, at <= end, end - at >= 2 else { return nil }
        let tag = bytes[at]
        // (a tag of more than a byte is in no certificate)
        if tag & 0x1f == 0x1f { return nil }
        var from = at + 2
        var length = Int(bytes[at + 1])
        if length >= 0x80 {
            // (0x80 alone is a length left open, which is not DER)
            let count = length & 0x7f
            guard count >= 1, count <= 3, end - from >= count, bytes[from] != 0 else { return nil }
            length = 0
            for i in 0..<count { length = length << 8 | Int(bytes[from + i]) }
            guard length >= 0x80 else { return nil }
            from += count
        }
        guard length <= end - from else { return nil }
        return DerValue(bytes: bytes, tag: tag, start: at, from: from, to: from + length)
    }

    /// All of `bytes` as one value, nothing after it.
    static func whole(_ bytes: [UInt8]) -> DerValue? {
        guard let v = read(bytes, 0, bytes.count), v.to == bytes.count else { return nil }
        return v
    }

    /// The values in it, filling it exactly.
    var parts: [DerValue]? {
        var found: [DerValue] = []
        var at = from
        while at < to {
            guard let v = DerValue.read(bytes, at, to) else { return nil }
            found.append(v)
            at = v.to
        }
        return found
    }

    /// Its content alone, and all of it with its tag and its length.
    var content: [UInt8] { Array(bytes[from..<to]) }
    var encoded: [UInt8] { Array(bytes[start..<to]) }

    /// A time (UTCTime or GeneralizedTime, as RFC 5280 has a certificate write them: to the second, in UTC) in seconds
    /// since 1970.
    var time: Double? {
        let c = content
        let years = tag == 0x17 ? 2 : tag == 0x18 ? 4 : 0
        guard years > 0, c.count == years + 11, c[c.count - 1] == 0x5a else { return nil }
        guard c.dropLast().allSatisfy({ $0 >= 0x30 && $0 <= 0x39 }) else { return nil }
        func number(_ at: Int, _ digits: Int) -> Int { c[at..<(at + digits)].reduce(0) { $0 * 10 + Int($1) - 0x30 } }
        var year = number(0, years)
        if years == 2 { year += year >= 50 ? 1900 : 2000 }
        let month = number(years, 2), day = number(years + 2, 2)
        let hour = number(years + 4, 2), minute = number(years + 6, 2), second = number(years + 8, 2)
        let leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)
        let lengths = [31, leap ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31]
        guard month >= 1, month <= 12, day >= 1, day <= lengths[month - 1], hour < 24, minute < 60, second < 60 else {
            return nil
        }
        // the days since 1970, counted in years that begin in March
        let y = month <= 2 ? year - 1 : year
        let era = (y >= 0 ? y : y - 399) / 400
        let ofEra = y - era * 400
        let march = month > 2 ? month - 3 : month + 9
        let ofYear = (153 * march + 2) / 5 + day - 1
        let leaps = ofEra / 4 - ofEra / 100
        let days = era * 146097 + ofEra * 365 + leaps + ofYear - 719468
        let clock = hour * 3600 + minute * 60 + second
        return Double(days * 86400 + clock)
    }
}

// MARK: - the certificate

/// The certificate a server shows first.
struct PinLeaf: Equatable {
    let der: Data
    /// The SHA-256 of its SubjectPublicKeyInfo, whatever kind of key it holds.
    let key: Data
    /// What a strict origin asks after, nil where it cannot be read.
    let says: PinLeafSays?

    static func == (a: PinLeaf, b: PinLeaf) -> Bool { a.der == b.der }

    /// nil where `der` is no certificate.
    init?(_ der: Data) {
        guard let all = DerValue.whole([UInt8](der)), all.tag == DerValue.sequence, let outer = all.parts,
              outer.count == 3, outer[0].tag == DerValue.sequence, var parts = outer[0].parts else { return nil }
        // the version, left out of a first version's
        if let first = parts.first, first.tag == 0xa0 { parts.removeFirst() }
        // the serial, how it is signed, by whom, its dates, whose it is, its key, and what follows
        guard parts.count >= 6, parts[0].tag == DerValue.integer,
              parts[1...5].allSatisfy({ $0.tag == DerValue.sequence }) else { return nil }
        // (a key's own two parts: what kind it is, and its bits)
        guard let held = parts[5].parts, held.count == 2, held[0].tag == DerValue.sequence, held[1].tag == 0x03 else {
            return nil
        }
        self.der = der
        key = Data(SHA256.hash(data: Data(parts[5].encoded)))
        says = PinLeafSays(parts[3], Array(parts[6...]))
    }

    /// The first certificate of `trust`, as a server's handshake gave it.
    init?(_ trust: SecTrust) {
        guard let chain = SecTrustCopyCertificateChain(trust) as? [SecCertificate], let first = chain.first else {
            return nil
        }
        self.init(SecCertificateCopyData(first) as Data)
    }
}

/// What a certificate says of itself beside its key.
struct PinLeafSays {
    /// Its dates, in seconds since 1970.
    let begins: Double
    let ends: Double
    /// Its IP names, each written one way, as Scala's OriginAddress.ip writes one.
    let addresses: [String]
    /// Whether it is an authority's, and whether a server may use it.
    let authority: Bool
    let serves: Bool

    private static let addressNames: [UInt8] = [0x55, 0x1d, 0x11]
    private static let constraints: [UInt8] = [0x55, 0x1d, 0x13]
    private static let uses: [UInt8] = [0x55, 0x1d, 0x25]
    private static let serverUse: [UInt8] = [0x2b, 0x06, 0x01, 0x05, 0x05, 0x07, 0x03, 0x01]

    init?(_ dates: DerValue, _ rest: [DerValue]) {
        guard let two = dates.parts, two.count == 2, let b = two[0].time, let e = two[1].time else { return nil }
        var found: [String] = []
        var isAuthority = false
        var isServer = true
        var seen: [[UInt8]] = []
        // (what may stand before them, two old unique names, says nothing)
        guard rest.allSatisfy({ [0x81, 0x82, 0xa1, 0xa2, 0xa3].contains($0.tag) }) else { return nil }
        let given = rest.filter { $0.tag == 0xa3 }
        guard given.count <= 1 else { return nil }
        if let holder = given.first {
            guard let one = holder.parts, one.count == 1, one[0].tag == DerValue.sequence, let each = one[0].parts else {
                return nil
            }
            for extension_ in each {
                guard extension_.tag == DerValue.sequence, let p = extension_.parts, p.count == 2 || p.count == 3,
                      p[0].tag == DerValue.name, let last = p.last, last.tag == DerValue.octets,
                      p.count == 2 || p[1].tag == DerValue.boolean else { return nil }
                let id = p[0].content
                // one said twice says nothing sure
                if seen.contains(id) { return nil }
                seen.append(id)
                if id == PinLeafSays.addressNames {
                    guard let names = PinLeafSays.listed(last) else { return nil }
                    for n in names where n.tag == 0x87 {
                        guard let address = PinLeafSays.address(n.content) else { return nil }
                        found.append(address)
                    }
                } else if id == PinLeafSays.constraints {
                    guard let said = PinLeafSays.listed(last) else { return nil }
                    if let first = said.first, first.tag == DerValue.boolean {
                        guard first.content.count == 1 else { return nil }
                        isAuthority = first.content[0] != 0
                    }
                } else if id == PinLeafSays.uses {
                    guard let said = PinLeafSays.listed(last), said.allSatisfy({ $0.tag == DerValue.name }) else {
                        return nil
                    }
                    isServer = said.contains { $0.content == PinLeafSays.serverUse }
                }
            }
        }
        begins = b
        ends = e
        addresses = found
        authority = isAuthority
        serves = isServer
    }

    /// The parts of the sequence an extension's octets hold.
    private static func listed(_ octets: DerValue) -> [DerValue]? {
        guard let v = DerValue.whole(octets.content), v.tag == DerValue.sequence else { return nil }
        return v.parts
    }

    /// Four bytes as an IPv4 address, sixteen as an IPv6 one with its eight groups said; nil for any other number.
    static func address(_ b: [UInt8]) -> String? {
        if b.count == 4 { return b.map { String($0) }.joined(separator: ".") }
        if b.count != 16 { return nil }
        return stride(from: 0, to: 16, by: 2).map { String(Int(b[$0]) << 8 | Int(b[$0 + 1]), radix: 16) }
            .joined(separator: ":")
    }
}

// MARK: - what is asked of it

/// Why a request to a pinned origin had no answer, where that is no ordinary failure: the numbers Scala's
/// OriginPins.refusal reads.
enum PinRefusal: Int, Error {
    case key = -901
    case notYetValid = -902
    case expired = -903
    case wrongAddress = -904
    case notServer = -905
    case headers = -906
    case origin = -907
    // a video's own (RelayRuntime.swift)
    case redirect = -908
    case path = -909
    case changed = -910
    case unpinned = -911

    /// In words, for a log.
    var words: String {
        switch self {
        case .key: return "wrong key: what answered does not hold a pinned key"
        case .notYetValid: return "its certificate is not valid yet by this device's clock"
        case .expired: return "its certificate has run out by this device's clock"
        case .wrongAddress: return "its certificate is not for this address"
        case .notServer: return "its certificate is not a server's own"
        case .headers: return "a header that cannot be sent"
        case .origin: return "its address reads as another origin's, not asked"
        case .redirect: return "a redirect, which is not followed"
        case .path: return "a path the video may not ask for, not asked"
        case .changed: return "not the version of the file it began with, or not known to be"
        case .unpinned: return "it cannot be pinned here"
        }
    }
}

/// The trust of one pinned origin: a server is taken where its certificate's key is among `keys`, and for nothing else;
/// a strict one (`literal`, the IP address the origin is at) is held to its dates, its address and its use as well.
struct PinTrust {
    private let held: [Data]
    private let literal: String?
    private let clock: () -> Double

    init(_ keys: [String], _ literal: String?, _ clock: @escaping () -> Double = { Date().timeIntervalSince1970 }) {
        held = PinTrust.read(keys)
        self.literal = literal
        self.clock = clock
    }

    /// Why a server showing `leaf` is refused, its key looked at first; nil where it is taken.
    func refusal(_ leaf: PinLeaf?) -> PinRefusal? {
        guard let leaf = leaf, held.contains(leaf.key) else { return .key }
        guard let address = literal else { return nil }
        guard let says = leaf.says else { return .notServer }
        let now = clock()
        if now < says.begins { return .notYetValid }
        if now > says.ends { return .expired }
        if says.authority || !says.serves { return .notServer }
        return !address.isEmpty && says.addresses.contains(address) ? nil : .wrongAddress
    }

    /// The SHA-256s `keys` write, in base64url or base64, padded or not; none where any of them is no such thing, so a
    /// list with a mistake in it refuses the server.
    static func read(_ keys: [String]) -> [Data] {
        var all: [Data] = []
        for k in keys {
            var text = k.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "-", with: "+")
                .replacingOccurrences(of: "_", with: "/")
            while text.hasSuffix("=") { text.removeLast() }
            while text.count % 4 != 0 { text += "=" }
            guard let bytes = Data(base64Encoded: text), bytes.count == 32 else { return [] }
            all.append(bytes)
        }
        return all
    }
}

// MARK: - the headers

typealias PinHeaders = [(name: String, value: String)]

enum PinHeaderRule {
    /// Whether every one of `headers` can be sent as it is.
    static func sendable(_ headers: PinHeaders) -> Bool {
        headers.allSatisfy { h in
            !h.name.isEmpty && h.name.unicodeScalars.allSatisfy { $0.value > 0x20 && $0.value < 0x7f && $0 != ":" } &&
                h.value.unicodeScalars.allSatisfy { $0.value == 9 || ($0.value >= 0x20 && $0.value < 0x7f) }
        }
    }

    /// The request's `own`, and those of the origin's it does not name itself, whatever their case.
    static func dressed(_ own: PinHeaders, _ origin: PinHeaders) -> PinHeaders {
        let named = Set(own.map { $0.name.lowercased() })
        return own + origin.filter { !named.contains($0.name.lowercased()) }
    }
}

/// An origin's `refreshed`, asked once for all the requests a 401 came to together: those that went out before it was
/// last answered take that answer, those that meet it being asked wait for it, and only one after that has it asked
/// again. No answer in `patience` seconds is none.
final class PinRefresh {
    private final class Round { var waiting: [(PinHeaders?) -> Void] = [] }
    private let ask: (@escaping (PinHeaders?) -> Void) -> Void
    private let patience: Double
    private var round: Round? = nil
    private var last: PinHeaders? = nil
    /// Where the asking stands, noted by a request before it reads its headers.
    private(set) var mark = 0

    init(_ patience: Double, _ ask: @escaping (@escaping (PinHeaders?) -> Void) -> Void) {
        self.patience = patience
        self.ask = ask
    }

    /// The headers to ask again with, for a request refused that noted `since`; nil for none.
    func after(_ since: Int, _ done: @escaping (PinHeaders?) -> Void) {
        if let r = round { r.waiting.append(done); return }
        if mark != since { done(last); return }
        let r = Round()
        r.waiting.append(done)
        round = r
        DispatchQueue.main.asyncAfter(deadline: .now() + patience) { self.ended(r, nil) }
        ask { headers in self.ended(r, headers) }
    }

    // `r` answered: once, by the first to say so
    private func ended(_ r: Round, _ headers: PinHeaders?) {
        guard round === r else { return }
        round = nil
        last = headers
        mark += 1
        for w in r.waiting { w(headers) }
    }
}

// MARK: - the sessions

/// What came of a request to a pinned origin.
enum PinOutcome {
    /// Any answer the server gave, a redirect's and a 401's too.
    case answered(HTTPURLResponse, Data)
    case refused(PinRefusal)
    /// An ordinary failure: the server off, out of reach, too slow.
    case failed(String)
}

/// An answer from a pinned origin told as it comes, for a body too large to be held whole (`PinnedServer.stream`). It is
/// told on the main queue: `answered` once, `came` for each part, then one of the last three. Nothing is told of it after
/// that, nor once it is given up on.
final class PinnedStream {
    enum Told {
        case answered(HTTPURLResponse)
        case came(Data)
        case ended
        case refused(PinRefusal)
        case failed(String)
    }
    private let tell: (Told) -> Void
    private(set) var over = false
    private var held = false
    fileprivate var task: URLSessionDataTask? = nil
    /// How many certificates its session had refused as it began.
    fileprivate var before = 0

    fileprivate init(_ tell: @escaping (Told) -> Void) { self.tell = tell }

    /// Nothing more read from the server for now (what is on its way already still comes), or read again.
    func hold(_ on: Bool) {
        guard !over, on != held, let task = task else { return }
        held = on
        if on { task.suspend() } else { task.resume() }
    }

    func cancel() {
        if over { return }
        over = true
        task?.cancel()
        // (one held is woken to hear that it is cancelled)
        if held { task?.resume() }
        task = nil
    }

    fileprivate func say(_ told: Told) { if !over { tell(told) } }

    fileprivate func end(_ told: Told) {
        if over { return }
        over = true
        task = nil
        tell(told)
    }
}

/// One URLSession to one pinned origin, and the delegate that alone says whether what answers is taken. It keeps no
/// cookies, no cache and no passwords, goes through no proxy, and follows no redirect.
final class PinnedSession: NSObject, URLSessionWebSocketDelegate, URLSessionDataDelegate {
    /// Told what a socket's delegate is, for the sockets opened here.
    static weak var sockets: URLSessionWebSocketDelegate? = nil
    /// The certificate last taken at each address since the app started, for an answer that comes with none shown.
    private static var taken: [String: PinLeaf] = [:]

    private let address: String
    private let trust: PinTrust
    /// The certificate its connections were made with, once one was taken; and whether another was taken since, when a
    /// new session is due, so that each session has connections of one certificate alone.
    private(set) var leaf: PinLeaf? = nil
    private(set) var renewed = false
    /// How many certificates it was asked about, how many of them it refused, and why the last one.
    private(set) var asked = 0
    private(set) var refusals = 0
    private(set) var refusal: PinRefusal? = nil
    /// The answers told as they come, by their task.
    private var streams: [Int: PinnedStream] = [:]

    lazy var session: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.urlCache = nil
        c.requestCachePolicy = .reloadIgnoringLocalCacheData
        c.httpCookieStorage = nil
        c.httpShouldSetCookies = false
        c.httpCookieAcceptPolicy = .never
        c.urlCredentialStorage = nil
        // an empty one is none, where nil is the system's
        c.connectionProxyDictionary = [:]
        c.tlsMinimumSupportedProtocolVersion = .TLSv12
        return URLSession(configuration: c, delegate: self, delegateQueue: OperationQueue.main)
    }()

    init(_ address: String, _ trust: PinTrust) {
        self.address = address
        self.trust = trust
    }

    /// Why nothing more may go on its connections: the certificate they were made with no longer holds.
    func unfit() -> PinRefusal? { leaf.flatMap { trust.refusal($0) } }

    /// Why an answer that came here is not to be taken; nil where it is. A server's certificate is judged as it
    /// connects, so an answer where none was shown came over a TLS session taken up again from another URLSession's:
    /// it stands only where the certificate last taken at this address is good here.
    func unjudged() -> PinRefusal? {
        if leaf != nil { return nil }
        let before = PinnedSession.taken[address]
        if let why = trust.refusal(before) { return why }
        leaf = before
        return nil
    }

    /// What a request that began after `before` refusals came to.
    func outcome(_ before: Int, _ data: Data?, _ response: URLResponse?, _ error: Error?) -> PinOutcome {
        if let error = error {
            // a certificate refused is a request cancelled, or a TLS failure, to URLSession
            let told = [NSURLErrorCancelled, NSURLErrorSecureConnectionFailed, NSURLErrorServerCertificateHasBadDate,
                        NSURLErrorServerCertificateUntrusted, NSURLErrorServerCertificateHasUnknownRoot,
                        NSURLErrorServerCertificateNotYetValid].contains((error as NSError).code)
            if told, refusals > before, let why = refusal { return .refused(why) }
            return .failed(error.localizedDescription)
        }
        guard let http = response as? HTTPURLResponse else { return .failed("no answer") }
        if let why = unjudged() { return .refused(why) }
        return .answered(http, data ?? Data())
    }

    private func judged(_ challenge: URLAuthenticationChallenge,
                        _ answer: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
        guard challenge.protectionSpace.authenticationMethod == NSURLAuthenticationMethodServerTrust else {
            // a password or a client's certificate wanted: none is given, and the server's 401 is the answer
            answer(.rejectProtectionSpace, nil)
            return
        }
        asked += 1
        let shown = challenge.protectionSpace.serverTrust
        let now = shown.flatMap { PinLeaf($0) }
        if let why = trust.refusal(now) {
            refusals += 1
            refusal = why
            answer(.cancelAuthenticationChallenge, nil)
            return
        }
        guard let serverTrust = shown, let good = now else { answer(.cancelAuthenticationChallenge, nil); return }
        if let first = leaf, first != good { renewed = true }
        leaf = good
        PinnedSession.taken[address] = good
        answer(.useCredential, URLCredential(trust: serverTrust))
    }

    // both, so there is no way past: a server's trust is a session's to answer for, a password a task's
    func urlSession(_ session: URLSession, didReceive challenge: URLAuthenticationChallenge,
                    completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
        judged(challenge, completionHandler)
    }
    func urlSession(_ session: URLSession, task: URLSessionTask, didReceive challenge: URLAuthenticationChallenge,
                    completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
        // A 401 that names a password's scheme comes here before it is an answer, and however it is answered, but by
        // giving the request up, URLSession sends the request again by itself. A stream is asked for once, so its 401 is
        // told from here. A call's is let come, for what it says: the server hears that one twice.
        if let stream = streams[task.taskIdentifier], let refused = challenge.failureResponse as? HTTPURLResponse {
            if let why = unjudged() { stream.end(.refused(why)) } else { stream.say(.answered(refused)) }
            stream.end(.ended)
            completionHandler(.cancelAuthenticationChallenge, nil)
            return
        }
        judged(challenge, completionHandler)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }

    /// `request` asked, its answer told to `stream`.
    fileprivate func start(_ stream: PinnedStream, _ request: URLRequest) {
        let task = session.dataTask(with: request)
        stream.before = refusals
        stream.task = task
        streams[task.taskIdentifier] = stream
        task.resume()
    }

    // a stream's: a task made with a function to end it is told that alone
    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse,
                    completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        guard let stream = streams[dataTask.taskIdentifier] else { completionHandler(.allow); return }
        if let why = unjudged() { stream.end(.refused(why)) }
        else if let http = response as? HTTPURLResponse { stream.say(.answered(http)) }
        else { stream.end(.failed("no answer")) }
        completionHandler(stream.over ? .cancel : .allow)
    }
    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        streams[dataTask.taskIdentifier]?.say(.came(data))
    }

    // the sockets' own
    func urlSession(_ session: URLSession, webSocketTask: URLSessionWebSocketTask,
                    didOpenWithProtocol protocol: String?) {
        if let why = unjudged() {
            refusals += 1
            refusal = why
            webSocketTask.cancel()
            return
        }
        PinnedSession.sockets?.urlSession?(session, webSocketTask: webSocketTask, didOpenWithProtocol: `protocol`)
    }
    func urlSession(_ session: URLSession, webSocketTask: URLSessionWebSocketTask,
                    didCloseWith closeCode: URLSessionWebSocketTask.CloseCode, reason: Data?) {
        PinnedSession.sockets?.urlSession?(session, webSocketTask: webSocketTask, didCloseWith: closeCode, reason: reason)
    }
    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        if let stream = streams.removeValue(forKey: task.taskIdentifier) {
            // (one given up on is not told, whatever it came to)
            if stream.over { return }
            switch outcome(stream.before, nil, task.response, error) {
            case .answered: stream.end(.ended)
            case .refused(let why): stream.end(.refused(why))
            case .failed(let why): stream.end(.failed(why))
            }
            return
        }
        PinnedSession.sockets?.urlSession?(session, task: task, didCompleteWithError: error)
    }
}

/// The connections to one pinned origin under one list of keys. Another list is another line, with a session of its own,
/// so no connection made under an old key is used again.
final class PinnedLine {
    let address: String
    let keys: [String]
    let strict: Bool
    private let trust: PinTrust
    private var live: PinnedSession? = nil

    /// `literal` is the IP address the origin is at, as Scala's OriginAddress.literal writes it.
    init(_ address: String, _ keys: [String], _ strict: Bool, _ literal: String,
         _ clock: @escaping () -> Double = { Date().timeIntervalSince1970 }) {
        self.address = address
        self.keys = keys
        self.strict = strict
        trust = PinTrust(keys, strict ? literal : nil, clock)
    }

    private init(other: PinnedLine) {
        address = other.address
        keys = other.keys
        strict = other.strict
        trust = other.trust
    }

    /// Another to the same origin, held to the same, with connections of its own.
    func apart() -> PinnedLine { PinnedLine(other: self) }

    /// The session the next request goes on, or why it may not go: a certificate that has stopped holding since its
    /// connections were made fails that request unsent and has them closed, so the one after makes a new one.
    func ready() -> Result<PinnedSession, PinRefusal> {
        if let s = live, let why = s.unfit() {
            close()
            return .failure(why)
        }
        if live?.renewed == true { close() }
        let s = live ?? PinnedSession(address, trust)
        live = s
        return .success(s)
    }

    /// Its connections closed, each once what is under way on it has ended.
    func close() {
        live?.session.finishTasksAndInvalidate()
        live = nil
    }
}

/// A request to a pinned origin under way, to give up on: nothing is told of it after.
final class PinnedAsk {
    fileprivate(set) var stopped = false
    fileprivate var task: URLSessionTask? = nil
    func cancel() {
        stopped = true
        task?.cancel()
    }
}

/// Where an address is, as the program and URLSession read it.
enum PinPlace {
    /// On no pinned origin: asked for as ever.
    case free
    case server(PinnedServer)
    /// Read as a pinned origin's by the program or by URLSession alone, and so asked of nobody.
    case astray
}

/// One of `Network.origins`: its line, its headers as they are now (nil where they could not be read) and its refresh.
final class PinnedServer {
    let line: PinnedLine
    let refresh: PinRefresh
    private let headers: () -> PinHeaders?

    init(_ line: PinnedLine, _ refresh: PinRefresh, _ headers: @escaping () -> PinHeaders?) {
        self.line = line
        self.refresh = refresh
        self.headers = headers
    }

    /// `request` with its `own` headers and `origin`'s (its own as they are now, where nil); nil where one cannot be sent.
    private func dressed(_ request: URLRequest, _ own: PinHeaders, _ origin: PinHeaders?) -> URLRequest? {
        guard let theirs = origin ?? headers(), PinHeaderRule.sendable(own), PinHeaderRule.sendable(theirs) else {
            return nil
        }
        var r = request
        r.httpShouldHandleCookies = false
        for h in PinHeaderRule.dressed(own, theirs) { r.addValue(h.value, forHTTPHeaderField: h.name) }
        return r
    }

    /// `request` asked, and once more after a 401 where the origin has new headers; `done` on the main queue, a turn
    /// later at the soonest.
    @discardableResult
    func ask(_ request: URLRequest, _ own: PinHeaders, _ done: @escaping (PinOutcome) -> Void) -> PinnedAsk {
        let asked = PinnedAsk()
        let mark = refresh.mark
        send(asked, request, own, nil) { outcome in
            guard case .answered(let response, _) = outcome, response.statusCode == 401 else { done(outcome); return }
            self.refresh.after(mark) { fresh in
                if asked.stopped { return }
                guard let fresh = fresh else { done(outcome); return }
                self.send(asked, request, own, fresh, done)
            }
        }
        return asked
    }

    private func send(_ asked: PinnedAsk, _ request: URLRequest, _ own: PinHeaders, _ origin: PinHeaders?,
                      _ done: @escaping (PinOutcome) -> Void) {
        func refused(_ why: PinRefusal) { DispatchQueue.main.async { if !asked.stopped { done(.refused(why)) } } }
        guard let whole = dressed(request, own, origin) else { refused(.headers); return }
        switch line.ready() {
        case .failure(let why): refused(why)
        case .success(let on):
            let before = on.refusals
            let task = on.session.dataTask(with: whole) { data, response, error in
                if !asked.stopped { done(on.outcome(before, data, response, error)) }
            }
            asked.task = task
            task.resume()
        }
    }

    /// `request` asked once, its answer told as it comes: a 401 is that answer, and `refreshed` is not asked. With `alone`
    /// it goes with its `own` headers and none of the origin's, which are not read.
    func stream(_ request: URLRequest, _ own: PinHeaders, _ alone: Bool,
                _ tell: @escaping (PinnedStream.Told) -> Void) -> PinnedStream {
        let stream = PinnedStream(tell)
        func refused(_ why: PinRefusal) { DispatchQueue.main.async { stream.end(.refused(why)) } }
        let origin: PinHeaders? = alone ? [] : nil
        guard let whole = dressed(request, own, origin) else { refused(.headers); return stream }
        switch line.ready() {
        case .failure(let why): refused(why)
        case .success(let on): on.start(stream, whole)
        }
        return stream
    }

    /// The same origin by a line of its own, for a player: what it holds open, and closes, is nobody else's.
    func apart() -> PinnedServer { PinnedServer(line.apart(), refresh, headers) }

    /// A socket to the address of `request`, not yet started, with `origin`'s headers (its own as they are now, where
    /// nil), and why it was refused, once it has failed.
    func socket(_ request: URLRequest,
                _ origin: PinHeaders?) -> Result<(URLSessionWebSocketTask, () -> PinRefusal?), PinRefusal> {
        guard let whole = dressed(request, [], origin) else { return .failure(.headers) }
        switch line.ready() {
        case .failure(let why): return .failure(why)
        case .success(let on):
            let before = on.refusals
            return .success((on.session.webSocketTask(with: whole), { on.refusals > before ? on.refusal : nil }))
        }
    }
}
