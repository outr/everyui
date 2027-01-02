// everyui — the Swift runtime for Scala emitted by everyui's compiler (Swift spike).
//
// The emitted Swift follows the same object model as the Roku channel, so this file follows roku's
// ScalaRuntime.brs: one dynamic value type `V`; an instance is its fields, in numbered slots, and its class's
// name, tag and methods, held once for all of them (`Obj`, `Shape`, `Cls`); a closure is `{ fn, env }`; methods take the receiver as an explicit first argument; and
// the Scala stdlib shims (equality and identity, Option, Try, Set, object-keyed Map, ThreadLocal,
// AtomicBoolean, Promise) sit on top.
//
// Memory: Swift frees by reference counting and never collects cycles, and reactify's dependency graph is
// cyclic by design. Every reference the emitted code holds lives in an `Obj`'s fields or an `Arr`'s items,
// so the object graph is fully visible: `rtCollectCycles(roots)` marks what is reachable from the roots and
// clears every other object's fields, breaking its cycles. It must only run where no emitted code is on the
// stack — between frames, or between calls into the program — since a Swift local is not a root.
//
// Every instance sits on an intrusive doubly-linked list (unowned links, unlinked in `deinit`, so acyclic
// garbage still goes the moment reference counting drops it) and carries a mark epoch; a collection is one
// traversal from the roots stamping the epoch, then one walk of the list clearing whatever it did not stamp.
// No allocation, no hashing and no weak loads per object, so the cost is a few hundred nanoseconds each.

import Foundation

// MARK: - values

enum V {
    case vNull
    case vBool(Bool)
    case vInt(Int)
    case vDbl(Double)
    indirect case vStr(String)
    case vObj(Obj)
    case vArr(Arr)
    case vFn(Fn)
    /** A platform object behind a `@native` facade (a UIKit view): opaque, compared by identity. */
    case vRef(AnyObject)

    /// A field or a method by its name's number: what the emitted code writes.
    subscript(_ key: Name) -> V {
        @inline(__always) get {
            if case .vObj(let o) = self { return o.get(key.id) }
            return .vNull
        }
        @inline(__always) nonmutating set {
            if case .vObj(let o) = self { o.set(key.id, newValue) }
            else { rtMistake("no object to set '\(Names.text(key.id))' on: \(rtKindName(self))") }
        }
    }

    subscript(_ key: String) -> V {
        get {
            if case .vObj(let o) = self { return o.find(key) ?? .vNull }
            return .vNull
        }
        nonmutating set {
            if case .vObj(let o) = self { o.put(key, newValue) }
            else { rtMistake("no object to set '\(key)' on: \(rtKindName(self))") }
        }
    }

    subscript(_ index: V) -> V {
        get {
            switch (self, index) {
            case (.vArr(let a), .vInt(let i)): return a.at(i)
            case (.vObj(let o), _): return o.find(rtS(index)) ?? .vNull
            default: return .vNull
            }
        }
        nonmutating set {
            switch (self, index) {
            case (.vArr(let a), .vInt(let i)):
                while a.items.count <= i { a.items.append(.vNull) }
                a.items[i] = newValue
            case (.vObj(let o), _): o.put(rtS(index), newValue)
            default: rtMistake("nothing to set an element of: \(rtKindName(self))")
            }
        }
    }

    /// An element by a number the emitted code has as Swift's own.
    subscript(_ index: Int) -> V {
        if case .vArr(let a) = self { return a.at(index) }
        return keyed(index)
    }
    @inline(never) private func keyed(_ index: Int) -> V { self[V.vInt(index)] }

    /// A method slot called: handed its arguments as they are where it takes as many as it is given (`Fn.Code`), and
    /// through an array, those missing null, where it does not. One for each number of them; for a method of more than
    /// ten the emitter writes one beside the program (SwiftEmitter.wideSlots).
    @inline(__always) func callAsFunction() throws -> V {
        if case .vFn(let f) = self {
            if case .f0(let g) = f.code { return try g() }
            return try f.call([])
        }
        throw rtNotAFunction(self)
    }
    @inline(__always) func callAsFunction(_ p0: V) throws -> V {
        if case .vFn(let f) = self {
            if case .f1(let g) = f.code { return try g(p0) }
            return try f.call([p0])
        }
        throw rtNotAFunction(self)
    }
    @inline(__always) func callAsFunction(_ p0: V, _ p1: V) throws -> V {
        if case .vFn(let f) = self {
            if case .f2(let g) = f.code { return try g(p0, p1) }
            if case .closure(let g) = f.code { return try g(p0, p1[0], p1[1], p1) }
            return try f.call([p0, p1])
        }
        throw rtNotAFunction(self)
    }
    @inline(__always) func callAsFunction(_ p0: V, _ p1: V, _ p2: V) throws -> V {
        if case .vFn(let f) = self {
            if case .f3(let g) = f.code { return try g(p0, p1, p2) }
            return try f.call([p0, p1, p2])
        }
        throw rtNotAFunction(self)
    }
    @inline(__always) func callAsFunction(_ p0: V, _ p1: V, _ p2: V, _ p3: V) throws -> V {
        if case .vFn(let f) = self {
            if case .f4(let g) = f.code { return try g(p0, p1, p2, p3) }
            return try f.call([p0, p1, p2, p3])
        }
        throw rtNotAFunction(self)
    }
    @inline(__always) func callAsFunction(_ p0: V, _ p1: V, _ p2: V, _ p3: V, _ p4: V) throws -> V {
        if case .vFn(let f) = self {
            if case .f5(let g) = f.code { return try g(p0, p1, p2, p3, p4) }
            return try f.call([p0, p1, p2, p3, p4])
        }
        throw rtNotAFunction(self)
    }
    @inline(__always) func callAsFunction(_ p0: V, _ p1: V, _ p2: V, _ p3: V, _ p4: V, _ p5: V) throws -> V {
        if case .vFn(let f) = self {
            if case .f6(let g) = f.code { return try g(p0, p1, p2, p3, p4, p5) }
            return try f.call([p0, p1, p2, p3, p4, p5])
        }
        throw rtNotAFunction(self)
    }
    @inline(__always) func callAsFunction(_ p0: V, _ p1: V, _ p2: V, _ p3: V, _ p4: V, _ p5: V, _ p6: V) throws -> V {
        if case .vFn(let f) = self {
            if case .f7(let g) = f.code { return try g(p0, p1, p2, p3, p4, p5, p6) }
            return try f.call([p0, p1, p2, p3, p4, p5, p6])
        }
        throw rtNotAFunction(self)
    }
    @inline(__always) func callAsFunction(_ p0: V, _ p1: V, _ p2: V, _ p3: V, _ p4: V, _ p5: V, _ p6: V, _ p7: V) throws -> V {
        if case .vFn(let f) = self {
            if case .f8(let g) = f.code { return try g(p0, p1, p2, p3, p4, p5, p6, p7) }
            return try f.call([p0, p1, p2, p3, p4, p5, p6, p7])
        }
        throw rtNotAFunction(self)
    }
    @inline(__always) func callAsFunction(_ p0: V, _ p1: V, _ p2: V, _ p3: V, _ p4: V, _ p5: V, _ p6: V, _ p7: V, _ p8: V) throws -> V {
        if case .vFn(let f) = self {
            if case .f9(let g) = f.code { return try g(p0, p1, p2, p3, p4, p5, p6, p7, p8) }
            return try f.call([p0, p1, p2, p3, p4, p5, p6, p7, p8])
        }
        throw rtNotAFunction(self)
    }
    @inline(__always) func callAsFunction(_ p0: V, _ p1: V, _ p2: V, _ p3: V, _ p4: V, _ p5: V, _ p6: V, _ p7: V, _ p8: V, _ p9: V) throws -> V {
        if case .vFn(let f) = self {
            if case .f10(let g) = f.code { return try g(p0, p1, p2, p3, p4, p5, p6, p7, p8, p9) }
            return try f.call([p0, p1, p2, p3, p4, p5, p6, p7, p8, p9])
        }
        throw rtNotAFunction(self)
    }

    /** A Boolean used as a condition. */
    var rtTrue: Bool {
        if case .vBool(let b) = self { return b }
        return false
    }
}

/// A field's or a method's name as its number: the emitter numbers every name the program writes (`rtAppNames`, after
/// the runtime's own, `rtFixedNames`), so a field is found by a number and no name is hashed.
struct Name {
    let id: Int
    @inline(__always) init(_ id: Int) { self.id = id }

    // (each its place in rtFixedNames)
    static var cls: Name { Name(0) }
    static var isa: Name { Name(1) }
    static var fields: Name { Name(2) }
    static var map: Name { Name(3) }
    static var fn: Name { Name(4) }
    static var env: Name { Name(5) }
    static var n__cls: Name { Name(0) }
    static var n__isa: Name { Name(1) }
    static var n__fields: Name { Name(2) }
    static var n__map: Name { Name(3) }
    static var n_fn: Name { Name(4) }
    static var n_env: Name { Name(5) }
    static var n__1: Name { Name(6) }
    static var n__2: Name { Name(7) }
    static var n_toString: Name { Name(8) }
    static var n_message: Name { Name(9) }
    static var n__name: Name { Name(10) }
    static var n_ms: Name { Name(11) }
    static var n_done: Name { Name(12) }
    static var n_v: Name { Name(13) }
    static var n_th: Name { Name(14) }
    static var n__miss: Name { Name(15) }
    static var n_compare: Name { Name(16) }
    static var n_value: Name { Name(17) }
    static var n_error: Name { Name(18) }
    static var n_entries: Name { Name(19) }
    static var n__index: Name { Name(20) }
    static var n_k: Name { Name(21) }
    static var n_xs: Name { Name(22) }
    static var n_m: Name { Name(23) }
    static var n_s: Name { Name(24) }
    static var n_ok: Name { Name(25) }
    static var n_waiters: Name { Name(26) }
    static var n_run: Name { Name(27) }
    static var n_fired: Name { Name(28) }
    static var n_self: Name { Name(29) }
    static var n_kind: Name { Name(30) }
    static var n_inner: Name { Name(31) }
    static var n_key: Name { Name(32) }
    static var n_r: Name { Name(33) }
    static var n_what: Name { Name(34) }
    static var n_keys: Name { Name(35) }
    static var n_slots: Name { Name(36) }
    static var n_rws: Name { Name(37) }
    static var n_defs: Name { Name(38) }
    static var n_has: Name { Name(39) }
    static var n_ctor: Name { Name(40) }
    static var n_cls: Name { Name(41) }
    static var n_names: Name { Name(42) }
    static var n_values: Name { Name(43) }
    static var n_mode: Name { Name(44) }
    static var n_cs: Name { Name(45) }
    static var n_field: Name { Name(46) }
    static var n_wires: Name { Name(47) }
    static var n_leaves: Name { Name(48) }
    static var n_nested: Name { Name(49) }
    static var n_w: Name { Name(50) }
    static var n_tags: Name { Name(51) }
    static var n_wrap: Name { Name(52) }
    static var n__enum: Name { Name(53) }
    static var n_ordinal: Name { Name(54) }
    static var n_items: Name { Name(55) }
    static var n_groups: Name { Name(56) }
    static var n_initialValue: Name { Name(57) }
    static var n___tlSet: Name { Name(58) }
    static var n___tlValue: Name { Name(59) }
    static var n_callbacks: Name { Name(60) }
    static var n__3: Name { Name(61) }
    static var n__4: Name { Name(62) }
    static var n_exception: Name { Name(63) }
    static var n_name: Name { Name(64) }
    static var n__5: Name { Name(65) }
    static var n__6: Name { Name(66) }
    static var n__7: Name { Name(67) }
    static var n__8: Name { Name(68) }
    static var n__9: Name { Name(69) }
    static var n___wkSet: Name { Name(70) }
    static var n___wkValue: Name { Name(71) }
}

/// The names the runtime itself writes by number, first in every program's numbering: the emitter reads them here
/// (project/SwiftEmitterDerivation.scala).
let rtFixedNames: [String] = ["_cls", "_isa", "_fields", "_map", "fn", "env", "_1", "_2", "toString", "message", "_name", "ms", "done", "v", "th", "_miss", "compare", "value", "error", "entries", "_index", "k", "xs", "m", "s", "ok", "waiters", "run", "fired", "self", "kind", "inner", "key", "r", "what", "keys", "slots", "rws", "defs", "has", "ctor", "cls", "names", "values", "mode", "cs", "field", "wires", "leaves", "nested", "w", "tags", "wrap", "_enum", "ordinal", "items", "groups", "initialValue", "__tlSet", "__tlValue", "callbacks", "_3", "_4", "exception", "name", "_5", "_6", "_7", "_8", "_9", "__wkSet", "__wkValue"]

enum Names {
    @exclusivity(unchecked) private static var all: [String] = rtFixedNames + rtAppNames
    @exclusivity(unchecked) private static var ids: [String: Int] = {
        var ids = [String: Int](minimumCapacity: all.count * 2)
        for (i, name) in all.enumerated() { ids[name] = i }
        return ids
    }()
    /// How many the program was numbered with.
    static let emitted = rtFixedNames.count + rtAppNames.count

    static func text(_ id: Int) -> String { all[id] }
    static func known(_ name: String) -> Int? { ids[name] }
    /// The number of a name written in the runtime's own code, given one where the program has none for it.
    static func id(_ name: String) -> Int {
        if let id = ids[name] { return id }
        all.append(name)
        ids[name] = all.count - 1
        return all.count - 1
    }
}

/// Fields as they are written in the code, in their order.
struct Fields: ExpressibleByDictionaryLiteral {
    let all: [(String, V)]
    init(dictionaryLiteral elements: (String, V)...) { all = elements }
}

/// The same, their names the runtime's own by number.
struct NamedFields: ExpressibleByDictionaryLiteral {
    let all: [(Name, V)]
    init(dictionaryLiteral elements: (Name, V)...) { all = elements }
}

/// Where each of some names is, by its number: an open-addressed table, never changed once made and never freed.
struct Places {
    private let at: UnsafeMutablePointer<Int32>   // a name's number, then its place; -1 where there is none
    private let mask: Int

    init(_ keys: [Int]) {
        var size = 4
        while size < keys.count * 2 { size *= 2 }
        mask = size - 1
        at = .allocate(capacity: size * 2)
        at.initialize(repeating: -1, count: size * 2)
        for (i, k) in keys.enumerated() {
            var h = k & mask
            while at[h * 2] >= 0 { h = (h + 1) & mask }
            at[h * 2] = Int32(k)
            at[h * 2 + 1] = Int32(i)
        }
    }

    /// No names at all: what a shape has before its own is made.
    static let none = Places([])
    var isNone: Bool { at == Places.none.at }

    @inline(__always) func find(_ id: Int) -> Int {
        var h = id & mask
        while true {
            let k = Int(at[h * 2])
            if k == id { return Int(at[h * 2 + 1]) }
            if k < 0 { return -1 }
            h = (h + 1) & mask
        }
    }
}

/// A type's tag, `|Nav|`, as a test or a cast asks for it: made once each, and known to a class by its number.
final class Tag {
    let text: String
    let id: Int
    @exclusivity(unchecked) private static var all: [String: Int] = [:]
    init(_ text: String) {
        self.text = text
        if let known = Tag.all[text] { id = known } else {
            id = Tag.all.count
            Tag.all[text] = id
        }
    }
}

/// What a class gives every instance of it: its name, its tag (`_isa`), its fields' names and its methods, held once.
/// Each instance had a copy of them all, a function made and a name hashed for each: some thirty for a `Var`.
/// One is made the first time its class is (`rtCls`), and never freed.
final class Cls {
    let keys: [Int]
    let values: UnsafeMutablePointer<V>
    let places: Places
    let root = Shape([])
    /// How many fields an instance has come to have: what the next is given room for.
    @exclusivity(unchecked) var room = 2
    let hasMethods: Bool
    private let tags: String?
    @exclusivity(unchecked) private var answers: [Int8] = []

    init(_ all: [(Int, V)]) {
        var last: [Int: V] = [:], order: [Int] = []
        for (k, v) in all {
            if last[k] == nil { order.append(k) }
            last[k] = v
        }
        keys = order
        values = .allocate(capacity: max(1, order.count))
        for (i, k) in order.enumerated() { (values + i).initialize(to: last[k]!) }
        places = Places(order)
        hasMethods = last.values.contains { if case .vFn = $0 { return true }; return false }
        if case .vStr(let s)? = last[Name.isa.id] { tags = s } else { tags = nil }
    }

    /// Whether `tag` is among the class's own and its ancestors' names; nil where the class says none.
    func isA(_ tag: Tag) -> Bool? {
        if tag.id < answers.count {
            let known = answers[tag.id]
            if known != 0 { return known > 0 }
        }
        guard let tags = tags else { return nil }
        while answers.count <= tag.id { answers.append(0) }
        let is_ = tags.contains(tag.text)
        answers[tag.id] = is_ ? 1 : -1
        return is_
    }
}

/// The names of an object's fields in the order they were first written, one for every object written so (its class's
/// instances, a closure's environments). Never freed: there are as many as the code has ways of writing fields. It is
/// plain memory and no class's instance, which Swift would hold and let go of at each field read.
struct Shape: Equatable {
    struct Body {
        let keys: [Int]
        /// `Places.none` until a field is first looked for: an object on its way to more fields is only written.
        var places = Places.none
        /// The shape after the last name written to one of this: an object being made writes the same next field as
        /// the one before it did, and that name is then no field of this shape's, so nothing is looked up.
        var lastId = -1
        var lastNext: UnsafeMutablePointer<Body>? = nil
        var nexts: [Int: Shape] = [:]
    }
    let body: UnsafeMutablePointer<Body>

    static let empty = Shape([])
    static let closure = Shape.of([Name.fn.id, Name.env.id])
    static let function = Shape.of([Name.fn.id])
    static let pair = Shape.of([6, 7])   // `_1`, `_2`

    init(_ keys: [Int]) {
        body = .allocate(capacity: 1)
        body.initialize(to: Body(keys: keys))
    }
    @inline(__always) init(at body: UnsafeMutablePointer<Body>) { self.body = body }

    static func of(_ ids: [Int]) -> Shape { ids.reduce(empty) { $0.next($1) } }

    var keys: [Int] { body.pointee.keys }

    /// Where its fields are, worked out the first time one is looked for.
    var places: Places {
        if body.pointee.places.isNone { body.pointee.places = Places(keys) }
        return body.pointee.places
    }

    func next(_ id: Int) -> Shape {
        let s = body.pointee.nexts[id] ?? Shape(keys + [id])
        body.pointee.nexts[id] = s
        body.pointee.lastId = id
        body.pointee.lastNext = s.body
        return s
    }
}

/// An object: its fields in slots, its shape saying which is where; its class, where it is an instance of one, with what
/// all of them have (`Cls`), which a field of its own by the same name comes before; and, for data whose names are not
/// the code's (JSON, a map by its keys), those by their names (`bag`). Its storage is not checked for overlapping access
/// (`@exclusivity(unchecked)`: a third of the time of a program of many small objects): one thread runs the program, and
/// nothing here calls out of itself while it has hold of a field.
///
/// Its fields are in the object itself, after what it has of its own (`ManagedBuffer`): read in the one trip to memory
/// that the object is, and made with it. One that comes to have more than it was made with room for keeps them apart.
final class Obj: ManagedBuffer<Obj.Head, V> {
    struct Head {
        var shape: Shape
        var cls: Unmanaged<Cls>?
        /// Where the fields are: after this, or, once they outgrew that, apart.
        var slots: UnsafeMutablePointer<V>
        var count: Int32 = 0
        var room: Int32
        var mark: UInt32 = 0
        /// The global table alone: a slot for each name of the program's, by its number, null where it has no value.
        var everyName = false
        var apart = false
        var kept = false
        var bag: [String: V]? = nil
        /// The list of every object, by their heads: plain addresses, which nothing holds or lets go of.
        var prev: UnsafeMutablePointer<Head>
        var next: UnsafeMutablePointer<Head>
    }
    /// (by its address: a plain `header` is checked for overlapping access)
    @inline(__always) private var head: UnsafeMutablePointer<Head> { withUnsafeMutablePointerToHeader { $0 } }
    @inline(__always) var shape: Shape { head.pointee.shape }
    @inline(__always) var cls: Unmanaged<Cls>? { head.pointee.cls }
    @inline(__always) var slots: UnsafeMutablePointer<V> { head.pointee.slots }
    @inline(__always) var count: Int { Int(head.pointee.count) }
    @inline(__always) private var everyName: Bool { head.pointee.everyName }
    @inline(__always) var bag: [String: V]? {
        get { head.pointee.bag }
        _modify { yield &head.pointee.bag }
    }
    @inline(__always) var mark: UInt32 {
        get { head.pointee.mark }
        set { head.pointee.mark = newValue }
    }
    @inline(__always) static func make(shape: Shape, cls: Unmanaged<Cls>?, room: Int) -> Obj {
        // link before the list's sentinel
        let first = Rt.sentinel, tail = first.pointee.prev
        let made = Obj.create(minimumCapacity: room) { _ in
            Head(shape: shape, cls: cls, slots: UnsafeMutablePointer(bitPattern: 8)!, room: Int32(room), prev: tail,
                 next: first)
        }
        let o = unsafeDowncast(made, to: Obj.self), h = o.head
        h.pointee.slots = o.withUnsafeMutablePointerToElements { $0 }
        tail.pointee.next = h
        first.pointee.prev = h
        Rt.live += 1
        Rt.allocated += 1
        Rt.allocatedTotal += 1
        return o
    }

    /** The list's sentinel, the head of no object: links to itself, never marked, never collected. */
    static func makeSentinel() -> UnsafeMutablePointer<Head> {
        let h = UnsafeMutablePointer<Head>.allocate(capacity: 1)
        h.initialize(to: Head(shape: Shape.empty, cls: nil, slots: UnsafeMutablePointer(bitPattern: 8)!, room: 0, prev: h,
                              next: h))
        return h
    }

    /// How far into an object its head is.
    private static let headAt: Int = {
        let one = Obj.make(shape: Shape.empty, cls: nil, room: 1)
        return UnsafeRawPointer(one.head) - UnsafeRawPointer(Unmanaged.passUnretained(one).toOpaque())
    }()
    /// Every object alive that is not marked `epoch`.
    static func unmarked(_ epoch: UInt32) -> [Obj] {
        var found: [Obj] = []
        var h = Rt.sentinel.pointee.next
        while h != Rt.sentinel {
            if h.pointee.mark != epoch && !h.pointee.kept {
                found.append(Unmanaged<Obj>.fromOpaque(UnsafeRawPointer(h) - headAt).takeUnretainedValue())
            }
            h = h.pointee.next
        }
        return found
    }

    static func global() -> Obj {
        let o = Obj.make(shape: Shape.empty, cls: nil, room: Names.emitted)
        o.slots.initialize(repeating: .vNull, count: Names.emitted)
        o.head.pointee.count = Int32(Names.emitted)
        o.head.pointee.everyName = true
        o.set(Name.cls.id, .vStr("Global"))
        return o
    }

    deinit {
        let h = head
        h.pointee.slots.deinitialize(count: Int(h.pointee.count))
        if h.pointee.apart { h.pointee.slots.deallocate() }
        h.pointee.prev.pointee.next = h.pointee.next
        h.pointee.next.pointee.prev = h.pointee.prev
        Rt.live -= 1
    }

    /// The slot of a field of its own; -1 where it has none.
    @inline(__always) private func own(_ id: Int) -> Int {
        everyName ? (id < count ? id : -1) : shape.places.find(id)
    }

