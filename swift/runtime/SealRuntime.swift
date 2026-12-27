import CryptoKit
import Foundation
import Security

// What is kept sealed (everyui.secure: SecureKeys and SealedStore): a 256-bit key a name in the Keychain, AES-GCM under
// it, and the sealed records on the disk. Nothing of the program is known here and nothing of UIKit, so swift/pincheck
// compiles this file with PinRuntime.swift alone and checks it. Each call may wait on the system, so all are made on
// `SealWork.queue`, one at a time, never on the main queue.

enum SealWork {
    static let queue = DispatchQueue(label: "everyui-sealed", qos: .userInitiated)
}

/// Why something kept sealed could not be kept or read.
struct SealProblem: Error {
    let words: String
}

/// The Keychain refused, with this status.
struct KeychainProblem: Error {
    let status: OSStatus
}

// MARK: - the keys

/// The keys, each a generic password of the app's own, readable once the device has been unlocked after a restart,
/// never moved to another device and never synced. One is asked of the Keychain once a run.
enum SealKeys {
    private static let service = (Bundle.main.bundleIdentifier ?? "everyui") + ".secure-keys"
    private static var held: [String: SymmetricKey] = [:]

    private static func query(_ name: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: service,
         kSecAttrAccount as String: name,
         kSecAttrSynchronizable as String: false]
    }

    /// The key kept under `name`, nil where there is none. Any other trouble is thrown, so that a key the Keychain will
    /// not give now is never taken for one to make again.
    static func find(_ name: String) throws -> SymmetricKey? {
        if let k = held[name] { return k }
        var q = query(name)
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var found: CFTypeRef? = nil
        let status = SecItemCopyMatching(q as CFDictionary, &found)
        if status == errSecItemNotFound { return nil }
        guard status == errSecSuccess else { throw KeychainProblem(status: status) }
        guard let bytes = found as? Data, bytes.count == 32 else { throw KeychainProblem(status: errSecDecode) }
        let k = SymmetricKey(data: bytes)
        held[name] = k
        return k
    }

    /// The key under `name`, made where there is none.
    static func make(_ name: String) throws -> SymmetricKey {
        if let k = try find(name) { return k }
        let k = SymmetricKey(size: .bits256)
        var add = query(name)
        add[kSecValueData as String] = k.withUnsafeBytes { Data($0) }
        add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        let status = SecItemAdd(add as CFDictionary, nil)
        // (made meanwhile by another process of the app's)
        if status == errSecDuplicateItem, let other = try find(name) { return other }
        guard status == errSecSuccess else { throw KeychainProblem(status: status) }
        held[name] = k
        return k
    }

    static func forget(_ name: String) throws {
        held.removeValue(forKey: name)
        let status = SecItemDelete(query(name) as CFDictionary)
        guard status == errSecSuccess || status == errSecItemNotFound else { throw KeychainProblem(status: status) }
    }

    /// Whether the Keychain answers this app at all: 0, or the status it refuses with (one signed with no entitlements
    /// has -34018). Asked after a name no key has, as none begins with a dot.
    static func usable() -> OSStatus {
        let status = SecItemCopyMatching(query(".probe") as CFDictionary, nil)
        return status == errSecItemNotFound ? errSecSuccess : status
    }
}

// MARK: - the sealing

enum Sealing {
    /// The nonce (12 bytes), the ciphertext and the tag (16 bytes).
    static func seal(_ key: SymmetricKey, _ plain: Data) throws -> Data {
        guard let box = try AES.GCM.seal(plain, using: key).combined else {
            throw SealProblem(words: "the sealing gave no bytes")
        }
        return box
    }

    /// What `box` holds, nil where it does not open: sealed under another key, changed, or cut short.
    static func open(_ key: SymmetricKey, _ box: Data) -> Data? {
        guard let sealed = try? AES.GCM.SealedBox(combined: box) else { return nil }
        return try? AES.GCM.open(sealed, using: key)
    }
}

// MARK: - the records

/// The sealed records: a file a record, `<root>/<store>/<id>`, written to a temporary file beside it, synced and renamed
/// over the old one. With `small`, a record of at most `most` bytes is kept there instead while all of those come to no
/// more than `together`: an Apple TV's own defaults, which the system leaves be, where the files are in Caches, which it
/// empties when it wants the room.
final class SealFiles {
    static let most = 8 * 1024
    static let together = 128 * 1024
    private static let prefix = "everyui.sealed."

    private let root: URL
    private let small: UserDefaults?
    private var swept: Set<String> = []

    init(_ root: URL, _ small: UserDefaults?) {
        self.root = root
        self.small = small
    }

    private static var made: [String: SealFiles] = [:]

    /// Those under `named`, or the app's own for "": Application Support on an iPhone and an iPad, kept out of the
    /// backups (whose device alone could open them); an Apple TV's Caches, the one place it has, with its defaults for
    /// the small ones.
    static func at(_ named: String) throws -> SealFiles {
        if let f = made[named] { return f }
        let files: SealFiles
        if !named.isEmpty { files = SealFiles(URL(fileURLWithPath: named, isDirectory: true), nil) }
        else {
            #if os(tvOS)
            let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
            let kept: UserDefaults? = .standard
            #else
            let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            let kept: UserDefaults? = nil
            #endif
            var folder = base.appendingPathComponent("everyui-sealed", isDirectory: true)
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try? folder.setResourceValues(values)
            files = SealFiles(folder, kept)
        }
        made[named] = files
        return files
    }

