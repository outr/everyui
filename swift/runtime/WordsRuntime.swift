// everyui — words on UIKit: where a label's letters are, the links in them followed by a tap and reached by VoiceOver,
// the words selected with a finger or a trackpad and copied, the ground of a code word, and letters blurred.
//
// The labels stay labels. What asks where a letter is has the label's words laid out beside it by TextKit as UIKit draws
// them (Letters), once, and only for a label something asks of: one with a link touched, a code word, a selection.
//
// A selection is EveryUI's own, as it is on the desktop: UIKit's (UITextInteraction, a UITextView) is of one view and
// takes its touches, where these touches are the app's (uiTouch), which scroll, tap and ask for menus, and a selection
// runs on from one label into the next. Its handles, its light and its edit menu are as the system's.

import UIKit
import CoreText
import QuartzCore

// MARK: - where a label's letters are

/// A label's words laid out as it draws them: TextKit's layout of the same attributed words at the same width.
final class Letters {
    /// The label's box it was made for, and its words, a picture among them one letter.
    let size: CGSize
    let words: NSString
    let storage: NSTextStorage
    let manager = NSLayoutManager()
    let container: NSTextContainer
    /// How tall the lines are, and where the first starts in the label's box: UIKit centres them down it.
    let tall: CGFloat
    let top: CGFloat
    /// What VoiceOver is given of a label with links (wordElements), kept while the words stay as they are.
    var reader: [Any]? = nil

    private init(_ text: NSAttributedString, _ width: CGFloat, _ size: CGSize, _ leading: Bool) {
        self.size = size
        words = text.string as NSString
        storage = NSTextStorage(attributedString: text)
        container = NSTextContainer(size: CGSize(width: width, height: 10_000_000))
        container.lineFragmentPadding = 0
        manager.usesFontLeading = leading
        manager.addTextContainer(container)
        storage.addLayoutManager(manager)
        manager.ensureLayout(for: container)
        let used = manager.usedRect(for: container).height
        tall = used
        top = max(0, (size.height - used) / 2)
    }

    /// `l`'s, given what it was set. UIKit does not say how a label breaks its lines where the paragraph leaves it to
    /// the system (`lineBreakStrategy`), nor whether it heeds a face's leading: what comes out as tall as the label's
    /// own measure is what it draws.
    static func of(_ l: OutlinedLabel) -> Letters {
        let text = l.attributedText ?? NSAttributedString()
        let size = l.bounds.size
        // (words that do not wrap run on past a box narrower than they are)
        let width = l.wraps ? size.width : max(size.width, l.natural.width)
        let room = CGRect(x: 0, y: 0, width: width, height: 100_000)
        let wanted = l.textRect(forBounds: room, limitedToNumberOfLines: l.numberOfLines).height
        let first = Letters(text, width, size, false)
        if text.length == 0 || abs(first.tall - wanted) <= 1 { return first }
        var best = first
        for (other, leading) in [(text, true), (Letters.broken(text), false), (Letters.broken(text), true)] {
            let made = Letters(other, width, size, leading)
            if abs(made.tall - wanted) < abs(best.tall - wanted) { best = made }
            if abs(best.tall - wanted) <= 1 { break }
        }
        return best
    }

    /// `text` with its lines broken by the system's strategy where they were by none, and by none where by one.
    private static func broken(_ text: NSAttributedString) -> NSAttributedString {
        let other = NSMutableAttributedString(attributedString: text)
        text.enumerateAttribute(.paragraphStyle, in: NSRange(location: 0, length: text.length)) { value, range, _ in
            let was = value as? NSParagraphStyle
            let style = (was?.mutableCopy() as? NSMutableParagraphStyle) ?? NSMutableParagraphStyle()
            style.lineBreakStrategy = style.lineBreakStrategy.isEmpty ? .standard : []
            other.addAttribute(.paragraphStyle, value: style, range: range)
        }
        return other
    }

    /// The letter drawn at `p`, in the label's box: none between lines and beside the words.
    func letter(_ p: CGPoint) -> Int? {
        let q = CGPoint(x: p.x, y: p.y - top)
        guard words.length > 0, manager.numberOfGlyphs > 0, q.y >= 0, q.y < tall else { return nil }
        let glyph = manager.glyphIndex(for: q, in: container, fractionOfDistanceThroughGlyph: nil)
        guard glyph < manager.numberOfGlyphs else { return nil }
        let line = manager.lineFragmentRect(forGlyphAt: glyph, effectiveRange: nil)
        let box = manager.boundingRect(forGlyphRange: NSRange(location: glyph, length: 1), in: container)
        guard q.y >= line.minY, q.y < line.maxY, q.x >= box.minX - 1, q.x <= box.maxX + 1 else { return nil }
        let at = manager.characterIndexForGlyph(at: glyph)
        return at < words.length ? at : nil
    }

    /// The place among the letters nearest `p`: between two, or (`on`) the letter itself; past the last line, the end.
    func spot(_ p: CGPoint, _ on: Bool) -> Int {
        let length = words.length
        if length == 0 { return 0 }
        if p.y >= top + tall { return on ? length - 1 : length }
        var part: CGFloat = 0
        let at = manager.characterIndex(for: CGPoint(x: p.x, y: max(0, p.y - top)), in: container,
                                        fractionOfDistanceBetweenInsertionPoints: &part)
        if at >= length { return on ? length - 1 : length }
        if on { return at }
        let letter = words.rangeOfComposedCharacterSequence(at: at)
        // (past a line's break is the next line's start, which is not where the finger is)
        let breaks = Letters.breaks(words.character(at: letter.location))
        return part > 0.5 && !breaks ? NSMaxRange(letter) : letter.location
    }

    private static func breaks(_ c: unichar) -> Bool { c == 10 || c == 13 || c == 0x2028 || c == 0x2029 }

    /// Where the letters of `range` are, in the label's box: a box for each stretch of a line, as tall as the line.
    func boxes(_ range: NSRange) -> [CGRect] {
        var out: [CGRect] = []
        let asked = NSIntersectionRange(range, NSRange(location: 0, length: words.length))
        if asked.length == 0 { return out }
        let glyphs = manager.glyphRange(forCharacterRange: asked, actualCharacterRange: nil)
        let none = NSRange(location: NSNotFound, length: 0)
        manager.enumerateLineFragments(forGlyphRange: glyphs) { _, used, _, line, _ in
            let part = NSIntersectionRange(line, glyphs)
            if part.length == 0 { return }
            self.manager.enumerateEnclosingRects(forGlyphRange: part, withinSelectedGlyphRange: none,
                                                 in: self.container) { box, _ in
                // (a line's break, and the spaces it ends in, reach past its letters)
                let left = max(box.minX, used.minX), right = min(box.maxX, used.maxX)
                if right > left && box.height > 0 {
                    out.append(CGRect(x: left, y: box.minY + self.top, width: right - left, height: box.height))
                }
            }
        }
        return out
    }

