// everyui — the collections of Scala and Java that change in place (scala.collection.mutable, java.util), their builders,
// and iterators, for Scala emitted by everyui's compiler. ScalaRuntime.swift has the ones that do not change.
//
// They are kept as those are, so that whatever reads a List, a Set or a Map reads these as well: a buffer, a queue, a
// stack, a builder and a set are an array (`.vArr`), a map its entries (`_map`, `entries`), each changed where it
// stands, so that two names for one see the same change. What is taken from one to keep (`toList`, `result()`, `toMap`)
// is made anew; it shares the items until either changes, as Swift's arrays do.
//
// A map or a set of more than a few is looked in by hash (`RtTable`), never item by item. An entry is never changed, only
// put in another's place: a map made from this one's entries keeps the ones it was made with.
//
// An iterator is worked out as it is read, as Scala's is: `Iterator.from(1)` has no end.

import Foundation

/// The names of what is in a map and an iterator, by their numbers.
enum Mut {
    static let entries = Name(Names.id("entries"))
    static let k = Name(Names.id("k"))
    static let v = Name(Names.id("v"))
    static let index = Name(Names.id("_index"))
    static let iter = Name(Names.id("_it"))
    static let owner = Name(Names.id("owner"))
    static let last = Name(Names.id("last"))
    static let byEntry = Name(Names.id("byEntry"))
    static let entry = Shape.of([k.id, v.id])
    /// A map or a set of fewer is as soon gone through as hashed.
    static let few = 8
}

// MARK: - looking up by hash

/// A value as the key of a Swift dictionary: equal where Scala's `==` says so, or, for Java's identity maps (`same`),
/// where it is the very same.
struct RtKey: Hashable {
    let v: V
    let same: Bool
    init(_ v: V, _ same: Bool) {
        self.v = v
        self.same = same
    }
    static func == (a: RtKey, b: RtKey) -> Bool { a.same ? rtPrimEq(a.v, b.v) : rtEq(a.v, b.v) }
    func hash(into h: inout Hasher) {
        if same {
            if case .vObj(let o) = v {
                h.combine(ObjectIdentifier(o))
                return
            }
            if case .vArr(let a) = v {
                h.combine(ObjectIdentifier(a))
                return
            }
        }
        rtHash(v, &h)
    }
}

/// A value's hash, the same for any two that `rtEq` finds equal: a whole number is hashed as the fraction it equals, a
/// case class by its name and its fields, a map by its size alone (its entries may stand in any order).
func rtHash(_ v: V, _ h: inout Hasher) {
    switch v {
    case .vNull: h.combine(0)
    case .vBool(let b): h.combine(b)
    case .vInt(let i): h.combine(Double(i))
    case .vDbl(let d): h.combine(d)
    case .vStr(let s): h.combine(s)
    case .vFn(let f): h.combine(ObjectIdentifier(f))
    case .vRef(let r): h.combine(ObjectIdentifier(r))
    case .vArr(let a): h.combine(a.items.reduce(a.count) { $0 &+ rtHashOf($1) })
    case .vObj(let o): rtHashObj(o, &h)
    }
}
private func rtHashOf(_ v: V) -> Int {
    var h = Hasher()
    rtHash(v, &h)
    return h.finalize()
}
private func rtHashObj(_ o: Obj, _ h: inout Hasher) {
    if o.shape == Shape.pair && o.bag == nil && o.cls == nil {
        h.combine(2)
        rtHash(o.slots[0], &h)
        rtHash(o.slots[1], &h)
        return
    }
    let it = V.vObj(o)
    if o.has(Name.map.id) {
        h.combine(rtEntryItems(it).count)
        return
    }
    if let fields = o.look(Name.fields.id) {
        h.combine(rtS(it[Name.cls]))
        for f in rtItems(fields) { rtHash(it[rtS(f)], &h) }
        return
    }
    if o.has(Name.cls.id) || _rtHasFn(it) {
        h.combine(ObjectIdentifier(o))
        return
    }
    let all = o.fields
    h.combine(all.count)
    if all.keys.contains("_1") {
        for i in 1...all.count { rtHash(all["_\(i)"] ?? .vNull, &h) }
    }
}

/// Where each key of a map, or each item of a set, is among them. What is taken out moves all after it down one, so a key
/// is held with a number of its own, never given again, and those numbers stand in the order of the items: the place of
/// one is found among them by halves (at once, where nothing before it was ever taken out).
final class RtTable {
    private var at: [RtKey: Int]
    private var order: [Int]
    private var next: Int
    /// Keys are the same only where they are the very same object (java.util.IdentityHashMap).
    let same: Bool
    /// What is read goes last (java.util.LinkedHashMap, by order of access).
    let moves: Bool

