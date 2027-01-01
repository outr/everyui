import Foundation

// More of Scala's library than ScalaRuntime.swift began with, in the same terms (a list, a Set and an Array an `Arr`, an
// immutable Map its entries, None a null and `Some(x)` x itself): what the emitter's `libraryCall`, `libraryRead` and
// `libraryPattern` write. Each answers as the JVM's does, value for value, and none changes what it is given.

// MARK: - a Some of what is null

/// `Some(None)`: null cannot be both it and None, so a Some of a null (a None, a Unit) is an object holding what it is a
/// Some of, and so is a Some of such an object. A Some of anything else is that thing itself, as ever.
private let rtNested = Shape.of([Names.id("_some")])
func _someOf(_ x: V) -> V {
    switch x {
    case .vNull: return rtMake(rtNested, x)
    case .vObj(let o) where o.shape == rtNested: return rtMake(rtNested, x)
    default: return x
    }
}
/// Whether `x` is a Some for certain, one of what is null: any other is no more than what it holds.
func rtIsWrapped(_ x: V) -> Bool { if case .vObj(let o) = x { return o.shape == rtNested }; return false }
/// What an Option that is there holds.
@inline(__always) func _someValue(_ o: V) -> V {
    if case .vObj(let b) = o { return rtSomeHeld(b, o) }
    return o
}
@inline(never) private func rtSomeHeld(_ b: Obj, _ o: V) -> V { b.shape == rtNested ? b.slots[0] : o }

func _headSome(_ xs: V) -> V {
    guard let first = rtItems(xs).first else { return .vNull }
    return _someOf(first)
}
func _liftSome(_ xs: V, _ i: V) -> V {
    let items = rtItems(xs), at = rtInt(i)
    return at >= 0 && at < items.count ? _someOf(items[at]) : .vNull
}
func _optMapSome(_ o: V, _ cl: V) throws -> V {
    if case .vNull = o { return .vNull }
    return _someOf(try RtCall(cl, _someValue(o)))
}

// MARK: - Option

/// `Option.when(c)(x)`, and with `wanted` false `Option.unless`: `x` (a thunk) worked out only where it is wanted.
func _when(_ c: V, _ x: V, _ wanted: Bool) throws -> V { c.rtTrue == wanted ? try RtForce(x) : .vNull }
func _whenSome(_ c: V, _ x: V, _ wanted: Bool) throws -> V { c.rtTrue == wanted ? _someOf(try RtForce(x)) : .vNull }
func _optToRight(_ o: V, _ left: V) throws -> V {
    if case .vNull = o { return RtLeft(try RtForce(left)) }
    return RtRight(_someValue(o))
}
func _optToLeft(_ o: V, _ right: V) throws -> V {
    if case .vNull = o { return RtRight(try RtForce(right)) }
    return RtLeft(_someValue(o))
}
func _optZip(_ a: V, _ b: V) -> V {
    if case .vNull = a { return .vNull }
    if case .vNull = b { return .vNull }
    return Tuple2(_someValue(a), _someValue(b))
}
func _optFoldThunk(_ o: V, _ ifEmpty: V, _ cl: V) throws -> V {
    if case .vNull = o { return try RtForce(ifEmpty) }
    return try RtCall(cl, _someValue(o))
}

// MARK: - keys, found by a hash

/// Distinct values in the order they were first added, by Scala's `==`: a String by its own hash, anything else by one
/// that equal values share (`rtAnyHash`).
final class RtKeys {
    private var strings: [String: Int] = [:]
    private var others: [Int: [Int]] = [:]
    private(set) var all: [V] = []

    func place(_ k: V) -> Int? {
        if case .vStr(let s) = k { return strings[s] }
        return others[rtAnyHash(k)]?.first { rtEq(all[$0], k) }
    }
    /// Its place, and whether it is new there.
    func add(_ k: V) -> (at: Int, new: Bool) {
        if case .vStr(let s) = k {
            if let at = strings[s] { return (at, false) }
            strings[s] = all.count
        } else {
            let h = rtAnyHash(k)
            if let at = others[h]?.first(where: { rtEq(all[$0], k) }) { return (at, false) }
            others[h, default: []].append(all.count)
        }
        all.append(k)
        return (all.count - 1, true)
    }
}

