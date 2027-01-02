// everyui: Java's and Scala's text, numbers and bytes for the Swift the compiler emits, beside ScalaRuntime.swift: what
// String, StringOps, StringBuilder, Regex, Formatter, BigDecimal, BigInt, Random, Base64, URI and the byte streams and
// buffers do on the JVM, value for value.
//
// A String here is Swift's, which cannot hold half of a surrogate pair, and a Char a String of one character. Lengths and
// places are counted in UTF-16 units, as Java counts them; a cut that falls inside a pair keeps the pair whole, on the
// side it starts on.
//
// What has a type of its own in the library and no form of its own in `V` (a StringBuilder, a Regex, a BigDecimal) is an
// object of Swift's (`V.vRef`, a `RtLib`), which says its text and what it equals. None of them holds a value of the
// program's that the cycle collector would have to see.

import Foundation

// MARK: - values of a library's types

class RtLib {
    /// Its `toString`.
    var said: String { "\(type(of: self))" }
    /// Scala's `==` with a value that is not this very object.
    func same(_ other: V) -> Bool { false }
}
/// Whether two values are equal where one of them is a library's: `BigDecimal(1) == 1` too, as Scala's `==` has it.
func rtLibSame(_ l: V, _ r: V) -> Bool {
    if case .vRef(let o) = l, let x = o as? RtLib { return x.same(r) }
    if case .vRef(let o) = r, let x = o as? RtLib { return x.same(l) }
    return false
}
/// A value as the library's type the program says it is; null, or anything else, throws as a null does on the JVM.
func rtLib<T: RtLib>(_ v: V, _ type: T.Type) throws -> T {
    if case .vRef(let o) = v, let x = o as? T { return x }
    throw rtFailed("NullPointerException", "no \(type) here, but \(rtKindName(v))")
}
func rtFailed(_ cls: String, _ message: String) -> RtError { RtError(v: rtException(cls, message)) }

// MARK: - UTF-16 units

func rtUnits(_ s: V) -> [UInt16] { Array(rtS(s).utf16) }
private func text(_ u: ArraySlice<UInt16>) -> V { .vStr(String(decoding: u, as: UTF16.self)) }
/// A place to cut at, moved on by one where it is inside a surrogate pair.
private func cut(_ u: [UInt16], _ at: Int) -> Int {
    let i = max(0, min(at, u.count))
    return i > 0 && i < u.count && UTF16.isTrailSurrogate(u[i]) && UTF16.isLeadSurrogate(u[i - 1]) ? i + 1 : i
}

// MARK: - String and StringOps

/// `equalsIgnoreCase`: character by character, by their upper cases or their lower, never by a language's rules
/// ("ß" is not "SS").
func _strSameCase(_ a: V, _ b: V) -> V {
    guard case .vStr(let x) = a, case .vStr(let y) = b else { return .vBool(false) }
    return .vBool(rtSameCase(x, y))
}
func rtSameCase(_ a: String, _ b: String) -> Bool {
    if a == b { return true }
    var x = a.unicodeScalars.makeIterator(), y = b.unicodeScalars.makeIterator()
    while true {
        guard let p = x.next() else { return y.next() == nil }
        guard let q = y.next() else { return false }
        if p == q { continue }
        if p.isASCII && q.isASCII {
            guard p.value | 0x20 == q.value | 0x20, (97...122).contains(p.value | 0x20) else { return false }
        } else if p.properties.uppercaseMapping != q.properties.uppercaseMapping &&
                    p.properties.lowercaseMapping != q.properties.lowercaseMapping {
            return false
        }
    }
}
/// A String's lines, parted by "\n", "\r" or "\r\n" (`linesIterator`), or each with what ends it (`kept`,
/// `linesWithSeparators`): none of an empty String, and none after a last line's end.
func rtLines(_ s: V, _ kept: Bool) -> [String] {
    let u = rtUnits(s)
    var lines: [String] = [], i = 0
    while i < u.count {
        let start = i
        while i < u.count && u[i] != 10 && u[i] != 13 { i += 1 }
        var end = i
        if i < u.count {
            i += u[i] == 13 && i + 1 < u.count && u[i + 1] == 10 ? 2 : 1
            if kept { end = i }
        }
        lines.append(String(decoding: u[start..<end], as: UTF16.self))
    }
    return lines
}
func _strLines(_ s: V) -> V { rtArr(rtLines(s, false).map { .vStr($0) }) }
func _strLinesKept(_ s: V) -> V { rtArr(rtLines(s, true).map { .vStr($0) }) }
/// `stripMargin(c)`: each line without what is blank before its first `c`, and without that `c`.
func _stripMargin(_ s: V, _ margin: V) -> V {
    let c = rtUnits(margin).first
    return .vStr(rtLines(s, true).map { line -> String in
        let u = Array(line.utf16)
        guard let at = u.firstIndex(where: { $0 > 32 }), u[at] == c else { return line }
        return String(decoding: u[(at + 1)...], as: UTF16.self)
    }.joined())
}
func _stripLineEnd(_ s: V) -> V {
    var u = rtUnits(s)
    if u.last == 10 { u.removeLast(); if u.last == 13 { u.removeLast() } } else if u.last == 13 { u.removeLast() }
    return text(u[...])
}
/// `grouped(n)`: pieces of `n`, the last of what is left; none of an empty String.
func _strGrouped(_ s: V, _ n: V) throws -> V { try _strSliding(s, n, n) }
/// `sliding(n, step)`: pieces of `n`, each `step` on from the one before, to the first that reaches the end.
func _strSliding(_ s: V, _ n: V, _ step: V) throws -> V {
    let u = rtUnits(s), size = rtInt(n), by = rtInt(step)
    guard size > 0, by > 0 else { throw rtFailed("IllegalArgumentException", "size=\(size) and step=\(by), but both must be positive") }
    var out: [V] = [], i = 0
    while i < u.count {
        let from = cut(u, i), to = max(from, cut(u, i + size))
        out.append(text(u[from..<to]))
        if size != by && i + size >= u.count { break }
        i += by
    }
    return rtArr(out)
}
func _strSpan(_ s: V, _ test: V) throws -> V {
    let cs = rtChars(s)
    let at = try cs.firstIndex { !(try RtCall(test, $0).rtTrue) } ?? cs.count
    return Tuple2(_strJoin(rtArr(Array(cs[..<at]))), _strJoin(rtArr(Array(cs[at...]))))
}
func _strPartition(_ s: V, _ test: V) throws -> V {
    let parts = try _partition(s, test)
    return Tuple2(_strJoin(parts[Name.n__1]), _strJoin(parts[Name.n__2]))
}
func _strSplitAt(_ s: V, _ n: V) -> V {
    let halves = rtStrSplit(rtS(s), rtInt(n))
    return Tuple2(.vStr(halves.0), .vStr(halves.1))
}
func _strTakeRight(_ s: V, _ n: V) -> V {
    let u = rtUnits(s)
    return text(u[cut(u, u.count - max(0, rtInt(n)))...])
}
/// `lastIndexWhere(p, end)`: the last place at or before `end` of a character that passes the test, or -1.
func _strLastIndexWhere(_ s: V, _ test: V, _ end: V) throws -> V {
    var at = 0
    let placed = rtS(s).unicodeScalars.map { c -> (Int, V) in
        defer { at += c.utf16.count }
        return (at, .vStr(String(c)))
    }
    for (i, c) in placed.reversed() where i <= rtInt(end) {
        if try RtCall(test, c).rtTrue { return .vInt(i) }
    }
    return .vInt(-1)
}
func _strPadTo(_ s: V, _ n: V, _ c: V) -> V {
    let short = rtInt(n) - rtInt(rtLen(s))
    return short <= 0 ? s : .vStr(rtS(s) + String(repeating: rtCharOrString(c), count: short))
}
/// Java's `strip`: what Character.isWhitespace answers yes to taken off the start (`leading`), the end (`trailing`) or
/// both, where `trim` takes off what is not above a space.
func _strStrip(_ s: V, _ leading: V, _ trailing: V) -> V {
    var cs = Substring(rtS(s)).unicodeScalars
    if leading.rtTrue { while let c = cs.first, _ch_isWhitespace(.vStr(String(c))).rtTrue { cs.removeFirst() } }
    if trailing.rtTrue { while let c = cs.last, _ch_isWhitespace(.vStr(String(c))).rtTrue { cs.removeLast() } }
    return .vStr(String(cs))
}
func _strBlank(_ s: V) -> V { .vBool(rtS(_strStrip(s, .vBool(true), .vBool(true))).isEmpty) }
/// A StringBuilder's `charAt`, of its text.
func _strCharAt(_ s: V, _ i: V) throws -> V { try rtCharAt(s, i) }
/// `regionMatches(ignoreCase, i, other, j, n)`.
func _regionMatches(_ ignoreCase: V, _ s: V, _ i: V, _ other: V, _ j: V, _ n: V) -> V {
    let a = rtUnits(s), b = rtUnits(other), from = rtInt(i), at = rtInt(j), count = rtInt(n)
    guard from >= 0, at >= 0, from + count <= a.count, at + count <= b.count else { return .vBool(false) }
    if count <= 0 { return .vBool(true) }
    let x = a[from..<(from + count)], y = b[at..<(at + count)]
    if !ignoreCase.rtTrue { return .vBool(x.elementsEqual(y)) }
    return .vBool(rtSameCase(String(decoding: x, as: UTF16.self), String(decoding: y, as: UTF16.self)))
}
/// Java's `compareTo`: the first units that differ, one less the other, or else the lengths'.
func rtJavaCompare(_ a: String, _ b: String) -> Int {
    var x = a.utf16.makeIterator(), y = b.utf16.makeIterator()
    while let p = x.next() {
        guard let q = y.next() else { return a.utf16.count - b.utf16.count }
        if p != q { return Int(p) - Int(q) }
    }
    return a.utf16.count - b.utf16.count
}
func _strCompareCase(_ a: V, _ b: V) -> V {
    func plain(_ v: V) -> String { rtS(v).unicodeScalars.map { $0.properties.uppercaseMapping.lowercased() }.joined() }
    return .vInt(rtJavaCompare(plain(a), plain(b)))
}
/// Java's `String.hashCode`, in an Int's 32 bits.
func rtTextHash(_ s: String) -> Int32 { s.utf16.reduce(Int32(0)) { $0 &* 31 &+ Int32($1) } }
func _strHash(_ s: V) -> V { .vInt(Int(rtTextHash(rtS(s)))) }
/// `codePointAt(i)`: the whole character that starts there, or the half of one a place inside a pair has.
func _codePointAt(_ s: V, _ i: V) throws -> V {
    let u = rtUnits(s), at = rtInt(i)
    guard u.indices.contains(at) else {
        throw rtFailed("StringIndexOutOfBoundsException", "Index \(at) out of bounds for length \(u.count)")
    }
    if UTF16.isLeadSurrogate(u[at]), at + 1 < u.count, UTF16.isTrailSurrogate(u[at + 1]) {
        return .vInt(0x10000 + ((Int(u[at]) - 0xD800) << 10) + (Int(u[at + 1]) - 0xDC00))
    }
    return .vInt(Int(u[at]))
}
func _codePointCount(_ s: V, _ from: V, _ to: V) throws -> V {
    let u = rtUnits(s), a = rtInt(from), b = rtInt(to)
    guard a >= 0, a <= b, b <= u.count else { throw rtFailed("IndexOutOfBoundsException", "begin \(a), end \(b), length \(u.count)") }
    var n = b - a
    for i in a..<b where i > a && UTF16.isTrailSurrogate(u[i]) && UTF16.isLeadSurrogate(u[i - 1]) { n -= 1 }
    return .vInt(n)
}
func _strToBoolOpt(_ s: V) -> V {
    switch rtS(s).lowercased() {
    case "true": return .vBool(true)
    case "false": return .vBool(false)
    default: return .vNull
    }
}
func _strToBool(_ s: V) throws -> V {
    let b = _strToBoolOpt(s)
    if case .vNull = b { throw rtFailed("IllegalArgumentException", "For input string: \"\(rtS(s))\"") }
    return b
}

// MARK: - StringBuilder (Scala's and Java's)

final class RtBuilder: RtLib {
    var text: String
    init(_ text: String) { self.text = text }
    override var said: String { text }
}
func rtBuilder(_ v: V) throws -> RtBuilder { try rtLib(v, RtBuilder.self) }
func _sb(_ start: V = .vNull) -> V { .vRef(RtBuilder(rtS(start))) }
/// Anything added as its text, and an Array of Chars, or another collection of them, as the Chars it holds.
func _sbAppend(_ sb: V, _ x: V) throws -> V {
    let b = try rtBuilder(sb)
    switch x {
    case .vStr(let s): b.text += s
    case .vArr(let a): for c in a.items { b.text += rtS(c) }
    case .vNull: b.text += "null"
    default: b.text += rtS(x)
    }
    return sb
}
func _sbText(_ sb: V) throws -> V { .vStr(try rtBuilder(sb).text) }
func _sbClear(_ sb: V) throws -> V {
    try rtBuilder(sb).text = ""
    return .vNull
}
/// `setLength(n)`: cut to `n`, or filled out to it with NULs.
func _sbSetLength(_ sb: V, _ n: V) throws -> V {
    let b = try rtBuilder(sb), u = Array(b.text.utf16), size = rtInt(n)
    guard size >= 0 else { throw rtFailed("StringIndexOutOfBoundsException", "String index out of range: \(size)") }
    if size <= u.count { b.text = String(decoding: u[..<size], as: UTF16.self) }
    else { b.text += String(repeating: "\0", count: size - u.count) }
    return .vNull
}
/// What is from `a` to `b` given up for `x`'s text (`insert`, `delete`, `deleteCharAt`, `replace`, `setCharAt`); an end
/// past the text's is the text's.
func _sbReplace(_ sb: V, _ a: V, _ b: V, _ x: V) throws -> V {
    let builder = try rtBuilder(sb)
    var u = Array(builder.text.utf16)
    let from = rtInt(a), to = min(rtInt(b), u.count)
    guard from >= 0, from <= to else {
        throw rtFailed("StringIndexOutOfBoundsException", "start \(from), end \(rtInt(b)), length \(u.count)")
    }
    u.replaceSubrange(from..<to, with: Array(rtS(x).utf16))
    builder.text = String(decoding: u, as: UTF16.self)
    return sb
}
func _sbReverse(_ sb: V) throws -> V {
    let b = try rtBuilder(sb)
    b.text = String(String.UnicodeScalarView(b.text.unicodeScalars.reversed()))
    return sb
}

// MARK: - Character

