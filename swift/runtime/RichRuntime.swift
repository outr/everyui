// everyui — writing on an iPhone and an iPad: a rich document's editing surface (everyui.rich.RichTextEditor, whose web
// twin is WebRichEditor.scala), one function per `uiRich...` facade in tvos/src/main/scala/everyui/tvos/facades.scala;
// and, at the foot, speech turned into words (Platform.dictate).
//
// The surface is a UITextView laid out by TextKit 1 (its own storage, layout manager and container, as iOS 15 up has
// them all), drawing the document EveryUI gives it a block at a time. It never edits the document: what the person does
// is said (`RichInput`) and the document drawn again from the model. A keyboard is not stopped as a browser's is,
// though: words typed, a correction taken, a swipe or the system's own dictation land in the view first, and what
// changed is read off it and said (`settle`), since a keyboard whose every edit is refused and made again behind its
// back loses its corrections and its place. Where they are then what the model makes of them, only their looks are set,
// which a keyboard does not see. What the model answers in its own way (Return, a paste, a deletion over the edge of a
// block) is stopped and said. Words an input method is composing (marked text) are left alone until it is done.

import UIKit
// @needs uiDictat
#if os(iOS)
import AVFoundation
import Speech
#endif
// @end needs

#if os(iOS)

// MARK: - the document as it is drawn

extension NSAttributedString.Key {
    /// A link's address. Not UIKit's own `.link`, which takes presses on it and its look for itself.
    static let writingLink = NSAttributedString.Key("everyui.writing.link")
    /// Code among words, whose ground is drawn under it (WritingGround).
    static let writingCode = NSAttributedString.Key("everyui.writing.code")
    /// How far a line's words are lifted to sit at the middle of their line, as CSS has them (TextKit sits them at its
    /// foot).
    static let writingLift = NSAttributedString.Key("everyui.writing.lift")
}

/// A run of a block's words, or a picture among them.
struct WritingPiece {
    var words = ""
    var bold = false
    var italic = false
    var underline = false
    var strike = false
    var code = false
    var href = ""
    /// A picture: its address, its words, and the size it was given (below 0 where it was given none).
    var picture = false
    var address = ""
    var alt = ""
    var wide = -1.0
    var high = -1.0
}

/// A block: "p", "h1" to "h3", "b" a bulleted item and "n" a numbered one (`depth` in), "q" a quote, "c" code, "r" a
/// rule and "i" a picture of its own, neither of which holds words.
struct WritingPara {
    var kind = "p"
    var depth = 0
    var number = 0
    var pieces: [WritingPiece] = []

    var holds: Bool { kind != "r" && kind != "i" }
    var listed: Bool { kind == "b" || kind == "n" }
    var pictured: Bool { pieces.contains { $0.picture } }

    /// Its words as they are drawn, one UTF-16 unit for each of the model's: a line break inside it a line separator, so
    /// TextKit has the block for one paragraph, and a picture the character an attachment stands on.
    var drawn: String {
        if !holds { return WritingPage.object }
        var all = ""
        for p in pieces {
            if p.picture { all += WritingPage.object; continue }
            var words = p.words
            for end in ["\n", "\r", "\u{2029}"] {
                words = words.replacingOccurrences(of: end, with: WritingPage.line, options: .literal)
            }
            all += words
        }
        return all
    }
}

/// A place in the document: a block, and how many UTF-16 units into it.
struct WritingPlace: Equatable {
    var block = 0
    var offset = 0
}

/// A stretch of it, its start first.
struct WritingSpan: Equatable {
    var from = WritingPlace()
    var to = WritingPlace()
    var empty: Bool { from == to }
}

/// The whole document as the view holds it, and the way between its places and the model's: blocks joined by a line
/// break. A last block with nothing on its last line has a character of no width there, which holds the line's height
/// and its block's look (TextKit gives the line after a last break neither): it is no part of the document, and the caret
/// is kept before it. A document with nothing in it at all is no character, as a keyboard knows an empty field.
struct WritingPage {
    static let object = "\u{FFFC}"
    static let line = "\u{2028}"
    static let filler = "\u{200B}"
    static let fillerUnit: unichar = 0x200B

    let paras: [WritingPara]
    let text: NSString
    /// Where each block starts in it, and how long it is in the model.
    let starts: [Int]
    let lengths: [Int]
    /// One paragraph with nothing in it.
    let whole: Bool
    let filled: Bool

    init(_ all: [WritingPara]) {
        let paras = all.isEmpty ? [WritingPara()] : all
        let out = NSMutableString()
        var starts: [Int] = []
        var lengths: [Int] = []
        var ends = false
        for (i, p) in paras.enumerated() {
            let words = p.drawn
            let units = (words as NSString).length
            starts.append(out.length)
            lengths.append(p.holds ? units : 0)
            out.append(words)
            if i < paras.count - 1 { out.append("\n") }
            else { ends = units == 0 || (p.holds && words.hasSuffix(WritingPage.line)) }
        }
        whole = paras.count == 1 && paras[0].kind == "p" && lengths[0] == 0
        filled = ends && !whole
        if filled { out.append(WritingPage.filler) }
        self.paras = paras
        self.starts = starts
        self.lengths = lengths
        text = out
    }

    /// The model's place for the character at `index`.
    func place(_ index: Int) -> WritingPlace {
        var low = 0
        var high = starts.count - 1
        while low < high {
            let mid = (low + high + 1) / 2
            if starts[mid] <= index { low = mid } else { high = mid - 1 }
        }
        return WritingPlace(block: low, offset: max(0, min(index - starts[low], lengths[low])))
    }
    func span(_ r: NSRange) -> WritingSpan { WritingSpan(from: place(r.location), to: place(r.location + r.length)) }

    /// The character at the model's place.
    func index(_ p: WritingPlace) -> Int {
        let b = max(0, min(p.block, starts.count - 1))
        return starts[b] + max(0, min(p.offset, lengths[b]))
    }

    /// The characters of block `i`, the line break after it with them.
    func range(_ i: Int) -> NSRange {
        let end = i < starts.count - 1 ? starts[i + 1] : text.length
        return NSRange(location: starts[i], length: end - starts[i])
    }

    /// What turned `old` into `new`: the stretch of `old` replaced, and the words in its place. With `caret`, where the
    /// caret was left in `new`, what follows it is what followed before: letters doubled ("ll") are told apart by it.
    static func change(_ old: NSString, _ new: NSString, _ caret: Int?) -> (NSRange, String) {
        let n = old.length
        let m = new.length
        var a = [unichar](repeating: 0, count: n)
        var b = [unichar](repeating: 0, count: m)
        old.getCharacters(&a, range: NSRange(location: 0, length: n))
        new.getCharacters(&b, range: NSRange(location: 0, length: m))
        var tail = 0
        if let c = caret, c >= 0, c <= m, m - c <= n {
            let after = m - c
            while tail < after && a[n - 1 - tail] == b[m - 1 - tail] { tail += 1 }
            if tail < after { tail = 0 }
        }
        let most = min(n, m)
        var head = 0
        while head < most - tail && a[head] == b[head] { head += 1 }
        while tail < most - head && a[n - 1 - tail] == b[m - 1 - tail] { tail += 1 }
        // (never between the halves of an emoji)
        if head > 0 && a[head - 1] & 0xFC00 == 0xD800 { head -= 1 }
        if tail > 0 && a[n - tail] & 0xFC00 == 0xDC00 { tail -= 1 }
        return (NSRange(location: head, length: n - tail - head),
                new.substring(with: NSRange(location: head, length: m - tail - head)))
    }
}

/// How the document is drawn (`everyui.rich.RichLook`), the sizes round its words those of the web's sheet
/// (WebRichEditor.style).
struct WritingLook {
    var size: CGFloat = 16
    /// The words' faces by their files: upright, bold, italic, bold italic, then code's and its bold.
    var files = ["", "", "", "", "", ""]
    var text = UIColor.black
    var muted = UIColor.gray
    var accent = UIColor.blue
    var code = UIColor.clear
    var bar = UIColor.gray
    var lineBox: CGFloat = 0
    var placeholder = ""

    /// A paragraph's line: its size by RichLook.lineSpan.
    var line: CGFloat { size * 1.5 }
    /// The room above and below the words.
    var room: CGFloat { lineBox > 0 ? max(0, (lineBox - line) / 2) : 2 }
    /// A block's words' size, and its line's height.
    func points(_ kind: String) -> CGFloat {
        switch kind {
        case "h1": return size * 1.6
        case "h2": return size * 1.3
        case "h3": return size * 1.1
        case "c": return size * 0.9
        default: return size
        }
    }
    func lineOf(_ kind: String) -> CGFloat { points(kind) * (kind == "h1" || kind == "h2" ? 1.3 : 1.5) }
    /// The room above and below a block of code's words, within its ground, and at their sides.
    var codeAbove: CGFloat { size * 0.45 }
    var codeBeside: CGFloat { size * 0.63 }
    /// How far in an item's words are, and a quote's.
    func inset(_ p: WritingPara) -> CGFloat {
        if p.listed { return size * 1.5 * CGFloat(p.depth + 1) }
        if p.kind == "q" { return 3 + size * 0.8 }
        if p.kind == "c" { return codeBeside }
        return 0
    }

    func face(_ bold: Bool, _ italic: Bool, _ mono: Bool, _ points: CGFloat) -> UIFont {
        if mono {
            let file = files[bold ? 5 : 4]
            let upright = UI.fonts[file] == nil
                ? UIFont.monospacedSystemFont(ofSize: points, weight: bold ? .bold : .regular)
                : font(file, bold ? 700 : 400, Double(points))
            return italic ? italicOf(upright) : upright
        }
        let slanted = italic ? files[bold ? 3 : 2] : ""
        if !slanted.isEmpty { return font(slanted, bold ? 700 : 400, Double(points)) }
        let upright = font(files[bold ? 1 : 0], bold ? 700 : 400, Double(points))
        return italic ? italicOf(upright) : upright
    }
    /// A block's own face, which its line is measured by.
    func base(_ kind: String) -> UIFont { face(kind.hasPrefix("h"), false, kind == "c", points(kind)) }
}

// MARK: - pictures among the words

/// A picture in the document: fetched as an image node's is (Pictures), as large as it was given or its own size, and
/// never wider than the line.
final class WritingPicture: NSTextAttachment {
    static let none: UIImage = UIGraphicsImageRenderer(size: CGSize(width: 1, height: 1)).image { _ in }

    let address: String
    private let wide: CGFloat
    private let high: CGFloat
    /// A block of its own, its corners rounded; else among words, down to the foot of their letters.
    private let block: Bool
    private let foot: CGFloat
    private var natural = CGSize.zero
    private var asked = 0
    private var loading = false