/// A hash that values equal by `rtEq` share: a String's, a number's and a flag's are the JVM's.
func rtAnyHash(_ v: V) -> Int {
    switch v {
    case .vNull: return 0
    case .vStr(let s): return Int(s.utf16.reduce(Int32(0)) { $0 &* 31 &+ Int32($1) })
    case .vInt(let i): return rtHashLong(i)
    case .vDbl(let d):
        if let i = Int(exactly: d) { return rtHashLong(i) }
        let bits = d.bitPattern
        return Int(Int32(truncatingIfNeeded: bits ^ (bits >> 32)))
    case .vBool(let b): return b ? 1231 : 1237
    case .vArr(let a): return rtMixed(a.items.map(rtAnyHash))
    case .vFn(let f): return ObjectIdentifier(f).hashValue
    case .vRef(let r): return ObjectIdentifier(r).hashValue
    case .vObj(let o):
        if o.has(Name.map.id) {
            // (a Map's entries in no order)
            return rtItems(v[Name.n_entries]).reduce(0) { $0 &+ rtMixed([rtAnyHash($1[Name.n_k]), rtAnyHash($1[Name.n_v])]) }
        }
        if let fields = o.look(Name.fields.id) {
            return rtMixed([rtAnyHash(v[Name.n__cls])] + rtItems(fields).map { rtAnyHash(v[rtS($0)]) })
        }
        if o.has(Name.cls.id) { return ObjectIdentifier(o).hashValue }
        // (a tuple, or a record: its fields by their names, whatever order they were written in)
        return o.fields.reduce(0) { $0 &+ rtMixed([rtAnyHash(.vStr($1.key)), rtAnyHash($1.value)]) }
    }
}
private func rtHashLong(_ i: Int) -> Int {
    if let small = Int32(exactly: i) { return Int(small) }
    let bits = UInt64(bitPattern: Int64(i))
    return Int(Int32(truncatingIfNeeded: bits ^ (bits >> 32)))
}
/// Hashes made one in their order, as MurmurHash3 makes a product's.
private func rtMixed(_ hashes: [Int]) -> Int {
    func turned(_ x: UInt32, _ by: UInt32) -> UInt32 { (x << by) | (x >> (32 - by)) }
    var h: UInt32 = 0xcafebabe
    for n in hashes {
        let k = turned(UInt32(truncatingIfNeeded: n) &* 0xcc9e2d51, 15) &* 0x1b873593
        h = turned(h ^ k, 13) &* 5 &+ 0xe6546b64
    }
    h ^= UInt32(truncatingIfNeeded: hashes.count)
    h ^= h >> 16
    h = h &* 0x85ebca6b
    h ^= h >> 13
    h = h &* 0xc2b2ae35
    h ^= h >> 16
    return Int(Int32(bitPattern: h))
}
/// `x.hashCode`: equal values share it. A tuple's or a collection's is not the number the JVM would give.
func _hashCode(_ v: V) -> V { .vInt(Int(Int32(truncatingIfNeeded: rtAnyHash(v)))) }
func _optHash(_ o: V) -> V {
    if case .vNull = o { return .vInt(rtAnyHash(.vStr("None"))) }
    return _hashCode(rtArr([.vStr("Some"), _someValue(o)]))
}

// MARK: - sequences

