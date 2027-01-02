import AuthenticationServices
import CryptoKit
import Foundation
import UIKit

// Signing in (everyui.passkey: Passkeys, and everyui.auth: SignIn) through AuthenticationServices: the site's passkeys,
// asked for with the server's options as WebAuthn's JSON and answered with the credential as the web's
// PublicKeyCredential.toJSON() writes it; and another site's page in the system's own sheet for signing in. Nothing here
// is written to the console but why something failed: never a challenge, a credential, a salt or an address.

/// Why a passkey request could not be made, in the words the app is told.
struct PasskeyProblem: Error {
    let words: String
}

// MARK: - WebAuthn's JSON

enum PasskeyJson {
    /// base64url, or base64, padded or not; nil where it is neither, or not a string at all.
    static func bytes(_ text: Any?) -> Data? {
        guard let s = text as? String else { return nil }
        var plain = s.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while plain.hasSuffix("=") { plain.removeLast() }
        plain += String(repeating: "=", count: (4 - plain.count % 4) % 4)
        return Data(base64Encoded: plain)
    }

    /// base64url, unpadded.
    static func text(_ bytes: Data) -> String {
        bytes.base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    /// The server's options, bare or under "publicKey".
    static func options(_ json: String) throws -> [String: Any] {
        guard let any = try? JSONSerialization.jsonObject(with: Data(json.utf8)), let all = any as? [String: Any] else {
            throw PasskeyProblem(words: "Options not understood: not a JSON object")
        }
        return all["publicKey"] as? [String: Any] ?? all
    }

    static func needed(_ value: Any?, _ name: String) throws -> Data {
        guard let b = bytes(value) else { throw PasskeyProblem(words: "Options not understood: no " + name + " in base64url") }
        return b
    }

    /// The ids of `allowCredentials` or `excludeCredentials`, none where there is no such list. One that cannot be read
    /// is a failure: left out of an allow list of one, it would let any passkey in.
    static func ids(_ list: Any?, _ name: String) throws -> [Data] {
        guard let all = list as? [[String: Any]] else { return [] }
        return try all.map { try needed($0["id"], name + " id") }
    }

    static func written(_ fields: [String: Any]) -> String {
        guard let d = try? JSONSerialization.data(withJSONObject: fields, options: [.sortedKeys, .withoutEscapingSlashes])
        else { return "" }
        return String(decoding: d, as: UTF8.self)
    }

    /// What a credential of either kind has around its `response`.
    static func credential(_ id: Data, _ response: [String: Any], _ extensions: [String: Any], _ away: Bool) -> String {
        written(["id": text(id), "rawId": text(id), "type": "public-key", "response": response,
                 "clientExtensionResults": extensions, "authenticatorAttachment": away ? "cross-platform" : "platform"])
    }

    /// A registration's `response`: with the attestation object, what the web's has beside it for a server that reads no
    /// CBOR (the authenticator's data and the public key, left out where the object does not have them as expected).
    static func registration(_ clientData: Data, _ attestation: Data) -> [String: Any] {
        // (the system does not say its transports; a passkey made here is on this device and reached from others)
        var out: [String: Any] = ["clientDataJSON": text(clientData), "attestationObject": text(attestation),
                                  "transports": ["hybrid", "internal"]]
        guard let data = PasskeyCbor.authenticatorData(attestation) else { return out }
        out["authenticatorData"] = text(data)
        if let key = PasskeyCbor.publicKey(data) {
            out["publicKeyAlgorithm"] = -7
            out["publicKey"] = text(key)
        }
        return out
    }
}

/// Just enough CBOR to find the authenticator's data in an attestation object, and the public key in that.
struct PasskeyCbor {
    private let all: [UInt8]
    private var at = 0

    init(_ bytes: Data) { all = [UInt8](bytes) }