    init(_ p: WritingPiece, block: Bool, foot: CGFloat) {
        address = p.address
        wide = CGFloat(p.wide)
        high = CGFloat(p.high)
        self.block = block
        self.foot = foot
        super.init(data: nil, ofType: nil)
        image = WritingPicture.none
        accessibilityLabel = p.alt.isEmpty ? nil : p.alt
    }

    required init?(coder: NSCoder) { return nil }

    deinit {
        let (uri, id) = (address, asked)
        if id > 0 { DispatchQueue.main.async { Pictures.forget(uri, id) } }
    }

    /// Whether this is the picture `p` asks for, to be kept as its words are styled again.
    func shows(_ p: WritingPiece, block: Bool, foot: CGFloat) -> Bool {
        address == p.address && wide == CGFloat(p.wide) && high == CGFloat(p.high) && self.block == block &&
            self.foot == foot && (accessibilityLabel ?? "") == p.alt
    }

    /// Fetched, once; `done` told once it has come.
    func load(_ done: @escaping (WritingPicture) -> Void) {
        if loading || address.isEmpty { return }
        loading = true
        let side = Double(max(UIScreen.main.bounds.width, UIScreen.main.bounds.height) * UIScreen.main.scale)
        asked = Pictures.want(address, side) { [weak self] found in
            guard let s = self else { return }
            s.asked = 0
            guard let p = found, let image = p.image else { return }
            s.natural = CGSize(width: p.width, height: p.height)
            s.image = s.block ? WritingPicture.rounded(image, s.natural) : image
            done(s)
        }
    }

    /// `image` with its corners rounded by 6 points of the size it is shown at.
    private static func rounded(_ image: UIImage, _ natural: CGSize) -> UIImage {
        let format = UIGraphicsImageRendererFormat()
        format.scale = image.scale
        let box = CGRect(origin: .zero, size: image.size)
        let corner = 6 * image.size.width / max(1, min(natural.width, UIScreen.main.bounds.width))
        return UIGraphicsImageRenderer(size: image.size, format: format).image { _ in
            UIBezierPath(roundedRect: box, cornerRadius: corner).addClip()
            image.draw(in: box)
        }
    }

    override func attachmentBounds(for textContainer: NSTextContainer?, proposedLineFragment lineFrag: CGRect,
                                   glyphPosition position: CGPoint, characterIndex charIndex: Int) -> CGRect {
        let shape = natural.width > 0 && natural.height > 0 ? natural.height / natural.width : 0
        var w = wide > 0 ? wide : (high > 0 && shape > 0 ? high / shape : natural.width)
        var h = high > 0 ? high : (shape > 0 ? w * shape : 0)
        if w <= 0 { w = max(h, 20) }
        if h <= 0 { h = min(w, 20) }
        if lineFrag.width > 0 && w > lineFrag.width {
            h *= lineFrag.width / w
            w = lineFrag.width
        }
        return CGRect(x: 0, y: block ? 0 : foot, width: w, height: h)
    }
}

// MARK: - the view that is typed in

/// The steps to undo are the editor's (RichTextEditor.undo): what asks UIKit for its own (a shake, three fingers, the
/// keyboard's arrows, Cmd+Z) is given the editor's, and nothing UIKit does is a step.
final class WritingUndo: UndoManager {
    weak var box: WritingBox?
    override var canUndo: Bool { box?.canUndo ?? false }
    override var canRedo: Bool { box?.canRedo ?? false }
    override func undo() { box?.command("undo") }
    override func redo() { box?.command("redo") }
}

/// The text view: what UIKit asks of it is asked of its box first.
final class WritingText: UITextView {
    weak var box: WritingBox?
    /// An input method putting words in to be marked, before they are.
    var marking = false
    private var taken: Set<Int> = []

    override var undoManager: UndoManager? {
        if let b = box { return b.undoing }
        return super.undoManager
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        box?.scrolled()
    }

    override func becomeFirstResponder() -> Bool {
        let took = super.becomeFirstResponder()
        if took { box?.began() }
        return took
    }

    override func resignFirstResponder() -> Bool {
        let gave = super.resignFirstResponder()
        if gave { box?.ended() }
        return gave
    }

    /// A Backspace with nothing chosen at a block's start, which changes what the block is or joins it to the one above:
    /// the model's, and never told to a delegate where the view has nothing before the caret.
    override func deleteBackward() {
        if box?.backspaced() == true { return }
        super.deleteBackward()
    }

    override func setMarkedText(_ markedText: String?, selectedRange: NSRange) {
        marking = true
        super.setMarkedText(markedText, selectedRange: selectedRange)
        marking = false
        box?.settle()
    }

    override func unmarkText() {
        super.unmarkText()
        box?.settle()
    }

    /// The caret as tall as its letters, at the middle of their line, rather than as tall as the line.
    override func caretRect(for position: UITextPosition) -> CGRect {
        let r = super.caretRect(for: position)
        guard let b = box, !r.isNull, !r.isInfinite,
              let (top, tall) = b.caretSpan(offset(from: beginningOfDocument, to: position)) else { return r }
        return CGRect(x: r.minX, y: top, width: r.width, height: tall)
    }

    // ---- a hardware keyboard's keys, asked of the editor before they type ----

    override func pressesBegan(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
        var left = presses
        if markedTextRange == nil, let b = box {
            for p in presses {
                if let key = p.key, b.pressed(key) {
                    taken.insert(key.keyCode.rawValue)
                    left.remove(p)
                }
            }
        }
        if !left.isEmpty { super.pressesBegan(left, with: event) }
    }

    /// The presses whose key went on to UIKit as it went down.
    private func untaken(_ presses: Set<UIPress>) -> Set<UIPress> {
        var left = presses
        for p in presses {
            guard let key = p.key else { continue }
            if taken.remove(key.keyCode.rawValue) != nil { left.remove(p) }
            if key.keyCode == .keyboardReturnOrEnter || key.keyCode == .keypadEnter { box?.released() }
        }
        return left
    }

    override func pressesEnded(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
        let left = untaken(presses)
        if !left.isEmpty { super.pressesEnded(left, with: event) }
    }

    override func pressesCancelled(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
        let left = untaken(presses)
        if !left.isEmpty { super.pressesCancelled(left, with: event) }
    }

    // ---- the edit menu's, and the keys UIKit makes of them ----

    override func canPerformAction(_ action: Selector, withSender sender: Any?) -> Bool {
        guard let b = box else { return super.canPerformAction(action, withSender: sender) }
        switch action {
        case #selector(UIResponderStandardEditActions.paste(_:)):
            return !b.readOnly && (UIPasteboard.general.hasStrings || UIPasteboard.general.hasImages)
        case #selector(UIResponderStandardEditActions.pasteAndMatchStyle(_:)):
            return !b.readOnly && UIPasteboard.general.hasStrings
        case #selector(UIResponderStandardEditActions.toggleBoldface(_:)),
             #selector(UIResponderStandardEditActions.toggleItalics(_:)),
             #selector(UIResponderStandardEditActions.toggleUnderline(_:)):
            return !b.readOnly && isFirstResponder
        default: return super.canPerformAction(action, withSender: sender)
        }
    }

    override func copy(_ sender: Any?) { _ = box?.copied() }
    override func cut(_ sender: Any?) { box?.cutOut() }
    override func paste(_ sender: Any?) { box?.pasted(false) }
    override func pasteAndMatchStyle(_ sender: Any?) { box?.pasted(true) }
    override func toggleBoldface(_ sender: Any?) { box?.command("bold") }
    override func toggleItalics(_ sender: Any?) { box?.command("italic") }
    override func toggleUnderline(_ sender: Any?) { box?.command("underline") }
}

/// What is drawn under the words that is none of them: an item's marker, a quote's bar, code's ground, a rule. As large as
/// the view shows, and moved with it as it scrolls, so a long document takes no more memory than a short one.
final class WritingGround: UIView {
    weak var box: WritingBox?
    override func draw(_ rect: CGRect) { box?.drawGround(self) }
}