    init(_ keys: [V], same: Bool = false, moves: Bool = false) {
        self.same = same
        self.moves = moves
        at = [RtKey: Int](minimumCapacity: keys.count * 2)
        order = Array(0..<keys.count)
        next = keys.count
        for (i, k) in keys.enumerated() {
            let key = RtKey(k, same)
            if at[key] == nil { at[key] = i }
        }
    }

    /// The place of `k`, or -1.
    func find(_ k: V) -> Int {
        guard let n = at[RtKey(k, same)] else { return -1 }
        return place(n)
    }
    private func place(_ n: Int) -> Int {
        if n < order.count && order[n] == n { return n }
        var low = 0, high = order.count - 1
        while low < high {
            let mid = (low + high) / 2
            if order[mid] < n { low = mid + 1 } else { high = mid }
        }
        return low
    }
    /// `k`, which is not in it, put last.
    func add(_ k: V) {
        at[RtKey(k, same)] = next
        order.append(next)
        next += 1
    }
    /// `k` taken out: the place it had, or -1.
    func remove(_ k: V) -> Int {
        guard let n = at.removeValue(forKey: RtKey(k, same)) else { return -1 }
        let i = place(n)
        order.remove(at: i)
        return i
    }
    func clear() {
        at = [:]
        order = []
        next = 0
    }
    /// One for `keys` that looks them up as this does.
    func made(_ keys: [V]) -> RtTable { RtTable(keys, same: same, moves: moves) }
}

// MARK: - maps

private func rtEntryList(_ m: V) -> Arr? {
    if case .vArr(let a) = m[Mut.entries] { return a }
    return nil
}
/// A map's entries, `{ k, v }` each, in the order their keys were first put.
func rtEntryItems(_ m: V) -> [V] { rtEntryList(m)?.items ?? [] }
@inline(__always) private func rtEntry(_ k: V, _ v: V) -> V { rtMake(Mut.entry, k, v) }

/// The table of a map that has been given one.
func rtMapTable(_ m: V) -> RtTable? {
    if case .vRef(let o) = m[Mut.index] { return o as? RtTable }
    return nil
}
/// The table of a map about to be looked in or changed, made where it has enough entries for one; in place of the index
/// an immutable map of them would have been given (`RtMapIndex`), which does not follow a change.
private func rtTableOf(_ m: V, _ a: Arr) -> RtTable? {
    if let t = rtMapTable(m) { return t }
    if a.count < Mut.few { return nil }
    let t = RtTable(a.items.map { $0[Mut.k] })
    m[Mut.index] = .vRef(t)
    return t
}
private func rtPlaceOf(_ k: V, _ a: Arr, _ t: RtTable?) -> Int {
    if let t = t { return t.find(k) }
    for i in 0..<a.count where rtEq(a.at(i)[Mut.k], k) { return i }
    return -1
}
/// The entry at `i` put last, in a map that keeps them by when each was read.
private func rtMoveLast(_ a: Arr, _ t: RtTable, _ i: Int) {
    let e = a.items.remove(at: i)
    _ = t.remove(e[Mut.k])
    t.add(e[Mut.k])
    a.items.append(e)
}
/// The entry of `k`, read: null where there is none.
private func rtRead(_ m: V, _ k: V) -> V {
    guard let a = rtEntryList(m) else { return .vNull }
    let t = rtTableOf(m, a)
    let i = rtPlaceOf(k, a, t)
    if i < 0 { return .vNull }
    let e = a.at(i)
    if let t = t, t.moves { rtMoveLast(a, t, i) }
    return e
}

/// A map of `pairs`, that can be changed; one with the entries of another; and Java's: keyed by identity, and in the
/// order its entries were last read.
func _mutMapOf(_ pairs: V) -> V { _mutAddAll(_mapEmpty(), pairs) }
func _mutMapCopy(_ m: V) -> V { rtObj(["_map": .vBool(true), "entries": rtArr(rtEntryItems(m))]) }
func _mutIdentityMap() -> V {
    rtObj(["_map": .vBool(true), "entries": rtArr([]), "_index": .vRef(RtTable([], same: true))])
}
func _mutAccessMap() -> V {
    rtObj(["_map": .vBool(true), "entries": rtArr([]), "_index": .vRef(RtTable([], moves: true))])
}

