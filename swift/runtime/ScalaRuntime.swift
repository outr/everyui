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
    case vStr(String)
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
            else { rtFatal("cannot set field '\(Names.text(key.id))' on \(rtKindName(self))") }
        }
    }

    subscript(_ key: String) -> V {
        get {
            if case .vObj(let o) = self { return o.find(key) ?? .vNull }
            return .vNull
        }
        nonmutating set {
            if case .vObj(let o) = self { o.put(key, newValue) }
            else { rtFatal("cannot set field '\(key)' on \(rtKindName(self))") }
        }
    }

    subscript(_ index: V) -> V {
        get {
            switch (self, index) {
            case (.vArr(let a), .vInt(let i)): return i >= 0 && i < a.items.count ? a.items[i] : .vNull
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
            default: rtFatal("cannot index-assign \(rtKindName(self))")
            }
        }
    }

    /// An element by a number the emitted code has as Swift's own.
    subscript(_ index: Int) -> V {
        if case .vArr(let a) = self { return index >= 0 && index < a.items.count ? a.items[index] : .vNull }
        return self[V.vInt(index)]
    }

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
}

/// The names the runtime itself writes by number, first in every program's numbering: the emitter reads them here
/// (project/SwiftEmitterDerivation.scala).
let rtFixedNames: [String] = ["_cls", "_isa", "_fields", "_map", "fn", "env", "_1", "_2"]

enum Names {
    private static var all: [String] = rtFixedNames + rtAppNames
    private static var ids: [String: Int] = {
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
    private var answers: [String: Bool] = [:]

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
    func isA(_ tag: String) -> Bool? {
        guard let tags = tags else { return nil }
        if let known = answers[tag] { return known }
        let is_ = tags.contains(tag)
        answers[tag] = is_
        return is_
    }
}

/// The names of an object's fields in the order they were first written, one for every object written so (its class's
/// instances, a closure's environments). Never freed: there are as many as the code has ways of writing fields.
final class Shape {
    let keys: [Int]
    /// Made when a field is first looked for: an object on its way to more fields is only written.
    @inline(__always) var places: Places {
        if let made = placed { return made }
        return place()
    }
    @exclusivity(unchecked) private var placed: Places?
    @inline(never) private func place() -> Places {
        let made = Places(keys)
        placed = made
        return made
    }
    /// The shape after the last name written to one of this: an object being made writes the same next field as the
    /// one before it did, and that name is then no field of this shape's, so nothing is looked up.
    @exclusivity(unchecked) private(set) var lastId = -1
    @exclusivity(unchecked) private(set) unowned(unsafe) var lastNext: Shape
    private var nexts: [Int: Shape] = [:]

    static let empty = Shape([])
    static let closure = Shape.of([Name.fn.id, Name.env.id])
    static let pair = Shape.of([6, 7])   // `_1`, `_2`

    init(_ keys: [Int]) {
        self.keys = keys
        lastNext = unsafeBitCast(0, to: Shape.self)   // (read only where lastId is a name)
    }

    static func of(_ ids: [Int]) -> Shape { ids.reduce(empty) { $0.next($1) } }

    func next(_ id: Int) -> Shape {
        let s = nexts[id] ?? Shape(keys + [id])
        nexts[id] = s
        lastId = id
        lastNext = s
        return s
    }
}

/// An object: its fields in slots, its shape saying which is where; its class, where it is an instance of one, with what
/// all of them have (`Cls`), which a field of its own by the same name comes before; and, for data whose names are not
/// the code's (JSON, a map by its keys), those by their names (`bag`). Its storage is not checked for overlapping access
/// (`@exclusivity(unchecked)`: a third of the time of a program of many small objects): one thread runs the program, and
/// nothing here calls out of itself while it has hold of a field.
final class Obj {
    @exclusivity(unchecked) private(set) unowned(unsafe) var shape: Shape
    @exclusivity(unchecked) private(set) var cls: Unmanaged<Cls>?
    @exclusivity(unchecked) private(set) var slots: UnsafeMutablePointer<V>
    @exclusivity(unchecked) private(set) var count = 0
    @exclusivity(unchecked) private var room: Int
    /// The global table alone: a slot for each name of the program's, by its number, null where it has no value.
    @exclusivity(unchecked) private var everyName = false
    @exclusivity(unchecked) var bag: [String: V]?
    @exclusivity(unchecked) var mark: UInt32 = 0
    @exclusivity(unchecked) unowned(unsafe) var prev: Obj
    @exclusivity(unchecked) unowned(unsafe) var next: Obj

    @inline(__always) init(shape: Shape, cls: Unmanaged<Cls>?, room: Int) {
        self.shape = shape
        self.cls = cls
        self.room = room
        slots = .allocate(capacity: room)
        // link before the list's sentinel
        let tail = Rt.sentinel.prev
        prev = tail
        next = Rt.sentinel
        tail.next = self
        Rt.sentinel.prev = self
        Rt.live += 1
        Rt.allocated += 1
        Rt.allocatedTotal += 1
    }

    /** The list's sentinel: links to itself, never marked, never collected. */
    private init(sentinel: ()) {
        shape = Shape.empty
        cls = nil
        room = 1
        slots = .allocate(capacity: 1)
        prev = unsafeBitCast(0, to: Obj.self)   // overwritten below
        next = unsafeBitCast(0, to: Obj.self)
        prev = self
        next = self
    }
    static func makeSentinel() -> Obj { Obj(sentinel: ()) }

    static func global() -> Obj {
        let o = Obj(shape: Shape.empty, cls: nil, room: Names.emitted)
        o.slots.initialize(repeating: .vNull, count: Names.emitted)
        o.count = Names.emitted
        o.everyName = true
        o.set(Name.cls.id, .vStr("Global"))
        return o
    }

    deinit {
        slots.deinitialize(count: count)
        slots.deallocate()
        prev.next = next
        next.prev = prev
        Rt.live -= 1
    }

    /// The slot of a field of its own; -1 where it has none.
    @inline(__always) private func own(_ id: Int) -> Int {
        everyName ? (id < count ? id : -1) : shape.places.find(id)
    }

    @inline(__always) func get(_ id: Int) -> V {
        let i = own(id)
        if i >= 0 { return slots[i] }
        return beyond(id) ?? .vNull
    }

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
        if shape.lastId == id && !everyName && bag == nil {
            push(shape.lastNext, v)
            return
        }
        let i = own(id)
        if i >= 0 { slots[i] = v } else { add(id, v) }
    }
    private func add(_ id: Int, _ v: V) {
        if bag != nil || everyName { put(Names.text(id), v) } else { push(shape.next(id), v) }
    }
    @inline(__always) private func push(_ s: Shape, _ v: V) {
        if count == room { grow() }
        (slots + count).initialize(to: v)
        count += 1
        shape = s
    }
    private func grow() {
        room = max(4, room * 2)
        let more = UnsafeMutablePointer<V>.allocate(capacity: room)
        more.moveInitialize(from: slots, count: count)
        slots.deallocate()
        slots = more
        cls?._withUnsafeGuaranteedRef { if $0.room < room { $0.room = room } }
    }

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
        slots.deinitialize(count: count)
        count = 0
        shape = Shape.empty
        cls = nil
        bag = nil
        everyName = false
    }

    func copy() -> Obj {
        let o = Obj(shape: shape, cls: cls, room: max(1, count))
        o.slots.initialize(from: slots, count: count)
        o.count = count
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
        let o = Obj(shape: s, cls: c, room: n)
        fill(o.slots)
        o.count = n
        return .vObj(o)
    }
}