    /// (What is rare is in functions of its own, never inlined: with their calls in it, a read held the object, and let
    /// it go, for them.)
    @inline(__always) func get(_ id: Int) -> V {
        let h = head
        if !h.pointee.everyName {
            let i = h.pointee.shape.body.pointee.places.find(id)
            if i >= 0 { return h.pointee.slots[i] }
        }
        return missed(id)
    }
    @inline(never) private func missed(_ id: Int) -> V {
        let i = own(id)
        if i >= 0 { return slots[i] }
        // (a closure that is its own `env`)
        if id == Name.env.id && own(Name.fn.id) >= 0 { return .vObj(self) }
        return beyond(id) ?? .vNull
    }
    /// What this closure, `me`, is called with: what it was made to hold apart, or itself.
    @inline(__always) func held(_ me: V) -> V {
        let i = shape.body.pointee.places.find(Name.env.id)
        return i >= 0 ? slots[i] : me
    }
    /// Never the collector's: one the program holds by no object, made once.
    func keep() { head.pointee.kept = true }

    /// What it has by a name that is no field of its own: by the bag, or its class's.
    @inline(__always) private func beyond(_ id: Int) -> V? {
        if bag != nil, let v = bag![Names.text(id)] { return v }
        return cls?._withUnsafeGuaranteedRef {
            let i = $0.places.find(id)
            return i >= 0 ? $0.values[i] : nil
        }
    }

    func look(_ id: Int) -> V? {
        let i = own(id)
        if i >= 0 {
            if everyName, case .vNull = slots[i] { return nil }
            return slots[i]
        }
        return beyond(id)
    }
    func has(_ id: Int) -> Bool { look(id) != nil }

    @inline(__always) func set(_ id: Int, _ v: V) {
        let h = head, body = h.pointee.shape.body
        if !h.pointee.everyName {
            let i = body.pointee.places.find(id)
            if i >= 0 {
                h.pointee.slots[i] = v
                return
            }
            if body.pointee.lastId == id && h.pointee.count < h.pointee.room && h.pointee.bag == nil {
                (h.pointee.slots + Int(h.pointee.count)).initialize(to: v)
                h.pointee.count += 1
                h.pointee.shape = Shape(at: body.pointee.lastNext!)
                return
            }
        }
        add(id, v)
    }
    @inline(never) private func add(_ id: Int, _ v: V) {
        let i = own(id)
        if i >= 0 {
            slots[i] = v
        } else if bag != nil || everyName {
            put(Names.text(id), v)
        } else {
            if count == Int(head.pointee.room) { grow() }
            let h = head, next = h.pointee.shape.next(id)
            (h.pointee.slots + Int(h.pointee.count)).initialize(to: v)
            h.pointee.count += 1
            h.pointee.shape = next
        }
    }
    @inline(never) private func grow() {
        let h = head, room = max(4, Int(h.pointee.room) * 2)
        let more = UnsafeMutablePointer<V>.allocate(capacity: room)
        more.moveInitialize(from: slots, count: count)
        if h.pointee.apart { slots.deallocate() }
        h.pointee.slots = more
        h.pointee.apart = true
        h.pointee.room = Int32(room)
        cls?._withUnsafeGuaranteedRef { if $0.room < room { $0.room = room } }
    }

    @inline(__always) private func took(_ n: Int) { head.pointee.count = Int32(n) }

    /// By a name that is only known as text.
    func find(_ key: String) -> V? {
        if let id = Names.known(key) { return look(id) }
        return bag?[key]
    }
    func put(_ key: String, _ v: V) {
        if let id = Names.known(key) {
            let i = own(id)
            if i >= 0 {
                slots[i] = v
                return
            }
        }
        if bag == nil { bag = [:] }
        bag![key] = v
    }
    func remove(_ key: String) { bag?[key] = nil }

    func clear() {
        let h = head
        h.pointee.slots.deinitialize(count: Int(h.pointee.count))
        h.pointee.count = 0
        h.pointee.shape = Shape.empty
        h.pointee.cls = nil
        h.pointee.bag = nil
        h.pointee.everyName = false
    }

    func copy() -> Obj {
        let o = Obj.make(shape: shape, cls: cls, room: max(1, count))
        o.slots.initialize(from: slots, count: count)
        o.took(count)
        o.bag = bag
        return o
    }

    /// Everything it answers to, by name: its own and its class's. Made each time, for the helpers that walk an object.
    var fields: [String: V] {
        var d = bag ?? [:]
        for i in 0..<count {
            if everyName { if case .vNull = slots[i] {} else { d[Names.text(i)] = slots[i] } }
            else { d[Names.text(shape.keys[i])] = slots[i] }
        }
        cls?._withUnsafeGuaranteedRef {
            for (i, k) in $0.keys.enumerated() where d[Names.text(k)] == nil { d[Names.text(k)] = $0.values[i] }
        }
        return d
    }

    /// An object of a known shape: `n` slots written by `fill`.
    @inline(__always) static func made(_ s: Shape, _ c: Unmanaged<Cls>?, _ n: Int,
                                       _ fill: (UnsafeMutablePointer<V>) -> Void) -> V {
        let o = Obj.make(shape: s, cls: c, room: n)
        fill(o.slots)
        o.took(n)
        return .vObj(o)
    }
}

/// What the emitted code writes for a class (`rtCls`, once), an instance of it (`rtNewOf`), and an object written whole:
/// a closure's environment or a case class's instance, its class's part in `c` (`rtMake`).
@inline(never) func rtCls(_ all: [(Int, V)]) -> Unmanaged<Cls> { Unmanaged.passRetained(Cls(all)) }
@inline(__always) func rtNewOf(_ c: Unmanaged<Cls>) -> V {
    c._withUnsafeGuaranteedRef { .vObj(Obj.make(shape: $0.root, cls: c, room: $0.room)) }
}
@inline(__always) func rtMake(_ s: Shape, _ a: V, of c: Unmanaged<Cls>? = nil) -> V {
    Obj.made(s, c, 1) { $0.initialize(to: a) }
}
@inline(__always) func rtMake(_ s: Shape, _ a: V, _ b: V, of c: Unmanaged<Cls>? = nil) -> V {
    Obj.made(s, c, 2) {
        $0.initialize(to: a)
        ($0 + 1).initialize(to: b)
    }
}
@inline(__always) func rtMake(_ s: Shape, _ a: V, _ b: V, _ d: V, of c: Unmanaged<Cls>? = nil) -> V {
    Obj.made(s, c, 3) {
        $0.initialize(to: a)
        ($0 + 1).initialize(to: b)
        ($0 + 2).initialize(to: d)
    }
}
@inline(__always) func rtMake(_ s: Shape, _ v0: V, _ v1: V, _ v2: V, _ v3: V, of c: Unmanaged<Cls>? = nil) -> V {
    Obj.made(s, c, 4) {
        $0.initialize(to: v0)
        ($0 + 1).initialize(to: v1)
        ($0 + 2).initialize(to: v2)
        ($0 + 3).initialize(to: v3)
    }
}
@inline(__always) func rtMake(_ s: Shape, _ v0: V, _ v1: V, _ v2: V, _ v3: V, _ v4: V, of c: Unmanaged<Cls>? = nil) -> V {
    Obj.made(s, c, 5) {
        $0.initialize(to: v0)
        ($0 + 1).initialize(to: v1)
        ($0 + 2).initialize(to: v2)
        ($0 + 3).initialize(to: v3)
        ($0 + 4).initialize(to: v4)
    }
}
@inline(__always) func rtMake(_ s: Shape, _ v0: V, _ v1: V, _ v2: V, _ v3: V, _ v4: V, 
                                    _ v5: V, of c: Unmanaged<Cls>? = nil) -> V {
    Obj.made(s, c, 6) {
        $0.initialize(to: v0)
        ($0 + 1).initialize(to: v1)
        ($0 + 2).initialize(to: v2)
        ($0 + 3).initialize(to: v3)
        ($0 + 4).initialize(to: v4)
        ($0 + 5).initialize(to: v5)
    }
}
@inline(__always) func rtMake(_ s: Shape, _ v0: V, _ v1: V, _ v2: V, _ v3: V, _ v4: V, 
                                    _ v5: V, _ v6: V, of c: Unmanaged<Cls>? = nil) -> V {
    Obj.made(s, c, 7) {
        $0.initialize(to: v0)
        ($0 + 1).initialize(to: v1)
        ($0 + 2).initialize(to: v2)
        ($0 + 3).initialize(to: v3)
        ($0 + 4).initialize(to: v4)
        ($0 + 5).initialize(to: v5)
        ($0 + 6).initialize(to: v6)
    }
}
@inline(__always) func rtMake(_ s: Shape, _ v0: V, _ v1: V, _ v2: V, _ v3: V, _ v4: V, 
                                    _ v5: V, _ v6: V, _ v7: V, of c: Unmanaged<Cls>? = nil) -> V {
    Obj.made(s, c, 8) {
        $0.initialize(to: v0)
        ($0 + 1).initialize(to: v1)
        ($0 + 2).initialize(to: v2)
        ($0 + 3).initialize(to: v3)
        ($0 + 4).initialize(to: v4)
        ($0 + 5).initialize(to: v5)
        ($0 + 6).initialize(to: v6)
        ($0 + 7).initialize(to: v7)
    }
}
func rtMake(_ s: Shape, all: [V], of c: Unmanaged<Cls>? = nil) -> V {
    Obj.made(s, c, all.count) { at in for (i, v) in all.enumerated() { (at + i).initialize(to: v) } }
}

/// What lists made from one another by adding at one end share: the first is `all[0]`, and one with `n` of them has those
/// before `n` and does not see what is after. `front` where they were added at the front: the list's first is the last.
final class Spine {
    @exclusivity(unchecked) var all: [V]
    let front: Bool
    init(_ all: [V], front: Bool) {
        self.all = all
        self.front = front
    }
}

/// A list. Its items are an array, copied where a list is made from another; but a long one that is added to at one end,
/// or whose first is taken off, is made of the same storage (`Spine`), as Scala's own are: a list built an item at a
/// time, or walked by its head and tail, was copied whole at each step, which for the words of a screen of two thousand
/// rows was an eighth of the time it took.
final class Arr {
    @exclusivity(unchecked) private var all: [V]
    /// Whether `all` holds the items: not yet, for one made of a spine that nothing has read whole.
    @exclusivity(unchecked) private var made = true
    @exclusivity(unchecked) private var spine: Spine?
    @exclusivity(unchecked) private var spineCount = 0
    /// (any change to them lets go of what was known of them by identity)
    var items: [V] {
        @inline(__always) get { made ? all : make() }
        @inline(__always) set {
            change()
            all = newValue
        }
        @inline(__always) _modify {
            change()
            yield &all
        }
    }
    @inline(__always) var count: Int { made ? all.count : spineCount }
    /// The item at `i`, null where there is none.
    @inline(__always) func at(_ i: Int) -> V {
        if made { return i >= 0 && i < all.count ? all[i] : .vNull }
        return shared(at: i)
    }
    @inline(never) private func shared(at i: Int) -> V {
        guard let s = spine, i >= 0, i < spineCount else { return .vNull }
        return s.all[s.front ? spineCount - 1 - i : i]
    }
    @exclusivity(unchecked) var mark: UInt32 = 0
    /// Whether `ids` was worked out for the items as they are, and, where every item is an object compared by identity
    /// (`rtIdentityObj`), their identities; nil where one is not. Made the first time a large set is looked in
    /// (`rtSetHas`) and carried on to the set an item is added to: a set of a value's dependencies, looked in once for
    /// each of them at every evaluation, was compared item by item with `rtEq`, and a value reading a screen's
    /// thousands of others did not finish on iOS.
    @exclusivity(unchecked) var idsKnown = false
    var ids: Set<ObjectIdentifier>? = nil
    /// Where each item of a set that is changed in place is (MutableRuntime.swift), let go of by a change its own functions
    /// do not make.
    var table: RtTable? = nil
    init(_ items: [V]) { all = items }
    private init(_ spine: Spine, _ count: Int) {
        all = []
        made = false
        self.spine = spine
        spineCount = count
    }

    @inline(never) private func make() -> [V] {
        let s = spine!
        all = s.front ? s.all[0..<spineCount].reversed() : Array(s.all[0..<spineCount])
        made = true
        return all
    }
    @inline(__always) private func change() {
        if idsKnown || spine != nil || table != nil { forget() }
    }
    @inline(never) private func forget() {
        if !made { _ = make() }
        spine = nil
        idsKnown = false
        ids = nil
        table = nil
    }

    /// The fewest items a list shares with the one it is made from: fewer are as soon copied.
    private static let fewest = 16

    /// This with `x` before its first, or after its last.
    func adding(_ x: V, front: Bool) -> Arr {
        if let s = spine, s.front == front, s.all.count == spineCount {
            s.all.append(x)
            return Arr(s, spineCount + 1)
        }
        if count < Arr.fewest { return Arr(front ? [x] + items : items + [x]) }
        var more: [V] = []
        more.reserveCapacity(count * 2)
        if front { more.append(contentsOf: items.reversed()) } else { more.append(contentsOf: items) }
        more.append(x)
        return Arr(Spine(more, front: front), more.count)
    }

    /// This without its first `n`. Storage more than half of which is no longer seen is let go of, with what it holds.
    func dropping(_ n: Int) -> Arr {
        let left = count - n
        if n <= 0 { return Arr(items) }
        if left <= 0 { return Arr([]) }
        if spine?.front != true && left >= Arr.fewest {
            spine = Spine(items.reversed(), front: true)
            spineCount = count
        }
        if let s = spine, s.front, left * 2 > s.all.count { return Arr(s, left) }
        return Arr(Array(items[n...]))
    }

    /// Each item, in no order: for the collector, which would make every list whole.
    @inline(__always) func each(_ f: (V) -> Void) {
        if made { for v in all { f(v) } } else { for i in 0..<spineCount { f(spine!.all[i]) } }
    }
}

final class Fn {
    /// The function by the number of its parameters, so that a call hands it its arguments and makes no array of them;
    /// `list`, one that takes an array.
    enum Code {
        case f0(() throws -> V)
        case f1((V) throws -> V)
        case f2((V, V) throws -> V)
        case f3((V, V, V) throws -> V)
        case f4((V, V, V, V) throws -> V)
        case f5((V, V, V, V, V) throws -> V)
        case f6((V, V, V, V, V, V) throws -> V)
        case f7((V, V, V, V, V, V, V) throws -> V)
        case f8((V, V, V, V, V, V, V, V) throws -> V)
        case f9((V, V, V, V, V, V, V, V, V) throws -> V)
        case f10((V, V, V, V, V, V, V, V, V, V) throws -> V)
        case list(([V]) throws -> V)
        /// A closure's, `closure7`: what it holds, its first two arguments, and all of them as a list, which is null where
        /// there are two or fewer.
        case closure((V, V, V, V) throws -> V)
    }
    let code: Code
    init(_ call: @escaping ([V]) throws -> V) { code = .list(call) }
    init(code: Code) { self.code = code }

    /// Called with an array of arguments: one it has no parameter for is dropped, and one missing is null.
    func call(_ a: [V]) throws -> V {
        switch code {
        case .f0(let g): return try g()
        case .f1(let g): return try g(rtArg(a, 0))
        case .f2(let g): return try g(rtArg(a, 0), rtArg(a, 1))
        case .f3(let g): return try g(rtArg(a, 0), rtArg(a, 1), rtArg(a, 2))
        case .f4(let g): return try g(rtArg(a, 0), rtArg(a, 1), rtArg(a, 2), rtArg(a, 3))
        case .f5(let g): return try g(rtArg(a, 0), rtArg(a, 1), rtArg(a, 2), rtArg(a, 3), rtArg(a, 4))
        case .f6(let g): return try g(rtArg(a, 0), rtArg(a, 1), rtArg(a, 2), rtArg(a, 3), rtArg(a, 4), rtArg(a, 5))
        case .f7(let g): return try g(rtArg(a, 0), rtArg(a, 1), rtArg(a, 2), rtArg(a, 3), rtArg(a, 4), rtArg(a, 5), rtArg(a, 6))
        case .f8(let g): return try g(rtArg(a, 0), rtArg(a, 1), rtArg(a, 2), rtArg(a, 3), rtArg(a, 4), rtArg(a, 5), rtArg(a, 6), rtArg(a, 7))
        case .f9(let g): return try g(rtArg(a, 0), rtArg(a, 1), rtArg(a, 2), rtArg(a, 3), rtArg(a, 4), rtArg(a, 5), rtArg(a, 6), rtArg(a, 7), rtArg(a, 8))
        case .f10(let g): return try g(rtArg(a, 0), rtArg(a, 1), rtArg(a, 2), rtArg(a, 3), rtArg(a, 4), rtArg(a, 5), rtArg(a, 6), rtArg(a, 7), rtArg(a, 8), rtArg(a, 9))
        case .list(let g): return try g(a)
        case .closure(let g):
            let args = rtArg(a, 1)
            return try g(rtArg(a, 0), args[0], args[1], args)
        }
    }
}

@inline(never) func rtNotAFunction(_ v: V) -> RtError {
    RtError(v: rtException("RuntimeException", "not a function: \(rtKindName(v))"))
}

/** A Scala exception in flight: the exception object itself, so a `catch` can match its `_cls`. */
struct RtError: Error { let v: V }

enum Rt {
    /** Instances alive right now. */
    @exclusivity(unchecked) static var live = 0
    /** Instances created since the last collection (the frame driver's trigger), and ever. */
    @exclusivity(unchecked) static var allocated = 0
    @exclusivity(unchecked) static var allocatedTotal = 0
    /** The list of every instance, for the cycle collector. */
    static let sentinel = Obj.makeSentinel()
    /** The current mark. */
    @exclusivity(unchecked) static var epoch: UInt32 = 0
    /** Silences `println` (the memory probe runs the suite repeatedly). */
    @exclusivity(unchecked) static var quiet = false
}

/** The global table (BrightScript's GetGlobalAA): object singletons and their caches live here. A root. It has a slot
  * for every name of the program's (`Obj.global`): the emitted code reads one at each use of an object. */
let ga: V = .vObj(Obj.global())

func rtKindName(_ v: V) -> String {
    switch v {
    case .vNull: return "nil"
    case .vBool: return "b"
    case .vInt, .vDbl: return "n"
    case .vStr: return "s"
    case .vObj: return "aa"
    case .vArr: return "arr"
    case .vFn: return "fn"
    case .vRef: return "ref"
    }
}

func rtToInt(_ v: V) -> V {
    switch v {
    case .vInt: return v
    case .vDbl(let d): return .vInt(d.isFinite ? Int(d) : 0)
    case .vStr(let s): return .vInt(Int(s) ?? 0)
    case .vBool(let b): return .vInt(b ? 1 : 0)
    default: return .vInt(0)
    }
}
/// A `V` read as the whole number the program says it is (`rtDouble`, a fraction; `rtTrue`, a truth; SwiftNumbers), and
/// whether it is nothing.
func rtInt(_ v: V) -> Int {
    if case .vInt(let i) = v { return i }
    if case .vInt(let i) = rtToInt(v) { return i }
    return 0
}
func rtNone(_ v: V) -> Bool {
    if case .vNull = v { return true }
    return false
}
func rtToDbl(_ v: V) -> V {
    switch v {
    case .vDbl: return v
    case .vInt(let i): return .vDbl(Double(i))
    case .vStr(let s): return .vDbl(Double(s) ?? 0)
    default: return .vDbl(0)
    }
}
/// A number narrowed to a Short (`toShort`) or a Byte (`toByte`) as the JVM does: the low 16 or 8 bits read as signed, a
/// fraction first truncated toward zero and held to an Int's range (NaN is 0), a String first read as a whole number.
func _toShort(_ v: V) -> V { .vInt(Int(Int16(truncatingIfNeeded: _whole(v)))) }
func _toByte(_ v: V) -> V { .vInt(Int(Int8(truncatingIfNeeded: _whole(v)))) }
private func _whole(_ v: V) -> Int {
    switch v {
    case .vDbl(let d): return d.isNaN ? 0 : Int(max(-2147483648.0, min(2147483647.0, d.rounded(.towardZero))))
    case .vInt(let n): return n
    default:
        if case .vInt(let n) = rtToInt(v) { return n }
        return 0
    }
}
/// Bit operations the JVM's way: `&`, `|`, `^` and `~` on whole numbers, and the shifts on an Int's 32 bits or (the L
/// forms) a Long's 64, the count taken as the JVM takes it.
private func _bits(_ v: V) -> Int {
    switch v {
    case .vInt(let n): return n
    case .vDbl(let d): return d.isNaN ? 0 : Int(d.rounded(.towardZero))
    default: return 0
    }
}
func _band(_ a: V, _ b: V) -> V { .vInt(_bits(a) & _bits(b)) }
func _bor(_ a: V, _ b: V) -> V { .vInt(_bits(a) | _bits(b)) }
func _xor(_ a: V, _ b: V) -> V { .vInt(_bits(a) ^ _bits(b)) }
func _bnot(_ a: V) -> V { .vInt(~_bits(a)) }
func _shl(_ a: V, _ n: V) -> V { .vInt(Int(Int32(truncatingIfNeeded: _bits(a)) << Int32(_bits(n) & 31))) }
func _shr(_ a: V, _ n: V) -> V { .vInt(Int(Int32(truncatingIfNeeded: _bits(a)) >> Int32(_bits(n) & 31))) }
func _ushr(_ a: V, _ n: V) -> V {
    .vInt(Int(Int32(bitPattern: UInt32(truncatingIfNeeded: _bits(a)) >> UInt32(_bits(n) & 31))))
}
func _shlL(_ a: V, _ n: V) -> V { .vInt(Int(Int64(_bits(a)) << Int64(_bits(n) & 63))) }
func _shrL(_ a: V, _ n: V) -> V { .vInt(Int(Int64(_bits(a)) >> Int64(_bits(n) & 63))) }
func _ushrL(_ a: V, _ n: V) -> V {
    .vInt(Int(Int64(bitPattern: UInt64(bitPattern: Int64(_bits(a))) >> UInt64(_bits(n) & 63))))
}
/// A whole number's hex digits, a negative one's as its unsigned 32 bits (`Integer.toHexString`) or 64 (`Long`'s).
func _hexOf(_ a: V) -> V { .vStr(String(UInt32(truncatingIfNeeded: _bits(a)), radix: 16)) }
func _hexOfL(_ a: V) -> V { .vStr(String(UInt64(bitPattern: Int64(_bits(a))), radix: 16)) }
/// A charset by its name (a Charset is its name here): "latin1", "ascii", or "utf8" for UTF-8 and any other.
private func _charset(_ cs: V) -> String {
    let n = rtS(cs).uppercased().replacingOccurrences(of: "-", with: "").replacingOccurrences(of: "_", with: "")
    if ["ISO88591", "LATIN1", "ISOLATIN1", "L1"].contains(n) { return "latin1" }
    if ["USASCII", "ASCII"].contains(n) { return "ascii" }
    return "utf8"
}
/// A String's bytes in a charset (`getBytes`), each a Byte from -128 to 127; a character the charset cannot hold is "?".
func _strBytes(_ s: V, _ cs: V) -> V {
    let text = rtS(s)
    let bytes: [UInt8]
    switch _charset(cs) {
    case "latin1": bytes = text.unicodeScalars.map { $0.value < 256 ? UInt8($0.value) : 63 }
    case "ascii": bytes = text.unicodeScalars.map { $0.value < 128 ? UInt8($0.value) : 63 }
    default: bytes = Array(text.utf8)
    }
    return rtArr(bytes.map { .vInt(Int(Int8(bitPattern: $0))) })
}
/// Text from its bytes in a charset (`new String(bytes, charset)`): an ill-formed UTF-8 sequence, or a byte US-ASCII has
/// no place for, is U+FFFD.
func _bytesStr(_ b: V, _ cs: V) -> V {
    let bytes = rtItems(b).map { UInt8(truncatingIfNeeded: Int(rtDouble($0))) }
    switch _charset(cs) {
    case "latin1": return .vStr(String(String.UnicodeScalarView(bytes.map { Unicode.Scalar($0) })))
    case "ascii": return .vStr(String(String.UnicodeScalarView(bytes.map { $0 < 128 ? Unicode.Scalar($0) : "\u{FFFD}" })))
    default: return .vStr(String(decoding: bytes, as: UTF8.self))
    }
}
/// A Char's code (`c.toInt`): a Char is a one-character String here.
func _chCode(_ c: V) -> V { .vInt(Int(rtS(c).utf16.first ?? 0)) }
/// A Char of a code (or a Char already), and a Char's lower and upper case.
func _chOf(_ c: V) -> V {
    if case .vStr = c { return c }
    guard case .vInt(let n) = c, let u = UnicodeScalar(UInt32(truncatingIfNeeded: n)) else { return .vStr("") }
    return .vStr(String(Character(u)))
}
func _chLower(_ c: V) -> V { rtLower(_chOf(c)) }
func _chUpper(_ c: V) -> V { rtUpper(_chOf(c)) }
/// A String read as a whole number (`toIntOption`), or None (null) when it is not one whole, spaces and all.
func _strToIntOpt(_ s: V) -> V {
    if let n = Int(rtS(s)) { return .vInt(n) }
    return .vNull
}
/// A String read as a number (`toDoubleOption`), or None (null) when the whole of it, trimmed, is not one.
func _strToDoubleOpt(_ s: V) -> V {
    if let d = Double(rtS(s).trimmingCharacters(in: .whitespaces)) { return .vDbl(d) }
    return .vNull
}