    /// The upright line where `range` starts, or ends: its letters' own side of it, the right one where they run so.
    func edge(_ range: NSRange, _ end: Bool) -> CGRect? {
        if range.length == 0 || NSMaxRange(range) > words.length { return nil }
        let letter = words.rangeOfComposedCharacterSequence(at: end ? NSMaxRange(range) - 1 : range.location)
        let all = boxes(letter)
        guard let box = all.first ?? (end ? boxes(range).last : boxes(range).first) else { return nil }
        let rtl = uiFirstStrong(words.substring(with: letter)) ?? false
        return CGRect(x: end != rtl ? box.maxX : box.minX, y: box.minY, width: 0, height: box.height)
    }

    /// The grounds of the code words (WordBox), under the letters: as wide as they are with the room made beside them,
    /// as tall as their face, and round at the two ends alone where one wraps, as CSS draws it.
    func paintBoxes(_ context: CGContext) {
        storage.enumerateAttribute(.wordBox, in: NSRange(location: 0, length: storage.length)) { value, range, _ in
            guard let look = value as? WordBox else { return }
            let glyphs = self.manager.glyphRange(forCharacterRange: range, actualCharacterRange: nil)
            let face = (self.storage.attribute(.font, at: range.location, effectiveRange: nil) as? UIFont)
                ?? UIFont.systemFont(ofSize: look.em)
            let rtl = uiFirstStrong(self.words.substring(with: range)) ?? false
            let side = look.em * WordBox.side, above = look.em * WordBox.above
            self.manager.enumerateLineFragments(forGlyphRange: glyphs) { fragment, _, _, line, _ in
                let part = NSIntersectionRange(line, glyphs)
                if part.length == 0 { return }
                let letters = self.manager.boundingRect(forGlyphRange: part, in: self.container)
                let foot = fragment.minY + self.manager.location(forGlyphAt: part.location).y + self.top
                let starts = part.location == glyphs.location, ends = NSMaxRange(part) == NSMaxRange(glyphs)
                // (the room after it is its last letter's own, in the letters' box already; the room before it is the
                // letter's before it, or none at the start of a line)
                let before = starts ? side : 0
                let left = max(0, letters.minX - (rtl ? 0 : before)), right = letters.maxX + (rtl ? before : 0)
                let box = CGRect(x: left, y: foot - face.ascender - above, width: right - left,
                                 height: face.ascender - face.descender + above * 2)
                if box.width <= 0 || box.height <= 0 { return }
                var corners: UIRectCorner = []
                if starts { corners.formUnion(rtl ? [.topRight, .bottomRight] : [.topLeft, .bottomLeft]) }
                if ends { corners.formUnion(rtl ? [.topLeft, .bottomLeft] : [.topRight, .bottomRight]) }
                let round = min(WordBox.corner, min(box.width, box.height) / 2)
                let path = UIBezierPath(roundedRect: box, byRoundingCorners: corners,
                                        cornerRadii: CGSize(width: round, height: round))
                context.setFillColor(look.colour.cgColor)
                context.addPath(path.cgPath)
                context.fillPath()
            }
        }
    }
}

/// A stretch of a label's words as it lays them out and as the app counts them: a picture is one letter there and all
/// its words here. `run` is nil where the label's words are plain.
struct WordStretch {
    let laid: NSRange
    let told: NSRange
    let run: WordRun?
}

extension OutlinedLabel {
    /// Where its letters are, as it stands now.
    func laidLetters() -> Letters {
        ready()
        if let known = letters, known.size == bounds.size { return known }
        let made = Letters.of(self)
        letters = made
        return made
    }

    func stretches() -> [WordStretch] {
        if runs.isEmpty {
            let whole = NSRange(location: 0, length: ((text ?? "") as NSString).length)
            return [WordStretch(laid: whole, told: whole, run: nil)]
        }
        var laid = 0, told = 0
        return runs.map { run in
            let length = (run.words as NSString).length
            let drawn = run.picture.isEmpty ? length : 1
            let made = WordStretch(laid: NSRange(location: laid, length: drawn),
                                   told: NSRange(location: told, length: length), run: run)
            laid += drawn
            told += length
            return made
        }
    }

    /// The links in its words: runs beside each other that go to one place are one.
    func links() -> [WordLink] {
        var out: [WordLink] = []
        var joins = false
        for s in stretches() where s.laid.length > 0 {
            guard let run = s.run, !run.href.isEmpty else { joins = false; continue }
            if joins, let last = out.last, last.href == run.href {
                last.range = NSUnionRange(last.range, s.laid)
                last.words += run.words
                if last.title.isEmpty { last.title = run.title }
            } else {
                out.append(WordLink(self, run.href, run.words, run.title, s.laid))
            }
            joins = true
        }
        return out
    }
}

/// The letter under a point of a label's box, as the app counts them (RenderNode.runAt), or -1.
func uiLetterAt(_ node: V, _ x: V, _ y: V) -> V {
    guard let l = view(node) as? OutlinedLabel,
          let at = l.laidLetters().letter(CGPoint(x: dbl(x), y: dbl(y))) else { return .vInt(-1) }
    for s in l.stretches() where NSLocationInRange(at, s.laid) {
        return .vInt(s.run?.picture.isEmpty == false ? s.told.location : s.told.location + at - s.laid.location)
    }
    return .vInt(-1)
}

/// Where a label's words from `from` up to `to` are, as the app counts them: left, top, width and height of each
/// stretch of a line, one after another. A picture reached is whole.
func uiWordBoxes(_ node: V, _ from: V, _ to: V) -> V {
    guard let l = view(node) as? OutlinedLabel else { return rtArr([]) }
    let wanted = NSRange(location: max(0, rtInt(from)), length: max(0, rtInt(to) - max(0, rtInt(from))))
    var laid: NSRange? = nil
    for s in l.stretches() {
        let part = NSIntersectionRange(s.told, wanted)
        if part.length == 0 { continue }
        let drawn = s.run?.picture.isEmpty == false ? s.laid
            : NSRange(location: s.laid.location + part.location - s.told.location, length: part.length)
        laid = laid.map { NSUnionRange($0, drawn) } ?? drawn
    }
    guard let range = laid else { return rtArr([]) }
    return rtArr(l.laidLetters().boxes(range).flatMap { b in
        [V.vDbl(Double(b.minX)), .vDbl(Double(b.minY)), .vDbl(Double(b.width)), .vDbl(Double(b.height))]
    })
}

// MARK: - a code word's ground, what is selected, and letters blurred

extension NSAttributedString.Key {
    /// A run's ground drawn by Letters.paintBoxes rather than by UIKit, which draws one square and as tall as the line.
    static let wordBox = NSAttributedString.Key("everyui.wordBox")
}

/// The ground of a code word, one for each run that has one: the web's padding and corners (RenderNode.runSpan there).
final class WordBox: NSObject {
    static let side: CGFloat = 0.35
    static let above: CGFloat = 0.08
    static let corner: CGFloat = 5
    let colour: UIColor
    /// The size of its letters, which its padding is in.
    let em: CGFloat

    init(_ colour: UIColor, _ em: CGFloat) {
        self.colour = colour
        self.em = em
    }