private func scalar(_ c: V) -> UInt32 {
    if case .vInt(let n) = c { return UInt32(truncatingIfNeeded: n) }
    return rtS(c).unicodeScalars.first?.value ?? 0
}
func _ch_isISOControl(_ c: V) -> V {
    let n = scalar(c)
    return .vBool((n < 0x20 || (0x7F...0x9F).contains(n)) && !rtS(c).isEmpty)
}
func _ch_isControl(_ c: V) -> V { _ch_isISOControl(c) }
/// Whether a Char is half of a surrogate pair: one here is the whole pair, and answers for both of its halves.
func _ch_isSurrogate(_ c: V) -> V { .vBool(scalar(c) > 0xFFFF) }
/// `Character.digit(c, radix)`, and Scala's `asDigit` (radix 36): the digit a character stands for, or -1.
func _chDigit(_ c: V, _ radix: V) -> V {
    let n = scalar(c), r = rtInt(radix)
    var d = -1
    if (48...57).contains(n) { d = Int(n) - 48 }
    else if (97...122).contains(n | 0x20) && n < 128 { d = Int(n | 0x20) - 87 }
    else if n >= 128, let p = Unicode.Scalar(n)?.properties, p.numericType == .decimal { d = Int(p.numericValue ?? -1) }
    return .vInt(d < r ? d : -1)
}
func _chForDigit(_ d: V, _ radix: V) -> V {
    let n = rtInt(d)
    return .vStr(n >= 0 && n < rtInt(radix) && n < 36 ? String(n, radix: 36) : "\0")
}
/// `Character.charCount`: how many UTF-16 units a character takes.
func _cpWidth(_ c: V) -> V { .vInt(scalar(c) >= 0x10000 ? 2 : 1) }
/// A character by its code, as text (`Character.toString(code)`), and as an Array of Chars (`toChars`), of the one Char it
/// is here.
func _cpText(_ c: V) throws -> V {
    if case .vStr = c { return c }
    let n = rtInt(c)
    guard n >= 0, n <= 0x10FFFF else {
        throw rtFailed("IllegalArgumentException", "Not a valid Unicode code point: 0x" + String(n, radix: 16).uppercased())
    }
    return .vStr(Unicode.Scalar(UInt32(n)).map { String(Character($0)) } ?? "\u{FFFD}")
}
func _cpChars(_ c: V) throws -> V { rtArr([try _cpText(c)]) }
/// `Character.getType`, by the numbers Java gives the kinds of character.
func _chType(_ c: V) -> V {
    guard let s = Unicode.Scalar(scalar(c)) else { return .vInt(19) }
    let kind: Int
    switch s.properties.generalCategory {
    case .uppercaseLetter: kind = 1
    case .lowercaseLetter: kind = 2
    case .titlecaseLetter: kind = 3
    case .modifierLetter: kind = 4
    case .otherLetter: kind = 5
    case .nonspacingMark: kind = 6
    case .enclosingMark: kind = 7
    case .spacingMark: kind = 8
    case .decimalNumber: kind = 9
    case .letterNumber: kind = 10
    case .otherNumber: kind = 11
    case .spaceSeparator: kind = 12
    case .lineSeparator: kind = 13
    case .paragraphSeparator: kind = 14
    case .control: kind = 15
    case .format: kind = 16
    case .privateUse: kind = 18
    case .surrogate: kind = 19
    case .dashPunctuation: kind = 20
    case .openPunctuation: kind = 21
    case .closePunctuation: kind = 22
    case .connectorPunctuation: kind = 23
    case .otherPunctuation: kind = 24
    case .mathSymbol: kind = 25
    case .currencySymbol: kind = 26
    case .modifierSymbol: kind = 27
    case .otherSymbol: kind = 28
    case .initialPunctuation: kind = 29
    case .finalPunctuation: kind = 30
    default: kind = 0
    }
    return .vInt(kind)
}

// MARK: - regular expressions
//
// Java's patterns, read by NSRegularExpression, which is ICU's. The two differ where a pattern the JVM takes means
// something else there, so each is written again (`rtIcu`) before it is compiled:
// - `\d`, `\w`, `\s`, `\b` and the POSIX classes (`\p{Cntrl}`, `\p{Punct}` …) are ASCII's in Java and all of Unicode's in
//   ICU: a no-break space is no `\s` in Java, and "é" no `\w`.
// - a `}` with no `{` before it is itself in Java and an error in ICU.
// - the flags `u`, `d` and `U` are not ICU's; the last makes Java's classes Unicode's, as ICU's are.
// - `\p{InGreek}` is a block, and `\p{IsHan}` a script, a category or a property.

private let asciiClasses: [String: String] = [
    "Lower": "a-z", "Upper": "A-Z", "ASCII": "\\x00-\\x7F", "Alpha": "a-zA-Z", "Digit": "0-9", "Alnum": "a-zA-Z0-9",
    "Punct": "!-/:-@\\[-`\\{-~", "Graph": "!-~", "Print": "\\x20-~", "Blank": "\\x20\\t", "Cntrl": "\\x00-\\x1F\\x7F",
    "XDigit": "0-9a-fA-F", "Space": "\\x20\\t\\n\\x0B\\f\\r",
]

/// A Java pattern as ICU reads the same thing.
func rtIcu(_ pattern: String) -> String {
    let p = Array(pattern.unicodeScalars)
    var out = String.UnicodeScalarView()
    func put(_ s: String) { out.append(contentsOf: s.unicodeScalars) }
    var i = 0, depth = 0, unicode = false
    /// A class of ASCII's, as a set of its own, which a set may hold; a `-` right after one in a set is itself, where
    /// ICU would take it for a difference.
    func ascii(_ of: String, _ not: Bool) {
        put(not ? "[^" : "[")
        put(of)
        put("]")
        if depth > 0 && i < p.count && p[i] == "-" && i + 1 < p.count && p[i + 1] != "]" { put("\\-"); i += 1 }
    }
    while i < p.count {
        let c = p[i]
        i += 1
        if c == "\\" {
            guard i < p.count else { out.append(c); break }
            let e = p[i]
            i += 1
            switch e {
            case "Q":
                // as far as \E, each character as itself
                while i < p.count && !(p[i] == "\\" && i + 1 < p.count && p[i + 1] == "E") {
                    let q = p[i]
                    if q.isASCII && !q.properties.isAlphabetic && !("0"..."9").contains(q) && q.value > 32 { put("\\") }
                    else if q.value <= 32 { put("\\x" + (q.value < 16 ? "0" : "") + String(q.value, radix: 16)); i += 1; continue }
                    out.append(q)
                    i += 1
                }
                i = min(p.count, i + 2)
            case "d" where !unicode: ascii("0-9", false)
            case "D" where !unicode: ascii("0-9", true)
            case "w" where !unicode: ascii("a-zA-Z_0-9", false)
            case "W" where !unicode: ascii("a-zA-Z_0-9", true)
            case "s" where !unicode: ascii(asciiClasses["Space"]!, false)
            case "S" where !unicode: ascii(asciiClasses["Space"]!, true)
            case "b" where !unicode && depth == 0:
                put("(?:(?<=[a-zA-Z_0-9])(?![a-zA-Z_0-9])|(?<![a-zA-Z_0-9])(?=[a-zA-Z_0-9]))")
            case "B" where !unicode && depth == 0:
                put("(?:(?<=[a-zA-Z_0-9])(?=[a-zA-Z_0-9])|(?<![a-zA-Z_0-9])(?![a-zA-Z_0-9]))")
            case "p", "P":
                var name = ""
                if i < p.count && p[i] == "{" {
                    i += 1
                    while i < p.count && p[i] != "}" { name.unicodeScalars.append(p[i]); i += 1 }
                    i += 1
                } else if i < p.count {
                    name = String(p[i])
                    i += 1
                }
                if let of = asciiClasses[name], !unicode { ascii(of, e == "P"); break }
                if name.hasPrefix("In") { name = "blk=" + String(name.dropFirst(2)) }
                else if name.hasPrefix("Is") { name = String(name.dropFirst(2)) }
                put("\\" + String(e) + "{" + name + "}")
            default:
                out.append(c)
                out.append(e)
            }
        } else if depth > 0 {
            if c == "[" {
                depth += 1
                out.append(c)
                if i < p.count && p[i] == "^" { out.append(p[i]); i += 1 }
                if i < p.count && p[i] == "]" { put("\\]"); i += 1 }
            } else {
                if c == "]" { depth -= 1 }
                out.append(c)
            }
        } else if c == "[" {
            depth = 1
            out.append(c)
            if i < p.count && p[i] == "^" { out.append(p[i]); i += 1 }
            if i < p.count && p[i] == "]" { put("\\]"); i += 1 }
        } else if c == "{" {
            // how many times, copied whole
            out.append(c)
            while i < p.count && p[i] != "}" { out.append(p[i]); i += 1 }
            if i < p.count { out.append(p[i]); i += 1 }
        } else if c == "}" {
            put("\\}")
        } else if c == "(" && i + 1 < p.count && p[i] == "?" && (p[i + 1] == "-" || p[i + 1].properties.isAlphabetic) {
            var j = i + 1, on = true, flags = ""
            while j < p.count && (p[j] == "-" || p[j].properties.isAlphabetic) {
                if p[j] == "-" { on = false }
                if p[j] == "U" { unicode = on } else if p[j] != "u" && p[j] != "d" { flags.unicodeScalars.append(p[j]) }
                j += 1
            }
            if flags == "-" { flags = "" }
            let group = j < p.count && p[j] == ":"
            if group || !flags.isEmpty { put("(?" + flags + (group ? ":" : ")")) }
            i = min(p.count, j + 1)
        } else {
            out.append(c)
        }
    }
    return String(out)
}

/// A Pattern, and Scala's Regex, which is one: `whole` where it takes only the whole of a text (`matches`, `case r(x)`),
/// as a Regex does unless it is `unanchored`.
final class RtRegex: RtLib {
    let source: String
    let flags: Int
    let whole: Bool
    let rx: NSRegularExpression
    private var full: NSRegularExpression?

    init(_ source: String, _ flags: Int = 0, whole: Bool = true) throws {
        self.source = source
        self.flags = flags
        self.whole = whole
        // Pattern.LITERAL
        rx = try RtRegex.made(flags & 16 != 0 ? NSRegularExpression.escapedPattern(for: source) : rtIcu(source), flags, source)
    }
    private init(_ of: RtRegex, whole: Bool) {
        source = of.source
        flags = of.flags
        self.whole = whole
        rx = of.rx
        full = of.full
    }
    private static func made(_ icu: String, _ flags: Int, _ source: String) throws -> NSRegularExpression {
        var options: NSRegularExpression.Options = []
        if flags & 1 != 0 { options.insert(.useUnixLineSeparators) }
        if flags & 2 != 0 { options.insert(.caseInsensitive) }
        if flags & 4 != 0 { options.insert(.allowCommentsAndWhitespace) }
        if flags & 8 != 0 { options.insert(.anchorsMatchLines) }
        if flags & 32 != 0 { options.insert(.dotMatchesLineSeparators) }
        do { return try NSRegularExpression(pattern: icu, options: options) }
        catch { throw rtFailed("PatternSyntaxException", "not a pattern: " + source) }
    }
    func anchored(_ whole: Bool) -> RtRegex { RtRegex(self, whole: whole) }

    override var said: String { source }

    private static var known: [String: RtRegex] = [:]
    /// The Regex of a pattern, made once: a `replaceAll` in a list's rows is asked for its own at each of them.
    static func of(_ source: String) throws -> RtRegex {
        if let r = known[source] { return r }
        let r = try RtRegex(source)
        if known.count >= 512 { known.removeAll() }
        known[source] = r
        return r
    }

    /// The first match at or after `from`; the whole text is still what `^`, `$` and what looks around see.
    func first(_ s: NSString, _ from: Int = 0, at: Bool = false) -> RtMatch? {
        guard from <= s.length else { return nil }
        var options: NSRegularExpression.MatchingOptions = [.withTransparentBounds, .withoutAnchoringBounds]
        if at { options.insert(.anchored) }
        return rx.firstMatch(in: s as String, options: options, range: NSRange(location: from, length: s.length - from))
            .map { RtMatch(s, $0, self) }
    }
    func all(_ s: NSString) -> [RtMatch] {
        Baton.apart { rx.matches(in: s as String, range: NSRange(location: 0, length: s.length)) }.map { RtMatch(s, $0, self) }
    }
    /// The match of the whole text.
    func entire(_ s: NSString) throws -> RtMatch? {
        let r: NSRegularExpression
        if let known = full { r = known } else {
            r = try RtRegex.made("\\A(?:" + rx.pattern + (flags & 4 != 0 ? "\n" : "") + ")\\z", flags & ~16, source)
            full = r
        }
        return r.firstMatch(in: s as String, range: NSRange(location: 0, length: s.length)).map { RtMatch(s, $0, self) }
    }
    /// What a Regex's own `matches` and `case r(a, b)` go by.
    func taken(_ s: NSString) throws -> RtMatch? { whole ? try entire(s) : first(s) }
}

/// A match (Scala's Match, Java's MatchResult).
final class RtMatch: RtLib {
    let text: NSString
    let found: NSTextCheckingResult
    let regex: RtRegex
    init(_ text: NSString, _ found: NSTextCheckingResult, _ regex: RtRegex) {
        self.text = text
        self.found = found
        self.regex = regex
    }
    override var said: String { text.substring(with: found.range) }
    func range(_ i: Int) throws -> NSRange {
        guard i >= 0, i < found.numberOfRanges else { throw rtFailed("IndexOutOfBoundsException", "No group \(i)") }
        return found.range(at: i)
    }
    /// A group's text; null where it took no part in the match.
    func group(_ r: NSRange) -> V { r.location == NSNotFound ? .vNull : .vStr(text.substring(with: r)) }
    func group(_ i: Int) throws -> V { group(try range(i)) }
    var groups: [V] { (1..<max(1, found.numberOfRanges)).map { group(found.range(at: $0)) } }
}

/// Java's Matcher: a pattern going through a text, and what it found last.
final class RtMatcher: RtLib {
    let regex: RtRegex
    var text: NSString
    var last: RtMatch?
    var ended = false
    init(_ regex: RtRegex, _ text: NSString) {
        self.regex = regex
        self.text = text
    }
    func find() -> Bool {
        if ended { return false }
        // after a match of nothing the next is looked for one place on
        let from = last.map { $0.found.range.location + max(1, $0.found.range.length) } ?? 0
        last = regex.first(text, from)
        ended = last == nil
        return !ended
    }
}