/// An immutable Map of keys known to be distinct, and their values.
func rtMapOf(_ keys: [V], _ values: [V]) -> V {
    rtObj(["_map": .vBool(true), "entries": rtArr(zip(keys, values).map { rtObj(["k": $0.0, "v": $0.1]) })])
}
private func rtGroups(_ xs: V, _ key: V, _ each: (V) throws -> V) throws -> (keys: [V], groups: [[V]]) {
    let keys = RtKeys()
    var groups: [[V]] = []
    for e in rtItems(xs) {
        let at = keys.add(try RtCall(key, e))
        if at.new { groups.append([]) }
        groups[at.at].append(try each(e))
    }
    return (keys.all, groups)
}
/// The groups in the order their keys were first met.
func _groupBy(_ xs: V, _ key: V) throws -> V {
    let g = try rtGroups(xs, key) { $0 }
    return rtMapOf(g.keys, g.groups.map(rtArr))
}
func _groupMap(_ xs: V, _ key: V, _ value: V) throws -> V {
    let g = try rtGroups(xs, key) { try RtCall(value, $0) }
    return rtMapOf(g.keys, g.groups.map(rtArr))
}
func _groupMapReduce(_ xs: V, _ key: V, _ value: V, _ op: V) throws -> V {
    let g = try rtGroups(xs, key) { try RtCall(value, $0) }
    return rtMapOf(g.keys, try g.groups.map { try _reduce(rtArr($0), op) })
}
func _distinctBy(_ xs: V, _ key: V) throws -> V {
    let keys = RtKeys()
    return rtArr(try rtItems(xs).filter { keys.add(try RtCall(key, $0)).new })
}
func _sizeOf(_ xs: V) -> V {
    if case .vArr = xs { return rtCount(xs) }
    return _rtIsEntryMap(xs) ? _mapSize(xs) : .vInt(rtItems(xs).count)
}
/// Whether `xs` is a sequence of `n` elements, or of `n` and any more after them: what `case List(a, b)` and
/// `case Seq(a, rest*)` ask.
func _isSeqOf(_ xs: V, _ n: V, _ more: Bool) -> V {
    guard case .vArr(let a) = xs else { return .vBool(false) }
    return .vBool(more ? a.count >= rtInt(n) : a.count == rtInt(n))
}
func _never() -> V { .vBool(false) }
func _takeRight(_ xs: V, _ n: V) -> V { rtArr(Array(rtItems(xs).suffix(max(0, rtInt(n))))) }
func _splitAt(_ xs: V, _ n: V) -> V {
    let items = rtItems(xs), at = min(max(0, rtInt(n)), items.count)
    return Tuple2(rtArr(Array(items[..<at])), rtArr(Array(items[at...])))
}
func _span(_ xs: V, _ cl: V) throws -> V {
    let items = rtItems(xs)
    let at = try items.firstIndex { !(try RtCall(cl, $0).rtTrue) } ?? items.count
    return Tuple2(rtArr(Array(items[..<at])), rtArr(Array(items[at...])))
}
func _dropUntil(_ xs: V, _ cl: V) throws -> V {
    let items = rtItems(xs)
    guard let at = try items.firstIndex(where: { try RtCall(cl, $0).rtTrue }) else { return rtArr([]) }
    return rtArr(Array(items[at...]))
}
func _grouped(_ xs: V, _ n: V) throws -> V { try _sliding(xs, n, n) }
/// The windows of `size` elements, `step` apart, the last shorter where fewer are left.
func _sliding(_ xs: V, _ size: V, _ step: V) throws -> V {
    let items = rtItems(xs), n = rtInt(size), by = rtInt(step)
    if n < 1 || by < 1 {
        return try RtThrow(rtException("IllegalArgumentException", "requirement failed: size=\(n) and step=\(by), but both must be positive"))
    }
    var windows: [V] = []
    var at = 0
    while at < items.count {
        windows.append(rtArr(Array(items[at..<min(at + n, items.count)])))
        if at + n >= items.count { break }
        at += by
    }
    return rtArr(windows)
}
/// `xs.diff(ys)`: xs without as many of each value as ys has.
func _seqDiff(_ xs: V, _ ys: V) -> V { rtLess(xs, ys, false) }
func _seqIntersect(_ xs: V, _ ys: V) -> V { rtLess(xs, ys, true) }
private func rtLess(_ xs: V, _ ys: V, _ shared: Bool) -> V {
    let keys = RtKeys()
    var left: [Int] = []
    for y in rtItems(ys) {
        let at = keys.add(y)
        if at.new { left.append(1) } else { left[at.at] += 1 }
    }
    return rtArr(rtItems(xs).filter { x in
        guard let at = keys.place(x), left[at] > 0 else { return !shared }
        left[at] -= 1
        return shared
    })
}
func _scanLeft(_ xs: V, _ z: V, _ cl: V) throws -> V {
    var r = [z]
    for e in rtItems(xs) { r.append(try RtCall(cl, r[r.count - 1], e)) }
    return rtArr(r)
}
func _foldRight(_ xs: V, _ z: V, _ cl: V) throws -> V {
    var acc = z
    for e in rtItems(xs).reversed() { acc = try RtCall(cl, e, acc) }
    return acc
}
func _reduceRight(_ xs: V, _ cl: V) throws -> V {
    let items = rtItems(xs)
    guard let last = items.last else {
        return try RtThrow(rtException("UnsupportedOperationException", "empty.reduceRight"))
    }
    return try _foldRight(rtArr(Array(items.dropLast())), last, cl)
}
func _reduceOption(_ xs: V, _ cl: V) throws -> V { rtItems(xs).isEmpty ? .vNull : _someOf(try _reduce(xs, cl)) }
func _zipAll(_ xs: V, _ ys: V, _ x: V, _ y: V) -> V {
    let a = rtItems(xs), b = rtItems(ys)
    return rtArr((0..<max(a.count, b.count)).map { Tuple2($0 < a.count ? a[$0] : x, $0 < b.count ? b[$0] : y) })
}
func _unzip(_ xs: V) -> V {
    let items = rtItems(xs)
    return Tuple2(rtArr(items.map { $0[Name.n__1] }), rtArr(items.map { $0[Name.n__2] }))
}
func _transpose(_ xs: V) throws -> V {
    let rows = rtItems(xs).map(rtItems)
    guard let first = rows.first else { return rtArr([]) }
    if rows.contains(where: { $0.count != first.count }) {
        return try RtThrow(rtException("IllegalArgumentException", "transpose requires all collections have the same size"))
    }
    return rtArr(first.indices.map { i in rtArr(rows.map { $0[i] }) })
}
func _padTo(_ xs: V, _ n: V, _ x: V) -> V {
    let items = rtItems(xs)
    return rtArr(items + Array(repeating: x, count: max(0, rtInt(n) - items.count)))
}
private func rtSameFrom(_ a: [V], _ at: Int, _ b: [V]) -> Bool {
    if at < 0 || at + b.count > a.count { return false }
    for i in b.indices where !rtEq(a[at + i], b[i]) { return false }
    return true
}
func _indexOfSlice(_ xs: V, _ ys: V) -> V {
    let a = rtItems(xs), b = rtItems(ys)
    if b.count > a.count { return .vInt(-1) }
    return .vInt((0...(a.count - b.count)).first { rtSameFrom(a, $0, b) } ?? -1)
}
func _seqStartsWith(_ xs: V, _ ys: V, _ from: V) -> V { .vBool(rtSameFrom(rtItems(xs), rtInt(from), rtItems(ys))) }
func _seqEndsWith(_ xs: V, _ ys: V) -> V {
    let a = rtItems(xs), b = rtItems(ys)
    return .vBool(rtSameFrom(a, a.count - b.count, b))
}
func _sameElements(_ xs: V, _ ys: V) -> V { .vBool(rtEq(rtArr(rtItems(xs)), rtArr(rtItems(ys)))) }
func _corresponds(_ xs: V, _ ys: V, _ cl: V) throws -> V {
    let a = rtItems(xs), b = rtItems(ys)
    if a.count != b.count { return .vBool(false) }
    for i in a.indices where !(try RtCall(cl, a[i], b[i]).rtTrue) { return .vBool(false) }
    return .vBool(true)
}
func _mkStringIn(_ xs: V, _ start: V, _ sep: V, _ end: V) -> V {
    .vStr(rtS(start) + rtItems(xs).map(rtS).joined(separator: rtS(sep)) + rtS(end))
}
func _product(_ xs: V) -> V { rtItems(xs).reduce(.vInt(1), *) }
func _tapEach(_ xs: V, _ cl: V) throws -> V { _ = try _arrForeach(xs, cl); return xs }
func _isDefinedAt(_ xs: V, _ i: V) -> V { .vBool(rtInt(i) >= 0 && rtInt(i) < rtItems(xs).count) }
func _tails(_ xs: V) -> V {
    let items = rtItems(xs)
    return rtArr((0...items.count).map { rtArr(Array(items[$0...])) })
}
func _inits(_ xs: V) -> V {
    let items = rtItems(xs)
    return rtArr((0...items.count).map { rtArr(Array(items.dropLast($0))) })
}
/// `Array.ofDim[T](n)`, and where `m` is not below nothing `Array.ofDim[T](n, m)`: rows of their own.
func _arrDim(_ n: V, _ m: V, _ zero: V) -> V {
    let rows = 0..<max(0, rtInt(n))
    return rtArr(rows.map { _ in rtInt(m) < 0 ? zero : _arrNew(m, zero) })
}
/// `LazyList.from(n)`, each number put through `steps`, as far as what is asked of it goes: `find` an element,
/// `takeWhile` a test holds, `take` so many.
func _lazyFrom(_ from: V, _ steps: V, _ asked: V, _ how: V) throws -> V {
    var n = rtInt(from)
    let fs = rtItems(steps)
    func next() throws -> V {
        let e = try fs.reduce(V.vInt(n)) { try RtCall($1, $0) }
        n += 1
        return e
    }
    if rtS(how) == "find" {
        while true {
            let e = try next()
            if try RtCall(asked, e).rtTrue { return e }
        }
    }
    var r: [V] = []
    if rtS(how) == "take" {
        while r.count < rtInt(asked) { r.append(try next()) }
        return rtArr(r)
    }
    while true {
        let e = try next()
        if !(try RtCall(asked, e).rtTrue) { return rtArr(r) }
        r.append(e)
    }
}