func _mutGet(_ m: V, _ k: V) -> V { rtRead(m, k)[Mut.v] }
/// `m(k)`, which throws where there is no such key.
func _mutApply(_ m: V, _ k: V) throws -> V {
    let e = rtRead(m, k)
    if rtNone(e) { return try RtThrow(rtException("NoSuchElementException", "key not found: " + rtS(k))) }
    return e[Mut.v]
}
func _mutHas(_ m: V, _ k: V) -> V {
    guard let a = rtEntryList(m) else { return .vBool(false) }
    return .vBool(rtPlaceOf(k, a, rtTableOf(m, a)) >= 0)
}
func _mutGetOr(_ m: V, _ k: V, _ d: V) -> V {
    let e = rtRead(m, k)
    return rtNone(e) ? d : e[Mut.v]
}
/// (the default worked out only where it is wanted)
func _mutGetOrThunk(_ m: V, _ k: V, _ d: V) throws -> V {
    let e = rtRead(m, k)
    return rtNone(e) ? try RtForce(d) : e[Mut.v]
}
func _mutMapNone(_ m: V) -> V { .vBool(rtInt(_mapSize(m)) == 0) }
func _mutMapSome(_ m: V) -> V { .vBool(rtInt(_mapSize(m)) > 0) }

/// `m.put(k, v)`: what `k` had before, or None.
@discardableResult
func _mutPut(_ m: V, _ k: V, _ v: V) -> V {
    guard let a = rtEntryList(m) else { return .vNull }
    let t = rtTableOf(m, a)
    let i = rtPlaceOf(k, a, t)
    if i >= 0 {
        let old = a.at(i)
        a.items[i] = rtEntry(old[Mut.k], v)
        if let t = t, t.moves { rtMoveLast(a, t, i) }
        return old[Mut.v]
    }
    t?.add(k)
    a.items.append(rtEntry(k, v))
    return .vNull
}
/// `m += pair` and `m ++= pairs`, which answer with the map.
func _mutAddPair(_ m: V, _ p: V) -> V {
    _mutPut(m, p[Name(6)], p[Name(7)])
    return m
}
func _mutAddAll(_ m: V, _ pairs: V) -> V {
    for p in rtItems(pairs) { _mutPut(m, p[Name(6)], p[Name(7)]) }
    return m
}
/// `m.remove(k)`: what it had, or None.
@discardableResult
func _mutRemove(_ m: V, _ k: V) -> V {
    guard let a = rtEntryList(m) else { return .vNull }
    let t = rtTableOf(m, a)
    let i = t?.remove(k) ?? rtPlaceOf(k, a, nil)
    if i < 0 { return .vNull }
    return a.items.remove(at: i)[Mut.v]
}
/// `m -= k` and `m --= ks`, which answer with the map.
func _mutLess(_ m: V, _ k: V) -> V {
    _mutRemove(m, k)
    return m
}
func _mutLessAll(_ m: V, _ ks: V) -> V {
    for k in rtItems(ks) { _mutRemove(m, k) }
    return m
}
func _mutClear(_ m: V) -> V {
    rtEntryList(m)?.items = []
    if let t = rtMapTable(m) { t.clear() } else { m[Mut.index] = .vNull }
    return .vNull
}
func _mutGetOrPut(_ m: V, _ k: V, _ make: V) throws -> V {
    let e = rtRead(m, k)
    if !rtNone(e) { return e[Mut.v] }
    let v = try RtForce(make)
    _mutPut(m, k, v)
    return v
}
/// `m.filterInPlace((k, v) => …)`.
func _mutKeep(_ m: V, _ cl: V) throws -> V {
    guard let a = rtEntryList(m) else { return m }
    let all = a.items
    let kept = try all.filter { try RtCall(cl, $0[Mut.k], $0[Mut.v]).rtTrue }
    if kept.count == all.count { return m }
    a.items = kept
    if let t = rtMapTable(m) { m[Mut.index] = .vRef(t.made(kept.map { $0[Mut.k] })) } else { m[Mut.index] = .vNull }
    return m
}
/// `m.mapValuesInPlace((k, v) => …)`.
func _mutMapValues(_ m: V, _ cl: V) throws -> V {
    guard let a = rtEntryList(m) else { return m }
    a.items = try a.items.map { rtEntry($0[Mut.k], try RtCall(cl, $0[Mut.k], $0[Mut.v])) }
    return m
}
/// `m.updateWith(k)(f)`: what `f` makes of what `k` has (an Option), put, or `k` taken out where that is None.
func _mutUpdateWith(_ m: V, _ k: V, _ cl: V) throws -> V {
    let v = try RtCall(cl, _mutGet(m, k))
    if rtNone(v) { _mutRemove(m, k) } else { _mutPut(m, k, v) }
    return v
}

// MARK: - sets