    /// Room `side` wide at each side of `range`: after its last letter and the letter before it, so it is measured and
    /// wrapped with the words; before a paragraph's first word, its first line's indent.
    static func makeRoom(_ text: NSMutableAttributedString, _ range: NSRange, _ side: CGFloat) {
        let words = text.string as NSString
        func widen(_ at: Int) {
            let letter = words.rangeOfComposedCharacterSequence(at: at)
            let had = (text.attribute(.kern, at: letter.location, effectiveRange: nil) as? NSNumber)?.doubleValue ?? 0
            text.addAttribute(.kern, value: CGFloat(had) + side, range: letter)
        }
        widen(NSMaxRange(range) - 1)
        if range.location > 0 {
            let before = words.character(at: range.location - 1)
            if before != 10 && before != 13 { widen(range.location - 1) }
            return
        }
        let style = text.attribute(.paragraphStyle, at: 0, effectiveRange: nil) as? NSParagraphStyle
        guard let indented = style?.mutableCopy() as? NSMutableParagraphStyle else { return }
        indented.firstLineHeadIndent += side
        text.addAttribute(.paragraphStyle, value: indented, range: words.paragraphRange(for: NSRange(location: 0, length: 0)))
    }
}

/// What is under a label's letters: its code words' grounds, and the light of what is selected.
func paintUnderWords(_ l: OutlinedLabel, _ context: CGContext) {
    if l.runs.contains(where: { $0.boxed && $0.ground != nil }) { l.laidLetters().paintBoxes(context) }
    guard let range = l.lit else { return }
    context.setFillColor((UI.root?.tintColor ?? .systemBlue).withAlphaComponent(0.25).cgColor)
    for box in l.laidLetters().boxes(range) { context.fill(box) }
}

/// A label's letters drawn blurred (`hazed`, a gaussian's deviation) in a layer that reaches past its box as the blur
/// does, where `draw` draws them sharp; the layer taken away where they no longer are. Whether it drew them. Its ground
/// is the label's layer's own, and stays sharp.
func hazeWords(_ l: OutlinedLabel, _ draw: () -> Void) -> Bool {
    let box = l.bounds
    if l.hazed > 0, box.width > 0, box.height > 0 {
        let reach = (l.hazed * 3).rounded(.up)
        let wide = box.insetBy(dx: -reach, dy: -reach)
        let format = UIGraphicsImageRendererFormat()
        format.scale = l.contentScaleFactor
        format.opaque = false
        format.preferredRange = .standard
        let sharp = UIGraphicsImageRenderer(bounds: wide, format: format).image { _ in draw() }
        if let soft = blurred(sharp, Double(l.hazed * format.scale))?.cgImage {
            let layer = l.haze ?? stillLayer(CALayer())
            layer.frame = wide
            layer.contents = soft
            if l.haze == nil {
                l.haze = layer
                l.layer.addSublayer(layer)
            }
            return true
        }
    }
    l.haze?.removeFromSuperlayer()
    l.haze = nil
    return false
}

// MARK: - links

/// A link in a label's words.
final class WordLink {
    let label: OutlinedLabel
    let href: String
    var words: String
    var title: String
    var range: NSRange

    init(_ label: OutlinedLabel, _ href: String, _ words: String, _ title: String, _ range: NSRange) {
        self.label = label
        self.href = href
        self.words = words
        self.title = title
        self.range = range
    }

    /// Whether `p`, the root's, is on it still.
    func holds(_ p: CGPoint) -> Bool {
        guard let now = wordLink(p) else { return false }
        return now.label === label && now.href == href && now.range.location == range.location
    }

    func follow() { RtGuardIn(label, "a link in words", label.follow, [.vStr(href)]) }
}

/// What the program answers of words: a link held (its address, words, title and where), the selection copied, and the
/// edit menu's words.
enum Words {
    static var held: V = .vNull
    static var copy: V = .vNull
    static var menu: V = .vNull
    /// Every label with a link to follow, for the collector's roots while it lives.
    static let linked = NSHashTable<OutlinedLabel>.weakObjects()
}

func uiWordRoots() -> [V] { [Words.held, Words.copy, Words.menu] + Words.linked.allObjects.map { $0.follow } }

/// `follow(href)` as a link in the label's words is followed.
func uiFollowRuns(_ node: V, _ follow: V) -> V {
    guard let l = view(node) as? OutlinedLabel else { return .vNull }
    l.follow = follow
    Words.linked.add(l)
    return .vNull
}

/// `held(href, words, title, x, y)` as a finger is held on a link, or a trackpad's secondary button pressed on one, where
/// the app has no menu of its own there: whether it put one up.
func uiOnLinkHeld(_ held: V) -> V {
    Words.held = held
    return .vNull
}

#if os(iOS)

/// The label whose box is under `p` (the root's points), where nothing that hears the pointer or covers it is over it.
func wordsUnder(_ p: CGPoint) -> OutlinedLabel? {
    func under(_ v: UIView, _ p: CGPoint) -> UIView? {
        if v.isHidden || v.alpha < 0.01 { return nil }
        let inside = v.bounds.contains(p)
        if v.clipsToBounds && !inside { return nil }
        if !(v is OutlinedLabel) && !(v is FieldBox) {
            for c in v.subviews.reversed() {
                if let found = under(c, v.convert(p, to: c)) { return found }
            }
        }
        if !inside { return nil }
        if let l = v as? OutlinedLabel { return (l.text ?? "").isEmpty ? nil : l }
        let hears = pointerHandlers(v, false).map { !$0.kinds.isEmpty } ?? false
        return hears || v is FieldBox || (v.backgroundColor?.cgColor.alpha ?? 0) >= 1 ? v : nil
    }
    guard let root = UI.root else { return nil }
    return under(root, p) as? OutlinedLabel
}

/// The link under `p` (the root's points).
func wordLink(_ p: CGPoint) -> WordLink? {
    guard let root = UI.root, let l = wordsUnder(p), l.linked, rtIsFn(l.follow),
          let at = l.laidLetters().letter(root.convert(p, to: l)) else { return nil }
    return l.links().first { NSLocationInRange(at, $0.range) }
}

/// A paragraph with links as VoiceOver reads it: its own words, its label's name, traits, value and hint as they are
/// when asked for.
final class WordsElement: UIAccessibilityElement {
    weak var label: OutlinedLabel?

    init(_ l: OutlinedLabel) {
        label = l
        super.init(accessibilityContainer: l)
    }

    override var accessibilityLabel: String? {
        get { label?.accessibilityLabel ?? label?.text }
        set {}
    }
    override var accessibilityTraits: UIAccessibilityTraits {
        get { (label?.accessibilityTraits ?? []).union(.staticText) }
        set {}
    }
    override var accessibilityValue: String? {
        get { label?.accessibilityValue }
        set {}
    }
    override var accessibilityHint: String? {
        get { label?.accessibilityHint }
        set {}
    }
    override var accessibilityFrameInContainerSpace: CGRect {
        get { label?.bounds ?? .zero }
        set {}
    }
}

/// A link in a paragraph, pressed by VoiceOver as a tap follows it.
final class LinkElement: UIAccessibilityElement {
    let href: String
    weak var label: OutlinedLabel?

    init(_ link: WordLink) {
        href = link.href
        label = link.label
        super.init(accessibilityContainer: link.label)
        accessibilityLabel = link.words
        accessibilityTraits = .link
        accessibilityHint = link.title.isEmpty ? nil : link.title
        let boxes = link.label.laidLetters().boxes(link.range)
        if let first = boxes.first { accessibilityFrameInContainerSpace = boxes.dropFirst().reduce(first) { $0.union($1) } }
    }