// MARK: - Set

/// Two Sets hold the same values, in whatever order each came by them.
func _setEq(_ a: V, _ b: V) -> V {
    let x = rtItems(a), y = rtItems(b)
    return .vBool(x.count == y.count && rtHoldsAll(y, x))
}
func _subsetOf(_ a: V, _ b: V) throws -> V {
    // (a Set handed over as the function it is, `holds`, is asked a value at a time)
    if case .vArr = b { return .vBool(rtHoldsAll(rtItems(b), rtItems(a))) }
    for e in rtItems(a) where !(try RtCall(b, e).rtTrue) { return .vBool(false) }
    return .vBool(true)
}
private func rtHoldsAll(_ all: [V], _ some: [V]) -> Bool {
    if some.count < 8 { return some.allSatisfy { x in all.contains { rtEq($0, x) } } }
    let keys = RtKeys()
    for e in all { _ = keys.add(e) }
    return some.allSatisfy { keys.place($0) != nil }
}
/// `ConcurrentHashMap.newKeySet`'s Set, which is changed where it is: whether it was.
func _keySetAdd(_ s: V, _ x: V) -> V {
    guard case .vArr(let a) = s, !rtSetHas(s, x) else { return .vBool(false) }
    a.items.append(x)
    return .vBool(true)
}
func _keySetRemove(_ s: V, _ x: V) -> V {
    guard case .vArr(let a) = s, let at = a.items.firstIndex(where: { rtEq($0, x) }) else { return .vBool(false) }
    a.items.remove(at: at)
    return .vBool(true)
}

// MARK: - Map

/// `m(k)`: a key it has not throws.
func _mapApply(_ m: V, _ k: V) throws -> V {
    if _rtIsEntryMap(m) {
        let i = _mapFind(m, k)
        if i >= 0 { return rtItems(m[Name.n_entries])[i][Name.n_v] }
    }
    else if _mapHas(m, k).rtTrue { return _mapGet(m, k) }
    return try RtThrow(rtException("NoSuchElementException", "key not found: " + rtS(k)))
}
func _mapGetSome(_ m: V, _ k: V) -> V { _mapHas(m, k).rtTrue ? _someOf(_mapGet(m, k)) : .vNull }
func _mapGetOrElseThunk(_ m: V, _ k: V, _ other: V) throws -> V {
    _mapHas(m, k).rtTrue ? _mapGet(m, k) : try RtForce(other)
}
func _mapMapValues(_ m: V, _ cl: V) throws -> V {
    rtMapOf(rtItems(_mapKeys(m)), try rtItems(_mapValues(m)).map { try RtCall(cl, $0) })
}
func _mapTransform(_ m: V, _ cl: V) throws -> V {
    let keys = rtItems(_mapKeys(m)), values = rtItems(_mapValues(m))
    return rtMapOf(keys, try keys.indices.map { try RtCall(cl, keys[$0], values[$0]) })
}
func _mapFilterKeys(_ m: V, _ cl: V) throws -> V {
    _mapOfPairs(rtArr(try rtItems(_mapToList(m)).filter { try RtCall(cl, $0[Name.n__1]).rtTrue }))
}
func _mapGroupBy(_ m: V, _ key: V) throws -> V {
    let g = try rtGroups(_mapToList(m), key) { $0 }
    return rtMapOf(g.keys, g.groups.map { _mapOfPairs(rtArr($0)) })
}
/// The two lists of pairs a Map was parted into, each a Map again.
func _mapsOfPairs(_ parts: V) -> V { Tuple2(_mapOfPairs(parts[Name.n__1]), _mapOfPairs(parts[Name.n__2])) }

// MARK: - orderings (a natural one is null, another a closure from two values to a number below, at or above 0)