/// The table of a set about to be looked in or changed, made where it has enough items for one.
private func rtTableOf(_ a: Arr) -> RtTable? {
    if let t = a.table { return t }
    if a.count < Mut.few { return nil }
    a.table = RtTable(a.items)
    return a.table
}
private func rtPlaceOf(_ x: V, _ a: Arr) -> Int {
    for i in 0..<a.count where rtEq(a.at(i), x) { return i }
    return -1
}
/// (a change to an array's items lets go of its table: it is given back once the table has the change too)
private func rtPutIn(_ a: Arr, _ x: V) -> Bool {
    let t = rtTableOf(a)
    if (t?.find(x) ?? rtPlaceOf(x, a)) >= 0 { return false }
    a.items.append(x)
    t?.add(x)
    a.table = t
    return true
}
private func rtTakeOut(_ a: Arr, _ x: V) -> Bool {
    let t = rtTableOf(a)
    let i = t?.remove(x) ?? rtPlaceOf(x, a)
    if i < 0 { return false }
    a.items.remove(at: i)
    a.table = t
    return true
}

func _mutSetOf(_ xs: V) -> V { _mutSetAddAll(rtArr([]), xs) }
/// Java's set by identity (`Collections.newSetFromMap(new IdentityHashMap)`).
func _mutIdentitySet() -> V {
    let a = Arr([])
    a.table = RtTable([], same: true)
    return .vArr(a)
}
func _mutHasItem(_ s: V, _ x: V) -> V {
    guard case .vArr(let a) = s else { return .vBool(false) }
    return .vBool((rtTableOf(a)?.find(x) ?? rtPlaceOf(x, a)) >= 0)
}
/// `s += x` and `s ++= xs`, `s -= x` and `s --= xs`, which answer with the set; `add` and `remove`, with whether it changed.
func _mutAdd(_ s: V, _ x: V) -> V {
    if case .vArr(let a) = s { _ = rtPutIn(a, x) }
    return s
}
func _mutAddNew(_ s: V, _ x: V) -> V {
    guard case .vArr(let a) = s else { return .vBool(false) }
    return .vBool(rtPutIn(a, x))
}
func _mutSetAddAll(_ s: V, _ xs: V) -> V {
    if case .vArr(let a) = s { for x in rtItems(xs) { _ = rtPutIn(a, x) } }
    return s
}
func _mutSetLess(_ s: V, _ x: V) -> V {
    if case .vArr(let a) = s { _ = rtTakeOut(a, x) }
    return s
}
func _mutSetRemove(_ s: V, _ x: V) -> V {
    guard case .vArr(let a) = s else { return .vBool(false) }
    return .vBool(rtTakeOut(a, x))
}
func _mutSetLessAll(_ s: V, _ xs: V) -> V {
    if case .vArr(let a) = s { for x in rtItems(xs) { _ = rtTakeOut(a, x) } }
    return s
}
/// `s(x) = in`.
func _mutSetUpdate(_ s: V, _ x: V, _ on: V) -> V {
    _ = on.rtTrue ? _mutAdd(s, x) : _mutSetLess(s, x)
    return .vNull
}

// MARK: - a sequence or a set alike

func _mutCopy(_ xs: V) -> V { rtArr(rtItems(xs)) }
func _mutCount(_ xs: V) -> V { .vInt(rtItems(xs).count) }
func _mutNone(_ xs: V) -> V { .vBool(rtItems(xs).isEmpty) }
func _mutEmpty(_ xs: V) -> V {
    guard case .vArr(let a) = xs else { return .vNull }
    let t = a.table
    a.items = []
    t?.clear()
    a.table = t
    return .vNull
}
/// `xs.filterInPlace(p)`.
func _mutKeepItems(_ xs: V, _ cl: V) throws -> V {
    guard case .vArr(let a) = xs else { return xs }
    let all = a.items
    let kept = try all.filter { try RtCall(cl, $0).rtTrue }
    if kept.count == all.count { return xs }
    let t = a.table
    a.items = kept
    a.table = t?.made(kept)
    return xs
}

// MARK: - sequences

/// (the JVM's exception, and its words, for a place that is not one of `count`)
private func rtOutside(_ i: Int, _ count: Int) throws {
    _ = try RtThrow(rtException("IndexOutOfBoundsException", "\(i) is out of bounds (min 0, max \(count - 1))"))
}
private func rtBuffer(_ xs: V) -> Arr {
    if case .vArr(let a) = xs { return a }
    rtMistake("no buffer to change: \(rtKindName(xs))")
    return Arr([])
}