/// What the emitted code writes for a class (`rtCls`, once), an instance of it (`rtNewOf`), and an object written whole:
/// a closure's environment or a case class's instance, its class's part in `c` (`rtMake`).
@inline(never) func rtCls(_ all: [(Int, V)]) -> Unmanaged<Cls> { Unmanaged.passRetained(Cls(all)) }
@inline(__always) func rtNewOf(_ c: Unmanaged<Cls>) -> V {
    c._withUnsafeGuaranteedRef { .vObj(Obj(shape: $0.root, cls: c, room: $0.room)) }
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
func rtMake(_ s: Shape, all: [V], of c: Unmanaged<Cls>? = nil) -> V {
    Obj.made(s, c, all.count) { at in for (i, v) in all.enumerated() { (at + i).initialize(to: v) } }
}

final class Arr {
    /// (any change to them lets go of what was known of them by identity)
    @exclusivity(unchecked) var items: [V] { didSet { if idsKnown { forget() } } }
    var mark: UInt32 = 0
    /// Whether `ids` was worked out for the items as they are, and, where every item is an object compared by identity
    /// (`rtIdentityObj`), their identities; nil where one is not. Made the first time a large set is looked in
    /// (`rtSetHas`) and carried on to the set an item is added to: a set of a value's dependencies, looked in once for
    /// each of them at every evaluation, was compared item by item with `rtEq`, and a value reading a screen's
    /// thousands of others did not finish on iOS.
    @exclusivity(unchecked) var idsKnown = false
    var ids: Set<ObjectIdentifier>? = nil
    init(_ items: [V]) { self.items = items }
    @inline(never) private func forget() {
        idsKnown = false
        ids = nil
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
    static let sentinel: Obj = Obj.makeSentinel()
    /** The current mark. */
    @exclusivity(unchecked) static var epoch: UInt32 = 0
    /** Silences `println` (the memory probe runs the suite repeatedly). */
    static var quiet = false
}

/** The global table (BrightScript's GetGlobalAA): object singletons and their caches live here. A root. It has a slot
  * for every name of the program's (`Obj.global`): the emitted code reads one at each use of an object. */
let ga: V = .vObj(Obj.global())

func rtFatal(_ message: String) -> Never { fatalError("everyui runtime: " + message) }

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
/// A String read as a whole number (`toIntOption`), or None (null) when the whole of it, trimmed, is not one.
func _strToIntOpt(_ s: V) -> V {
    if let n = Int(rtS(s).trimmingCharacters(in: .whitespaces)) { return .vInt(n) }
    return .vNull
}
/// A String read as a number (`toDoubleOption`), or None (null) when the whole of it, trimmed, is not one.
func _strToDoubleOpt(_ s: V) -> V {
    if let d = Double(rtS(s).trimmingCharacters(in: .whitespaces)) { return .vDbl(d) }
    return .vNull
}

// MARK: - construction helpers the emitter writes

/// An object of the fields written in the code (`rtObj(["_1": a])`), in the order they are written.
func rtObj(_ fields: Fields) -> V {
    let o = Obj(shape: Shape.empty, cls: nil, room: max(1, fields.all.count))
    for (k, v) in fields.all { o.set(Names.id(k), v) }
    return .vObj(o)
}
/// An object of whatever names its data has (JSON's, a map's by its keys).
func rtBag(_ fields: [String: V]) -> V {
    let o = Obj(shape: Shape.empty, cls: nil, room: 1)
    o.bag = fields
    return .vObj(o)
}
func rtNew(_ cls: String) -> V { rtObj(["_cls": .vStr(cls)]) }
func rtArr(_ items: [V]) -> V { .vArr(Arr(items)) }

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
    return []
}

func rtCount(_ xs: V) -> V {
    switch xs {
    case .vArr(let a): return .vInt(a.items.count)
    case .vObj(let o): return .vInt(o.fields.count)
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
            rtFatal("\(rtKindName(l)) + \(rtKindName(r))")
        }
    }
    static func - (l: V, r: V) -> V {
        if case .vInt(let a) = l, case .vInt(let b) = r { return .vInt(a &- b) }
        if let a = rtD(l), let b = rtD(r) { return .vDbl(a - b) }
        rtFatal("\(rtKindName(l)) - \(rtKindName(r))")
    }
    static func * (l: V, r: V) -> V {
        if case .vInt(let a) = l, case .vInt(let b) = r { return .vInt(a &* b) }
        if let a = rtD(l), let b = rtD(r) { return .vDbl(a * b) }
        rtFatal("\(rtKindName(l)) * \(rtKindName(r))")
    }
    static func / (l: V, r: V) -> V {
        if case .vInt(let a) = l, case .vInt(let b) = r { return .vInt(a / b) }
        if let a = rtD(l), let b = rtD(r) { return .vDbl(a / b) }
        rtFatal("\(rtKindName(l)) / \(rtKindName(r))")
    }
    static func % (l: V, r: V) -> V {
        if case .vInt(let a) = l, case .vInt(let b) = r { return .vInt(a % b) }
        if let a = rtD(l), let b = rtD(r) { return .vDbl(a.truncatingRemainder(dividingBy: b)) }
        rtFatal("\(rtKindName(l)) % \(rtKindName(r))")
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
        default: rtFatal("-\(rtKindName(v))")
        }
    }
}

func rtCompare(_ l: V, _ r: V) -> Int {
    if case .vStr(let a) = l, case .vStr(let b) = r { return a < b ? -1 : (a > b ? 1 : 0) }
    if case .vInt(let a) = l, case .vInt(let b) = r { return a < b ? -1 : (a > b ? 1 : 0) }
    if let a = rtD(l), let b = rtD(r) { return a < b ? -1 : (a > b ? 1 : 0) }
    if case .vBool(let a) = l, case .vBool(let b) = r { return a == b ? 0 : (a ? 1 : -1) }
    // tuples, element by element (Ordering.Tuple2 and on: a sortBy keyed by a pair, Access's reading order)
    if case .vObj = l, case .vObj = r, rtHas(l, "_1"), rtHas(r, "_1") {
        for k in ["_1", "_2", "_3", "_4", "_5", "_6"] where rtHas(l, k) && rtHas(r, k) {
            let c = rtCompare(l[k], r[k])
            if c != 0 { return c }
        }
        return 0
    }
    rtFatal("cannot compare \(rtKindName(l)) with \(rtKindName(r))")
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
    case (.vRef(let a), .vRef(let b)): return a === b
    default:
        if let a = rtD(l), let b = rtD(r) { return a == b }
        return false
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
    case .vRef(let o): return "<\(type(of: o))>"
    }
}

/** Scala's Double#toString for the common cases: `3.0`, `0.5`, `1.0E10`. */
func rtDoubleString(_ d: Double) -> String {
    if d.isNaN { return "NaN" }
    if d.isInfinite { return d > 0 ? "Infinity" : "-Infinity" }
    if d == d.rounded(), abs(d) < 1e7 { return String(Int(d)) + ".0" }
    return String(d)
}