// MARK: - construction helpers the emitter writes

/// An object of the fields written in the code (`rtObj([Name.n__1: a])`), in the order they are written.
func rtObj(_ fields: Fields) -> V {
    let o = Obj.make(shape: Shape.empty, cls: nil, room: max(1, fields.all.count))
    for (k, v) in fields.all { o.set(Names.id(k), v) }
    return .vObj(o)
}
func rtObj(_ fields: NamedFields) -> V {
    let o = Obj.make(shape: Shape.empty, cls: nil, room: max(1, fields.all.count))
    for (k, v) in fields.all { o.set(k.id, v) }
    return .vObj(o)
}
/// An object of whatever names its data has (JSON's, a map's by its keys).
func rtBag(_ fields: [String: V]) -> V {
    let o = Obj.make(shape: Shape.empty, cls: nil, room: 1)
    o.bag = fields
    return .vObj(o)
}
func rtNew(_ cls: String) -> V { rtObj([Name.n__cls: .vStr(cls)]) }
func rtArr(_ items: [V]) -> V { .vArr(Arr(items)) }

/// A closure's function, and a closure that holds nothing, each made once and kept by the closure's number: `closure7`'s
/// is `rtCode(7, closure7)`. (A Swift global each would be code of its own at each, four megabytes of an app's.) A
/// closure is one object, its function and what it holds, which it is called with itself. One that holds nothing is the
/// same one each time it is come to, as the JVM's is.
enum Codes {
    @exclusivity(unchecked) static var made: UnsafeMutablePointer<V> = .allocate(capacity: 1)
    @exclusivity(unchecked) static var still: UnsafeMutablePointer<V> = .allocate(capacity: 1)
    @exclusivity(unchecked) static var count = 0

    @inline(never) static func grow(_ n: Int) {
        let room = max(1024, count * 2, n + 1)
        func larger(_ was: UnsafeMutablePointer<V>) -> UnsafeMutablePointer<V> {
            let more = UnsafeMutablePointer<V>.allocate(capacity: room)
            more.moveInitialize(from: was, count: count)
            (more + count).initialize(repeating: .vNull, count: room - count)
            was.deallocate()
            return more
        }
        made = larger(made)
        still = larger(still)
        count = room
    }
}
func rtCode(_ n: Int, _ f: @escaping (V, V, V, V) throws -> V) -> V {
    if n >= Codes.count { Codes.grow(n) }
    if case .vNull = Codes.made[n] { Codes.made[n] = .vFn(Fn(code: .closure(f))) }
    return Codes.made[n]
}
func rtStill(_ n: Int, _ f: @escaping (V, V, V, V) throws -> V) -> V {
    let code = rtCode(n, f)
    if case .vNull = Codes.still[n] {
        let v = rtMake(Shape.function, code)
        if case .vObj(let o) = v { o.keep() }
        Codes.still[n] = v
    }
    return Codes.still[n]
}

/** A lambda: the emitted `closureN(env, args)` and its captured environment. */
func rtClosure(_ f: @escaping (V, V) throws -> V, _ env: V) -> V {
    rtMake(Shape.closure, .vFn(Fn(code: .f2(f))), env)
}

@inline(__always) func rtArg(_ a: [V], _ i: Int) -> V { i < a.count ? a[i] : .vNull }

/** A method slot: an emitted function as a callable value, whatever its arity. */
func rtFn(_ f: @escaping () throws -> V) -> V { .vFn(Fn(code: .f0(f))) }
func rtFn(_ f: @escaping (V) throws -> V) -> V { .vFn(Fn(code: .f1(f))) }
func rtFn(_ f: @escaping (V, V) throws -> V) -> V { .vFn(Fn(code: .f2(f))) }
func rtFn(_ f: @escaping (V, V, V) throws -> V) -> V { .vFn(Fn(code: .f3(f))) }
func rtFn(_ f: @escaping (V, V, V, V) throws -> V) -> V { .vFn(Fn(code: .f4(f))) }
func rtFn(_ f: @escaping (V, V, V, V, V) throws -> V) -> V { .vFn(Fn(code: .f5(f))) }
func rtFn(_ f: @escaping (V, V, V, V, V, V) throws -> V) -> V { .vFn(Fn(code: .f6(f))) }
func rtFn(_ f: @escaping (V, V, V, V, V, V, V) throws -> V) -> V { .vFn(Fn(code: .f7(f))) }
func rtFn(_ f: @escaping (V, V, V, V, V, V, V, V) throws -> V) -> V { .vFn(Fn(code: .f8(f))) }
func rtFn(_ f: @escaping (V, V, V, V, V, V, V, V, V) throws -> V) -> V { .vFn(Fn(code: .f9(f))) }
func rtFn(_ f: @escaping (V, V, V, V, V, V, V, V, V, V) throws -> V) -> V { .vFn(Fn(code: .f10(f))) }

/** A field write as an expression (a `var` setter in value position). */
func rtSet(_ o: V, _ key: Name, _ v: V) -> V { o[key] = v; return .vNull }
/// A field of an object written by its name (an object of the object model's var, from outside it).
func _setField(_ o: V, _ k: V, _ v: V) -> V { o[rtS(k)] = v; return .vNull }

func Map(_ o: V = .vNull) -> V { if case .vNull = o { return _mapEmpty() }; return o }

/// A String's characters, its length, its places, the character at one, and characters joined into a String again.
func _rtItems(_ xs: V) -> V { rtArr(rtItems(xs)) }
func _strLen(_ s: V) -> V { rtLen(s) }
func _strIndices(_ s: V) -> V { _until(.vInt(0), rtLen(s)) }
func _strAt(_ items: V, _ i: V) throws -> V {
    let all = rtItems(items), at = Int(rtDouble(i))
    guard all.indices.contains(at) else {
        return try RtThrow(rtException("StringIndexOutOfBoundsException", "Index \(at) out of bounds for length \(all.count)"))
    }
    return all[at]
}
func _strHead(_ items: V) throws -> V {
    guard let first = rtItems(items).first else {
        return try RtThrow(rtException("NoSuchElementException", "head of empty String"))
    }
    return first
}
func _strJoin(_ items: V) -> V { .vStr(rtItems(items).map(rtS).joined()) }

@inline(__always) func rtHas(_ o: V, _ key: Name) -> Bool {
    if case .vObj(let obj) = o { return obj.has(key.id) }
    return false
}
func rtHas(_ o: V, _ key: String) -> Bool {
    if case .vObj(let obj) = o { return obj.find(key) != nil }
    return false
}

/// A collection's elements; a String walked as one (StringOps: map, exists, forall, count, foreach…) is its
/// characters, as the Roku's _rtItems has it, where it was nothing (`s.map(_.toInt)` came out empty).
func rtItems(_ xs: V) -> [V] {
    if case .vArr(let a) = xs { return a.items }
    if case .vStr = xs { return rtChars(xs) }
    // a map, where the program knows it only as an Iterable: its pairs
    if case .vObj(let o) = xs, o.has(Name.map.id) { return rtItems(_mapToList(xs)) }
    return []
}

func rtCount(_ xs: V) -> V {
    switch xs {
    case .vArr(let a): return .vInt(a.count)
    case .vObj(let o): return .vInt(o.has(Name.map.id) ? rtEntryItems(xs).count : o.fields.count)
    default: return .vInt(0)
    }
}

// MARK: - operators (Scala semantics on dynamic values)

@inline(__always) func rtD(_ v: V) -> Double? {
    switch v {
    case .vInt(let i): return Double(i)
    case .vDbl(let d): return d
    default: return nil
    }
}

extension V {
    static func + (l: V, r: V) -> V {
        switch (l, r) {
        case (.vInt(let a), .vInt(let b)): return .vInt(a &+ b)
        case (.vStr(let a), _): return .vStr(a + rtS(r))
        case (_, .vStr(let b)): return .vStr(rtS(l) + b)
        default:
            if let a = rtD(l), let b = rtD(r) { return .vDbl(a + b) }
            if let sum = rtNumberSum(l, r) { return sum }
            return rtNoNumbers("+", l, r) { $0 + $1 }
        }
    }
    static func - (l: V, r: V) -> V {
        if case .vInt(let a) = l, case .vInt(let b) = r { return .vInt(a &- b) }
        if let a = rtD(l), let b = rtD(r) { return .vDbl(a - b) }
        return rtNoNumbers("-", l, r) { $0 - $1 }
    }
    static func * (l: V, r: V) -> V {
        if case .vInt(let a) = l, case .vInt(let b) = r { return .vInt(a &* b) }
        if let a = rtD(l), let b = rtD(r) { return .vDbl(a * b) }
        return rtNoNumbers("*", l, r) { $0 * $1 }
    }
    static func / (l: V, r: V) -> V {
        if case .vInt(let a) = l, case .vInt(let b) = r { return .vInt(a / b) }
        if let a = rtD(l), let b = rtD(r) { return .vDbl(a / b) }
        return rtNoNumbers("/", l, r) { $0 / $1 }
    }
    static func % (l: V, r: V) -> V {
        if case .vInt(let a) = l, case .vInt(let b) = r { return .vInt(a % b) }
        if let a = rtD(l), let b = rtD(r) { return .vDbl(a.truncatingRemainder(dividingBy: b)) }
        return rtNoNumbers("%", l, r) { $0.truncatingRemainder(dividingBy: $1) }
    }
    static func < (l: V, r: V) -> V { .vBool(rtCompare(l, r) < 0) }
    static func > (l: V, r: V) -> V { .vBool(rtCompare(l, r) > 0) }
    static func <= (l: V, r: V) -> V { .vBool(rtCompare(l, r) <= 0) }
    static func >= (l: V, r: V) -> V { .vBool(rtCompare(l, r) >= 0) }
    static func == (l: V, r: V) -> V { .vBool(rtPrimEq(l, r)) }
    static func != (l: V, r: V) -> V { .vBool(!rtPrimEq(l, r)) }
    static func && (l: V, r: @autoclosure () throws -> V) rethrows -> V {
        l.rtTrue ? .vBool(try r().rtTrue) : .vBool(false)
    }
    static func || (l: V, r: @autoclosure () throws -> V) rethrows -> V {
        l.rtTrue ? .vBool(true) : .vBool(try r().rtTrue)
    }
    static prefix func ! (v: V) -> V { .vBool(!v.rtTrue) }
    static prefix func - (v: V) -> V {
        switch v {
        case .vInt(let i): return .vInt(0 &- i)
        case .vDbl(let d): return .vDbl(-d)
        case .vRef: if let n = try? _decNeg(v) { return n } else { return rtNoNumbers("-", .vInt(0), v) { $0 - $1 } }
        default: return rtNoNumbers("-", .vInt(0), v) { $0 - $1 }
        }
    }
}

func rtCompare(_ l: V, _ r: V) -> Int {
    if case .vInt(let a) = l, case .vInt(let b) = r { return a < b ? -1 : (a > b ? 1 : 0) }
    return rtCompareOthers(l, r)
}
@inline(never) private func rtCompareOthers(_ l: V, _ r: V) -> Int {
    if case .vStr(let a) = l, case .vStr(let b) = r { return a < b ? -1 : (a > b ? 1 : 0) }
    if let a = rtD(l), let b = rtD(r) { return a < b ? -1 : (a > b ? 1 : 0) }
    if case .vBool(let a) = l, case .vBool(let b) = r { return a == b ? 0 : (a ? 1 : -1) }
    if let c = rtNumberCompare(l, r) { return c }
    // tuples, element by element (Ordering.Tuple2 and on: a sortBy keyed by a pair, Access's reading order)
    if case .vObj = l, case .vObj = r, rtHas(l, Name.n__1), rtHas(r, Name.n__1) {
        for k in ["_1", "_2", "_3", "_4", "_5", "_6"] where rtHas(l, k) && rtHas(r, k) {
            let c = rtCompare(l[k], r[k])
            if c != 0 { return c }
        }
        return 0
    }
    rtMistake("cannot compare \(rtKindName(l)) with \(rtKindName(r))")
    // beside a number null is 0; beside anything else it comes first, so that a sort still has an order
    switch (l, r) {
    case (.vNull, _): if let b = rtD(r) { return b > 0 ? -1 : (b < 0 ? 1 : 0) } else { return rtPrimEq(r, .vNull) ? 0 : -1 }
    case (_, .vNull): if let a = rtD(l) { return a < 0 ? -1 : (a > 0 ? 1 : 0) } else { return 1 }
    default: return 0
    }
}
/// Arithmetic on what is no number (null, most of all), which ended the app: said on the console, and worked out with 0
/// for it, as Scala has a number nobody has set. Nothing of this is on the way of two numbers.
@inline(never) private func rtNoNumbers(_ op: String, _ l: V, _ r: V, _ f: (Double, Double) -> Double) -> V {
    rtMistake("no numbers: \(rtKindName(l)) \(op) \(rtKindName(r))")
    let n = f(rtD(l) ?? 0, rtD(r) ?? 0)
    if case .vDbl = l { return .vDbl(n) }
    if case .vDbl = r { return .vDbl(n) }
    return Int(exactly: n).map { .vInt($0) } ?? .vDbl(n)
}

/** `=` in the Roku model: primitives by value, references by identity. */
func rtPrimEq(_ l: V, _ r: V) -> Bool {
    switch (l, r) {
    case (.vNull, .vNull): return true
    case (.vNull, _), (_, .vNull): return false
    case (.vBool(let a), .vBool(let b)): return a == b
    case (.vInt(let a), .vInt(let b)): return a == b
    case (.vStr(let a), .vStr(let b)): return a == b
    case (.vObj(let a), .vObj(let b)): return a === b
    case (.vArr(let a), .vArr(let b)): return a === b
    case (.vFn(let a), .vFn(let b)): return a === b
    case (.vRef(let a), .vRef(let b)): return a === b || rtLibSame(l, r)
    default:
        if let a = rtD(l), let b = rtD(r) { return a == b }
        return rtLibSame(l, r)
    }
}

// MARK: - strings

func rtS(_ v: V) -> String {
    switch v {
    case .vNull: return ""
    case .vStr(let s): return s
    case .vBool(let b): return b ? "true" : "false"
    case .vInt(let i): return String(i)
    case .vDbl(let d): return rtDoubleString(d)
    case .vObj: return rtObjString(v)
    case .vArr: return rtArrString(v)
    case .vFn: return "<function>"
    case .vRef(let o): return (o as? RtLib)?.said ?? "<\(type(of: o))>"
    }
}

/** Java's Double#toString: `3.0`, `0.5`, `1.0E10` (rtJavaDouble, but for the whole numbers most are). */
func rtDoubleString(_ d: Double) -> String {
    if d == d.rounded(), abs(d) < 1e7, d != 0 { return String(Int(d)) + ".0" }
    return rtJavaDouble(d)
}

func rtObjString(_ o: V) -> String {
    if case .vFn = o[Name.n_toString] {
        if let s = try? o[Name.n_toString](o) { return rtS(s) }
    }
    if rtHas(o, Name.n__fields) && rtHas(o, Name.n__cls) {
        return rtS(o[Name.n__cls]) + "(" + rtItems(o[Name.n__fields]).map { rtS(o[rtS($0)]) }.joined(separator: ",") + ")"
    }
    if rtHas(o, Name.n_message) { return rtS(o[Name.n_message]) }
    if rtHas(o, Name.n__name) { return rtS(o[Name.n__name]) }
    if rtHas(o, Name.n__cls) { return rtS(o[Name.n__cls]) }
    return "<object>"
}

func rtArrString(_ a: V) -> String { "List(" + rtItems(a).map(rtS).joined(separator: ", ") + ")" }

func _str(_ v: V) -> V { .vStr(rtS(v)) }
func _rtObjStr(_ o: V) -> V { .vStr(rtObjString(o)) }
func _rtArrStr(_ a: V) -> V { .vStr(rtArrString(a)) }

/** String length in UTF-16 code units, as the JVM counts. */
func rtLen(_ s: V) -> V { .vInt(rtS(s).utf16.count) }
/// A Char argument arrives as its code: as a one-character string.
func rtCharOrString(_ v: V) -> String {
    if case .vInt(let c) = v, let scalar = Unicode.Scalar(UInt32(max(0, c))) { return String(Character(scalar)) }
    return rtS(v)
}
func _strContains(_ s: V, _ sub: V) -> V { .vBool(rtDouble(rtIndexOf(s, sub)) >= 0) }
/// Where `needle` is in `hay`, from its UTF-16 place `from` on, or -1; from there back to its start where `back`.
/// The bytes are searched where they lie: an array of the whole was made for each search, and one more for each place
/// looked at, so text gone through a piece at a time (an SVG, a page) took its length over again for every piece.
func rtFind(_ hay: String, _ needle: String, _ from: Int, back: Bool = false) -> Int {
    var h = hay, n = needle
    h.makeContiguousUTF8()
    n.makeContiguousUTF8()
    // (as many bytes as UTF-16 units: all ASCII, whose places are the same in both)
    let plain = h.utf8.count == h.utf16.count
    var start = from
    if !plain {
        var at = h.utf16.index(h.startIndex, offsetBy: from)
        // (between the halves of a pair: nothing starts there but what starts after it, or before it going back)
        if at.samePosition(in: h.unicodeScalars) == nil {
            at = h.utf16.index(at, offsetBy: back ? -1 : 1)
        }
        start = h.utf8.distance(from: h.startIndex, to: at)
    }
    let found: Int = h.withUTF8 { hs in
        n.withUTF8 { ns in
            guard ns.count > 0, let hb = hs.baseAddress, let nb = ns.baseAddress else { return -1 }
            if back {
                var i = min(start, hs.count - ns.count)
                while i >= 0 {
                    if hb[i] == nb[0], memcmp(hb + i, nb, ns.count) == 0 { return i }
                    i -= 1
                }
                return -1
            }
            guard start + ns.count <= hs.count, let p = memmem(hb + start, hs.count - start, nb, ns.count) else { return -1 }
            return UnsafeRawPointer(hb).distance(to: UnsafeRawPointer(p))
        }
    }
    if found < 0 || plain { return found }
    return h.utf16.distance(from: h.startIndex, to: h.utf8.index(h.startIndex, offsetBy: found))
}
func rtIndexOf(_ s: V, _ sub: V) -> V {
    let needle = rtCharOrString(sub)
    return .vInt(needle.isEmpty ? 0 : rtFind(rtS(s), needle, 0))
}
func rtLastIndexOf(_ s: V, _ sub: V) -> V {
    let hay = rtS(s), needle = rtCharOrString(sub), count = hay.utf16.count
    return .vInt(needle.isEmpty ? count : rtFind(hay, needle, count, back: true))
}
func rtLower(_ s: V) -> V { .vStr(rtS(s).lowercased()) }
func rtUpper(_ s: V) -> V { .vStr(rtS(s).uppercased()) }

func _substr(_ s: V, _ a: V, _ b: V) -> V {
    let u = Array(rtS(s).utf16)
    guard case .vInt(let from) = a, case .vInt(let to) = b, from >= 0, to <= u.count, from <= to else { return .vStr("") }
    return .vStr(String(decoding: u[from..<to], as: UTF16.self))
}
func _substr1(_ s: V, _ a: V) -> V { _substr(s, a, rtLen(s)) }
/// Java's `trim`: every character up to a space taken off both ends, a line's end among them, and a no-break space not.
func _trim(_ s: V) -> V {
    let u = rtS(s).utf8
    guard let first = u.firstIndex(where: { $0 > 32 }), let last = u.lastIndex(where: { $0 > 32 }) else { return .vStr("") }
    return .vStr(String(decoding: u[first...last], as: UTF8.self))
}
/// A String split on a Char, as Java splits on a plain separator: an empty piece between two separators or before the
/// first is kept, the empty ones at the end are dropped, and a string with no separator in it is itself.
func _split(_ s: V, _ sep: V) -> V { rtSplit(rtS(s) as NSString, rtCharOrString(sep), nil, 0) }
/// `s.split(regex)` and `s.split(regex, limit)` for a String, as Java splits: the separator is a pattern (`"[\\s,]+"`,
/// `"[-_]"`) unless it has none of a pattern's marks or is a backslash and a character that is neither a letter nor a
/// digit (`"\\|"`), which Java takes as that character. A negative limit keeps the empty pieces at the end, and a
/// positive one makes at most that many pieces, the last holding the rest.
func _splitString(_ s: V, _ sep: V, _ limit: V = .vInt(0)) -> V {
    let str = rtS(s) as NSString, by = rtS(sep)
    var lim = 0
    if case .vInt(let l) = limit { lim = l }
    if by.utf16.count == 2, by.first == "\\", let c = by.last, !(c.isASCII && (c.isLetter || c.isNumber)) {
        return rtSplit(str, String(c), nil, lim)
    }
    if by.isEmpty || !by.contains(where: { ".$|()[{^?*+\\".contains($0) }) { return rtSplit(str, by, nil, lim) }
    guard let pattern = try? RtRegex.of(by) else { return rtArr([.vStr(str as String)]) }
    return rtSplit(str, by, pattern.rx, lim)
}
/// Java's Pattern.split over `str`, where `pattern` matches or else where the very characters `by` are: an empty match
/// at the very start makes no empty first piece.
func rtSplit(_ str: NSString, _ by: String, _ pattern: NSRegularExpression?, _ lim: Int) -> V {
    var found: [NSRange] = []
    if let p = pattern {
        found = p.matches(in: str as String, range: NSRange(location: 0, length: str.length)).map { $0.range }
    } else if by.isEmpty {
        found = (0...str.length).map { NSRange(location: $0, length: 0) }
    } else {
        var from = 0
        while from < str.length {
            let r = str.range(of: by, options: .literal, range: NSRange(location: from, length: str.length - from))
            if r.location == NSNotFound { break }
            found.append(r)
            from = r.location + r.length
        }
    }
    var pieces: [V] = [], index = 0
    for r in found {
        if lim > 0 && pieces.count >= lim - 1 { break }
        if r.length == 0 && r.location == 0 { continue }
        pieces.append(.vStr(str.substring(with: NSRange(location: index, length: r.location - index))))
        index = r.location + r.length
    }
    if index == 0 { return rtArr([.vStr(str as String)]) }
    pieces.append(.vStr(str.substring(from: index)))
    if lim == 0 { while let last = pieces.last, rtS(last).isEmpty { pieces.removeLast() } }
    return rtArr(pieces)
}
func _startsWith(_ s: V, _ p: V) -> V { .vBool(rtS(s).hasPrefix(rtS(p))) }
/// Whether a String has a prefix at an index (Java's startsWith(prefix, offset)), by UTF-16 unit as Java counts.
func _startsWithAt(_ s: V, _ p: V, _ at: V) -> V {
    guard case .vInt(let i) = at else { return .vBool(false) }
    let a = Array(rtS(s).utf16), b = Array(rtS(p).utf16)
    return .vBool(i >= 0 && i + b.count <= a.count && Array(a[i..<(i + b.count)]) == b)
}
/// A String repeated (`"ab" * 3`).
func _strRepeat(_ s: V, _ n: V) -> V {
    guard case .vInt(let k) = n, k > 0 else { return .vStr("") }
    return .vStr(String(repeating: rtS(s), count: k))
}
func _endsWith(_ s: V, _ p: V) -> V { .vBool(rtS(s).hasSuffix(rtS(p))) }
func _stripPrefix(_ s: V, _ p: V) -> V { let a = rtS(s), b = rtS(p); return .vStr(a.hasPrefix(b) ? String(a.dropFirst(b.count)) : a) }
func _stripSuffix(_ s: V, _ p: V) -> V { let a = rtS(s), b = rtS(p); return .vStr(a.hasSuffix(b) ? String(a.dropLast(b.count)) : a) }
func _replace(_ s: V, _ a: V, _ b: V) -> V { .vStr(rtS(s).replacingOccurrences(of: rtS(a), with: rtS(b))) }
func _strInterp(_ parts: V, _ args: V) -> V {
    let ps = rtItems(parts), xs = rtItems(args)
    var r = ""
    for (i, p) in ps.enumerated() {
        r += rtS(p)
        if i < xs.count { r += rtS(xs[i]) }
    }
    return .vStr(r)
}