/// `xs += x` and `xs ++= ys`, `x +=: xs` and `ys ++=: xs`, `stack.pushAll(ys)` (the last on top): each answers with xs.
func _mutPush(_ xs: V, _ x: V) -> V {
    rtBuffer(xs).items.append(x)
    return xs
}
func _mutPushAll(_ xs: V, _ ys: V) -> V {
    rtBuffer(xs).items.append(contentsOf: rtItems(ys))
    return xs
}
func _mutPushFront(_ xs: V, _ ys: V) -> V {
    rtBuffer(xs).items.insert(contentsOf: rtItems(ys).reversed(), at: 0)
    return xs
}
func _mutInsert(_ xs: V, _ i: V, _ x: V) throws -> V { try _mutInsertAll(xs, i, rtArr([x])) }
func _mutInsertAll(_ xs: V, _ i: V, _ ys: V) throws -> V {
    let a = rtBuffer(xs), at = rtInt(i)
    if at < 0 || at > a.count { try rtOutside(at, a.count) }
    a.items.insert(contentsOf: rtItems(ys), at: at)
    return xs
}
func _mutSetAt(_ xs: V, _ i: V, _ x: V) throws -> V {
    let a = rtBuffer(xs), at = rtInt(i)
    if at < 0 || at >= a.count { try rtOutside(at, a.count) }
    a.items[at] = x
    return .vNull
}
/// `xs.remove(i)`, the item that was there, and `xs.remove(i, n)`.
func _mutRemoveAt(_ xs: V, _ i: V) throws -> V {
    let a = rtBuffer(xs), at = rtInt(i)
    if at < 0 || at >= a.count { try rtOutside(at, a.count) }
    return a.items.remove(at: at)
}
func _mutRemoveMany(_ xs: V, _ i: V, _ n: V) throws -> V {
    let a = rtBuffer(xs), at = rtInt(i), many = rtInt(n)
    if many < 0 { return try RtThrow(rtException("IllegalArgumentException", "removing negative number of elements: \(many)")) }
    if many == 0 { return .vNull }
    if at < 0 || at + many > a.count { try rtOutside(at, a.count) }
    a.items.removeSubrange(at..<(at + many))
    return .vNull
}
/// `xs.trimStart(n)` and `xs.trimEnd(n)`: as many as there are, at most.
func _mutTrim(_ xs: V, _ start: V, _ end: V) -> V {
    let a = rtBuffer(xs)
    a.items.removeFirst(min(max(0, rtInt(start)), a.count))
    a.items.removeLast(min(max(0, rtInt(end)), a.count))
    return xs
}
/// `xs -= x`, the first of them, and `xs --= ys`.
func _mutLessItem(_ xs: V, _ x: V) -> V {
    let a = rtBuffer(xs), i = rtPlaceOf(x, a)
    if i >= 0 { a.items.remove(at: i) }
    return xs
}
func _mutLessItems(_ xs: V, _ ys: V) -> V { rtItems(ys).reduce(xs) { _mutLessItem($0, $1) } }
/// `queue.dequeue()`, `stack.pop()`, `xs.removeHead()` and `removeLast()`; the Option forms are None of an empty one.
func _mutShift(_ xs: V) throws -> V {
    let a = rtBuffer(xs)
    if a.count == 0 { return try RtThrow(rtException("NoSuchElementException", "empty collection")) }
    return a.items.removeFirst()
}
func _mutShiftOpt(_ xs: V) -> V {
    let a = rtBuffer(xs)
    return a.count == 0 ? .vNull : a.items.removeFirst()
}
func _mutPopLast(_ xs: V) throws -> V {
    let a = rtBuffer(xs)
    if a.count == 0 { return try RtThrow(rtException("NoSuchElementException", "empty collection")) }
    return a.items.removeLast()
}
func _mutPopLastOpt(_ xs: V) -> V { rtBuffer(xs).items.popLast() ?? .vNull }
/// `queue.front` and `stack.top`.
func _mutTop(_ xs: V) throws -> V {
    let a = rtBuffer(xs)
    if a.count == 0 { return try RtThrow(rtException("NoSuchElementException", "empty collection")) }
    return a.at(0)
}
func _mutMapInPlace(_ xs: V, _ cl: V) throws -> V {
    let a = rtBuffer(xs)
    a.items = try a.items.map { try RtCall(cl, $0) }
    return xs
}

// MARK: - java.util.BitSet (an array of truths)

func _bitGet(_ b: V, _ i: V) -> V { .vBool(rtBuffer(b).at(rtInt(i)).rtTrue) }
func _bitPut(_ b: V, _ i: V, _ on: V) -> V {
    let a = rtBuffer(b), at = rtInt(i)
    while a.count <= at { a.items.append(.vBool(false)) }
    a.items[at] = .vBool(on.rtTrue)
    return .vNull
}
/// The first bit from `i` on that is not set, and the first that is (-1 where none is).
func _bitNextClear(_ b: V, _ i: V) -> V {
    let a = rtBuffer(b)
    var at = rtInt(i)
    while a.at(at).rtTrue { at += 1 }
    return .vInt(at)
}
func _bitNextSet(_ b: V, _ i: V) -> V {
    let a = rtBuffer(b)
    var at = rtInt(i)
    while at < a.count { if a.at(at).rtTrue { return .vInt(at) }; at += 1 }
    return .vInt(-1)
}
func _bitsSet(_ b: V) -> V { .vInt(rtItems(b).filter { $0.rtTrue }.count) }