func rtObjString(_ o: V) -> String {
    if case .vFn = o["toString"] {
        if let s = try? o["toString"](o) { return rtS(s) }
    }
    if rtHas(o, "_fields") && rtHas(o, "_cls") {
        return rtS(o["_cls"]) + "(" + rtItems(o["_fields"]).map { rtS(o[rtS($0)]) }.joined(separator: ",") + ")"
    }
    if rtHas(o, "message") { return rtS(o["message"]) }
    if rtHas(o, "_name") { return rtS(o["_name"]) }
    if rtHas(o, "_cls") { return rtS(o["_cls"]) }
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
func rtIndexOf(_ s: V, _ sub: V) -> V {
    let hay = Array(rtS(s).utf16), needle = Array(rtCharOrString(sub).utf16)
    if needle.isEmpty { return .vInt(0) }
    if needle.count > hay.count { return .vInt(-1) }
    for i in 0...(hay.count - needle.count) where Array(hay[i..<(i + needle.count)]) == needle { return .vInt(i) }
    return .vInt(-1)
}
func rtLastIndexOf(_ s: V, _ sub: V) -> V {
    let hay = Array(rtS(s).utf16), needle = Array(rtCharOrString(sub).utf16)
    if needle.isEmpty { return .vInt(hay.count) }
    if needle.count > hay.count { return .vInt(-1) }
    for i in stride(from: hay.count - needle.count, through: 0, by: -1) where Array(hay[i..<(i + needle.count)]) == needle { return .vInt(i) }
    return .vInt(-1)
}
func rtLower(_ s: V) -> V { .vStr(rtS(s).lowercased()) }
func rtUpper(_ s: V) -> V { .vStr(rtS(s).uppercased()) }

func _substr(_ s: V, _ a: V, _ b: V) -> V {
    let u = Array(rtS(s).utf16)
    guard case .vInt(let from) = a, case .vInt(let to) = b, from >= 0, to <= u.count, from <= to else { return .vStr("") }
    return .vStr(String(decoding: u[from..<to], as: UTF16.self))
}
func _substr1(_ s: V, _ a: V) -> V { _substr(s, a, rtLen(s)) }
func _trim(_ s: V) -> V { .vStr(rtS(s).trimmingCharacters(in: .whitespaces)) }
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
    guard let pattern = try? NSRegularExpression(pattern: by) else { return rtArr([.vStr(str as String)]) }
    return rtSplit(str, by, pattern, lim)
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
func RtDead(_ what: V) throws -> V { throw RtError(v: .vStr("unreachable: " + rtS(what))) }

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
func RtDuration(_ ms: V) -> V { rtObj(["_cls": .vStr("FiniteDuration"), "_fields": rtArr([.vStr("ms")]), "ms": ms]) }
func RtDurationMs(_ d: V) -> V { if case .vNull = d { return .vInt(0) }; return d["ms"] }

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
    switch (a, b) {
    case (.vObj(let x), .vObj(let y)):
        if x === y { return true }
        let af = x.look(Name.fields.id), bf = y.look(Name.fields.id)
        if af == nil && bf == nil && (x.has(Name.cls.id) || y.has(Name.cls.id)) { return false }
        if x.has(Name.map.id) && y.has(Name.map.id) { return _mapEq(a, b).rtTrue }
        if af != nil && bf != nil {
            if !rtPrimEq(a["_cls"], b["_cls"]) { return false }
            for f in rtItems(af!) where !rtEq(a[rtS(f)], b[rtS(f)]) { return false }
            return true
        }
        if _rtHasFn(a) || _rtHasFn(b) { return false }
        if x.shape === y.shape && x.bag == nil && y.bag == nil && x.cls == nil && y.cls == nil {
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
    let fn = cl[Name.fn]
    if case .vFn = fn { return try fn(cl[Name.env], args) }
    return .vNull
}

/** A by-name argument arrives as a zero-arg closure; force it. A plain value passes through. */
func RtForce(_ x: V) throws -> V {
    if case .vObj = x, case .vFn = x[Name.fn] { return try x[Name.fn](x[Name.env], rtArr([])) }
    return x
}

/** A local lazy val's box (`{ v, done, th }`): its initialiser (a thunk) is worked out the first time it is read, and
 *  kept; one that throws is tried again on the next read, as on the JVM. */
func RtLazy(_ b: V) throws -> V {
    if b["done"].rtTrue { return b["v"] }
    let v = try RtForce(b["th"])
    b["v"] = v
    b["done"] = .vBool(true)
    b["th"] = .vNull
    return v
}

// MARK: - exceptions

func rtException(_ cls: String, _ message: String) -> V {
    rtObj(["_cls": .vStr(cls), "message": .vStr(message)])
}

@discardableResult
func RtThrow(_ e: V) throws -> V {
    var ex = e
    if case .vObj = e {} else { ex = rtException("RuntimeException", rtS(e)) }
    if case .vStr = ex["message"] {} else { ex["message"] = _str(ex["_cls"]) }
    throw RtError(v: ex)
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

/** Single-threaded model: a synchronized block is just the block. */
func RtSynchronized(_ thunk: V) throws -> V { try RtForce(thunk) }

let rtUnit: V = rtObj(["_cls": .vStr("Unit"), "_fields": rtArr([])])
func RtUnit() -> V { rtUnit }

// MARK: - collections

func _append(_ xs: V, _ x: V) -> V { rtArr(rtItems(xs) + [x]) }
func _prepend(_ x: V, _ xs: V) -> V { rtArr([x] + rtItems(xs)) }
func _concat(_ xs: V, _ ys: V) -> V { rtArr(rtItems(xs) + rtItems(ys)) }
func _arrMap(_ xs: V, _ cl: V) throws -> V { rtArr(try rtItems(xs).map { try RtInvoke(cl, rtArr([$0])) }) }
func _arrFlatMap(_ xs: V, _ cl: V) throws -> V {
    var r: [V] = []
    for e in rtItems(xs) {
        let sub = try RtInvoke(cl, rtArr([e]))
        switch sub {
        case .vArr(let a): r.append(contentsOf: a.items)
        case .vNull: break
        default: r.append(sub)
        }
    }
    return rtArr(r)
}
func _arrFilter(_ xs: V, _ cl: V) throws -> V { rtArr(try rtItems(xs).filter { try RtInvoke(cl, rtArr([$0])).rtTrue }) }
func _arrFilterNot(_ xs: V, _ cl: V) throws -> V {
    rtArr(try rtItems(xs).filter { !(try RtInvoke(cl, rtArr([$0])).rtTrue) })
}
@discardableResult
func _arrForeach(_ xs: V, _ cl: V) throws -> V {
    for e in rtItems(xs) { _ = try RtInvoke(cl, rtArr([e])) }
    return .vNull
}
func _arrExists(_ xs: V, _ cl: V) throws -> V {
    for e in rtItems(xs) where try RtInvoke(cl, rtArr([e])).rtTrue { return .vBool(true) }
    return .vBool(false)
}
func _arrForall(_ xs: V, _ cl: V) throws -> V {
    for e in rtItems(xs) where !(try RtInvoke(cl, rtArr([e])).rtTrue) { return .vBool(false) }
    return .vBool(true)
}
func _arrFind(_ xs: V, _ cl: V) throws -> V {
    for e in rtItems(xs) where try RtInvoke(cl, rtArr([e])).rtTrue { return e }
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
    for e in rtItems(xs) where try RtInvoke(cl, rtArr([e])).rtTrue { n += 1 }
    return .vInt(n)
}
func _arrIndexWhere(_ xs: V, _ cl: V) throws -> V {
    for (i, e) in rtItems(xs).enumerated() where try RtInvoke(cl, rtArr([e])).rtTrue { return .vInt(i) }
    return .vInt(-1)
}
/** xs.collect(pf) (and collectFirst) where pf is a value: an element it does not take throws its MatchError, which
  * leaves it out. Cases written in place go to _collectCases instead. */
func _collect(_ xs: V, _ pf: V, _ first: Bool) throws -> V {
    var r: [V] = []
    for e in rtItems(xs) {
        do {
            let v = try RtInvoke(pf, rtArr([e]))
            if first { return v }
            r.append(v)
        } catch let error as RtError {
            if rtS(error.v["_cls"]) != "MatchError" { throw error }
        }
    }
    return first ? .vNull : rtArr(r)
}
/** xs.collect { case … } (and collectFirst): an element none of the cases takes comes back with the closure's
  * env._miss set (the emitter's emitPartialClosure), rather than as a MatchError thrown and caught. */
func _collectCases(_ xs: V, _ pf: V, _ first: Bool) throws -> V {
    var r: [V] = []
    let env = pf["env"]
    env["_miss"] = .vBool(false)
    for e in rtItems(xs) {
        let v = try RtInvoke(pf, rtArr([e]))
        if env["_miss"].rtTrue { env["_miss"] = .vBool(false) }
        else {
            if first { return v }
            r.append(v)
        }
    }
    return first ? .vNull : rtArr(r)
}
func _contains(_ xs: V, _ x: V) -> V { .vBool(rtSetHas(xs, x)) }
func _arrIndexOf(_ xs: V, _ x: V) -> V { .vInt(rtItems(xs).firstIndex { rtEq($0, x) } ?? -1) }
func _optToList(_ o: V) -> V { if case .vNull = o { return rtArr([]) }; return rtArr([o]) }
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
    let keyed = try rtItems(xs).map { (k: try RtInvoke(cl, rtArr([$0])), v: $0) }
    return rtArr(rtStableSort(keyed) { rtCompare($0.k, $1.k) < 0 }.map { $0.v })
}
func rtStableSort<T>(_ xs: [T], _ less: (T, T) throws -> Bool) rethrows -> [T] {
    try xs.enumerated().sorted { a, b in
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
    var r: [V] = []
    for e in rtItems(xs) where !r.contains(where: { rtEq($0, e) }) { r.append(e) }
    return rtArr(r)
}
func _sum(_ xs: V) -> V { rtItems(xs).reduce(.vInt(0), +) }
func _minList(_ xs: V) -> V { rtItems(xs).min { rtCompare($0, $1) < 0 } ?? .vNull }
/// `minBy` and `maxBy`: the first element whose key is least or greatest; none of an empty one.
func _minBy(_ xs: V, _ cl: V, _ least: Bool) throws -> V {
    let items = rtItems(xs)
    guard var best = items.first else { return .vNull }
    var bk = try RtInvoke(cl, rtArr([best]))
    for e in items.dropFirst() {
        let k = try RtInvoke(cl, rtArr([e]))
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
    for e in rtItems(xs) { acc = try RtInvoke(cl, rtArr([acc, e])) }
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
    rtArr(try rtStableSort(rtItems(xs)) { a, b in try rtCompare(a["compare"](a, b), .vInt(0)) < 0 })
}
func Tuple2(_ a: V = .vNull, _ b: V = .vNull) -> V { rtMake(Shape.pair, a, b) }
func Tuple3(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull) -> V { rtObj(["_1": a, "_2": b, "_3": c]) }
func Tuple4(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull, _ d: V = .vNull) -> V { rtObj(["_1": a, "_2": b, "_3": c, "_4": d]) }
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

func _optMap(_ o: V, _ cl: V) throws -> V { if case .vNull = o { return .vNull }; return try RtInvoke(cl, rtArr([o])) }
@discardableResult
func _optForeach(_ o: V, _ cl: V) throws -> V { if case .vNull = o {} else { _ = try RtInvoke(cl, rtArr([o])) }; return .vNull }
func _getOrElse(_ o: V, _ d: V) -> V { if case .vNull = o { return d }; return o }
func _getOrElseThunk(_ o: V, _ alt: V) throws -> V { if case .vNull = o { return try RtForce(alt) }; return o }
func _optOrElse(_ o: V, _ alt: V) throws -> V { if case .vNull = o { return try RtForce(alt) }; return o }
func _optFilter(_ o: V, _ cl: V) throws -> V {
    if case .vNull = o { return .vNull }
    return try RtInvoke(cl, rtArr([o])).rtTrue ? o : .vNull
}
func _optFilterNot(_ o: V, _ cl: V) throws -> V {
    if case .vNull = o { return .vNull }
    return try RtInvoke(cl, rtArr([o])).rtTrue ? .vNull : o
}
func _optForall(_ o: V, _ cl: V) throws -> V { if case .vNull = o { return .vBool(true) }; return try RtInvoke(cl, rtArr([o])) }
func _optExists(_ o: V, _ cl: V) throws -> V { if case .vNull = o { return .vBool(false) }; return try RtInvoke(cl, rtArr([o])) }
func _optFold(_ o: V, _ ifEmpty: V, _ cl: V) throws -> V { if case .vNull = o { return ifEmpty }; return try RtInvoke(cl, rtArr([o])) }
func _optContains(_ o: V, _ x: V) -> V { if case .vNull = o { return .vBool(false) }; return _eq(o, x) }

// MARK: - Try / Either

func Success(_ v: V) -> V { rtObj(["_cls": .vStr("Success"), "value": v, "_fields": rtArr([.vStr("value")])]) }
func Failure(_ e: V) -> V {
    rtObj(["_cls": .vStr("Failure"), "exception": e, "error": e, "_fields": rtArr([.vStr("exception")])])
}
func RtLeft(_ v: V) -> V { rtObj(["_cls": .vStr("Left"), "value": v, "_fields": rtArr([.vStr("value")])]) }
func RtRight(_ v: V) -> V { rtObj(["_cls": .vStr("Right"), "value": v, "_fields": rtArr([.vStr("value")])]) }
func rtIsRight(_ t: V) -> Bool { let c = rtS(t["_cls"]); return c == "Success" || c == "Right" }
func _tryMap(_ t: V, _ cl: V) throws -> V {
    rtIsRight(t) ? rtObj(["_cls": t["_cls"], "value": try RtInvoke(cl, rtArr([t["value"]])), "_fields": t["_fields"]]) : t
}
func _tryFlatMap(_ t: V, _ cl: V) throws -> V { rtIsRight(t) ? try RtInvoke(cl, rtArr([t["value"]])) : t }
func _tryFold(_ t: V, _ fa: V, _ fb: V) throws -> V {
    let c = rtS(t["_cls"])
    if c == "Failure" || c == "Left" {
        var arg = t["error"]
        if case .vNull = arg { arg = t["value"] }
        return try RtInvoke(fa, rtArr([arg]))
    }
    return try RtInvoke(fb, rtArr([t["value"]]))
}
func _tryGetOrElse(_ t: V, _ d: V) -> V { rtIsRight(t) ? t["value"] : d }
func _tryToOption(_ t: V) -> V { rtIsRight(t) ? t["value"] : .vNull }
func _tryIsRight(_ t: V) -> V { .vBool(rtIsRight(t)) }
func _tryIsLeft(_ t: V) -> V { .vBool(!rtIsRight(t)) }
func _tryForeach(_ t: V, _ cl: V) throws -> V {
    if rtIsRight(t) { _ = try RtInvoke(cl, rtArr([t["value"]])) }
    return .vNull
}
func _tryExists(_ t: V, _ cl: V) throws -> V { rtIsRight(t) ? try RtInvoke(cl, rtArr([t["value"]])) : .vBool(false) }
func _tryForall(_ t: V, _ cl: V) throws -> V { rtIsRight(t) ? try RtInvoke(cl, rtArr([t["value"]])) : .vBool(true) }
func _tryContains(_ t: V, _ x: V) -> V { rtIsRight(t) ? _eq(t["value"], x) : .vBool(false) }
/// `orElse`: the alternative (a thunk) where there is no value.
func _tryOrElse(_ t: V, _ alt: V) throws -> V { rtIsRight(t) ? t : try RtForce(alt) }
/// `filterOrElse`: a Right whose value fails the test becomes a Left of the alternative (a thunk).
func _eitherFilterOrElse(_ t: V, _ cl: V, _ alt: V) throws -> V {
    if rtIsRight(t), !(try RtInvoke(cl, rtArr([t["value"]]))).rtTrue { return RtLeft(try RtForce(alt)) }
    return t
}
func _eitherSwap(_ t: V) -> V { rtIsRight(t) ? RtLeft(t["value"]) : RtRight(t["value"]) }
func _eitherMerge(_ t: V) -> V { t["value"] }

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

func _mapEmpty() -> V { rtObj(["_map": .vBool(true), "entries": rtArr([])]) }
func _rtIsEntryMap(_ m: V) -> Bool { rtHas(m, "_map") }
func _mapSize(_ m: V) -> V { _rtIsEntryMap(m) ? rtCount(m["entries"]) : rtCount(m) }
/// Where each String key of a large map is in its entries, made the first time the map is looked in and kept with it
/// (`_index`): a map is never changed in place (`_mapPut` makes another), so it stays true. A table of an app's words
/// (thousands of them) was searched from its start at every lookup, and made one copy of itself per entry.
final class RtMapIndex {
    let at: [String: Int]
    init(_ at: [String: Int]) { self.at = at }
}
func rtMapIndex(_ m: V) -> RtMapIndex? {
    if case .vRef(let o) = m["_index"], let index = o as? RtMapIndex { return index }
    let entries = rtItems(m["entries"])
    if entries.count < 16 { return nil }
    var at: [String: Int] = [:]
    for (i, e) in entries.enumerated() {
        guard case .vStr(let k) = e["k"] else { return nil }
        if at[k] == nil { at[k] = i }
    }
    let index = RtMapIndex(at)
    m["_index"] = .vRef(index)
    return index
}
/// The entry of `k`, or -1: by the index where the map is large and keyed by Strings.
func _mapFind(_ m: V, _ k: V) -> Int {
    if case .vStr(let s) = k, let index = rtMapIndex(m) { return index.at[s] ?? -1 }
    return rtItems(m["entries"]).firstIndex { rtEq($0["k"], k) } ?? -1
}
func _mapGet(_ m: V, _ k: V) -> V {
    if case .vNull = m { return .vNull }
    if !_rtIsEntryMap(m) { return m[rtS(k)] }
    let i = _mapFind(m, k)
    return i < 0 ? .vNull : rtItems(m["entries"])[i]["v"]
}
/// A collection Scala reads as a function (`run.map(heights)`): a sequence as its element at an index, a map as its
/// value at a key, a set as whether it holds a value.
func _seqAsFn(_ xs: V) -> V { rtClosure({ env, args in env["xs"][args[V.vInt(0)]] }, rtObj(["xs": xs])) }
func _mapAsFn(_ m: V) -> V { rtClosure({ env, args in _mapGet(env["m"], args[V.vInt(0)]) }, rtObj(["m": m])) }
func _setAsFn(_ s: V) -> V { rtClosure({ env, args in _setHas(env["s"], args[V.vInt(0)]) }, rtObj(["s": s])) }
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
    for e in rtItems(m["entries"]) {
        if !replaced && rtEq(e["k"], k) { entries.append(rtObj(["k": k, "v": v])); replaced = true }
        else { entries.append(e) }
    }
    if !replaced { entries.append(rtObj(["k": k, "v": v])) }
    return rtObj(["_map": .vBool(true), "entries": rtArr(entries)])
}
func _mapPutT(_ m: V, _ t: V) -> V { _mapPut(m, t["_1"], t["_2"]) }
func _mapRemove(_ m: V, _ k: V) -> V {
    if case .vNull = m { return _mapEmpty() }
    return rtObj(["_map": .vBool(true), "entries": rtArr(rtItems(m["entries"]).filter { !rtEq($0["k"], k) })])
}
func _mapKeys(_ m: V) -> V { rtArr(rtItems(m["entries"]).map { $0["k"] }) }
func _mapValues(_ m: V) -> V { rtArr(rtItems(m["entries"]).map { $0["v"] }) }
func _mapToList(_ m: V) -> V { rtArr(rtItems(m["entries"]).map { Tuple2($0["k"], $0["v"]) }) }
/// A map of `pairs`, a later key's value in place of an earlier's: in one pass where every key is a String, as an
/// app's table of words is, where a put per pair copied the whole map each time.
func _mapFromPairs(_ pairs: V) -> V {
    let items = rtItems(pairs)
    var at: [String: Int] = [:]
    var entries: [V] = []
    entries.reserveCapacity(items.count)
    for p in items {
        guard case .vStr(let k) = p["_1"] else { return items.reduce(_mapEmpty()) { _mapPut($0, $1["_1"], $1["_2"]) } }
        let e = rtObj(["k": p["_1"], "v": p["_2"]])
        if let i = at[k] { entries[i] = e } else { at[k] = entries.count; entries.append(e) }
    }
    return rtObj(["_map": .vBool(true), "entries": rtArr(entries)])
}
func _mapConcat(_ m: V, _ pairs: V) -> V { rtItems(pairs).reduce(m) { _mapPut($0, $1["_1"], $1["_2"]) } }
func _mapRemoveAll(_ m: V, _ keys: V) -> V { rtItems(keys).reduce(m) { _mapRemove($0, $1) } }
func _mapEq(_ a: V, _ b: V) -> V {
    let ae = rtItems(a["entries"]), be = rtItems(b["entries"])
    if ae.count != be.count { return .vBool(false) }
    for e in ae {
        let i = _mapFind(b, e["k"])
        if i < 0 || !rtEq(be[i]["v"], e["v"]) { return .vBool(false) }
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
    rtObj(["_cls": .vStr("Task"), "run": rtClosure({ _, args in try run(rtArg(rtItems(args), 0)) }, rtArr(keep))])
}
func RtCb(_ keep: [V], _ f: @escaping (V, V) throws -> V) -> V {
    rtClosure({ _, args in let a = rtItems(args); return try f(rtArg(a, 0), rtArg(a, 1)) }, rtArr(keep))
}
func rtThunk(_ keep: [V], _ f: @escaping () throws -> V) -> V { rtClosure({ _, _ in try f() }, rtArr(keep)) }
func rtB(_ v: V) -> Bool { if case .vBool(let b) = v { return b }; return false }
func rtCall(_ cb: V, _ ok: Bool, _ v: V) throws { _ = try RtInvoke(cb, rtArr([.vBool(ok), v])) }
/** The exception value of a thrown error, as the emitted `catch` sees it. */
func rtErrorValue(_ error: Error) -> V {
    if let e = error as? RtError { return e.v }
    return rtException("RuntimeException", "\(error)")
}
func RapidTask_run(_ t: V, _ cb: V) throws -> V {
    if case .vNull = t { try rtCall(cb, true, .vNull); return .vNull }
    if rtS(t["_cls"]) == "Completable" {
        if rtB(t["done"]) { try rtCall(cb, rtB(t["ok"]), t["value"]) }
        else if case .vArr(let ws) = t["waiters"] { ws.items.append(cb) }
        return .vNull
    }
    _ = try RtInvoke(t["run"], rtArr([cb]))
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
    rtObj(["_cls": .vStr("Completable"), "done": .vBool(false), "ok": .vBool(false), "value": .vNull, "waiters": rtArr([])])
}
func RtTaskComplete(_ c: V, _ ok: Bool, _ v: V) throws -> V {
    if rtB(c["done"]) { return .vNull }
    c["done"] = .vBool(true); c["ok"] = .vBool(ok); c["value"] = v
    let ws = rtItems(c["waiters"])
    c["waiters"] = rtArr([])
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
            do { r = try RtInvoke(f, rtArr([v])) } catch { try rtCall(cb, false, rtErrorValue(error)); return .vNull }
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
            do { nt = try RtInvoke(f, rtArr([v])) } catch { try rtCall(cb, false, rtErrorValue(error)); return .vNull }
            return try RapidTask_run(nt, cb)
        })
    }
}
func RapidTask_handleError(_ t: V, _ f: V) -> V {
    RtTask([t, f]) { cb in
        try RapidTask_run(t, RtCb([f, cb]) { ok, v in
            if rtB(ok) { try rtCall(cb, true, v); return .vNull }
            let nt: V
            do { nt = try RtInvoke(f, rtArr([v])) } catch { try rtCall(cb, false, rtErrorValue(error)); return .vNull }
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
        let state = rtObj(["fired": .vBool(false)])
        RtSetTimeout(ms, rtThunk([state, cb]) {
            if rtB(state["fired"]) { return .vNull }
            state["fired"] = .vBool(true)
            try rtCall(cb, false, rtException("TimeoutException", "Task timed out after \(Int(ms)) ms"))
            return .vNull
        })
        return try RapidTask_run(t, RtCb([state, cb]) { ok, v in
            if rtB(state["fired"]) { return .vNull }
            state["fired"] = .vBool(true)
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
    let box = rtObj(["done": .vBool(false), "ok": .vBool(false), "v": .vNull])
    _ = try RapidTask_run(t, RtCb([box]) { ok, v in
        box["done"] = .vBool(true); box["ok"] = ok; box["v"] = v
        return .vNull
    })
    if !rtB(box["done"]) {
        try RtThrow(rtException("IllegalStateException", "Task.sync: the task did not complete at once (one thread)"))
    }
    if !rtB(box["ok"]) { try RtThrow(box["v"]) }
    return box["v"]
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
    static var next = 0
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
    do { _ = try RtInvoke(cb, rtArr([])) }
    catch { RtReportError(place(), error) }
}

/** A closure of the program's said for a person reading a report: the class whose code made it (its env's `self`)
  * and the names it holds, or, for one of the runtime's (RtCb, rtThunk), the closures it keeps, `depth` deep. An
  * object the collector cleared says so: it has no fields left. */
func RtDescribe(_ v: V, _ depth: Int) -> String {
    guard case .vObj(let o) = v else { return rtKindName(v) }
    if o.fields.isEmpty { return "an object the collector cleared" }
    guard rtIsFn(v) else {
        if case .vStr(let c) = v["_cls"] { return "a " + c }
        return "an object"
    }
    switch v["env"] {
    case .vObj(let env):
        let me = env.fields["self"] ?? .vNull
        var owner = "an object"
        if case .vStr(let c) = me["_cls"] { owner = c } else if case .vNull = me { owner = "no object" }
        let names = env.fields.keys.filter { $0 != "self" }.sorted()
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
    if case .vObj = v, case .vFn = v["fn"] { return true }
    return false
}

/** What the platform side holds for the program between its calls into it: a closure a timer, an observer or a view
  * keeps to call later. The cycle collector sees only what the program's own objects reach, so each is a root
  * (`RtHeld.roots`) until it is let go, or its fields would be cleared under it and the call later find nothing. */
enum RtHeld {
    static var values: [Int: V] = [:]
    static var next = 0
    /** More roots, asked for at each collection: a view's handlers, kept with the view and gone with it. */
    static var providers: [() -> [V]] = []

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
    static var hook: V = .vNull
    static var seen = 0
    static var reporting = false
}

/** `error`, thrown out of `place` (a key, a frame, a timer, a task) with nothing to catch it: written to the console
  * as `[error] in <place>: <class>: <message>` and handed to the app's hook as the message and a stack, which here is
  * where it was thrown out of, the Swift runtime having no Scala stack to give. A throw from the hook itself is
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
    RtReportProblem(place, message, "thrown in " + place + ", and nothing caught it")
}

/** A problem with its message and stack as they are: written and told, as RtReportError does. */
func RtReportProblem(_ place: String, _ message: String, _ stack: String) {
    RtErrors.seen += 1
    print("[error] in " + place + ": " + message)
    if !rtIsFn(RtErrors.hook) || RtErrors.reporting { return }
    RtErrors.reporting = true
    do { _ = try RtInvoke(RtErrors.hook, rtArr([.vStr(message), .vStr(stack)])) }
    catch { print("[error] the error hook failed too: " + rtS(_getMessage(rtErrorValue(error)))) }
    RtErrors.reporting = false
}

/** Call `f`, a closure of the program's, from the platform (`place`: a key, a frame, a timer…): what it throws is
  * reported (RtReportError) and null answered, never swallowed. */
@discardableResult
func RtGuard(_ place: String, _ f: V, _ args: [V]) -> V {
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
    guard let any = try? JSONSerialization.jsonObject(with: Data(body.utf8), options: [.fragmentsAllowed]) else {
        return try RtThrow(rtException("RuntimeException", "not JSON: " + String(body.prefix(80))))
    }
    return rtFromJsonAny(any)
}
func rtFromJsonAny(_ any: Any) -> V {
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
    for p in rtItems(pairs) { fields[rtS(p["_1"])] = p["_2"] }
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
func _rw(_ name: V) -> V { rtObj(["_cls": .vStr("RW"), "name": name]) }
func _rwGen(_ cls: V, _ keys: V, _ slots: V, _ rws: V, _ ctor: V, _ defs: V = .vNull, _ has: V = .vNull) -> V {
    rtObj(["_cls": .vStr("RW"), "kind": .vStr("case"), "cls": cls, "keys": keys, "slots": slots, "rws": rws, "ctor": ctor,
           "defs": defs, "has": has])
}
func _rwOpt(_ inner: V) -> V { rtObj(["_cls": .vStr("RW"), "kind": .vStr("opt"), "inner": inner]) }
func _rwList(_ inner: V) -> V { rtObj(["_cls": .vStr("RW"), "kind": .vStr("list"), "inner": inner]) }
func _rwSet(_ inner: V) -> V { rtObj(["_cls": .vStr("RW"), "kind": .vStr("set"), "inner": inner]) }
func _rwMap(_ inner: V) -> V { rtObj(["_cls": .vStr("RW"), "kind": .vStr("map"), "inner": inner]) }
func _rwMapKV(_ key: V, _ inner: V) -> V { rtObj(["_cls": .vStr("RW"), "kind": .vStr("mapkv"), "key": key, "inner": inner]) }
/// Values by their names: an enum's (`Priority.High`, read too by its case alone, any case), or RW.enumeration's
/// (`names` an array, or its `asString` to name each value by), read in any case unless `caseSensitive`.
func _rwNamed(_ values: V, _ names: V, _ mode: V, _ caseSensitive: V) throws -> V {
    var named = names
    if case .vArr = names {} else { named = rtArr(try rtItems(values).map { try RtInvoke(names, rtArr([$0])) }) }
    return rtObj(["_cls": .vStr("RW"), "kind": .vStr("named"), "values": values, "names": named, "mode": mode,
                  "cs": caseSensitive])
}
func _rwVia(_ w: V, _ r: V) -> V { rtObj(["_cls": .vStr("RW"), "kind": .vStr("via"), "w": w, "r": r]) }
func _rwStatic(_ value: V) -> V { rtObj(["_cls": .vStr("RW"), "kind": .vStr("static"), "value": value]) }
/// A sealed trait's cases, or RW.poly's: each by its wire name, the leaf an older wire form names it by ("" for
/// none), what tells its values (its class's `_cls`, or the singleton itself), its codec, and whether that codec is
/// polymorphic itself and reads the whole object; `wrap` puts a case written as other than an object under `value`
/// (RW.gen's), where RW.poly's writes the `type` alone.
func _rwPoly(_ field: V, _ wires: V, _ leaves: V, _ tags: V, _ rws: V, _ nested: V, _ wrap: V) -> V {
    rtObj(["_cls": .vStr("RW"), "kind": .vStr("poly"), "field": field, "wires": wires, "leaves": leaves, "tags": tags,
           "rws": rws, "nested": nested, "wrap": wrap])
}
func _rwNone(_ what: V) -> V { rtObj(["_cls": .vStr("RW"), "kind": .vStr("none"), "what": what]) }
func rwThrow(_ message: String) throws -> V { try RtThrow(rtException("RuntimeException", message)) }
/// JSON → value
func _rwRead(_ rw: V, _ j: V) throws -> V {
    guard case .vObj = rw, case .vStr(let kind) = rw["kind"] else { return j }
    if case .vNull = j { return j }
    switch kind {
    case "opt": return try _rwRead(rw["inner"], j)
    case "list": return rtArr(try rtItems(j).map { try _rwRead(rw["inner"], $0) })
    case "set": return _distinct(rtArr(try rtItems(j).map { try _rwRead(rw["inner"], $0) }))
    case "map":
        var m = _mapEmpty()
        if case .vObj(let o) = j { for (k, x) in o.fields { m = _mapPut(m, .vStr(k), try _rwRead(rw["inner"], x)) } }
        return m
    case "mapkv":
        var m = _mapEmpty()
        for e in rtItems(j) { m = _mapPut(m, try _rwRead(rw["key"], e["key"]), try _rwRead(rw["inner"], e["value"])) }
        return m
    case "named": return try rwNamedRead(rw, j)
    case "poly": return try rwPolyRead(rw, j)
    case "via": return try RtInvoke(rw["r"], rtArr([j]))
    case "static": return rw["value"]
    case "none": return try rwThrow("no codec for " + rtS(rw["what"]) + " on this device")
    default:
        let keys = rtItems(rw["keys"]), slots = rtItems(rw["slots"]), rws = rtItems(rw["rws"])
        let defs = rtItems(rw["defs"]), has = rtItems(rw["has"])
        var args: [V] = []
        for i in keys.indices {
            let key = rtS(keys[i])
            // a field the JSON leaves out, or sends as null, takes the case class's default, where it has one
            var missing = true
            if case .vObj(let o) = j, let x = o.find(key) { if case .vNull = x {} else { missing = false } }
            if missing && i < has.count && has[i].rtTrue { args.append(defs[i]) }
            else { args.append(try _rwRead(rws[i], j[key])) }
        }
        if case .vFn(let f) = rw["ctor"] { return try f.call(args) }
        let o = rtObj(["_cls": rw["cls"], "_fields": rw["slots"]])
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
    let names = rtItems(rw["names"]).map(rtS), values = rtItems(rw["values"])
    let isEnum = rtS(rw["mode"]) == "enum", cs = rw["cs"].rtTrue
    // the name as written (an enum's exactly), then the last part of it alone (an enum's in any case)
    if let i = names.firstIndex(where: { rwSame($0, name, isEnum || cs) }) { return values[i] }
    let leaves = names.indices.filter { rwSame(rwLeaf(names[$0]), name, !isEnum && cs) }
    if leaves.count > 1 { return try rwThrow("ambiguous enumeration value '\(name)'") }
    guard let i = leaves.first else { return try rwThrow("unknown enumeration value '\(name)'") }
    return values[i]
}
func rwPolyRead(_ rw: V, _ j: V) throws -> V {
    guard case .vObj(let o) = j else { return try rwThrow("expected a JSON object for a polymorphic type, got " + rtS(_jsonFormat(j))) }
    let field = rtS(rw["field"])
    guard case .vStr(let t) = j[field] else {
        return try rwThrow("missing or invalid '\(field)' field in JSON for a polymorphic type")
    }
    let wires = rtItems(rw["wires"]).map(rtS), leaves = rtItems(rw["leaves"]).map(rtS)
    var found = wires.firstIndex(of: t)
    if found == nil {
        // an older wire form: the case's name alone, in any case, where it names one case
        let matches = leaves.indices.filter { leaves[$0] != "" && leaves[$0] == t.lowercased() }
        if matches.count > 1 { return try rwThrow("ambiguous legacy discriminator '\(t)'") }
        found = matches.first
    }
    guard let i = found else { return try rwThrow("unknown type discriminator: \(t)") }
    let codec = rtItems(rw["rws"])[i]
    if rtItems(rw["nested"])[i].rtTrue { return try _rwRead(codec, j) }
    var fields = o.fields
    fields[field] = nil
    return try _rwRead(codec, rtBag(fields))
}
/// value → JSON
func _rwWrite(_ rw: V, _ v: V) throws -> V {
    guard case .vObj = rw, case .vStr(let kind) = rw["kind"] else { return v }
    if case .vNull = v { return v }
    switch kind {
    case "opt": return try _rwWrite(rw["inner"], v)
    case "list", "set": return rtArr(try rtItems(v).map { try _rwWrite(rw["inner"], $0) })
    case "map":
        var fields: [String: V] = [:]
        for t in rtItems(_mapToList(v)) { fields[rtS(t["_1"])] = try _rwWrite(rw["inner"], t["_2"]) }
        return rtBag(fields)
    case "mapkv":
        return rtArr(try rtItems(_mapToList(v)).map {
            rtObj(["key": try _rwWrite(rw["key"], $0["_1"]), "value": try _rwWrite(rw["inner"], $0["_2"])])
        })
    case "named":
        let values = rtItems(rw["values"])
        if let i = values.firstIndex(where: { rtEq($0, v) }) { return rtItems(rw["names"])[i] }
        return try rwThrow("no name for " + rtS(v))
    case "poly": return try rwPolyWrite(rw, v)
    case "via": return try RtInvoke(rw["w"], rtArr([v]))
    case "static": return rtBag([:])
    case "none": return try rwThrow("no codec for " + rtS(rw["what"]) + " on this device")
    default:
        let keys = rtItems(rw["keys"]), slots = rtItems(rw["slots"]), rws = rtItems(rw["rws"])
        var fields: [String: V] = [:]
        for i in keys.indices { fields[rtS(keys[i])] = try _rwWrite(rws[i], v[rtS(slots[i])]) }
        return rtBag(fields)
    }
}
func rwPolyWrite(_ rw: V, _ v: V) throws -> V {
    let tags = rtItems(rw["tags"])
    let found = tags.firstIndex(where: { tag in
        switch tag {
        case .vStr(let cls): return rtS(v["_cls"]) == cls
        case .vNull: return false
        default: return rtEq(v, tag)
        }
    })
    guard let i = found else { return try rwThrow("unknown subtype: " + rtS(v)) }
    let field = rtS(rw["field"]), wire = rtItems(rw["wires"])[i]
    let j = try _rwWrite(rtItems(rw["rws"])[i], v)
    if case .vObj = j {
        j[field] = wire
        return j
    }
    var fields: [String: V] = [field: wire]
    if rw["wrap"].rtTrue { fields["value"] = j }
    return rtBag(fields)
}
/// A Scala 3 enum's simple case: one singleton per (enum, case), named by `toString`, ordered by `ordinal`.
func RtEnum(_ cls: V, _ name: V, _ ordinal: V) -> V {
    let key = "__enum_" + rtS(cls) + "_" + rtS(name)
    if case .vObj = ga[key] { return ga[key] }
    let e = rtObj(["_cls": cls, "_enum": name, "ordinal": ordinal, "toString": rtFn { (s: V) in s["_enum"] }])
    ga[key] = e
    return e
}
/// A case of an enum with members (`<Enum>__cases()`): an RtEnum given the enum's slots (its own toString among them,
/// where it has one), put with the cases made before it; its `__init` runs on it next.
func RtEnumOf(_ cs: V, _ vt: V, _ cls: V, _ name: V, _ ordinal: V) -> V {
    guard case .vObj(let t) = vt, let c = t.cls else { return RtEnum(cls, name, ordinal) }
    let e = rtNewOf(c)
    e["_enum"] = name
    e["ordinal"] = ordinal
    if !t.has(Names.id("toString")) { e["toString"] = rtFn { (s: V) in s["_enum"] } }
    if case .vArr(let a) = cs { a.items.append(e) }
    return e
}
/// An enum with members' `values`: its cases, in an array of their own.
func _enumValues(_ cs: V) -> V { rtArr(rtItems(cs)) }
/// An Ordered value of the program's compared with another by its `compare` (`a < b` is `_ordCompare(a, b) < 0`).
func _ordCompare(_ a: V, _ b: V) throws -> V { try a["compare"](a, b) }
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
    if let e = rtItems(values).first(where: { rtS($0["_enum"]) == rtS(name) }) { return e }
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

// MARK: - java.lang.Object: `new Object` is a lock (a synchronized block is just the block), so any distinct value does

func Object_new() -> V { rtObj(["_cls": .vStr("Object")]) }

// MARK: - java.util.concurrent.ConcurrentHashMap, AtomicLong / AtomicInteger, UUID, System, scribe

func ConcurrentHashMap_new() -> V { rtObj(["_cls": .vStr("ConcurrentHashMap"), "m": rtBag([:])]) }
func ConcurrentHashMap_put(_ s: V, _ k: V, _ v: V) -> V { let m = s["m"]; let old = m[rtS(k)]; m[rtS(k)] = v; return old }
func ConcurrentHashMap_get(_ s: V, _ k: V) -> V { s["m"][rtS(k)] }
func ConcurrentHashMap_remove(_ s: V, _ k: V) -> V {
    let m = s["m"]; let old = m[rtS(k)]
    if case .vObj(let o) = m { o.remove(rtS(k)) }
    return old
}
func ConcurrentHashMap_getOrDefault(_ s: V, _ k: V, _ d: V) -> V { rtHas(s["m"], rtS(k)) ? s["m"][rtS(k)] : d }
func ConcurrentHashMap_containsKey(_ s: V, _ k: V) -> V { .vBool(rtHas(s["m"], rtS(k))) }
func ConcurrentHashMap_computeIfAbsent(_ s: V, _ k: V, _ f: V) throws -> V {
    let m = s["m"]
    if rtHas(m, rtS(k)) { return m[rtS(k)] }
    let v = try RtInvoke(f, rtArr([k]))
    m[rtS(k)] = v
    return v
}
func ConcurrentHashMap_values(_ s: V) -> V { if case .vObj(let o) = s["m"] { return rtArr(Array(o.fields.values)) }; return rtArr([]) }
func ConcurrentHashMap_size(_ s: V) -> V { if case .vObj(let o) = s["m"] { return .vInt(o.fields.count) }; return .vInt(0) }
func ConcurrentHashMap_isEmpty(_ s: V) -> V { if case .vObj(let o) = s["m"] { return .vBool(o.fields.isEmpty) }; return .vBool(true) }
func ConcurrentHashMap_clear(_ s: V) -> V { if case .vObj(let o) = s["m"] { o.clear() }; return .vNull }
func ConcurrentHashMap_forEach(_ s: V, _ f: V) throws -> V {
    if case .vObj(let o) = s["m"] { for (k, v) in o.fields { _ = try RtInvoke(f, rtArr([.vStr(k), v])) } }
    return .vNull
}
func ConcurrentLinkedQueue_new() -> V { rtObj(["_cls": .vStr("ConcurrentLinkedQueue"), "items": rtArr([])]) }
func ConcurrentLinkedQueue_add(_ s: V, _ x: V) -> V { if case .vArr(let a) = s["items"] { a.items.append(x) }; return .vBool(true) }
func ConcurrentLinkedQueue_offer(_ s: V, _ x: V) -> V { ConcurrentLinkedQueue_add(s, x) }
func ConcurrentLinkedQueue_poll(_ s: V) -> V {
    if case .vArr(let a) = s["items"], !a.items.isEmpty { return a.items.removeFirst() }
    return .vNull
}
func ConcurrentLinkedQueue_peek(_ s: V) -> V { rtItems(s["items"]).first ?? .vNull }
func ConcurrentLinkedQueue_isEmpty(_ s: V) -> V { .vBool(rtItems(s["items"]).isEmpty) }
func ConcurrentLinkedQueue_size(_ s: V) -> V { .vInt(rtItems(s["items"]).count) }
func ConcurrentLinkedQueue_clear(_ s: V) -> V { if case .vArr(let a) = s["items"] { a.items.removeAll() }; return .vNull }
func AtomicLong_new(_ v: V = .vInt(0)) -> V { rtObj(["_cls": .vStr("AtomicLong"), "value": v]) }
func AtomicInteger_new(_ v: V = .vInt(0)) -> V { rtObj(["_cls": .vStr("AtomicInteger"), "value": v]) }
func AtomicLong_get(_ s: V) -> V { s["value"] }
func AtomicLong_set(_ s: V, _ v: V) -> V { s["value"] = v; return .vNull }
func AtomicLong_incrementAndGet(_ s: V) -> V { s["value"] = s["value"] + .vInt(1); return s["value"] }
func AtomicLong_decrementAndGet(_ s: V) -> V { s["value"] = s["value"] - .vInt(1); return s["value"] }
func AtomicLong_getAndIncrement(_ s: V) -> V { let old = s["value"]; s["value"] = old + .vInt(1); return old }
func AtomicLong_addAndGet(_ s: V, _ d: V) -> V { s["value"] = s["value"] + d; return s["value"] }
func AtomicLong_compareAndSet(_ s: V, _ expect: V, _ update: V) -> V {
    if rtPrimEq(s["value"], expect) { s["value"] = update; return .vBool(true) }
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
    if case .vObj = e, rtHas(e, "message") { return e["message"] }
    return _str(e)
}
func _clsName(_ x: V) -> V {
    if case .vObj = x, rtHas(x, "_name") { return _str(x["_name"]) }
    if case .vObj = x, rtHas(x, "_cls") { return _str(x["_cls"]) }
    return .vStr(rtKindName(x))
}
// x.getClass, for comparing: its class's name (not a case object's own, which _clsName gives), else its kind
func _clsOf(_ x: V) -> V {
    if case .vObj = x, rtHas(x, "_cls") { return _str(x["_cls"]) }
    return .vStr(rtKindName(x))
}
func _regex(_ pattern: V) -> V { .vRef(try! NSRegularExpression(pattern: rtS(pattern))) }
/// A Regex's first match in a String, as its groups (the whole match first), or None.
func _regexFirstMatch(_ re: V, _ s: V) -> V {
    guard case .vRef(let r) = re, let rx = r as? NSRegularExpression else { return .vNull }
    let str = rtS(s), ns = str as NSString
    guard let m = rx.firstMatch(in: str, range: NSRange(location: 0, length: ns.length)) else { return .vNull }
    let groups: [V] = (0..<m.numberOfRanges).map { i in
        let g = m.range(at: i)
        return g.location == NSNotFound ? .vNull : .vStr(ns.substring(with: g))
    }
    return rtObj(["_cls": .vStr("Match"), "groups": rtArr(groups)])
}
func _matchGroup(_ m: V, _ i: V) -> V { m["groups"][i] }
func _strMatches(_ s: V, _ p: V) -> V { .vBool(rtS(s).range(of: "^(?:" + rtS(p) + ")$", options: .regularExpression) != nil) }

// MARK: - java.util.concurrent.atomic.AtomicBoolean, java.lang.ThreadLocal (one thread)

func AtomicBoolean_new(_ v: V = .vBool(false)) -> V { rtObj(["_cls": .vStr("AtomicBoolean"), "value": v]) }
func AtomicBoolean_get(_ s: V) -> V { s["value"] }
func AtomicBoolean_set(_ s: V, _ v: V) -> V { s["value"] = v; return .vNull }
func AtomicBoolean_compareAndSet(_ s: V, _ expect: V, _ update: V) -> V {
    if rtPrimEq(s["value"], expect) { s["value"] = update; return .vBool(true) }
    return .vBool(false)
}

@discardableResult
func ThreadLocal__install(_ s: V) -> V { s["initialValue"] = rtFn(ThreadLocal_initialValue); return .vNull }
@discardableResult
func ThreadLocal_init(_ s: V) -> V { s["__tlSet"] = .vBool(false); s["__tlValue"] = .vNull; return .vNull }
func ThreadLocal_new() -> V {
    let s = rtNew("ThreadLocal")
    ThreadLocal__install(s)
    ThreadLocal_init(s)
    return s
}
func ThreadLocal_initialValue(_ s: V) -> V { .vNull }
func ThreadLocal_get(_ s: V) throws -> V {
    if !s["__tlSet"].rtTrue {
        s["__tlValue"] = try s["initialValue"](s)
        s["__tlSet"] = .vBool(true)
    }
    return s["__tlValue"]
}
func ThreadLocal_set(_ s: V, _ v: V) -> V { s["__tlValue"] = v; s["__tlSet"] = .vBool(true); return .vNull }
func ThreadLocal_remove(_ s: V) -> V { s["__tlSet"] = .vBool(false); s["__tlValue"] = .vNull; return .vNull }

// MARK: - scala.concurrent Promise / Future (callback-completed, one thread)

func Promise_new() -> V {
    rtObj(["_cls": .vStr("Promise"), "done": .vBool(false), "value": .vNull, "callbacks": rtArr([])])
}
func _promiseSuccess(_ p: V, _ v: V) throws -> V {
    if p["done"].rtTrue { try RtThrow(rtException("IllegalStateException", "Promise already completed.")) }
    p["done"] = .vBool(true)
    p["value"] = v
    let callbacks = rtItems(p["callbacks"])
    p["callbacks"] = rtArr([])
    for cb in callbacks { _ = try RtInvoke(cb, rtArr([v])) }
    return p
}
func _futureOnSuccess(_ f: V, _ cb: V) throws -> V {
    if f["done"].rtTrue { _ = try RtInvoke(cb, rtArr([f["value"]])) }
    else { f["callbacks"] = _append(f["callbacks"], cb) }
    return .vNull
}
func _futureMap(_ f: V, _ fn: V) throws -> V {
    let r = Promise_new()
    _ = try _futureOnSuccess(f, rtClosure({ env, args in try _promiseSuccess(env["r"], try RtInvoke(env["fn"], rtArr([args[.vInt(0)]]))) },
                                          rtObj(["r": r, "fn": fn])))
    return r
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
                for f in a.items {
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
    var garbage: [Obj] = []
    var o = Rt.sentinel.next
    while o !== Rt.sentinel {
        if o.mark != epoch { garbage.append(o) }
        o = o.next
    }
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
    let hay = Array(rtS(s).utf16), needle = Array(rtCharOrString(x).utf16)
    let start = max(0, Int(rtDouble(from)))
    if start > hay.count { return .vInt(needle.isEmpty ? hay.count : -1) }
    if needle.isEmpty { return .vInt(start) }
    if needle.count > hay.count - start { return .vInt(-1) }
    for i in start...(hay.count - needle.count) where Array(hay[i..<(i + needle.count)]) == needle { return .vInt(i) }
    return .vInt(-1)
}
func _strLastIndexFrom(_ s: V, _ x: V, _ from: V) -> V {
    let hay = Array(rtS(s).utf16), needle = Array(rtCharOrString(x).utf16)
    let start = min(Int(rtDouble(from)), hay.count - needle.count)
    if start < 0 { return .vInt(-1) }
    for i in stride(from: start, through: 0, by: -1) where Array(hay[i..<(i + needle.count)]) == needle {
        return .vInt(i)
    }
    return .vInt(-1)
}
func _strIndexOf(_ s: V, _ x: V) -> V { rtIndexOf(s, x) }
func _strLastIndexOf(_ s: V, _ x: V) -> V { rtLastIndexOf(s, x) }
/// A String's leading characters while a test holds (`takeWhile`, `keeping`), or what follows them (`dropWhile`).
func _strTakeWhile(_ s: V, _ cl: V, _ keeping: Bool) throws -> V {
    let cs = rtChars(s)
    var at = cs.count
    for (i, c) in cs.enumerated() where !(try RtInvoke(cl, rtArr([c])).rtTrue) { at = i; break }
    return .vStr((keeping ? cs[..<at] : cs[at...]).map(rtS).joined())
}
/// A String's characters that pass a test (`filter`, keep) or fail it (`filterNot`).
func _strFilter(_ s: V, _ cl: V, _ keep: Bool) throws -> V {
    .vStr(try rtChars(s).filter { try RtInvoke(cl, rtArr([$0])).rtTrue == keep }.map(rtS).joined())
}
/// A String reversed, a String still (`s.reverse`).
func _strReverse(_ s: V) -> V { .vStr(String(rtS(s).reversed())) }
func _strCapitalize(_ s: V) -> V {
    let t = rtS(s)
    guard let first = t.first else { return .vStr("") }
    return .vStr(String(first).uppercased() + t.dropFirst())
}
func _strCompare(_ s: V, _ o: V) -> V { .vInt(rtCompare(_str(s), _str(o))) }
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
    rtArr(try (0..<max(0, Int(rtDouble(n)))).map { try RtInvoke(cl, rtArr([.vInt($0)])) })
}
func _fill(_ n: V, _ thunk: V) throws -> V { rtArr(try (0..<max(0, Int(rtDouble(n)))).map { _ in try RtForce(thunk) }) }
/// `Iterator.iterate(z)(f).takeWhile(p)`, made whole.
func _iterateWhile(_ z: V, _ f: V, _ p: V) throws -> V {
    var xs: [V] = []
    var x = z
    while try RtInvoke(p, rtArr([x])).rtTrue {
        xs.append(x)
        x = try RtInvoke(f, rtArr([x]))
    }
    return rtArr(xs)
}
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
func _liftCall(_ env: V, _ args: V) throws -> V { _lift(env["xs"], args[V.vInt(0)]) }
func _seqAsFnCall(_ env: V, _ args: V) throws -> V { env["xs"][args[V.vInt(0)]] }
func _mapAsFnCall(_ env: V, _ args: V) throws -> V { _mapGet(env["m"], args[V.vInt(0)]) }
func _setAsFnCall(_ env: V, _ args: V) throws -> V { _setHas(env["s"], args[V.vInt(0)]) }
/// A collection's elements, a String's its characters.
func rtSeqItems(_ xs: V) -> [V] { if case .vStr = xs { return rtChars(xs) }; return rtItems(xs) }
func _flatten(_ xs: V) -> V {
    var r: [V] = []
    for e in rtItems(xs) {
        if case .vArr(let a) = e { r.append(contentsOf: a.items) } else if case .vNull = e {} else { r.append(e) }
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
    for (i, x) in items.enumerated() where !(try RtInvoke(cl, rtArr([x])).rtTrue) { at = i; break }
    return rtArr(Array(keeping ? items[..<at] : items[at...]))
}
func _arrIndexWhereFrom(_ xs: V, _ cl: V, _ from: V) throws -> V {
    let items = rtSeqItems(xs)
    var i = max(0, Int(rtDouble(from)))
    while i < items.count {
        if try RtInvoke(cl, rtArr([items[i]])).rtTrue { return .vInt(i) }
        i += 1
    }
    return .vInt(-1)
}
func _arrLastIndexWhere(_ xs: V, _ cl: V) throws -> V {
    let items = rtSeqItems(xs)
    for i in stride(from: items.count - 1, through: 0, by: -1) where try RtInvoke(cl, rtArr([items[i]])).rtTrue {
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
    for x in rtSeqItems(xs) { if try RtInvoke(cl, rtArr([x])).rtTrue { yes.append(x) } else { no.append(x) } }
    return Tuple2(rtArr(yes), rtArr(no))
}
func _reduce(_ xs: V, _ op: V) throws -> V {
    let items = rtItems(xs)
    guard var acc = items.first else {
        return try RtThrow(rtException("UnsupportedOperationException", "empty.reduceLeft"))
    }
    for x in items.dropFirst() { acc = try RtInvoke(op, rtArr([acc, x])) }
    return acc
}
/// `sortWith(lt)`, stable as Scala's.
func _sortWith(_ xs: V, _ lt: V) throws -> V {
    rtArr(try rtStableSort(rtItems(xs)) { try RtInvoke(lt, rtArr([$0, $1])).rtTrue })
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
func RtIsA(_ v: V, _ tag: V) -> V {
    switch v {
    case .vNull, .vStr, .vInt, .vDbl, .vBool: return .vBool(false)
    case .vObj:
        guard case .vObj(let o) = v else { return .vBool(true) }
        if let known = o.cls?._withUnsafeGuaranteedRef({ $0.isA(rtS(tag)) }) { return .vBool(known) }
        guard case .vStr(let s) = v["_isa"] else { return .vBool(true) }
        return .vBool(s.contains(rtS(tag)))
    default: return .vBool(true)
    }
}
/// `x.isInstanceOf[T]` and `case x: T` for one of Scala's own: "s" a String (or a Char, a one-character string here),
/// "i" a whole number, "d" a fraction, "b" a Boolean, "" anything but null.
func RtTypeIs(_ v: V, _ kind: V) -> V {
    let k = rtS(kind)
    switch v {
    case .vNull: return .vBool(false)
    case .vStr: return .vBool(k == "" || k == "s")
    case .vBool: return .vBool(k == "" || k == "b")
    case .vInt: return .vBool(k == "" || k == "i")
    case .vDbl: return .vBool(k == "" || k == "d")
    default: return .vBool(k == "")
    }
}
/// `x.asInstanceOf[T]` for a class or trait of the program's own: x where it is one (or null), else a
/// ClassCastException, as the JVM throws.
func RtCast(_ v: V, _ tag: V) throws -> V {
    if case .vNull = v { return v }
    if RtIsA(v, tag).rtTrue { return v }
    let t = rtS(tag)
    let cls: String
    if case .vStr(let c) = v["_cls"] { cls = "class " + c } else { cls = "a " + rtKindName(v) }
    return try RtThrow(rtException("ClassCastException",
        cls + " cannot be cast to class " + String(t.dropFirst().dropLast())))
}
func Tuple5(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull, _ d: V = .vNull, _ e: V = .vNull) -> V {
    rtObj(["_1": a, "_2": b, "_3": c, "_4": d, "_5": e])
}
func Tuple6(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull, _ d: V = .vNull, _ e: V = .vNull, _ f: V = .vNull) -> V {
    rtObj(["_1": a, "_2": b, "_3": c, "_4": d, "_5": e, "_6": f])
}
func Tuple7(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull, _ d: V = .vNull, _ e: V = .vNull, _ f: V = .vNull, _ g: V = .vNull) -> V {
    rtObj(["_1": a, "_2": b, "_3": c, "_4": d, "_5": e, "_6": f, "_7": g])
}
func Tuple8(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull, _ d: V = .vNull, _ e: V = .vNull, _ f: V = .vNull, _ g: V = .vNull, _ h: V = .vNull) -> V {
    rtObj(["_1": a, "_2": b, "_3": c, "_4": d, "_5": e, "_6": f, "_7": g, "_8": h])
}
func Tuple9(_ a: V = .vNull, _ b: V = .vNull, _ c: V = .vNull, _ d: V = .vNull, _ e: V = .vNull, _ f: V = .vNull, _ g: V = .vNull, _ h: V = .vNull, _ i: V = .vNull) -> V {
    rtObj(["_1": a, "_2": b, "_3": c, "_4": d, "_5": e, "_6": f, "_7": g, "_8": h, "_9": i])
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