func println(_ s: V) -> V {
    if !Rt.quiet { print(rtS(s)) }
    return .vNull
}

func RtTodo(_ label: String) -> V { .vStr("[todo: " + label + "]") }
/// A call into a type nothing constructs (the emitter's reachability analysis): it cannot run.
func RtDead(_ what: V) throws -> V { throw RtError(v: rtException("RuntimeException", "unreachable: " + rtS(what))) }

// MARK: - numbers

func _iif(_ c: V, _ a: V, _ b: V) -> V { c.rtTrue ? a : b }
func RtMin(_ a: V, _ b: V) -> V { rtCompare(a, b) < 0 ? a : b }
func RtMax(_ a: V, _ b: V) -> V { rtCompare(a, b) > 0 ? a : b }
func RtDoubleMax() -> V { .vDbl(Double.greatestFiniteMagnitude) }
func RtDoubleMin() -> V { .vDbl(-Double.greatestFiniteMagnitude) }
/// A fraction's NaN (Double.NaN, a gap in a chart's series): Swift holds one, as the JVM does.
func RtNaN() -> V { .vDbl(Double.nan) }
func _isNaN(_ v: V) -> V { .vBool(rtD(v)?.isNaN ?? false) }
func _cmpNum(_ a: V, _ b: V) -> V { .vInt(rtCompare(a, b)) }
func rtMath(_ v: V, _ f: (Double) -> Double) -> V { .vDbl(f(rtD(v) ?? 0)) }
func rtSqrt(_ v: V) -> V { rtMath(v, sqrt) }
func rtPow(_ a: V, _ b: V) -> V { .vDbl(pow(rtD(a) ?? 0, rtD(b) ?? 0)) }
func rtSin(_ v: V) -> V { rtMath(v, sin) }
func rtCos(_ v: V) -> V { rtMath(v, cos) }
func rtTan(_ v: V) -> V { rtMath(v, tan) }
func rtAtan(_ v: V) -> V { rtMath(v, atan) }
func RtAtan2(_ y: V, _ x: V) -> V { .vDbl(atan2(rtD(y) ?? 0, rtD(x) ?? 0)) }
func rtExp(_ v: V) -> V { rtMath(v, exp) }
func rtLog(_ v: V) -> V { rtMath(v, log) }
func rtAbs(_ v: V) -> V { if case .vInt(let i) = v { return .vInt(abs(i)) }; return rtMath(v, abs) }
func rtFloor(_ v: V) -> V { .vInt(Int(floor(rtD(v) ?? 0))) }
func rtCeil(_ v: V) -> V { .vInt(Int(ceil(rtD(v) ?? 0))) }
func rtRound(_ v: V) -> V { .vInt(Int(((rtD(v) ?? 0) + 0.5).rounded(.down))) }
func RtDuration(_ ms: V) -> V { rtObj([Name.n__cls: .vStr("FiniteDuration"), Name.n__fields: rtArr([.vStr("ms")]), Name.n_ms: ms]) }
func RtDurationMs(_ d: V) -> V { if case .vNull = d { return .vInt(0) }; return d[Name.n_ms] }

// MARK: - identity, equality, dispatch

func _rtKind(_ v: V) -> V { .vStr(rtKindName(v)) }

func _rtHasFn(_ o: V) -> Bool {
    guard case .vObj(let obj) = o else { return false }
    if obj.cls?._withUnsafeGuaranteedRef({ $0.hasMethods }) == true { return true }
    for i in 0..<obj.count { if case .vFn = obj.slots[i] { return true } }
    return obj.bag?.values.contains { if case .vFn = $0 { return true }; return false } ?? false
}

/** Scala `eq`. */
func RtIdentity(_ a: V, _ b: V) -> V {
    switch (a, b) {
    case (.vObj(let x), .vObj(let y)): return .vBool(x === y)
    case (.vArr, .vArr): return _eq(a, b)
    default: return .vBool(rtPrimEq(a, b))
    }
}

/** Scala `==`: structural for case classes, maps, tuples and plain records; element-wise for sequences; by
  * value for primitives; identity for any other object. */
func _eq(_ a: V, _ b: V) -> V { .vBool(rtEq(a, b)) }

func rtEq(_ a: V, _ b: V) -> Bool {
    if case .vInt(let x) = a, case .vInt(let y) = b { return x == y }
    if case .vNull = b { if case .vNull = a { return true }; return false }
    return rtEqOthers(a, b)
}
@inline(never) private func rtEqOthers(_ a: V, _ b: V) -> Bool {
    switch (a, b) {
    case (.vObj(let x), .vObj(let y)):
        if x === y { return true }
        let af = x.look(Name.fields.id), bf = y.look(Name.fields.id)
        if af == nil && bf == nil && (x.has(Name.cls.id) || y.has(Name.cls.id)) { return false }
        if x.has(Name.map.id) && y.has(Name.map.id) { return _mapEq(a, b).rtTrue }
        if af != nil && bf != nil {
            if !rtPrimEq(a[Name.n__cls], b[Name.n__cls]) { return false }
            for f in rtItems(af!) where !rtEq(a[rtS(f)], b[rtS(f)]) { return false }
            return true
        }
        if _rtHasFn(a) || _rtHasFn(b) { return false }
        if x.shape == y.shape && x.bag == nil && y.bag == nil && x.cls == nil && y.cls == nil {
            for i in 0..<x.count where !rtEq(x.slots[i], y.slots[i]) { return false }
            return true
        }
        let xf = x.fields, yf = y.fields
        if xf.count != yf.count { return false }
        for (k, v) in xf {
            guard let other = yf[k] else { return false }
            if !rtEq(v, other) { return false }
        }
        return true
    case (.vArr(let x), .vArr(let y)):
        if x.items.count != y.items.count { return false }
        for i in 0..<x.items.count where !rtEq(x.items[i], y.items[i]) { return false }
        return true
    default:
        return rtPrimEq(a, b)
    }
}

@inline(__always) func RtVcall0(_ r: V, _ n: Name) throws -> V { try r[n](r) }
@inline(__always) func RtVcall1(_ r: V, _ n: Name, _ a1: V) throws -> V { try r[n](r, a1) }
@inline(__always) func RtVcall2(_ r: V, _ n: Name, _ a1: V, _ a2: V) throws -> V { try r[n](r, a1, a2) }
@inline(__always) func RtVcall3(_ r: V, _ n: Name, _ a1: V, _ a2: V, _ a3: V) throws -> V { try r[n](r, a1, a2, a3) }
@inline(__always) func RtVcall4(_ r: V, _ n: Name, _ a1: V, _ a2: V, _ a3: V, _ a4: V) throws -> V { try r[n](r, a1, a2, a3, a4) }
@inline(__always) func RtVcall5(_ r: V, _ n: Name, _ a1: V, _ a2: V, _ a3: V, _ a4: V, _ a5: V) throws -> V {
    try r[n](r, a1, a2, a3, a4, a5)
}
@inline(__always) func RtVcall6(_ r: V, _ n: Name, _ a1: V, _ a2: V, _ a3: V, _ a4: V, _ a5: V, _ a6: V) throws -> V {
    try r[n](r, a1, a2, a3, a4, a5, a6)
}
@inline(__always) func RtVcall7(_ r: V, _ n: Name, _ a1: V, _ a2: V, _ a3: V, _ a4: V, _ a5: V, _ a6: V, _ a7: V) throws -> V {
    try r[n](r, a1, a2, a3, a4, a5, a6, a7)
}
@inline(__always) func RtVcall8(_ r: V, _ n: Name, _ a1: V, _ a2: V, _ a3: V, _ a4: V, _ a5: V, _ a6: V, _ a7: V, _ a8: V) throws -> V {
    try r[n](r, a1, a2, a3, a4, a5, a6, a7, a8)
}

/** Call a closure value with an argument array. */
func RtInvoke(_ cl: V, _ args: V) throws -> V {
    guard case .vObj(let o) = cl, case .vFn(let f) = o.get(Name.fn.id) else { return rtNotCalled(cl) }
    let env = o.held(cl)
    if case .closure(let g) = f.code { return try g(env, args[0], args[1], args) }
    return try f.call([env, args])
}
/// What is called as a function and is none (null, most of all) answers null, and says so on the console: a press that
/// does nothing was all there was to see of it. Nothing of this is on the way of a call that finds its function.
@inline(never) func rtNotCalled(_ v: V) -> V {
    rtMistake("called as a function, and none: " + rtKindName(v))
    return .vNull
}
private enum Mistakes {
    @exclusivity(unchecked) static var places = Set<[UInt]>()
}
/// A mistake the program goes on after, said on the console once for each place it is made at, a hundred places at the
/// most. The functions above it are as the app's symbols name them, the nearest first.
@inline(never) func rtMistake(_ what: String) {
    if Mistakes.places.count >= 100 { return }
    // (as far up as the app's own functions are, above a sort's or a comparison's)
    let place = Thread.callStackReturnAddresses.prefix(16).map { $0.uintValue }
    if !Mistakes.places.insert(place).inserted { return }
    // ("3   App   0x0000000104 $s3App12closure36925yAA1VVAD_A3DtKF + 60": the name is the fourth word)
    let above = Thread.callStackSymbols.dropFirst(2).prefix(14).map { line -> String in
        let words = line.split(separator: " ", omittingEmptySubsequences: true)
        return words.count > 3 ? String(words[3]) : line
    }
    print("[error] " + what + " < " + above.joined(separator: " < "))
}
/// A closure called with two arguments or fewer: handed them as they are.
func RtCall(_ cl: V) throws -> V {
    guard case .vObj(let o) = cl, case .vFn(let f) = o.get(Name.fn.id) else { return rtNotCalled(cl) }
    if case .closure(let g) = f.code { return try g(o.held(cl), .vNull, .vNull, .vNull) }
    return try f.call([o.held(cl), rtArr([])])
}
func RtCall(_ cl: V, _ a: V) throws -> V {
    guard case .vObj(let o) = cl, case .vFn(let f) = o.get(Name.fn.id) else { return rtNotCalled(cl) }
    if case .closure(let g) = f.code { return try g(o.held(cl), a, .vNull, .vNull) }
    return try f.call([o.held(cl), rtArr([a])])
}
func RtCall(_ cl: V, _ a: V, _ b: V) throws -> V {
    guard case .vObj(let o) = cl, case .vFn(let f) = o.get(Name.fn.id) else { return rtNotCalled(cl) }
    if case .closure(let g) = f.code { return try g(o.held(cl), a, b, .vNull) }
    return try f.call([o.held(cl), rtArr([a, b])])
}

/** A by-name argument arrives as a zero-arg closure; force it. A plain value passes through. */
func RtForce(_ x: V) throws -> V {
    if case .vObj = x, case .vFn = x[Name.fn] { return try RtCall(x) }
    return x
}

/** A local lazy val's box (`{ v, done, th }`): its initialiser (a thunk) is worked out the first time it is read, and
 *  kept; one that throws is tried again on the next read, as on the JVM. */
func RtLazy(_ b: V) throws -> V {
    if b[Name.n_done].rtTrue { return b[Name.n_v] }
    let entered = rtEnter(b)
    defer { rtLeave(entered) }
    if b[Name.n_done].rtTrue { return b[Name.n_v] }
    let v = try RtForce(b[Name.n_th])
    b[Name.n_v] = v
    b[Name.n_done] = .vBool(true)
    b[Name.n_th] = .vNull
    return v
}

// MARK: - exceptions

func rtException(_ cls: String, _ message: String) -> V {
    rtObj([Name.n__cls: .vStr(cls), Name.n_message: .vStr(message)])
}

@discardableResult
func RtThrow(_ e: V) throws -> V {
    var ex = e
    if case .vObj = e {} else { ex = rtException("RuntimeException", rtS(e)) }
    if case .vStr = ex[Name.n_message] {} else { ex[Name.n_message] = _str(ex[Name.n__cls]) }
    RtTraces.note(ex)
    throw RtError(v: ex)
}

/** Where the program's latest exceptions were thrown, for what asks it of one (Platform.stackOf): a few of them, each
  * with the addresses it was thrown under, which cost little to note and are made into names only when they are asked
  * for. The exception itself holds nothing of it, and is not held. */
enum RtTraces {
    private final class Thrown {
        weak var what: Obj? = nil
        var from = [UnsafeMutableRawPointer?](repeating: nil, count: RtTraces.room)
        var count = 0
    }
    private static let room = 64
    private static let kept: [Thrown] = (0..<16).map { _ in Thrown() }
    private static var next = 0

    /// `e` is thrown here, for the first time: thrown on by what caught it, it is from where it was.
    @inline(never) static func note(_ e: V) {
        guard case .vObj(let o) = e, Thread.isMainThread || Baton.here else { return }
        for t in kept where t.what === o { return }
        let t = kept[next]
        next = (next + 1) % kept.count
        t.what = o
        t.count = Int(backtrace(&t.from, Int32(room)))
    }

    /// The functions of the app's own `e` was thrown under, a line each, the nearest first, by the names its symbols have
    /// and how far into the app each was: a build that was stripped has only the last, for `atos` and its dSYM to read.
    /// "" for one that was not thrown, or too long ago.
    static func lines(_ e: V) -> String {
        guard case .vObj(let o) = e, let t = kept.first(where: { $0.what === o }) else { return "" }
        let app = Bundle.main.executableURL?.lastPathComponent ?? ""
        var all: [String] = []
        for at in t.from[0..<t.count] {
            var info = Dl_info()
            guard let at = at, dladdr(at, &info) != 0, let path = info.dli_fname,
                  let base = info.dli_fbase else { continue }
            let image = (String(cString: path) as NSString).lastPathComponent
            if image != app { continue }
            let name = info.dli_sname.map { readable(String(cString: $0)) } ?? "?"
            // (this, RtThrow and what calls a closure say nothing of where it was)
            if name.hasPrefix("Rt") || name.hasPrefix("rt") { continue }
            let into = String(UInt(bitPattern: at) - UInt(bitPattern: base), radix: 16)
            all.append("\tat " + name + "(" + image + " + 0x" + into + ")")
            if all.count == 40 { break }
        }
        return all.joined(separator: "\n")
    }

    /// The function's own name out of a symbol's, "$s3App22TranscriptView_measure…" being the module's and then it, each
    /// after how long it is; the symbol as it is where it is not written so.
    private static func readable(_ symbol: String) -> String {
        guard symbol.hasPrefix("$s") else { return symbol }
        var rest = symbol.dropFirst(2)
        var names: [String] = []
        while names.count < 2 {
            let digits = rest.prefix { $0.isNumber }
            guard !digits.hasPrefix("0"), let length = Int(digits), rest.count >= digits.count + length else { return symbol }
            rest = rest.dropFirst(digits.count)
            names.append(String(rest.prefix(length)))
            rest = rest.dropFirst(length)
        }
        return names[1]
    }
}

func Exception_new(_ msg: V = .vStr("")) -> V { rtException("Exception", rtS(msg)) }
func RuntimeException_new(_ msg: V = .vNull) -> V { rtException("RuntimeException", rtS(msg)) }
func IllegalStateException_new(_ msg: V = .vNull) -> V { rtException("IllegalStateException", rtS(msg)) }
func IllegalArgumentException_new(_ msg: V = .vNull) -> V { rtException("IllegalArgumentException", rtS(msg)) }
func MatchError_new(_ v: V = .vNull) -> V { rtException("MatchError", "MatchError: " + rtS(v)) }
func AssertionError_new(_ msg: V = .vNull) -> V {
    if case .vNull = msg { return rtException("AssertionError", "assertion failed") }
    return rtException("AssertionError", "assertion failed: " + rtS(msg))
}

func RtAssert(_ cond: V, _ msg: V = .vNull) throws -> V {
    if !cond.rtTrue {
        var text = "assertion failed"
        if case .vNull = msg {} else { text += ": " + rtS(try RtForce(msg)) }
        try RtThrow(rtException("AssertionError", text))
    }
    return .vNull
}

/** A synchronized block on `lock` where a value is wanted: the worker's while it is in it (WorkRuntime.swift). */
func RtSynchronized(_ lock: V, _ thunk: V) throws -> V {
    let entered = rtEnter(lock)
    defer { rtLeave(entered) }
    return try RtForce(thunk)
}

let rtUnit: V = rtObj([Name.n__cls: .vStr("Unit"), Name.n__fields: rtArr([])])
func RtUnit() -> V { rtUnit }

// MARK: - collections

func _append(_ xs: V, _ x: V) -> V {
    if case .vArr(let a) = xs { return .vArr(a.adding(x, front: false)) }
    return rtArr(rtItems(xs) + [x])
}
func _prepend(_ x: V, _ xs: V) -> V {
    if case .vArr(let a) = xs { return .vArr(a.adding(x, front: true)) }
    return rtArr([x] + rtItems(xs))
}
func _concat(_ xs: V, _ ys: V) -> V { rtArr(rtItems(xs) + rtItems(ys)) }
func _arrMap(_ xs: V, _ cl: V) throws -> V { rtArr(try rtItems(xs).map { try RtCall(cl, $0) }) }
func _arrFlatMap(_ xs: V, _ cl: V) throws -> V {
    var r: [V] = []
    for e in rtItems(xs) {
        let sub = try RtCall(cl, e)
        switch sub {
        case .vArr(let a): r.append(contentsOf: a.items)
        case .vNull: break
        default:
            if rtIsIter(sub) { r.append(contentsOf: rtItems(try _iterList(sub))) } else { r.append(_someValue(sub)) }
        }
    }
    return rtArr(r)
}
func _arrFilter(_ xs: V, _ cl: V) throws -> V { rtArr(try rtItems(xs).filter { try RtCall(cl, $0).rtTrue }) }
func _arrFilterNot(_ xs: V, _ cl: V) throws -> V {
    rtArr(try rtItems(xs).filter { !(try RtCall(cl, $0).rtTrue) })
}
@discardableResult
func _arrForeach(_ xs: V, _ cl: V) throws -> V {
    for e in rtItems(xs) { _ = try RtCall(cl, e) }
    return .vNull
}
func _arrExists(_ xs: V, _ cl: V) throws -> V {
    for e in rtItems(xs) where try RtCall(cl, e).rtTrue { return .vBool(true) }
    return .vBool(false)
}
func _arrForall(_ xs: V, _ cl: V) throws -> V {
    for e in rtItems(xs) where !(try RtCall(cl, e).rtTrue) { return .vBool(false) }
    return .vBool(true)
}
func _arrFind(_ xs: V, _ cl: V) throws -> V {
    for e in rtItems(xs) where try RtCall(cl, e).rtTrue { return e }
    return .vNull
}
func _arrSet(_ xs: V, _ i: V, _ v: V) -> V {
    if case .vArr(let a) = xs, case .vInt(let k) = i, k >= 0, k < a.items.count { a.items[k] = v }
    return .vNull
}
func _arrSet(_ xs: V, _ i: Int, _ v: V) -> V {
    if case .vArr(let a) = xs, i >= 0, i < a.items.count { a.items[i] = v }
    return .vNull
}
func _arrCount(_ xs: V, _ cl: V) throws -> V {
    var n = 0
    for e in rtItems(xs) where try RtCall(cl, e).rtTrue { n += 1 }
    return .vInt(n)
}
func _arrIndexWhere(_ xs: V, _ cl: V) throws -> V {
    for (i, e) in rtItems(xs).enumerated() where try RtCall(cl, e).rtTrue { return .vInt(i) }
    return .vInt(-1)
}
/** xs.collect(pf) (and collectFirst) where pf is a value: an element it says it does not take is left out, and one of a
  * function that cannot say throws its MatchError, which leaves it out too. Cases written in place go to _collectCases. */
func _collect(_ xs: V, _ pf: V, _ first: Bool) throws -> V {
    var r: [V] = []
    for e in rtItems(xs) where try _pfDefined(pf, e).rtTrue {
        do {
            let v = try RtCall(pf, e)
            if first { return v }
            r.append(v)
        } catch let error as RtError {
            if rtS(error.v[Name.n__cls]) != "MatchError" { throw error }
        }
    }
    return first ? .vNull : rtArr(r)
}
/** xs.collect { case … } (and collectFirst): an element none of the cases takes comes back with the closure's
  * env._miss set (the emitter's emitPartialClosure), rather than as a MatchError thrown and caught. */