/// `p.productIterator`'s: a case class's fields, a tuple's parts.
func _productItems(_ p: V) -> V {
    if case .vArr(let fields) = p[Name.fields] { return rtArr(fields.items.map { p[rtS($0)] }) }
    var parts: [V] = []
    while rtHas(p, "_\(parts.count + 1)") { parts.append(p["_\(parts.count + 1)"]) }
    return rtArr(parts)
}

// MARK: - iterators

/// What reads an iterator's next: nil once there is none.
///
/// `held` is what it goes over, its functions and what it has on hand. The collector of cycles sees an object's fields and
/// never a Swift closure's, so all of the program's that a step uses is in there as well, in the iterator's own object
/// (`rtIterator`): one kept from one frame to the next has it still. Its first is the item read ahead by `hasNext`.
final class RtIter {
    private let held: Arr
    private let step: (Arr) throws -> V?
    private var ready = false
    private var over = false

    init(_ held: Arr, _ step: @escaping (Arr) throws -> V?) {
        self.held = held
        self.step = step
    }

    func hasNext() throws -> Bool {
        if ready { return true }
        if over { return false }
        guard let x = try step(held) else {
            over = true
            return false
        }
        held.items[0] = x
        ready = true
        return true
    }
    func pull() throws -> V? {
        if ready {
            let x = held.at(0)
            held.items[0] = .vNull
            ready = false
            return x
        }
        if over { return nil }
        guard let x = try step(held) else {
            over = true
            return nil
        }
        return x
    }
}

/// An iterator: `step` is given what is held, `keep` from its second place on.
private func rtIterator(_ keep: [V], _ step: @escaping (Arr) throws -> V?) -> V {
    let held = Arr([.vNull] + keep)
    return rtObj(["_cls": .vStr("Iterator"), "_it": .vRef(RtIter(held, step)), "held": .vArr(held)])
}
private func rtIterItems(_ xs: [V]) -> V {
    var i = 0
    return rtIterator([rtArr(xs)]) { _ in
        guard i < xs.count else { return nil }
        i += 1
        return xs[i - 1]
    }
}
private func rtIterIn(_ v: V) -> RtIter? {
    if case .vObj = v, case .vRef(let r) = v[Mut.iter] { return r as? RtIter }
    return nil
}

/// `v` as an iterator: itself where it is one, else over what it holds. An object of the program's with an `iterator` of
/// its own (`new Iterable[A] { def iterator = … }`) is asked for it.
func _iterOf(_ v: V) throws -> V {
    if rtIterIn(v) != nil { return v }
    if case .vObj(let o) = v, !o.has(Name.map.id), case .vFn = v["iterator"] { return try _iterOf(try v["iterator"](v)) }
    return rtIterItems(rtItems(v))
}
private func rtIter(_ v: V) throws -> RtIter { rtIterIn(try _iterOf(v))! }

/// All that is left of an iterator, or a collection's items.
func _iterList(_ v: V) throws -> V {
    if case .vArr = v { return _mutCopy(v) }
    let it = try rtIter(v)
    var r: [V] = []
    while let x = try it.pull() { r.append(x) }
    return rtArr(r)
}
/// Whether `v` is an iterator, for what gives up a function's collection for its items.
func rtIsIter(_ v: V) -> Bool { rtIterIn(v) != nil }

func _iterHasNext(_ v: V) throws -> V {
    if case .vArr(let a) = v { return .vBool(a.count > 0) }
    return .vBool(try rtIter(v).hasNext())
}
func _iterIsEmpty(_ v: V) throws -> V { .vBool(!(try _iterHasNext(v).rtTrue)) }
/// (an array where the program has an iterator is its items still to come: what is read of it is taken from it)
func _iterNext(_ v: V) throws -> V {
    if case .vArr(let a) = v, a.count > 0 { return a.items.removeFirst() }
    guard let it = rtIterIn(v), let x = try it.pull() else {
        return try RtThrow(rtException("NoSuchElementException", "next on empty iterator"))
    }
    if rtHas(v, Mut.owner) { v[Mut.last] = x }
    return x
}
func _iterNextOpt(_ v: V) throws -> V { try _iterHasNext(v).rtTrue ? try _iterNext(v) : .vNull }
/// A buffered iterator's `head` and `headOption`: its next, left where it is.
func _iterHead(_ v: V) throws -> V {
    if case .vArr(let a) = v, a.count > 0 { return a.at(0) }
    if case .vArr(let held) = v["held"], try _iterHasNext(v).rtTrue { return held.at(0) }
    return try RtThrow(rtException("NoSuchElementException", "head of empty iterator"))
}
func _iterHeadOpt(_ v: V) throws -> V { try _iterHasNext(v).rtTrue ? try _iterHead(v) : .vNull }