    override func accessibilityActivate() -> Bool {
        guard let l = label, rtIsFn(l.follow) else { return false }
        RtGuardIn(l, "a link in words", l.follow, [.vStr(href)])
        return true
    }
}

/// What VoiceOver is given of a label with links: its paragraph, then each link.
func wordElements(_ l: OutlinedLabel) -> [Any] {
    let letters = l.laidLetters()
    if let known = letters.reader { return known }
    var all: [Any] = [WordsElement(l)]
    for link in l.links() { all.append(LinkElement(link)) }
    letters.reader = all
    return all
}

/// The links in the words drawn under `v`, each as an action VoiceOver offers of what holds them.
func wordActions(_ v: UIView) -> [UIAccessibilityCustomAction] {
    var all: [UIAccessibilityCustomAction] = []
    for s in v.subviews where !s.isHidden && s.alpha > 0 && !s.accessibilityElementsHidden {
        if let l = s as? OutlinedLabel {
            if !l.linked || !rtIsFn(l.follow) { continue }
            for link in l.links() {
                let href = link.href
                all.append(UIAccessibilityCustomAction(name: link.words) { [weak l] _ in
                    guard let l = l else { return false }
                    RtGuardIn(l, "a link in words", l.follow, [.vStr(href)])
                    return true
                })
            }
        } else {
            all.append(contentsOf: wordActions(s))
        }
    }
    return all
}

// MARK: - words selected

/// What a node says of its words: that they can be selected (Component.selectable), and what it is when they are copied
/// (Component.copyAs).
final class WordsSaid {
    var selects = false
    var copyAs = ""
}
private var wordsSaidKey: UInt8 = 0