func _collectCases(_ xs: V, _ pf: V, _ first: Bool) throws -> V {
    var r: [V] = []
    let env = pf[Name.n_env]
    env[Name.n__miss] = .vBool(false)
    for e in rtItems(xs) {
        let v = try RtCall(pf, e)
        if env[Name.n__miss].rtTrue { env[Name.n__miss] = .vBool(false) }
        else {
            if first { return v }
            r.append(v)
        }
    }
    return first ? .vNull : rtArr(r)
}
func _contains(_ xs: V, _ x: V) -> V { .vBool(rtSetHas(xs, x)) }
func _arrIndexOf(_ xs: V, _ x: V) -> V { .vInt(rtItems(xs).firstIndex { rtEq($0, x) } ?? -1) }
func _optToList(_ o: V) -> V { if case .vNull = o { return rtArr([]) }; return rtArr([_someValue(o)]) }
func _mkString(_ xs: V, _ sep: V) -> V { .vStr(rtItems(xs).map(rtS).joined(separator: rtS(sep))) }
/// A collection's first `n`, or the rest after them; a String's are a String, as the Roku's are (a String's `take`
/// was a list of its characters, which a name cut short with it, `Focus.named`'s, came out as "List()").
func _take(_ xs: V, _ n: V) -> V {
    guard case .vInt(let k) = n else { return rtArr([]) }
    if case .vStr(let s) = xs { return .vStr(rtStrSplit(s, k).0) }
    return rtArr(Array(rtItems(xs).prefix(max(0, k))))
}
func _drop(_ xs: V, _ n: V) -> V {
    guard case .vInt(let k) = n else { return xs }
    if case .vStr(let s) = xs { return .vStr(rtStrSplit(s, k).1) }
    if case .vArr(let a) = xs { return .vArr(a.dropping(k)) }
    return rtArr(Array(rtItems(xs).dropFirst(max(0, k))))
}
/// A String cut after `n` UTF-16 units, as the JVM counts them, a surrogate pair kept whole on the side it starts on.
func rtStrSplit(_ s: String, _ n: Int) -> (String, String) {
    var units = 0
    var at = s.unicodeScalars.startIndex
    for scalar in s.unicodeScalars {
        if units >= n { break }
        units += scalar.utf16.count
        at = s.unicodeScalars.index(after: at)
    }
    return (String(s.unicodeScalars[..<at]), String(s.unicodeScalars[at...]))
}
func _sortBy(_ xs: V, _ cl: V) throws -> V {
    let keyed = try rtItems(xs).map { (k: try RtCall(cl, $0), v: $0) }
    return rtArr(rtStableSort(keyed) { rtCompare($0.k, $1.k) < 0 }.map { $0.v })
}
func rtStableSort<T>(_ xs: [T], _ less: (T, T) throws -> Bool) rethrows -> [T] {
    try xs.enumerated().sorted { a, b in
        rtSafe()
        if try less(a.element, b.element) { return true }
        if try less(b.element, a.element) { return false }
        return a.offset < b.offset
    }.map { $0.element }
}
func _last(_ xs: V) -> V { rtItems(xs).last ?? .vNull }
func _headOption(_ xs: V) -> V { rtItems(xs).first ?? .vNull }
func _lastOption(_ xs: V) -> V { _last(xs) }
func _reverse(_ xs: V) -> V { rtArr(rtItems(xs).reversed()) }
func _distinct(_ xs: V) -> V {
    let items = rtItems(xs)
    // (a long one by its values' hashes: compared each with all before it, a few thousand names took seconds)
    if items.count > 16 {
        let keys = RtKeys()
        for e in items {
            rtSafe()
            _ = keys.add(e)
        }
        return rtArr(keys.all)
    }
    var r: [V] = []
    for e in items where !r.contains(where: { rtEq($0, e) }) { r.append(e) }
    return rtArr(r)
}
func _sum(_ xs: V) -> V { rtItems(xs).reduce(.vInt(0), +) }
func _minList(_ xs: V) -> V { rtItems(xs).min { rtCompare($0, $1) < 0 } ?? .vNull }
/// `minBy` and `maxBy`: the first element whose key is least or greatest; none of an empty one.
func _minBy(_ xs: V, _ cl: V, _ least: Bool) throws -> V {
    let items = rtItems(xs)
    guard var best = items.first else { return .vNull }
    var bk = try RtCall(cl, best)
    for e in items.dropFirst() {
        let k = try RtCall(cl, e)
        if least ? rtCompare(k, bk) < 0 : rtCompare(k, bk) > 0 {
            best = e
            bk = k
        }
    }
    return best
}
func _maxList(_ xs: V) -> V { rtItems(xs).max { rtCompare($0, $1) < 0 } ?? .vNull }
func _arrFoldLeft(_ xs: V, _ z: V, _ cl: V) throws -> V {
    var acc = z
    for e in rtItems(xs) { acc = try RtCall(cl, acc, e) }
    return acc
}
func _zip(_ xs: V, _ ys: V) -> V {
    rtArr(zip(rtItems(xs), rtItems(ys)).map { Tuple2($0.0, $0.1) })
}
func _zipWithIndex(_ xs: V) -> V {
    rtArr(rtItems(xs).enumerated().map { Tuple2($0.element, .vInt($0.offset)) })
}
func _until(_ a: V, _ b: V) -> V {
    guard case .vInt(let x) = a, case .vInt(let y) = b, x < y else { return rtArr([]) }
    return rtArr((x..<y).map { .vInt($0) })
}
func _toIncl(_ a: V, _ b: V) -> V {
    guard case .vInt(let x) = a, case .vInt(let y) = b, x <= y else { return rtArr([]) }
    return rtArr((x...y).map { .vInt($0) })
}
func _sortedPrim(_ xs: V) -> V { rtArr(rtStableSort(rtItems(xs)) { rtCompare($0, $1) < 0 }) }
/** `xs.sorted` over Ordered elements: stable, calling each element's `compare` slot. */
func _sortedOrdered(_ xs: V) throws -> V {
    rtArr(try rtStableSort(rtItems(xs)) { a, b in try rtCompare(a[Name.n_compare](a, b), .vInt(0)) < 0 })
}
func Tuple2(_ a: V = .vNull, _ b: V = .vNull) -> V { rtMake(Shape.pair, a, b) }
func Tuple3(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull) -> V { rtObj([Name.n__1: a, Name.n__2: b, Name.n__3: c]) }
func Tuple4(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull, _ d: V = .vNull) -> V { rtObj([Name.n__1: a, Name.n__2: b, Name.n__3: c, Name.n__4: d]) }
func wrapRefArray(_ a: V = .vNull) -> V { a }
func wrapIntArray(_ a: V = .vNull) -> V { a }
func wrapLongArray(_ a: V = .vNull) -> V { a }
func wrapDoubleArray(_ a: V = .vNull) -> V { a }
func wrapBooleanArray(_ a: V = .vNull) -> V { a }
func wrapByteArray(_ a: V = .vNull) -> V { a }
func wrapShortArray(_ a: V = .vNull) -> V { a }
func wrapCharArray(_ a: V = .vNull) -> V { a }
func wrapFloatArray(_ a: V = .vNull) -> V { a }
func intWrapper(_ x: V = .vNull) -> V { x }

// MARK: - Option (a nullable: Some(x) is x, None is null)

// (`_someValue`, in CollectionsRuntime.swift: what one that is there holds, which is itself but for a `Some(None)`)
func _optMap(_ o: V, _ cl: V) throws -> V { if case .vNull = o { return .vNull }; return try RtCall(cl, _someValue(o)) }
@discardableResult
func _optForeach(_ o: V, _ cl: V) throws -> V { if case .vNull = o {} else { _ = try RtCall(cl, _someValue(o)) }; return .vNull }
func _getOrElse(_ o: V, _ d: V) -> V { if case .vNull = o { return d }; return _someValue(o) }
func _getOrElseThunk(_ o: V, _ alt: V) throws -> V { if case .vNull = o { return try RtForce(alt) }; return _someValue(o) }
func _optOrElse(_ o: V, _ alt: V) throws -> V { if case .vNull = o { return try RtForce(alt) }; return o }
func _optFilter(_ o: V, _ cl: V) throws -> V {
    if case .vNull = o { return .vNull }
    return try RtCall(cl, _someValue(o)).rtTrue ? o : .vNull
}
func _optFilterNot(_ o: V, _ cl: V) throws -> V {
    if case .vNull = o { return .vNull }
    return try RtCall(cl, _someValue(o)).rtTrue ? .vNull : o
}
func _optForall(_ o: V, _ cl: V) throws -> V { if case .vNull = o { return .vBool(true) }; return try RtCall(cl, _someValue(o)) }
func _optExists(_ o: V, _ cl: V) throws -> V { if case .vNull = o { return .vBool(false) }; return try RtCall(cl, _someValue(o)) }
func _optFold(_ o: V, _ ifEmpty: V, _ cl: V) throws -> V { if case .vNull = o { return ifEmpty }; return try RtCall(cl, _someValue(o)) }
func _optContains(_ o: V, _ x: V) -> V { if case .vNull = o { return .vBool(false) }; return _eq(_someValue(o), x) }

// MARK: - Try / Either

func Success(_ v: V) -> V { rtObj([Name.n__cls: .vStr("Success"), Name.n_value: v, Name.n__fields: rtArr([.vStr("value")])]) }
func Failure(_ e: V) -> V {
    rtObj([Name.n__cls: .vStr("Failure"), Name.n_exception: e, Name.n_error: e, Name.n__fields: rtArr([.vStr("exception")])])
}
func RtLeft(_ v: V) -> V { rtObj([Name.n__cls: .vStr("Left"), Name.n_value: v, Name.n__fields: rtArr([.vStr("value")])]) }
func RtRight(_ v: V) -> V { rtObj([Name.n__cls: .vStr("Right"), Name.n_value: v, Name.n__fields: rtArr([.vStr("value")])]) }
func rtIsRight(_ t: V) -> Bool { let c = rtS(t[Name.n__cls]); return c == "Success" || c == "Right" }
func _tryMap(_ t: V, _ cl: V) throws -> V {
    rtIsRight(t) ? rtObj([Name.n__cls: t[Name.n__cls], Name.n_value: try RtCall(cl, t[Name.n_value]), Name.n__fields: t[Name.n__fields]]) : t
}
func _tryFlatMap(_ t: V, _ cl: V) throws -> V { rtIsRight(t) ? try RtCall(cl, t[Name.n_value]) : t }
func _tryFold(_ t: V, _ fa: V, _ fb: V) throws -> V {
    let c = rtS(t[Name.n__cls])
    if c == "Failure" || c == "Left" {
        var arg = t[Name.n_error]
        if case .vNull = arg { arg = t[Name.n_value] }
        return try RtCall(fa, arg)
    }
    return try RtCall(fb, t[Name.n_value])
}
func _tryGetOrElse(_ t: V, _ d: V) -> V { rtIsRight(t) ? t[Name.n_value] : d }
func _tryToOption(_ t: V) -> V { rtIsRight(t) ? t[Name.n_value] : .vNull }
func _tryIsRight(_ t: V) -> V { .vBool(rtIsRight(t)) }
func _tryIsLeft(_ t: V) -> V { .vBool(!rtIsRight(t)) }
func _tryForeach(_ t: V, _ cl: V) throws -> V {
    if rtIsRight(t) { _ = try RtCall(cl, t[Name.n_value]) }
    return .vNull
}
func _tryExists(_ t: V, _ cl: V) throws -> V { rtIsRight(t) ? try RtCall(cl, t[Name.n_value]) : .vBool(false) }
func _tryForall(_ t: V, _ cl: V) throws -> V { rtIsRight(t) ? try RtCall(cl, t[Name.n_value]) : .vBool(true) }
func _tryContains(_ t: V, _ x: V) -> V { rtIsRight(t) ? _eq(t[Name.n_value], x) : .vBool(false) }
/// `orElse`: the alternative (a thunk) where there is no value.
func _tryOrElse(_ t: V, _ alt: V) throws -> V { rtIsRight(t) ? t : try RtForce(alt) }
/// `filterOrElse`: a Right whose value fails the test becomes a Left of the alternative (a thunk).
func _eitherFilterOrElse(_ t: V, _ cl: V, _ alt: V) throws -> V {
    if rtIsRight(t), !(try RtCall(cl, t[Name.n_value])).rtTrue { return RtLeft(try RtForce(alt)) }
    return t
}
func _eitherSwap(_ t: V) -> V { rtIsRight(t) ? RtLeft(t[Name.n_value]) : RtRight(t[Name.n_value]) }
func _eitherMerge(_ t: V) -> V { t[Name.n_value] }

// MARK: - immutable Set (array-backed, `==` membership)

/// An object `rtEq` compares by identity alone: one of the program's classes that is not a case class (a `_cls`, no
/// `_fields`) and not a Map. Two such are equal only where they are the same object.
func rtIdentityObj(_ v: V) -> Obj? {
    guard case .vObj(let o) = v, o.has(Name.cls.id), !o.has(Name.fields.id), !o.has(Name.map.id) else {
        return nil
    }
    return o
}
/// The identities of a collection's items, where every one is compared by identity; nil where one is not.
func rtIds(_ a: Arr) -> Set<ObjectIdentifier>? {
    if a.idsKnown { return a.ids }
    var s = Set<ObjectIdentifier>(minimumCapacity: a.items.count)
    var all = true
    for e in a.items {
        guard let o = rtIdentityObj(e) else { all = false; break }
        s.insert(ObjectIdentifier(o))
    }
    a.ids = all ? s : nil
    a.idsKnown = true
    return a.ids
}
/// `xs.contains(x)` by Scala's `==`: for an object compared by identity in a large collection of them, by their
/// identities (`rtIds`, kept with the collection) rather than an item at a time.
func rtSetHas(_ xs: V, _ x: V) -> Bool {
    if case .vArr(let a) = xs, let t = a.table { return t.find(x) >= 0 }
    if case .vArr(let a) = xs, a.items.count > 8, let o = rtIdentityObj(x), let ids = rtIds(a) {
        return ids.contains(ObjectIdentifier(o))
    }
    return rtItems(xs).contains { rtEq($0, x) }
}
func _setHas(_ s: V, _ x: V) -> V { .vBool(rtSetHas(s, x)) }
func _setAdd(_ s: V, _ x: V) -> V {
    if rtSetHas(s, x) { return rtArr(rtItems(s)) }
    let r = Arr(rtItems(s) + [x])
    // what was known of the set by identity, carried on, so that a set grown an item at a time is not gone through again
    if case .vArr(let a) = s, a.idsKnown {
        if let ids = a.ids, let o = rtIdentityObj(x) {
            var more = ids
            more.insert(ObjectIdentifier(o))
            r.ids = more
        }
        r.idsKnown = true
    }
    return .vArr(r)
}
func _setRemove(_ s: V, _ x: V) -> V { rtArr(rtItems(s).filter { !rtEq($0, x) }) }
func _setDiff(_ a: V, _ b: V) -> V {
    if rtItems(a).isEmpty || rtItems(b).isEmpty { return a }
    return rtArr(rtItems(a).filter { !rtSetHas(b, $0) })
}
func _setUnion(_ a: V, _ b: V) -> V {
    var extra: [V] = []
    for e in rtItems(b) where !rtSetHas(a, e) && !extra.contains(where: { rtEq($0, e) }) { extra.append(e) }
    return rtArr(rtItems(a) + extra)
}
func _setIntersect(_ a: V, _ b: V) -> V { rtArr(rtItems(a).filter { rtSetHas(b, $0) }) }

// MARK: - immutable Map with object keys (an entry list)

func _mapEmpty() -> V { rtObj([Name.n__map: .vBool(true), Name.n_entries: rtArr([])]) }
func _rtIsEntryMap(_ m: V) -> Bool { rtHas(m, Name.n__map) }
func _mapSize(_ m: V) -> V { _rtIsEntryMap(m) ? rtCount(m[Name.n_entries]) : rtCount(m) }
/// Where each String key of a large map is in its entries, made the first time the map is looked in and kept with it
/// (`_index`): a map is never changed in place (`_mapPut` makes another), so it stays true. A table of an app's words
/// (thousands of them) was searched from its start at every lookup, and made one copy of itself per entry.
final class RtMapIndex {
    let at: [String: Int]
    init(_ at: [String: Int]) { self.at = at }
}
func rtMapIndex(_ m: V) -> RtMapIndex? {
    if case .vRef(let o) = m[Name.n__index], let index = o as? RtMapIndex { return index }
    let entries = rtItems(m[Name.n_entries])
    if entries.count < 16 { return nil }
    var at: [String: Int] = [:]
    for (i, e) in entries.enumerated() {
        guard case .vStr(let k) = e[Name.n_k] else { return nil }
        if at[k] == nil { at[k] = i }
    }
    let index = RtMapIndex(at)
    m[Name.n__index] = .vRef(index)
    return index
}
/// The entry of `k`, or -1: by the table of a map that is changed in place (MutableRuntime.swift), or by the index where
/// the map is large and keyed by Strings.
func _mapFind(_ m: V, _ k: V) -> Int {
    if let t = rtMapTable(m) { return t.find(k) }
    if case .vStr(let s) = k, let index = rtMapIndex(m) { return index.at[s] ?? -1 }
    return rtItems(m[Name.n_entries]).firstIndex { rtEq($0[Name.n_k], k) } ?? -1
}
func _mapGet(_ m: V, _ k: V) -> V {
    if case .vNull = m { return .vNull }
    if !_rtIsEntryMap(m) { return m[rtS(k)] }
    let i = _mapFind(m, k)
    return i < 0 ? .vNull : rtItems(m[Name.n_entries])[i][Name.n_v]
}
/// A collection Scala reads as a function (`run.map(heights)`): a sequence as its element at an index, a map as its
/// value at a key, a set as whether it holds a value.
func _seqAsFn(_ xs: V) -> V { rtClosure({ env, args in env[Name.n_xs][args[V.vInt(0)]] }, rtObj([Name.n_xs: xs])) }
func _mapAsFn(_ m: V) -> V { rtClosure({ env, args in _mapGet(env[Name.n_m], args[V.vInt(0)]) }, rtObj([Name.n_m: m])) }
func _setAsFn(_ s: V) -> V { rtClosure({ env, args in _setHas(env[Name.n_s], args[V.vInt(0)]) }, rtObj([Name.n_s: s])) }
func _mapHas(_ m: V, _ k: V) -> V {
    if case .vNull = m { return .vBool(false) }
    if !_rtIsEntryMap(m) { return .vBool(rtHas(m, rtS(k))) }
    return .vBool(_mapFind(m, k) >= 0)
}
func _mapGetOrElse(_ m: V, _ k: V, _ d: V) -> V {
    if case .vBool(true) = _mapHas(m, k) { return _mapGet(m, k) }
    return d
}
func _mapPut(_ m0: V, _ k: V, _ v: V) -> V {
    let m: V
    if case .vNull = m0 { m = _mapEmpty() } else { m = m0 }
    var entries: [V] = []
    var replaced = false
    for e in rtItems(m[Name.n_entries]) {
        if !replaced && rtEq(e[Name.n_k], k) { entries.append(rtObj([Name.n_k: k, Name.n_v: v])); replaced = true }
        else { entries.append(e) }
    }
    if !replaced { entries.append(rtObj([Name.n_k: k, Name.n_v: v])) }
    return rtObj([Name.n__map: .vBool(true), Name.n_entries: rtArr(entries)])
}
func _mapPutT(_ m: V, _ t: V) -> V { _mapPut(m, t[Name.n__1], t[Name.n__2]) }
func _mapRemove(_ m: V, _ k: V) -> V {
    if case .vNull = m { return _mapEmpty() }
    return rtObj([Name.n__map: .vBool(true), Name.n_entries: rtArr(rtItems(m[Name.n_entries]).filter { !rtEq($0[Name.n_k], k) })])
}
func _mapKeys(_ m: V) -> V { rtArr(rtItems(m[Name.n_entries]).map { $0[Name.n_k] }) }
func _mapValues(_ m: V) -> V { rtArr(rtItems(m[Name.n_entries]).map { $0[Name.n_v] }) }
func _mapToList(_ m: V) -> V { rtArr(rtItems(m[Name.n_entries]).map { Tuple2($0[Name.n_k], $0[Name.n_v]) }) }
/// A map of `pairs`, a later key's value in place of an earlier's: in one pass where every key is a String, as an
/// app's table of words is, where a put per pair copied the whole map each time.
func _mapFromPairs(_ pairs: V) -> V {
    let items = rtItems(pairs)
    var at: [String: Int] = [:]
    var entries: [V] = []
    entries.reserveCapacity(items.count)
    for p in items {
        guard case .vStr(let k) = p[Name.n__1] else { return items.reduce(_mapEmpty()) { _mapPut($0, $1[Name.n__1], $1[Name.n__2]) } }
        let e = rtObj([Name.n_k: p[Name.n__1], Name.n_v: p[Name.n__2]])
        if let i = at[k] { entries[i] = e } else { at[k] = entries.count; entries.append(e) }
    }
    return rtObj([Name.n__map: .vBool(true), Name.n_entries: rtArr(entries)])
}
func _mapConcat(_ m: V, _ pairs: V) -> V { rtItems(pairs).reduce(m) { _mapPut($0, $1[Name.n__1], $1[Name.n__2]) } }
func _mapRemoveAll(_ m: V, _ keys: V) -> V { rtItems(keys).reduce(m) { _mapRemove($0, $1) } }
func _mapEq(_ a: V, _ b: V) -> V {
    let ae = rtItems(a[Name.n_entries]), be = rtItems(b[Name.n_entries])
    if ae.count != be.count { return .vBool(false) }
    for e in ae {
        let i = _mapFind(b, e[Name.n_k])
        if i < 0 || !rtEq(be[i][Name.n_v], e[Name.n_v]) { return .vBool(false) }
    }
    return .vBool(true)
}

// MARK: - rapid.Task (the network module)
// One thread: a task is a continuation-passing computation, { _cls: "Task", run: fn } where `run` takes the
// callback and the callback takes (ok, value). A Completable holds its waiters instead. `sync` returns only a
// task that completes at once; anything that would block is an error here. `sleep` is the main queue's timer.