// Java's, whose `remove()` takes the last item read out of the collection it goes over.
private func rtOwned(_ owner: V, _ items: [V], _ byEntry: Bool) -> V {
    let it = rtIterItems(items)
    it[Mut.owner] = owner
    it[Mut.byEntry] = .vBool(byEntry)
    return it
}
func _mutEntryIter(_ m: V) -> V { rtOwned(m, rtEntryItems(m), true) }
func _mutKeyIter(_ m: V) -> V { rtOwned(m, rtItems(_mapKeys(m)), false) }
func _mutItemIter(_ s: V) -> V { rtOwned(s, rtItems(s), false) }
func _mutEntryKey(_ e: V) -> V { e[Mut.k] }
func _mutEntryValue(_ e: V) -> V { e[Mut.v] }
func _iterRemove(_ v: V) -> V {
    let owner = v[Mut.owner], last = v[Mut.last]
    if case .vArr = owner { return _mutSetRemove(owner, last) }
    _mutRemove(owner, v[Mut.byEntry].rtTrue ? last[Mut.k] : last)
    return .vNull
}

// Scala's makers of iterators.
func _iterIterate(_ z: V, _ f: V) -> V {
    var begun = false
    return rtIterator([z, f]) { held in
        if begun { held.items[1] = try RtCall(f, held.at(1)) }
        begun = true
        return held.at(1)
    }
}
func _iterContinually(_ make: V) -> V { rtIterator([make]) { _ in try RtForce(make) } }
func _iterFrom(_ n: V, _ by: V) -> V {
    var at = rtInt(n)
    let stride = rtInt(by)
    return rtIterator([]) { _ in
        at += stride
        return V.vInt(at - stride)
    }
}
func _iterRange(_ from: V, _ until: V, _ by: V) -> V {
    var at = rtInt(from)
    let end = rtInt(until), stride = rtInt(by)
    return rtIterator([]) { _ in
        guard stride > 0 ? at < end : at > end else { return nil }
        at += stride
        return V.vInt(at - stride)
    }
}
func _iterFill(_ n: V, _ make: V) -> V {
    var left = rtInt(n)
    return rtIterator([make]) { _ in
        if left <= 0 { return nil }
        left -= 1
        return try RtForce(make)
    }
}
func _iterTabulate(_ n: V, _ f: V) throws -> V { try _iterMap(_iterRange(.vInt(0), n, .vInt(1)), f) }