func rtRegex(_ re: V) throws -> RtRegex { try rtLib(re, RtRegex.self) }
private func ns(_ s: V) -> NSString { rtS(s) as NSString }
private func matched(_ m: V) throws -> RtMatch {
    if case .vRef(let o) = m, let r = o as? RtMatcher {
        guard let last = r.last else { throw rtFailed("IllegalStateException", "No match found") }
        return last
    }
    return try rtLib(m, RtMatch.self)
}
private func match(_ m: RtMatch?) -> V { m.map { V.vRef($0) } ?? .vNull }

func _regex(_ pattern: V) throws -> V { .vRef(try RtRegex.of(rtS(pattern))) }
func _regexFlags(_ pattern: V, _ flags: V) throws -> V { .vRef(try RtRegex(rtS(pattern), rtInt(flags))) }
func _regexAnchored(_ re: V, _ whole: V) throws -> V { .vRef(try rtRegex(re).anchored(whole.rtTrue)) }
func _regexText(_ re: V) throws -> V { .vStr(try rtRegex(re).source) }
/// The first match in a text, or None: as a Match (`findFirstMatchIn`) and as its text (`findFirstIn`).
func _regexFirstMatch(_ re: V, _ s: V) throws -> V { match(try rtRegex(re).first(ns(s))) }
func _regexFind(_ re: V, _ s: V) throws -> V { try rtRegex(re).first(ns(s)).map { V.vStr($0.said) } ?? .vNull }
/// The match at the very start of a text (`findPrefixMatchOf`), or its text (`findPrefixOf`).
func _regexPrefixMatch(_ re: V, _ s: V) throws -> V { match(try rtRegex(re).first(ns(s), at: true)) }
func _regexPrefix(_ re: V, _ s: V) throws -> V { try rtRegex(re).first(ns(s), at: true).map { V.vStr($0.said) } ?? .vNull }
/// Every match in a text, each after the one before: their texts (`findAllIn`) and the Matches (`findAllMatchIn`).
func _regexAll(_ re: V, _ s: V) throws -> V { rtArr(try rtRegex(re).all(ns(s)).map { .vStr($0.said) }) }
func _regexAllMatches(_ re: V, _ s: V) throws -> V { rtArr(try rtRegex(re).all(ns(s)).map { .vRef($0) }) }
func _regexIs(_ re: V, _ s: V) throws -> V { .vBool(try rtRegex(re).taken(ns(s)) != nil) }
/// What each `case r(a, b)` of the program last took apart, by the number the emitter gave the pattern: the names it binds
/// are read after its test, each by itself.
private enum RegexCases {
    static var last: [Int: (regex: RtRegex, text: String, groups: [V])] = [:]
    /// (the worker's apart from the main thread's, which may come to the same pattern between its test and its names)
    static func at(_ id: V) -> Int { Baton.away ? -1 - rtInt(id) : rtInt(id) }
}
private func caseGroups(_ r: RtRegex, _ s: V) throws -> [V]? {
    if case .vRef(let o) = s, let m = o as? RtMatch {
        // a Match found by this Regex is taken apart as it is, and another's by its text
        return m.regex.source == r.source ? m.groups : try r.taken(m.said as NSString)?.groups
    }
    if case .vNull = s { return nil }
    return try r.taken(ns(s))?.groups
}
/// The test of `case r(a, b)`: whether the Regex takes the value, and has as many groups as the pattern has names (`open`,
/// as many or more, with a `rest*` at its end).
func _regexCase(_ id: V, _ re: V, _ s: V, _ count: V, _ open: V) throws -> V {
    let r = try rtRegex(re), n = rtInt(count)
    guard let groups = try caseGroups(r, s), open.rtTrue ? groups.count >= n : groups.count == n else { return .vBool(false) }
    RegexCases.last[RegexCases.at(id)] = (r, rtS(s), groups)
    return .vBool(true)
}
private func caseLast(_ id: V, _ s: V) -> [V] {
    guard let last = RegexCases.last[RegexCases.at(id)] else { return [] }
    // the same pattern run again in between, by a guard that comes back to it
    if last.text != rtS(s), let groups = try? caseGroups(last.regex, s) { return groups }
    return last.groups
}
func _regexCaseGroup(_ id: V, _ s: V, _ i: V) -> V { rtArg(caseLast(id, s), rtInt(i)) }
func _regexCaseRest(_ id: V, _ s: V, _ from: V) -> V { rtArr(Array(caseLast(id, s).dropFirst(rtInt(from)))) }

/// A replacement's text for a match, as Java reads one: `$1` a group by its number (as many digits as make one there is),
/// `${name}` by its name, and a backslash the character after it as it is.
private func filled(_ r: [Unicode.Scalar], _ m: RtMatch) throws -> String {
    var out = "", i = 0
    while i < r.count {
        let c = r[i]
        i += 1
        if c == "\\" {
            guard i < r.count else { throw rtFailed("IllegalArgumentException", "character to be escaped is missing") }
            out.unicodeScalars.append(r[i])
            i += 1
        } else if c == "$" {
            guard i < r.count else { throw rtFailed("IllegalArgumentException", "Illegal group reference: group index is missing") }
            if r[i] == "{" {
                guard let end = r[i...].firstIndex(of: "}") else {
                    throw rtFailed("IllegalArgumentException", "named capturing group is missing trailing '}'")
                }
                let name = String(String.UnicodeScalarView(r[(i + 1)..<end]))
                out += rtS(m.group(m.found.range(withName: name)))
                i = end + 1
            } else {
                guard ("0"..."9").contains(r[i]) else { throw rtFailed("IllegalArgumentException", "Illegal group reference") }
                var n = Int(r[i].value) - 48
                i += 1
                while i < r.count, ("0"..."9").contains(r[i]), n * 10 + Int(r[i].value) - 48 < m.found.numberOfRanges {
                    n = n * 10 + Int(r[i].value) - 48
                    i += 1
                }
                out += rtS(try m.group(n))
            }
        } else {
            out.unicodeScalars.append(c)
        }
    }
    return out
}
/// `text` with each of `found` given up for what `by` says, or kept where it says nothing.
private func replaced(_ text: NSString, _ found: [RtMatch], _ by: (RtMatch) throws -> V) throws -> V {
    if found.isEmpty { return .vStr(text as String) }
    var out = "", at = 0
    for m in found {
        rtSafe()
        let r = m.found.range
        out += text.substring(with: NSRange(location: at, length: r.location - at))
        let with = try by(m)
        if case .vNull = with { out += m.said } else { out += try filled(Array(rtS(with).unicodeScalars), m) }
        at = r.location + r.length
    }
    return .vStr(out + text.substring(from: at))
}
/// `replaceAllIn` and `replaceFirstIn`, by a replacement or by what a function of the Match gives; `replaceSomeIn`, whose
/// function may answer None.
func _regexReplace(_ re: V, _ s: V, _ by: V, _ all: V) throws -> V {
    let r = try rtRegex(re), t = ns(s)
    let found = all.rtTrue ? r.all(t) : r.first(t).map { [$0] } ?? []
    if case .vStr = by { return try replaced(t, found) { _ in by } }
    return try replaced(t, found) { try RtCall(by, .vRef($0)) }
}
/// A String's own `replaceAll` and `replaceFirst`.
func _strReplaceAll(_ s: V, _ pattern: V, _ by: V, _ all: V) throws -> V { try _regexReplace(try _regex(pattern), s, by, all) }
func _strMatches(_ s: V, _ pattern: V) throws -> V { .vBool(try RtRegex.of(rtS(pattern)).entire(ns(s)) != nil) }
func _regexSplit(_ re: V, _ s: V, _ limit: V) throws -> V { rtSplit(ns(s), "", try rtRegex(re).rx, rtInt(limit)) }
/// `Pattern.quote`: a pattern of the very characters given.
func _regexQuote(_ s: V) -> V {
    .vStr("\\Q" + rtS(s).replacingOccurrences(of: "\\E", with: "\\E\\\\E\\Q") + "\\E")
}
/// `Matcher.quoteReplacement`: a replacement of them.
func _regexQuoteReplacement(_ s: V) -> V {
    .vStr(rtS(s).replacingOccurrences(of: "\\", with: "\\\\").replacingOccurrences(of: "$", with: "\\$"))
}

/// A match's group by its number (0 the whole of it) or its name; where one starts and ends, -1 where it took no part.
func _matchGroup(_ m: V, _ i: V) throws -> V {
    let r = try matched(m)
    if case .vStr(let name) = i { return r.group(r.found.range(withName: name)) }
    return try r.group(rtInt(i))
}
func _matchStart(_ m: V, _ i: V) throws -> V {
    let r = try matched(m).range(rtInt(i))
    return .vInt(r.location == NSNotFound ? -1 : r.location)
}
func _matchEnd(_ m: V, _ i: V) throws -> V {
    let r = try matched(m).range(rtInt(i))
    return .vInt(r.location == NSNotFound ? -1 : r.location + r.length)
}
func _matchGroups(_ m: V) throws -> V { rtArr(try matched(m).groups) }
func _matchCount(_ m: V) throws -> V {
    if case .vRef(let o) = m, let r = o as? RtMatcher { return .vInt(r.regex.rx.numberOfCaptureGroups) }
    return .vInt(try matched(m).found.numberOfRanges - 1)
}
func _matchBefore(_ m: V) throws -> V { let r = try matched(m); return .vStr(r.text.substring(to: r.found.range.location)) }
func _matchAfter(_ m: V) throws -> V {
    let r = try matched(m)
    return .vStr(r.text.substring(from: r.found.range.location + r.found.range.length))
}

func _matcher(_ re: V, _ s: V) throws -> V { .vRef(RtMatcher(try rtRegex(re), ns(s))) }
func _matcherFind(_ m: V) throws -> V { .vBool(try rtLib(m, RtMatcher.self).find()) }
func _matcherFindFrom(_ m: V, _ from: V) throws -> V {
    let r = try rtLib(m, RtMatcher.self), at = rtInt(from)
    guard at >= 0, at <= r.text.length else { throw rtFailed("IndexOutOfBoundsException", "Illegal start index") }
    r.last = r.regex.first(r.text, at)
    r.ended = r.last == nil
    return .vBool(!r.ended)
}
/// `matches()`, and `lookingAt()` (`at`): the whole of the text, or its start.
func _matcherIs(_ m: V, _ at: V) throws -> V {
    let r = try rtLib(m, RtMatcher.self)
    r.last = at.rtTrue ? r.regex.first(r.text, at: true) : try r.regex.entire(r.text)
    r.ended = r.last == nil
    return .vBool(!r.ended)
}
func _matcherReset(_ m: V, _ s: V) throws -> V {
    let r = try rtLib(m, RtMatcher.self)
    if case .vStr = s { r.text = ns(s) }
    r.last = nil
    r.ended = false
    return m
}
func _matcherReplace(_ m: V, _ by: V, _ all: V) throws -> V {
    let r = try rtLib(m, RtMatcher.self)
    return try _regexReplace(.vRef(r.regex), .vStr(r.text as String), by, all)
}

// MARK: - numbers as Java writes and reads them