func _ordWith(_ ord: V, _ a: V, _ b: V) throws -> V {
    if case .vNull = ord {
        // (a value Ordered by its own `compare`)
        if case .vObj = a, case .vFn = a[Name.n_compare] { return try a[Name.n_compare](a, b) }
        return .vInt(rtCompare(a, b))
    }
    // an Ordering the program wrote as an object
    if case .vFn = ord[Name.n_compare] { return try ord[Name.n_compare](ord, a, b) }
    return try RtCall(ord, a, b)
}
private func rtOrd(_ keep: [V], _ f: @escaping (V, V) throws -> V) -> V { RtCb(keep, f) }
func _ordBy(_ key: V, _ ord: V) -> V {
    rtOrd([key, ord]) { a, b in try _ordWith(ord, try RtCall(key, a), try RtCall(key, b)) }
}
func _ordReverse(_ ord: V) -> V { rtOrd([ord]) { a, b in try _ordWith(ord, b, a) } }
func _ordLess(_ less: V) -> V {
    rtOrd([less]) { a, b in
        if try RtCall(less, a, b).rtTrue { return .vInt(-1) }
        return .vInt(try RtCall(less, b, a).rtTrue ? 1 : 0)
    }
}
/// None before any value.
func _ordOption(_ ord: V) -> V {
    rtOrd([ord]) { a, b in
        switch (a, b) {
        case (.vNull, .vNull): return .vInt(0)
        case (.vNull, _): return .vInt(-1)
        case (_, .vNull): return .vInt(1)
        default: return try _ordWith(ord, _someValue(a), _someValue(b))
        }
    }
}
func _ordTuple(_ ords: V) -> V {
    rtOrd([ords]) { a, b in
        for (i, ord) in rtItems(ords).enumerated() {
            let c = try _ordWith(ord, _tupleAt(a, .vInt(i)), _tupleAt(b, .vInt(i)))
            if rtInt(c) != 0 { return c }
        }
        return .vInt(0)
    }
}
/// `other` where the first finds the two equal.
func _ordThen(_ ord: V, _ other: V) -> V {
    rtOrd([ord, other]) { a, b in
        let c = try _ordWith(ord, a, b)
        return rtInt(c) != 0 ? c : try _ordWith(other, a, b)
    }
}
func _ordPick(_ ord: V, _ a: V, _ b: V, _ greatest: Bool) throws -> V {
    let c = rtInt(try _ordWith(ord, a, b))
    return (greatest ? c >= 0 : c <= 0) ? a : b
}
/// `xs.sortBy(key)(ord)`, or with no key `xs.sorted(ord)`: equals stay in their order.
func _sortedWith(_ xs: V, _ key: V, _ ord: V) throws -> V {
    let keyed = try rtKeyed(xs, key)
    return rtArr(try rtStableSort(keyed) { rtInt(try _ordWith(ord, $0.key, $1.key)) < 0 }.map { $0.value })
}
private func rtKeyed(_ xs: V, _ key: V) throws -> [(key: V, value: V)] {
    if case .vNull = key { return rtItems(xs).map { ($0, $0) } }
    return try rtItems(xs).map { (try RtCall(key, $0), $0) }
}
/// The first of the greatest or of the least; null of none.
func _extremeWith(_ xs: V, _ key: V, _ ord: V, _ greatest: Bool) throws -> V {
    let keyed = try rtKeyed(xs, key)
    guard var best = keyed.first else { return .vNull }
    for e in keyed.dropFirst() {
        let c = rtInt(try _ordWith(ord, e.key, best.key))
        if greatest ? c > 0 : c < 0 { best = e }
    }
    return best.value
}

// MARK: - Either and Try

func _eitherCond(_ c: V, _ right: V, _ left: V) throws -> V {
    c.rtTrue ? RtRight(try RtForce(right)) : RtLeft(try RtForce(left))
}
func _leftFlatMap(_ e: V, _ cl: V) throws -> V { rtIsRight(e) ? e : try RtCall(cl, e[Name.n_value]) }
func _tryGetOrElseThunk(_ t: V, _ other: V) throws -> V { rtIsRight(t) ? t[Name.n_value] : try RtForce(other) }
func _tryToEither(_ t: V) -> V { rtIsRight(t) ? RtRight(t[Name.n_value]) : RtLeft(t[Name.n_exception]) }
func _tryGet(_ t: V) throws -> V { rtIsRight(t) ? t[Name.n_value] : try RtThrow(t[Name.n_exception]) }
func _tryFailed(_ t: V) -> V {
    rtIsRight(t) ? Failure(rtException("UnsupportedOperationException", "Success.failed")) : Success(t[Name.n_exception])
}
/// What `f` answers, or the Failure of what it throws.
private func rtTried(_ f: () throws -> V) throws -> V {
    do { return try f() } catch let error as RtError { return Failure(error.v) }
}
func _tryMapSafe(_ t: V, _ cl: V) throws -> V {
    rtIsRight(t) ? try rtTried { Success(try RtCall(cl, t[Name.n_value])) } : t
}
func _tryFlatMapSafe(_ t: V, _ cl: V) throws -> V {
    rtIsRight(t) ? try rtTried { try RtCall(cl, t[Name.n_value]) } : t
}
func _tryFilter(_ t: V, _ cl: V) throws -> V {
    if !rtIsRight(t) { return t }
    return try rtTried {
        try RtCall(cl, t[Name.n_value]).rtTrue ? t
            : Failure(rtException("NoSuchElementException", "Predicate does not hold for " + rtS(t[Name.n_value])))
    }
}
/// `recover` and, where the function answers with a Try of its own, `recoverWith`.
func _tryRecover(_ t: V, _ pf: V, _ with: Bool) throws -> V {
    if rtIsRight(t) { return t }
    return try rtTried {
        if !(try _pfDefined(pf, t[Name.n_exception])).rtTrue { return t }
        let r = try RtCall(pf, t[Name.n_exception])
        return with ? r : Success(r)
    }
}