    /// The next item's kind (0 a number, 1 a negative one, 2 bytes, 3 text, 4 a list, 5 a map) and its number: its value,
    /// its length, or how many are in it.
    private mutating func head() -> (Int, Int)? {
        guard at < all.count else { return nil }
        let kind = Int(all[at] >> 5), low = Int(all[at] & 31)
        at += 1
        if low < 24 { return (kind, low) }
        guard low <= 27 else { return nil }
        let wide = 1 << (low - 24)
        guard wide <= all.count - at else { return nil }
        var n = 0
        for i in at..<(at + wide) { n = (n << 8) | Int(all[i]) }
        at += wide
        return n < 0 ? nil : (kind, n)
    }

    private mutating func take(_ count: Int) -> Data? {
        guard count <= all.count - at else { return nil }
        let got = Data(all[at..<(at + count)])
        at += count
        return got
    }

    /// The next item passed over, with all that is in it; false where it is cut short.
    private mutating func skip(_ depth: Int = 0) -> Bool {
        guard depth < 16, let (kind, n) = head() else { return false }
        switch kind {
        case 2, 3: return take(n) != nil
        case 4, 5:
            for _ in 0..<n {
                if !skip(depth + 1) { return false }
                if kind == 5 && !skip(depth + 1) { return false }
            }
            return true
        case 6: return skip(depth + 1)
        default: return true
        }
    }

    /// An attestation object's `authData`.
    static func authenticatorData(_ attestation: Data) -> Data? {
        var r = PasskeyCbor(attestation)
        guard let (kind, count) = r.head(), kind == 5 else { return nil }
        for _ in 0..<count {
            guard let (named, length) = r.head(), named == 3, let name = r.take(length) else { return nil }
            if name == Data("authData".utf8) {
                guard let (held, size) = r.head(), held == 2 else { return nil }
                return r.take(size)
            }
            if !r.skip() { return nil }
        }
        return nil
    }

    /// The new passkey's public key as the web's getPublicKey() has it (SubjectPublicKeyInfo, DER), of the authenticator's
    /// data: the hash of the site's id (32 bytes), the flags, a counter (4), the authenticator's kind (16), the passkey's
    /// id with its length before it (2), and the key as COSE has one. An ES256 key, the one kind Apple's passkeys have.
    static func publicKey(_ data: Data) -> Data? {
        var r = PasskeyCbor(data)
        guard r.take(53) != nil, let long = r.take(2), r.take((Int(long[0]) << 8) | Int(long[1])) != nil,
              let (kind, count) = r.head(), kind == 5 else { return nil }
        var x: Data? = nil
        var y: Data? = nil
        for _ in 0..<count {
            guard let (sign, n) = r.head(), sign == 0 || sign == 1 else { return nil }
            // (the point's halves are at -2 and -3, which CBOR writes as negative numbers 1 and 2)
            if sign == 1 && (n == 1 || n == 2) {
                guard let (held, size) = r.head(), held == 2, let half = r.take(size) else { return nil }
                if n == 1 { x = half } else { y = half }
            } else if !r.skip() { return nil }
        }
        guard let a = x, let b = y, a.count == 32, b.count == 32 else { return nil }
        return try? P256.Signing.PublicKey(x963Representation: Data([4]) + a + b).derRepresentation
    }
}

// MARK: - the PRF (WebAuthn's `prf` extension; iOS 18 and later)

struct PasskeySalts {
    let first: Data
    let second: Data?

    /// The options' own (`first`, and `second`, base64url).
    static func read(_ value: Any?) throws -> PasskeySalts? {
        guard let v = value as? [String: Any] else { return nil }
        let first = try PasskeyJson.needed(v["first"], "prf salt")
        if v["second"] is String {
            return PasskeySalts(first: first, second: try PasskeyJson.needed(v["second"], "second prf salt"))
        }
        return PasskeySalts(first: first, second: nil)
    }
}

/// What is asked of a passkey's PRF: `any` for whichever is chosen, `each` for those of these ids; with neither, only
/// whether a new one has a PRF.
struct PasskeyPrfAsk {
    var any: PasskeySalts? = nil
    var each: [Data: PasskeySalts] = [:]