/// The fewest digits that are a positive fraction and no other, and where its point is: 0.DIGITS times ten to `point`.
func rtDigits(_ d: Double) -> (digits: String, point: Int) {
    var said = "\(d)", power = 0
    if let e = said.firstIndex(where: { $0 == "e" || $0 == "E" }) {
        power = Int(said[said.index(after: e)...]) ?? 0
        said = String(said[..<e])
    }
    let parts = said.split(separator: ".", omittingEmptySubsequences: false)
    var digits = parts.joined(), point = parts[0].count + power
    let zeros = digits.prefix { $0 == "0" }.count
    digits.removeFirst(zeros)
    point -= zeros
    while digits.last == "0" { digits.removeLast() }
    return digits.isEmpty ? ("0", 1) : (digits, point)
}
private func zeros(_ n: Int) -> String { String(repeating: "0", count: max(0, n)) }
/// Java's Double.toString: `12.5` from a thousandth to ten million, `1.25E7` and `5.0E-4` outside.
func rtJavaDouble(_ d: Double) -> String {
    if d.isNaN { return "NaN" }
    if d.isInfinite { return d > 0 ? "Infinity" : "-Infinity" }
    let sign = d.sign == .minus ? "-" : "", a = abs(d)
    if a == 0 { return sign + "0.0" }
    let (digits, point) = rtDigits(a)
    if a >= 1e-3 && a < 1e7 {
        if point <= 0 { return sign + "0." + zeros(-point) + digits }
        if digits.count <= point { return sign + digits + zeros(point - digits.count) + ".0" }
        return sign + String(digits.prefix(point)) + "." + String(digits.dropFirst(point))
    }
    let rest = digits.count == 1 ? "0" : String(digits.dropFirst())
    return sign + String(digits.prefix(1)) + "." + rest + "E" + String(point - 1)
}
/// A whole number in an Int's 32 bits, or a Long's 64 (`width`): Ints are added and multiplied in 64 here, their low 32
/// always right, and what reads them as a number takes those.
private func wide(_ n: V, _ width: V) -> Int { rtInt(width) == 32 ? Int(Int32(truncatingIfNeeded: rtInt(n))) : rtInt(n) }
private func bits(_ n: V, _ width: V) -> UInt64 {
    rtInt(width) == 32 ? UInt64(UInt32(truncatingIfNeeded: rtInt(n))) : UInt64(bitPattern: Int64(rtInt(n)))
}
private func fromBits(_ u: UInt64, _ width: V) -> V {
    .vInt(rtInt(width) == 32 ? Int(Int32(truncatingIfNeeded: u)) : Int(Int64(bitPattern: u)))
}
/// `Integer.parseInt(s, radix)` and Long's: a sign and digits, nothing else, in the type's range.
func _parseWhole(_ s: V, _ radix: V, _ width: V) throws -> V {
    let r = rtInt(radix), t = rtS(s)
    if let n = Int(t, radix: r), rtInt(width) == 64 || Int(Int32(truncatingIfNeeded: n)) == n { return .vInt(n) }
    throw rtFailed("NumberFormatException", "For input string: \"\(t)\"" + (r == 10 ? "" : " under radix \(r)"))
}
/// `Integer.toString(n, radix)` and Long's, and (`unsigned`) toUnsignedString, toBinaryString and toOctalString.
func _wholeText(_ n: V, _ radix: V, _ width: V, _ unsigned: V) -> V {
    let r = (2...36).contains(rtInt(radix)) ? rtInt(radix) : 10
    return .vStr(unsigned.rtTrue ? String(bits(n, width), radix: r) : String(wide(n, width), radix: r))
}
func _highestBit(_ n: V, _ width: V) -> V {
    let u = bits(n, width)
    return u == 0 ? .vInt(0) : fromBits(1 << UInt64(63 - u.leadingZeroBitCount), width)
}
func _lowestBit(_ n: V, _ width: V) -> V { let u = bits(n, width); return fromBits(u & (~u &+ 1), width) }
func _leadingZeros(_ n: V, _ width: V) -> V { .vInt(bits(n, width).leadingZeroBitCount - (64 - rtInt(width))) }
func _trailingZeros(_ n: V, _ width: V) -> V { .vInt(min(rtInt(width), bits(n, width).trailingZeroBitCount)) }
func _bitCount(_ n: V, _ width: V) -> V { .vInt(bits(n, width).nonzeroBitCount) }
func _rotateRight(_ n: V, _ by: V, _ width: V) -> V {
    let w = UInt64(rtInt(width)), u = bits(n, width), k = UInt64(truncatingIfNeeded: rtInt(by)) & (w - 1)
    return k == 0 ? fromBits(u, width) : fromBits(u >> k | u << (w - k), width)
}
func _rotateLeft(_ n: V, _ by: V, _ width: V) -> V { _rotateRight(n, .vInt(0 &- rtInt(by)), width) }
func _unsignedQuot(_ a: V, _ b: V, _ width: V) throws -> V {
    let by = bits(b, width)
    if by == 0 { throw rtFailed("ArithmeticException", "/ by zero") }
    return fromBits(bits(a, width) / by, width)
}
func _unsignedRem(_ a: V, _ b: V, _ width: V) throws -> V {
    let by = bits(b, width)
    if by == 0 { throw rtFailed("ArithmeticException", "/ by zero") }
    return fromBits(bits(a, width) % by, width)
}
func _unsignedCompare(_ a: V, _ b: V, _ width: V) -> V {
    let x = bits(a, width), y = bits(b, width)
    return .vInt(x < y ? -1 : (x > y ? 1 : 0))
}
/// `math.floorMod` and `floorDiv`: rounded down, so what is left has the divisor's sign.
func _floorMod(_ a: V, _ b: V, _ width: V) throws -> V {
    let x = wide(a, width), y = wide(b, width)
    if y == 0 { throw rtFailed("ArithmeticException", "/ by zero") }
    if y == -1 { return .vInt(0) }
    let r = x % y
    return .vInt(r != 0 && (r < 0) != (y < 0) ? r + y : r)
}
func _floorDiv(_ a: V, _ b: V, _ width: V) throws -> V {
    let x = wide(a, width), y = wide(b, width)
    if y == 0 { throw rtFailed("ArithmeticException", "/ by zero") }
    if y == -1 { return .vInt(0 &- x) }
    let q = x / y
    return .vInt(x % y != 0 && (x < 0) != (y < 0) ? q - 1 : q)
}
func _rint(_ x: V) -> V { .vDbl(rtDouble(x).rounded(.toNearestOrEven)) }
func _toRadians(_ x: V) -> V { .vDbl(rtDouble(x) * 0.017453292519943295) }
func _toDegrees(_ x: V) -> V { .vDbl(rtDouble(x) * 57.29577951308232) }
/// The other functions of `scala.math` and `java.lang.Math`, by their names.
func _math(_ name: V, _ x: V) -> V {
    let d = rtDouble(x)
    switch rtS(name) {
    case "asin": return .vDbl(asin(d))
    case "acos": return .vDbl(acos(d))
    case "sinh": return .vDbl(sinh(d))
    case "cosh": return .vDbl(cosh(d))
    case "tanh": return .vDbl(tanh(d))
    case "cbrt": return .vDbl(cbrt(d))
    case "log10": return .vDbl(log10(d))
    case "log1p": return .vDbl(log1p(d))
    case "expm1": return .vDbl(expm1(d))
    default: return .vDbl(d.ulp)
    }
}
func _hypot(_ x: V, _ y: V) -> V { .vDbl(hypot(rtDouble(x), rtDouble(y))) }
/// A number's sign: a whole number's as one, a fraction's as a fraction (NaN and either zero as they are).
func _signum(_ x: V) -> V {
    if case .vDbl(let d) = x { return .vDbl(d > 0 ? 1 : (d < 0 ? -1 : d)) }
    return .vInt(rtInt(x).signum())
}
/// `Double.compare`: NaN after everything and itself, and -0.0 before 0.0.
func _dblCompare(_ a: V, _ b: V) -> V {
    let x = rtDouble(a), y = rtDouble(b)
    if x < y { return .vInt(-1) }
    if x > y { return .vInt(1) }
    if x.isNaN || y.isNaN { return .vInt(x.isNaN == y.isNaN ? 0 : (x.isNaN ? 1 : -1)) }
    return .vInt(x.sign == y.sign ? 0 : (x.sign == .minus ? -1 : 1))
}
func _isInfinite(_ x: V) -> V { .vBool(rtDouble(x).isInfinite) }
func _isFinite(_ x: V) -> V { .vBool(rtDouble(x).isFinite) }
func _doubleBits(_ x: V) -> V {
    let d = rtDouble(x)
    return .vInt(Int(Int64(bitPattern: d.isNaN ? 0x7ff8000000000000 : d.bitPattern)))
}
func _bitsDouble(_ n: V) -> V { .vDbl(Double(bitPattern: UInt64(bitPattern: Int64(rtInt(n))))) }
func _nanoTime() -> V { .vInt(Int(truncatingIfNeeded: DispatchTime.now().uptimeNanoseconds)) }

/// The hash of a value as the JVM gives it for a String, a number, a truth, a tuple and an Option (`some`: the Option of
/// it, None where it is null); a list's or an object's is the same for equal ones, and is not the JVM's number.
func rtHash(_ v: V) -> Int32 {
    switch v {
    case .vNull: return 0
    case .vBool(let b): return b ? 1231 : 1237
    case .vInt(let n): return Int32(truncatingIfNeeded: n) == n ? Int32(n) : Int32(truncatingIfNeeded: n ^ (n >> 32))
    case .vDbl(let d):
        if d == d.rounded(), abs(d) < 9e18 { return rtHash(.vInt(Int(d))) }
        let u = d.isNaN ? 0x7ff8000000000000 : d.bitPattern
        return Int32(truncatingIfNeeded: u ^ (u >> 32))
    case .vStr(let s): return rtTextHash(s)
    case .vArr(let a): return a.items.reduce(1) { $0 &* 31 &+ rtHash($1) }
    case .vObj(let o):
        if rtHas(v, Name.n__1) && !rtHas(v, Name.n__cls) {
            var all: [V] = []
            while let x = o.find("_\(all.count + 1)") { all.append(x) }
            return hashed("Tuple\(all.count)", all)
        }
        if case .vArr(let fields) = v[Name.n__fields] { return hashed(rtS(v[Name.n__cls]), fields.items.map { v[rtS($0)] }) }
        return Int32(truncatingIfNeeded: ObjectIdentifier(o).hashValue)
    case .vRef(let o): return (o as? RtLib).map { rtTextHash($0.said) } ?? Int32(truncatingIfNeeded: ObjectIdentifier(o).hashValue)
    case .vFn(let f): return Int32(truncatingIfNeeded: ObjectIdentifier(f).hashValue)
    }
}
/// MurmurHash3.caseClassHash: a case class's or a tuple's, by its name and what it holds.
private func hashed(_ name: String, _ all: [V]) -> Int32 {
    func turned(_ x: UInt32, _ by: UInt32) -> UInt32 { x << by | x >> (32 - by) }
    func mixed(_ h: UInt32, _ data: Int32) -> UInt32 {
        let k = turned(UInt32(bitPattern: data) &* 0xcc9e2d51, 15) &* 0x1b873593
        return turned(h ^ k, 13) &* 5 &+ 0xe6546b64
    }
    if all.isEmpty { return rtTextHash(name) }
    var h = all.reduce(mixed(0xcafebabe, rtTextHash(name))) { mixed($0, rtHash($1)) } ^ UInt32(all.count)
    h = (h ^ (h >> 16)) &* 0x85ebca6b
    h = (h ^ (h >> 13)) &* 0xc2b2ae35
    return Int32(bitPattern: h ^ (h >> 16))
}
func _hashOf(_ v: V) -> V { .vInt(Int(rtHash(v))) }
func _hashOfOption(_ v: V) -> V {
    if case .vNull = v { return .vInt(Int(rtTextHash("None"))) }
    return .vInt(Int(hashed("Some", [v])))
}

// MARK: - BigInt and BigDecimal
//
// A BigDecimal keeps its scale ("0.50" is said as it was written, and `setScale(2)` as many places as it was given), which
// Foundation's Decimal does not, nor holds it more than 38 digits, so both are written here: a whole number of any size, and
// how many of its digits are after the point.

/// A whole number of any size: its sign, and its magnitude in digits of 32 bits, the least first and the last never 0.
struct RtWhole {
    var negative = false
    var digits: [UInt32] = []

    init() {}
    init(_ digits: [UInt32], _ negative: Bool) {
        self.digits = digits
        while self.digits.last == 0 { self.digits.removeLast() }
        self.negative = negative && !self.digits.isEmpty
    }
    init(_ n: Int) {
        let m = n.magnitude
        self.init([UInt32(truncatingIfNeeded: m), UInt32(truncatingIfNeeded: m >> 32)], n < 0)
    }
    /// A sign and digits in a radix, at least one of them; nil for anything else.
    init?(_ said: String, _ radix: Int) {
        var text = Substring(said), negative = false
        if let c = text.first, c == "-" || c == "+" { negative = c == "-"; text = text.dropFirst() }
        if text.isEmpty { return nil }
        var n = RtWhole()
        for c in text {
            guard c.isASCII, let d = c.hexOr36, d < radix else { return nil }
            n = n.times(UInt32(radix), plus: UInt32(d))
        }
        self.init(n.digits, negative)
    }
    /// Bytes, the greatest first: a magnitude, or in two's complement (`signed`).
    init(bytes: [UInt8], signed: Bool) {
        let negative = signed && (bytes.first ?? 0) >= 128
        var ds: [UInt32] = [], carry: UInt32 = 1
        for (i, b) in bytes.reversed().enumerated() {
            var x = UInt32(b)
            if negative { x = (~x & 255) + carry; carry = x >> 8; x &= 255 }
            if i % 4 == 0 { ds.append(x) } else { ds[i / 4] |= x << UInt32(i % 4 * 8) }
        }
        self.init(ds, negative)
    }

    var isZero: Bool { digits.isEmpty }
    var signum: Int { isZero ? 0 : (negative ? -1 : 1) }
    var negated: RtWhole { RtWhole(digits, !negative) }
    var magnitude: RtWhole { RtWhole(digits, false) }
    var bitLength: Int { digits.isEmpty ? 0 : digits.count * 32 - digits.last!.leadingZeroBitCount }

    fileprivate func times(_ by: UInt32, plus: UInt32) -> RtWhole {
        var out: [UInt32] = [], carry = UInt64(plus)
        out.reserveCapacity(digits.count + 1)
        for d in digits {
            let x = UInt64(d) * UInt64(by) + carry
            out.append(UInt32(truncatingIfNeeded: x))
            carry = x >> 32
        }
        out.append(UInt32(carry))
        return RtWhole(out, negative)
    }
    /// The magnitude's quotient by a digit, and what is left.
    fileprivate func over(_ by: UInt32) -> (RtWhole, UInt32) {
        var out = digits, left: UInt64 = 0
        for i in digits.indices.reversed() {
            let x = left << 32 | UInt64(digits[i])
            out[i] = UInt32(x / UInt64(by))
            left = x % UInt64(by)
        }
        return (RtWhole(out, false), UInt32(left))
    }
    /// Which magnitude is greater: -1, 0 or 1.
    static func compared(_ a: [UInt32], _ b: [UInt32]) -> Int {
        if a.count != b.count { return a.count < b.count ? -1 : 1 }
        for i in a.indices.reversed() where a[i] != b[i] { return a[i] < b[i] ? -1 : 1 }
        return 0
    }
    func compare(_ o: RtWhole) -> Int {
        if negative != o.negative { return negative ? -1 : 1 }
        let c = RtWhole.compared(digits, o.digits)
        return negative ? -c : c
    }
    private static func sum(_ a: [UInt32], _ b: [UInt32]) -> [UInt32] {
        var out: [UInt32] = [], carry: UInt64 = 0
        for i in 0..<max(a.count, b.count) {
            let x = UInt64(i < a.count ? a[i] : 0) + UInt64(i < b.count ? b[i] : 0) + carry
            out.append(UInt32(truncatingIfNeeded: x))
            carry = x >> 32
        }
        out.append(UInt32(carry))
        return out
    }
    /// `a` less `b`, which is no greater.
    private static func difference(_ a: [UInt32], _ b: [UInt32]) -> [UInt32] {
        var out = a, borrow: Int64 = 0
        for i in a.indices {
            var x = Int64(a[i]) - Int64(i < b.count ? b[i] : 0) - borrow
            borrow = x < 0 ? 1 : 0
            if x < 0 { x += 1 << 32 }
            out[i] = UInt32(x)
        }
        return out
    }
    static func + (a: RtWhole, b: RtWhole) -> RtWhole {
        if a.negative == b.negative { return RtWhole(sum(a.digits, b.digits), a.negative) }
        return compared(a.digits, b.digits) >= 0 ? RtWhole(difference(a.digits, b.digits), a.negative)
            : RtWhole(difference(b.digits, a.digits), b.negative)
    }
    static func - (a: RtWhole, b: RtWhole) -> RtWhole { a + b.negated }
    static func * (a: RtWhole, b: RtWhole) -> RtWhole {
        if a.isZero || b.isZero { return RtWhole() }
        var out = [UInt32](repeating: 0, count: a.digits.count + b.digits.count)
        for i in a.digits.indices {
            var carry: UInt64 = 0
            for j in b.digits.indices {
                let x = UInt64(a.digits[i]) * UInt64(b.digits[j]) + UInt64(out[i + j]) + carry
                out[i + j] = UInt32(truncatingIfNeeded: x)
                carry = x >> 32
            }
            out[i + b.digits.count] = UInt32(carry)
        }
        return RtWhole(out, a.negative != b.negative)
    }
    /// The quotient cut toward zero, and what is left, with the sign of what was divided. Not by zero.
    func dividing(_ by: RtWhole) -> (RtWhole, RtWhole) {
        if RtWhole.compared(digits, by.digits) < 0 { return (RtWhole(), self) }
        if by.digits.count == 1 {
            let (q, r) = over(by.digits[0])
            return (RtWhole(q.digits, negative != by.negative), RtWhole([r], negative))
        }
        // a bit at a time: the numbers here are a few digits long, and divided seldom
        var q = [UInt32](repeating: 0, count: digits.count), left = RtWhole()
        let divisor = by.magnitude
        for i in (0..<bitLength).reversed() {
            left = left.times(2, plus: digits[i / 32] >> UInt32(i % 32) & 1)
            if RtWhole.compared(left.digits, divisor.digits) >= 0 {
                left = left - divisor
                q[i / 32] |= 1 << UInt32(i % 32)
            }
        }
        return (RtWhole(q, negative != by.negative), RtWhole(left.digits, negative))
    }
    /// Shifted left by `n` bits, or right (rounded down, as a shift of a negative number is) where it is less than 0.
    func shifted(_ n: Int) -> RtWhole {
        if n >= 0 {
            let some = UInt32(n % 32), moved = some == 0 ? self : times(1 << some, plus: 0)
            return RtWhole([UInt32](repeating: 0, count: n / 32) + moved.digits, negative)
        }
        let by = RtWhole(1).shifted(-n)
        let (q, r) = dividing(by)
        return negative && !r.isZero ? q - RtWhole(1) : q
    }
    /// Its two's complement in `count` digits, and a number read back from one.
    private func complement(_ count: Int) -> [UInt32] {
        var out = digits + [UInt32](repeating: 0, count: count - digits.count)
        if negative {
            var carry: UInt64 = 1
            for i in out.indices {
                let x = UInt64(~out[i]) + carry
                out[i] = UInt32(truncatingIfNeeded: x)
                carry = x >> 32
            }
        }
        return out
    }
    func bitwise(_ o: RtWhole, _ op: (UInt32, UInt32) -> UInt32) -> RtWhole {
        let count = max(digits.count, o.digits.count) + 1
        let out = zip(complement(count), o.complement(count)).map { op($0, $1) }
        return out.last! >> 31 == 0 ? RtWhole(out, false) : RtWhole(RtWhole(out, true).complement(count), true)
    }
    /// The low 64 bits, as `toLong` takes them.
    var long: Int {
        let d = complement(max(2, digits.count + 1))
        return Int(Int64(bitPattern: UInt64(d[1]) << 32 | UInt64(d[0])))
    }
    /// `toByteArray`: two's complement, the greatest first, in as few bytes as hold its sign too.
    var bytes: [UInt8] {
        let count = (negative ? (self + RtWhole(1)).bitLength : bitLength) / 8 + 1
        let d = complement(max(digits.count + 1, count / 4 + 1))
        return (0..<count).reversed().map { UInt8(truncatingIfNeeded: d[$0 / 4] >> UInt32($0 % 4 * 8)) }
    }
    func text(_ radix: Int = 10) -> String {
        if isZero { return "0" }
        // as many of the radix's digits at a time as a digit here holds
        var power = radix, places = 1
        while power * radix < 1 << 32 { power *= radix; places += 1 }
        var left = magnitude, parts: [String] = []
        while !left.isZero {
            let (q, r) = left.over(UInt32(power))
            let part = String(r, radix: radix)
            parts.append(q.isZero ? part : zeros(places - part.count) + part)
            left = q
        }
        return (negative ? "-" : "") + parts.reversed().joined()
    }
    static func ten(_ power: Int) -> RtWhole {
        var n = RtWhole(1), left = power
        while left > 0 {
            let by = min(9, left)
            n = n.times(UInt32(pow(10.0, Double(by))), plus: 0)
            left -= by
        }
        return n
    }
    /// How many decimal digits it has, 1 for 0.
    var places: Int { magnitude.text().count }
}
private extension Character {
    /// The digit an ASCII letter or digit is, to 35.
    var hexOr36: Int? {
        guard let a = asciiValue else { return nil }
        if (48...57).contains(a) { return Int(a) - 48 }
        return (97...122).contains(a | 0x20) ? Int(a | 0x20) - 87 : nil
    }
}