/// The surface: the text view, its ground, its placeholder and a suggestion's words, in a view EveryUI places and sizes.
///
/// A touch on it is the app's until it has the keyboard, as a field's is (FieldBox), so a scroll it is in takes a drag
/// that starts on it; but where it holds more than it shows, its touches are its own, to scroll it. A tap that gives it
/// the keyboard puts the caret where it was.
final class WritingBox: UIView, Looked, UITextViewDelegate, NSLayoutManagerDelegate, UITextDropDelegate,
                        UITextDragDelegate, UIGestureRecognizerDelegate {
    var look: Look? = nil
    static let live = NSHashTable<WritingBox>.weakObjects()
    /// The one that has the keyboard.
    static var editingNow: WritingBox? { Panes.acting.writing }

    let storage = NSTextStorage()
    let layout = NSLayoutManager()
    let container = NSTextContainer(size: CGSize(width: 0, height: CGFloat.greatestFiniteMagnitude))
    let text: WritingText
    let undoing = WritingUndo()
    private let ground = WritingGround()
    private let hint = UILabel()
    private let ghost = UILabel()

    /// The program's hooks: what the person did, a key asked about, the words' height, the keyboard taken, what a copy
    /// takes, and pictures pasted or dropped.
    var input: V = .vNull
    var keyed: V = .vNull
    var measured: V = .vNull
    var focusHeard: V = .vNull
    var copies: V = .vNull
    var pictures: V = .vNull

    /// The document as the model last had it, and as the view holds it.
    private var paras: [WritingPara] = [WritingPara()]
    private var page = WritingPage([])
    private var style = WritingLook()
    private(set) var readOnly = false
    /// What is chosen, as the model last said.
    private var chosen = WritingSpan()

    /// How many times the document was drawn, so a change nothing came of is put back.
    private var draws = 0
    /// While the view is changed by the app: what it says of itself meanwhile is nobody's doing.
    private var rendering = false
    private var placing = false
    /// An edit let land and not yet read, and what was to replace what.
    private var landing = false
    private var expected: (range: NSRange, words: String, backward: Bool, word: Bool)? = nil
    /// An input method's words in the view; and the model drawn meanwhile, which waits for them.
    private var composing = false
    private var owed = false

    private var wanted = false
    private var telling = false
    private var edited = false
    private var undone = 0
    /// Return asked of the editor's keys already, as it went down on a keyboard; and whether Shift was held with it.
    private var returnAsked = false
    private var returnShift = false
    private var commandedAt = 0.0
    private var codeTyped = false

    private var ghostAt = WritingPlace()
    private var ghostLines: [String] = []
    /// The room a suggestion's lines take under the block it is in.
    private var ghostRoom: CGFloat = 0
    private var wordsTall = -1.0
    private var middle: CGFloat = 0
    private(set) var caretTall = 0.0

    init() {
        storage.addLayoutManager(layout)
        container.widthTracksTextView = true
        container.lineFragmentPadding = 0
        layout.addTextContainer(container)
        layout.allowsNonContiguousLayout = false
        text = WritingText(frame: .zero, textContainer: container)
        super.init(frame: .zero)
        clipsToBounds = true
        layout.delegate = self
        undoing.box = self
        undoing.disableUndoRegistration()
        text.box = self
        text.delegate = self
        text.textDropDelegate = self
        text.textDragDelegate = self
        text.backgroundColor = .clear
        text.isScrollEnabled = true
        text.alwaysBounceVertical = false
        text.showsHorizontalScrollIndicator = false
        text.contentInsetAdjustmentBehavior = .never
        text.autocapitalizationType = .sentences
        // (a space put in or taken out beside a word pasted or cut would be an edit of its own)
        text.smartInsertDeleteType = .no
        text.isUserInteractionEnabled = false
        addSubview(text)
        ground.box = self
        ground.backgroundColor = .clear
        ground.isOpaque = false
        ground.isUserInteractionEnabled = false
        ground.contentMode = .redraw
        text.insertSubview(ground, at: 0)
        for l in [hint, ghost] {
            l.numberOfLines = 0
            l.isUserInteractionEnabled = false
            l.isAccessibilityElement = false
            l.isHidden = true
            text.addSubview(l)
        }
        let tap = UITapGestureRecognizer(target: self, action: #selector(tapped(_:)))
        tap.cancelsTouchesInView = false
        tap.delegate = self
        text.addGestureRecognizer(tap)
        WritingBox.live.add(self)
        FieldKeyboard.watch()
    }

    required init?(coder: NSCoder) { return nil }

    var canUndo: Bool { edited && !readOnly }
    var canRedo: Bool { undone > 0 && !readOnly }

    override func layoutSubviews() {
        super.layoutSubviews()
        look?.apply()
        if text.frame != bounds {
            text.frame = bounds
            // (its width may have changed, and its lines with it: told once the layout is done)
            DispatchQueue.main.async { [weak self] in self?.reshaped() }
        }
    }

    private func reshaped() {
        layGhost()
        measure()
        ground.setNeedsDisplay()
    }

    /// The view scrolled or laid out: its ground over what shows.
    func scrolled() {
        let shows = CGRect(origin: text.contentOffset, size: text.bounds.size)
        if ground.frame != shows {
            ground.frame = shows
            ground.setNeedsDisplay()
        }
    }

    // ---- said to the program ----

    private func say(_ kind: String, _ at: WritingSpan, _ words: [String] = []) {
        guard rtIsFn(input) else { return }
        let numbers = [at.from.block, at.from.offset, at.to.block, at.to.offset].map { V.vInt($0) }
        RtGuardIn(self, "a rich editor", input, [.vStr(kind), rtArr(numbers), rtArr(words.map { V.vStr($0) })])
    }

    /// An edit said, which there is then something to undo of.
    private func edit(_ kind: String, _ at: WritingSpan, _ words: [String] = []) {
        edited = true
        undone = 0
        say(kind, at, words)
    }

    /// A command of the edit menu's, a shake's or UIKit's own keys. One the editor's keys took a moment ago is the same
    /// press heard twice.
    func command(_ name: String) {
        if readOnly || CACurrentMediaTime() - commandedAt < 0.1 { return }
        commandedAt = CACurrentMediaTime()
        if name == "undo" { undone += 1 } else if name == "redo" { undone = max(0, undone - 1) }
        say("command", now(), [name])
    }

    /// What is chosen in the view now.
    private func now() -> WritingSpan { page.span(text.selectedRange) }

    // ---- the document drawn ----

    /// Blocks `from` on, `removed` of them, made `made`, and `at` chosen. While an input method composes, for its end.
    func draw(_ from: Int, _ removed: Int, _ made: [WritingPara], _ at: WritingSpan) {
        draws += 1
        let start = max(0, min(from, paras.count))
        let end = max(start, min(start + removed, paras.count))
        paras.replaceSubrange(start..<end, with: made)
        if paras.isEmpty { paras = [WritingPara()] }
        // each numbered item's number, counted on through a list, each depth its own
        var counts: [Int] = []
        for i in paras.indices {
            guard paras[i].listed else { counts = []; continue }
            let d = max(0, paras[i].depth)
            if counts.count > d + 1 { counts.removeLast(counts.count - d - 1) }
            while counts.count < d + 1 { counts.append(0) }
            counts[d] = paras[i].kind == "n" ? counts[d] + 1 : 0
            paras[i].number = counts[d]
        }
        chosen = at
        if composing || text.markedTextRange != nil {
            composing = true
            owed = true
            return
        }
        render(max(0, start - 1)..<min(max(1, paras.count), start + made.count + 1))
        show(at)
    }

    func setLook(_ next: WritingLook, _ readOnly: Bool) {
        style = next
        self.readOnly = readOnly
        text.isEditable = !readOnly
        text.tintColor = next.accent
        hint.attributedText = NSAttributedString(string: next.placeholder, attributes: [.font: next.base("p"),
            .foregroundColor: next.muted])
        if composing { owed = true } else { render(0..<paras.count) }
        layGhost()
    }

    /// The app's reading direction changed.
    func turned() { if composing { owed = true } else { render(0..<paras.count) } }

    /// The view made what the model is: its characters where they differ, by the least that does it, and the look of the
    /// blocks `styled` and of any whose characters changed. Nothing of it is told back.
    private func render(_ styled: Range<Int>) {
        let next = WritingPage(paras)
        let held = storage.string as NSString
        let same = held.isEqual(to: next.text as String)
        rendering = true
        defer { rendering = false }
        var touched = NSRange(location: NSNotFound, length: 0)
        if !same { text.inputDelegate?.textWillChange(text) }
        storage.beginEditing()
        if !same {
            let (range, words) = WritingPage.change(held, next.text, nil)
            storage.replaceCharacters(in: range, with: words)
            touched = NSRange(location: max(0, range.location - 1), length: (words as NSString).length + 2)
        }
        page = next
        var fresh: [WritingPicture] = []
        let last = paras.count - 1
        for i in paras.indices {
            let r = next.range(i)
            let met = touched.location != NSNotFound && r.location <= touched.location + touched.length &&
                touched.location <= r.location + r.length
            if styled.contains(i) || i == last || met { dress(i, r, &fresh) }
        }
        storage.endEditing()
        if !same { text.inputDelegate?.textDidChange(text) }
        if next.whole { text.typingAttributes = plain(0) }
        for p in fresh { p.load { [weak self] in self?.pictured($0) } }
        insets()
        showHint()
        measure()
        ground.setNeedsDisplay()
    }

    /// A block's paragraph: its line, how far in it is, and the room after it.
    private func paragraph(_ i: Int) -> NSParagraphStyle {
        let p = paras[i]
        let s = NSMutableParagraphStyle()
        let points = style.points(p.kind)
        let inset = style.inset(p)
        s.firstLineHeadIndent = inset
        s.headIndent = inset
        if p.kind == "c" {
            s.tailIndent = -style.codeBeside
            s.paragraphSpacingBefore = style.codeAbove
        }
        if p.holds {
            s.minimumLineHeight = style.lineOf(p.kind)
            // (a line with a picture in it is as tall as the picture)
            if !p.pictured { s.maximumLineHeight = s.minimumLineHeight }
        }
        if i < paras.count - 1 {
            var after: CGFloat = (p.listed ? 0.2 : 0.5) * points
            if p.kind == "c" { after += style.codeAbove }
            if i == ghostAt.block { after += ghostRoom }
            s.paragraphSpacing = after
        }
        // (the app's direction, as a page's is: each side said, since a text view takes natural for the device's)
        s.baseWritingDirection = UI.rtl ? .rightToLeft : .leftToRight
        s.alignment = UI.rtl ? .right : .left
        return s
    }

    /// The look of a block's own plain words.
    private func plain(_ i: Int) -> [NSAttributedString.Key: Any] {
        let p = paras[i]
        let face = style.base(p.kind)
        var all: [NSAttributedString.Key: Any] = [.paragraphStyle: paragraph(i)]
        all[.font] = p.holds ? face : UIFont.systemFont(ofSize: 1)
        all[.foregroundColor] = p.kind == "q" ? style.muted : style.text
        if p.holds { all[.writingLift] = NSNumber(value: Double((style.lineOf(p.kind) - face.lineHeight) / 2)) }
        return all
    }

    /// The look of block `i`, at `r`: each run's, and the pictures in it kept where they are the same.
    private func dress(_ i: Int, _ r: NSRange, _ fresh: inout [WritingPicture]) {
        if r.length == 0 { return }
        let p = paras[i]
        let base = plain(i)
        var kept: [WritingPicture] = []
        storage.enumerateAttribute(.attachment, in: r, options: []) { found, _, _ in
            if let a = found as? WritingPicture { kept.append(a) }
        }
        storage.setAttributes(base, range: r)
        func picture(_ piece: WritingPiece, _ at: Int, _ foot: CGFloat) {
            let one = NSRange(location: at, length: 1)
            let shown: WritingPicture
            if let k = kept.firstIndex(where: { $0.shows(piece, block: !p.holds, foot: foot) }) {
                shown = kept.remove(at: k)
            } else {
                shown = WritingPicture(piece, block: !p.holds, foot: foot)
                fresh.append(shown)
            }
            storage.addAttribute(.attachment, value: shown, range: one)
        }
        if p.kind == "r" {
            let space = NSTextAttachment()
            space.image = WritingPicture.none
            space.bounds = CGRect(x: 0, y: 0, width: 1, height: style.size * 1.2 + 1)
            storage.addAttribute(.attachment, value: space, range: NSRange(location: r.location, length: 1))
            return
        }
        if p.kind == "i" {
            if let piece = p.pieces.first { picture(piece, r.location, 0) }
            return
        }
        let points = style.points(p.kind)
        let heading = p.kind.hasPrefix("h")
        var at = r.location
        for piece in p.pieces {
            let length = piece.picture ? 1 : (piece.words as NSString).length
            let run = NSRange(location: at, length: length)
            at += length
            if length == 0 { continue }
            var looks: [NSAttributedString.Key: Any] = [:]
            let bold = piece.bold || heading
            let mono = piece.code || p.kind == "c"
            if piece.bold || piece.italic || piece.code {
                looks[.font] = style.face(bold, piece.italic, mono, piece.code && p.kind != "c" ? points * 0.9 : points)
                // (code's face may have no bold of its own: its letters thickened, as a browser does)
                if mono && bold && style.files[4] == style.files[5] && UI.fonts[style.files[4]] != nil {
                    looks[.strokeWidth] = NSNumber(value: -3.0)
                }
            }
            if piece.code { looks[.writingCode] = NSNumber(value: true) }
            if piece.underline || !piece.href.isEmpty { looks[.underlineStyle] = NSNumber(value: NSUnderlineStyle.single.rawValue) }
            if piece.strike { looks[.strikethroughStyle] = NSNumber(value: NSUnderlineStyle.single.rawValue) }
            if !piece.href.isEmpty {
                looks[.writingLink] = piece.href
                looks[.foregroundColor] = style.accent
            }
            if !looks.isEmpty { storage.addAttributes(looks, range: run) }
            if piece.picture { picture(piece, run.location, style.base(p.kind).descender) }
        }
    }

    /// A picture come: its line laid out again about it.
    private func pictured(_ p: WritingPicture) {
        storage.enumerateAttribute(.attachment, in: NSRange(location: 0, length: storage.length), options: []) { a, r, _ in
            if a as? WritingPicture === p {
                layout.invalidateLayout(forCharacterRange: r, actualCharacterRange: nil)
                layout.invalidateDisplay(forCharacterRange: r)
            }
        }
        measure()
        ground.setNeedsDisplay()
    }

    /// The room about the words: the look's, a first or last block of code's own (TextKit gives a paragraph none at the
    /// top, and the last none after it), a suggestion's under the last, and what puts one line at the middle of its box.
    private func insets() {
        var top = style.room + middle
        var bottom = style.room
        if paras.first?.kind == "c" { top += style.codeAbove }
        if paras.last?.kind == "c" { bottom += style.codeAbove }
        if ghostAt.block >= paras.count - 1 { bottom += ghostRoom }
        let next = UIEdgeInsets(top: top, left: 0, bottom: bottom, right: 0)
        if text.textContainerInset != next { text.textContainerInset = next }
    }

    /// The words' height, room and all, told where it changed.
    func measure() {
        guard bounds.width > 0 else { return }
        if text.frame != bounds { text.frame = bounds }
        layout.ensureLayout(for: container)
        let words = storage.length == 0 ? style.line : layout.usedRect(for: container).maxY
        let inset = text.textContainerInset
        let tall = inset.top + inset.bottom - middle + words
        // one line in a box about a line tall at its middle, as a field's is; more, or a taller box, from the top
        let box = bounds.height
        let by = style.lineBox <= 0 && tall < style.line * 2 && tall < box && box < tall * 2 ? (box - tall) / 2 : 0
        if abs(by - middle) > 0.25 {
            middle = by
            insets()
            layGhost()
        }
        showHint()
        let fits = tall <= box + 0.5
        if fits && text.contentOffset != .zero && !text.isDragging { text.contentOffset = .zero }
        text.isUserInteractionEnabled = editing || !fits
        let said = Double((tall - 0.01).rounded(.up))
        if said == wordsTall || !rtIsFn(measured) { return }
        wordsTall = said
        RtGuardIn(self, "a rich editor's height", measured, [.vDbl(said)])
    }

    func hearHeight(_ f: V) {
        measured = f
        wordsTall = -1
        measure()
    }

    private func showHint() {
        hint.isHidden = storage.length > 0 || !ghostLines.isEmpty || style.placeholder.isEmpty
        if hint.isHidden { return }
        let wide = text.bounds.width
        let tall = hint.sizeThatFits(CGSize(width: wide, height: .greatestFiniteMagnitude)).height
        let top = text.textContainerInset.top + (style.line - style.base("p").lineHeight) / 2
        hint.textAlignment = UI.rtl ? .right : .left
        hint.frame = CGRect(x: 0, y: top, width: wide, height: tall)
    }

    // ---- where things are ----

    /// The box of the line the character `index` is on, as tall as its block's line, in the container's points.
    private func lineAt(_ index: Int) -> CGRect? {
        if storage.length == 0 { return CGRect(x: 0, y: 0, width: container.size.width, height: style.line) }
        let i = max(0, min(index, storage.length - 1))
        let g = layout.glyphIndexForCharacter(at: i)
        guard g < layout.numberOfGlyphs else { return nil }
        let line = layout.lineFragmentRect(forGlyphAt: g, effectiveRange: nil)
        let b = page.place(i).block
        guard b < paras.count else { return line }
        let p = paras[b]
        if !p.holds {
            // (without the room after it, which the line itself takes in)
            let used = layout.lineFragmentUsedRect(forGlyphAt: g, effectiveRange: nil)
            return CGRect(x: line.minX, y: used.minY, width: line.width, height: used.height)
        }
        let face = style.base(p.kind)
        let tall = style.lineOf(p.kind)
        // (the letters' foot on the line, from which the line's box is round them)
        let foot = line.minY + layout.location(forGlyphAt: g).y
        return CGRect(x: line.minX, y: foot - face.ascender - (tall - face.lineHeight) / 2, width: line.width, height: tall)
    }

    /// A caret's top and height before the character `index`, in the view's points.
    func caretSpan(_ index: Int) -> (CGFloat, CGFloat)? {
        guard let line = lineAt(index) else { return nil }
        let b = page.place(index).block
        guard b < paras.count, paras[b].holds else { return nil }
        let tall = min(line.height, style.base(paras[b].kind).lineHeight * 1.1)
        return (text.textContainerInset.top + line.midY - tall / 2, tall)
    }

    /// Block `i` from its first line's top to its last's foot, in the container's points.
    private func blockBox(_ i: Int) -> CGRect? {
        let r = page.range(i)
        guard let first = lineAt(r.location),
              let last = lineAt(max(r.location, r.location + r.length - 1)) else { return nil }
        var top = first.minY
        if paras[i].pictured {
            layout.ensureLayout(for: container)
            let g = layout.glyphIndexForCharacter(at: min(r.location, max(0, storage.length - 1)))
            if g < layout.numberOfGlyphs { top = min(top, layout.lineFragmentRect(forGlyphAt: g, effectiveRange: nil).minY) }
        }
        return CGRect(x: 0, y: top, width: container.size.width, height: max(0, last.maxY - top))
    }

    func drawGround(_ g: WritingGround) {
        guard let c = UIGraphicsGetCurrentContext(), storage.length > 0 else { return }
        let inset = text.textContainerInset
        c.translateBy(x: inset.left - g.frame.minX, y: inset.top - g.frame.minY)
        let wide = container.size.width
        // (what is near enough to what shows: a block's ground and bar reach a little past its lines)
        let shows = CGRect(x: 0, y: g.frame.minY - inset.top - style.size * 2, width: max(1, wide),
                           height: g.frame.height + style.size * 4)
        let glyphs = layout.glyphRange(forBoundingRect: shows, in: container)
        if glyphs.length == 0 { return }
        let seen = layout.characterRange(forGlyphRange: glyphs, actualGlyphRange: nil)
        // from the leading edge, which is the right one where the app reads that way
        func lead(_ x: CGFloat, _ w: CGFloat) -> CGFloat { UI.rtl ? wide - x - w : x }
        for i in page.place(seen.location).block...page.place(seen.location + seen.length).block where i < paras.count {
            let p = paras[i]
            guard p.kind == "r" || p.kind == "q" || p.kind == "c" || p.listed, let box = blockBox(i) else { continue }
            if p.kind == "q" {
                style.bar.setFill()
                UIRectFill(CGRect(x: lead(0, 3), y: box.minY, width: 3, height: box.height))
            } else if p.kind == "c" {
                style.code.setFill()
                UIBezierPath(roundedRect: box.insetBy(dx: 0, dy: -style.codeAbove), cornerRadius: 6).fill()
            } else if p.kind == "r" {
                style.bar.setFill()
                UIRectFill(CGRect(x: 0, y: box.midY.rounded(.down), width: wide, height: 1))
            } else if let line = lineAt(page.starts[i]) {
                let bullets = ["•", "◦", "▪"]
                let mark = (p.kind == "n" ? String(p.number) + "." : bullets[max(0, p.depth) % 3]) as NSString
                let face = style.base(p.kind)
                let looks: [NSAttributedString.Key: Any] = [.font: face, .foregroundColor: style.muted]
                let w = mark.size(withAttributes: looks).width
                let x = style.size * (1.5 * CGFloat(p.depth) + 1.2) - w
                mark.draw(at: CGPoint(x: lead(x, w), y: line.midY - face.lineHeight / 2), withAttributes: looks)
            }
        }
        // code among the words: its ground behind its letters, a line at a time
        storage.enumerateAttribute(.writingCode, in: seen, options: []) { found, r, _ in
            if found == nil { return }
            let b = page.place(r.location).block
            guard b < paras.count, paras[b].kind != "c" else { return }
            let face = style.base(paras[b].kind)
            let mono = style.face(false, false, true, style.points(paras[b].kind) * 0.9)
            let code = layout.glyphRange(forCharacterRange: r, actualCharacterRange: nil)
            style.code.setFill()
            layout.enumerateLineFragments(forGlyphRange: code) { _, _, _, line, _ in
                let part = NSIntersectionRange(line, code)
                if part.length == 0 { return }
                let across = self.layout.boundingRect(forGlyphRange: part, in: self.container)
                guard let row = self.lineAt(self.layout.characterIndexForGlyph(at: part.location)) else { return }
                let foot = row.midY - face.lineHeight / 2 + face.ascender
                let box = CGRect(x: across.minX, y: foot - mono.ascender, width: across.width, height: mono.lineHeight)
                UIBezierPath(roundedRect: box.insetBy(dx: -self.style.size * 0.15, dy: 0), cornerRadius: 4).fill()
            }
        }
    }

    /// A line's letters lifted to its middle (`.writingLift`), but for one a picture makes taller.
    func layoutManager(_ layoutManager: NSLayoutManager, shouldSetLineFragmentRect lineFragmentRect: UnsafeMutablePointer<CGRect>,
                       lineFragmentUsedRect: UnsafeMutablePointer<CGRect>, baselineOffset: UnsafeMutablePointer<CGFloat>,
                       in textContainer: NSTextContainer, forGlyphRange glyphRange: NSRange) -> Bool {
        let r = layoutManager.characterRange(forGlyphRange: glyphRange, actualGlyphRange: nil)
        guard r.length > 0, r.location < storage.length,
              let lift = storage.attribute(.writingLift, at: r.location, effectiveRange: nil) as? NSNumber,
              lift.doubleValue != 0 else { return false }
        var tall = false
        storage.enumerateAttribute(.attachment, in: NSIntersectionRange(r, NSRange(location: 0, length: storage.length)),
                                   options: []) { a, _, stop in
            if a != nil {
                tall = true
                stop.pointee = true
            }
        }
        if tall { return false }
        baselineOffset.pointee -= CGFloat(lift.doubleValue)
        return true
    }

    // ---- what is chosen ----

    /// `at` chosen in the view, where it has the keyboard, and shown.
    private func show(_ at: WritingSpan) {
        guard text.isFirstResponder else { return }
        if now() != at {
            let from = page.index(at.from)
            let r = NSRange(location: from, length: max(0, page.index(at.to) - from))
            placing = true
            text.selectedRange = r
            placing = false
        }
        typesCode()
        // (once the view has grown to what it holds)
        DispatchQueue.main.async { [weak self] in
            guard let s = self, s.text.isFirstResponder else { return }
            s.text.scrollRangeToVisible(s.text.selectedRange)
        }
    }

    func textViewDidChangeSelection(_ t: UITextView) {
        if rendering || placing || landing || composing || text.marking || t.markedTextRange != nil { return }
        if !t.isFirstResponder { return }
        // (the keyboard's own edit says where the caret went before it says the words)
        if storage.length != page.text.length { return }
        let r = t.selectedRange
        if page.filled && r.length == 0 && r.location == storage.length {
            placing = true
            t.selectedRange = NSRange(location: r.location - 1, length: 0)
            placing = false
        }
        typesCode()
        let at = now()
        if at == chosen { return }
        chosen = at
        say("selected", at)
    }

    /// Corrections, capitals and curled quotes are not for code.
    private func typesCode() {
        let b = now().from.block
        let code = b < paras.count && paras[b].kind == "c"
        if code == codeTyped { return }
        codeTyped = code
        text.autocorrectionType = code ? .no : .default
        text.autocapitalizationType = code ? .none : .sentences
        text.smartQuotesType = code ? .no : .default
        text.smartDashesType = code ? .no : .default
        text.spellCheckingType = code ? .no : .default
        // (not in the middle of the key that brought the caret here)
        DispatchQueue.main.async { [weak self] in
            if let t = self?.text, t.isFirstResponder, t.markedTextRange == nil { t.reloadInputViews() }
        }
    }

    // ---- what the person types ----

    func textView(_ t: UITextView, shouldChangeTextIn range: NSRange, replacementText words: String) -> Bool {
        if readOnly { return false }
        if text.marking || t.markedTextRange != nil { return true }
        // (an edit before this one that nothing told the end of)
        if landing { settle() }
        let at = page.span(range)
        let before = t.selectedRange
        if words == "\n" || words == "\r" || words == "\r\n" {
            returned(at)
            return false
        }
        let over = at.from.block != at.to.block || !paras[at.from.block].holds
        if words.isEmpty {
            let backward = !(before.length == 0 && before.location == range.location)
            let word = before.length == 0 && range.length > 0 && range.location < page.text.length &&
                page.text.rangeOfComposedCharacterSequence(at: range.location).length < range.length
            if over {
                edit("deleted", at, [backward ? "b" : "", word ? "w" : ""])
                return false
            }
            land(range, words, backward, word)
            return true
        }
        if words.contains(where: { $0.isNewline }) {
            lines(at, words)
            return false
        }
        if over {
            edit("typed", at, [words])
            return false
        }
        land(range, words, false, false)
        return true
    }

    private func land(_ range: NSRange, _ words: String, _ backward: Bool, _ word: Bool) {
        landing = true
        expected = (range, words, backward, word)
        // (told by textViewDidChange; and read all the same should that not come)
        DispatchQueue.main.async { [weak self] in self?.settle() }
    }

    func textViewDidChange(_ t: UITextView) { settle() }

    /// What the view holds now that the document does not, said as the edit it was; the document is then drawn again over
    /// it. Nothing while an input method is composing: what it leaves is said whole once it is done, as one edit.
    func settle() {
        // (the words being marked, and not yet marked: read once they are)
        if rendering || text.marking { return }
        if text.markedTextRange != nil {
            composing = true
            landing = false
            expected = nil
            if !ghost.isHidden { ghost.isHidden = true }
            measure()
            return
        }
        let composed = composing
        let asked = expected
        composing = false
        landing = false
        expected = nil
        let held = storage.string as NSString
        if held.isEqual(to: page.text as String) {
            if composed {
                owed = false
                render(0..<paras.count)
                show(chosen)
                layGhost()
            }
            return
        }
        var range = NSRange(location: 0, length: 0)
        var words = ""
        if let e = asked, e.range.location + e.range.length <= page.text.length,
           held.isEqual(to: page.text.replacingCharacters(in: e.range, with: e.words)) {
            range = e.range
            words = e.words
        } else {
            (range, words) = WritingPage.change(page.text, held, text.selectedRange.location + text.selectedRange.length)
        }
        owed = false
        let drawn = draws
        let at = page.span(range)
        let said = words.replacingOccurrences(of: WritingPage.filler, with: "", options: .literal)
            .replacingOccurrences(of: WritingPage.object, with: "", options: .literal)
            .replacingOccurrences(of: WritingPage.line, with: "\n", options: .literal)
        if said.isEmpty { edit("deleted", at, [asked?.backward == false ? "" : "b", asked?.word == true ? "w" : ""]) }
        else if said.contains(where: { $0.isNewline }) { lines(at, said) }
        else { edit("typed", at, [said]) }
        // (an edit nothing came of: the view as the document is)
        if draws == drawn || composed {
            render(0..<paras.count)
            show(chosen)
        }
        if composed { layGhost() }
    }

    /// Words of several lines put in at `at`: each typed, and a Return between.
    private func lines(_ at: WritingSpan, _ words: String) {
        let all = words.replacingOccurrences(of: "\r\n", with: "\n").components(separatedBy: CharacterSet.newlines)
        for (i, line) in all.enumerated() {
            if i > 0 { edit("split", i == 1 && all[0].isEmpty ? at : chosen) }
            if !line.isEmpty { edit("typed", i == 0 ? at : chosen, [line]) }
        }
    }

    /// Return: the editor's keys asked first, as a browser tells a phone's keyboard's (a list of emoji choosing one),
    /// where a keyboard's press has not asked them already; then a new block, or with Shift a line's break.
    private func returned(_ at: WritingSpan) {
        let asked = returnAsked
        let shift = returnShift
        returnAsked = false
        returnShift = false
        if !asked {
            UI.modifiers = (false, false, false, false)
            UI.option = ""
            if ask("Enter") { return }
        }
        edit(asked && shift ? "break" : "split", at)
    }

    /// Whether the editor's keys took a press.
    private func ask(_ name: String) -> Bool {
        guard rtIsFn(keyed) else { return false }
        return rtB(RtGuardIn(self, "a rich editor's key", keyed, [.vStr(name)]))
    }

    /// A hardware keyboard's key going down: whether it was the editor's, and goes no further.
    func pressed(_ key: UIKey) -> Bool {
        let name = uiKeyName(key)
        let flags = key.modifierFlags
        // (a command UIKit made of the same press a moment ago)
        if name.isEmpty || (flags.contains(.command) && CACurrentMediaTime() - commandedAt < 0.05) { return false }
        UI.modifiers = (flags.contains(.control), flags.contains(.command), flags.contains(.alternate), flags.contains(.shift))
        UI.option = uiOptionOf(key)
        defer { UI.option = "" }
        if name == "Escape" && !ghostLines.isEmpty {
            say("command", now(), ["dismiss"])
            return true
        }
        if ask(name) {
            if flags.contains(.command) || flags.contains(.control) {
                commandedAt = CACurrentMediaTime()
                edited = true
            }
            return true
        }
        if name == "Enter" {
            returnAsked = true
            returnShift = flags.contains(.shift)
        }
        return false
    }

    /// Return let go: the next is asked about afresh.
    func released() {
        returnAsked = false
        returnShift = false
    }

    func backspaced() -> Bool {
        if readOnly || text.markedTextRange != nil { return false }
        if landing { settle() }
        let r = text.selectedRange
        if r.length > 0 { return false }
        let at = page.place(r.location)
        if at.offset > 0 { return false }
        edit("deleted", WritingSpan(from: at, to: at), ["b", ""])
        return true
    }

    // ---- copied, pasted, dragged and dropped ----

    /// `at` as HTML and as text, by the model.
    private func taken(_ at: WritingSpan) -> (String, String)? {
        guard !at.empty, rtIsFn(copies) else { return nil }
        let numbers = [at.from.block, at.from.offset, at.to.block, at.to.offset].map { V.vInt($0) }
        let both = rtItems(RtGuardIn(self, "a copy", copies, [rtArr(numbers)]))
        return both.count == 2 ? (rtS(both[0]), rtS(both[1])) : nil
    }

    func copied() -> Bool {
        guard let (html, words) = taken(now()) else { return false }
        _ = uiClipboardSet(.vStr(words), .vStr(html))
        return true
    }

    func cutOut() {
        let at = now()
        if copied() && !readOnly { edit("deleted", at, ["b", ""]) }
    }

    /// The kinds of picture a pasteboard or a drop holds that go as they are; any other is made a PNG.
    private static let kinds = [("public.png", "image/png"), ("public.jpeg", "image/jpeg"),
                                ("com.compuserve.gif", "image/gif"), ("org.webmproject.webp", "image/webp")]

    /// A paste, said: pictures where there are no words with them, else the words, as HTML too where they have it and the
    /// look they came with is wanted.
    func pasted(_ plain: Bool) {
        if readOnly { return }
        if text.markedTextRange != nil { text.unmarkText() }
        let at = now()
        let board = UIPasteboard.general
        let words = board.string ?? ""
        if !plain && board.hasImages && words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            var found: [(String, Data)] = []
            for i in 0..<board.numberOfItems {
                let item = IndexSet(integer: i)
                for (type, mime) in WritingBox.kinds {
                    if let data = board.data(forPasteboardType: type, inItemSet: item)?.first, !data.isEmpty {
                        found.append((mime, data))
                        break
                    }
                }
            }
            if found.isEmpty { found = (board.images ?? []).compactMap { $0.pngData() }.map { ("image/png", $0) } }
            give(at, found)
            return
        }
        let html = plain ? "" : WritingBox.html(board.value(forPasteboardType: "public.html"))
        if html.isEmpty && words.isEmpty { return }
        edit("pasted", at, [html, words])
    }

    private static func html(_ value: Any?) -> String {
        if let s = value as? String { return s }
        if let d = value as? Data { return String(data: d, encoding: .utf8) ?? String(data: d, encoding: .utf16) ?? "" }
        return ""
    }

    private func give(_ at: WritingSpan, _ found: [(String, Data)]) {
        if found.isEmpty || !rtIsFn(pictures) { return }
        edited = true
        let numbers = [at.from.block, at.from.offset, at.to.block, at.to.offset].map { V.vInt($0) }
        RtGuardIn(self, "a paste", pictures, [rtArr(numbers), rtArr(found.map { V.vStr($0.0) }), rtArr(found.map { uiBytes($0.1) })])
    }

    /// Words dragged out of it go as a copy of them does.
    func textDraggableView(_ textDraggableView: UIView & UITextDraggable, itemsForDrag dragRequest: UITextDragRequest) -> [UIDragItem] {
        let r = dragRequest.dragRange
        let from = text.offset(from: text.beginningOfDocument, to: r.start)
        let span = NSRange(location: from, length: text.offset(from: r.start, to: r.end))
        guard let (html, words) = taken(page.span(span)) else { return [] }
        let p = NSItemProvider()
        for (type, body) in [("public.html", html), ("public.utf8-plain-text", words)] {
            p.registerDataRepresentation(forTypeIdentifier: type, visibility: .all) { done in
                done(Data(body.utf8), nil)
                return nil
            }
        }
        return [UIDragItem(itemProvider: p)]
    }

    /// What is dropped is said as a paste at where it fell. Its own words are not moved within it: UIKit would do that in
    /// two edits at once, their marks lost between them.
    func textDroppableView(_ textDroppableView: UIView & UITextDroppable, proposalForDrop drop: UITextDropRequest) -> UITextDropProposal {
        if readOnly || drop.isSameView { return UITextDropProposal(operation: .cancel) }
        let p = UITextDropProposal(operation: .copy)
        p.dropAction = .insert
        p.dropPerformer = .delegate
        return p
    }

    func textDroppableView(_ textDroppableView: UIView & UITextDroppable, willPerformDrop drop: UITextDropRequest) {
        if readOnly { return }
        let place = page.place(text.offset(from: text.beginningOfDocument, to: drop.dropPosition))
        let at = WritingSpan(from: place, to: place)
        let given = drop.dropSession.items.map { $0.itemProvider }
        let all = DispatchGroup()
        // (each filled in on the main queue, in the order dropped)
        var words = [String](repeating: "", count: given.count)
        var html = [String](repeating: "", count: given.count)
        var found = [(String, Data)?](repeating: nil, count: given.count)
        func load(_ p: NSItemProvider, _ type: String, _ got: @escaping (Data) -> Void) {
            all.enter()
            _ = p.loadDataRepresentation(forTypeIdentifier: type) { data, _ in
                DispatchQueue.main.async {
                    if let d = data { got(d) }
                    all.leave()
                }
            }
        }
        for (i, p) in given.enumerated() {
            if p.hasItemConformingToTypeIdentifier("public.image") {
                if let (type, mime) = WritingBox.kinds.first(where: { p.hasItemConformingToTypeIdentifier($0.0) }) {
                    load(p, type) { found[i] = (mime, $0) }
                } else {
                    load(p, "public.image") { found[i] = UIImage(data: $0)?.pngData().map { ("image/png", $0) } }
                }
                continue
            }
            if p.hasItemConformingToTypeIdentifier("public.html") { load(p, "public.html") { html[i] = WritingBox.html($0) } }
            if p.hasItemConformingToTypeIdentifier("public.utf8-plain-text") {
                load(p, "public.utf8-plain-text") { words[i] = String(decoding: $0, as: UTF8.self) }
            } else if p.hasItemConformingToTypeIdentifier("public.url") {
                load(p, "public.url") { words[i] = String(decoding: $0, as: UTF8.self) }
            }
        }
        all.notify(queue: .main) { [weak self] in
            guard let s = self, !s.readOnly else { return }
            let pictures = found.compactMap { $0 }
            if !pictures.isEmpty {
                s.give(at, pictures)
                return
            }
            // (one thing dropped keeps its look; several are their words, a line each)
            let text = words.filter { !$0.isEmpty }.joined(separator: "\n")
            let look = given.count == 1 ? html[0] : ""
            if !text.isEmpty || !look.isEmpty { s.edit("pasted", at, [look, text]) }
        }
    }

    // ---- the keyboard ----

    var editing: Bool { Panes.all.contains { $0.writing === self } }

    /// The keyboard given to it with `at` chosen, or with the caret where a tap on it gave it.
    func focus(_ at: WritingSpan) {
        if telling { return }
        wanted = true
        chosen = at
        let point = tapPoint()
        if let p = point, let href = pressable(p, UI.modifiers.1) { say("link", now(), [href]) }
        if text.isFirstResponder {
            if point == nil && !composing { show(at) }
            return
        }
        take(at, point)
        if !text.isFirstResponder {
            // (put on the screen in the same turn)
            DispatchQueue.main.async { [weak self] in
                if let s = self, s.wanted, !s.text.isFirstResponder { s.take(s.chosen, nil) }
            }
        }
    }

    private func take(_ at: WritingSpan, _ point: CGPoint?) {
        if text.window == nil { return }
        placing = true
        let took = text.becomeFirstResponder()
        placing = false
        if !took { return }
        if let p = point, let there = text.closestPosition(to: p) {
            placing = true
            text.selectedTextRange = text.textRange(from: there, to: there)
            placing = false
            textViewDidChangeSelection(text)
        } else {
            show(at)
        }
    }

    /// Where the tap being told to the app fell, in the view's points, where it was on this.
    private func tapPoint() -> CGPoint? {
        guard Touch.target != nil, !Touch.strayed, let root = Panes.of(self).root, window != nil else { return nil }
        return bounds.contains(root.convert(Touch.downAt, to: self)) ? root.convert(Touch.downAt, to: text) : nil
    }

    /// The keyboard given up, once what runs now is done and nobody gave it back (a toolbar's button, which hands the
    /// focus back to the editor).
    func blur() {
        wanted = false
        DispatchQueue.main.async { [weak self] in
            // (nor under a finger, as a field's: FieldBox.focus)
            Touch.afterwards {
                if let s = self, !s.wanted, s.text.isFirstResponder { _ = s.text.resignFirstResponder() }
            }
        }
    }

    func began() {
        if editing { return }
        Panes.of(self).writing = self
        wanted = true
        text.isUserInteractionEnabled = true
        if rtIsFn(focusHeard) {
            telling = true
            RtGuardIn(self, "a rich editor's focus", focusHeard, [])
            telling = false
        }
    }

    func ended() {
        // (one taken off the screen with the keyboard in it is in no window by now)
        let pane = Panes.all.first { $0.writing === self } ?? Panes.of(self)
        if pane.writing === self { pane.writing = nil }
        wanted = false
        settle()
        measure()
        // a keyboard's presses the root's controller's again, as a field gives them back (FieldBox.ended)
        DispatchQueue.main.async {
            pane.within {
                if FieldBox.editingNow == nil, WritingBox.editingNow == nil, !webHasKeys() { pane.takeKeys() }
            }
        }
    }

    // ---- links ----

    /// The link at `p` (the view's points) where a press there follows it: with Command held, or in what is only read.
    private func pressable(_ p: CGPoint, _ command: Bool) -> String? {
        guard readOnly || command, storage.length > 0 else { return nil }
        let inset = text.textContainerInset
        let at = CGPoint(x: p.x - inset.left, y: p.y - inset.top)
        let g = layout.glyphIndex(for: at, in: container)
        guard g < layout.numberOfGlyphs,
              layout.boundingRect(forGlyphRange: NSRange(location: g, length: 1), in: container)
                  .insetBy(dx: -4, dy: -4).contains(at) else { return nil }
        return storage.attribute(.writingLink, at: layout.characterIndexForGlyph(at: g), effectiveRange: nil) as? String
    }

    /// A tap on the view while its touches are its own.
    @objc func tapped(_ tap: UITapGestureRecognizer) {
        if let href = pressable(tap.location(in: text), tap.modifierFlags.contains(.command)) {
            say("link", now(), [href])
        } else if readOnly && !text.isFirstResponder {
            _ = text.becomeFirstResponder()
        }
    }

    func gestureRecognizer(_ g: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }

    // ---- a suggestion, drawn after the caret and no part of what is written ----

    func suggest(_ at: WritingPlace, _ lines: [String]) {
        ghostAt = at
        ghostLines = lines
        layGhost()
    }

    /// Its words laid after the caret, on from the line it is on where nothing follows it there, else under the block it is
    /// in, whose lines below are moved down to make room.
    private func layGhost() {
        let shows = !ghostLines.isEmpty && !composing && ghostAt.block < paras.count && text.bounds.width > 0
        var room: CGFloat = 0
        if shows {
            let p = paras[ghostAt.block]
            let face = style.base(p.kind)
            let tall = style.lineOf(p.kind)
            let inset = style.inset(p)
            let wide = max(1, container.size.width - inset)
            let index = page.index(ghostAt)
            let after = ghostAt.offset >= page.lengths[ghostAt.block] && p.holds && !UI.rtl
            var start: CGFloat = 0
            if after, let there = text.position(from: text.beginningOfDocument, offset: index) {
                start = max(0, text.caretRect(for: there).minX - inset)
            }
            let looks = NSMutableParagraphStyle()
            looks.minimumLineHeight = tall
            looks.maximumLineHeight = tall
            looks.alignment = UI.rtl ? .right : .left
            looks.baseWritingDirection = UI.rtl ? .rightToLeft : .leftToRight
            let first = (looks.mutableCopy() as? NSMutableParagraphStyle) ?? looks
            first.firstLineHeadIndent = start
            let words = NSMutableAttributedString(string: ghostLines.joined(separator: "\n"), attributes: [.font: face,
                .foregroundColor: style.text, .paragraphStyle: looks])
            let line = (words.string as NSString).paragraphRange(for: NSRange(location: 0, length: 0))
            words.addAttribute(.paragraphStyle, value: first, range: line)
            ghost.attributedText = words
            ghost.alpha = 0.45
            let high = ghost.sizeThatFits(CGSize(width: wide, height: .greatestFiniteMagnitude)).height.rounded(.up)
            room = max(0, after ? high - tall : high)
            // (a label sits its letters at the foot of a line, where the view's are at its middle)
            let lift = (tall - face.lineHeight) / 2
            let top = after ? lineAt(index)?.minY : blockBox(ghostAt.block)?.maxY
            ghost.frame = CGRect(x: UI.rtl ? 0 : inset, y: text.textContainerInset.top + (top ?? 0) - lift, width: wide,
                                 height: high)
        }
        ghost.isHidden = !shows
        if abs(room - ghostRoom) > 0.5 && !composing {
            ghostRoom = room
            render(0..<paras.count)
        }
        showHint()
    }

    // ---- for what scrolls about it ----

    /// The top of the caret's line in the box as it shows, its words scrolled to it first; its height kept (caretTall).
    func caretTop() -> Double {
        caretTall = 0
        guard text.isFirstResponder, let r = text.selectedTextRange else { return 0 }
        text.layoutIfNeeded()
        text.scrollRangeToVisible(text.selectedRange)
        let at = text.caretRect(for: r.end)
        if at.isNull || at.isInfinite { return 0 }
        caretTall = Double(at.height)
        return Double(at.minY - text.contentOffset.y)
    }

    func chosenNow() -> [V] {
        let at = now()
        return [at.from.block, at.from.offset, at.to.block, at.to.offset].map { V.vInt($0) }
    }

    /// Typed as the keyboard types, for the drive and a check: the caret's words, or an input method's.
    func typed(_ words: String) {
        text.insertText(words)
        settle()
    }
    func mark(_ words: String?) -> Int {
        if let w = words { text.setMarkedText(w, selectedRange: NSRange(location: w.utf16.count, length: 0)) }
        else { text.unmarkText() }
        settle()
        guard let r = text.markedTextRange else { return 0 }
        return text.offset(from: r.start, to: r.end)
    }
}