    /// What the server's options ask, for an app that asks nothing itself.
    static func read(_ options: [String: Any]) throws -> PasskeyPrfAsk? {
        guard let extensions = options["extensions"] as? [String: Any], let prf = extensions["prf"] as? [String: Any]
        else { return nil }
        var ask = PasskeyPrfAsk(any: try PasskeySalts.read(prf["eval"]))
        for (id, salts) in prf["evalByCredential"] as? [String: Any] ?? [:] {
            let key = try PasskeyJson.needed(id, "evalByCredential id")
            ask.each[key] = try PasskeySalts.read(salts)
        }
        return ask
    }
}

#if os(iOS)
@available(iOS 18.0, *)
private func prfValues(_ s: PasskeySalts) -> ASAuthorizationPublicKeyCredentialPRFAssertionInput.InputValues {
    ASAuthorizationPublicKeyCredentialPRFAssertionInput.InputValues(saltInput1: s.first, saltInput2: s.second)
}

private func keyBytes(_ key: SymmetricKey?) -> Data { key?.withUnsafeBytes { Data($0) } ?? Data() }
#endif

// MARK: - the requests

@available(iOS 15.0, tvOS 16.0, *)
enum PasskeyRequests {
    private static func preference(_ word: Any?) -> ASAuthorizationPublicKeyCredentialUserVerificationPreference {
        ASAuthorizationPublicKeyCredentialUserVerificationPreference(rawValue: word as? String ?? "preferred")
    }

    static func registration(_ o: [String: Any], _ prf: PasskeyPrfAsk?) throws -> ASAuthorizationRequest {
        guard let site = (o["rp"] as? [String: Any])?["id"] as? String, !site.isEmpty else {
            throw PasskeyProblem(words: "Options not understood: no rp.id, the site's domain, which an app has to be told")
        }
        guard let user = o["user"] as? [String: Any], let name = user["name"] as? String else {
            throw PasskeyProblem(words: "Options not understood: no user with a name")
        }
        let kinds = (o["pubKeyCredParams"] as? [[String: Any]] ?? []).compactMap { ($0["alg"] as? NSNumber)?.intValue }
        if !kinds.isEmpty && !kinds.contains(-7) {
            throw PasskeyProblem(words: "NotSupportedError: the site takes no ES256 key (-7), the one kind Apple's passkeys have")
        }
        let provider = ASAuthorizationPlatformPublicKeyCredentialProvider(relyingPartyIdentifier: site)
        let request = provider.createCredentialRegistrationRequest(
            challenge: try PasskeyJson.needed(o["challenge"], "challenge"), name: name,
            userID: try PasskeyJson.needed(user["id"], "user.id"))
        request.displayName = user["displayName"] as? String
        request.userVerificationPreference = preference((o["authenticatorSelection"] as? [String: Any])?["userVerification"])
        #if os(iOS)
        let excluded = try PasskeyJson.ids(o["excludeCredentials"], "excludeCredentials")
        if #available(iOS 17.4, *), !excluded.isEmpty {
            request.excludedCredentials = excluded.map { ASAuthorizationPlatformPublicKeyCredentialDescriptor(credentialID: $0) }
        }
        if #available(iOS 18.0, *), let ask = prf {
            if let s = ask.any {
                request.prf = ASAuthorizationPublicKeyCredentialPRFRegistrationInput.inputValues(prfValues(s))
            } else {
                request.prf = ASAuthorizationPublicKeyCredentialPRFRegistrationInput.checkForSupport
            }
        }
        #endif
        return request
    }

    static func assertion(_ o: [String: Any], _ prf: PasskeyPrfAsk?) throws -> ASAuthorizationRequest {
        guard let site = o["rpId"] as? String, !site.isEmpty else {
            throw PasskeyProblem(words: "Options not understood: no rpId, the site's domain, which an app has to be told")
        }
        let provider = ASAuthorizationPlatformPublicKeyCredentialProvider(relyingPartyIdentifier: site)
        let request = provider.createCredentialAssertionRequest(
            challenge: try PasskeyJson.needed(o["challenge"], "challenge"))
        request.userVerificationPreference = preference(o["userVerification"])
        request.allowedCredentials = try PasskeyJson.ids(o["allowCredentials"], "allowCredentials")
            .map { ASAuthorizationPlatformPublicKeyCredentialDescriptor(credentialID: $0) }
        #if os(iOS)
        if #available(iOS 18.0, *), let ask = prf {
            let each = ask.each.mapValues { prfValues($0) }
            if let s = ask.any {
                request.prf = ASAuthorizationPublicKeyCredentialPRFAssertionInput.inputValues(
                    prfValues(s), perCredentialInputValues: each.isEmpty ? nil : each)
            } else if !each.isEmpty {
                request.prf = ASAuthorizationPublicKeyCredentialPRFAssertionInput.perCredentialInputValues(each)
            }
        }
        #endif
        return request
    }
}