/// `n / d` rounded to a whole number as java.math.RoundingMode `mode` says.
private func rounded(_ n: RtWhole, _ d: RtWhole, _ mode: String) throws -> RtWhole {
    let (q, r) = n.dividing(d)
    if r.isZero { return q }
    let negative = n.negative != d.negative
    let half = RtWhole.compared(r.times(2, plus: 0).digits, d.digits)
    let up: Bool
    switch mode {
    case "UP": up = true
    case "DOWN": up = false
    case "CEILING": up = !negative
    case "FLOOR": up = negative
    case "HALF_UP": up = half >= 0
    case "HALF_DOWN": up = half > 0
    case "HALF_EVEN": up = half > 0 || half == 0 && (q.digits.first ?? 0) & 1 == 1
    default: throw rtFailed("ArithmeticException", "Rounding necessary")
    }
    return up ? q + RtWhole(negative ? -1 : 1) : q
}

/// A BigDecimal, `n` over ten to the `scale`; or a BigInt (`big`), its scale 0.
final class RtNumber: RtLib {
    let n: RtWhole
    let scale: Int
    let big: Bool
    init(_ n: RtWhole, _ scale: Int = 0, big: Bool = false) {
        self.n = n
        self.scale = scale
        self.big = big
    }
    /// Text as Java's BigDecimal reads it: a sign, digits with a point among them or none, and a power of ten.
    init(_ said: String) throws {
        func wrong() -> RtError { rtFailed("NumberFormatException", "not a number: \"\(said)\"") }
        var body = Substring(said), power = 0
        if let e = body.firstIndex(where: { $0 == "e" || $0 == "E" }) {
            guard let p = Int(body[body.index(after: e)...]) else { throw wrong() }
            power = p
            body = body[..<e]
        }
        let parts = body.split(separator: ".", omittingEmptySubsequences: false)
        guard parts.count <= 2, let whole = RtWhole(parts.joined(), 10) else { throw wrong() }
        n = whole
        scale = (parts.count == 2 ? parts[1].count : 0) - power
        big = false
        if parts.count == 2, let c = parts[1].first, c == "-" || c == "+" { throw wrong() }
    }

    private static let mostPlaces = 34   // MathContext.DECIMAL128, which every BigDecimal of Scala's is made with
    /// Kept to as many digits as Scala's arithmetic keeps, rounded half to even.
    private func kept() throws -> RtNumber {
        if big { return self }
        var out = self
        while out.n.places > RtNumber.mostPlaces {
            let drop = out.n.places - RtNumber.mostPlaces
            out = RtNumber(try rounded(out.n, .ten(drop), "HALF_EVEN"), out.scale - drop)
        }
        return out
    }
    /// Its whole number at a scale no less than its own.
    private func at(_ s: Int) -> RtWhole { s == scale ? n : n * .ten(s - scale) }

    static func add(_ a: RtNumber, _ b: RtNumber) throws -> RtNumber {
        let s = max(a.scale, b.scale)
        return try RtNumber(a.at(s) + b.at(s), s, big: a.big && b.big).kept()
    }
    static func multiply(_ a: RtNumber, _ b: RtNumber) throws -> RtNumber {
        try RtNumber(a.n * b.n, a.scale + b.scale, big: a.big && b.big).kept()
    }
    static func divide(_ a: RtNumber, _ b: RtNumber) throws -> RtNumber {
        if a.big && b.big {
            if b.n.isZero { throw rtFailed("ArithmeticException", "BigInteger divide by zero") }
            return RtNumber(a.n.dividing(b.n).0, big: true)
        }
        if b.n.isZero { throw rtFailed("ArithmeticException", a.n.isZero ? "Division undefined" : "Division by zero") }
        let least = a.scale - b.scale
        if a.n.isZero { return RtNumber(RtWhole(), least) }
        // enough digits more than are kept, and a last one saying whether there were others
        let more = max(0, mostPlaces + 2 + b.n.places - a.n.places)
        let (q, r) = (a.n * .ten(more)).dividing(b.n)
        var out = RtNumber(q, least + more)
        if !r.isZero {
            out = RtNumber(q * RtWhole(10) + RtWhole(q.negative || q.isZero && a.n.negative != b.n.negative ? -1 : 1), out.scale + 1)
        }
        let exact = r.isZero && out.stripped(least).n.places <= mostPlaces
        return exact ? out.stripped(least) : try out.kept()
    }
    /// What is left of `a` when as many whole times `b` as go into it are taken; and that many (`quot`).
    static func remainder(_ a: RtNumber, _ b: RtNumber, quot: Bool) throws -> RtNumber {
        if b.n.isZero { throw rtFailed("ArithmeticException", a.big ? "BigInteger divide by zero" : "Division by zero") }
        let s = max(a.scale, b.scale), (q, r) = a.at(s).dividing(b.at(s))
        return quot ? RtNumber(q, big: a.big && b.big) : RtNumber(r, s, big: a.big && b.big)
    }
    static func compare(_ a: RtNumber, _ b: RtNumber) -> Int {
        let s = max(a.scale, b.scale)
        return a.at(s).compare(b.at(s))
    }
    func scaled(_ to: Int, _ mode: String) throws -> RtNumber {
        to >= scale ? RtNumber(at(to), to) : RtNumber(try rounded(n, .ten(scale - to), mode), to)
    }
    /// Without the zeros at its end, down to a scale of `least`.
    func stripped(_ least: Int = Int.min) -> RtNumber {
        if n.isZero { return RtNumber(n, max(0, least == Int.min ? 0 : least)) }
        var m = n, s = scale
        while s > least {
            let (q, r) = m.over(10)
            if r != 0 { break }
            m = RtWhole(q.digits, n.negative)
            s -= 1
        }
        return RtNumber(m, s)
    }
    /// The whole part.
    var whole: RtWhole { scale <= 0 ? at(0) : n.dividing(.ten(scale)).0 }
    var double: Double { Double(n.text() + "e" + String(-scale)) ?? 0 }
    /// In full, however many zeros that takes (`toPlainString`).
    var plain: String {
        if scale <= 0 { return n.isZero ? "0" : n.text() + zeros(-scale) }
        let digits = n.magnitude.text(), sign = n.negative ? "-" : ""
        let all = zeros(scale + 1 - digits.count) + digits
        return sign + String(all.dropLast(scale)) + "." + String(all.suffix(scale))
    }
    /// As Java says one: in full, unless its scale is negative or it is very small, then with a power of ten.
    override var said: String {
        if big || scale == 0 { return n.text() }
        let digits = n.magnitude.text(), power = digits.count - 1 - scale
        if scale >= 0 && power >= -6 { return plain }
        let rest = digits.count > 1 ? "." + String(digits.dropFirst()) : ""
        let ten = power == 0 ? "" : "E" + (power > 0 ? "+" : "") + String(power)
        return (n.negative ? "-" : "") + String(digits.prefix(1)) + rest + ten
    }
    override func same(_ other: V) -> Bool { rtNumber(other).map { RtNumber.compare(self, $0) == 0 } ?? false }
}
/// A number as a BigDecimal (a fraction by the digits it is said with, as BigDecimal(0.1) is 0.1); nil for anything else.
func rtNumber(_ v: V) -> RtNumber? {
    switch v {
    case .vRef(let o): return o as? RtNumber
    case .vInt(let i): return RtNumber(RtWhole(i))
    case .vDbl(let d): return d.isFinite ? try? RtNumber(rtJavaDouble(d)) : nil
    default: return nil
    }
}
private func number(_ v: V) throws -> RtNumber {
    if let x = rtNumber(v) { return x }
    if case .vStr(let s) = v { return try RtNumber(s) }
    throw rtFailed("NumberFormatException", "not a number: " + rtS(v))
}
/// A BigInt's operand: what is no BigInt is made one.
private func big(_ v: V) throws -> RtNumber {
    let x = try number(v)
    return x.big ? x : RtNumber(x.whole, big: true)
}
/// The two sides of an operation: a BigInt's as BigInts.
private func pair(_ a: V, _ b: V) throws -> (RtNumber, RtNumber) {
    let x = try number(a), y = try number(b)
    return x.big || y.big ? (try big(a), try big(b)) : (x, y)
}
/// `+` and the order of values one of which is a BigDecimal or a BigInt, where the emitted code adds and compares without
/// knowing it (`xs.sum`, `xs.max`, `sortBy`); nil where neither is.
func rtNumberSum(_ l: V, _ r: V) -> V? {
    guard isNumber(l) || isNumber(r), let (a, b) = try? pair(l, r), let sum = try? RtNumber.add(a, b) else { return nil }
    return .vRef(sum)
}
func rtNumberCompare(_ l: V, _ r: V) -> Int? {
    guard isNumber(l) || isNumber(r), let a = rtNumber(l), let b = rtNumber(r) else { return nil }
    return RtNumber.compare(a, b)
}
private func isNumber(_ v: V) -> Bool {
    if case .vRef(let o) = v { return o is RtNumber }
    return false
}