// MARK: - what the program calls

private func writing(_ node: V) -> WritingBox? { view(node) as? WritingBox }

private func writingSpan(_ at: V) -> WritingSpan {
    let n = rtItems(at).map { Int(dbl($0)) }
    if n.count < 4 { return WritingSpan() }
    return WritingSpan(from: WritingPlace(block: n[0], offset: n[1]), to: WritingPlace(block: n[2], offset: n[3]))
}

/// The program's hooks every surface holds, roots of the collector while it lives.
func uiRichRoots() -> [V] {
    WritingBox.live.allObjects.flatMap { [$0.input, $0.keyed, $0.measured, $0.focusHeard, $0.copies, $0.pictures] }
}

func uiRich() -> V {
    let b = WritingBox()
    place(b, Geo())
    return rtView(b)
}

/// Each block is its kind, its depth and how many pieces it has, and each piece its words, its marks' letters ("b", "i",
/// "u", "s", "c", and "p" for a picture), its link, and a picture's address, words, width and height ("" for none).
func uiRichDraw(_ node: V, _ from: V, _ removed: V, _ fields: V, _ at: V) -> V {
    guard let b = writing(node) else { return .vNull }
    let all = rtItems(fields).map { rtS($0) }
    var made: [WritingPara] = []
    var i = 0
    while i + 2 < all.count {
        var p = WritingPara()
        p.kind = all[i]
        p.depth = Int(all[i + 1]) ?? 0
        let count = Int(all[i + 2]) ?? 0
        i += 3
        for _ in 0..<max(0, count) where i + 6 < all.count {
            var piece = WritingPiece()
            let marks = all[i + 1]
            piece.words = all[i]
            piece.bold = marks.contains("b")
            piece.italic = marks.contains("i")
            piece.underline = marks.contains("u")
            piece.strike = marks.contains("s")
            piece.code = marks.contains("c")
            piece.picture = marks.contains("p")
            piece.href = all[i + 2]
            piece.address = all[i + 3]
            piece.alt = all[i + 4]
            piece.wide = Double(all[i + 5]) ?? -1
            piece.high = Double(all[i + 6]) ?? -1
            p.pieces.append(piece)
            i += 7
        }
        made.append(p)
    }
    b.draw(Int(dbl(from)), Int(dbl(removed)), made, writingSpan(at))
    return .vNull
}