// Closures the runtime invokes through RtInvoke are `{ fn, env }` objects whose `fn` takes (env, args), like the
// emitted ones; `run` takes the callback, a callback takes (ok, value). What the Swift closure captures of the
// program's values goes in its `env` as well (`keep`), as the Roku's RtTask and RtCb keep theirs: the cycle collector
// marks through objects' fields and never into a Swift closure, so a task waiting on a request across a collection
// otherwise had its map function and its callback cleared under it, and the request answered into nothing.
func RtTask(_ keep: [V], _ run: @escaping (V) throws -> V) -> V {
    rtObj([Name.n__cls: .vStr("Task"), Name.n_run: rtClosure({ _, args in try run(rtArg(rtItems(args), 0)) }, rtArr(keep))])
}
func RtCb(_ keep: [V], _ f: @escaping (V, V) throws -> V) -> V {
    rtClosure({ _, args in let a = rtItems(args); return try f(rtArg(a, 0), rtArg(a, 1)) }, rtArr(keep))
}
func rtThunk(_ keep: [V], _ f: @escaping () throws -> V) -> V { rtClosure({ _, _ in try f() }, rtArr(keep)) }
func rtB(_ v: V) -> Bool { if case .vBool(let b) = v { return b }; return false }
func rtCall(_ cb: V, _ ok: Bool, _ v: V) throws { _ = try RtCall(cb, .vBool(ok), v) }
/** The exception value of a thrown error, as the emitted `catch` sees it. */
func rtErrorValue(_ error: Error) -> V {
    if let e = error as? RtError { return e.v }
    return rtException("RuntimeException", "\(error)")
}
func RapidTask_run(_ t: V, _ cb: V) throws -> V {
    if case .vNull = t { try rtCall(cb, true, .vNull); return .vNull }
    if rtS(t[Name.n__cls]) == "Completable" {
        if rtB(t[Name.n_done]) { try rtCall(cb, rtB(t[Name.n_ok]), t[Name.n_value]) }
        else if case .vArr(let ws) = t[Name.n_waiters] { ws.items.append(cb) }
        return .vNull
    }
    _ = try RtCall(t[Name.n_run], cb)
    return .vNull
}
func RapidTaskObj_pure(_ v: V) -> V { RtTask([v]) { cb in try rtCall(cb, true, v); return .vNull } }
func RapidTaskObj_unit() -> V { RapidTaskObj_pure(.vNull) }
func RapidTaskObj_error(_ e: V) -> V { RtTask([e]) { cb in try rtCall(cb, false, e); return .vNull } }
func RapidTaskObj_apply(_ thunk: V) -> V {
    RtTask([thunk]) { cb in
        let v: V
        do { v = try RtForce(thunk) } catch { try rtCall(cb, false, rtErrorValue(error)); return .vNull }
        try rtCall(cb, true, v)
        return .vNull
    }
}
func RapidTaskObj_defer(_ thunk: V) -> V {
    RtTask([thunk]) { cb in
        let t: V
        do { t = try RtForce(thunk) } catch { try rtCall(cb, false, rtErrorValue(error)); return .vNull }
        return try RapidTask_run(t, cb)
    }
}
func RapidTaskObj_sleep(_ d: V) -> V {
    let ms = rtDouble(RtDurationMs(d))
    return RtTask([]) { cb in
        RtSetTimeout(ms, rtThunk([cb]) { try rtCall(cb, true, .vNull); return .vNull })
        return .vNull
    }
}
func RapidTaskObj_completable() -> V {
    rtObj([Name.n__cls: .vStr("Completable"), Name.n_done: .vBool(false), Name.n_ok: .vBool(false), Name.n_value: .vNull, Name.n_waiters: rtArr([])])
}
func RtTaskComplete(_ c: V, _ ok: Bool, _ v: V) throws -> V {
    if rtB(c[Name.n_done]) { return .vNull }
    c[Name.n_done] = .vBool(true); c[Name.n_ok] = .vBool(ok); c[Name.n_value] = v
    let ws = rtItems(c[Name.n_waiters])
    c[Name.n_waiters] = rtArr([])
    for w in ws { try rtCall(w, ok, v) }
    return .vNull
}
func RapidTask_success(_ c: V, _ v: V) throws -> V { try RtTaskComplete(c, true, v) }
func RapidTask_failure(_ c: V, _ e: V) throws -> V { try RtTaskComplete(c, false, e) }
func RapidTask_map(_ t: V, _ f: V) -> V {
    RtTask([t, f]) { cb in
        try RapidTask_run(t, RtCb([f, cb]) { ok, v in
            if !rtB(ok) { try rtCall(cb, false, v); return .vNull }
            let r: V
            do { r = try RtCall(f, v) } catch { try rtCall(cb, false, rtErrorValue(error)); return .vNull }
            try rtCall(cb, true, r)
            return .vNull
        })
    }
}
func RapidTask_flatMap(_ t: V, _ f: V) -> V {
    RtTask([t, f]) { cb in
        try RapidTask_run(t, RtCb([f, cb]) { ok, v in
            if !rtB(ok) { try rtCall(cb, false, v); return .vNull }
            let nt: V
            do { nt = try RtCall(f, v) } catch { try rtCall(cb, false, rtErrorValue(error)); return .vNull }
            return try RapidTask_run(nt, cb)
        })
    }
}
func RapidTask_handleError(_ t: V, _ f: V) -> V {
    RtTask([t, f]) { cb in
        try RapidTask_run(t, RtCb([f, cb]) { ok, v in
            if rtB(ok) { try rtCall(cb, true, v); return .vNull }
            let nt: V
            do { nt = try RtCall(f, v) } catch { try rtCall(cb, false, rtErrorValue(error)); return .vNull }
            return try RapidTask_run(nt, cb)
        })
    }
}
func RapidTask_guarantee(_ t: V, _ thunk: V) -> V {
    RtTask([t, thunk]) { cb in
        try RapidTask_run(t, RtCb([thunk, cb]) { ok, v in
            try RapidTask_run(try RtForce(thunk), RtCb([cb, v]) { _, _ in try rtCall(cb, rtB(ok), v); return .vNull })
        })
    }
}
/// task.attempt: always succeeds, with the task's outcome as a Try.
func RapidTask_attempt(_ t: V) -> V {
    RtTask([t]) { cb in
        try RapidTask_run(t, RtCb([cb]) { ok, v in
            try rtCall(cb, true, rtB(ok) ? Success(v) : Failure(v))
            return .vNull
        })
    }
}
func RapidTask_timeout(_ t: V, _ d: V) -> V {
    let ms = rtDouble(RtDurationMs(d))
    return RtTask([t]) { cb in
        let state = rtObj([Name.n_fired: .vBool(false)])
        RtSetTimeout(ms, rtThunk([state, cb]) {
            if rtB(state[Name.n_fired]) { return .vNull }
            state[Name.n_fired] = .vBool(true)
            try rtCall(cb, false, rtException("TimeoutException", "Task timed out after \(Int(ms)) ms"))
            return .vNull
        })
        return try RapidTask_run(t, RtCb([state, cb]) { ok, v in
            if rtB(state[Name.n_fired]) { return .vNull }
            state[Name.n_fired] = .vBool(true)
            try rtCall(cb, rtB(ok), v)
            return .vNull
        })
    }
}
func RapidTask_unit(_ t: V) -> V { RapidTask_map(t, rtClosure({ _, _ in .vNull }, .vNull)) }
func RapidTask_foreach(_ t: V, _ f: V) throws -> V { try RapidTask_start(RapidTask_map(t, f)) }
func RapidTask_start(_ t: V) throws -> V {
    _ = try RapidTask_run(t, RtCb([]) { ok, v in
        // a started task's failure nothing was there to hear: reported, as a thread's uncaught exception is
        if !rtB(ok) {
            print("[rt] task failed: " + rtS(_getMessage(v)))
            RtReportError("a task", RtError(v: v))
        }
        return .vNull
    })
    return RapidTaskObj_pure(.vNull)
}
func RapidTask_startUnit(_ t: V) throws -> V { _ = try RapidTask_start(t); return .vNull }
func RapidTask_sync(_ t: V) throws -> V {
    let box = rtObj([Name.n_done: .vBool(false), Name.n_ok: .vBool(false), Name.n_v: .vNull])
    _ = try RapidTask_run(t, RtCb([box]) { ok, v in
        box[Name.n_done] = .vBool(true); box[Name.n_ok] = ok; box[Name.n_v] = v
        return .vNull
    })
    if !rtB(box[Name.n_done]) {
        try RtThrow(rtException("IllegalStateException", "Task.sync: the task did not complete at once (one thread)"))
    }
    if !rtB(box[Name.n_ok]) { try RtThrow(box[Name.n_v]) }
    return box[Name.n_v]
}
/** A one-shot timer on the main queue: `cb` (a zero-argument closure) runs after `ms`, held for the cycle collector
  * until then, and what it throws is reported (RtReportError) as nothing caught it, the timer said with it
  * (RtTimerRun). */
func RtSetTimeout(_ ms: Double, _ cb: V) {
    let held = RtHeld.hold(cb)
    RtTimers.next += 1
    let id = RtTimers.next
    DispatchQueue.main.asyncAfter(deadline: .now() + max(ms, 0) / 1000.0) {
        RtHeld.release(held)
        RtTimerRun(id, ms / 1000.0, cb)
    }
}

/** The timers set (RtSetTimeout, uiAfter, uiLater), each numbered for what it says should it fail. */
enum RtTimers {
    @exclusivity(unchecked) static var next = 0
}

/** A timer's closure run (the timer `id`, set `seconds` ahead): what it throws, or a closure that is not one any more,
  * is reported as RtGuard reports it, saying which timer it was and who set it (RtDescribe of its closure, held since).
  * "in a timer: RuntimeException: not a function: nil" said only that something had failed in one. */
func RtTimerRun(_ id: Int, _ seconds: Double, _ cb: V) {
    func place() -> String {
        "a timer (#\(id), \(seconds == 0 ? "the next turn" : String(format: "%.3g s", seconds)), set by " +
            RtDescribe(cb, 3) + ")"
    }
    if !rtIsFn(cb) {
        RtReportProblem(place(), "the timer's closure is gone: " + rtKindName(cb), "")
        return
    }
    do { _ = try RtCall(cb) }
    catch { RtReportError(place(), error) }
}

/** A closure of the program's said for a person reading a report: the class whose code made it (its env's `self`)
  * and the names it holds, or, for one of the runtime's (RtCb, rtThunk), the closures it keeps, `depth` deep. An
  * object the collector cleared says so: it has no fields left. */
func RtDescribe(_ v: V, _ depth: Int) -> String {
    guard case .vObj(let o) = v else { return rtKindName(v) }
    if o.fields.isEmpty { return "an object the collector cleared" }
    guard rtIsFn(v) else {
        if case .vStr(let c) = v[Name.n__cls] { return "a " + c }
        return "an object"
    }
    switch v[Name.n_env] {
    case .vObj(let env):
        let me = env.fields["self"] ?? .vNull
        var owner = "an object"
        if case .vStr(let c) = me[Name.n__cls] { owner = c } else if case .vNull = me { owner = "no object" }
        let names = env.fields.keys.filter { $0 != "self" && $0 != "fn" }.sorted()
        return "a closure of " + owner + (names.isEmpty ? "" : " holding " + names.joined(separator: ", "))
    case .vArr(let kept):
        let inner = kept.items.filter { rtIsFn($0) }
        if inner.isEmpty || depth <= 0 { return "a closure of the runtime's" }
        return "a closure of the runtime's for " + inner.map { RtDescribe($0, depth - 1) }.joined(separator: " and ")
    default:
        return "a closure"
    }
}

// MARK: - what the platform holds for the program, and what nothing caught

/** A closure value the program made: an object with its `fn` (a `.vFn` alone is a runtime's own slot). The emitted
  * code makes every lambda one of these, so a hook is checked with this and never with `case .vFn`. */
func rtIsFn(_ v: V) -> Bool {
    if case .vObj = v, case .vFn = v[Name.n_fn] { return true }
    return false
}

/** What the platform side holds for the program between its calls into it: a closure a timer, an observer or a view
  * keeps to call later. The cycle collector sees only what the program's own objects reach, so each is a root
  * (`RtHeld.roots`) until it is let go, or its fields would be cleared under it and the call later find nothing. */
enum RtHeld {
    @exclusivity(unchecked) static var values: [Int: V] = [:]
    @exclusivity(unchecked) static var next = 0
    /** More roots, asked for at each collection: a view's handlers, kept with the view and gone with it. */
    @exclusivity(unchecked) static var providers: [() -> [V]] = []

    /** `v` held until `release(the answer)`. */
    static func hold(_ v: V) -> Int {
        next += 1
        values[next] = v
        return next
    }
    static func release(_ id: Int) { values.removeValue(forKey: id) }

    /** Every root of the collection: the program's globals, then what is held here. */
    static func roots(_ more: [V]) -> [V] {
        var all: [V] = [ga, rtUnit, RtErrors.hook] + more
        all.append(contentsOf: values.values)
        for p in providers { all.append(contentsOf: p()) }
        return all
    }
}

/** What nothing caught: told to the app's hook (Platform.onError), counted, and written to the console. */
enum RtErrors {
    /** `(message, stack)`, a closure of the program's (uiOnError), or null. */
    @exclusivity(unchecked) static var hook: V = .vNull
    @exclusivity(unchecked) static var seen = 0
    @exclusivity(unchecked) static var reporting = false
}

/** `error`, thrown out of `place` (a key, a frame, a timer, a task) with nothing to catch it: written to the console
  * as `[error] in <place>: <class>: <message>` and handed to the app's hook as the message and a stack, which here is
  * where it was thrown out of and the app's functions it was thrown under (RtTraces). A throw from the hook itself is
  * written and not told again. The app goes on, as a Roku channel does. */
func RtReportError(_ place: String, _ error: Error) {
    let v = rtErrorValue(error)
    var message = ""
    if case .vObj = v {
        let cls = rtS(_clsName(v))
        let said = rtS(_getMessage(v))
        message = said.isEmpty || said == cls ? cls : cls + ": " + said
    } else {
        message = rtS(v)
    }
    let from = RtTraces.lines(v)
    RtReportProblem(place, message, "thrown in " + place + ", and nothing caught it" + (from.isEmpty ? "" : "\n" + from))
}

/** A problem with its message and stack as they are: written and told, as RtReportError does. */
func RtReportProblem(_ place: String, _ message: String, _ stack: String) {
    if Baton.away {
        _ = try? Baton.onMain { RtReportProblem(place, message, stack); return .vNull }
        return
    }
    RtErrors.seen += 1
    print("[error] in " + place + ": " + message)
    if !rtIsFn(RtErrors.hook) || RtErrors.reporting { return }
    RtErrors.reporting = true
    do { _ = try RtCall(RtErrors.hook, .vStr(message), .vStr(stack)) }
    catch { print("[error] the error hook failed too: " + rtS(_getMessage(rtErrorValue(error)))) }
    RtErrors.reporting = false
}

/** Call `f`, a closure of the program's, from the platform (`place`: a key, a frame, a timer…): what it throws is
  * reported (RtReportError) and null answered, never swallowed. */
@discardableResult
func RtGuard(_ place: String, _ f: V, _ args: [V]) -> V {
    Baton.came(from: place)
    do { return try RtInvoke(f, rtArr(args)) }
    catch {
        RtReportError(place, error)
        return .vNull
    }
}
func rtDouble(_ v: V) -> Double {
    switch v {
    case .vInt(let i): return Double(i)
    case .vDbl(let d): return d
    case .vStr(let s): return Double(s) ?? 0
    default: return 0
    }
}

// MARK: - fabric.Json (the network module): JSON values are V — an object, an array, a string, a number, a bool, null

/// Text read as JSON; none, or text that is not JSON, throws as fabric's parser does (and the Roku runtime's).
func _jsonParse(_ text: V) throws -> V {
    guard case .vStr(let s) = text else { return try RtThrow(rtException("RuntimeException", "no JSON to parse")) }
    let body = s.trimmingCharacters(in: .whitespacesAndNewlines)
    if body.isEmpty { return try RtThrow(rtException("RuntimeException", "no JSON to parse")) }
    guard let any = Baton.apart({ try? JSONSerialization.jsonObject(with: Data(body.utf8), options: [.fragmentsAllowed]) }) else {
        return try RtThrow(rtException("RuntimeException", "not JSON: " + String(body.prefix(80))))
    }
    return rtFromJsonAny(any)
}
func rtFromJsonAny(_ any: Any) -> V {
    rtSafe()
    switch any {
    case let d as [String: Any]:
        var fields: [String: V] = [:]
        for (k, v) in d { fields[k] = rtFromJsonAny(v) }
        return rtBag(fields)
    case let a as [Any]: return rtArr(a.map(rtFromJsonAny))
    case let s as String: return .vStr(s)
    case let n as NSNumber:
        if CFGetTypeID(n) == CFBooleanGetTypeID() { return .vBool(n.boolValue) }
        let d = n.doubleValue
        if d == d.rounded() && abs(d) < 9.0e15 { return .vInt(Int(d)) }
        return .vDbl(d)
    default: return .vNull
    }
}
func rtToJsonAny(_ v: V) -> Any {
    rtSafe()
    switch v {
    case .vNull: return NSNull()
    case .vBool(let b): return b
    case .vInt(let i): return i
    case .vDbl(let d): return d
    case .vStr(let s): return s
    case .vObj(let o):
        var d: [String: Any] = [:]
        for (k, x) in o.fields { d[k] = rtToJsonAny(x) }
        return d
    case .vArr(let a): return a.items.map(rtToJsonAny)
    case .vRef:
        if case .vRef = _decJson(v) { return rtS(v) }
        return rtToJsonAny(_decJson(v))
    default: return rtS(v)
    }
}
func _jsonFormat(_ j: V) -> V {
    guard let data = try? JSONSerialization.data(withJSONObject: rtToJsonAny(j), options: [.fragmentsAllowed]),
          let s = String(data: data, encoding: .utf8) else { return .vStr("null") }
    return .vStr(s)
}
func _jsonGet(_ j: V, _ key: V) -> V {
    switch j {
    case .vObj: return j[rtS(key)]
    case .vArr: return j[key]
    default: return .vNull
    }
}
func _jsonOpt(_ j: V, _ key: V) -> V { _jsonGet(j, key) }
func _jsonObj(_ pairs: V) -> V {
    var fields: [String: V] = [:]
    for p in rtItems(pairs) { fields[rtS(p[Name.n__1])] = p[Name.n__2] }
    return rtBag(fields)
}
func _json_asString(_ j: V) -> V { _str(j) }
func _json_asLong(_ j: V) -> V { if case .vStr(let s) = j { return .vInt(Int(s) ?? 0) }; return j }
func _json_asInt(_ j: V) -> V { _json_asLong(j) }
func _json_asDouble(_ j: V) -> V { if case .vStr(let s) = j { return .vDbl(Double(s) ?? 0) }; return j }
func _json_asFloat(_ j: V) -> V { _json_asDouble(j) }
func _json_asBoolean(_ j: V) -> V { j }
func _json_asVector(_ j: V) -> V { j }
func _json_asArr(_ j: V) -> V { j }
func _json_asObj(_ j: V) -> V { j }
func _json_asMap(_ j: V) -> V { j }
func _json_isNull(_ j: V) -> V { if case .vNull = j { return .vBool(true) }; return .vBool(false) }
func _json_isObj(_ j: V) -> V { if case .vObj = j { return .vBool(true) }; return .vBool(false) }
func _json_isArr(_ j: V) -> V { if case .vArr = j { return .vBool(true) }; return .vBool(false) }
func _json_isStr(_ j: V) -> V { if case .vStr = j { return .vBool(true) }; return .vBool(false) }
/// Json.merge as fabric's own settings have it: an object's fields joined, all the way down, and anything else the one
/// merged in. Both stay as they were.
func _json_merge(_ j: V, _ other: V) -> V {
    guard case .vObj(let a) = j, case .vObj(let b) = other else { return other }
    return rtBag(a.fields.merging(b.fields) { _json_merge($0, $1) })
}
/// What one of fabric's filters leaves of a value, gone through from the leaves up; nil where it takes it away.
private func rtJsonKept(_ j: V, _ filter: String) -> V? {
    var whole = j
    switch j {
    case .vObj(let o):
        var fields: [String: V] = [:]
        for (k, x) in o.fields { if let kept = rtJsonKept(x, filter) { fields[k] = kept } }
        if filter == "RemoveEmptyFilter" && fields.isEmpty { return nil }
        whole = rtBag(fields)
    case .vArr:
        var items: [V] = []
        for x in rtItems(j) { if let kept = rtJsonKept(x, filter) { items.append(kept) } }
        if filter == "RemoveEmptyFilter" && items.isEmpty { return nil }
        whole = rtArr(items)
    case .vNull: if filter == "RemoveNullsFilter" { return nil }
    case .vStr: if filter == "RemoveEmptyStringFilter" && rtS(_trim(j)).isEmpty { return nil }
    default: break
    }
    return whole
}
private func rtJsonFiltered(_ j: V, _ filters: V) -> V? {
    var left = j
    for f in rtItems(filters) {
        guard let kept = rtJsonKept(left, rtS(f)) else { return nil }
        left = kept
    }
    return left
}
func _json_filter(_ j: V, _ filters: V) -> V { rtJsonFiltered(j, filters) ?? .vNull }
func _json_filterOne(_ j: V, _ filters: V) throws -> V {
    if let left = rtJsonFiltered(j, filters) { return left }
    let names = rtItems(filters).map { rtS($0) }.joined(separator: ", ")
    return try RtThrow(rtException("RuntimeException", "No results returned for filter: " + names))
}
/// Json.value: an object's fields as a Scala Map; anything else is its own value.
func _json_value(_ j: V) -> V {
    guard case .vObj(let o) = j else { return j }
    return o.fields.keys.sorted().reduce(_mapEmpty()) { _mapPut($0, .vStr($1), o.fields[$1] ?? .vNull) }
}
func _json_toString(_ j: V) -> V { _jsonFormat(j) }
/// fabric.rw: codecs, writing and reading the JSON fabric does. A number, a String, a Boolean or a Json value is
/// itself (`_rw`); a case class an object of its fields by name, each by its own codec, a missing one taking its
/// default (`_rwGen`); an enum, or case objects, a name (`_rwNamed`); a sealed trait's case its own JSON with the
/// case's name as its `type` (`_rwPoly`); RW.string, RW.from and the like the app's own functions (`_rwVia`);
/// RW.static an empty object. Option, List, Set and Map wrap their elements' codecs, and a Map of other keys than
/// Strings is an array of key and value pairs (`_rwMapKV`). `_rwNone` is a codec the compiler could not make (a gap
/// of the emit): it throws rather than pass a value through as JSON. As the Roku's (RokuEmitter's codecShimsBrs).
func _rw(_ name: V) -> V { rtObj([Name.n__cls: .vStr("RW"), Name.n_name: name]) }
func _rwGen(_ cls: V, _ keys: V, _ slots: V, _ rws: V, _ ctor: V, _ defs: V = .vNull, _ has: V = .vNull) -> V {
    rtObj([Name.n__cls: .vStr("RW"), Name.n_kind: .vStr("case"), Name.n_cls: cls, Name.n_keys: keys, Name.n_slots: slots, Name.n_rws: rws, Name.n_ctor: ctor,
           Name.n_defs: defs, Name.n_has: has])
}
func _rwOpt(_ inner: V) -> V { rtObj([Name.n__cls: .vStr("RW"), Name.n_kind: .vStr("opt"), Name.n_inner: inner]) }
func _rwList(_ inner: V) -> V { rtObj([Name.n__cls: .vStr("RW"), Name.n_kind: .vStr("list"), Name.n_inner: inner]) }
/// A tuple's, by each of its values': a list of them.
func _rwTuple(_ rws: V) -> V { rtObj([Name.n__cls: .vStr("RW"), Name.n_kind: .vStr("tuple"), Name.n_rws: rws]) }
func _rwSet(_ inner: V) -> V { rtObj([Name.n__cls: .vStr("RW"), Name.n_kind: .vStr("set"), Name.n_inner: inner]) }
func _rwMap(_ inner: V) -> V { rtObj([Name.n__cls: .vStr("RW"), Name.n_kind: .vStr("map"), Name.n_inner: inner]) }
func _rwMapKV(_ key: V, _ inner: V) -> V { rtObj([Name.n__cls: .vStr("RW"), Name.n_kind: .vStr("mapkv"), Name.n_key: key, Name.n_inner: inner]) }
/// Values by their names: an enum's (`Priority.High`, read too by its case alone, any case), or RW.enumeration's
/// (`names` an array, or its `asString` to name each value by), read in any case unless `caseSensitive`.
func _rwNamed(_ values: V, _ names: V, _ mode: V, _ caseSensitive: V) throws -> V {
    var named = names
    if case .vArr = names {} else { named = rtArr(try rtItems(values).map { try RtCall(names, $0) }) }
    return rtObj([Name.n__cls: .vStr("RW"), Name.n_kind: .vStr("named"), Name.n_values: values, Name.n_names: named, Name.n_mode: mode,
                  Name.n_cs: caseSensitive])
}
func _rwVia(_ w: V, _ r: V) -> V { rtObj([Name.n__cls: .vStr("RW"), Name.n_kind: .vStr("via"), Name.n_w: w, Name.n_r: r]) }
func _rwStatic(_ value: V) -> V { rtObj([Name.n__cls: .vStr("RW"), Name.n_kind: .vStr("static"), Name.n_value: value]) }
/// A sealed trait's cases, or RW.poly's: each by its wire name, the leaf an older wire form names it by ("" for
/// none), what tells its values (its class's `_cls`, or the singleton itself), its codec, and whether that codec is
/// polymorphic itself and reads the whole object; `wrap` puts a case written as other than an object under `value`
/// (RW.gen's), where RW.poly's writes the `type` alone.
func _rwPoly(_ field: V, _ wires: V, _ leaves: V, _ tags: V, _ rws: V, _ nested: V, _ wrap: V) -> V {
    rtObj([Name.n__cls: .vStr("RW"), Name.n_kind: .vStr("poly"), Name.n_field: field, Name.n_wires: wires, Name.n_leaves: leaves, Name.n_tags: tags,
           Name.n_rws: rws, Name.n_nested: nested, Name.n_wrap: wrap])
}
func _rwNone(_ what: V) -> V { rtObj([Name.n__cls: .vStr("RW"), Name.n_kind: .vStr("none"), Name.n_what: what]) }
func rwThrow(_ message: String) throws -> V { try RtThrow(rtException("RuntimeException", message)) }
/// JSON → value
func _rwRead(_ rw: V, _ j: V) throws -> V {
    guard case .vObj = rw, case .vStr(let kind) = rw[Name.n_kind] else { return try rwPlainRead(rw, j) }
    if case .vNull = j { return j }
    switch kind {
    case "opt": return try _rwRead(rw[Name.n_inner], j)
    case "tuple":
        let rws = rtItems(rw[Name.n_rws]), all = rtItems(j)
        if rws.count != all.count { _ = try RtThrow(rtException("RuntimeException", "Invalid shape for tuple\(rws.count): \(rtS(j))")) }
        return rtTuple(try zip(rws, all).map { try _rwRead($0, $1) })
    case "list": return rtArr(try rtItems(j).map { try _rwRead(rw[Name.n_inner], $0) })
    case "set": return _distinct(rtArr(try rtItems(j).map { try _rwRead(rw[Name.n_inner], $0) }))
    case "map":
        var m = _mapEmpty()
        if case .vObj(let o) = j { for (k, x) in o.fields { m = _mapPut(m, .vStr(k), try _rwRead(rw[Name.n_inner], x)) } }
        return m
    case "mapkv":
        var m = _mapEmpty()
        for e in rtItems(j) { m = _mapPut(m, try _rwRead(rw[Name.n_key], e[Name.n_key]), try _rwRead(rw[Name.n_inner], e[Name.n_value])) }
        return m
    case "named": return try rwNamedRead(rw, j)
    case "poly": return try rwPolyRead(rw, j)
    case "via": return try RtCall(rw[Name.n_r], j)
    case "static": return rw[Name.n_value]
    case "none": return try rwThrow("no codec for " + rtS(rw[Name.n_what]) + " on this device")
    default:
        let keys = rtItems(rw[Name.n_keys]), slots = rtItems(rw[Name.n_slots]), rws = rtItems(rw[Name.n_rws])
        let defs = rtItems(rw[Name.n_defs]), has = rtItems(rw[Name.n_has])
        var args: [V] = []
        for i in keys.indices {
            let key = rtS(keys[i])
            // a field the JSON leaves out, or sends as null, takes the case class's default, where it has one
            var missing = true
            if case .vObj(let o) = j, let x = o.find(key) { if case .vNull = x {} else { missing = false } }
            if missing && i < has.count && has[i].rtTrue { args.append(defs[i]) }
            else { args.append(try _rwRead(rws[i], j[key])) }
        }
        if case .vFn(let f) = rw[Name.n_ctor] { return try f.call(args) }
        let o = rtObj([Name.n__cls: rw[Name.n_cls], Name.n__fields: rw[Name.n_slots]])
        for i in slots.indices { o[rtS(slots[i])] = args[i] }
        return o
    }
}
func rwSame(_ a: String, _ b: String, _ caseSensitive: Bool) -> Bool {
    caseSensitive ? a == b : a.lowercased() == b.lowercased()
}
func rwLeaf(_ s: String) -> String { s.split(separator: ".").last.map(String.init) ?? s }
func rwNamedRead(_ rw: V, _ j: V) throws -> V {
    guard case .vStr(let name) = j else { return try rwThrow("expected a string for an enumeration, got " + rtS(_jsonFormat(j))) }
    let names = rtItems(rw[Name.n_names]).map(rtS), values = rtItems(rw[Name.n_values])
    let isEnum = rtS(rw[Name.n_mode]) == "enum", cs = rw[Name.n_cs].rtTrue
    // the name as written (an enum's exactly), then the last part of it alone (an enum's in any case)
    if let i = names.firstIndex(where: { rwSame($0, name, isEnum || cs) }) { return values[i] }
    let leaves = names.indices.filter { rwSame(rwLeaf(names[$0]), name, !isEnum && cs) }
    if leaves.count > 1 { return try rwThrow("ambiguous enumeration value '\(name)'") }
    guard let i = leaves.first else { return try rwThrow("unknown enumeration value '\(name)'") }
    return values[i]
}
func rwPolyRead(_ rw: V, _ j: V) throws -> V {
    guard case .vObj(let o) = j else { return try rwThrow("expected a JSON object for a polymorphic type, got " + rtS(_jsonFormat(j))) }
    let field = rtS(rw[Name.n_field])
    guard case .vStr(let t) = j[field] else {
        return try rwThrow("missing or invalid '\(field)' field in JSON for a polymorphic type")
    }
    let wires = rtItems(rw[Name.n_wires]).map(rtS), leaves = rtItems(rw[Name.n_leaves]).map(rtS)
    var found = wires.firstIndex(of: t)
    if found == nil {
        // an older wire form: the case's name alone, in any case, where it names one case
        let matches = leaves.indices.filter { leaves[$0] != "" && leaves[$0] == t.lowercased() }
        if matches.count > 1 { return try rwThrow("ambiguous legacy discriminator '\(t)'") }
        found = matches.first
    }
    guard let i = found else { return try rwThrow("unknown type discriminator: \(t)") }
    let codec = rtItems(rw[Name.n_rws])[i]
    if rtItems(rw[Name.n_nested])[i].rtTrue { return try _rwRead(codec, j) }
    var fields = o.fields
    fields[field] = nil
    return try _rwRead(codec, rtBag(fields))
}
/// value → JSON
func _rwWrite(_ rw: V, _ v: V) throws -> V {
    guard case .vObj = rw, case .vStr(let kind) = rw[Name.n_kind] else { return _decJson(v) }
    if case .vNull = v { return v }
    switch kind {
    case "opt": return try _rwWrite(rw[Name.n_inner], _someValue(v))
    case "list", "set": return rtArr(try rtItems(v).map { try _rwWrite(rw[Name.n_inner], $0) })
    case "tuple": return rtArr(try rtItems(rw[Name.n_rws]).enumerated().map { try _rwWrite($1, v["_\($0 + 1)"]) })
    case "map":
        var fields: [String: V] = [:]
        for t in rtItems(_mapToList(v)) { fields[rtS(t[Name.n__1])] = try _rwWrite(rw[Name.n_inner], t[Name.n__2]) }
        return rtBag(fields)
    case "mapkv":
        return rtArr(try rtItems(_mapToList(v)).map {
            rtObj([Name.n_key: try _rwWrite(rw[Name.n_key], $0[Name.n__1]), Name.n_value: try _rwWrite(rw[Name.n_inner], $0[Name.n__2])])
        })
    case "named":
        let values = rtItems(rw[Name.n_values])
        if let i = values.firstIndex(where: { rtEq($0, v) }) { return rtItems(rw[Name.n_names])[i] }
        return try rwThrow("no name for " + rtS(v))
    case "poly": return try rwPolyWrite(rw, v)
    case "via": return try RtCall(rw[Name.n_w], v)
    case "static": return rtBag([:])
    case "none": return try rwThrow("no codec for " + rtS(rw[Name.n_what]) + " on this device")
    default:
        let keys = rtItems(rw[Name.n_keys]), slots = rtItems(rw[Name.n_slots]), rws = rtItems(rw[Name.n_rws])
        var fields: [String: V] = [:]
        for i in keys.indices { fields[rtS(keys[i])] = try _rwWrite(rws[i], v[rtS(slots[i])]) }
        return rtBag(fields)
    }
}
func rwPolyWrite(_ rw: V, _ v: V) throws -> V {
    let tags = rtItems(rw[Name.n_tags])
    let found = tags.firstIndex(where: { tag in
        switch tag {
        case .vStr(let cls): return rtS(v[Name.n__cls]) == cls
        case .vNull: return false
        default: return rtEq(v, tag)
        }
    })
    guard let i = found else { return try rwThrow("unknown subtype: " + rtS(v)) }
    let field = rtS(rw[Name.n_field]), wire = rtItems(rw[Name.n_wires])[i]
    let j = try _rwWrite(rtItems(rw[Name.n_rws])[i], v)
    if case .vObj = j {
        j[field] = wire
        return j
    }
    var fields: [String: V] = [field: wire]
    if rw[Name.n_wrap].rtTrue { fields["value"] = j }
    return rtBag(fields)
}
/// A Scala 3 enum's simple case: one singleton per (enum, case), named by `toString`, ordered by `ordinal`.
func RtEnum(_ cls: V, _ name: V, _ ordinal: V) -> V {
    let key = "__enum_" + rtS(cls) + "_" + rtS(name)
    if case .vObj = ga[key] { return ga[key] }
    let e = rtObj([Name.n__cls: cls, Name.n__enum: name, Name.n_ordinal: ordinal, Name.n_toString: rtFn { (s: V) in s[Name.n__enum] }])
    ga[key] = e
    return e
}
/// A case of an enum with members (`<Enum>__cases()`): an RtEnum given the enum's slots (its own toString among them,
/// where it has one), put with the cases made before it; its `__init` runs on it next.
func RtEnumOf(_ cs: V, _ vt: V, _ cls: V, _ name: V, _ ordinal: V) -> V {
    guard case .vObj(let t) = vt, let c = t.cls else { return RtEnum(cls, name, ordinal) }
    let e = rtNewOf(c)
    e[Name.n__enum] = name
    e[Name.n_ordinal] = ordinal
    if !t.has(Names.id("toString")) { e[Name.n_toString] = rtFn { (s: V) in s[Name.n__enum] } }
    if case .vArr(let a) = cs { a.items.append(e) }
    return e
}
/// An enum with members' `values`: its cases, in an array of their own.
func _enumValues(_ cs: V) -> V { rtArr(rtItems(cs)) }
/// An Ordered value of the program's compared with another by its `compare` (`a < b` is `_ordCompare(a, b) < 0`).
func _ordCompare(_ a: V, _ b: V) throws -> V { try a[Name.n_compare](a, b) }
/// The greatest (`max`) or least of Ordered values, the first of equals, as Scala's `max` and `min` are.
func _extremeOrdered(_ xs: V, _ greatest: Bool) throws -> V {
    let items = rtItems(xs)
    guard var best = items.first else { return try RtThrow(rtException("UnsupportedOperationException", "empty.max")) }
    for e in items {
        let c = rtCompare(try _ordCompare(e, best), .vInt(0))
        if (greatest && c > 0) || (!greatest && c < 0) { best = e }
    }
    return best
}
/// An enum's `valueOf(name)` over its `values`, throwing as the JVM does for no such case.
func _enumValueOf(_ values: V, _ name: V) throws -> V {
    if let e = rtItems(values).first(where: { rtS($0[Name.n__enum]) == rtS(name) }) { return e }
    return try RtThrow(IllegalArgumentException_new(.vStr("enum case not found: " + rtS(name))))
}
/// An enum's `fromOrdinal(i)` over its `values`, throwing as the JVM does for no such case.
func _enumFromOrdinal(_ values: V, _ i: V) throws -> V {
    let items = rtItems(values)
    guard case .vInt(let n) = rtToInt(i), n >= 0, n < items.count else {
        return try RtThrow(rtException("NoSuchElementException", rtS(i)))
    }
    return items[n]
}