func _dec(_ v: V) throws -> V {
    let x = try number(v)
    return .vRef(x.big ? RtNumber(x.n) : x)
}
func _big(_ v: V) throws -> V {
    if case .vStr = v { return try _bigIn(v, .vInt(10)) }
    return .vRef(try big(v))
}
func _bigIn(_ s: V, _ radix: V) throws -> V {
    guard let n = RtWhole(rtS(s), rtInt(radix)) else { throw rtFailed("NumberFormatException", "For input string: \"\(rtS(s))\"") }
    return .vRef(RtNumber(n, big: true))
}
/// `BigInt(signum, magnitude)`, and `BigInt(bytes)` (`sign` null), the greatest byte first.
func _bigBytes(_ sign: V, _ bytes: V) throws -> V {
    var signed = true
    if case .vInt = sign { signed = false }
    let n = RtWhole(bytes: rtBytes(bytes), signed: signed)
    if !signed && rtInt(sign) == 0 && !n.isZero { throw rtFailed("NumberFormatException", "signum-magnitude mismatch") }
    return .vRef(RtNumber(!signed && rtInt(sign) < 0 ? n.negated : n, big: true))
}
func _decAdd(_ a: V, _ b: V) throws -> V { let (x, y) = try pair(a, b); return .vRef(try RtNumber.add(x, y)) }
func _decSub(_ a: V, _ b: V) throws -> V {
    let (x, y) = try pair(a, b)
    return .vRef(try RtNumber.add(x, RtNumber(y.n.negated, y.scale, big: y.big)))
}
func _decMul(_ a: V, _ b: V) throws -> V { let (x, y) = try pair(a, b); return .vRef(try RtNumber.multiply(x, y)) }
func _decDiv(_ a: V, _ b: V) throws -> V { let (x, y) = try pair(a, b); return .vRef(try RtNumber.divide(x, y)) }
func _decRem(_ a: V, _ b: V) throws -> V { let (x, y) = try pair(a, b); return .vRef(try RtNumber.remainder(x, y, quot: false)) }
func _decQuot(_ a: V, _ b: V) throws -> V { let (x, y) = try pair(a, b); return .vRef(try RtNumber.remainder(x, y, quot: true)) }
func _decCompare(_ a: V, _ b: V) throws -> V { .vInt(RtNumber.compare(try number(a), try number(b))) }
/// The greater, or the less: the first where they are equal, as Scala's are.
func _decMax(_ a: V, _ b: V) throws -> V { let (x, y) = try pair(a, b); return .vRef(RtNumber.compare(x, y) >= 0 ? x : y) }
func _decMin(_ a: V, _ b: V) throws -> V { let (x, y) = try pair(a, b); return .vRef(RtNumber.compare(x, y) <= 0 ? x : y) }
func _decNeg(_ a: V) throws -> V { let x = try number(a); return .vRef(RtNumber(x.n.negated, x.scale, big: x.big)) }
func _decAbs(_ a: V) throws -> V { let x = try number(a); return .vRef(RtNumber(x.n.magnitude, x.scale, big: x.big)) }
func _decSignum(_ a: V) throws -> V { .vInt(try number(a).n.signum) }
func _decScale(_ a: V) throws -> V { .vInt(try number(a).scale) }
func _decPrecision(_ a: V) throws -> V { .vInt(try number(a).n.places) }
func _decSetScale(_ a: V, _ to: V, _ mode: V) throws -> V { .vRef(try number(a).scaled(rtInt(to), rtS(mode))) }
func _decIsWhole(_ a: V) throws -> V { let x = try number(a); return .vBool(x.scale <= 0 || x.stripped().scale <= 0) }
/// Whether it is a whole number that a `kind` (Byte, Short, Char, Int or Long) holds.
func _decFits(_ a: V, _ kind: V) throws -> V {
    let x = try number(a), n = x.whole.long
    guard RtNumber.compare(x, RtNumber(RtWhole(n))) == 0 else { return .vBool(false) }
    switch rtS(kind) {
    case "Byte": return .vBool(Int8(exactly: n) != nil)
    case "Short": return .vBool(Int16(exactly: n) != nil)
    case "Char": return .vBool(UInt16(exactly: n) != nil)
    case "Int": return .vBool(Int32(exactly: n) != nil)
    default: return .vBool(true)
    }
}
func _decToBig(_ a: V) throws -> V { .vRef(RtNumber(try number(a).whole, big: true)) }
func _decLong(_ a: V) throws -> V { .vInt(try number(a).whole.long) }
func _decInt(_ a: V) throws -> V { .vInt(Int(Int32(truncatingIfNeeded: try number(a).whole.long))) }
func _decDouble(_ a: V) throws -> V { .vDbl(try number(a).double) }
func _decPlain(_ a: V) throws -> V { .vStr(try number(a).plain) }
func _decStrip(_ a: V) throws -> V { .vRef(try number(a).stripped()) }
func _decPow(_ a: V, _ n: V) throws -> V {
    let x = try number(a), times = rtInt(n)
    guard times >= 0 else { throw rtFailed("ArithmeticException", "Invalid operation") }
    var out = RtNumber(RtWhole(1), big: x.big)
    for _ in 0..<times { out = try RtNumber.multiply(out, x) }
    return .vRef(out)
}
func _bigShift(_ a: V, _ n: V, _ left: V) throws -> V {
    .vRef(RtNumber(try big(a).n.shifted(left.rtTrue ? rtInt(n) : 0 - rtInt(n)), big: true))
}
func _bigAnd(_ a: V, _ b: V) throws -> V { .vRef(RtNumber(try big(a).n.bitwise(try big(b).n) { $0 & $1 }, big: true)) }
func _bigOr(_ a: V, _ b: V) throws -> V { .vRef(RtNumber(try big(a).n.bitwise(try big(b).n) { $0 | $1 }, big: true)) }
func _bigXor(_ a: V, _ b: V) throws -> V { .vRef(RtNumber(try big(a).n.bitwise(try big(b).n) { $0 ^ $1 }, big: true)) }
func _bigText(_ a: V, _ radix: V) throws -> V { .vStr(try big(a).n.text(rtInt(radix))) }
func _bigToBytes(_ a: V) throws -> V { rtByteArr(try big(a).n.bytes) }
func _bigBitLength(_ a: V) throws -> V {
    let n = try big(a).n
    return .vInt(n.negative ? (n + RtWhole(1)).bitLength : n.bitLength)
}

/// A BigDecimal in JSON: a whole number or a fraction, as every other number of it is.
func _decJson(_ v: V) -> V {
    guard case .vRef(let o) = v, let x = o as? RtNumber else { return v }
    if x.stripped().scale <= 0 && x.whole.bitLength < 63 { return .vInt(x.whole.long) }
    return .vDbl(x.double)
}
func _json_asBigDecimal(_ j: V) throws -> V { try _dec(j) }
func _json_asBigInt(_ j: V) throws -> V { try _big(j) }
/// fabric's codecs of what JSON has no kind of its own for, among those of what is written as it is (`_rw`).
func rwPlainRead(_ rw: V, _ j: V) throws -> V {
    if case .vNull = j { return j }
    switch rtS(rw[Name.n_name]) {
    case "scala.math.BigDecimal": return try _dec(j)
    case "scala.math.BigInt": return try _big(j)
    default: return j
    }
}

// MARK: - Formatter: `f"…"`, `"…".format(…)`, String.format

/// Java's format strings. A fraction is rounded half up from the digits it is said with, as Java rounds it (1.005 to two
/// places is 1.01, where C's printf has 1.00).
func _format(_ format: V, _ args: V) throws -> V {
    let f = Array(rtS(format).unicodeScalars), xs = rtItems(args)
    var out = "", i = 0, next = 0, last = -1
    func digit(_ at: Int) -> Int? { at < f.count && ("0"..."9").contains(f[at]) ? Int(f[at].value) - 48 : nil }
    while i < f.count {
        if f[i] != "%" {
            out.unicodeScalars.append(f[i])
            i += 1
            continue
        }
        let start = i
        i += 1
        // %[number$][flags][width][.places]conversion
        var flags = "", width = 0, places: Int?, given: Int?
        var j = i, n = 0
        while let d = digit(j) { n = n * 10 + d; j += 1 }
        if j > i && j < f.count && f[j] == "$" { given = n - 1; i = j + 1 }
        while i < f.count, "-#+ 0,(<".unicodeScalars.contains(f[i]) { flags.unicodeScalars.append(f[i]); i += 1 }
        while let d = digit(i) { width = width * 10 + d; i += 1 }
        if i < f.count && f[i] == "." {
            i += 1
            var p = 0
            while let d = digit(i) { p = p * 10 + d; i += 1 }
            places = p
        }
        guard i < f.count else {
            throw rtFailed("UnknownFormatConversionException", "Conversion = '%'")
        }
        let conversion = f[i]
        i += 1
        func padded(_ s: String) -> String {
            let short = width - s.utf16.count
            if short <= 0 { return s }
            return flags.contains("-") ? s + String(repeating: " ", count: short) : String(repeating: " ", count: short) + s
        }
        if conversion == "n" { out += "\n"; continue }
        if conversion == "%" { out += padded("%"); continue }
        let at = flags.contains("<") ? last : (given ?? next)
        if given == nil && !flags.contains("<") { next += 1 }
        guard xs.indices.contains(at) else {
            let spec = String(String.UnicodeScalarView(f[start..<i]))
            throw rtFailed("MissingFormatArgumentException", "Format specifier '\(spec)'")
        }
        last = at
        let x = xs[at]
        /// A number's text with its sign, its thousands parted and its zeros in front, as the flags ask.
        func signed(_ digits: String, _ negative: Bool, zero: Bool = true) -> String {
            var body = digits
            if flags.contains(",") {
                let whole = Array(body.prefix { $0 != "." }), rest = body.dropFirst(whole.count)
                body = ""
                for (k, c) in whole.enumerated() {
                    if k > 0 && (whole.count - k) % 3 == 0 { body += "," }
                    body.append(c)
                }
                body.append(contentsOf: rest)
            }
            let before = negative ? (flags.contains("(") ? "(" : "-") : (flags.contains("+") ? "+" : (flags.contains(" ") ? " " : ""))
            let after = negative && flags.contains("(") ? ")" : ""
            if zero && flags.contains("0") { body = zeros(width - body.count - before.count - after.count) + body }
            return before + body + after
        }
        switch conversion {
        case "d":
            let whole = rtNumber(x).map { $0.whole } ?? RtWhole(rtInt(x))
            out += padded(signed(whole.magnitude.text(), whole.negative))
        case "x", "X", "o":
            let radix = conversion == "o" ? 8 : 16
            var said: String
            if case .vRef(let o) = x, let b = o as? RtNumber { said = b.whole.text(radix) }
            else { said = String(UInt64(bitPattern: Int64(rtInt(x))), radix: radix) }
            if flags.contains("#") { said = (radix == 8 ? "0" : "0x") + said }
            if flags.contains("0") { said = zeros(width - said.count) + said }
            out += padded(conversion == "X" ? said.uppercased() : said)
        case "f", "e", "E":
            if case .vRef(let o) = x, let b = o as? RtNumber {
                out += padded(signed(try RtNumber(b.n.magnitude, b.scale).scaled(places ?? 6, "HALF_UP").plain, b.n.negative))
                continue
            }
            let d = rtDouble(x)
            if d.isNaN { out += padded("NaN"); continue }
            let negative = d.sign == .minus
            if d.isInfinite { out += padded(signed("Infinity", negative, zero: false)); continue }
            if conversion == "f" {
                out += padded(signed(try RtNumber(rtJavaDouble(abs(d))).scaled(places ?? 6, "HALF_UP").plain, negative))
            } else {
                let said = String(format: "%.\(places ?? 6)e", abs(d))
                out += padded(signed(conversion == "E" ? said.uppercased() : said, negative))
            }
        case "s", "S":
            var said = rtS(x)
            if let p = places { said = rtStrSplit(said, p).0 }
            out += padded(conversion == "S" ? said.uppercased() : said)
        case "c", "C":
            let said = rtS(try _cpText(x))
            out += padded(conversion == "C" ? said.uppercased() : said)
        case "b", "B":
            var said = "true"
            if case .vBool(let b) = x { said = b ? "true" : "false" } else if case .vNull = x { said = "false" }
            out += padded(conversion == "B" ? said.uppercased() : said)
        default:
            throw rtFailed("UnknownFormatConversionException", "Conversion = '\(conversion)'")
        }
    }
    return .vStr(out)
}
/// An Int, a Short or a Byte written in hex or octal: its own bits alone, a negative one's as the unsigned number they
/// make (a Long's are all 64, which `_format` takes a negative number to be).
func _unsignedOf(_ n: V, _ width: V) -> V { .vInt(rtInt(n) & (1 << rtInt(width) - 1)) }

// MARK: - Random

/// java.util.Random: made with a seed it gives the numbers the JVM's gives (a linear congruence of 48 bits); made with
/// none, the system's own, as good for a key as for a die.
final class RtRandom: RtLib {
    static let shared = RtRandom(nil)
    private var seed: UInt64?
    private var gaussian: Double?
    init(_ seed: Int?) { super.init(); set(seed) }
    func set(_ to: Int?) {
        seed = to.map { (UInt64(bitPattern: Int64($0)) ^ 0x5DEECE66D) & (1 << 48 - 1) }
        gaussian = nil
    }
    func next(_ bits: Int) -> Int32 {
        guard let s = seed else { return Int32(truncatingIfNeeded: UInt32.random(in: 0...UInt32.max) >> UInt32(32 - bits)) }
        let made = (s &* 0x5DEECE66D &+ 0xB) & (1 << 48 - 1)
        seed = made
        return Int32(truncatingIfNeeded: made >> UInt64(48 - bits))
    }
    func below(_ bound: Int) throws -> Int {
        guard bound > 0 else { throw rtFailed("IllegalArgumentException", "bound must be positive") }
        let n = Int32(truncatingIfNeeded: bound), most = n &- 1
        var u = next(31)
        if n & most == 0 { return (Int(n) * Int(u)) >> 31 }
        var r = u % n
        while u &- r &+ most < 0 {
            u = next(31)
            r = u % n
        }
        return Int(r)
    }
    func long() -> Int { Int(next(32)) << 32 &+ Int(next(32)) }
    /// Scala's `nextLong(n)`.
    func long(below n: Int) throws -> Int {
        guard n > 0 else { throw rtFailed("IllegalArgumentException", "requirement failed: n must be positive") }
        var offset = 0, left = n
        while left >= 2147483647 {
            let bits = try below(2), half = left >> 1
            let part = bits & 2 == 0 ? half : left - half
            if bits & 1 == 0 { offset += left - part }
            left = part
        }
        return offset + (try below(left))
    }
    func double() -> Double { Double(Int(next(26)) << 27 + Int(next(27))) * 0x1.0p-53 }
    func normal() -> Double {
        if let g = gaussian { gaussian = nil; return g }
        while true {
            let a = 2 * double() - 1, b = 2 * double() - 1, s = a * a + b * b
            if s < 1 && s != 0 {
                let by = (-2 * log(s) / s).squareRoot()
                gaussian = b * by
                return a * by
            }
        }
    }
    func bytes(_ count: Int) -> [UInt8] {
        var out: [UInt8] = []
        while out.count < count {
            var four = next(32)
            for _ in 0..<min(4, count - out.count) {
                out.append(UInt8(truncatingIfNeeded: four))
                four >>= 8
            }
        }
        return out
    }
}
private func dice(_ r: V) -> RtRandom {
    if case .vRef(let o) = r, let x = o as? RtRandom { return x }
    return RtRandom.shared   // scala.util.Random's own
}
func _random(_ seed: V) -> V {
    if case .vInt(let n) = seed { return .vRef(RtRandom(n)) }
    return .vRef(RtRandom(nil))
}
func _randomSeed(_ r: V, _ seed: V) -> V { dice(r).set(rtInt(seed)); return .vNull }
func _randomInt(_ r: V) -> V { .vInt(Int(dice(r).next(32))) }
func _randomBelow(_ r: V, _ n: V) throws -> V { .vInt(try dice(r).below(rtInt(n))) }
func _randomLong(_ r: V) -> V { .vInt(dice(r).long()) }
func _randomLongBelow(_ r: V, _ n: V) throws -> V { .vInt(try dice(r).long(below: rtInt(n))) }
func _randomDouble(_ r: V) -> V { .vDbl(dice(r).double()) }
func _randomFloat(_ r: V) -> V { .vDbl(Double(dice(r).next(24)) / Double(1 << 24)) }
func _randomBool(_ r: V) -> V { .vBool(dice(r).next(1) != 0) }
func _randomGaussian(_ r: V) -> V { .vDbl(dice(r).normal()) }
/// `nextBytes` into an array, or as many as asked for in one made.
func _randomBytes(_ r: V, _ into: V) -> V {
    guard case .vArr(let a) = into else { return rtByteArr(dice(r).bytes(max(0, rtInt(into)))) }
    a.items = dice(r).bytes(a.items.count).map { .vInt(Int(Int8(bitPattern: $0))) }
    return .vNull
}
/// `between(a, b)` of whole numbers (an Int's, or a Long's) and of fractions.
func _randomBetween(_ r: V, _ a: V, _ b: V, _ kind: V) throws -> V {
    guard rtCompare(a, b) < 0 else { throw rtFailed("IllegalArgumentException", "requirement failed: Invalid bounds") }
    let x = dice(r)
    switch rtS(kind) {
    case "int":
        let size = rtInt(b) - rtInt(a)
        if size <= 2147483647 { return .vInt(rtInt(a) + (try x.below(size))) }
        while true { let n = Int(x.next(32)); if n >= rtInt(a) && n < rtInt(b) { return .vInt(n) } }
    case "long":
        let size = rtInt(b) &- rtInt(a)
        if size >= 0 { return .vInt(rtInt(a) + (try x.long(below: size))) }
        while true { let n = x.long(); if n >= rtInt(a) && n < rtInt(b) { return .vInt(n) } }
    default:
        let n = x.double() * (rtDouble(b) - rtDouble(a)) + rtDouble(a)
        return .vDbl(n < rtDouble(b) ? n : rtDouble(b).nextDown)
    }
}
/// `alphanumeric.take(n)`, as an array of its Chars.
func _randomAlphanumeric(_ r: V, _ n: V) throws -> V {
    let of = Array("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"), x = dice(r)
    return rtArr(try (0..<max(0, rtInt(n))).map { _ in .vStr(String(of[try x.below(of.count)])) })
}
func _randomString(_ r: V, _ n: V) throws -> V {
    let x = dice(r)
    var out = ""
    for _ in 0..<max(0, rtInt(n)) { out.unicodeScalars.append(Unicode.Scalar(UInt16(try x.below(0xD7FF) + 1))!) }
    return .vStr(out)
}
func _randomPrintable(_ r: V) throws -> V { .vStr(String(UnicodeScalar(UInt8(try dice(r).below(94) + 33)))) }
func _randomShuffle(_ r: V, _ xs: V) throws -> V {
    var items = rtItems(xs)
    for n in stride(from: items.count, to: 1, by: -1) { items.swapAt(n - 1, try dice(r).below(n)) }
    return rtArr(items)
}