func wordsSaid(_ v: UIView, _ make: Bool) -> WordsSaid? {
    if let known = objc_getAssociatedObject(v, &wordsSaidKey) as? WordsSaid { return known }
    if !make { return nil }
    let made = WordsSaid()
    objc_setAssociatedObject(v, &wordsSaidKey, made, .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
    return made
}

/// A place among a label's letters.
struct WordSpot {
    let label: OutlinedLabel
    let at: Int
    func same(_ other: WordSpot) -> Bool { label === other.label && at == other.at }
}

/// How the touch now carries the selection on: its end a handle holds (the handle's line from the finger), by words
/// from the one a hold chose, or by letters from where a trackpad's button went down.
enum WordDrag {
    case handle(CGSize)
    case words
    case letters
}

/// The words selected: from one place in a label to another, in it or in one further on in the order they read, through
/// every label between that can be selected (everyui.render.TextSelection, the desktop's, is the model).
enum WordSelection {
    static var anchor: WordSpot? = nil
    static var focus: WordSpot? = nil
    /// The word a hold chose, which a drag from it keeps.
    static var from: WordSpot? = nil
    static var to: WordSpot? = nil
    /// The labels holding some of it, in order; how much each does is its own (`lit`).
    static var lit: [OutlinedLabel] = []
    /// The words of the first and the last of them up to where it ends there: changed, the selection goes.
    static var known: [String] = []
    /// Counted on as it is set, so a lift that made it does not let it go.
    static var mark = 0
    static var drag: WordDrag? = nil
    /// Whether it is a finger's, which has handles.
    static var handled = true
    static var relighting = false
    private static let start = WordHandle(false)
    private static let end = WordHandle(true)
    private static var loupe: AnyObject? = nil

    static var any: Bool { !lit.isEmpty }

    /// The window it is in: one's at a time in the whole app, as one page's in a browser.
    static var pane: Pane { Panes.of(lit.first ?? anchor?.label) }

    // ---- what can be selected ----

    /// What `v` says: its words can be selected (1), it answers a click (0), or neither (-1); the root, heard for a click
    /// anywhere, is no button.
    private static func says(_ v: UIView) -> Int {
        if wordsSaid(v, false)?.selects == true { return 1 }
        if pointerHandlers(v, false)?.kinds["click"] != nil, Panes.rooted(v) == nil { return 0 }
        return -1
    }

    static func selectable(_ l: OutlinedLabel) -> Bool {
        var at: UIView? = l
        while let v = at {
            let said = says(v)
            if said >= 0 { return said == 1 }
            at = Panes.rooted(v) != nil ? nil : v.superview
        }
        return false
    }

    /// What a view's children hold, in the order they read: as they lie in it, but of two with one above the other the
    /// upper first. A list's rows lie among its views in the order they were last handed out; columns stay as they are.
    private static func reading<T>(_ parts: [(UIView, T)]) -> [T] {
        var out: [(CGRect, T)] = []
        for (v, part) in parts {
            let box = v.frame
            var at = out.count
            while at > 0 {
                let other = out[at - 1].0
                let apart = other.maxX <= box.minX || box.maxX <= other.minX
                if apart || other.minY < box.maxY - 1 { break }
                at -= 1
            }
            out.insert((box, part), at: at)
        }
        return out.map { $0.1 }
    }

    private static func drawn(_ v: UIView) -> Bool { !v.isHidden && v.alpha >= 0.01 }

    /// Whether a label's words are an icon's glyph (the private use area), which reads as nothing.
    private static func glyph(_ s: String) -> Bool {
        s.unicodeScalars.allSatisfy { (0xE000...0xF8FF).contains($0.value) || $0.value >= 0xF0000 }
    }

    /// Every label whose words can be selected, in the order they read.
    static func order() -> [OutlinedLabel] {
        func under(_ v: UIView, _ over: Int) -> [OutlinedLabel] {
            if !drawn(v) || v is FieldBox { return [] }
            let said = says(v)
            let here = said >= 0 ? said : over
            if let l = v as? OutlinedLabel {
                guard here == 1, let words = l.text, !glyph(words) else { return [] }
                return [l]
            }
            var parts: [(UIView, [OutlinedLabel])] = []
            for c in v.subviews {
                let held = under(c, here)
                if !held.isEmpty { parts.append((c, held)) }
            }
            return parts.count == 1 ? parts[0].1 : reading(parts).flatMap { $0 }
        }
        guard let root = UI.root else { return [] }
        return under(root, -1)
    }

    /// The label under `p` (the root's points) whose words can be selected.
    static func label(_ p: CGPoint) -> OutlinedLabel? {
        guard let l = wordsUnder(p), selectable(l), let words = l.text, !glyph(words) else { return nil }
        return l
    }

    /// Where among the words `p` falls: in the label under it, else in the last of them it is not before, at the place
    /// nearest it there, or at its end below it; at the first one's start before them all.
    private static func spot(_ all: [OutlinedLabel], _ p: CGPoint, _ on: Bool) -> WordSpot? {
        guard let root = UI.root, let first = all.first else { return nil }
        if let l = wordsUnder(p), all.contains(where: { $0 === l }) {
            return WordSpot(label: l, at: l.laidLetters().spot(root.convert(p, to: l), on))
        }
        var found: WordSpot? = nil
        for l in all {
            let box = l.convert(l.bounds, to: root)
            if p.y < box.minY || (p.y < box.maxY && p.x < box.minX) { continue }
            let letters = l.laidLetters()
            found = WordSpot(label: l, at: p.y >= box.maxY ? letters.words.length
                : letters.spot(root.convert(p, to: l), on))
        }
        return found ?? WordSpot(label: first, at: 0)
    }

    /// The word the letter at `at` is in, or that letter alone between words.
    private static func word(_ s: WordSpot) -> (WordSpot, WordSpot) {
        let words = s.label.laidLetters().words
        if words.length == 0 { return (s, s) }
        let at = max(0, min(words.length - 1, s.at))
        var found = words.rangeOfComposedCharacterSequence(at: at)
        words.enumerateSubstrings(in: words.paragraphRange(for: NSRange(location: at, length: 0)),
                                  options: [.byWords, .substringNotRequired]) { _, range, _, stop in
            if NSLocationInRange(at, range) { found = range }
            if range.location > at || NSLocationInRange(at, range) { stop.pointee = true }
        }
        return (WordSpot(label: s.label, at: found.location), WordSpot(label: s.label, at: NSMaxRange(found)))
    }

    private static func before(_ all: [OutlinedLabel], _ a: WordSpot, _ b: WordSpot) -> Bool {
        let i = all.firstIndex { $0 === a.label } ?? 0, j = all.firstIndex { $0 === b.label } ?? 0
        return i < j || (i == j && a.at < b.at)
    }

    // ---- what selects ----

    private static func set(_ a: WordSpot, _ f: WordSpot) {
        anchor = a
        focus = f
        mark += 1
    }

    /// The word under `p` selected; whether there was one.
    static func selectWord(_ p: CGPoint, _ finger: Bool) -> Bool {
        guard let root = UI.root, let l = label(p) else { return false }
        let w = word(WordSpot(label: l, at: l.laidLetters().spot(root.convert(p, to: l), true)))
        from = w.0
        to = w.1
        handled = finger
        set(w.0, w.1)
        relight()
        return any
    }

    /// All the words of the label under `p` selected, as a third tap has it.
    static func selectLabel(_ p: CGPoint, _ finger: Bool) -> Bool {
        guard let l = label(p) else { return false }
        handled = finger
        set(WordSpot(label: l, at: 0), WordSpot(label: l, at: l.laidLetters().words.length))
        relight()
        return any
    }

    /// Every word under `v` selected.
    static func selectAll(_ v: UIView, _ finger: Bool) {
        let all = order().filter { $0.isDescendant(of: v) }
        guard let first = all.first, let last = all.last else { letGo(); return }
        handled = finger
        set(WordSpot(label: first, at: 0), WordSpot(label: last, at: last.laidLetters().words.length))
        relight()
    }

    /// Every word selected that is in what said the words where the selection starts can be: a message, a passage.
    static func selectAround() {
        var at: UIView? = lit.first
        while let v = at, wordsSaid(v, false)?.selects != true { at = Panes.rooted(v) != nil ? nil : v.superview }
        if let v = at { selectAll(v, handled) }
    }

    /// A trackpad's button went down at `p` and moved: letters selected from there.
    static func begin(_ p: CGPoint) -> Bool {
        guard let root = UI.root, let l = label(p) else { return false }
        let s = WordSpot(label: l, at: l.laidLetters().spot(root.convert(p, to: l), false))
        handled = false
        set(s, s)
        drag = .letters
        relight()
        return true
    }

    /// The handle under a finger at `p`, held from now on: the selection's other end stays where it is.
    static func grab(_ p: CGPoint) -> Bool {
        guard any, handled, let root = UI.root, let first = lit.first, let last = lit.last,
              let a = first.lit, let b = last.lit else { return false }
        let near = [start, end].compactMap { h -> (WordHandle, CGFloat)? in
            h.reach(p).map { (h, $0) }
        }.min { $0.1 < $1.1 }
        guard let h = near?.0 else { return false }
        let opens = WordSpot(label: first, at: a.location), closes = WordSpot(label: last, at: NSMaxRange(b))
        if h === end { set(opens, closes) } else { set(closes, opens) }
        // the finger is beside the letters it moves: they are followed from where the handle's line is
        let line = h.convert(CGPoint(x: 0, y: h.bounds.height / 2), to: root)
        drag = .handle(CGSize(width: line.x - p.x, height: line.y - p.y))
        WordMenu.hide()
        magnify(line)
        return true
    }

    static func carry(_ p: CGPoint) {
        guard let by = drag, let a = anchor else { return }
        let all = order()
        switch by {
        case .handle(let off):
            let q = CGPoint(x: p.x + off.width, y: p.y + off.height)
            if let s = spot(all, q, false), !s.same(a) { set(a, s) }
            magnify(q)
        case .letters:
            if let s = spot(all, p, false) { set(a, s) }
        case .words:
            guard let s = spot(all, p, true), let f = from, let t = to else { return }
            let w = word(s)
            if before(all, w.0, f) { set(t, w.0) }
            else if before(all, t, w.1) { set(f, w.1) }
            else { set(f, t) }
            magnify(p)
        }
        relight(all)
    }

    static func lifted(_ done: Bool) {
        drag = nil
        unmagnify()
        if done && any && handled { WordMenu.show() }
    }

    /// The selection let go.
    static func letGo() {
        anchor = nil
        focus = nil
        from = nil
        to = nil
        mark += 1
        relight([])
        WordMenu.end()
    }

    // ---- its light and its handles ----

    /// The selection drawn: each label from the anchor to the focus lit as far as it holds it. Let go where either is no
    /// longer among the words, or (`changed`) the words it starts or ends in are no longer those it was made in.
    static func relight(_ given: [OutlinedLabel]? = nil, _ changed: Bool = false) {
        var now: [(OutlinedLabel, NSRange)] = []
        if let a = anchor, let f = focus {
            let all = given ?? order()
            if let i = all.firstIndex(where: { $0 === a.label }), let j = all.firstIndex(where: { $0 === f.label }) {
                let turned = j < i || (i == j && f.at < a.at)
                let first = turned ? f : a, last = turned ? a : f
                for k in min(i, j)...max(i, j) {
                    let l = all[k]
                    let length = l.laidLetters().words.length
                    let low = k == min(i, j) ? max(0, min(length, first.at)) : 0
                    let high = k == max(i, j) ? max(0, min(length, last.at)) : length
                    if high > low { now.append((l, NSRange(location: low, length: high - low))) }
                }
            }
            if changed {
                let ends = [now.first, now.last].compactMap { $0 }
                let held = ends.count == known.count && !known.isEmpty && zip(ends, known).allSatisfy { end, was in
                    end.0.laidLetters().words.hasPrefix(was)
                }
                if !held { now = [] }
            }
            if now.isEmpty && (changed || !a.same(f)) {
                anchor = nil
                focus = nil
            }
        }
        for l in lit where !now.contains(where: { $0.0 === l }) { l.lit = nil }
        for (l, range) in now { l.lit = range }
        lit = now.map { $0.0 }
        known = [now.first, now.last].compactMap { $0 }.map { l, range in
            l.laidLetters().words.substring(to: NSMaxRange(range))
        }
        if let (first, a) = now.first, let (last, b) = now.last, handled {
            start.put(first, first.laidLetters().edge(a, false))
            end.put(last, last.laidLetters().edge(b, true))
        } else {
            start.removeFromSuperview()
            end.removeFromSuperview()
        }
        if now.isEmpty { WordMenu.hide() }
    }

    /// The system's magnifying glass over the letters at `p`, where it lends one (iOS 17).
    private static func magnify(_ p: CGPoint) {
        guard #available(iOS 17.0, *), handled, let root = UI.root else { return }
        let caret = CGRect(x: p.x, y: p.y - 10, width: 2, height: 20)
        if let glass = loupe as? UITextLoupeSession { glass.move(to: p, withCaretRect: caret, trackingCaret: false) }
        else { loupe = UITextLoupeSession.begin(at: p, fromSelectionWidgetView: nil, in: root) }
    }

    private static func unmagnify() {
        if #available(iOS 17.0, *), let glass = loupe as? UITextLoupeSession { glass.invalidate() }
        loupe = nil
    }

    /// Where it is on the screen, in the root's points: what of it nothing cuts away.
    static func shown() -> CGRect? {
        guard let root = UI.root else { return nil }
        var all: CGRect? = nil
        for l in lit {
            guard let range = l.lit else { continue }
            var seen = root.bounds
            var at = l.superview
            while let v = at, v !== root {
                if v.clipsToBounds { seen = seen.intersection(v.convert(v.bounds, to: root)) }
                at = v.superview
            }
            for box in l.laidLetters().boxes(range) {
                let part = l.convert(box, to: root).intersection(seen)
                if !part.isNull && part.width > 0 && part.height > 0 { all = all?.union(part) ?? part }
            }
        }
        return all
    }

    static func lies(_ p: CGPoint) -> Bool {
        guard let root = UI.root, let l = wordsUnder(p), let range = l.lit else { return false }
        let q = root.convert(p, to: l)
        return l.laidLetters().boxes(range).contains { $0.contains(q) }
    }

    // ---- what is copied ----

    /// The words of `range`, piece by piece, as they read: a picture its words, each with the run it is in.
    private static func pieces(_ l: OutlinedLabel, _ range: NSRange) -> [(String, WordRun?)] {
        l.stretches().compactMap { s -> (String, WordRun?)? in
            let part = NSIntersectionRange(s.laid, range)
            if part.length == 0 { return nil }
            if let run = s.run, !run.picture.isEmpty { return (run.words, run) }
            return (l.laidLetters().words.substring(with: part), s.run)
        }
    }

    static func text() -> String {
        lit.map { l in l.lit.map { pieces(l, $0).map { $0.0 }.joined() } ?? "" }.joined(separator: "\n")
    }

    /// The selection's outline, for the program to copy it as the web's page copies (everyui.markdown.SelectedPart),
    /// four words a line of it: "o" and its tag opens a node, "c" closes it, "w" its words, marks and link, and "x" and
    /// its tag a node that says how it copies and holds none of it.
    static func outline() -> [String] {
        func leftOut(_ v: UIView) -> [String] {
            if !drawn(v) { return [] }
            if let tag = wordsSaid(v, false)?.copyAs, !tag.isEmpty { return ["x", tag, "", ""] }
            if v is OutlinedLabel || v is FieldBox { return [] }
            return reading(v.subviews.map { ($0, leftOut($0)) }.filter { !$0.1.isEmpty }).flatMap { $0 }
        }
        func part(_ v: UIView) -> [String]? {
            if !drawn(v) || v is FieldBox { return nil }
            var out = ["o", wordsSaid(v, false)?.copyAs ?? "", "", ""]
            if let l = v as? OutlinedLabel {
                guard let range = l.lit else { return nil }
                for (words, run) in pieces(l, range) {
                    out.append(contentsOf: ["w", words, run?.marks ?? "", run?.href ?? ""])
                }
            } else {
                let held = v.subviews.map { ($0, part($0)) }
                if !held.contains(where: { $0.1 != nil }) { return nil }
                let parts = held.map { c, some in (c, some ?? leftOut(c)) }.filter { !$0.1.isEmpty }
                out.append(contentsOf: reading(parts).flatMap { $0 })
            }
            out.append(contentsOf: ["c", "", "", ""])
            return out
        }
        guard any, let root = UI.root else { return [] }
        return part(root) ?? []
    }
}

/// One end of the selection, as the system draws it: a line at the letter's edge and a knob over it, or under it. In the
/// label, so it moves with the words and is cut where they are; its touches are the app's (WordSelection.grab).
final class WordHandle: UIView {
    private let closes: Bool
    private let line = stillLayer(CALayer())
    private let knob = stillLayer(CALayer())
    private static let knobSize: CGFloat = 11

    init(_ closes: Bool) {
        self.closes = closes
        super.init(frame: .zero)
        isUserInteractionEnabled = false
        isAccessibilityElement = false
        layer.zPosition = 3
        layer.addSublayer(line)
        layer.addSublayer(knob)
    }
    required init?(coder: NSCoder) { return nil }

    func put(_ l: OutlinedLabel, _ at: CGRect?) {
        guard let edge = at else { removeFromSuperview(); return }
        if superview !== l { l.addSubview(self) }
        // as large on the screen whatever size the app is drawn at
        let unit = 1 / CGFloat(max(0.01, UI.scale))
        let size = WordHandle.knobSize * unit
        frame = CGRect(x: edge.minX, y: edge.minY, width: 0, height: edge.height)
        line.frame = CGRect(x: -unit, y: 0, width: 2 * unit, height: edge.height)
        knob.frame = CGRect(x: -size / 2, y: closes ? edge.height - unit : unit - size, width: size, height: size)
        knob.cornerRadius = size / 2
        let colour = (UI.root?.tintColor ?? .systemBlue).cgColor
        line.backgroundColor = colour
        knob.backgroundColor = colour
    }

    /// How far a finger at `p` (the root's points) is from it, where it is near enough to hold it and can be seen.
    func reach(_ p: CGPoint) -> CGFloat? {
        guard let root = UI.root, superview != nil, window != nil else { return nil }
        let middle = CGPoint(x: knob.frame.midX, y: knob.frame.midY)
        let at = convert(middle, to: root)
        let foot = convert(CGPoint(x: 0, y: closes ? 0 : bounds.height), to: root)
        // (the letters at its side are what is there to be touched: not scrolled out of sight, nor under a menu)
        let side = 2 / CGFloat(max(0.01, UI.scale))
        let seen = [side, -side].contains { across in
            wordsUnder(convert(CGPoint(x: across, y: bounds.height / 2), to: root)) === superview
        }
        if !seen { return nil }
        let low = min(at.y, foot.y), high = max(at.y, foot.y)
        let far = hypot(p.x - at.x, p.y - max(low, min(high, p.y)))
        return far <= 22 ? far : nil
    }
}

// MARK: - the edit menu

/// The system's edit menu over the selection: Copy, and Select All.
enum WordMenu {
    static var up = false
    static var closedAt = 0.0

    static func copy() { WordSelection.pane.within { RtGuard("the words copied", Words.copy, []) } }

    static func all() {
        WordSelection.pane.within { WordSelection.selectAround() }
        // (once this one has closed)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
            if WordSelection.any { WordSelection.pane.within { show() } }
        }
    }

    static func show() {
        guard let root = UI.root, root.window != nil, let box = WordSelection.shown() else { return }
        up = true
        if #available(iOS 16.0, *) { WordMenuDesk.shared.show(root, box) } else { WordMenuPane.shared.show(root, box) }
    }

    static func hide() {
        if !up { return }
        up = false
        closedAt = CACurrentMediaTime()
        if #available(iOS 16.0, *) { WordMenuDesk.shared.menu.dismissMenu() } else { UIMenuController.shared.hideMenu() }
    }

    /// The selection is over: nothing of the menu's left on the root.
    static func end() {
        hide()
        if #available(iOS 16.0, *) {
            let menu = WordMenuDesk.shared.menu
            menu.view?.removeInteraction(menu)
        } else { WordMenuPane.shared.leave() }
    }
}