/// One request, up until the person answers it. There is one at a time, as a page has: the next ends the one waiting.
final class PasskeyAsk: NSObject {
    static var up: PasskeyAsk? = nil

    private let controller: ASAuthorizationController
    /// The window it was asked for in, which it is shown over and told in.
    private let pane = Panes.acting
    private let done: V
    private let held: Int
    /// Whether the site asked if the passkey is one a person can sign in with by itself (`credProps`): Apple's all are.
    private let discoverable: Bool
    private var answered = false

    init(_ request: ASAuthorizationRequest, _ discoverable: Bool, _ done: V) {
        controller = ASAuthorizationController(authorizationRequests: [request])
        self.discoverable = discoverable
        self.done = done
        held = RtHeld.hold(done)
        super.init()
        controller.delegate = self
        controller.presentationContextProvider = self
    }

    func begin(_ autofill: Bool) {
        if let before = PasskeyAsk.up {
            before.answer("cancelled")
            if #available(iOS 16.0, tvOS 18.0, *) { before.controller.cancel() }
        }
        PasskeyAsk.up = self
        #if os(iOS)
        if autofill, #available(iOS 16.0, *) {
            controller.performAutoFillAssistedRequests()
            return
        }
        #endif
        uiPressesOver()
        controller.performRequests()
    }

    /// The app told once, on a turn of its own: what it does next may be another request, made while this one is ending.
    fileprivate func answer(_ how: String, _ words: String = "", _ enabled: Int = -1, _ first: Data = Data(),
                            _ second: Data = Data()) {
        if answered { return }
        answered = true
        if PasskeyAsk.up === self { PasskeyAsk.up = nil }
        let done = self.done, held = self.held, pane = self.pane
        DispatchQueue.main.async {
            RtHeld.release(held)
            pane.within { passkeyTell(done, how, words, enabled, first, second) }
        }
    }

    @available(iOS 15.0, tvOS 16.0, *)
    fileprivate func made(_ c: ASAuthorizationPlatformPublicKeyCredentialRegistration) {
        guard let attestation = c.rawAttestationObject else {
            answer("failed", "the passkey came with no attestation object")
            return
        }
        var extensions: [String: Any] = discoverable ? ["credProps": ["rk": true]] : [:]
        var away = false
        var enabled = -1
        var first = Data(), second = Data()
        #if os(iOS)
        if #available(iOS 16.6, *) { away = c.attachment == .crossPlatform }
        if #available(iOS 18.0, *), let prf = c.prf {
            enabled = prf.isSupported ? 1 : 0
            first = keyBytes(prf.first)
            second = keyBytes(prf.second)
            extensions["prf"] = ["enabled": prf.isSupported]
        }
        #endif
        answer("credential", PasskeyJson.credential(c.credentialID,
            PasskeyJson.registration(c.rawClientDataJSON, attestation), extensions, away), enabled, first, second)
    }

    @available(iOS 15.0, tvOS 16.0, *)
    fileprivate func signed(_ c: ASAuthorizationPlatformPublicKeyCredentialAssertion) {
        var response: [String: Any] = ["clientDataJSON": PasskeyJson.text(c.rawClientDataJSON),
                                       "authenticatorData": PasskeyJson.text(c.rawAuthenticatorData ?? Data()),
                                       "signature": PasskeyJson.text(c.signature ?? Data())]
        if let user = c.userID, !user.isEmpty { response["userHandle"] = PasskeyJson.text(user) }
        var away = false
        var first = Data(), second = Data()
        #if os(iOS)
        if #available(iOS 16.6, *) { away = c.attachment == .crossPlatform }
        if #available(iOS 18.0, *), let prf = c.prf {
            first = keyBytes(prf.first)
            second = keyBytes(prf.second)
        }
        #endif
        answer("credential", PasskeyJson.credential(c.credentialID, response, [:], away), -1, first, second)
    }
}