// MARK: - java.lang.Object: `new Object` is a lock, so any distinct value does

func Object_new() -> V { rtObj([Name.n__cls: .vStr("Object")]) }

// MARK: - java.util.concurrent.ConcurrentHashMap, AtomicLong / AtomicInteger, UUID, System, scribe

func ConcurrentHashMap_new() -> V { rtObj([Name.n__cls: .vStr("ConcurrentHashMap"), Name.n_m: rtBag([:])]) }
func ConcurrentHashMap_put(_ s: V, _ k: V, _ v: V) -> V { let m = s[Name.n_m]; let old = m[rtS(k)]; m[rtS(k)] = v; return old }
func ConcurrentHashMap_get(_ s: V, _ k: V) -> V { s[Name.n_m][rtS(k)] }
func ConcurrentHashMap_remove(_ s: V, _ k: V) -> V {
    let m = s[Name.n_m]; let old = m[rtS(k)]
    if case .vObj(let o) = m { o.remove(rtS(k)) }
    return old
}
func ConcurrentHashMap_getOrDefault(_ s: V, _ k: V, _ d: V) -> V { rtHas(s[Name.n_m], rtS(k)) ? s[Name.n_m][rtS(k)] : d }
func ConcurrentHashMap_containsKey(_ s: V, _ k: V) -> V { .vBool(rtHas(s[Name.n_m], rtS(k))) }
func ConcurrentHashMap_computeIfAbsent(_ s: V, _ k: V, _ f: V) throws -> V {
    let m = s[Name.n_m]
    let entered = rtEnter(m)
    defer { rtLeave(entered) }
    if rtHas(m, rtS(k)) { return m[rtS(k)] }
    let v = try RtCall(f, k)
    m[rtS(k)] = v
    return v
}
func ConcurrentHashMap_values(_ s: V) -> V { if case .vObj(let o) = s[Name.n_m] { return rtArr(Array(o.fields.values)) }; return rtArr([]) }
func ConcurrentHashMap_size(_ s: V) -> V { if case .vObj(let o) = s[Name.n_m] { return .vInt(o.fields.count) }; return .vInt(0) }
func ConcurrentHashMap_isEmpty(_ s: V) -> V { if case .vObj(let o) = s[Name.n_m] { return .vBool(o.fields.isEmpty) }; return .vBool(true) }
func ConcurrentHashMap_clear(_ s: V) -> V { if case .vObj(let o) = s[Name.n_m] { o.clear() }; return .vNull }
func ConcurrentHashMap_forEach(_ s: V, _ f: V) throws -> V {
    if case .vObj(let o) = s[Name.n_m] { for (k, v) in o.fields { _ = try RtCall(f, .vStr(k), v) } }
    return .vNull
}
func ConcurrentLinkedQueue_new() -> V { rtObj([Name.n__cls: .vStr("ConcurrentLinkedQueue"), Name.n_items: rtArr([])]) }
func ConcurrentLinkedQueue_add(_ s: V, _ x: V) -> V { if case .vArr(let a) = s[Name.n_items] { a.items.append(x) }; return .vBool(true) }
func ConcurrentLinkedQueue_offer(_ s: V, _ x: V) -> V { ConcurrentLinkedQueue_add(s, x) }
func ConcurrentLinkedQueue_poll(_ s: V) -> V {
    if case .vArr(let a) = s[Name.n_items], !a.items.isEmpty { return a.items.removeFirst() }
    return .vNull
}
func ConcurrentLinkedQueue_peek(_ s: V) -> V { rtItems(s[Name.n_items]).first ?? .vNull }
func ConcurrentLinkedQueue_isEmpty(_ s: V) -> V { .vBool(rtItems(s[Name.n_items]).isEmpty) }
func ConcurrentLinkedQueue_size(_ s: V) -> V { .vInt(rtItems(s[Name.n_items]).count) }
func ConcurrentLinkedQueue_clear(_ s: V) -> V { if case .vArr(let a) = s[Name.n_items] { a.items.removeAll() }; return .vNull }
func AtomicLong_new(_ v: V = .vInt(0)) -> V { rtObj([Name.n__cls: .vStr("AtomicLong"), Name.n_value: v]) }
func AtomicInteger_new(_ v: V = .vInt(0)) -> V { rtObj([Name.n__cls: .vStr("AtomicInteger"), Name.n_value: v]) }
func AtomicLong_get(_ s: V) -> V { s[Name.n_value] }
func AtomicLong_set(_ s: V, _ v: V) -> V { s[Name.n_value] = v; return .vNull }
func AtomicLong_incrementAndGet(_ s: V) -> V { s[Name.n_value] = s[Name.n_value] + .vInt(1); return s[Name.n_value] }
func AtomicLong_decrementAndGet(_ s: V) -> V { s[Name.n_value] = s[Name.n_value] - .vInt(1); return s[Name.n_value] }
func AtomicLong_getAndIncrement(_ s: V) -> V { let old = s[Name.n_value]; s[Name.n_value] = old + .vInt(1); return old }
func AtomicLong_addAndGet(_ s: V, _ d: V) -> V { s[Name.n_value] = s[Name.n_value] + d; return s[Name.n_value] }
func AtomicLong_compareAndSet(_ s: V, _ expect: V, _ update: V) -> V {
    if rtPrimEq(s[Name.n_value], expect) { s[Name.n_value] = update; return .vBool(true) }
    return .vBool(false)
}
func _uuid() -> V { .vStr(UUID().uuidString.lowercased()) }
func _nowMillis() -> V { .vInt(Int(Date().timeIntervalSince1970 * 1000)) }
func Scribe_log(_ level: V, _ msgs: V) throws -> V {
    var s = ""
    for m in rtItems(msgs) { s += rtS(try RtForce(m)) }
    print("[" + rtS(level) + "] " + s)
    return .vNull
}
func _getMessage(_ e: V) -> V {
    if case .vObj = e, rtHas(e, Name.n_message) { return e[Name.n_message] }
    return _str(e)
}
func _clsName(_ x: V) -> V {
    if case .vObj = x, rtHas(x, Name.n__name) { return _str(x[Name.n__name]) }
    if case .vObj = x, rtHas(x, Name.n__cls) { return _str(x[Name.n__cls]) }
    return .vStr(rtKindName(x))
}
// x.getClass, for comparing: its class's name (not a case object's own, which _clsName gives), else its kind
func _clsOf(_ x: V) -> V {
    if case .vObj = x, rtHas(x, Name.n__cls) { return _str(x[Name.n__cls]) }
    return .vStr(rtKindName(x))
}
// (regular expressions are TextRuntime.swift's)

// MARK: - java.util.concurrent.atomic.AtomicBoolean, java.lang.ThreadLocal (a value for
// the main thread and one for the worker, WorkRuntime.swift)

func AtomicBoolean_new(_ v: V = .vBool(false)) -> V { rtObj([Name.n__cls: .vStr("AtomicBoolean"), Name.n_value: v]) }
func AtomicBoolean_get(_ s: V) -> V { s[Name.n_value] }
func AtomicBoolean_set(_ s: V, _ v: V) -> V { s[Name.n_value] = v; return .vNull }
func AtomicBoolean_compareAndSet(_ s: V, _ expect: V, _ update: V) -> V {
    if rtPrimEq(s[Name.n_value], expect) { s[Name.n_value] = update; return .vBool(true) }
    return .vBool(false)
}

@discardableResult
func ThreadLocal__install(_ s: V) -> V { s[Name.n_initialValue] = rtFn(ThreadLocal_initialValue); return .vNull }
@discardableResult
func ThreadLocal_init(_ s: V) -> V { s[Name.n___tlSet] = .vBool(false); s[Name.n___tlValue] = .vNull; return .vNull }
func ThreadLocal_new() -> V {
    let s = rtNew("ThreadLocal")
    ThreadLocal__install(s)
    ThreadLocal_init(s)
    return s
}
func ThreadLocal_initialValue(_ s: V) -> V { .vNull }
func ThreadLocal_get(_ s: V) throws -> V {
    let (set, value) = Baton.away ? (Name.n___wkSet, Name.n___wkValue) : (Name.n___tlSet, Name.n___tlValue)
    if !s[set].rtTrue {
        s[value] = try s[Name.n_initialValue](s)
        s[set] = .vBool(true)
    }
    return s[value]
}
func ThreadLocal_set(_ s: V, _ v: V) -> V {
    if Baton.away { s[Name.n___wkValue] = v; s[Name.n___wkSet] = .vBool(true) }
    else { s[Name.n___tlValue] = v; s[Name.n___tlSet] = .vBool(true) }
    return .vNull
}
func ThreadLocal_remove(_ s: V) -> V {
    if Baton.away { s[Name.n___wkSet] = .vBool(false); s[Name.n___wkValue] = .vNull }
    else { s[Name.n___tlSet] = .vBool(false); s[Name.n___tlValue] = .vNull }
    return .vNull
}

// MARK: - scala.concurrent Promise / Future (callback-completed, one thread)

func Promise_new() -> V {
    rtObj([Name.n__cls: .vStr("Promise"), Name.n_done: .vBool(false), Name.n_value: .vNull, Name.n_callbacks: rtArr([])])
}
func _promiseSuccess(_ p: V, _ v: V) throws -> V {
    if p[Name.n_done].rtTrue { try RtThrow(rtException("IllegalStateException", "Promise already completed.")) }
    p[Name.n_done] = .vBool(true)
    p[Name.n_value] = v
    let callbacks = rtItems(p[Name.n_callbacks])
    p[Name.n_callbacks] = rtArr([])
    for cb in callbacks { _ = try RtCall(cb, v) }
    try rtTellWatchers(p)
    return p
}
func _futureOnSuccess(_ f: V, _ cb: V) throws -> V {
    if f[Name.n_done].rtTrue { if !rtHas(f, Name.n_error) { _ = try RtCall(cb, f[Name.n_value]) } }
    else { f[Name.n_callbacks] = _append(f[Name.n_callbacks], cb) }
    return .vNull
}
func _futureMap(_ f: V, _ fn: V) throws -> V {
    // (one that failed, or whose function throws, is a failure: CollectionsRuntime.swift)
    try rtFutureThen(f, [fn], { rtIsRight($0) ? Success(try RtCall(fn, $0[Name.n_value])) : $0 }, plain: true)
}

// MARK: - case classes

/** `c.copy(field = x)`: a shallow copy with the given fields replaced. */
func _caseCopy(_ src: V, _ overrides: V) -> V {
    guard case .vObj(let s) = src, case .vObj(let o) = overrides else { return src }
    let c = s.copy()
    for (k, v) in o.fields { c.put(k, v) }
    return .vObj(c)
}

// MARK: - cycle collection

/** Mark everything reachable from `roots`; clear the fields of every other instance, breaking its cycles so
  * reference counting frees it. Returns how many instances were cleared. Call only where no emitted code is
  * on the stack. */
@discardableResult
func rtCollectCycles(_ roots: [V]) -> Int {
    Rt.epoch &+= 1
    if Rt.epoch == 0 { Rt.epoch = 1 }
    let epoch = Rt.epoch
    var stack: [V] = roots
    stack.reserveCapacity(1024)
    while let v = stack.popLast() {
        switch v {
        case .vObj(let o):
            if o.mark != epoch {
                o.mark = epoch
                // (what its class holds is functions and names: nothing of the program's data)
                for i in 0..<o.count {
                    switch o.slots[i] {
                    case .vObj, .vArr: stack.append(o.slots[i])
                    default: break
                    }
                }
                if let bag = o.bag { stack.append(contentsOf: bag.values) }
            }
        case .vArr(let a):
            if a.mark != epoch {
                a.mark = epoch
                a.each { f in
                    switch f {
                    case .vObj, .vArr: stack.append(f)
                    default: break
                    }
                }
            }
        default:
            break
        }
    }
    // The sweep holds the garbage strongly while their fields are cleared: an object that frees during the
    // clearing unlinks itself from the list, so the list is not walked at the same time.
    let garbage = Obj.unmarked(epoch)
    for g in garbage { g.clear() }
    Rt.allocated = 0
    return garbage.count
}

// MARK: - the rest of the Roku runtime's library (roku's ScalaRuntime.brs), one for one