/// The edit menu of iOS 16 on, which asks for no first responder, so a keyboard up stays up.
@available(iOS 16.0, *)
final class WordMenuDesk: NSObject, UIEditMenuInteractionDelegate {
    static let shared = WordMenuDesk()
    private(set) lazy var menu = UIEditMenuInteraction(delegate: self)
    private var box = CGRect.zero

    func show(_ root: UIView, _ at: CGRect) {
        box = at
        if menu.view !== root { root.addInteraction(menu) }
        menu.presentEditMenu(with: UIEditMenuConfiguration(identifier: nil, sourcePoint: CGPoint(x: at.midX, y: at.minY)))
    }

    func editMenuInteraction(_ interaction: UIEditMenuInteraction, menuFor configuration: UIEditMenuConfiguration,
                             suggestedActions: [UIMenuElement]) -> UIMenu? {
        // (a trackpad's secondary click on the root asks for it too: only where it was put up for a selection)
        guard WordMenu.up, WordSelection.any else { return nil }
        let said = rtItems(RtGuardIn(interaction.view, "the edit menu", Words.menu, [])).map(rtS)
        guard said.count == 2 else { return nil }
        return UIMenu(children: [UIAction(title: said[0]) { _ in WordMenu.copy() },
                                 UIAction(title: said[1]) { _ in WordMenu.all() }])
    }