/// `fields`: the words' size, the six faces' files, the colours of the words, what is muted, the accent, code's ground
/// and a quote's bar, the line's box, and the placeholder.
func uiRichLook(_ node: V, _ fields: V, _ readOnly: V) -> V {
    let f = rtItems(fields).map { rtS($0) }
    guard let b = writing(node), f.count >= 14 else { return .vNull }
    var l = WritingLook()
    l.size = CGFloat(Double(f[0]) ?? 16)
    l.files = Array(f[1...6])
    l.text = uiColor(f[7])
    l.muted = uiColor(f[8])
    l.accent = uiColor(f[9])
    l.code = uiColor(f[10])
    l.bar = uiColor(f[11])
    l.lineBox = CGFloat(Double(f[12]) ?? 0)
    l.placeholder = f[13]
    b.setLook(l, rtB(readOnly))
    return .vNull
}

func uiRichGhost(_ node: V, _ block: V, _ offset: V, _ lines: V) -> V {
    writing(node)?.suggest(WritingPlace(block: Int(dbl(block)), offset: Int(dbl(offset))), rtItems(lines).map { rtS($0) })
    return .vNull
}
func uiRichFocus(_ node: V, _ at: V) -> V { writing(node)?.focus(writingSpan(at)); return .vNull }
func uiRichBlur(_ node: V) -> V { writing(node)?.blur(); return .vNull }
func uiRichSelection(_ node: V) -> V { rtArr(writing(node)?.chosenNow() ?? []) }
func uiRichCaretTop(_ node: V) -> V { .vDbl(writing(node)?.caretTop() ?? 0) }
func uiRichCaretHeight(_ node: V) -> V { .vDbl(writing(node)?.caretTall ?? 0) }
func uiRichTyping() -> V { .vBool(richHasKeys()) }
func uiRichOnInput(_ node: V, _ f: V) -> V { writing(node)?.input = f; return .vNull }
func uiRichOnKey(_ node: V, _ f: V) -> V { writing(node)?.keyed = f; return .vNull }
func uiRichOnHeight(_ node: V, _ f: V) -> V { writing(node)?.hearHeight(f); return .vNull }
func uiRichOnFocus(_ node: V, _ f: V) -> V { writing(node)?.focusHeard = f; return .vNull }
func uiRichOnCopy(_ node: V, _ f: V) -> V { writing(node)?.copies = f; return .vNull }
func uiRichOnPictures(_ node: V, _ f: V) -> V { writing(node)?.pictures = f; return .vNull }