/// Scala's arithmetic where it can fail: a whole number's quotient and remainder by zero throw ArithmeticException, as
/// the JVM's do (Swift would trap); a fraction's division is IEEE's (x / 0.0 is an infinity, 0.0 / 0.0 NaN).
func _div(_ a: V, _ b: V) -> V { .vDbl((rtD(a) ?? 0) / (rtD(b) ?? 0)) }
func _quot(_ a: V, _ b: V) throws -> V {
    if case .vInt(let x) = a, case .vInt(let y) = b {
        if y == 0 { _ = try RtThrow(rtException("ArithmeticException", "/ by zero")) }
        return .vInt(x == Int.min && y == -1 ? x : x / y)
    }
    return rtToInt(_div(a, b))
}
func _rem(_ a: V, _ b: V) throws -> V {
    if case .vInt(let x) = a, case .vInt(let y) = b {
        if y == 0 { _ = try RtThrow(rtException("ArithmeticException", "/ by zero")) }
        return .vInt(y == -1 ? 0 : x % y)
    }
    return a % b
}
/// A String's character at an index (a Char is a one-character String). Strings count in UTF-16 units, as the JVM's
/// do, but a Swift String cannot hold half a surrogate pair: at the first half the whole pair is given, and at the
/// second nothing, so a walk that copies a string a character at a time still copies its emoji whole.
func rtCharAt(_ s: V, _ i: V) throws -> V {
    let str = rtS(s), u = str.utf16
    guard case .vInt(let n) = i, n >= 0, n < u.count else {
        return try RtThrow(rtException("StringIndexOutOfBoundsException", "index \(rtS(i)), length \(u.count)"))
    }
    let at = u.index(u.startIndex, offsetBy: n)
    let unit = u[at]
    if UTF16.isLeadSurrogate(unit) {
        let next = u.index(after: at)
        if next < u.endIndex, UTF16.isTrailSurrogate(u[next]) { return .vStr(String(str[at..<u.index(after: next)])) }
    }
    if UTF16.isTrailSurrogate(unit), at > u.startIndex, UTF16.isLeadSurrogate(u[u.index(before: at)]) {
        return .vStr("")
    }
    return .vStr(String(decoding: [unit], as: UTF16.self))
}
/// The next place of a character or a string at or after an index, and the last at or before one (Java's
/// `indexOf(x, from)` and `lastIndexOf(x, from)`), by UTF-16 unit.
func _strIndexFrom(_ s: V, _ x: V, _ from: V) -> V {
    let hay = rtS(s), needle = rtCharOrString(x), count = hay.utf16.count
    let start = max(0, Int(rtDouble(from)))
    if start > count { return .vInt(needle.isEmpty ? count : -1) }
    return .vInt(needle.isEmpty ? start : rtFind(hay, needle, start))
}
func _strLastIndexFrom(_ s: V, _ x: V, _ from: V) -> V {
    let hay = rtS(s), needle = rtCharOrString(x)
    let start = min(Int(rtDouble(from)), hay.utf16.count)
    if start < 0 { return .vInt(-1) }
    return .vInt(needle.isEmpty ? start : rtFind(hay, needle, start, back: true))
}
func _strIndexOf(_ s: V, _ x: V) -> V { rtIndexOf(s, x) }
func _strLastIndexOf(_ s: V, _ x: V) -> V { rtLastIndexOf(s, x) }
/// A String's leading characters while a test holds (`takeWhile`, `keeping`), or what follows them (`dropWhile`).
func _strTakeWhile(_ s: V, _ cl: V, _ keeping: Bool) throws -> V {
    let cs = rtChars(s)
    var at = cs.count
    for (i, c) in cs.enumerated() where !(try RtCall(cl, c).rtTrue) { at = i; break }
    return .vStr((keeping ? cs[..<at] : cs[at...]).map(rtS).joined())
}
/// A String's characters that pass a test (`filter`, keep) or fail it (`filterNot`).
func _strFilter(_ s: V, _ cl: V, _ keep: Bool) throws -> V {
    .vStr(try rtChars(s).filter { try RtCall(cl, $0).rtTrue == keep }.map(rtS).joined())
}
/// A String reversed, a String still (`s.reverse`).
func _strReverse(_ s: V) -> V { .vStr(String(rtS(s).reversed())) }
func _strCapitalize(_ s: V) -> V {
    let t = rtS(s)
    guard let first = t.first else { return .vStr("") }
    return .vStr(String(first).uppercased() + t.dropFirst())
}
/// Java's `compareTo`: less than 0, 0 or more, by how far apart the first characters that differ are, or the lengths.
func _strCompare(_ s: V, _ o: V) -> V { .vInt(rtJavaCompare(rtS(s), rtS(o))) }
/// A String read as a whole number or a fraction (`toInt`, `toDouble`), throwing NumberFormatException as Java does.
func _strToInt(_ s: V) throws -> V {
    let n = _strToIntOpt(s)
    if case .vNull = n { _ = try RtThrow(rtException("NumberFormatException", "For input string: \"\(rtS(s))\"")) }
    return n
}
func _strToDouble(_ s: V) throws -> V {
    let n = _strToDoubleOpt(s)
    if case .vNull = n { _ = try RtThrow(rtException("NumberFormatException", "For input string: \"\(rtS(s))\"")) }
    return n
}
/// RichInt's toHexString: a negative number's as its unsigned 32 bits, as Integer.toHexString.
func _toHex(_ n: V) -> V { _hexOf(n) }
/// A String walked as a collection (StringOps: exists, forall, count, foreach…): its characters.
func rtChars(_ s: V) -> [V] { rtS(s).unicodeScalars.map { .vStr(String($0)) } }

/// java.lang.Character's tests on a Char (a one-character String) or a code, as Java answers them.
private func rtScalar(_ c: V) -> Unicode.Scalar? {
    if case .vInt(let n) = c { return Unicode.Scalar(UInt32(truncatingIfNeeded: n)) }
    return rtS(c).unicodeScalars.first
}
func _ch_isDigit(_ c: V) -> V { .vBool(rtScalar(c)?.properties.numericType == .decimal) }
func _ch_isLetter(_ c: V) -> V { .vBool(rtScalar(c)?.properties.isAlphabetic ?? false) }
func _ch_isLetterOrDigit(_ c: V) -> V { .vBool(_ch_isLetter(c).rtTrue || _ch_isDigit(c).rtTrue) }
func _ch_isLower(_ c: V) -> V { .vBool(rtScalar(c)?.properties.isLowercase ?? false) }
func _ch_isUpper(_ c: V) -> V { .vBool(rtScalar(c)?.properties.isUppercase ?? false) }
func _ch_isSpaceChar(_ c: V) -> V {
    guard let s = rtScalar(c) else { return .vBool(false) }
    let k = s.properties.generalCategory
    return .vBool(k == .spaceSeparator || k == .lineSeparator || k == .paragraphSeparator)
}
func _ch_isWhitespace(_ c: V) -> V {
    guard let s = rtScalar(c) else { return .vBool(false) }
    if (9...13).contains(s.value) || (28...31).contains(s.value) { return .vBool(true) }
    // Java: a space separator but the no-break ones
    return .vBool(_ch_isSpaceChar(c).rtTrue && ![0x00A0, 0x2007, 0x202F].contains(s.value))
}

/// fabric's Json kinds a value of the network module answers.
func _json_isNum(_ j: V) -> V { .vBool(rtKindName(j) == "n") }
func _json_isBoolean(_ j: V) -> V { .vBool(rtKindName(j) == "b") }

/// `new Array[T](n)`: n slots, each `z` (what the JVM starts them at).
func _arrNew(_ n: V, _ z: V) -> V { rtArr(Array(repeating: z, count: max(0, Int(rtDouble(n))))) }
/// `Seq.tabulate(n)(f)` and `Seq.fill(n)(x)`, x evaluated for every slot.
func _tabulate(_ n: V, _ cl: V) throws -> V {
    rtArr(try (0..<max(0, Int(rtDouble(n)))).map { try RtCall(cl, .vInt($0)) })
}
func _fill(_ n: V, _ thunk: V) throws -> V { rtArr(try (0..<max(0, Int(rtDouble(n)))).map { _ in try RtForce(thunk) }) }
/// `start until end by step` and `to … by …` (`incl`), and `Range(a, b)`.
func _rangeBy(_ a: V, _ b: V, _ stride: V, _ incl: Bool) -> V {
    var r: [V] = []
    let step = rtDouble(stride)
    if step == 0 { return rtArr(r) }
    var v = a
    while (step > 0 ? rtCompare(v, b) < 0 : rtCompare(v, b) > 0) || (incl && rtCompare(v, b) == 0) {
        r.append(v)
        v = v + stride
    }
    return rtArr(r)
}
/// A Map built from pairs (what `map` on a Map gives): the Roku keeps one of String keys in an object of its own, but
/// every Map here is an entry list, which each of the Map helpers reads.
func _mapOfPairs(_ pairs: V) -> V { _mapFromPairs(pairs) }
/// `xs.lift` and `xs.lift(i)`: the element at an index, or None (null) past either end.
func _lift(_ xs: V, _ i: V) -> V {
    let items = rtSeqItems(xs)
    guard case .vInt(let n) = i, n >= 0, n < items.count else { return .vNull }
    return items[n]
}
func _liftCall(_ env: V, _ args: V) throws -> V { _lift(env[Name.n_xs], args[V.vInt(0)]) }
func _seqAsFnCall(_ env: V, _ args: V) throws -> V { env[Name.n_xs][args[V.vInt(0)]] }
func _mapAsFnCall(_ env: V, _ args: V) throws -> V { _mapGet(env[Name.n_m], args[V.vInt(0)]) }
func _setAsFnCall(_ env: V, _ args: V) throws -> V { _setHas(env[Name.n_s], args[V.vInt(0)]) }
/// A collection's elements, a String's its characters.
func rtSeqItems(_ xs: V) -> [V] { if case .vStr = xs { return rtChars(xs) }; return rtItems(xs) }
func _flatten(_ xs: V) -> V {
    var r: [V] = []
    for e in rtItems(xs) {
        if case .vArr(let a) = e { r.append(contentsOf: a.items) } else if case .vNull = e {} else { r.append(_someValue(e)) }
    }
    return rtArr(r)
}
/// The least or greatest element (`minOption`, `least`; `maxOption`), None (null) for none.
func _minOption(_ xs: V, _ least: Bool) -> V {
    if rtItems(xs).isEmpty { return .vNull }
    return least ? _minList(xs) : _maxList(xs)
}
/// `xs.patch(from, other, replaced)`.
func _patch(_ xs: V, _ from: V, _ other: V, _ replaced: V) -> V {
    let items = rtItems(xs), f = max(0, Int(rtDouble(from))), n = max(0, Int(rtDouble(replaced)))
    let at = min(f, items.count)
    return rtArr(Array(items[..<at]) + rtSeqItems(other) + Array(items[min(items.count, at + n)...]))
}
/// `dropRight(n)` of a collection or a String; `slice(from, until)`.
func _dropRight(_ xs: V, _ n: V) -> V {
    let k = max(0, Int(rtDouble(n)))
    if case .vStr(let s) = xs { return .vStr(String(s.utf16.dropLast(k)) ?? "") }
    return rtArr(Array(rtItems(xs).dropLast(k)))
}
func _slice(_ xs: V, _ from: V, _ until: V) -> V {
    if case .vStr(let s) = xs {
        let a = max(0, Int(rtDouble(from))), b = max(a, Int(rtDouble(until)))
        return .vStr(rtStrSplit(rtStrSplit(s, b).0, a).1)
    }
    let items = rtItems(xs)
    let a = min(max(0, Int(rtDouble(from))), items.count), b = min(max(a, Int(rtDouble(until))), items.count)
    return rtArr(Array(items[a..<b]))
}
/// `takeWhile` (`keeping`) and `dropWhile` of a collection.
func _takeWhile(_ xs: V, _ cl: V, _ keeping: Bool) throws -> V {
    let items = rtItems(xs)
    var at = items.count
    for (i, x) in items.enumerated() where !(try RtCall(cl, x).rtTrue) { at = i; break }
    return rtArr(Array(keeping ? items[..<at] : items[at...]))
}
func _arrIndexWhereFrom(_ xs: V, _ cl: V, _ from: V) throws -> V {
    let items = rtSeqItems(xs)
    var i = max(0, Int(rtDouble(from)))
    while i < items.count {
        if try RtCall(cl, items[i]).rtTrue { return .vInt(i) }
        i += 1
    }
    return .vInt(-1)
}
func _arrLastIndexWhere(_ xs: V, _ cl: V) throws -> V {
    let items = rtSeqItems(xs)
    for i in stride(from: items.count - 1, through: 0, by: -1) where try RtCall(cl, items[i]).rtTrue {
        return .vInt(i)
    }
    return .vInt(-1)
}
/// `xs.updated(i, x)`: a copy with one element replaced, an index past either end an IndexOutOfBoundsException.
func _seqUpdated(_ xs: V, _ i: V, _ x: V) throws -> V {
    var items = rtItems(xs)
    guard case .vInt(let n) = i, n >= 0, n < items.count else {
        let message = "\(rtS(i)) is out of bounds (0 until \(items.count))"
        return try RtThrow(rtException("IndexOutOfBoundsException", message))
    }
    items[n] = x
    return rtArr(items)
}
func _partition(_ xs: V, _ cl: V) throws -> V {
    var yes: [V] = [], no: [V] = []
    for x in rtSeqItems(xs) { if try RtCall(cl, x).rtTrue { yes.append(x) } else { no.append(x) } }
    return Tuple2(rtArr(yes), rtArr(no))
}
func _reduce(_ xs: V, _ op: V) throws -> V {
    let items = rtItems(xs)
    guard var acc = items.first else {
        return try RtThrow(rtException("UnsupportedOperationException", "empty.reduceLeft"))
    }
    for x in items.dropFirst() { acc = try RtCall(op, acc, x) }
    return acc
}
/// `sortWith(lt)`, stable as Scala's.
func _sortWith(_ xs: V, _ lt: V) throws -> V {
    rtArr(try rtStableSort(rtItems(xs)) { try RtCall(lt, $0, $1).rtTrue })
}
/// `Success(x)` or the Failure of what evaluating x threw (`Try(x)`).
func _tryApply(_ thunk: V) -> V {
    do { return Success(try RtForce(thunk)) } catch let e as RtError { return Failure(e.v) } catch {
        return Failure(rtException("RuntimeException", "\(error)"))
    }
}
/// `System.identityHashCode`: a number an object keeps for its life, 0 for anything else.
func _identityHash(_ o: V) -> V {
    guard case .vObj(let obj) = o else { return .vInt(0) }
    return .vInt(Int(truncatingIfNeeded: UInt(bitPattern: ObjectIdentifier(obj).hashValue)) & 0x7fffffff)
}
/// `x.isInstanceOf[T]` and `case x: T` for a class or trait of the program's own: whether its `_isa` (its class's name
/// and its ancestors', between bars) names the class. A string, a number or a Boolean is none of the program's, null
/// is nothing, and anything else without an `_isa` (a record or a view of the runtime's) answers yes.
func RtIsA(_ v: V, _ tag: V) -> V { RtIsA(v, Tag(rtS(tag))) }
func RtIsA(_ v: V, _ tag: Tag) -> V {
    switch v {
    case .vNull, .vStr, .vInt, .vDbl, .vBool: return .vBool(false)
    case .vObj:
        guard case .vObj(let o) = v else { return .vBool(true) }
        if let known = o.cls?._withUnsafeGuaranteedRef({ $0.isA(tag) }) { return .vBool(known) }
        if case .vStr(let s) = v[Name.n__isa] { return .vBool(s.contains(tag.text)) }
        // what the runtime made: by its class's name, where it has one; a tuple, a map and a function are of none
        if case .vStr(let cls) = v[Name.n__cls] { return .vBool(tag.text == "|" + cls + "|") }
        return .vBool(!(rtHas(v, Name.n__1) || rtHas(v, Name.n__map) || rtHas(v, Name.fn)))
    case .vArr, .vFn: return .vBool(false)
    default: return .vBool(true)
    }
}
/// The parents of the exceptions of Java's and Scala's that the runtime makes, or an app asks for.
private let rtThrownParents: [String: String] = ["Exception": "Throwable", "Error": "Throwable",
    "RuntimeException": "Exception", "IOException": "Exception", "TimeoutException": "Exception",
    "InterruptedException": "Exception", "GeneralSecurityException": "Exception", "URISyntaxException": "Exception",
    "CloneNotSupportedException": "Exception", "ReflectiveOperationException": "Exception", "ClassNotFoundException": "ReflectiveOperationException",
    "ExecutionException": "Exception", "IllegalArgumentException": "RuntimeException", "NumberFormatException": "IllegalArgumentException",
    "PatternSyntaxException": "IllegalArgumentException", "IllegalFormatException": "IllegalArgumentException", "MissingFormatArgumentException": "IllegalFormatException",
    "UnknownFormatConversionException": "IllegalFormatException", "IllegalStateException": "RuntimeException", "CancellationException": "IllegalStateException",
    "NoSuchElementException": "RuntimeException", "IndexOutOfBoundsException": "RuntimeException", "ArrayIndexOutOfBoundsException": "IndexOutOfBoundsException",
    "StringIndexOutOfBoundsException": "IndexOutOfBoundsException", "ArithmeticException": "RuntimeException", "ClassCastException": "RuntimeException",
    "NullPointerException": "RuntimeException", "UnsupportedOperationException": "RuntimeException", "ConcurrentModificationException": "RuntimeException",
    "SecurityException": "RuntimeException", "UncheckedIOException": "RuntimeException", "BufferUnderflowException": "RuntimeException",
    "BufferOverflowException": "RuntimeException", "MatchError": "RuntimeException", "FileNotFoundException": "IOException",
    "EOFException": "IOException", "SocketException": "IOException", "ConnectException": "SocketException",
    "UnknownHostException": "IOException", "InterruptedIOException": "IOException", "SocketTimeoutException": "InterruptedIOException",
    "MalformedURLException": "IOException", "SSLException": "IOException", "SSLPeerUnverifiedException": "SSLException",
    "SSLHandshakeException": "SSLException", "CharacterCodingException": "IOException", "AssertionError": "Error",
    "NotImplementedError": "Error", "LinkageError": "Error", "ExceptionInInitializerError": "LinkageError",
    "VirtualMachineError": "Error", "OutOfMemoryError": "VirtualMachineError", "StackOverflowError": "VirtualMachineError",
]
/// `case e: IOException` for an exception of Java's or Scala's: one of the program's by its tag, which has its parents'
/// names, and one the runtime made by its name and the parents that has on the JVM (one it does not know, by what its
/// name ends in).
func RtIsThrown(_ v: V, _ asked: V) -> V {
    guard case .vObj = v else { return .vBool(false) }
    let name = rtS(asked)
    if case .vStr(let tags) = v[Name.n__isa] { return .vBool(tags.contains("|" + name + "|")) }
    guard case .vStr(let cls) = v[Name.n__cls] else { return .vBool(false) }
    if cls == name { return .vBool(true) }
    var at: String? = cls
    if rtThrownParents[cls] == nil {
        at = cls.hasSuffix("Exception") ? "RuntimeException" : cls.hasSuffix("Error") ? "Error" : nil
    }
    while let one = at {
        if one == name { return .vBool(true) }
        at = rtThrownParents[one]
    }
    return .vBool(false)
}
/// `x.isInstanceOf[T]` and `case x: T` for one of Scala's own: "s" a String (or a Char, a one-character string here),
/// "i" a whole number, "d" a fraction, "b" a Boolean, "" anything but null, "o" anything but those and null, "0" an
/// Option for certain (None, which is null, or a Some of what is null), "?" such a Some; "a" an array (a List, a Vector, a Set or an Array), "m" a Map, "c" either, "t" a tuple ("t2" one of two),
/// "p" a product (a case class or a tuple), "f" a function, "e" an Either, "y" a Try, "N" a BigDecimal, "I" a BigInt, "#"
/// any number.
func RtTypeIs(_ v: V, _ kind: V) -> V {
    let k = rtS(kind)
    switch v {
    case .vNull: return .vBool(k == "0")
    case .vStr: return .vBool(k == "" || k == "s")
    case .vBool: return .vBool(k == "" || k == "b")
    case .vInt: return .vBool(k == "" || k == "i" || k == "#")
    case .vDbl: return .vBool(k == "" || k == "d" || k == "#")
    case .vArr: return .vBool(k == "" || k == "o" || k == "a" || k == "c")
    case .vFn: return .vBool(k == "" || k == "o" || k == "f")
    case .vRef(let r):
        guard let n = r as? RtNumber else { return .vBool(k == "" || k == "o") }
        return .vBool(k == "" || k == "o" || k == "#" || k == (n.big ? "I" : "N"))
    case .vObj: return .vBool(k == "" || k == "o" || rtObjectIs(v, k))
    }
}
private func rtObjectIs(_ v: V, _ k: String) -> Bool {
    var cls = ""
    if case .vStr(let s) = v[Name.n__cls] { cls = s }
    let tuple = cls.isEmpty && rtHas(v, Name.n__1)
    switch k {
    case "0", "?": return rtIsWrapped(v)
    case "f": return rtHas(v, Name.fn)
    case "t": return tuple
    case "p":
        if tuple || rtHas(v, Name.n__enum) { return true }
        if case .vArr = v[Name.fields] { return true }
        return false
    case "e": return cls == "Left" || cls == "Right"
    case "y": return cls == "Success" || cls == "Failure"
    case "m", "c":
        if rtHas(v, Name.n__map) { return true }
        if case .vStr = v[Name.n__isa] { return false }
        return cls.isEmpty && !tuple && !rtHas(v, Name.fn)
    default:
        guard k.hasPrefix("t"), let n = Int(k.dropFirst()) else { return false }
        return tuple && rtHas(v, "_\(n)") && !rtHas(v, "_\(n + 1)")
    }
}
/// `x.asInstanceOf[T]` for a class or trait of the program's own: x where it is one (or null), else a
/// ClassCastException, as the JVM throws.
func RtCast(_ v: V, _ tag: V) throws -> V { try RtCast(v, Tag(rtS(tag))) }
func RtCast(_ v: V, _ tag: Tag) throws -> V {
    if case .vNull = v { return v }
    if RtIsA(v, tag).rtTrue { return v }
    let t = tag.text
    let cls: String
    if case .vStr(let c) = v[Name.n__cls] { cls = "class " + c } else { cls = "a " + rtKindName(v) }
    return try RtThrow(rtException("ClassCastException",
        cls + " cannot be cast to class " + String(t.dropFirst().dropLast())))
}
func Tuple5(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull, _ d: V = .vNull, _ e: V = .vNull) -> V {
    rtObj([Name.n__1: a, Name.n__2: b, Name.n__3: c, Name.n__4: d, Name.n__5: e])
}
func Tuple6(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull, _ d: V = .vNull, _ e: V = .vNull, _ f: V = .vNull) -> V {
    rtObj([Name.n__1: a, Name.n__2: b, Name.n__3: c, Name.n__4: d, Name.n__5: e, Name.n__6: f])
}
func Tuple7(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull, _ d: V = .vNull, _ e: V = .vNull, _ f: V = .vNull, _ g: V = .vNull) -> V {
    rtObj([Name.n__1: a, Name.n__2: b, Name.n__3: c, Name.n__4: d, Name.n__5: e, Name.n__6: f, Name.n__7: g])
}
func Tuple8(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull, _ d: V = .vNull, _ e: V = .vNull, _ f: V = .vNull, _ g: V = .vNull, _ h: V = .vNull) -> V {
    rtObj([Name.n__1: a, Name.n__2: b, Name.n__3: c, Name.n__4: d, Name.n__5: e, Name.n__6: f, Name.n__7: g, Name.n__8: h])
}
func Tuple9(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull, _ d: V = .vNull, _ e: V = .vNull, _ f: V = .vNull, _ g: V = .vNull, _ h: V = .vNull, _ i: V = .vNull) -> V {
    rtObj([Name.n__1: a, Name.n__2: b, Name.n__3: c, Name.n__4: d, Name.n__5: e, Name.n__6: f, Name.n__7: g, Name.n__8: h, Name.n__9: i])
}
/// Predef's wrappers, which are the array (or the Option as a collection) itself here.
func refArrayOps(_ a: V = .vNull) -> V { a }
func intArrayOps(_ a: V = .vNull) -> V { a }
func longArrayOps(_ a: V = .vNull) -> V { a }
func doubleArrayOps(_ a: V = .vNull) -> V { a }
func floatArrayOps(_ a: V = .vNull) -> V { a }
func booleanArrayOps(_ a: V = .vNull) -> V { a }
func byteArrayOps(_ a: V = .vNull) -> V { a }
func shortArrayOps(_ a: V = .vNull) -> V { a }
func charArrayOps(_ a: V = .vNull) -> V { a }
func option2Iterable(_ o: V) -> V { _optToList(o) }
/// What the compiler could not translate, said once each on the console, with an empty value of the right kind.
func RtTodoSay(_ label: V) {
    let key = "__todo_" + rtS(label)
    if case .vNull = ga[key] {
        ga[key] = .vBool(true)
        print("[todo] no translation for " + rtS(label))
    }
}
func RtTodoList(_ label: V) -> V { RtTodoSay(label); return rtArr([]) }
func RtTodoOpt(_ label: V) -> V { RtTodoSay(label); return .vNull }
func RtTodoStr(_ label: V) -> V { RtTodoSay(label); return .vStr("") }