// MARK: - tuples, products, functions

func rtTuple(_ items: [V]) -> V {
    let o = Obj.make(shape: Shape.empty, cls: nil, room: items.count)
    for (i, v) in items.enumerated() { o.set(Names.id("_\(i + 1)"), v) }
    return .vObj(o)
}
func _tupleOf(_ items: V) -> V { rtTuple(rtItems(items)) }
/// A case class made of a product's parts (its Mirror's `fromProduct`): by its constructor, or its fields alone.
func _fromProduct(_ name: V, _ slots: V, _ ctor: V, _ p: V) throws -> V {
    let parts = rtItems(_productItems(p)), keys = rtItems(slots)
    if parts.count < keys.count {
        return try RtThrow(rtException("IndexOutOfBoundsException", "\(parts.count) is out of bounds (min 0, max \(parts.count - 1))"))
    }
    if case .vFn(let f) = ctor { return try f.call(parts) }
    let o = rtObj([Name.n__cls: name, Name.n__fields: slots])
    for (i, k) in keys.enumerated() { o[rtS(k)] = parts[i] }
    return o
}
func _tupleAt(_ t: V, _ i: V) -> V { t["_\(rtInt(i) + 1)"] }
func _tupleSwap(_ t: V) -> V { Tuple2(t[Name.n__2], t[Name.n__1]) }
/// `f.tupled`: a function of several values as one of their tuple.
func _tupled(_ f: V) -> V {
    rtClosure({ _, args in try RtInvoke(f, _productItems(args[V.vInt(0)])) }, rtArr([f]))
}
func _tap(_ x: V, _ cl: V) throws -> V { _ = try RtCall(cl, x); return x }
func _pipe(_ x: V, _ cl: V) throws -> V { try RtCall(cl, x) }
func _require(_ c: V, _ message: V) throws -> V {
    if c.rtTrue { return .vNull }
    var text = "requirement failed"
    if case .vNull = message {} else { text += ": " + rtS(try RtForce(message)) }
    return try RtThrow(rtException("IllegalArgumentException", text))
}

func Tuple10(_ a: V, _ b: V, _ c: V, _ d: V, _ e: V, _ f: V, _ g: V, _ h: V, _ i: V, _ j: V) -> V {
    rtTuple([a, b, c, d, e, f, g, h, i, j])
}
func Tuple11(_ a: V, _ b: V, _ c: V, _ d: V, _ e: V, _ f: V, _ g: V, _ h: V, _ i: V, _ j: V, _ k: V) -> V {
    rtTuple([a, b, c, d, e, f, g, h, i, j, k])
}
func Tuple12(_ a: V, _ b: V, _ c: V, _ d: V, _ e: V, _ f: V, _ g: V, _ h: V, _ i: V, _ j: V, _ k: V, _ l: V) -> V {
    rtTuple([a, b, c, d, e, f, g, h, i, j, k, l])
}
func Tuple13(_ a: V, _ b: V, _ c: V, _ d: V, _ e: V, _ f: V, _ g: V, _ h: V, _ i: V, _ j: V, _ k: V, _ l: V, _ m: V) -> V {
    rtTuple([a, b, c, d, e, f, g, h, i, j, k, l, m])
}
func Tuple14(_ a: V, _ b: V, _ c: V, _ d: V, _ e: V, _ f: V, _ g: V, _ h: V, _ i: V, _ j: V, _ k: V, _ l: V, _ m: V, _ n: V) -> V {
    rtTuple([a, b, c, d, e, f, g, h, i, j, k, l, m, n])
}
func Tuple15(_ a: V, _ b: V, _ c: V, _ d: V, _ e: V, _ f: V, _ g: V, _ h: V, _ i: V, _ j: V, _ k: V, _ l: V, _ m: V, _ n: V, _ o: V) -> V {
    rtTuple([a, b, c, d, e, f, g, h, i, j, k, l, m, n, o])
}
func Tuple16(_ a: V, _ b: V, _ c: V, _ d: V, _ e: V, _ f: V, _ g: V, _ h: V, _ i: V, _ j: V, _ k: V, _ l: V, _ m: V, _ n: V, _ o: V,
             _ p: V) -> V {
    rtTuple([a, b, c, d, e, f, g, h, i, j, k, l, m, n, o, p])
}
func Tuple17(_ a: V, _ b: V, _ c: V, _ d: V, _ e: V, _ f: V, _ g: V, _ h: V, _ i: V, _ j: V, _ k: V, _ l: V, _ m: V, _ n: V, _ o: V,
             _ p: V, _ q: V) -> V {
    rtTuple([a, b, c, d, e, f, g, h, i, j, k, l, m, n, o, p, q])
}
func Tuple18(_ a: V, _ b: V, _ c: V, _ d: V, _ e: V, _ f: V, _ g: V, _ h: V, _ i: V, _ j: V, _ k: V, _ l: V, _ m: V, _ n: V, _ o: V,
             _ p: V, _ q: V, _ r: V) -> V {
    rtTuple([a, b, c, d, e, f, g, h, i, j, k, l, m, n, o, p, q, r])
}
func Tuple19(_ a: V, _ b: V, _ c: V, _ d: V, _ e: V, _ f: V, _ g: V, _ h: V, _ i: V, _ j: V, _ k: V, _ l: V, _ m: V, _ n: V, _ o: V,
             _ p: V, _ q: V, _ r: V, _ s: V) -> V {
    rtTuple([a, b, c, d, e, f, g, h, i, j, k, l, m, n, o, p, q, r, s])
}
func Tuple20(_ a: V, _ b: V, _ c: V, _ d: V, _ e: V, _ f: V, _ g: V, _ h: V, _ i: V, _ j: V, _ k: V, _ l: V, _ m: V, _ n: V, _ o: V,
             _ p: V, _ q: V, _ r: V, _ s: V, _ t: V) -> V {
    rtTuple([a, b, c, d, e, f, g, h, i, j, k, l, m, n, o, p, q, r, s, t])
}
func Tuple21(_ a: V, _ b: V, _ c: V, _ d: V, _ e: V, _ f: V, _ g: V, _ h: V, _ i: V, _ j: V, _ k: V, _ l: V, _ m: V, _ n: V, _ o: V,
             _ p: V, _ q: V, _ r: V, _ s: V, _ t: V, _ u: V) -> V {
    rtTuple([a, b, c, d, e, f, g, h, i, j, k, l, m, n, o, p, q, r, s, t, u])
}
func Tuple22(_ a: V, _ b: V, _ c: V, _ d: V, _ e: V, _ f: V, _ g: V, _ h: V, _ i: V, _ j: V, _ k: V, _ l: V, _ m: V, _ n: V, _ o: V,
             _ p: V, _ q: V, _ r: V, _ s: V, _ t: V, _ u: V, _ v: V) -> V {
    rtTuple([a, b, c, d, e, f, g, h, i, j, k, l, m, n, o, p, q, r, s, t, u, v])
}