// MARK: - bytes: an Array[Byte] is an array of whole numbers from -128 to 127

func rtBytes(_ b: V) -> [UInt8] { rtItems(b).map { UInt8(truncatingIfNeeded: rtInt($0)) } }
func rtByteArr<S: Sequence>(_ b: S) -> V where S.Element == UInt8 { rtArr(b.map { .vInt(Int(Int8(bitPattern: $0))) }) }
/// `new String(bytes, from, count, charset)`.
func _bytesStrPart(_ b: V, _ from: V, _ count: V, _ cs: V) throws -> V {
    let a = rtInt(from), n = rtInt(count), all = rtItems(b)
    guard a >= 0, n >= 0, a + n <= all.count else {
        throw rtFailed("StringIndexOutOfBoundsException", "offset \(a), count \(n), length \(all.count)")
    }
    return _bytesStr(rtArr(Array(all[a..<(a + n)])), cs)
}
/// `System.arraycopy`.
func _arrayCopy(_ from: V, _ at: V, _ to: V, _ into: V, _ count: V) throws -> V {
    guard case .vArr(let a) = from, case .vArr(let b) = to else { throw rtFailed("NullPointerException", "no array to copy") }
    let i = rtInt(at), j = rtInt(into), n = rtInt(count)
    guard i >= 0, j >= 0, n >= 0, i + n <= a.count, j + n <= b.count else {
        throw rtFailed("ArrayIndexOutOfBoundsException", "arraycopy: \(i) and \(j), \(n) of \(a.count) into \(b.count)")
    }
    let part = Array(a.items[i..<(i + n)])
    b.items.replaceSubrange(j..<(j + n), with: part)
    return .vNull
}
/// `Arrays.copyOfRange(xs, a, b)`, and `copyOf(xs, n)` from 0: what is past the end is `zero`.
func _arrayCopyOf(_ xs: V, _ a: V, _ b: V, _ zero: V) throws -> V {
    let all = rtItems(xs), from = rtInt(a), to = rtInt(b)
    guard from <= to else { throw rtFailed("IllegalArgumentException", "\(from) > \(to)") }
    guard from >= 0, from <= all.count else { throw rtFailed("ArrayIndexOutOfBoundsException", "Array index out of range: \(from)") }
    return rtArr(Array(all[from..<min(to, all.count)]) + Array(repeating: zero, count: max(0, to - max(from, all.count))))
}
/// `Arrays.fill(xs, a, b, x)`.
func _arrayFill(_ xs: V, _ a: V, _ b: V, _ x: V) throws -> V {
    guard case .vArr(let all) = xs else { throw rtFailed("NullPointerException", "no array to fill") }
    let from = rtInt(a), to = min(rtInt(b), all.count)
    guard from >= 0, from <= to else { throw rtFailed("IllegalArgumentException", "\(from) > \(to)") }
    for i in from..<to { all.items[i] = x }
    return .vNull
}
/// `Array.ofDim(a, b)`: arrays in arrays, the last `zero` each.
func _arrayOfDim(_ sizes: V, _ zero: V) -> V {
    func made(_ of: ArraySlice<V>) -> V {
        guard let n = of.first else { return zero }
        return rtArr((0..<max(0, rtInt(n))).map { _ in made(of.dropFirst()) })
    }
    return made(rtItems(sizes)[...])
}
/// `xs.grouped(n)` of an Array: arrays of its own, `n` each and the last what is left.
func _arrayGrouped(_ xs: V, _ n: V) throws -> V {
    let all = rtItems(xs), size = rtInt(n)
    guard size > 0 else { throw rtFailed("IllegalArgumentException", "size=\(size) and step=\(size), but both must be positive") }
    return rtArr(stride(from: 0, to: all.count, by: size).map { rtArr(Array(all[$0..<min(all.count, $0 + size)])) })
}
func _arrayTakeRight(_ xs: V, _ n: V) -> V { rtArr(Array(rtItems(xs).suffix(max(0, rtInt(n))))) }
func _arrayPadTo(_ xs: V, _ n: V, _ x: V) -> V {
    let all = rtItems(xs)
    return rtArr(all + Array(repeating: x, count: max(0, rtInt(n) - all.count)))
}

// MARK: Base64

private let base64 = Array("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".utf8)
/// An Encoder or a Decoder is its kind here: "basic", "url" or "mime", and an Encoder's with "bare" after it where it
/// writes no `=`.
func _base64Bare(_ kind: V) -> V { .vStr(rtS(kind) + " bare") }
func rtBase64(_ b: [UInt8], _ kind: String) -> [UInt8] {
    let url = kind.hasPrefix("url"), bare = kind.hasSuffix("bare")
    var out: [UInt8] = []
    out.reserveCapacity((b.count + 2) / 3 * 4)
    func put(_ i: Int) { out.append(url && i > 61 ? (i == 62 ? 45 : 95) : base64[i]) }
    var i = 0
    while i < b.count {
        if kind.hasPrefix("mime") && i > 0 && i % 57 == 0 { out.append(13); out.append(10) }
        let left = b.count - i
        let n = Int(b[i]) << 16 | (left > 1 ? Int(b[i + 1]) << 8 : 0) | (left > 2 ? Int(b[i + 2]) : 0)
        put(n >> 18)
        put(n >> 12 & 63)
        if left > 1 { put(n >> 6 & 63) } else if !bare { out.append(61) }
        if left > 2 { put(n & 63) } else if !bare { out.append(61) }
        i += 3
    }
    return out
}
func _base64Text(_ kind: V, _ bytes: V) -> V { .vStr(String(decoding: rtBase64(rtBytes(bytes), rtS(kind)), as: UTF8.self)) }
func _base64Encode(_ kind: V, _ bytes: V) -> V { rtByteArr(rtBase64(rtBytes(bytes), rtS(kind))) }
/// Decoded from a String or from bytes as Java's decoders do: "mime" passes over what is none of its characters, the
/// others refuse it; the last unit's `=` may be left out, but not one of two.
func _base64Decode(_ kind: V, _ x: V) throws -> V {
    let url = rtS(kind).hasPrefix("url"), mime = rtS(kind).hasPrefix("mime")
    let src: [UInt8]
    if case .vStr(let s) = x { src = Array(s.utf8) } else { src = rtBytes(x) }
    func wrong(_ what: String) -> RtError { rtFailed("IllegalArgumentException", what) }
    var out: [V] = [], n = 0, held = 0, i = 0
    out.reserveCapacity(src.count / 4 * 3 + 2)
    func put(_ byte: Int) { out.append(.vInt(Int(Int8(truncatingIfNeeded: byte)))) }
    while i < src.count {
        let c = src[i]
        i += 1
        let d: Int
        switch c {
        case 65...90: d = Int(c) - 65
        case 97...122: d = Int(c) - 71
        case 48...57: d = Int(c) + 4
        case 43 where !url, 45 where url: d = 62
        case 47 where !url, 95 where url: d = 63
        case 61:
            if mime { while i < src.count && src[i] != 61 && held == 2 && base64.firstIndex(of: src[i]) == nil { i += 1 } }
            guard held == 3 || held == 2 && i < src.count && src[i] == 61 else {
                throw wrong("Input byte array has wrong 4-byte ending unit")
            }
            if held == 2 { i += 1 }
            if !mime && i < src.count { throw wrong("Input byte array has incorrect ending byte at \(i)") }
            i = src.count
            continue
        default:
            if mime { continue }
            throw wrong("Illegal base64 character " + String(c, radix: 16))
        }
        n = n << 6 | d
        held += 1
        if held == 4 {
            put(n >> 16)
            put(n >> 8)
            put(n)
            n = 0
            held = 0
        }
    }
    switch held {
    case 1: throw wrong("Last unit does not have enough valid bits")
    case 2: put(n >> 4)
    case 3: put(n >> 10); put(n >> 2)
    default: break
    }
    return rtArr(out)
}

// MARK: ByteArrayOutputStream

final class RtBytesOut: RtLib {
    var bytes: [UInt8] = []
    override var said: String { String(decoding: bytes, as: UTF8.self) }
}
func rtBytesOut(_ v: V) throws -> RtBytesOut { try rtLib(v, RtBytesOut.self) }
func _bytesOut() -> V { .vRef(RtBytesOut()) }
/// A byte (its low 8 bits), or an array of them.
func _bytesWrite(_ out: V, _ x: V) throws -> V {
    let o = try rtBytesOut(out)
    switch x {
    case .vArr: o.bytes.append(contentsOf: rtBytes(x))
    case .vStr: o.bytes.append(UInt8(truncatingIfNeeded: rtInt(_chCode(x))))   // a Char, by its code
    default: o.bytes.append(UInt8(truncatingIfNeeded: rtInt(x)))
    }
    return .vNull
}
func _bytesWritePart(_ out: V, _ xs: V, _ from: V, _ count: V) throws -> V {
    let all = rtItems(xs), a = rtInt(from), n = rtInt(count)
    guard a >= 0, n >= 0, a + n <= all.count else {
        throw rtFailed("IndexOutOfBoundsException", "Range [\(a), \(a) + \(n)) out of bounds for length \(all.count)")
    }
    try rtBytesOut(out).bytes.append(contentsOf: all[a..<(a + n)].map { UInt8(truncatingIfNeeded: rtInt($0)) })
    return .vNull
}
func _bytesTaken(_ out: V) throws -> V { rtByteArr(try rtBytesOut(out).bytes) }
func _bytesSize(_ out: V) throws -> V { .vInt(try rtBytesOut(out).bytes.count) }
func _bytesReset(_ out: V) throws -> V { try rtBytesOut(out).bytes.removeAll(); return .vNull }

// MARK: ByteBuffer