/// The surface worked as a person's keyboard works it, in a build made to be driven (-D EVERYUI_DRIVE): "type" words,
/// "back" a Backspace, "mark" an input method's words and "unmark" it done. The characters the view holds after, its
/// fillers left out; "" in any other build.
func uiRichTry(_ node: V, _ what: V, _ words: V) -> V {
    #if EVERYUI_DRIVE
    guard let b = writing(node) else { return .vStr("") }
    switch rtS(what) {
    case "type": b.typed(rtS(words))
    case "back":
        b.text.deleteBackward()
        b.settle()
    case "mark": _ = b.mark(rtS(words))
    case "unmark": _ = b.mark(nil)
    default: break
    }
    return .vStr(b.storage.string.replacingOccurrences(of: WritingPage.filler, with: "", options: .literal)
        .replacingOccurrences(of: WritingPage.line, with: "\n", options: .literal))
    #else
    return .vStr("")
    #endif
}

// what the runtime asks of a surface beside a field's (UniversalRuntime.swift)

func richHasKeys() -> Bool { WritingBox.editingNow?.text.isFirstResponder == true }
/// The view VoiceOver reads for a surface's node: its text view, read as a field.
func richEditor(_ v: UIView?) -> UIView? { (v as? WritingBox)?.text }
func richRestyle() { for b in WritingBox.live.allObjects { b.turned() } }
/// The drive's `type`, and its `mark` and `unmark` (nil where no surface has the keyboard).
func richType(_ s: String) -> Bool {
    guard let b = WritingBox.editingNow else { return false }
    b.typed(s)
    return true
}
func richMark(_ s: String?) -> Int? { WritingBox.editingNow?.mark(s) }