    private func folder(_ store: String) throws -> URL {
        let dir = root.appendingPathComponent(store, isDirectory: true)
        do { try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true) }
        catch { throw SealProblem(words: "Cannot make a sealed store's directory: " + error.localizedDescription) }
        // what a write cut short left behind, swept away the first time the store is used
        if swept.insert(store).inserted {
            for name in try names(dir) where name.hasPrefix(".") && name.hasSuffix(".tmp") {
                try? FileManager.default.removeItem(at: dir.appendingPathComponent(name))
            }
        }
        return dir
    }

    private func names(_ dir: URL) throws -> [String] {
        do { return try FileManager.default.contentsOfDirectory(atPath: dir.path) }
        catch { throw SealProblem(words: "Cannot read a sealed store: " + error.localizedDescription) }
    }

    private func key(_ store: String, _ id: String) -> String { SealFiles.prefix + store + "/" + id }

    // the small records there, by their keys: a store's, or every one
    private func kept(_ within: String) -> [String: Data] {
        guard let small = small else { return [:] }
        return small.dictionaryRepresentation().compactMapValues { $0 as? Data }.filter { $0.key.hasPrefix(within) }
    }

    func put(_ store: String, _ id: String, _ box: Data) throws {
        let dir = try folder(store)
        let file = dir.appendingPathComponent(id)
        let place = key(store, id)
        if let small = small, box.count <= SealFiles.most {
            let others = kept(SealFiles.prefix).filter { $0.key != place }.values.reduce(0) { $0 + $1.count }
            if others + box.count <= SealFiles.together {
                small.set(box, forKey: place)
                if small.synchronize() {
                    // (it is looked for there first, so a file left here a moment longer is never read for it)
                    try remove(file, dir)
                    return
                }
            }
        }
        try write(box, file, dir, id)
        small?.removeObject(forKey: place)
    }

    /// The record's bytes, nil where there is none.
    func get(_ store: String, _ id: String) throws -> Data? {
        if let box = small?.data(forKey: key(store, id)) { return box }
        let file = try folder(store).appendingPathComponent(id)
        if !FileManager.default.fileExists(atPath: file.path) { return nil }
        do { return try Data(contentsOf: file) }
        catch { throw SealProblem(words: "Cannot read a sealed record: " + error.localizedDescription) }
    }

    func delete(_ store: String, _ id: String) throws {
        small?.removeObject(forKey: key(store, id))
        let dir = try folder(store)
        try remove(dir.appendingPathComponent(id), dir)
    }

    func ids(_ store: String) throws -> [String] {
        let within = key(store, "")
        let filed = try names(try folder(store)).filter { !$0.hasPrefix(".") }
        return Array(Set(filed + kept(within).keys.map { String($0.dropFirst(within.count)) }))
    }

    func clear(_ store: String) throws {
        for place in kept(key(store, "")).keys { small?.removeObject(forKey: place) }
        let dir = try folder(store)
        for name in try names(dir) { try remove(dir.appendingPathComponent(name), dir) }
    }

    private func remove(_ file: URL, _ dir: URL) throws {
        if unlink(file.path) == 0 { SealFiles.sync(dir); return }
        if errno != ENOENT { throw SealFiles.trouble("remove a sealed record") }
    }

    private func write(_ box: Data, _ file: URL, _ dir: URL, _ id: String) throws {
        let temp = dir.appendingPathComponent("." + String(id.prefix(64)) + "." + UUID().uuidString + ".tmp")
        let fd = open(temp.path, O_WRONLY | O_CREAT | O_EXCL, 0o600)
        if fd < 0 { throw SealFiles.trouble("write a sealed record") }
        var ok = true
        box.withUnsafeBytes { (all: UnsafeRawBufferPointer) in
            var at = 0
            while ok && at < all.count {
                let n = Darwin.write(fd, all.baseAddress! + at, all.count - at)
                if n > 0 { at += n } else if n == 0 || errno != EINTR { ok = false }
            }
        }
        // (fsync alone leaves it in the drive's own cache)
        if ok && fcntl(fd, F_FULLFSYNC) != 0 { ok = fsync(fd) == 0 }
        let why = SealFiles.trouble("write a sealed record")
        if close(fd) != 0 { ok = false }
        if !ok {
            unlink(temp.path)
            throw why
        }
        // in the same directory a rename is atomic, replacing the old record
        if rename(temp.path, file.path) != 0 {
            let refused = SealFiles.trouble("put a sealed record in place")
            unlink(temp.path)
            throw refused
        }
        SealFiles.sync(dir)
    }

    private static func trouble(_ what: String) -> SealProblem {
        SealProblem(words: "Cannot " + what + ": " + String(cString: strerror(errno)))
    }

    // the rename and the removal made durable
    private static func sync(_ dir: URL) {
        let fd = open(dir.path, O_RDONLY)
        if fd < 0 { return }
        _ = fsync(fd)
        close(fd)
    }
}