/// java.nio.ByteBuffer over an array, which one that wraps it shares.
final class RtBuffer: RtLib {
    let all: Arr
    let start: Int
    let capacity: Int
    var position: Int
    var limit: Int
    var little = false
    init(_ all: Arr, _ start: Int, _ capacity: Int, _ position: Int, _ limit: Int) {
        self.all = all
        self.start = start
        self.capacity = capacity
        self.position = position
        self.limit = limit
    }
    override var said: String { "java.nio.HeapByteBuffer[pos=\(position) lim=\(limit) cap=\(capacity)]" }
    /// The place of the next `n`, gone past.
    func pass(_ n: Int, _ writing: Bool) throws -> Int {
        guard n <= limit - position else {
            throw rtFailed(writing ? "BufferOverflowException" : "BufferUnderflowException", "\(limit - position) left of \(n)")
        }
        defer { position += n }
        return start + position
    }
    func read(_ at: Int, _ n: Int) -> UInt64 {
        var out: UInt64 = 0
        for i in 0..<n { out = out << 8 | UInt64(UInt8(truncatingIfNeeded: rtInt(all.at(at + (little ? n - 1 - i : i))))) }
        return out
    }
    func write(_ x: Int, _ at: Int, _ n: Int) {
        for i in 0..<n {
            all.items[at + (little ? i : n - 1 - i)] = .vInt(Int(Int8(truncatingIfNeeded: x >> (8 * i))))
        }
    }
}
private func buffer(_ b: V) throws -> RtBuffer { try rtLib(b, RtBuffer.self) }
func _bufferOf(_ n: V) -> V {
    let size = max(0, rtInt(n))
    return .vRef(RtBuffer(Arr(Array(repeating: .vInt(0), count: size)), 0, size, 0, size))
}
/// `ByteBuffer.wrap(bytes)`, and of a part of them.
func _bufferWrap(_ xs: V, _ from: V, _ count: V) throws -> V {
    guard case .vArr(let a) = xs else { throw rtFailed("NullPointerException", "no bytes to wrap") }
    let at = rtInt(from), n = rtNone(count) ? a.count - at : rtInt(count)
    guard at >= 0, n >= 0, at + n <= a.count else { throw rtFailed("IndexOutOfBoundsException", "\(at), \(n) of \(a.count)") }
    return .vRef(RtBuffer(a, 0, a.count, at, at + n))
}
/// `getInt()` and its like, `n` bytes as a signed number, and at a place of their own (`at`, null for the next).
func _bufferGet(_ b: V, _ n: V, _ at: V) throws -> V {
    let r = try buffer(b), size = rtInt(n)
    var place: Int
    if rtNone(at) { place = try r.pass(size, false) } else {
        guard rtInt(at) >= 0, rtInt(at) + size <= r.limit else { throw rtFailed("IndexOutOfBoundsException", "\(rtInt(at))") }
        place = r.start + rtInt(at)
    }
    let u = r.read(place, size)
    switch size {
    case 1: return .vInt(Int(Int8(truncatingIfNeeded: u)))
    case 2: return .vInt(Int(Int16(truncatingIfNeeded: u)))
    case 4: return .vInt(Int(Int32(truncatingIfNeeded: u)))
    default: return .vInt(Int(Int64(bitPattern: u)))
    }
}
/// `get(bytes)`: as many as the array holds.
func _bufferGetAll(_ b: V, _ into: V) throws -> V {
    guard case .vArr(let a) = into else { throw rtFailed("NullPointerException", "no array to fill") }
    let r = try buffer(b), n = a.count, at = try r.pass(n, false)
    a.items = Array(r.all.items[at..<(at + n)])
    return b
}
func _bufferPut(_ b: V, _ x: V, _ n: V) throws -> V {
    let r = try buffer(b)
    r.write(rtInt(x), try r.pass(rtInt(n), true), rtInt(n))
    return b
}
/// `put(bytes)`, and what is left of another buffer.
func _bufferPutAll(_ b: V, _ x: V) throws -> V {
    let r = try buffer(b)
    let from: [V]
    if case .vRef = x {
        let o = try buffer(x), n = o.limit - o.position, at = try o.pass(n, false)
        from = Array(o.all.items[at..<(at + n)])
    } else { from = rtItems(x) }
    let at = try r.pass(from.count, true)
    r.all.items.replaceSubrange(at..<(at + from.count), with: from)
    return b
}
func _bufferFlip(_ b: V) throws -> V { let r = try buffer(b); r.limit = r.position; r.position = 0; return b }
func _bufferClear(_ b: V) throws -> V { let r = try buffer(b); r.limit = r.capacity; r.position = 0; return b }
func _bufferRewind(_ b: V) throws -> V { try buffer(b).position = 0; return b }
func _bufferRemaining(_ b: V) throws -> V { let r = try buffer(b); return .vInt(r.limit - r.position) }
func _bufferPosition(_ b: V) throws -> V { .vInt(try buffer(b).position) }
func _bufferLimit(_ b: V) throws -> V { .vInt(try buffer(b).limit) }
func _bufferCapacity(_ b: V) throws -> V { .vInt(try buffer(b).capacity) }
func _bufferSetPosition(_ b: V, _ n: V) throws -> V {
    let r = try buffer(b)
    guard rtInt(n) >= 0, rtInt(n) <= r.limit else { throw rtFailed("IllegalArgumentException", "newPosition > limit: (\(rtInt(n)) > \(r.limit))") }
    r.position = rtInt(n)
    return b
}
func _bufferSetLimit(_ b: V, _ n: V) throws -> V {
    let r = try buffer(b)
    guard rtInt(n) >= 0, rtInt(n) <= r.capacity else { throw rtFailed("IllegalArgumentException", "newLimit > capacity: (\(rtInt(n)) > \(r.capacity))") }
    r.limit = rtInt(n)
    r.position = min(r.position, r.limit)
    return b
}
func _bufferArray(_ b: V) throws -> V { .vArr(try buffer(b).all) }
/// `order(o)`, by the order's name.
func _bufferOrder(_ b: V, _ order: V) throws -> V { try buffer(b).little = rtS(order) == "LITTLE_ENDIAN"; return b }
/// A buffer of its own over the same bytes: what is left of them (`slice`), or as this stands (`duplicate`).
func _bufferSame(_ b: V, _ slice: V) throws -> V {
    let r = try buffer(b), n = r.limit - r.position
    return .vRef(slice.rtTrue ? RtBuffer(r.all, r.start + r.position, n, 0, n)
        : RtBuffer(r.all, r.start, r.capacity, r.position, r.limit))
}

// MARK: BitSet

final class RtBits: RtLib {
    var on = IndexSet()
    override var said: String { "{" + on.map(String.init).joined(separator: ", ") + "}" }
    override func same(_ other: V) -> Bool {
        if case .vRef(let o) = other, let x = o as? RtBits { return x.on == on }
        return false
    }
}
private func bitSet(_ b: V) throws -> RtBits { try rtLib(b, RtBits.self) }
func _bitSet() -> V { .vRef(RtBits()) }
func _bitSetHas(_ b: V, _ i: V) throws -> V { .vBool(try bitSet(b).on.contains(rtInt(i))) }
func _bitSetPut(_ b: V, _ i: V, _ to: V) throws -> V {
    if to.rtTrue { try bitSet(b).on.insert(rtInt(i)) } else { try bitSet(b).on.remove(rtInt(i)) }
    return .vNull
}
/// `nextClearBit(i)` and `nextSetBit(i)`, -1 where none is set.
func _bitSetNext(_ b: V, _ i: V, _ set: V) throws -> V {
    let on = try bitSet(b).on
    if set.rtTrue { return .vInt(on.integerGreaterThanOrEqualTo(rtInt(i)) ?? -1) }
    var at = rtInt(i)
    while let run = on.rangeView(of: at..<Int.max).first, run.lowerBound == at { at = run.upperBound }
    return .vInt(at)
}
func _bitSetCount(_ b: V) throws -> V { .vInt(try bitSet(b).on.count) }
func _bitSetClear(_ b: V) throws -> V { try bitSet(b).on.removeAll(); return .vNull }

// MARK: - URI, URLEncoder, URLDecoder

/// A part of an address with what is escaped in it (`%C3%A9`) as its text; an escape that is none is nil.
private func unescaped(_ s: String, plus: Bool = false) -> String? {
    var out: [UInt8] = []
    let u = Array(s.utf8)
    var i = 0
    while i < u.count {
        if u[i] == 37 {
            guard i + 2 < u.count, let hi = Character(UnicodeScalar(u[i + 1])).hexOr36, let lo = Character(UnicodeScalar(u[i + 2])).hexOr36,
                  hi < 16, lo < 16 else { return nil }
            out.append(UInt8(hi * 16 + lo))
            i += 3
        } else {
            out.append(plus && u[i] == 43 ? 32 : u[i])
            i += 1
        }
    }
    return String(decoding: out, as: UTF8.self)
}
/// URLDecoder.decode: `+` a space, `%XX` bytes of UTF-8.
func _urlDecode(_ s: V) throws -> V {
    guard let t = unescaped(rtS(s), plus: true) else {
        throw rtFailed("IllegalArgumentException", "URLDecoder: Illegal hex characters in escape (%) pattern")
    }
    return .vStr(t)
}
/// URLEncoder.encode, as a form's fields are written: letters, digits and `.-*_` as they are, a space `+`.
func _urlEncode(_ s: V) -> V {
    var out: [UInt8] = []
    let hex = Array("0123456789ABCDEF".utf8)
    for b in rtS(s).utf8 {
        switch b {
        case 65...90, 97...122, 48...57, 46, 45, 42, 95: out.append(b)
        case 32: out.append(43)
        default: out.append(contentsOf: [37, hex[Int(b >> 4)], hex[Int(b & 15)]])
        }
    }
    return .vStr(String(decoding: out, as: UTF8.self))
}

/// java.net.URI: an address taken apart by RFC 2396 as Java does it, which refuses one with a space or another character
/// that may not stand in it, and knows no host in one that is not a name (`a_b`).
final class RtUri: RtLib {
    let source: String
    private(set) var parts: [String: String] = [:]
    private(set) var port = -1

    init(_ s: String) throws {
        source = s
        super.init()
        func wrong(_ what: String) -> RtError { rtFailed("IllegalArgumentException", what + ": " + s) }
        /// Each character one that may stand there: a letter, a digit or one of `marks`, an escape, or beyond ASCII one that
        /// is no control or space.
        func checked(_ t: Substring, _ marks: String, _ place: String) throws {
            let u = Array(t.unicodeScalars)
            for (i, c) in u.enumerated() {
                let fine: Bool
                if c == "%" {
                    fine = i + 2 < u.count && [u[i + 1], u[i + 2]].allSatisfy { $0.isASCII && $0.properties.isASCIIHexDigit }
                } else if c.isASCII {
                    fine = ("a"..."z").contains(c) || ("A"..."Z").contains(c) || ("0"..."9").contains(c) || marks.unicodeScalars.contains(c)
                } else {
                    fine = !_ch_isSpaceChar(.vStr(String(c))).rtTrue && !(0x80...0x9F).contains(c.value)
                }
                if !fine { throw wrong(c == "%" ? "Malformed escape pair" : "Illegal character in " + place) }
            }
        }
        let path = "-_.!~*'():@&=+$,;/", any = path + "?[]"
        var rest = Substring(s)
        if let hash = rest.firstIndex(of: "#") {
            let f = rest[rest.index(after: hash)...]
            try checked(f, any, "fragment")
            parts["fragment"] = String(f)
            rest = rest[..<hash]
        }
        if let colon = rest.firstIndex(where: { ":/?".contains($0) }), rest[colon] == ":" {
            let scheme = rest[..<colon]
            guard let c = scheme.first, c.isASCII, c.isLetter,
                  scheme.allSatisfy({ $0.isASCII && ($0.isLetter || $0.isNumber || "+-.".contains($0)) }) else {
                throw wrong(scheme.isEmpty ? "Expected scheme name" : "Illegal character in scheme name")
            }
            parts["scheme"] = String(scheme)
            rest = rest[rest.index(after: colon)...]
            if rest.isEmpty { throw wrong("Expected scheme-specific part") }
            if rest.first != "/" {
                // `mailto:a@b`: a scheme and what is its own
                try checked(rest, any, "opaque part")
                parts["specific"] = String(rest)
                return
            }
        }
        parts["specific"] = String(rest)
        if let q = rest.firstIndex(of: "?") {
            let query = rest[rest.index(after: q)...]
            try checked(query, any, "query")
            parts["query"] = String(query)
            rest = rest[..<q]
        }
        if rest.hasPrefix("//") {
            rest = rest.dropFirst(2)
            let authority = rest.prefix { $0 != "/" }
            rest = rest.dropFirst(authority.count)
            if authority.isEmpty && rest.isEmpty && parts["query"] == nil && parts["fragment"] == nil { throw wrong("Expected authority") }
            if !authority.isEmpty {
                try checked(authority, "-_.!~*'():@&=+$,;[]", "authority")
                parts["authority"] = String(authority)
                served(authority)
            }
        }
        try checked(rest, path, "path")
        parts["path"] = String(rest)
    }
    /// `[user@]host[:port]`, where it is that.
    private func served(_ authority: Substring) {
        var host = authority, user: String?, number = -1
        if let at = host.lastIndex(of: "@") {
            user = String(host[..<at])
            host = host[host.index(after: at)...]
        }
        if let colon = host.lastIndex(of: ":"), !host[colon...].contains("]") {
            let p = host[host.index(after: colon)...]
            if !p.isEmpty {
                guard p.allSatisfy({ $0.isASCII && $0.isNumber }), let n = Int(p), n <= 2147483647 else { return }
                number = n
            }
            host = host[..<colon]
        }
        if host.hasPrefix("[") {
            guard host.hasSuffix("]"), host.count > 3 else { return }
        } else {
            var labels = host.split(separator: ".", omittingEmptySubsequences: false)
            let four = labels.count == 4 && labels.allSatisfy { l in l.allSatisfy { $0.isASCII && $0.isNumber } && Int(l).map { $0 < 256 } ?? false }
            if !four {
                if labels.count > 1 && labels.last!.isEmpty { labels.removeLast() }
                let named = labels.allSatisfy { l in
                    !l.isEmpty && l.first != "-" && l.last != "-" && l.allSatisfy { $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "-") }
                }
                guard named, labels.last!.first!.isLetter else { return }
            }
        }
        parts["host"] = String(host)
        parts["user"] = user
        port = number
    }
    override var said: String { source }
    override func same(_ other: V) -> Bool {
        if case .vRef(let o) = other, let x = o as? RtUri { return x.source == source }
        return false
    }
}
func _uri(_ s: V) throws -> V { .vRef(try RtUri(rtS(s))) }
/// A part of an address by its name, null where it has none: as it is written (`raw`), or with its escapes taken.
func _uriPart(_ u: V, _ part: V, _ raw: V) throws -> V {
    guard let p = try rtLib(u, RtUri.self).parts[rtS(part)] else { return .vNull }
    return .vStr(raw.rtTrue ? p : unescaped(p) ?? p)
}
func _uriPort(_ u: V) throws -> V { .vInt(try rtLib(u, RtUri.self).port) }

// MARK: - java.util.Date, UUID, the environment

/// A java.util.Date, said as the JVM says one: "Wed Dec 31 16:08:00 CET 2026", in the device's zone.
final class RtDate: RtLib {
    let ms: Int
    init(_ ms: Int) { self.ms = ms }
    override var said: String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "EEE MMM dd HH:mm:ss zzz yyyy"
        return f.string(from: Date(timeIntervalSince1970: Double(ms) / 1000))
    }
    override func same(_ other: V) -> Bool {
        if case .vRef(let o) = other, let x = o as? RtDate { return x.ms == ms }
        return false
    }
}
func _date(_ ms: V) -> V { .vRef(RtDate(rtNone(ms) ? rtInt(_nowMillis()) : rtInt(ms))) }
func _dateMillis(_ d: V) throws -> V { .vInt(try rtLib(d, RtDate.self).ms) }

/// `new UUID(most, least)`: a UUID is its text here.
func _uuidOf(_ most: V, _ least: V) -> V {
    func hex(_ n: V) -> String { let s = String(UInt64(bitPattern: Int64(rtInt(n))), radix: 16); return zeros(16 - s.count) + s }
    let a = Array(hex(most)), b = Array(hex(least))
    return .vStr([String(a[..<8]), String(a[8..<12]), String(a[12...]), String(b[..<4]), String(b[4...])].joined(separator: "-"))
}
/// `sys.env`.
func _sysEnv() -> V {
    _mapFromPairs(rtArr(ProcessInfo.processInfo.environment.sorted { $0.key < $1.key }.map { Tuple2(.vStr($0.key), .vStr($0.value)) }))
}
func IOException_new(_ msg: V = .vNull) -> V { rtException("IOException", rtS(msg)) }