// (in an extension, so that the protocols' main actor is these methods' alone and not the whole class's)
extension PasskeyAsk: ASAuthorizationControllerDelegate, ASAuthorizationControllerPresentationContextProviding {
    func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor {
        pane.window ?? ASPresentationAnchor()
    }

    func authorizationController(controller: ASAuthorizationController,
                                 didCompleteWithAuthorization authorization: ASAuthorization) {
        if #available(iOS 15.0, tvOS 16.0, *) {
            if let c = authorization.credential as? ASAuthorizationPlatformPublicKeyCredentialRegistration {
                made(c)
                return
            }
            if let c = authorization.credential as? ASAuthorizationPlatformPublicKeyCredentialAssertion {
                signed(c)
                return
            }
        }
        answer("failed", "the system answered with something other than a passkey")
    }

    /// The person closing the sheet is told apart from the rest, which come with the system's words: an app the site does
    /// not name has the site and itself named in them, and nothing of the request's.
    func authorizationController(controller: ASAuthorizationController, didCompleteWithError error: Error) {
        let code = (error as? ASAuthorizationError)?.code
        if code == .canceled {
            answer("cancelled")
            return
        }
        if #available(iOS 18.0, tvOS 18.0, *), code == .matchedExcludedCredential {
            answer("failed", "InvalidStateError: this device already has a passkey for the account")
            return
        }
        let why = (error as NSError).localizedFailureReason ?? ""
        let said = error.localizedDescription
        answer("failed", why.isEmpty || said.contains(why) ? said : said + " " + why)
    }
}

private func passkeyBytes(_ v: V) -> Data { Data(rtItems(v).map { UInt8(truncatingIfNeeded: Int(rtDouble($0))) }) }

private func passkeyTell(_ done: V, _ how: String, _ words: String, _ enabled: Int, _ first: Data, _ second: Data) {
    let signed: (Data) -> V = { d in rtArr(d.map { V.vInt(Int(Int8(bitPattern: $0))) }) }
    RtGuard("a passkey", done, [.vStr(how), .vStr(words), .vInt(enabled), signed(first), signed(second)])
}

func uiPasskeySupported() -> V {
    if #available(iOS 15.0, tvOS 16.0, *) { return .vBool(true) }
    return .vBool(false)
}

func uiPasskeyAutofills() -> V {
    #if os(iOS)
    if #available(iOS 16.0, *) { return .vBool(true) }
    #endif
    return .vBool(false)
}

func uiPasskeyAsk(_ mode: V, _ options: V, _ prf: V, _ ids: V, _ firsts: V, _ seconds: V, _ done: V) -> V {
    guard #available(iOS 15.0, tvOS 16.0, *) else {
        passkeyTell(done, "unsupported", "", -1, Data(), Data())
        return .vNull
    }
    do {
        let asked = try PasskeyJson.options(rtS(options))
        var ask = try PasskeyPrfAsk.read(asked)
        if rtB(prf) {
            // the app's own, in place of any the server put there
            var own = PasskeyPrfAsk()
            let first = rtItems(firsts), second = rtItems(seconds)
            for (i, id) in rtItems(ids).enumerated() {
                let after = passkeyBytes(second[i])
                let salts = PasskeySalts(first: passkeyBytes(first[i]), second: after.isEmpty ? nil : after)
                if rtS(id).isEmpty {
                    own.any = salts
                } else {
                    let key = try PasskeyJson.needed(rtS(id), "passkey id for the prf")
                    own.each[key] = salts
                }
            }
            ask = own
        }
        let creating = rtS(mode) == "create"
        let request = try (creating ? PasskeyRequests.registration(asked, ask)
            : PasskeyRequests.assertion(asked, ask))
        let props = (asked["extensions"] as? [String: Any])?["credProps"] as? Bool ?? false
        PasskeyAsk(request, creating && props, done).begin(rtS(mode) == "autofill")
    } catch {
        let why = (error as? PasskeyProblem)?.words ?? error.localizedDescription
        passkeyTell(done, "failed", why, -1, Data(), Data())
    }
    return .vNull
}