    func editMenuInteraction(_ interaction: UIEditMenuInteraction,
                             targetRectFor configuration: UIEditMenuConfiguration) -> CGRect { box }

    func editMenuInteraction(_ interaction: UIEditMenuInteraction, willDismissMenuFor configuration: UIEditMenuConfiguration,
                             animator: UIEditMenuInteractionAnimating) {
        if WordMenu.up { WordMenu.closedAt = CACurrentMediaTime() }
        WordMenu.up = false
    }
}

/// The edit menu before iOS 16, which is the first responder's: this is that while it is up, and hands it back to the
/// root's controller, which a keyboard's presses come to, as the selection goes.
final class WordMenuPane: UIView, RuntimeOwn {
    static let shared = WordMenuPane(frame: .zero)
    override var canBecomeFirstResponder: Bool { true }

    func show(_ root: UIView, _ at: CGRect) {
        if superview !== root { root.addSubview(self) }
        _ = becomeFirstResponder()
        UIMenuController.shared.showMenu(from: root, rect: at)
    }

    func leave() {
        let had = isFirstResponder
        let pane = Panes.of(self)
        removeFromSuperview()
        if had, FieldBox.editingNow == nil { pane.takeKeys() }
    }

    override func canPerformAction(_ action: Selector, withSender sender: Any?) -> Bool {
        action == #selector(UIResponderStandardEditActions.copy(_:)) ||
            action == #selector(UIResponderStandardEditActions.selectAll(_:))
    }
    override func copy(_ sender: Any?) { WordMenu.copy() }
    override func selectAll(_ sender: Any?) { WordMenu.all() }
}

// MARK: - the touch (uiTouch)

/// What the touch now has to do with words.
enum WordTouch {
    static var mark = 0
    static var menuUp = false
    static var downAt = CGPoint.zero
    /// A trackpad's button went down on words that can be selected: a drag from there selects them.
    static var selects = false
    /// The taps that came one upon another, and the last.
    static var taps = 0
    static var tappedAt = 0.0
    static var tapped = CGPoint.zero
}

/// Whether the touch is the selection's: a handle held, or letters being selected.
func wordsTake(_ phase: String, _ p: CGPoint, _ finger: Bool) -> Bool {
    if phase == "down" {
        // (a press in another of the app's windows lets go of what is selected in one)
        if WordSelection.any && WordSelection.pane !== Panes.acting { WordSelection.pane.within { WordSelection.letGo() } }
        WordSelection.drag = nil
        WordTouch.mark = WordSelection.mark
        WordTouch.menuUp = WordMenu.up || CACurrentMediaTime() - WordMenu.closedAt < 0.1
        WordTouch.downAt = p
        WordTouch.selects = false
        if finger && WordSelection.grab(p) { return true }
        WordTouch.selects = !finger && UI.button == 0 && WordSelection.label(p) != nil && wordLink(p) == nil
        return false
    }
    if WordSelection.drag == nil {
        let far = hypot(p.x - WordTouch.downAt.x, p.y - WordTouch.downAt.y)
        if phase != "move" || far <= 3 { return false }
        // (what is under the menu moves, or is about to)
        if finger && far > Touch.slop { WordMenu.hide() }
        if !WordTouch.selects { return false }
        WordTouch.selects = false
        if !WordSelection.begin(WordTouch.downAt) { return false }
        wordsTaken(p)
    }
    if phase == "move" { WordSelection.carry(p) } else { WordSelection.lifted(phase == "up") }
    return true
}

/// The touch taken from what it went down on, which is told it was lifted, as a scroll takes one.
private func wordsTaken(_ p: CGPoint) {
    Touch.held?.cancel()
    Touch.held = nil
    pointerFire("up", Touch.target, p)
    if let root = UI.root, Touch.target !== root { pointerFire("up", root, p) }
    Touch.target = nil
    Touch.lifted()
    Touch.reached = nil
    Touch.link = nil
}

/// Whether a hold at `p` has an answer of the words' own: a link's menu, or a word to select.
func wordsAnswerHold(_ p: CGPoint) -> Bool { wordLink(p) != nil || WordSelection.label(p) != nil }

/// A finger held still at `p`, or a trackpad's secondary button pressed there: the menu of the link under it, else the
/// word under it selected, a move from then on carrying the selection by words. Whether it did either.
func wordsHold(_ p: CGPoint) -> Bool {
    if let link = wordLink(p), rtIsFn(Words.held) {
        let at = [V.vDbl(Double(p.x) / UI.scale), .vDbl(Double(p.y) / UI.scale)]
        if rtB(RtGuard("a link held", Words.held, [.vStr(link.href), .vStr(link.words), .vStr(link.title)] + at)) {
            return true
        }
    }
    // (the secondary button on the selection is for what is selected)
    if !(UI.button == 2 && WordSelection.lies(p)) && !WordSelection.selectWord(p, UI.finger) { return false }
    wordsTaken(p)
    WordSelection.drag = .words
    if UI.finger { _ = uiHapticTick() }
    if UI.button == 2 {
        WordSelection.drag = nil
        WordMenu.show()
    }
    return true
}