// MARK: - partial functions

/// A partial function: the closure that runs its cases, and beside it (`_def`) the one that says whether a case takes a
/// value.
func _partial(_ whole: V, _ takes: V) -> V { whole["_def"] = takes; return whole }
func _pfEmpty() -> V {
    _partial(rtClosure({ _, args in try RtThrow(MatchError_new(args[V.vInt(0)])) }, .vNull), rtClosure({ _, _ in .vBool(false) }, .vNull))
}
func _pfDefined(_ pf: V, _ x: V) throws -> V {
    let takes = pf["_def"]
    if case .vNull = takes {
        // (a collection read as one, `_mapAsFn` and its kin)
        let env = pf[Name.n_env]
        if rtHas(env, Name.n_m) { return _mapHas(env[Name.n_m], x) }
        if rtHas(env, Name.n_xs) { return _isDefinedAt(env[Name.n_xs], x) }
        return .vBool(true)
    }
    return try RtCall(takes, x)
}
func _pfApplyOrElse(_ pf: V, _ x: V, _ other: V) throws -> V {
    try RtCall(try _pfDefined(pf, x).rtTrue ? pf : other, x)
}
func _pfOrElse(_ a: V, _ b: V) -> V {
    _partial(rtClosure({ _, args in try _pfApplyOrElse(a, args[V.vInt(0)], b) }, rtArr([a, b])),
             rtClosure({ _, args in
                 let x = args[V.vInt(0)]
                 return try _pfDefined(a, x).rtTrue ? .vBool(true) : try _pfDefined(b, x)
             }, rtArr([a, b])))
}
func _pfLift(_ pf: V) -> V {
    rtClosure({ _, args in
        let x = args[V.vInt(0)]
        return try _pfDefined(pf, x).rtTrue ? _someOf(try RtCall(pf, x)) : .vNull
    }, rtArr([pf]))
}

// MARK: - class tags and patterns

/// A ClassTag: what `case tag(x)` asks of a value, by its class's tag (`isa`), by what kind of value it is, or, for a
/// class the runtime has no more of, whether it is there.
func _classTag(_ name: V, _ kind: V) -> V { rtObj(["_tag": name, "_kind": kind]) }
func _tagHas(_ tag: V, _ x: V) -> V {
    switch rtS(tag["_kind"]) {
    case "isa": return RtIsA(x, tag["_tag"])
    case "there": return .vBool(!rtNone(x))
    case "", "any": return .vBool(true)
    default: return RtTypeIs(x, tag["_kind"])
    }
}
// MARK: - fabric's Json, the tests the family was missing

func _json_isBool(_ j: V) -> V { _json_isBoolean(j) }
func _json_isInt(_ j: V) -> V { if case .vInt = j { return .vBool(true) }; return .vBool(false) }
func _json_isDec(_ j: V) -> V { if case .vDbl = j { return .vBool(true) }; return .vBool(false) }

// MARK: - Promise and Future: how one ends, as a Try