// What makes one iterator of another.
func _iterMap(_ v: V, _ f: V) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from)
    return rtIterator([from, f]) { _ in
        guard let x = try it.pull() else { return nil }
        return try RtCall(f, x)
    }
}
/// `opts`: the function answers with an Option, whose value is an item of its own even where it is a collection.
func _iterFlatMap(_ v: V, _ f: V, _ opts: Bool) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from)
    var inner: RtIter? = nil
    return rtIterator([from, f, .vNull]) { held in
        while true {
            if let x = try inner?.pull() { return x }
            inner = nil
            guard let x = try it.pull() else { return nil }
            let sub = try RtCall(f, x)
            if rtNone(sub) { continue }
            if opts || !rtWalks(sub) { return sub }
            held.items[3] = try _iterOf(sub)
            inner = rtIterIn(held.at(3))
        }
    }
}
/// Whether `v` is a collection or an iterator, and not a value on its own.
private func rtWalks(_ v: V) -> Bool {
    switch v {
    case .vArr: return true
    case .vObj(let o):
        if o.has(Name.map.id) || rtIterIn(v) != nil { return true }
        if case .vFn = v["iterator"] { return true }
        return false
    default: return false
    }
}
func _iterFilter(_ v: V, _ f: V) throws -> V { try rtIterSifted(v, f, true) }
func _iterFilterNot(_ v: V, _ f: V) throws -> V { try rtIterSifted(v, f, false) }
private func rtIterSifted(_ v: V, _ f: V, _ keeping: Bool) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from)
    return rtIterator([from, f]) { _ in
        while let x = try it.pull() {
            if try RtCall(f, x).rtTrue == keeping { return x }
        }
        return nil
    }
}
/// `it.collect { case … }` (`_collectCases` says how an item none of the cases takes is known), and of a partial function
/// that is a value.
func _iterCollectCases(_ v: V, _ pf: V) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from), env = pf[Name.env]
    return rtIterator([from, pf]) { _ in
        env[Name.n__miss] = .vBool(false)
        while let x = try it.pull() {
            let y = try RtCall(pf, x)
            if !env[Name.n__miss].rtTrue { return y }
            env[Name.n__miss] = .vBool(false)
        }
        return nil
    }
}
func _iterCollect(_ v: V, _ pf: V) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from)
    return rtIterator([from, pf]) { _ in
        while let x = try it.pull() {
            do { return try RtCall(pf, x) } catch let error as RtError {
                if rtS(error.v[Name.n__cls]) != "MatchError" { throw error }
            }
        }
        return nil
    }
}
func _iterTake(_ v: V, _ n: V) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from)
    var left = rtInt(n)
    return rtIterator([from]) { _ in
        if left <= 0 { return nil }
        left -= 1
        return try it.pull()
    }
}
func _iterDrop(_ v: V, _ n: V) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from)
    var left = rtInt(n)
    return rtIterator([from]) { _ in
        while left > 0 {
            left -= 1
            if try it.pull() == nil { return nil }
        }
        return try it.pull()
    }
}
func _iterSlice(_ v: V, _ from: V, _ until: V) throws -> V {
    let start = max(0, rtInt(from))
    return try _iterTake(try _iterDrop(v, .vInt(start)), .vInt(rtInt(until) - start))
}
func _iterTakeWhile(_ v: V, _ f: V) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from)
    return rtIterator([from, f]) { _ in
        guard let x = try it.pull(), try RtCall(f, x).rtTrue else { return nil }
        return x
    }
}
func _iterDropWhile(_ v: V, _ f: V) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from)
    var dropping = true
    return rtIterator([from, f]) { _ in
        while dropping {
            guard let x = try it.pull() else { return nil }
            if !(try RtCall(f, x).rtTrue) {
                dropping = false
                return x
            }
        }
        return try it.pull()
    }
}
func _iterZip(_ v: V, _ w: V) throws -> V {
    let a = try _iterOf(v), b = try _iterOf(w), left = try rtIter(a), right = try rtIter(b)
    return rtIterator([a, b]) { _ in
        guard try left.hasNext(), try right.hasNext(), let x = try left.pull(), let y = try right.pull() else { return nil }
        return Tuple2(x, y)
    }
}
func _iterZipWithIndex(_ v: V) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from)
    var i = -1
    return rtIterator([from]) { _ in
        guard let x = try it.pull() else { return nil }
        i += 1
        return Tuple2(x, .vInt(i))
    }
}
/// `a ++ b`, `b` not worked out before `a` is at its end.
func _iterConcat(_ v: V, _ more: V) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from)
    var after: RtIter? = nil
    return rtIterator([from, more, .vNull]) { held in
        if after == nil {
            if let x = try it.pull() { return x }
            held.items[3] = try _iterOf(try RtForce(more))
            after = rtIterIn(held.at(3))
        }
        return try after?.pull()
    }
}
func _iterScanLeft(_ v: V, _ z: V, _ op: V) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from)
    var begun = false
    return rtIterator([from, z, op]) { held in
        if begun {
            guard let x = try it.pull() else { return nil }
            held.items[2] = try RtCall(op, held.at(2), x)
        }
        begun = true
        return held.at(2)
    }
}
/// `it.distinct` (`f` null) and `it.distinctBy(f)`.
func _iterDistinct(_ v: V, _ f: V) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from), seen = rtArr([])
    return rtIterator([from, f, seen]) { _ in
        while let x = try it.pull() {
            if _mutAddNew(seen, rtNone(f) ? x : try RtCall(f, x)).rtTrue { return x }
        }
        return nil
    }
}
func _iterTap(_ v: V, _ f: V) throws -> V {
    let from = try _iterOf(v), it = try rtIter(from)
    return rtIterator([from, f]) { _ in
        guard let x = try it.pull() else { return nil }
        _ = try RtCall(f, x)
        return x
    }
}

// What reads an iterator only as far as it has to.
func _iterForeach(_ v: V, _ f: V) throws -> V {
    let it = try rtIter(v)
    while let x = try it.pull() { _ = try RtCall(f, x) }
    return .vNull
}
/// The first that `f` holds of, and how many were read before it (-1 where there is none).
private func rtIterFirst(_ v: V, _ f: V, _ holds: Bool = true) throws -> (V, Int) {
    let it = try rtIter(v)
    var i = 0
    while let x = try it.pull() {
        if try RtCall(f, x).rtTrue == holds { return (x, i) }
        i += 1
    }
    return (.vNull, -1)
}
func _iterFind(_ v: V, _ f: V) throws -> V { try rtIterFirst(v, f).0 }
func _iterIndexWhere(_ v: V, _ f: V) throws -> V { .vInt(try rtIterFirst(v, f).1) }
func _iterExists(_ v: V, _ f: V) throws -> V { .vBool(try rtIterFirst(v, f).1 >= 0) }
func _iterForall(_ v: V, _ f: V) throws -> V { .vBool(try rtIterFirst(v, f, false).1 < 0) }
func _iterContains(_ v: V, _ x: V) throws -> V {
    let it = try rtIter(v)
    while let y = try it.pull() { if rtEq(x, y) { return .vBool(true) } }
    return .vBool(false)
}