// MARK: - another site's page (SignIn)

#if os(iOS)
/// The system's sheet for signing in at another site. ASWebAuthenticationSession and not SFSafariViewController: it has
/// Safari's cookies, so a person signed in to the provider in Safari has only to agree, where the other keeps cookies of
/// its own for each app and would have them type their password again; it takes the redirect to the app's scheme itself,
/// where the other would leave it to a URL type any app may claim; and either is closed by the app. For the cookies the
/// system asks the person first, naming the app and the address's domain, and closes at once where they say no.
final class SignInSheet: NSObject {
    static var up: SignInSheet? = nil
    static var made = 0

    let number: Int
    private var session: ASWebAuthenticationSession? = nil
    /// The window it was asked for in, which it is shown over and told in.
    private let pane = Panes.acting
    private let done: V
    private let held: Int
    private var answered = false

    init(_ done: V) {
        SignInSheet.made += 1
        number = SignInSheet.made
        self.done = done
        held = RtHeld.hold(done)
        super.init()
    }

    /// Up at `url`, until it is sent to an address of `scheme`, or closed; nil for a page that has nowhere to come back
    /// to, which stays up at the server's last page until it is closed.
    func show(_ url: URL, _ scheme: String?) {
        SignInSheet.up?.close()
        SignInSheet.up = self
        let s = ASWebAuthenticationSession(url: url, callbackURLScheme: scheme) { [weak self] back, error in
            if let e = error, (e as? ASWebAuthenticationSessionError)?.code != .canceledLogin {
                print("[ui] SignIn: the sheet ended: " + e.localizedDescription)
            }
            self?.answer(back?.absoluteString ?? "")
        }
        s.presentationContextProvider = self
        session = s
        uiPressesOver()
        if !s.start() {
            print("[ui] SignIn: the sheet would not show")
            answer("")
        }
    }

    func close() {
        answer("")
        session?.cancel()
        session = nil
    }

    private func answer(_ back: String) {
        DispatchQueue.main.async {
            if self.answered { return }
            self.answered = true
            if SignInSheet.up === self { SignInSheet.up = nil }
            RtHeld.release(self.held)
            self.pane.within { RtGuard("a sign-in", self.done, [.vStr(back)]) }
        }
    }
}

extension SignInSheet: ASWebAuthenticationPresentationContextProviding {
    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        pane.window ?? ASPresentationAnchor()
    }
}
#endif

/// An Apple TV has no browser to show a provider's page in.
func uiSignInSupported() -> V {
    #if os(iOS)
    return .vBool(true)
    #else
    return .vBool(false)
    #endif
}

func uiSignInShow(_ url: V, _ scheme: V, _ done: V) -> V {
    #if os(iOS)
    // (the session takes no other scheme: given one, it ends the app)
    if let at = URL(string: rtS(url)), ["https", "http"].contains(at.scheme?.lowercased() ?? "") {
        let sheet = SignInSheet(done)
        let back = rtS(scheme)
        sheet.show(at, back.isEmpty ? nil : back)
        return .vInt(sheet.number)
    }
    print("[ui] SignIn: not a web address")
    #endif
    RtGuard("a sign-in", done, [.vStr("")])
    return .vInt(0)
}

func uiSignInClose(_ number: V) -> V {
    #if os(iOS)
    if let up = SignInSheet.up, up.number == Int(rtDouble(number)) { up.close() }
    #endif
    return .vNull
}