#else

// tvOS: no surface (Platform.richEditing is false there), so none of these is asked of one
func uiRichRoots() -> [V] { [] }
func uiRich() -> V { uiContainer() }
func uiRichDraw(_ node: V, _ from: V, _ removed: V, _ fields: V, _ at: V) -> V { .vNull }
func uiRichLook(_ node: V, _ fields: V, _ readOnly: V) -> V { .vNull }
func uiRichGhost(_ node: V, _ block: V, _ offset: V, _ lines: V) -> V { .vNull }
func uiRichFocus(_ node: V, _ at: V) -> V { .vNull }
func uiRichBlur(_ node: V) -> V { .vNull }
func uiRichSelection(_ node: V) -> V { rtArr([]) }
func uiRichCaretTop(_ node: V) -> V { .vDbl(0) }
func uiRichCaretHeight(_ node: V) -> V { .vDbl(0) }
func uiRichTyping() -> V { .vBool(false) }
func uiRichOnInput(_ node: V, _ f: V) -> V { .vNull }
func uiRichOnKey(_ node: V, _ f: V) -> V { .vNull }
func uiRichOnHeight(_ node: V, _ f: V) -> V { .vNull }
func uiRichOnFocus(_ node: V, _ f: V) -> V { .vNull }
func uiRichOnCopy(_ node: V, _ f: V) -> V { .vNull }
func uiRichOnPictures(_ node: V, _ f: V) -> V { .vNull }
func uiRichTry(_ node: V, _ what: V, _ words: V) -> V { .vStr("") }
func richHasKeys() -> Bool { false }
func richEditor(_ v: UIView?) -> UIView? { nil }
func richRestyle() {}
func richType(_ s: String) -> Bool { false }
func richMark(_ s: String?) -> Int? { nil }

#endif

// MARK: - speech turned into words (Platform.dictate)

// An app that never asks for it has none of this (the block below): neither framework, nor the purpose strings the App
// Store wants of an app that could use them.
// @needs uiDictat
#if os(iOS)

/// One utterance: the microphone's sound (AVAudioEngine) turned into words by the system's recognizer (Speech), on the
/// device where it has the language there, else by Apple's servers. It is over as the person stops speaking for a moment,
/// as a browser's and Android's are, or is stopped; what was heard is settled first.
///
/// The app's sound session is made one that records for as long as it listens, and put back after as it was. A call's or
/// a voice's, which records already, is used as it is.
final class DictationRun: NSObject {
    /// The one listening.
    static var current: DictationRun? = nil
    static var made = 0
    /// How long a silence ends what was being said, how long nothing said at all does, and how long the last words are
    /// waited for.
    static let pause = 2.0
    static let silence = 8.0
    static let settling = 3.0