/// A touch lifted, the click it makes heard already (so a button pressed for what is selected had it): a second tap on a
/// word selects it and a third all its label's words; a tap on the selection puts its menu up, or away; and a tap
/// anywhere else lets it go, unless what the tap did selected it.
func wordsLifted(_ p: CGPoint, _ tapped: Bool) {
    WordTouch.selects = false
    if !tapped { WordTouch.taps = 0; return }
    let now = CACurrentMediaTime()
    let again = now - WordTouch.tappedAt < 0.35 && hypot(p.x - WordTouch.tapped.x, p.y - WordTouch.tapped.y) < 24
    WordTouch.taps = again ? WordTouch.taps + 1 : 1
    WordTouch.tappedAt = now
    WordTouch.tapped = p
    if WordTouch.taps == 2 || WordTouch.taps == 3 {
        let chose = WordTouch.taps == 2 ? WordSelection.selectWord(p, UI.finger) : WordSelection.selectLabel(p, UI.finger)
        if chose {
            if UI.finger { WordMenu.show() }
            return
        }
    }
    if !WordSelection.any || WordSelection.mark != WordTouch.mark { return }
    if UI.finger && WordSelection.lies(p) {
        if !WordTouch.menuUp { WordMenu.show() }
    } else {
        WordSelection.letGo()
    }
}

/// Words with some of the selection in them changed, were laid out again or left the window: it is drawn again soon,
/// once for all that changed, or let go.
func wordsTouched() {
    if WordSelection.relighting { return }
    WordSelection.relighting = true
    DispatchQueue.main.async {
        WordSelection.relighting = false
        WordSelection.pane.within {
            if WordSelection.any { WordSelection.relight(nil, true) }
            if !WordSelection.any { WordSelection.letGo() }
        }
    }
}

/// `v` is no longer drawn: a selection in it goes.
func wordsHidden(_ v: UIView) {
    if WordSelection.any && WordSelection.lit.contains(where: { $0.isDescendant(of: v) }) { wordsTouched() }
}

/// Command+C of a hardware keyboard that nothing in the app took: the words selected copied; whether there were any.
func wordsCopyKey(_ name: String) -> Bool {
    let (ctrl, meta, alt, shift) = UI.modifiers
    guard name.lowercased() == "c", meta, !ctrl, !alt, !shift, WordSelection.any, FieldBox.editingNow == nil else {
        return false
    }
    WordMenu.copy()
    return true
}

// MARK: - what the program sets and asks

/// The program's answers for a selection: it copied (`copy()`), and the edit menu's words (`menu()`: Copy, Select all).
func uiOnWords(_ copy: V, _ menu: V) -> V {
    Words.copy = copy
    Words.menu = menu
    return .vNull
}

func uiSetSelectable(_ node: V, _ on: V) -> V {
    guard let v = view(node) else { return .vNull }
    let selects = rtB(on)
    if let said = wordsSaid(v, selects) { said.selects = selects }
    if WordSelection.any { wordsTouched() }
    return .vNull
}

func uiSetCopyAs(_ node: V, _ tag: V) -> V {
    guard let v = view(node) else { return .vNull }
    let s = rtS(tag)
    if let said = wordsSaid(v, !s.isEmpty) { said.copyAs = s }
    return .vNull
}

/// Every word under the node selected, and the edit menu put up for a finger's asking.
func uiSelectWords(_ node: V) -> V {
    guard let v = view(node) else { return .vNull }
    Panes.of(v).within { WordSelection.selectAll(v, UI.finger) }
    let mark = WordSelection.mark
    if UI.finger && WordSelection.any {
        // (once what asked for it, a menu most often, has closed)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
            if WordSelection.any && WordSelection.mark == mark { WordSelection.pane.within { WordMenu.show() } }
        }
    }
    return .vNull
}

func uiHoldsWords(_ node: V) -> V {
    guard WordSelection.any, let v = view(node) else { return .vBool(false) }
    return .vBool(WordSelection.lit.contains { $0.isDescendant(of: v) })
}

/// The words selected, each label's a line apart, and their outline (WordSelection.outline).
func uiWordsText() -> V { .vStr(WordSelection.text()) }
func uiWordsOutline() -> V { rtArr(WordSelection.pane.within { WordSelection.outline() }.map { V.vStr($0) }) }

// MARK: - a field's tab stops and its face's axes

extension FieldBox {
    /// A tab's stops `tabColumns` of its face apart, in its words and in what is typed next; not while an input method
    /// composes, which setting them would end.
    func giveTabs() {
        if tabColumns <= 0 || input?.markedTextRange != nil { return }
        let step = (" " as NSString).size(withAttributes: [.font: face]).width * CGFloat(tabColumns)
        func stopped(_ was: Any?, _ side: NSTextAlignment) -> NSParagraphStyle {
            let style = ((was as? NSParagraphStyle)?.mutableCopy() as? NSMutableParagraphStyle) ?? NSMutableParagraphStyle()
            style.tabStops = []
            style.defaultTabInterval = step
            style.alignment = side
            return style
        }
        if let t = lines {
            let style = stopped(t.typingAttributes[.paragraphStyle], t.textAlignment)
            t.typingAttributes[.paragraphStyle] = style
            let whole = NSRange(location: 0, length: t.textStorage.length)
            if whole.length > 0 { t.textStorage.addAttribute(.paragraphStyle, value: style, range: whole) }
        }
        if let f = line {
            f.defaultTextAttributes[.paragraphStyle] = stopped(f.defaultTextAttributes[.paragraphStyle], f.textAlignment)
        }
    }
}

/// A field's tab stops and axes, where `v` is one.
func fieldTabs(_ v: UIView?, _ columns: Int) -> Bool {
    guard let f = v as? FieldBox else { return false }
    f.tabColumns = columns
    f.giveTabs()
    f.measure()
    return true
}
func fieldAxes(_ v: UIView?, _ optical: String, _ variations: [Int: Double]) -> Bool {
    guard let f = v as? FieldBox else { return false }
    f.optical = optical
    f.variations = variations
    f.setFace(f.face)
    return true
}

#else

// tvOS: no finger on the screen, no selection, and no field of its own; a link in words is the keys' to follow.

func wordLink(_ p: CGPoint) -> WordLink? { nil }
func wordsTake(_ phase: String, _ p: CGPoint, _ finger: Bool) -> Bool { false }
func wordsAnswerHold(_ p: CGPoint) -> Bool { false }
func wordsHold(_ p: CGPoint) -> Bool { false }
func wordsLifted(_ p: CGPoint, _ tapped: Bool) {}
func wordsTouched() {}
func wordsHidden(_ v: UIView) {}
func wordsCopyKey(_ name: String) -> Bool { false }
func uiOnWords(_ copy: V, _ menu: V) -> V { .vNull }
func uiSetSelectable(_ node: V, _ on: V) -> V { .vNull }
func uiSetCopyAs(_ node: V, _ tag: V) -> V { .vNull }
func uiSelectWords(_ node: V) -> V { .vNull }
func uiHoldsWords(_ node: V) -> V { .vBool(false) }
func uiWordsText() -> V { .vStr("") }
func uiWordsOutline() -> V { rtArr([]) }
func fieldTabs(_ v: UIView?, _ columns: Int) -> Bool { false }
func fieldAxes(_ v: UIView?, _ optical: String, _ variations: [Int: Double]) -> Bool { false }

#endif