/// Its outcome, once it is done.
private func rtOutcome(_ f: V) -> V { rtHas(f, Name.n_error) ? Failure(f[Name.n_error]) : Success(f[Name.n_value]) }
private func rtSettle(_ p: V, _ outcome: V) throws {
    if rtIsRight(outcome) { _ = try _promiseSuccess(p, outcome[Name.n_value]); return }
    p[Name.n_done] = .vBool(true)
    p[Name.n_error] = outcome[Name.n_exception]
    p[Name.n_callbacks] = rtArr([])
    try rtTellWatchers(p)
}
/// Those waiting for the end, whichever it is (`_futureOnComplete`).
func rtTellWatchers(_ p: V) throws {
    let watchers = rtItems(p["watchers"])
    if watchers.isEmpty { return }
    p["watchers"] = rtArr([])
    for w in watchers { _ = try RtCall(w, rtOutcome(p)) }
}
func _promiseDone(_ p: V) -> V { .vBool(p[Name.n_done].rtTrue) }
func _promiseTry(_ p: V, _ outcome: V) throws -> V {
    if p[Name.n_done].rtTrue { return .vBool(false) }
    try rtSettle(p, outcome)
    return .vBool(true)
}
func _promiseComplete(_ p: V, _ outcome: V) throws -> V {
    if !(try _promiseTry(p, outcome)).rtTrue {
        try RtThrow(rtException("IllegalStateException", "Promise already completed."))
    }
    return p
}
func _futureFromTry(_ outcome: V) throws -> V { try _promiseComplete(Promise_new(), outcome) }
func _futureOf(_ v: V) throws -> V { try _futureFromTry(Success(v)) }
func _futureFailed(_ e: V) throws -> V { try _futureFromTry(Failure(e)) }
/// Ended as `f` is, unless it has ended by then.
func _promiseCompleteWith(_ p: V, _ f: V) throws -> V {
    _ = try _futureOnComplete(f, rtClosure({ _, args in try _promiseTry(p, args[V.vInt(0)]) }, rtArr([p])))
    return p
}
/// `f.failed`: what `f` failed with, and a failure where it did not.
func _futureFailure(_ f: V) throws -> V {
    try rtFutureThen(f, [], { outcome in
        rtIsRight(outcome) ? Failure(rtException("NoSuchElementException", "Future.failed not completed with a throwable."))
            : Success(outcome[Name.n_exception])
    }, plain: true)
}
func _futureForeach(_ f: V, _ cl: V) throws -> V { try _futureOnSuccess(f, cl) }
func _futureOnComplete(_ f: V, _ cl: V) throws -> V {
    if f[Name.n_done].rtTrue { _ = try RtCall(cl, rtOutcome(f)) }
    else { f["watchers"] = _append(f["watchers"], cl) }
    return .vNull
}
/// A Future that ends as `next` says of how `f` did: `next` is given its outcome, and answers with a Future or, `plain`,
/// a Try. What `next` throws is the new one's failure.
func rtFutureThen(_ f: V, _ keep: [V], _ next: @escaping (V) throws -> V, plain: Bool) throws -> V {
    let r = Promise_new()
    _ = try _futureOnComplete(f, rtClosure({ _, args in
        let answer: V
        do { answer = try next(args[V.vInt(0)]) } catch let error as RtError {
            try rtSettle(r, Failure(error.v))
            return .vNull
        }
        if plain { try rtSettle(r, answer); return .vNull }
        return try _futureOnComplete(answer, rtClosure({ _, a in try rtSettle(r, a[V.vInt(0)]); return .vNull }, rtArr([r])))
    }, rtArr([r] + keep)))
    return r
}
func _futureFlatMap(_ f: V, _ cl: V) throws -> V {
    try rtFutureThen(f, [cl], { rtIsRight($0) ? try RtCall(cl, $0[Name.n_value]) : try _futureFromTry($0) }, plain: false)
}
func _futureRecover(_ f: V, _ pf: V, _ with: Bool) throws -> V {
    try rtFutureThen(f, [pf], { outcome in
        let taken = rtIsRight(outcome) ? false : try _pfDefined(pf, outcome[Name.n_exception]).rtTrue
        if !taken { return with ? try _futureFromTry(outcome) : outcome }
        let r = try RtCall(pf, outcome[Name.n_exception])
        return with ? r : Success(r)
    }, plain: !with)
}
/// The values of all of them, in their order, or the first failure.
func _futureSequence(_ fs: V) throws -> V {
    let all = rtItems(fs), r = Promise_new()
    if all.isEmpty { return try _futureOf(rtArr([])) }
    let values = rtArr(Array(repeating: .vNull, count: all.count))
    var left = all.count
    for (i, f) in all.enumerated() {
        _ = try _futureOnComplete(f, rtClosure({ _, args in
            let outcome = args[V.vInt(0)]
            if !rtIsRight(outcome) { return try _promiseTry(r, outcome) }
            _ = _arrSet(values, i, outcome[Name.n_value])
            left -= 1
            return left == 0 ? try _promiseTry(r, Success(values)) : .vNull
        }, rtArr([r, values])))
    }
    return r
}

// MARK: - rapid.Task

/// `Task.sequence`: each task run once the one before it is done, and all of their values; the first failure ends it.
/// Those that complete at once are gone through in a loop: a call inside a call for each overflowed the stack.
func RapidTaskObj_sequence(_ tasks: V) -> V {
    RtTask([tasks]) { cb in
        try RtSequence(rtItems(tasks), cb, tasks).run()
        return .vNull
    }
}
private final class RtSequence {
    private let all: [V]
    private let cb: V
    private let keep: [V]
    private let values = rtArr([])
    private var at = 0
    private var looping = false
    private var done = false
    private var failed = false

    init(_ all: [V], _ cb: V, _ tasks: V) {
        self.all = all
        self.cb = cb
        keep = [cb, tasks, values]
    }
    func run() throws {
        looping = true
        while at < all.count {
            done = false
            _ = try RapidTask_run(all[at], RtCb(keep) { ok, v in try self.next(rtB(ok), v); return .vNull })
            if failed { return }
            if !done { looping = false; return }   // (it goes on from `next`, when this one is)
        }
        looping = false
        try rtCall(cb, true, values)
    }
    private func next(_ ok: Bool, _ v: V) throws {
        if !ok { failed = true; try rtCall(cb, false, v); return }
        if case .vArr(let a) = values { a.items.append(v) }
        at += 1
        done = true
        if !looping { try run() }
    }
}

// MARK: - the machine

/// `sys.env`.