    let id: Int
    private let language: String
    private let heard: V
    private let ended: V
    /// The window it was asked for in, which what it hears is told in.
    private let pane = Panes.acting
    private let held: [Int]
    private var over = false
    private var stopping = false
    private var words = ""
    private var engine: AVAudioEngine? = nil
    private var request: SFSpeechAudioBufferRecognitionRequest? = nil
    private var task: SFSpeechRecognitionTask? = nil
    private var recognizer: SFSpeechRecognizer? = nil
    private var waiting: DispatchWorkItem? = nil
    private var watches: [NSObjectProtocol] = []
    /// The session as it was, where it was changed.
    private var session: (AVAudioSession.Category, AVAudioSession.Mode, AVAudioSession.RouteSharingPolicy,
                          AVAudioSession.CategoryOptions)? = nil

    init(_ language: String, _ heard: V, _ ended: V) {
        DictationRun.made += 1
        id = DictationRun.made
        self.language = language
        self.heard = heard
        self.ended = ended
        held = [RtHeld.hold(heard), RtHeld.hold(ended)]
        super.init()
    }

    /// The recognizer for the app's language ("en", "pt-BR"): in the device's own region where it names none and the two
    /// speak the same one, else in any it is known in; or for the device's language, where it has none for the app's.
    static func recognizer(_ language: String) -> SFSpeechRecognizer? {
        let bare = String(language.prefix { $0 != "-" && $0 != "_" }).lowercased()
        func speaks(_ l: Locale) -> Bool {
            String(l.identifier.prefix { $0 != "-" && $0 != "_" }).lowercased() == bare
        }
        if bare.isEmpty { return SFSpeechRecognizer() }
        if bare.count == language.count, speaks(Locale.current), let r = SFSpeechRecognizer(locale: Locale.current) { return r }
        if let r = SFSpeechRecognizer(locale: Locale(identifier: language)) { return r }
        let near = SFSpeechRecognizer.supportedLocales().filter(speaks).sorted { $0.identifier < $1.identifier }
        if let l = near.first, let r = SFSpeechRecognizer(locale: l) { return r }
        return SFSpeechRecognizer()
    }

    /// Whether the app's Info.plist says why it asks: iOS ends an app that asks without.
    static let explained: Bool = {
        let missing = ["NSSpeechRecognitionUsageDescription", "NSMicrophoneUsageDescription"].filter {
            ((Bundle.main.object(forInfoDictionaryKey: $0) as? String) ?? "").isEmpty
        }
        if !missing.isEmpty { print("[ui] dictation: none, as the app's Info.plist has no " + missing.joined(separator: ", ")) }
        return missing.isEmpty
    }()

    /// The leave to hear and to recognize asked for, each once by iOS, and then listening.
    func begin() {
        DictationRun.current?.finish()
        DictationRun.current = self
        SFSpeechRecognizer.requestAuthorization { status in
            DispatchQueue.main.async {
                if self.over { return }
                if status != .authorized { self.refused("speech recognition"); return }
                AVAudioSession.sharedInstance().requestRecordPermission { given in
                    DispatchQueue.main.async {
                        if self.over { return }
                        if given { self.listen() } else { self.refused("the microphone") }
                    }
                }
            }
        }
    }

    private func refused(_ what: String) {
        print("[ui] dictation: " + what + " is refused")
        finish()
    }

    private func listen() {
        guard let r = DictationRun.recognizer(language), r.isAvailable else {
            print("[ui] dictation: the recognizer is not available now")
            finish()
            return
        }
        recognizer = r
        r.queue = OperationQueue.main
        do {
            try record()
            let ask = SFSpeechAudioBufferRecognitionRequest()
            ask.shouldReportPartialResults = true
            ask.taskHint = .dictation
            if r.supportsOnDeviceRecognition { ask.requiresOnDeviceRecognition = true }
            if #available(iOS 16.0, *) { ask.addsPunctuation = true }
            let sound = AVAudioEngine()
            engine = sound
            request = ask
            if !(try tap(sound, ask)) {
                print("[ui] dictation: there is no microphone")
                finish()
                return
            }
            task = r.recognitionTask(with: ask) { [weak self] result, error in self?.came(result, error) }
        } catch {
            let e = error as NSError
            print("[ui] dictation: the microphone could not be used (" + e.domain + " " + String(e.code) + ")")
            finish()
            return
        }
        // a call or another app taking the sound, and the app put away: over, as it stands
        let centre = NotificationCenter.default
        for name in [AVAudioSession.interruptionNotification, UIApplication.didEnterBackgroundNotification] {
            watches.append(centre.addObserver(forName: name, object: nil, queue: .main) { [weak self] _ in self?.stop() })
        }
        // headphones put in or taken out stop the engine, whose microphone is then another: listened to from there on
        watches.append(centre.addObserver(forName: .AVAudioEngineConfigurationChange, object: engine, queue: .main) {
            [weak self] _ in self?.rewired()
        })
        wait(DictationRun.silence) { $0.stop() }
    }

    /// The microphone's sound given to `ask`, and the engine started; false where there is none (a device with no
    /// microphone says a format of nothing, and a tap on that ends the app).
    private func tap(_ sound: AVAudioEngine, _ ask: SFSpeechAudioBufferRecognitionRequest) throws -> Bool {
        let node = sound.inputNode
        let format = node.outputFormat(forBus: 0)
        if format.sampleRate <= 0 || format.channelCount == 0 { return false }
        node.removeTap(onBus: 0)
        node.installTap(onBus: 0, bufferSize: 1024, format: format) { buffer, _ in ask.append(buffer) }
        sound.prepare()
        try sound.start()
        return true
    }

    private func rewired() {
        guard !over, !stopping, let sound = engine, let ask = request, !sound.isRunning else { return }
        if (try? tap(sound, ask)) != true { stop() }
    }

    /// The session one that records, beside what the app plays (lowered, with other apps' sound, while it listens, and in
    /// the headphones it was in); left alone where it records already, which is a call's or a voice's.
    private func record() throws {
        let s = AVAudioSession.sharedInstance()
        if s.category == .playAndRecord || s.category == .record { return }
        session = (s.category, s.mode, s.routeSharingPolicy, s.categoryOptions)
        try s.setCategory(.playAndRecord, mode: .default, options: [.duckOthers, .defaultToSpeaker, .allowBluetoothA2DP])
        try s.setActive(true, options: [])
    }

    /// The session as it was. Given up only where nothing of the app's was playing in it, so that other apps' sound is as
    /// loud as it was.
    private func restore() {
        guard let (category, mode, policy, options) = session else { return }
        session = nil
        let s = AVAudioSession.sharedInstance()
        // (something of the app's made it its own meanwhile, a call answered: that one's now)
        if s.category != .playAndRecord || !s.categoryOptions.contains(.duckOthers) { return }
        if category == .soloAmbient || category == .ambient || quiet() {
            try? s.setActive(false, options: .notifyOthersOnDeactivation)
        }
        do { try s.setCategory(category, mode: mode, policy: policy, options: options) }
        catch { print("[ui] dictation: the sound's session could not be put back (" + String((error as NSError).code) + ")") }
    }

    /// Whether the app's players are known to be still.
    private func quiet() -> Bool {
        #if canImport(MobileVLCKit)
        return MediaSession.takenOver != nil && !MediaView.live.allObjects.contains { $0.player?.isPlaying == true }
        #else
        return false
        #endif
    }

    private func came(_ result: SFSpeechRecognitionResult?, _ error: Error?) {
        if over { return }
        if let r = result {
            let said = r.bestTranscription.formattedString.trimmingCharacters(in: .whitespacesAndNewlines)
            // (the last word of it can come empty, once it has been stopped: what was heard stands)
            if !said.isEmpty && (said != words || r.isFinal) {
                words = said
                if !r.isFinal {
                    self.pane.within { RtGuard("dictation", heard, [.vStr(said), .vBool(false)]) }
                    if !over && !stopping { wait(DictationRun.pause) { $0.stop() } }
                }
            }
            if r.isFinal { settle() }
            return
        }
        if let e = error as NSError? {
            // (nothing said is an error to it, and so is being stopped)
            if !stopping { print("[ui] dictation: the recognizer stopped (" + e.domain + " " + String(e.code) + ")") }
            settle()
        }
    }

    /// Listened no more, and the last words waited for.
    func stop() {
        if over || stopping { return }
        stopping = true
        if engine == nil { finish(); return }
        hush()
        request?.endAudio()
        wait(DictationRun.settling) { $0.settle() }
    }

    /// What was heard as it stands, and over.
    private func settle() {
        if over { return }
        let said = words
        words = ""
        if !said.isEmpty { self.pane.within { RtGuard("dictation", heard, [.vStr(said), .vBool(true)]) } }
        finish()
    }

    private func wait(_ seconds: Double, _ then: @escaping (DictationRun) -> Void) {
        waiting?.cancel()
        let next = DispatchWorkItem { [weak self] in if let s = self { then(s) } }
        waiting = next
        DispatchQueue.main.asyncAfter(deadline: .now() + seconds, execute: next)
    }

    /// The microphone let go, and the session with it.
    private func hush() {
        for w in watches { NotificationCenter.default.removeObserver(w) }
        watches = []
        if let e = engine {
            e.inputNode.removeTap(onBus: 0)
            e.stop()
            engine = nil
        }
        restore()
    }

    func finish() {
        if over { return }
        over = true
        waiting?.cancel()
        waiting = nil
        hush()
        task?.cancel()
        task = nil
        request = nil
        recognizer = nil
        if DictationRun.current === self { DictationRun.current = nil }
        for h in held { RtHeld.release(h) }
        self.pane.within { RtGuard("dictation", ended, []) }
    }
}

func uiDictation(_ language: V) -> V {
    .vBool(DictationRun.explained && DictationRun.recognizer(rtS(language)) != nil)
}

/// Each time with all that is heard so far to `heard`, and whether it is settled; then `ended`, whatever came of it, and
/// never before this has answered. The answer is what stops it (uiDictateStop).
func uiDictate(_ language: V, _ heard: V, _ ended: V) -> V {
    let run = DictationRun(rtS(language), heard, ended)
    DispatchQueue.main.async {
        if DictationRun.explained { run.begin() } else { run.finish() }
    }
    return .vInt(run.id)
}

func uiDictateStop(_ id: V) -> V {
    let n = Int(dbl(id))
    // (stopped in the turn that began it: once it has)
    DispatchQueue.main.async { if let run = DictationRun.current, run.id == n { run.stop() } }
    return .vNull
}

#else

// tvOS: no microphone an app may hear, and no Speech framework (Platform.dictation is false there)
func uiDictation(_ language: V) -> V { .vBool(false) }
func uiDictate(_ language: V, _ heard: V, _ ended: V) -> V { .vInt(0) }
func uiDictateStop(_ id: V) -> V { .vNull }

#endif
// @end needs
